package chat.simplex.app.unlock

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.WorkManager
import chat.simplex.common.model.ChatController
import chat.simplex.common.platform.chatModel
import com.android.calculator2.Evaluator
import com.android.calculator2.ExpressionDB
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.KeyStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What the erase of the messenger does to the phone, step by step; a fake in the tests. */
interface MessengerEraseEnv {
  /** The marker that an erase is in progress; written before step 1, deleted after step 4. */
  fun writeMarker()
  fun markerExists(): Boolean
  fun deleteMarker()

  /** Step 1: the chip key, the slot file and every Keystore key of the app with the Keystore copy. True if all are gone. */
  fun destroyKeys(): Boolean

  fun coreRunning(): Boolean
  fun connected(): Boolean

  /** Step 2: the core deletes the users of the open root with their queues on the servers, within [limitMs]. */
  fun deleteServerQueues(limitMs: Long): MessengerErase.QueueResult

  /** Before step 3: the core stops and closes its store. */
  fun stopCore()

  /**
   * Step 3, first: the calculator's history (the wrong calculations) is erased in this process, in
   * memory and in its open database, as its own "clear history" does. True if done or nothing was open.
   */
  fun eraseCalculatorHistory(): Boolean

  /** Step 3: both roots, the preferences, the activation data and every other file of the app (not the marker). */
  fun deleteData(): Boolean

  /** Step 4: what is left (key aliases and files, the marker excepted); empty if nothing. */
  fun remaining(): List<String>
}

/**
 * The erase of the messenger (action A4): four steps with a result each, in this order. Step 1 makes
 * both roots unreadable; an erase interrupted after it is completed at the next start ([resume]), which
 * repeats step 1 and runs steps 3 and 4 (step 2 needs the core, which no longer has a key then).
 */
class MessengerEraseMachine(private val env: MessengerEraseEnv, private val queueLimitMs: Long = MessengerErase.QUEUE_LIMIT_MS) {
  fun run(): MessengerErase.Results {
    env.writeMarker()
    val step1 = if (env.destroyKeys()) MessengerErase.KEYS_DESTROYED else MessengerErase.KEYS_LEFT
    val step2 = when {
      !env.coreRunning() -> MessengerErase.QUEUES_NO_CORE
      !env.connected() -> MessengerErase.QUEUES_NO_CONNECTION
      else -> env.deleteServerQueues(queueLimitMs).text
    }
    return finish(step1, step2)
  }

  /** Completes an interrupted erase; null if none was in progress. */
  fun resume(): MessengerErase.Results? {
    if (!env.markerExists()) return null
    val step1 = if (env.destroyKeys()) MessengerErase.KEYS_DESTROYED else MessengerErase.KEYS_LEFT
    return finish(step1, MessengerErase.QUEUES_INTERRUPTED)
  }

  private fun finish(step1: String, step2: String): MessengerErase.Results {
    env.stopCore()
    val historyErased = env.eraseCalculatorHistory()
    val step3 = if (env.deleteData() && historyErased) MessengerErase.DATA_REMOVED else MessengerErase.DATA_LEFT
    val left = env.remaining()
    val step4 = if (left.isEmpty()) MessengerErase.VERIFIED else "${MessengerErase.VERIFY_FAILED} (${left.size} left)"
    env.deleteMarker()
    return MessengerErase.Results(step1, step2, step3, step4, left)
  }
}

/**
 * The erase of the messenger on the phone. From the locked state it is silent: the calculator stays in
 * front and calculates; the process ends when the app next leaves the foreground (at once if it is not
 * in front), so that the next start is an app that was never set up.
 */
object MessengerErase {
  /** The limit for the deletion of the queues on the servers (step 2). */
  const val QUEUE_LIMIT_MS = 10_000L

  const val MARKER = "erase.pending"

  const val KEYS_DESTROYED = "keys destroyed"
  const val KEYS_LEFT = "keys not all destroyed"
  const val QUEUES_REQUESTED = "server queues: deletion requested"
  const val QUEUES_TIMEOUT = "server queues: no answer within the limit"
  const val QUEUES_FAILED = "server queues: deletion failed"
  const val QUEUES_NO_CORE = "server queues: skipped, the core was not running"
  const val QUEUES_NO_CONNECTION = "server queues: skipped, no connection"
  const val QUEUES_INTERRUPTED = "server queues: skipped, the erase was completed at a new start"
  const val DATA_REMOVED = "data removed"
  const val DATA_LEFT = "data not all removed"
  const val VERIFIED = "verified"
  const val VERIFY_FAILED = "verification failed"

  enum class QueueResult(val text: String) { REQUESTED(QUEUES_REQUESTED), TIMEOUT(QUEUES_TIMEOUT), FAILED(QUEUES_FAILED) }

  data class Results(val step1: String, val step2: String, val step3: String, val step4: String, val left: List<String> = emptyList())

  /** The results of the last erase in this process, for the test entry and the later screen. */
  @Volatile
  var last: Results? = null
    private set

  /** The process ends at the next background transition. */
  @Volatile
  var restartPending = false
    private set

  /** Runs the erase; blocks until step 4 is done. */
  @Synchronized
  fun run(context: Context): Results {
    val app = context.applicationContext
    // Nothing of the messenger stays on screen: it locks first (the calculator is in front then)
    val locked = java.util.concurrent.CountDownLatch(1)
    android.os.Handler(android.os.Looper.getMainLooper()).post {
      try {
        Unlock.lock()
      } finally {
        locked.countDown()
      }
    }
    locked.await(5, java.util.concurrent.TimeUnit.SECONDS)
    val results = MessengerEraseMachine(AndroidEraseEnv(app)).run()
    last = results
    LockLog.i("erase: ${results.step1}; ${results.step2}; ${results.step3}; ${results.step4}")
    endProcessWhenAway()
    return results
  }

  /** At the start of the app, before anything else reads the app's data: completes an interrupted erase. */
  fun resumeIfPending(context: Context) {
    val app = context.applicationContext
    if (!File(app.noBackupFilesDir, MARKER).exists()) return
    val results = MessengerEraseMachine(AndroidEraseEnv(app, coreStarted = false)).resume() ?: return
    last = results
    LockLog.i("erase: completed at this start: ${results.step1}; ${results.step3}; ${results.step4}")
  }

  /** Called when the app leaves the foreground. */
  fun onBackground() {
    if (restartPending) Process.killProcess(Process.myPid())
  }

  private fun endProcessWhenAway() {
    val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    restartPending = true
    // Not in front: the process ends after a moment, so that the caller still gets the results
    if (!inFront) Thread({
      Thread.sleep(1500)
      Process.killProcess(Process.myPid())
    }, "erase-end").start()
  }

  private class AndroidEraseEnv(private val context: Context, private val coreStarted: Boolean = true) : MessengerEraseEnv {
    private val marker = File(context.noBackupFilesDir, MARKER)

    override fun writeMarker() {
      marker.parentFile?.mkdirs()
      marker.writeBytes(ByteArray(0))
    }

    override fun markerExists(): Boolean = marker.exists()

    override fun deleteMarker() {
      marker.delete()
    }

    override fun destroyKeys(): Boolean {
      // Nothing may start the core again: the flag first, committed
      try {
        HardLock.flags(context).keystoreCopyGone = true
      } catch (e: Throwable) {}
      val slotsGone = try {
        KeySlots(File(context.noBackupFilesDir, KeySlots.FILE_NAME), KeystoreChip(context)).destroy()
      } catch (e: Throwable) {
        false
      }
      val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
      ks.aliases().toList().forEach {
        try {
          ks.deleteEntry(it)
        } catch (e: Throwable) {
          LockLog.i("erase: a key alias could not be deleted: ${e.javaClass.simpleName}")
        }
      }
      context.getSharedPreferences(HardLock.APP_PREFS, Context.MODE_PRIVATE).edit()
        .remove(HardLock.PREF_DB_PASSPHRASE).remove(HardLock.PREF_DB_PASSPHRASE_IV).commit()
      val aliasesLeft = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.aliases().toList().size
      return slotsGone && aliasesLeft == 0
    }

    override fun coreRunning(): Boolean = coreStarted && chatModel.chatRunning.value == true && ChatController.hasChatCtrl()

    override fun connected(): Boolean {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
      val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
      return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    override fun deleteServerQueues(limitMs: Long): QueueResult = try {
      runBlocking {
        withTimeoutOrNull(limitMs) {
          val users = ChatController.listUsers(null)
          // The active user last: the core refuses it while another visible user exists
          users.sortedBy { it.user.activeUser }.forEach { ChatController.apiDeleteUser(it.user, delSMPQueues = true, viewPwd = null) }
          QueueResult.REQUESTED
        } ?: QueueResult.TIMEOUT
      }
    } catch (e: Throwable) {
      LockLog.i("erase: deleting the queues failed: ${e.javaClass.simpleName}")
      QueueResult.FAILED
    }

    override fun stopCore() {
      if (!coreStarted) return
      Roots.stopCoreAndCloseStore()
      try {
        WorkManager.getInstance(context).cancelAllWork()
        HardLock.cancelRestarts(context)
      } catch (e: Throwable) {
        LockLog.i("erase: stopping the work failed: ${e.javaClass.simpleName}")
      }
    }

    override fun eraseCalculatorHistory(): Boolean {
      // Without an evaluator in this process nothing of the history is open: step 3 deletes its file
      val evaluator = Evaluator.existingInstance() ?: return true
      // The history's eraser finishes on the main thread, so this step cannot wait for it there
      if (Looper.myLooper() == Looper.getMainLooper()) return false
      val cleared = CountDownLatch(1)
      Handler(Looper.getMainLooper()).post {
        try {
          evaluator.clearEverything()
        } finally {
          cleared.countDown()
        }
      }
      if (!cleared.await(5, TimeUnit.SECONDS)) return false
      // The history's indexes are stored with apply(): a commit after it waits for that write, so that
      // the file exists when step 3 clears the preferences and nothing is written after it
      context.getSharedPreferences(context.packageName + "_preferences", Context.MODE_PRIVATE).edit().commit()
      // Waits until the database is empty again (the history's eraser runs in the background)
      return try {
        evaluator.minIndex == ExpressionDB.MAXIMUM_MIN_INDEX && evaluator.maxIndex == 0L
      } catch (e: Throwable) {
        LockLog.i("erase: the calculator history was not erased: ${e.javaClass.simpleName}")
        false
      }
    }

    override fun deleteData(): Boolean {
      // The preferences: cleared in memory and on disk, so that no cached copy writes them back
      val prefsDir = File(context.dataDir, "shared_prefs")
      prefsDir.listFiles()?.filter { it.name.endsWith(".xml") }?.forEach { f ->
        val name = f.name.removeSuffix(".xml")
        try {
          context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
          context.deleteSharedPreferences(name)
        } catch (e: Throwable) {}
      }
      // Every other file and directory of the app, except the native libraries link and the marker
      val dataDir = context.dataDir
      dataDir.listFiles()?.filter { it.name != "lib" }?.forEach { child ->
        if (child == marker.parentFile) {
          child.listFiles()?.filter { it != marker }?.forEach { it.deleteRecursively() }
        } else {
          child.deleteRecursively()
        }
      }
      return remaining().isEmpty()
    }

    override fun remaining(): List<String> {
      val left = mutableListOf<String>()
      val aliases = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.aliases().toList()
      if (aliases.isNotEmpty()) left += "${aliases.size} key aliases"
      val dataDir = context.dataDir
      dataDir.walkTopDown().onEnter { !(it.parentFile == dataDir && it.name == "lib") }
        .filter { it != dataDir && !(it.parentFile == dataDir && it.name == "lib") && it != marker && it != marker.parentFile && it.isFile }
        .forEach { left += it.relativeTo(dataDir).path }
      return left
    }
  }
}

package chat.simplex.app.unlock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.WorkManager
import chat.simplex.app.MessagesFetcherWorker
import chat.simplex.app.SimplexApp
import chat.simplex.app.SimplexService
import chat.simplex.app.vault.Vault
import chat.simplex.common.model.ChatController
import chat.simplex.common.platform.chatCloseStore
import chat.simplex.common.platform.chatModel
import chat.simplex.common.views.helpers.DatabaseUtils
import com.jakewharton.processphoenix.ProcessPhoenix
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/** `lock_mode`: with HARD every lock is a hard lock; with SOFT one happens only on the explicit command. */
enum class LockMode(val value: String) {
  SOFT("soft"), HARD("hard");

  companion object {
    fun of(value: String?): LockMode = values().firstOrNull { it.value == value } ?: SOFT
  }
}

/** The two stored facts of the hard lock, apart from Android so that they can be tested. */
interface LockFlags {
  var mode: LockMode

  /**
   * The Keystore copy of the database key is gone by design: nothing starts the core until the
   * calculation gives the key back. Set before the copy is deleted.
   */
  var keystoreCopyGone: Boolean
}

class PrefsLockFlags(context: Context) : LockFlags {
  private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

  override var mode: LockMode
    get() = LockMode.of(prefs.getString(MODE, null))
    set(value) {
      prefs.edit().putString(MODE, value.value).commit()
    }

  override var keystoreCopyGone: Boolean
    get() = prefs.getBoolean(GONE, false)
    set(value) {
      prefs.edit().putBoolean(GONE, value).commit()
    }

  /** Wall clock time of the last hard lock end, to measure the visible gap of the restart. */
  var endedAtMs: Long
    get() = prefs.getLong(ENDED, 0L)
    set(value) {
      prefs.edit().putLong(ENDED, value).commit()
    }

  companion object {
    private const val FILE = "simplego_lock"
    private const val MODE = "lock_mode"
    private const val GONE = "keystore_copy_gone"
    private const val ENDED = "hard_lock_ended_ms"
  }
}

/** What the hard lock does to the phone, step by step; a fake in the tests. */
interface HardLockEnv {
  /** The key slots exist and the slot opens with the database key in use. */
  fun slotsKnownGood(): Boolean

  /** Stops the core and closes its store, and waits until it is closed. False if that did not work. */
  fun stopCoreAndCloseStore(): Boolean

  fun setKeystoreCopyGoneFlag()

  fun deleteKeystoreCopy()

  /** Stops the service, cancels the worker and the alarms that would restart it. */
  fun stopServiceAndWork()

  fun endProcess(foreground: Boolean)

  fun log(text: String)
}

/** The hard lock of the briefing, section 3, in its order. */
class HardLockMachine(private val env: HardLockEnv) {
  enum class Result { DONE, NO_SLOTS, STORE_NOT_CLOSED }

  fun run(foreground: Boolean): Result {
    if (!env.slotsKnownGood()) {
      env.log("hard lock refused: the key slots are not known good")
      return Result.NO_SLOTS
    }
    // 1. The core stops and the store is closed; nothing else happens before that
    if (!env.stopCoreAndCloseStore()) {
      env.log("hard lock stopped: the store could not be closed, the Keystore copy stays")
      return Result.STORE_NOT_CLOSED
    }
    // 2. The Keystore copy goes (the flag first, so that an interruption never starts the core)
    env.setKeystoreCopyGoneFlag()
    env.deleteKeystoreCopy()
    // 3. Nothing restarts the service
    env.stopServiceAndWork()
    // 4. No key stays in the memory of this process
    env.endProcess(foreground)
    return Result.DONE
  }
}

/** What the return of the key does on the phone; a fake in the tests. */
interface KeyReturnEnv {
  fun writeKeystoreCopy(key: String)

  /** This process holds the database key again: the restart paths may run. */
  fun keyInProcess()

  fun startCore(key: String)
}

/** The unlock of a hard locked messenger: slot A gave the key back (null: it did not). */
class KeyReturn(private val flags: LockFlags, private val env: KeyReturnEnv) {
  /** True if the messenger may open now. In soft mode the Keystore copy is written again, in hard mode it is not. */
  fun run(opened: OpenedSlot?): Boolean {
    if (opened == null) return false
    if (flags.mode == LockMode.SOFT) {
      env.writeKeystoreCopy(opened.databaseKey)
      flags.keystoreCopyGone = false
    }
    env.keyInProcess()
    env.startCore(opened.databaseKey)
    return true
  }
}

/**
 * Hard lock on the phone. [locked] is what every restart path asks: while the Keystore copy is gone and
 * this process has not been given the key back, nothing may start the core, show a notification or an error.
 */
object HardLock {
  private val running = AtomicBoolean(false)

  const val APP_PREFS = "chat.simplex.app.SIMPLEX_APP_PREFS"
  const val PREF_DB_PASSPHRASE = "EncryptedDBPassphrase"
  const val PREF_DB_PASSPHRASE_IV = "InitializationVectorDBPassphrase"

  // This process holds the database key again (an unlock with the calculation)
  @Volatile
  private var keyInProcess = false

  fun flags(context: Context): PrefsLockFlags = PrefsLockFlags(context.applicationContext)

  /** True while nothing may start the core. Reads one small preference; cheap and safe from any thread. */
  fun locked(context: Context): Boolean = isLocked(flags(context).keystoreCopyGone, keyInProcess)

  /** The one rule: locked while the Keystore copy is gone and this process has no key. */
  fun isLocked(keystoreCopyGone: Boolean, keyInProcess: Boolean): Boolean = !keyInProcess && keystoreCopyGone

  fun keyReturned() {
    keyInProcess = true
  }

  /** On every lock in hard mode, and on the explicit command. */
  fun requestIfHardMode(context: Context) {
    val f = flags(context)
    if (f.mode != LockMode.HARD) return
    // Already hard locked in this process (the calculator only): nothing to do
    if (!keyInProcess && f.keystoreCopyGone && chatController().getChatCtrl() == null) return
    request(context)
  }

  /** Runs the hard lock on a thread of its own; the process ends at its end. */
  fun request(context: Context) {
    if (!running.compareAndSet(false, true)) return
    val app = context.applicationContext
    // Checked here, on the caller's thread, while the session key of the unlock is still in memory
    val known = Unlock.store.sessionHoldsKey(DatabaseUtils.ksDatabasePassword.get())
    val foreground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    Thread({
      try {
        HardLockMachine(AndroidHardLockEnv(app, known)).run(foreground)
      } catch (e: Throwable) {
        LockLog.i("hard lock failed: ${e.javaClass.simpleName}")
      } finally {
        running.set(false)
      }
    }, "hardlock").start()
  }

  private fun chatController(): ChatController = ChatController

  private class AndroidHardLockEnv(private val context: Context, private val known: Boolean) : HardLockEnv {
    private val flags = PrefsLockFlags(context)

    // The slot held the key in use at the last unlock (compared and resealed there)
    override fun slotsKnownGood(): Boolean = known

    override fun stopCoreAndCloseStore(): Boolean {
      return try {
        GroupsLeaving.stop()
        // The Vault's keys go with the store
        Vault.close()
        runBlocking {
          var waited = 0
          while (chatModel.ctrlInitInProgress.value && waited < 30_000) {
            delay(50)
            waited += 50
          }
        }
        val controller = ChatController
        if (chatModel.chatRunning.value == true) runBlocking { controller.apiStopChat() }
        val ctrl = controller.getChatCtrl()
        if (ctrl != null && ctrl != -1L) chatCloseStore(ctrl)
        chat.simplex.common.simplego.apps.SgApps.reset()
        true
      } catch (e: Throwable) {
        LockLog.i("hard lock: stopping the core failed: ${e.javaClass.simpleName}")
        false
      }
    }

    override fun setKeystoreCopyGoneFlag() {
      flags.keystoreCopyGone = true
      keyInProcess = false
    }

    override fun deleteKeystoreCopy() {
      DatabaseUtils.ksDatabasePassword.remove()
      // The preferences of the copy are written with apply(), which a process that ends at once loses:
      // the removal is committed here, so that no stale ciphertext of the copy stays on the disk
      context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE).edit()
        .remove(PREF_DB_PASSPHRASE).remove(PREF_DB_PASSPHRASE_IV).commit()
      // The tag of the copy's root goes with it
      CopyTag.clear(context)
    }

    override fun stopServiceAndWork() {
      SimplexService.safeStopService()
      cancelRestarts(context)
    }

    override fun endProcess(foreground: Boolean) {
      // The lock cleared the calculator's history; the process waits until that is on disk (B29)
      if (!CalculatorHistory.clearAndWait(context, 3)) LockLog.i("hard lock: the calculator history was not confirmed clear")
      flags.endedAtMs = System.currentTimeMillis()
      LockLog.i("hard lock: process ends, foreground=$foreground")
      if (foreground) {
        // The calculator, the launcher activity, is in front again after the restart
        ProcessPhoenix.triggerRebirth(context)
      } else {
        Process.killProcess(Process.myPid())
      }
    }

    override fun log(text: String) {
      LockLog.i("hard lock: $text")
    }
  }

  /** The worker, the alarm and the notifications that would bring the service back. */
  fun cancelRestarts(context: Context) {
    val work = WorkManager.getInstance(context)
    work.cancelUniqueWork(SimplexService.SERVICE_START_WORKER_WORK_NAME_PERIODIC)
    work.cancelUniqueWork(SimplexService.WORK_NAME_ONCE)
    MessagesFetcherWorker.cancelAll(withLog = false)
    val restart = Intent(context, SimplexService::class.java).also { it.setPackage(context.packageName) }
    val pending = PendingIntent.getService(context, 1, restart, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
    if (pending != null) {
      (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
      pending.cancel()
    }
    SimplexService.cancelPassphraseNotification()
  }
}

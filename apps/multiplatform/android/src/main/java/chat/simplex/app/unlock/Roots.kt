package chat.simplex.app.unlock

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import chat.simplex.app.model.NtfManager
import chat.simplex.app.vault.Vault
import chat.simplex.common.model.ChatController
import chat.simplex.common.model.Profile
import chat.simplex.common.model.clear
import chat.simplex.common.model.clearAndNotify
import chat.simplex.common.platform.chatCloseStore
import chat.simplex.common.platform.chatInitTemporaryDatabase
import chat.simplex.common.platform.chatModel
import chat.simplex.common.platform.initChatController
import chat.simplex.common.platform.showStartChatAfterRestartAlert
import chat.simplex.common.simplego.SimpleGoProfileRoot
import chat.simplex.common.simplego.SimpleGoRootStorage
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.views.helpers.DBMigrationResult
import chat.simplex.common.views.helpers.DatabaseUtils
import chat.simplex.common.views.helpers.MigrationConfirmation
import chat.simplex.common.views.helpers.withLongRunningApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The core's side of [RootDatabases]: a temporary controller on the root's prefix, closed again at once. */
object CoreRootDatabases : RootDatabases {
  override fun create(prefix: String, key: String, profileName: String?): Boolean {
    val (res, ctrl) = try {
      chatInitTemporaryDatabase(prefix, key, MigrationConfirmation.YesUp)
    } catch (e: Throwable) {
      LockLog.i("roots: a database set could not be created: ${e.javaClass.simpleName}")
      return false
    }
    try {
      if (res != DBMigrationResult.OK || ctrl == null || ctrl == -1L || ctrl == 0L) return false
      if (profileName != null) {
        val user = runBlocking { ChatController.apiCreateActiveUser(null, Profile(profileName, "", null, null), ctrl = ctrl) }
        if (user == null) return false
      }
      return true
    } finally {
      if (ctrl != null && ctrl != -1L && ctrl != 0L) {
        try {
          chatCloseStore(ctrl)
        } catch (e: Throwable) {
          LockLog.i("roots: closing a temporary store failed: ${e.javaClass.simpleName}")
        }
      }
    }
  }

  override fun randomKey(): String = DatabaseUtils.randomDatabasePassword()
}

/**
 * Which root the Keystore copy of the database key belongs to, sealed with the Keystore key of that
 * copy (alias `databasePassword`), so it says nothing to whoever cannot use the copy itself, and is
 * unreadable once the copy's key is deleted. Only a hint: a start that finds the hint wrong tries the
 * other root.
 */
object CopyTag {
  private const val PREFS = "simplego_lock"
  private const val TAG = "keystore_copy_tag"
  private const val ALIAS = "databasePassword"

  private fun key(): SecretKey? = try {
    (KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
  } catch (e: Exception) {
    null
  }

  fun write(context: Context, root: Int) {
    val k = key() ?: return
    try {
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.ENCRYPT_MODE, k)
      val ct = cipher.doFinal(byteArrayOf(root.toByte()))
      val stored = Base64.encodeToString(cipher.iv + ct, Base64.NO_WRAP)
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(TAG, stored).commit()
    } catch (e: Exception) {
      LockLog.i("roots: the copy tag could not be written: ${e.javaClass.simpleName}")
    }
  }

  fun read(context: Context): Int? {
    val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TAG, null) ?: return null
    val k = key() ?: return null
    return try {
      val bytes = Base64.decode(stored, Base64.NO_WRAP)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
      val plain = cipher.doFinal(bytes.copyOfRange(12, bytes.size))
      plain[0].toInt().takeIf { it in 0 until ProfileRoots.ROOTS }
    } catch (e: Exception) {
      null
    }
  }

  fun clear(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(TAG).commit()
  }
}

/**
 * The two storage roots on the phone ([ProfileRoots]) and the one the core uses. The root in use is
 * kept in memory only; at a start the Keystore copy of the key decides it ([CopyTag], then a try).
 */
object Roots {
  lateinit var layout: ProfileRoots
    private set

  private lateinit var appContext: Context

  private val maintenance = Executors.newSingleThreadExecutor { r -> Thread(r, "roots").apply { isDaemon = true } }

  /** The root the core uses or last used in this process. */
  @Volatile
  var current: Int = 0
    private set

  /** Elapsed time of the last "=" that opened a slot, for the timing log of a non-release build. */
  @Volatile
  var equalsAt: Long = 0L

  fun install(context: Context) {
    appContext = context.applicationContext
    layout = ProfileRoots(appContext.dataDir, CoreRootDatabases)
    Vault.install(layout)
    // Upstream's delete of the database (settings, self-destruct, import) removes only the root in use, its Vault closed first
    SimpleGoRootStorage.deleteOpenRoot = {
      Vault.close()
      SgFavourites.forget()
      layout.deleteDatabase(current)
    }
  }

  fun isInstalled(): Boolean = ::layout.isInitialized

  fun select(root: Int) {
    current = root
    SimpleGoProfileRoot.name = ProfileRoots.NAMES[root]
  }

  /**
   * The start of the app (instead of upstream's initChatControllerOnStart): with a Keystore copy of a
   * key, the root that the copy opens; without one, upstream's start of root 0 (a new installation).
   */
  fun startOnLaunch() {
    withLongRunningApi {
      val appPrefs = ChatController.appPrefs
      val key = if (appPrefs.storeDBPassphrase.get()) DatabaseUtils.ksDatabasePassword.get() else null
      val restartAlert = appPrefs.chatStopped.get() && appPrefs.storeDBPassphrase.get() && key != null
      val startChat: () -> CompletableDeferred<Boolean> = if (restartAlert) ::showStartChatAfterRestartAlert else { { CompletableDeferred(true) } }
      if (key.isNullOrEmpty()) {
        select(0)
        initChatController(startChat = startChat)
        return@withLongRunningApi
      }
      val first = CopyTag.read(appContext) ?: 0
      select(first)
      loadApps(first, key)
      initChatController(useKey = key, startChat = startChat)
      if (chatModel.chatDbStatus.value is DBMigrationResult.ErrorNotADatabase && layout.hasDatabase(1 - first)) {
        LockLog.i("roots: the copy did not open the first root tried, trying the other")
        select(1 - first)
        loadApps(1 - first, key)
        initChatController(useKey = key, startChat = startChat)
        if (chatModel.chatDbStatus.value == DBMigrationResult.OK) CopyTag.write(appContext, current)
      }
      if (chatModel.chatDbStatus.value == DBMigrationResult.OK) {
        afterOpen(current, key)
        // A start in Standby: the calculator's hint of the root (B34)
        try {
          StandbyHints.started(DockSettings.assignmentOf(layout, current, key).hint, DockSettings.mutedOf(layout, current, key))
        } catch (e: Exception) {
          LockLog.i("roots: the hint was not read: ${e.javaClass.simpleName}")
        }
      }
    }
  }

  /** B35b: which Apps are on in [root], known before its core starts: an App that is off announces nothing. */
  private fun loadApps(root: Int, key: String) {
    try {
      SgApps.load(AppSettings.recordOf(layout, root, key))
    } catch (e: Exception) {
      SgApps.reset()
      LockLog.i("roots: the Apps were not read: ${e.javaClass.simpleName}")
    }
  }

  /**
   * B34: Mute of the root the core runs on, read with the key it runs on: the open session's, or in
   * Standby the Keystore copy's. False where no key is at hand (hard locked: nothing runs then).
   */
  fun coreMuted(): Boolean {
    val sessionKey = if (Unlock.store.sessionRoot() == current) Unlock.store.sessionKey() else null
    val key = sessionKey ?: DatabaseUtils.ksDatabasePassword.get() ?: return false
    return DockSettings.mutedOf(layout, current, key)
  }

  /** [coreMuted] for the service and the workers, which ask it before they start anything. */
  fun mutedNow(): Boolean = try {
    isInstalled() && coreMuted()
  } catch (e: Throwable) {
    false
  }

  /**
   * Opens root [root] with [key] after a correct calculation: the Keystore copy of the other key goes
   * (the flag first, so that an interruption starts nothing), the screen shows no chat of the other root,
   * and on a worker thread the core stops, closes its store and starts on [root]. In soft mode the
   * Keystore copy is then the key of [root]. Returns at once; the messenger opens while the core starts.
   */
  fun open(root: Int, key: String, flags: LockFlags) {
    flags.keystoreCopyGone = true
    removeKeystoreCopy()
    clearOtherRootFromScreen()
    val ret = KeyReturn(flags, object : KeyReturnEnv {
      override fun writeKeystoreCopy(key: String) {
        DatabaseUtils.ksDatabasePassword.set(key)
        // The copy's preferences are written with apply(): committed here with the tag
        CopyTag.write(appContext, root)
      }

      override fun keyInProcess() = HardLock.keyReturned()

      override fun startCore(key: String) {
        withLongRunningApi {
          withContext(Dispatchers.IO) { stopCoreAndCloseStore() }
          select(root)
          loadApps(root, key)
          initChatController(useKey = key)
          if (equalsAt != 0L) LockLog.i("unlock: the core is ready ${SystemClock.elapsedRealtime() - equalsAt} ms after =")
          if (chatModel.chatDbStatus.value == DBMigrationResult.OK) afterOpen(root, key)
        }
      }
    })
    val opened = OpenedSlot(key, ByteArray(0), root)
    ret.run(opened)
  }

  /** Removes the Keystore copy and commits the removal of its stored ciphertext (as the hard lock does). */
  fun removeKeystoreCopy() {
    DatabaseUtils.ksDatabasePassword.remove()
    appContext.getSharedPreferences(HardLock.APP_PREFS, Context.MODE_PRIVATE).edit()
      .remove(HardLock.PREF_DB_PASSPHRASE).remove(HardLock.PREF_DB_PASSPHRASE_IV).commit()
    CopyTag.clear(appContext)
  }

  /** Closes the Vault, stops the core and closes its store, after a start in progress; true if nothing is open afterwards. */
  fun stopCoreAndCloseStore(): Boolean = try {
    GroupsLeaving.stop()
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
    chatModel.chatRunning.value = false
    val ctrl = controller.getChatCtrl()
    if (ctrl != null && ctrl != -1L) chatCloseStore(ctrl)
    controller.setChatCtrl(null)
    SgApps.reset()
    true
  } catch (e: Throwable) {
    LockLog.i("roots: stopping the core failed: ${e.javaClass.simpleName}")
    false
  }

  /** Nothing of the root that was open stays on screen or in a notification while the other one starts. */
  private fun clearOtherRootFromScreen() {
    try {
      NtfManager.cancelAllNotifications()
    } catch (e: Throwable) {
      LockLog.i("roots: notifications not cancelled: ${e.javaClass.simpleName}")
    }
    // The favourites of the root that opens wait for its own conversations (B35c)
    SgFavourites.chatsGone()
    chatModel.chatDbStatus.value = null
    chatModel.chatDbEncrypted.value = null
    chatModel.localUserCreated.value = null
    chatModel.currentUser.value = null
    chatModel.users.clear()
    chatModel.chatId.value = null
    chatModel.terminalItems.value = listOf()
    chatModel.chatsContext.chatItems.clearAndNotify()
    chatModel.chatsContext.chats.clear()
    chatModel.chatsContext.popChatCollector.clear()
    chatModel.secondaryChatsContext.value?.chatItems?.clearAndNotify()
    chatModel.secondaryChatsContext.value?.chats?.clear()
    chatModel.secondaryChatsContext.value?.popChatCollector?.clear()
  }

  /**
   * After root [root] opened with [key], on a worker thread: the root's Vault opens, a removal of its groups
   * that was cut short goes on, the root gets its record if it has none, a pending erase of the other
   * root is finished, otherwise the other root is made present (an unused root where there is none, for
   * example after the update to two roots; the Vault shape of both roots is made at the same moment).
   */
  fun afterOpen(root: Int, key: String) {
    maintenance.execute {
      Vault.open(root, key)
      GroupsLeaving.start(root, key)
      try {
        val t0 = SystemClock.elapsedRealtime()
        val outcome = RootMaintenance(layout, Unlock.slots).afterOpen(root, key) {
          // Within the session the flag of the open slot goes back to keep, so the next opening erases nothing again
          if (Unlock.store.sessionRoot() == root) Unlock.store.resealSessionFlag(KeySlots.FLAG_KEEP)
        }
        if (outcome == RootMaintenance.Outcome.OTHER_ERASED) LockLog.i("roots: the other root was erased in ${SystemClock.elapsedRealtime() - t0} ms")
      } catch (e: Throwable) {
        LockLog.i("roots: maintenance failed: ${e.javaClass.simpleName}")
      }
    }
  }

  /**
   * Effect `erase`, step 1, before root [opened] opens: the other slot gets random bytes and the
   * Keystore copy goes, both committed; then the opened root records that the other root is to be erased.
   */
  fun eraseOtherFirst(opened: OpenedSlot, flags: LockFlags) {
    RootMaintenance(layout, Unlock.slots).eraseOtherFirst(opened, object : RootMaintenance.FirstStepEnv {
      override fun setCopyGoneFlag() {
        flags.keystoreCopyGone = true
      }

      override fun removeKeystoreCopy() = this@Roots.removeKeystoreCopy()
    })
    LockLog.i("roots: the other slot is random and the copy is gone")
  }

  /** The names of every file and directory of the app's data directory below [dir], for the test entry. */
  fun listing(dir: File = appContext.dataDir): List<String> =
    dir.walkTopDown().onEnter { !(it.parentFile == dir && it.name == "lib") }.filter { it != dir && !(it.parentFile == dir && it.name == "lib") }.map {
      it.relativeTo(dir).path + if (it.isDirectory) "/" else " ${it.length()}"
    }.toList()
}

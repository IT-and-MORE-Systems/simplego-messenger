package chat.simplex.app.unlock

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import chat.simplex.app.vault.Vault
import chat.simplex.app.vault.VaultException
import chat.simplex.app.vault.VaultTestEntry
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit

/**
 * Delivery commands, answered only for the adb shell (and root):
 *
 *   adb shell content write --uri content://<application id>.activation/file < activation.sxact
 *   adb shell content call --uri content://<application id>.activation --method activate --arg <code>
 *   adb shell content call --uri content://<application id>.activation --method status
 *
 * `content write` keeps an activation file (at most 64 KiB) encrypted as the pending file; a new
 * write replaces it. `activate` imports the pending file with the code, or without one stores the
 * record of the activation code alone, while the setup is not done. `status` returns
 * `activation=yes|no`, `setup=done|open` and `support_optional=yes`. Every other caller gets a
 * SecurityException; there is no query, insert, update or delete, and no read of the file.
 */
class ActivationProvider : ContentProvider() {
  override fun onCreate(): Boolean = true

  override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
    if (!ActivationCommands.isShellCaller(Binder.getCallingUid())) throw SecurityException("not allowed")
    val context = context ?: throw IllegalStateException("no context")
    val commands = ActivationCommands(
      Activation.store(context),
      pending = ActivationFiles.pending(context),
      importer = { ActivationFiles.importer(context) },
      clearImport = {
        ActivationFiles.configStore(context).clear()
        ImportedActivation.forget()
      },
      awaitWrite = ::awaitWrite,
    ) { Activation.setupDone(context) }
    val result = Bundle()
    when (method) {
      ActivationCommands.METHOD_ACTIVATE -> result.putString(ActivationCommands.RESULT, commands.activate(arg))
      ActivationCommands.METHOD_STATUS -> {
        commands.status().forEach { (k, v) -> result.putString(k, v) }
        testEntry(context).status().forEach { (k, v) -> result.putString(k, v) }
        profileEntry(context).status().forEach { (k, v) -> result.putString(k, v) }
        vaultEntry(context).status().forEach { (k, v) -> result.putString(k, v) }
      }
      else -> {
        val strings = extras?.keySet()?.associateWith { extras.get(it)?.toString() ?: "" } ?: emptyMap()
        val answer = testEntry(context).handle(method, arg) ?: profileEntry(context).handle(method, strings)
          ?: vaultEntry(context).handle(method, arg, strings) ?: homeEntry().handle(method, arg)
        result.putString(ActivationCommands.RESULT, answer ?: ActivationCommands.ERROR_METHOD)
      }
    }
    return result
  }

  // Debug and staging builds only, as the lock's test entry; the methods that change something wait until the app is ready
  private fun profileEntry(context: android.content.Context): ProfileTestEntry {
    val emergency = {
      Unlock.awaitReady()
      EmergencyCalculation(Unlock.slots, Roots.layout, session = {
        val root = Unlock.store.sessionRoot()
        val key = Unlock.store.sessionKey()
        if (UnlockState.isUnlocked && root != null && key != null) OpenRoot(root, key) else null
      }, log = { LockLog.i(it) })
    }
    return ProfileTestEntry(
      enabled = LockTestEntry.enabled(chat.simplex.app.BuildConfig.BUILD_TYPE),
      unlocked = { UnlockState.isUnlocked },
      emergencySet = { code, name, effect -> emergency().set(code, name, effect) { CoreRootDatabases.randomKey() } },
      emergencyEffect = { code, effect -> emergency().setEffect(code, effect) },
      emergencyRemove = { emergency().remove() },
      emergencyStatus = { emergency().status() },
      eraseMessenger = {
        Unlock.awaitReady()
        // The erase ends the process right after it: the results stay for `status` in a file of this test entry
        MessengerErase.run(context).also {
          try {
            EraseTestResults.write(context.noBackupFilesDir, it)
          } catch (e: Exception) {}
        }
      },
      // The provider can be called while the application is still starting: only files and memory here
      openRoot = { if (HardLock.locked(context)) null else Roots.current },
      rootsOk = { ProfileRoots(context.dataDir, CoreRootDatabases).bothComplete() },
      lastErase = { MessengerErase.last ?: EraseTestResults.read(context.noBackupFilesDir) },
      listing = { Roots.listing(context.dataDir) },
    )
  }

  // Debug and staging builds only, as the lock's test entry (B29): the Vault of the open root
  private fun vaultEntry(context: android.content.Context): VaultTestEntry {
    val session = {
      val root = Unlock.store.sessionRoot()
      val key = Unlock.store.sessionKey()
      if (UnlockState.isUnlocked && root != null && key != null) OpenRoot(root, key) else null
    }
    return VaultTestEntry(
      enabled = LockTestEntry.enabled(chat.simplex.app.BuildConfig.BUILD_TYPE),
      ready = { Unlock.awaitReady() },
      unlocked = { UnlockState.isUnlocked },
      copySetting = { Vault.CopySetting(Roots.layout, session) },
      save = { contactId, itemId, section, folder ->
        val found = kotlinx.coroutines.runBlocking {
          chat.simplex.common.model.ChatController.apiGetChatItemInfo(null, chat.simplex.common.model.ChatType.Direct, contactId, null, itemId)
        } ?: throw VaultException("no such chat item")
        val chat = chat.simplex.common.platform.chatModel.getChat("@$contactId")?.chatInfo ?: throw VaultException("no such conversation")
        Vault.save(chat, found.first, section, folder)
      },
    )
  }

  // Debug and staging builds only, as the lock's test entry (B35b): the text size and the creation of a group
  private fun homeEntry() = HomeTestEntry(
    enabled = LockTestEntry.enabled(chat.simplex.app.BuildConfig.BUILD_TYPE),
    unlocked = { Unlock.awaitReady(); UnlockState.isUnlocked },
    setTextStep = { step -> TextStepSetting(Roots.layout, Unlock::openRoot).set(step).also { if (it) Unlock.redrawMessenger() } },
    createGroup = {
      android.os.Handler(android.os.Looper.getMainLooper()).post {
        val model = chat.simplex.common.platform.chatModel
        chat.simplex.common.views.helpers.ModalManager.start.showCustomModal { close ->
          chat.simplex.common.views.newchat.AddGroupView(model, null, close, close)
        }
      }
    },
  )

  // Debug and staging builds only; a release build answers none of these methods and reports none of these keys
  private fun testEntry(context: android.content.Context) = LockTestEntry(
    enabled = LockTestEntry.enabled(chat.simplex.app.BuildConfig.BUILD_TYPE),
    flags = HardLock.flags(context),
    hardLock = { Unlock.awaitReady(); HardLock.request(context) },
    hardLocked = { HardLock.locked(context) },
    // The provider can be called while the application is still starting: nothing here uses what its onCreate sets up
    chipKind = { KeystoreChip(context).kind },
    slotsOk = { KeySlots(java.io.File(context.noBackupFilesDir, KeySlots.FILE_NAME), KeystoreChip(context)).isWellFormed() },
    // The copy is present if its Keystore key or its stored ciphertext is
    keystoreCopyPresent = {
      val stored = context.getSharedPreferences(HardLock.APP_PREFS, android.content.Context.MODE_PRIVATE).getString(HardLock.PREF_DB_PASSPHRASE, null)
      (stored != null && stored != "----------------------") ||
        java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias("databasePassword")
    },
    // The old Argon2id record: its file or its Keystore key
    oldRecordPresent = {
      java.io.File(context.noBackupFilesDir, Unlock.UNLOCK_CODE_FILE).isFile ||
        java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(KeystoreRecordCipher.UNLOCK_CODE_ALIAS)
    },
  )

  /**
   * `content write` of [FILE_PATH] in mode `w` only. The shell writes into a pipe; a worker
   * thread reads it to its end and keeps it as the pending file ([PendingActivationFile]).
   */
  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    if (!ActivationCommands.isShellCaller(Binder.getCallingUid())) throw SecurityException("not allowed")
    if (uri.path != FILE_PATH) throw FileNotFoundException("unknown path")
    if (mode != "w") throw FileNotFoundException("only mode w")
    val context = context ?: throw IllegalStateException("no context")
    val pending = ActivationFiles.pending(context)
    val (read, write) = ParcelFileDescriptor.createReliablePipe()
    val worker = Thread({
      try {
        ParcelFileDescriptor.AutoCloseInputStream(read).use { pending.write(it) }
      } catch (e: Exception) {
        // Nothing kept: the write is incomplete; the shell sees the broken pipe
        pending.clear()
      }
    }, "activation-file")
    synchronized(ActivationProvider) { writer = worker }
    worker.start()
    return write
  }

  // `activate` right after `content write` waits until the file is kept
  private fun awaitWrite() {
    val w = synchronized(ActivationProvider) { writer } ?: return
    w.join(TimeUnit.SECONDS.toMillis(WRITE_WAIT_SECONDS))
  }

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? =
    throw UnsupportedOperationException()

  override fun getType(uri: Uri): String? = null

  override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
    throw UnsupportedOperationException()

  companion object {
    const val FILE_PATH = "/file"
    private const val WRITE_WAIT_SECONDS = 10L

    private var writer: Thread? = null
  }
}

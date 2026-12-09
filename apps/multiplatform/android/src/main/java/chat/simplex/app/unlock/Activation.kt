package chat.simplex.app.unlock

import chat.simplex.common.simplego.unlock.CalculatorCode
import android.content.Context
import android.os.Process
import java.io.File

/**
 * The activation code is stored at delivery with one adb command (see [ActivationProvider]).
 * Only its Argon2id record is kept, in the same design as the unlock code but with its own
 * file and Keystore key. Typing the activation code and "=" in the calculator starts the
 * setup; without a stored activation code the app is only a calculator.
 */
object Activation {
  const val FILE = "activation_code.bin"
  const val KEY_ALIAS = "activation_code_record"

  fun cipher(context: Context) = KeystoreRecordCipher(context, KEY_ALIAS)

  fun store(context: Context) =
    UnlockCodeStore(File(context.noBackupFilesDir, FILE), cipher(context), isValid = CalculatorCode::isActivationCode)

  /** The setup is done once an unlock code is stored; installs that already have one count as done. */
  fun setupDone(context: Context): Boolean =
    File(context.noBackupFilesDir, KeySlots.FILE_NAME).isFile || File(context.noBackupFilesDir, Unlock.UNLOCK_CODE_FILE).isFile
}

/**
 * The delivery commands of [ActivationProvider], without Android types.
 * The activation code is never logged and never returned.
 *
 * With a file written over adb before ([pending], `content write`), `activate` imports that file
 * with the code ([importer]) and stores the code record only after a successful import; a wrong
 * code is answered after about 2 seconds and the file stays for the next attempt. A file refused
 * in steps 1 to 3 (its form, its key or its signature) is deleted at once: it can never be
 * accepted, and the next `activate` without a new file is the code-only activation. Without a file,
 * `activate` is the code-only activation as before, and an earlier import is dropped
 * ([clearImport]): only a code-only activation uses the built-in servers and support contact.
 */
class ActivationCommands(
  private val store: UnlockCodeStore,
  private val pending: PendingActivationFile? = null,
  private val importer: (() -> ActivationFileImport)? = null,
  private val clearImport: () -> Unit = {},
  private val awaitWrite: () -> Unit = {},
  private val setupDone: () -> Boolean,
) {
  /** Stores the record of [arg] while the setup is not done; a second call replaces it. */
  fun activate(arg: String?): String {
    if (setupDone()) return ERROR_SETUP_DONE
    val code = CalculatorCode.normalize(arg ?: "")
    if (!CalculatorCode.isActivationCode(code)) return ERROR_FORMAT
    awaitWrite()
    when (val state = pending?.state() ?: PendingActivationFile.State.None) {
      is PendingActivationFile.State.None -> {}
      is PendingActivationFile.State.TooLarge -> {
        pending?.clearRefusal()
        return ERROR_FILE_TOO_LARGE
      }
      is PendingActivationFile.State.Unreadable -> return ERROR_FILE_UNREADABLE
      is PendingActivationFile.State.Pending -> return activateWithFile(state.bytes, code)
    }
    return try {
      clearImport()
      store.setCode(code)
      OK
    } catch (e: Exception) {
      ERROR_STORE
    }
  }

  private fun activateWithFile(file: ByteArray, code: String): String {
    val refusal = try {
      val import = importer?.invoke() ?: return ERROR_STORE
      import.import(file, code)
    } finally {
      file.fill(0)
    }
    if (refusal == null) {
      pending?.clear()
      return OK
    }
    // Only a file with a valid signature stays pending for another code
    if (refusal.problem == ImportProblem.NOT_ISSUED) pending?.clear()
    return when (refusal.problem) {
      ImportProblem.WRONG_CODE -> ERROR_WRONG_CODE
      ImportProblem.NOT_ISSUED -> "$ERROR_NOT_ISSUED (${refusal.reason}: ${refusal.detail})"
      ImportProblem.DESKTOP_FILE -> ERROR_DESKTOP_FILE
      ImportProblem.NEEDS_NEWER_APP -> "$ERROR_NEWER_APP (${refusal.detail})"
      ImportProblem.UNUSABLE -> "$ERROR_UNUSABLE (${refusal.reason}: ${refusal.detail})"
      ImportProblem.NOT_STORED -> ERROR_STORE
    }
  }

  /** The keys `sxprov deliver` reads. No `file_import`: that comes with section 12 (B22). */
  fun status(): Map<String, String> = linkedMapOf(
    "activation" to if (store.hasCode()) "yes" else "no",
    "setup" to if (setupDone()) "done" else "open",
    "support_optional" to "yes",
  )

  companion object {
    const val METHOD_ACTIVATE = "activate"
    const val METHOD_STATUS = "status"
    const val RESULT = "result"
    const val OK = "ok"
    const val ERROR_SETUP_DONE = "error: the setup is already done"
    const val ERROR_FORMAT = "error: the activation code must be 6 digits, an operator (+ - * / or x :) and 6 digits, each number starting with 1 to 9"
    const val ERROR_STORE = "error: the activation code could not be stored"
    const val ERROR_METHOD = "error: unknown method"
    const val ERROR_WRONG_CODE = "error: the code does not match this file"
    const val ERROR_NOT_ISSUED = "error: this file was not issued by IT & MORE Systems"
    const val ERROR_DESKTOP_FILE = "error: this file is for the desktop app"
    const val ERROR_NEWER_APP = "error: this file needs a newer version of the app"
    const val ERROR_UNUSABLE = "error: this file cannot be used to activate this app"
    const val ERROR_FILE_TOO_LARGE = "error: the activation file was larger than 64 KiB and was not kept; nothing was activated"
    const val ERROR_FILE_UNREADABLE = "error: the activation file written before cannot be read; write it again"

    private const val ROOT_UID = 0

    /** Only the adb shell and root may call the provider. */
    fun isShellCaller(uid: Int): Boolean = uid == Process.SHELL_UID || uid == ROOT_UID
  }
}

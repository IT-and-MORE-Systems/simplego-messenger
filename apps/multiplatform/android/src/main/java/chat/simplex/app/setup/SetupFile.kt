package chat.simplex.app.setup

import android.content.Context
import android.net.Uri
import chat.simplex.app.TAG
import chat.simplex.app.setup.SetupSession.Page
import chat.simplex.app.unlock.ActivationFileImport
import chat.simplex.app.unlock.ActivationFiles
import chat.simplex.app.unlock.ImportProblem
import chat.simplex.app.unlock.PendingActivationFile
import chat.simplex.common.platform.Log
import chat.simplex.common.simplego.unlock.CalculatorCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The file mode of the setup assistant (self-installation): the customer typed the activation
 * code in the calculator, then chooses the activation file here. The signature is checked first
 * (steps 1 to 3); only a file that passes gets the code from the calculator, with no second
 * entry. A wrong code leads to the code entry ([Page.FILE_CODE]) after about 2 seconds. Nothing is
 * written before the import succeeded; then the setup continues as after today's activation.
 */
object SetupFile {
  /** A file chosen in the system picker. */
  fun chosen(context: Context, uri: Uri) {
    if (!SetupSession.fileMode) return
    SetupSession.page.value = Page.WORKING
    SetupSession.scope.launch {
      val bytes = withContext(Dispatchers.IO) { read(context, uri) }
      if (!SetupSession.fileMode) return@launch
      if (bytes == null) {
        show(null, unreadable = true)
        return@launch
      }
      val checked = withContext(Dispatchers.Default) {
        try {
          importer(context).check(bytes)
        } finally {
          bytes.fill(0)
        }
      }
      if (!SetupSession.fileMode) return@launch
      when (checked) {
        is ActivationFileImport.Checked.Refused -> {
          SetupSession.verifiedFile = null
          show(checked.refusal.problem)
        }
        is ActivationFileImport.Checked.Verified -> {
          SetupSession.verifiedFile = checked.file
          val code = SetupSession.fileCode()
          if (code == null) {
            SetupSession.fileProblem.value = null
            SetupSession.page.value = Page.FILE_CODE
          } else {
            tryCode(context, code)
          }
        }
      }
    }
  }

  /** The code from the calculator, or typed on the code entry, on the verified file. */
  fun tryCode(context: Context, code: String) {
    val file = SetupSession.verifiedFile ?: return
    SetupSession.page.value = Page.WORKING
    SetupSession.scope.launch {
      // Argon2id and the delay after a wrong code: never on the main thread
      val refusal = withContext(Dispatchers.Default) { importer(context).open(file, code) }
      if (refusal == null) {
        SetupSession.fileImported()
        return@launch
      }
      if (!SetupSession.fileMode) return@launch
      if (refusal.problem == ImportProblem.WRONG_CODE) {
        SetupSession.fileProblem.value = ImportProblem.WRONG_CODE
        SetupSession.page.value = Page.FILE_CODE
      } else {
        Log.i(TAG, "SetupFile: file not imported: ${refusal.problem}")
        SetupSession.verifiedFile = null
        show(refusal.problem)
      }
    }
  }

  // Back on the file page with the reason
  private fun show(problem: ImportProblem?, unreadable: Boolean = false) {
    SetupSession.fileProblem.value = problem
    SetupSession.fileUnreadable.value = unreadable
    SetupSession.page.value = Page.FILE
  }

  private fun importer(context: Context) = ActivationFiles.importer(context.applicationContext)

  // At most one byte more than the format allows, so that the core refuses a larger file (step 1)
  private fun read(context: Context, uri: Uri): ByteArray? =
    try {
      context.contentResolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(PendingActivationFile.MAX_BYTES + 1)
        var n = 0
        while (n < buffer.size) {
          val r = input.read(buffer, n, buffer.size - n)
          if (r < 0) break
          n += r
        }
        buffer.copyOf(n).also { buffer.fill(0) }
      }
    } catch (e: Exception) {
      Log.e(TAG, "SetupFile: cannot read the file: ${e.javaClass.simpleName}")
      null
    }
}

/**
 * The input of the code entry in file mode: digits and one operator, mapped as the calculator
 * maps them ([CalculatorCode.normalize]: x and * multiply, : and / divide). Only what can still
 * become an activation code is taken: the first number with up to six digits (first digit 1 to
 * 9), the operator after six digits, then the second number.
 */
object FileCodeInput {
  private val PARTIAL = Regex("^([1-9][0-9]{0,5})?$|^[1-9][0-9]{5}[+\\-*/]([1-9][0-9]{0,5})?$")

  /** The new value for [typed], or null if the change is not taken. */
  fun accept(typed: String): String? {
    val normalized = CalculatorCode.normalize(typed)
    return if (PARTIAL.matches(normalized)) normalized else null
  }

  /** The first number, the operator (null while it is missing) and the second number. */
  fun parts(code: String): Triple<String, Char?, String> {
    val i = code.indexOfFirst { it == '+' || it == '-' || it == '*' || it == '/' }
    return if (i < 0) Triple(code, null, "") else Triple(code.substring(0, i), code[i], code.substring(i + 1))
  }

  /** The operator as the card shows it. */
  fun shown(op: Char): String = when (op) {
    '-' -> "\u2212"
    '*' -> "\u00d7"
    '/' -> "\u00f7"
    else -> op.toString()
  }
}

package chat.simplex.app.unlock

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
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
      ActivationCommands.METHOD_STATUS -> commands.status().forEach { (k, v) -> result.putString(k, v) }
      else -> result.putString(ActivationCommands.RESULT, ActivationCommands.ERROR_METHOD)
    }
    return result
  }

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

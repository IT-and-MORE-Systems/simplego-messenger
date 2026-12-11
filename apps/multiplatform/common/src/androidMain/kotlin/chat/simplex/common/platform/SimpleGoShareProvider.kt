package chat.simplex.common.platform

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import chat.simplex.common.simplego.SimpleGoShare
import java.io.FileNotFoundException
import java.io.IOException

/**
 * B32: the address another app gets when the user shares an encrypted chat file
 * (`content://<application id>.share/<token>`). Not exported; the share intent grants the chosen app a
 * read of this one address. A read decrypts the requested range in memory ([SimpleGoShare.open], the
 * range reader of B30) and hands it over through a proxy file descriptor, so the other app can read,
 * seek and ask for the size as with a file, and no decrypted byte is written to storage. Read only.
 */
class SimpleGoShareProvider : ContentProvider() {
  override fun onCreate(): Boolean = true

  override fun getType(uri: Uri): String? = SimpleGoShare.lookup(uri.lastPathSegment)?.mime

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
    val e = SimpleGoShare.lookup(uri.lastPathSegment) ?: return null
    val columns = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
    val cursor = MatrixCursor(columns.toTypedArray())
    // The content is the file without the 16-byte tag of the core's encryption
    val size = (java.io.File(e.path).length() - 16L).coerceAtLeast(0L)
    cursor.addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) e.name else size }.toTypedArray())
    return cursor
  }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    if (mode != "r") throw FileNotFoundException("read only")
    val e = SimpleGoShare.lookup(uri.lastPathSegment) ?: throw FileNotFoundException("unknown or expired")
    val reader = try {
      SimpleGoShare.open(e)
    } catch (ex: IOException) {
      throw FileNotFoundException("the file does not open")
    }
    val thread = HandlerThread("simplego-share").also { it.start() }
    val storage = context?.getSystemService(StorageManager::class.java) ?: run {
      reader.close()
      thread.quit()
      throw FileNotFoundException("no storage service")
    }
    val callback = object : ProxyFileDescriptorCallback() {
      override fun onGetSize(): Long = reader.size

      override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        val n = reader.readAt(offset, data, 0, size)
        return if (n < 0) 0 else n
      }

      override fun onRelease() {
        reader.close()
        thread.quit()
      }
    }
    return try {
      storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper))
    } catch (ex: Exception) {
      reader.close()
      thread.quit()
      throw FileNotFoundException("no descriptor")
    }
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}

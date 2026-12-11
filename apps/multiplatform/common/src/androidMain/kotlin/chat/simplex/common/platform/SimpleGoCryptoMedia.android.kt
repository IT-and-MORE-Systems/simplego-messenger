package chat.simplex.common.platform

import android.media.MediaDataSource
import android.net.Uri
import chat.simplex.common.simplego.SimpleGoCryptoFileReader
import chat.simplex.common.simplego.SimpleGoCryptoStreams
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.upstream.BaseDataSource
import com.google.android.exoplayer2.upstream.DataSource
import com.google.android.exoplayer2.upstream.DataSpec
import java.io.IOException
import java.net.URI

/**
 * B30: ExoPlayer reads a video of a conversation from its encrypted file by ranges
 * ([SimpleGoCryptoStreams]); every range is decrypted in memory into ExoPlayer's buffer.
 */
class SimpleGoCryptoDataSource : BaseDataSource(false) {
  private var reader: SimpleGoCryptoFileReader? = null
  private var uri: Uri? = null
  private var position = 0L
  private var remaining = 0L

  override fun open(dataSpec: DataSpec): Long {
    uri = dataSpec.uri
    transferInitializing(dataSpec)
    val r = SimpleGoCryptoStreams.open(URI(dataSpec.uri.toString()))
    reader = r
    position = dataSpec.position
    if (position > r.size) throw IOException("position beyond the end")
    remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else r.size - position
    transferStarted(dataSpec)
    return remaining
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (length == 0) return 0
    if (remaining == 0L) return C.RESULT_END_OF_INPUT
    val r = reader ?: throw IOException("not open")
    val n = r.readAt(position, buffer, offset, minOf(length.toLong(), remaining).toInt())
    if (n < 0) return C.RESULT_END_OF_INPUT
    position += n
    remaining -= n
    bytesTransferred(n)
    return n
  }

  override fun getUri(): Uri? = uri

  override fun close() {
    reader?.close()
    reader = null
    if (uri != null) {
      uri = null
      transferEnded()
    }
  }

  class Factory(private val other: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource = SwitchingDataSource(other.createDataSource())
  }

  /** The stream scheme through [SimpleGoCryptoDataSource], every other URI through upstream's source. */
  private class SwitchingDataSource(private val other: DataSource) : DataSource by other {
    private var current: DataSource? = null

    override fun open(dataSpec: DataSpec): Long {
      val s = if (dataSpec.uri.scheme == SimpleGoCryptoStreams.SCHEME) SimpleGoCryptoDataSource() else other
      current = s
      return s.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = (current ?: other).read(buffer, offset, length)
    override fun getUri(): Uri? = (current ?: other).uri
    override fun close() {
      current?.close()
      current = null
    }
  }
}

/** The same for the platform's MediaMetadataRetriever (the preview frame and the length of a video). */
class SimpleGoCryptoMediaDataSource(private val reader: SimpleGoCryptoFileReader) : MediaDataSource() {
  override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int = reader.readAt(position, buffer, offset, size)
  override fun getSize(): Long = reader.size
  override fun close() = reader.close()
}

package chat.simplex.common.platform

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import chat.simplex.common.model.CryptoFileArgs
import chat.simplex.common.model.readCryptoFile
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Decodes the voice message with Android's MediaExtractor and MediaCodec to 16-bit PCM and
 * returns the RMS of every window of about 20 ms. An encrypted file is decrypted into memory
 * only, never to a plain file.
 */
actual fun decodeAudioLevels(absolutePath: String, cryptoArgs: CryptoFileArgs?): FloatArray? {
  val extractor = MediaExtractor()
  var codec: MediaCodec? = null
  try {
    if (cryptoArgs != null) {
      extractor.setDataSource(CryptoMediaSource(readCryptoFile(absolutePath, cryptoArgs)))
    } else {
      extractor.setDataSource(absolutePath)
    }
    val track = (0 until extractor.trackCount).firstOrNull {
      extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
    } ?: return null
    extractor.selectTrack(track)
    val format = extractor.getTrackFormat(track)
    val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
    val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 16000
    val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1) else 1
    val window = (sampleRate / 50 * channels).coerceAtLeast(1)
    val dec = MediaCodec.createDecoderByType(mime)
    codec = dec
    dec.configure(format, null, null, 0)
    dec.start()
    val levels = ArrayList<Float>()
    var sum = 0.0
    var count = 0
    val info = MediaCodec.BufferInfo()
    var inputDone = false
    var outputDone = false
    var idle = 0
    while (!outputDone && idle < 200) {
      if (!inputDone) {
        val i = dec.dequeueInputBuffer(10_000)
        if (i >= 0) {
          val buf = dec.getInputBuffer(i)!!
          val n = extractor.readSampleData(buf, 0)
          if (n < 0) {
            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            inputDone = true
          } else {
            dec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
            extractor.advance()
          }
        }
      }
      val o = dec.dequeueOutputBuffer(info, 10_000)
      if (o >= 0) {
        idle = 0
        val out = dec.getOutputBuffer(o)
        if (out != null && info.size > 0) {
          out.position(info.offset)
          out.limit(info.offset + info.size)
          val shorts = out.order(ByteOrder.nativeOrder()).asShortBuffer()
          while (shorts.hasRemaining()) {
            val v = shorts.get() / 32768.0
            sum += v * v
            count++
            if (count == window) {
              levels.add(sqrt(sum / count).toFloat())
              sum = 0.0
              count = 0
            }
          }
        }
        dec.releaseOutputBuffer(o, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
      } else {
        idle++
      }
    }
    if (count > 0) levels.add(sqrt(sum / count).toFloat())
    return levels.toFloatArray()
  } catch (e: Exception) {
    Log.e(TAG, "decodeAudioLevels: ${e.message}")
    return null
  } finally {
    runCatching { codec?.stop() }
    runCatching { codec?.release() }
    runCatching { extractor.release() }
  }
}

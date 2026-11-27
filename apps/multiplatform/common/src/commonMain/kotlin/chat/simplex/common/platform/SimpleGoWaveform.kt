package chat.simplex.common.platform

import chat.simplex.common.model.CryptoFileArgs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * SimpleGo B17: the waveform of a voice message, computed on each device from its own copy of the
 * audio file. Nothing about the waveform is sent over the network: the sender and the receiver
 * each decode the file with the platform's media decoder.
 *
 * The result is cached in memory per file for the life of the process (not on disk), so a
 * bubble is decoded once.
 */
object SimpleGoWaveform {
  /** The number of bars of a voice bubble (Sendeknopf.dc.html: 28). */
  const val BUBBLE_BARS = 28

  private val cache = HashMap<String, FloatArray>()

  fun cached(key: String): FloatArray? = synchronized(cache) { cache[key] }

  /**
   * The levels (0..1) of [bars] equal parts of the file at [absolutePath], decrypted with
   * [cryptoArgs] in memory when the file is encrypted. Null when the platform cannot decode it.
   */
  suspend fun load(absolutePath: String, cryptoArgs: CryptoFileArgs?, bars: Int = BUBBLE_BARS): FloatArray? {
    val key = "$absolutePath#$bars"
    cached(key)?.let { return it }
    val levels = withContext(Dispatchers.IO) { runCatching { decodeAudioLevels(absolutePath, cryptoArgs) }.getOrNull() } ?: return null
    val result = bucket(levels, bars)
    synchronized(cache) { cache[key] = result }
    return result
  }

  /**
   * Reduces the short-window levels to [bars] bars: the loudest window of each part, scaled to the
   * loudest part, never below 0.08 so that silence still shows a dot.
   */
  fun bucket(levels: FloatArray, bars: Int): FloatArray {
    if (levels.isEmpty() || bars <= 0) return FloatArray(bars.coerceAtLeast(0)) { MIN_LEVEL }
    val out = FloatArray(bars)
    for (i in 0 until bars) {
      val from = (i.toLong() * levels.size / bars).toInt()
      val to = maxOf(from + 1, ((i + 1).toLong() * levels.size / bars).toInt()).coerceAtMost(levels.size)
      var m = 0f
      for (j in from until to) if (levels[j] > m) m = levels[j]
      out[i] = m
    }
    val max = out.maxOrNull() ?: 0f
    for (i in out.indices) out[i] = if (max > 0f) (out[i] / max).coerceIn(MIN_LEVEL, 1f) else MIN_LEVEL
    return out
  }

  const val MIN_LEVEL = 0.08f
}

/**
 * The level (RMS, 0..1) of every short window (about 20 ms) of the audio file, decoded with the
 * platform's media decoder; null when the platform has none for the file.
 */
expect fun decodeAudioLevels(absolutePath: String, cryptoArgs: CryptoFileArgs?): FloatArray?

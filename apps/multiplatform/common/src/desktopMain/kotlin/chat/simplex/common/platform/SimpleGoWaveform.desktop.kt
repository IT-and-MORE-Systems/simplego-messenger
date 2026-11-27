package chat.simplex.common.platform

import chat.simplex.common.model.CryptoFileArgs

/**
 * The desktop has no media decoder in this module yet (its player is VLC): no waveform is
 * computed there, and the bubble shows its bars at the resting level.
 */
actual fun decodeAudioLevels(absolutePath: String, cryptoArgs: CryptoFileArgs?): FloatArray? = null

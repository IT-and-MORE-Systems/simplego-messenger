package chat.simplex.common.simplego

import chat.simplex.common.model.CryptoFileArgs
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * B30 (Sascha 2026-12-11): a video of a conversation is played from its encrypted file by ranges, never
 * from a decrypted copy. Upstream decrypted the whole video into a temporary file for its player
 * (CryptoFile.decryptedGetOrCreate). With [enabled] (the Android app) that call returns a URI of this
 * scheme instead; the player and the preview reader open it through [open], which checks the file's tag
 * once (one streaming pass, remembered per file, length and time) and then decrypts only what they ask
 * for, in memory. The file arguments stay in memory only. The desktop leaves it off.
 */
object SimpleGoCryptoStreams {
  const val SCHEME = "simplego-crypto"

  @Volatile
  var enabled = false

  private val args = ConcurrentHashMap<String, CryptoFileArgs>()
  private val verified = ConcurrentHashMap.newKeySet<String>()

  /** The URI of the encrypted file at [path] for a player; nothing is decrypted. */
  fun uriFor(path: String, a: CryptoFileArgs): URI {
    args[path] = a
    return URI(SCHEME, null, path, null)
  }

  fun isStream(uri: URI?): Boolean = uri?.scheme == SCHEME

  /** The path of the encrypted file of a stream URI. */
  fun path(uri: URI): String = uri.path

  /** A reader of the stream [uri], its tag checked (once per file); close it when done. */
  fun open(uri: URI): SimpleGoCryptoFileReader {
    val path = uri.path
    val a = args[path] ?: throw IOException("unknown stream")
    val f = File(path)
    val sig = "$path|${f.length()}|${f.lastModified()}"
    val key = SimpleGoCryptoFileReader.decodeArg(a.fileKey)
    val nonce = SimpleGoCryptoFileReader.decodeArg(a.fileNonce)
    val r = try {
      SimpleGoCryptoFileReader(f, key, nonce, f.length())
    } finally {
      key.fill(0)
      nonce.fill(0)
    }
    if (sig in verified) r.markVerified()
    else if (r.verify()) verified += sig
    else {
      r.close()
      throw IOException("the file does not open")
    }
    return r
  }

  /** Forgets every file's arguments (the messenger locks or the profile changes). */
  fun clear() {
    args.clear()
    verified.clear()
  }
}

package chat.simplex.common.simplego

import chat.simplex.common.model.CryptoFileArgs
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * B32: sharing an encrypted chat file without a decrypted copy. Upstream decrypts the whole file into a
 * temporary file and hands that file to the other app. Here the other app gets an address of the app's own
 * content provider instead; when it reads, the provider decrypts only the requested range in memory
 * ([SimpleGoCryptoFileReader], the reader of B30) and nothing decrypted is written to storage.
 *
 * An address carries a random token only, never a path or a key. The token leads to the file and its
 * arguments, which stay in memory; it expires after [TTL_MS] (the other app may read the file late, for
 * example when a mail is sent) and is forgotten with the process.
 */
object SimpleGoShare {
  const val TTL_MS = 10 * 60 * 1000L

  /** What a token stands for: the encrypted file, its arguments, and the name and type the other app is told. */
  class Entry(val path: String, internal val args: CryptoFileArgs, val name: String, val mime: String, val expiresAt: Long)

  private val entries = ConcurrentHashMap<String, Entry>()
  private val random = SecureRandom()

  /** A token for the encrypted file at [path]; [now] is the clock. */
  fun register(path: String, args: CryptoFileArgs, name: String, mime: String, now: Long = System.currentTimeMillis()): String {
    entries.entries.removeIf { it.value.expiresAt <= now }
    val raw = ByteArray(16).also { random.nextBytes(it) }
    val token = raw.joinToString("") { "%02x".format(it) }
    entries[token] = Entry(path, args, name, mime, now + TTL_MS)
    return token
  }

  /** The entry of [token], or null if it is unknown or has expired. */
  fun lookup(token: String?, now: Long = System.currentTimeMillis()): Entry? {
    val e = entries[token ?: return null] ?: return null
    if (e.expiresAt <= now) {
      entries.remove(token)
      return null
    }
    return e
  }

  /**
   * A reader of the entry's file with its tag checked (one streaming pass; nothing is decrypted for it);
   * the caller closes it. The file's whole length is the core's file: ciphertext and tag.
   */
  fun open(e: Entry): SimpleGoCryptoFileReader {
    val f = File(e.path)
    val key = SimpleGoCryptoFileReader.decodeArg(e.args.fileKey)
    val nonce = SimpleGoCryptoFileReader.decodeArg(e.args.fileNonce)
    val r = try {
      SimpleGoCryptoFileReader(f, key, nonce, f.length())
    } finally {
      key.fill(0)
      nonce.fill(0)
    }
    if (!r.verify()) {
      r.close()
      throw IOException("the file does not open")
    }
    return r
  }

  /** Forgets every token (an erase of the messenger). */
  fun clear() {
    entries.clear()
  }
}

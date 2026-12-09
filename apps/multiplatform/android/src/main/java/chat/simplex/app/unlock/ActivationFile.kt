package chat.simplex.app.unlock

import android.content.Context
import chat.simplex.app.BuildConfig
import chat.simplex.common.simplego.activation.*
import chat.simplex.common.simplego.unlock.CalculatorCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// SimpleGo: the import of an activation file on the phone (activation file format, sections 6, 7
// and 13), over adb ([ActivationProvider]) or in the setup assistant (file mode). The checks are
// the shared core's; this file adds what the phone needs around them: the keys it trusts, the
// files it cannot take yet, the encrypted storage of the import and the delay after a wrong code.

/**
 * The activation keys this build trusts, from BuildConfig.SIMPLEGO_ACTIVATION_KEYS
 * (simplego.build.ActivationKeys, "name=hex" entries joined by ","): a release trusts the real
 * activation key simplego-activation-signing-1, debug and staging trust it and the TEST ONLY key.
 * A release build fails if its list is empty or holds the test key.
 */
object PhoneActivationKeys {
  fun trusted(): List<TrustedActivationKey> = parse(BuildConfig.SIMPLEGO_ACTIVATION_KEYS)

  internal fun parse(field: String): List<TrustedActivationKey> =
    field.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { entry ->
      val name = entry.substringBefore('=', "")
      require(name.isNotEmpty()) { "an activation key entry is name=hex" }
      TrustedActivationKey.fromHex(entry.substringAfter('='), name)
    }
}

/** Argon2id of the activation file through the app's native implementation ([NativeArgon2id]). */
class PhoneArgon2idKdf(private val argon2: Argon2idFunction = NativeArgon2id) : Argon2idKdf {
  override fun derive(password: ByteArray, salt: ByteArray, memoryKib: Int, iterations: Int, parallelism: Int, outputLength: Int): ByteArray =
    argon2.hash(password, salt, memoryKib, iterations, parallelism, outputLength)
}

/**
 * What an activation file brought (section 6 step 7), kept encrypted in [ActivationConfigStore].
 * [supportAddress] null: the installation has no support contact. [toString] shows no server,
 * password, support address or update key.
 */
@Serializable
class ActivationConfig(
  val networkMode: String,
  val smp: List<String>,
  val xftp: List<String>,
  val supportAddress: String? = null,
  val updateKey: String? = null,
  val sequence: Long,
  val customerRef: String,
  val deviceClass: String,
  val fileId: String,
  val issuedAt: String,
) {
  override fun toString(): String =
    "ActivationConfig(file_id $fileId, $deviceClass, $networkMode, ${smp.size} smp, ${xftp.size} xftp, " +
      "support ${if (supportAddress != null) "<hidden>" else "none"})"

  companion object {
    fun of(payload: ActivationPayload): ActivationConfig {
      val key = payload.updateKey()
      try {
        return ActivationConfig(
          networkMode = payload.networkMode.json,
          smp = payload.smpServers,
          xftp = payload.xftpServers,
          supportAddress = payload.supportAddress,
          updateKey = key?.joinToString("") { "%02x".format(it) },
          sequence = payload.sequence,
          customerRef = payload.customerRef,
          deviceClass = payload.deviceClass.json,
          fileId = payload.fileId,
          issuedAt = payload.issuedAt,
        )
      } finally {
        key?.fill(0)
      }
    }
  }
}

/** Writes [bytes] to [file] through a temporary file and an atomic move. */
private fun writeAtomically(file: File, bytes: ByteArray) {
  val tmp = File(file.parentFile, file.name + ".tmp")
  tmp.writeBytes(bytes)
  try {
    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
  } catch (e: Exception) {
    tmp.delete()
    throw IOException("cannot store ${file.name}")
  }
}

/**
 * The imported configuration, encrypted with [cipher] in [file]. No file: the app was activated
 * with the code only and uses its built-in servers and support contact. A file that cannot be
 * read is not a missing file: [load] throws then, so that nothing falls back to the built-in
 * values.
 */
class ActivationConfigStore(private val file: File, private val cipher: RecordCipher) {
  fun exists(): Boolean = file.isFile

  fun save(config: ActivationConfig) {
    writeAtomically(file, cipher.encrypt(json.encodeToString(config).toByteArray(Charsets.UTF_8)))
  }

  /** The stored configuration, null if there is none. Throws if it exists but cannot be read. */
  fun load(): ActivationConfig? {
    if (!file.isFile) return null
    val plain = cipher.decrypt(file.readBytes())
    try {
      return json.decodeFromString<ActivationConfig>(String(plain, Charsets.UTF_8))
    } finally {
      plain.fill(0)
    }
  }

  fun clear(): Boolean {
    File(file.parentFile, file.name + ".tmp").delete()
    return !file.exists() || file.delete()
  }

  private companion object {
    val json = Json { ignoreUnknownKeys = false; explicitNulls = false }
  }
}

/**
 * The file written over adb with `content write` ([ActivationProvider]), kept encrypted with
 * [cipher] until `activate` imports it. A new write replaces it. A write of more than
 * [MAX_BYTES] is refused: nothing is kept, and the next `activate` reports the refusal once
 * instead of activating with the code only.
 */
class PendingActivationFile(private val file: File, private val cipher: RecordCipher) {
  private val refusedMarker = File(file.parentFile, file.name + ".refused")

  sealed class State {
    object None : State()
    object TooLarge : State()
    object Unreadable : State()
    class Pending(val bytes: ByteArray) : State()
  }

  /** Reads [input] to its end, at most [MAX_BYTES]; true if the file was kept. */
  fun write(input: InputStream): Boolean {
    val buffer = ByteArray(MAX_BYTES + 1)
    var n = 0
    while (n < buffer.size) {
      val r = input.read(buffer, n, buffer.size - n)
      if (r < 0) break
      n += r
    }
    try {
      if (n > MAX_BYTES) {
        clear()
        refusedMarker.writeBytes(ByteArray(0))
        return false
      }
      writeAtomically(file, cipher.encrypt(buffer.copyOf(n)))
      refusedMarker.delete()
      return true
    } finally {
      buffer.fill(0)
    }
  }

  fun state(): State = when {
    refusedMarker.exists() -> State.TooLarge
    !file.isFile -> State.None
    else -> try {
      State.Pending(cipher.decrypt(file.readBytes()))
    } catch (e: Exception) {
      State.Unreadable
    }
  }

  /** Forgets the refusal of a too large write, after it was reported once. */
  fun clearRefusal() {
    refusedMarker.delete()
  }

  fun clear() {
    File(file.parentFile, file.name + ".tmp").delete()
    file.delete()
    refusedMarker.delete()
  }

  companion object {
    const val MAX_BYTES = 64 * 1024
  }
}

/** Why the phone does not import a file. */
enum class ImportProblem {
  /** Steps 1 to 3 failed: size, format, a trusted key or the signature. */
  NOT_ISSUED,
  WRONG_CODE,
  /** A file for the desktop (`device_class` is not `phone`). */
  DESKTOP_FILE,
  /** `features`, `directory` or a network mode the phone does not have yet (B22, later briefings). */
  NEEDS_NEWER_APP,
  /** Any other refusal of the core: an update file, a broken payload, a network mode rule. */
  UNUSABLE,
  /** The checks passed, but the import could not be stored. */
  NOT_STORED,
}

/** A refusal with the core's reason code and detail, which never contain a secret. */
class ImportRefusal(val problem: ImportProblem, val reason: String?, val detail: String) {
  override fun toString(): String = "${problem.name.lowercase()}${if (reason != null) " ($reason: $detail)" else ""}"
}

/** Stores an import: the configuration, the network mode and the record of the activation code. */
fun interface ActivationImportTarget {
  /** Throws if anything could not be stored; then nothing of the import is kept. */
  fun store(config: ActivationConfig, normalizedCode: String)
}

/**
 * The phone's import path, shared by the provider and the setup assistant. [check] runs steps 1
 * to 3 only, so the code is never used for a file that was not issued with a trusted key. [open]
 * runs steps 4 to 6 with the code, refuses what the phone cannot take yet, then stores the
 * import (step 7). A wrong code is answered after [wrongCodeDelay] (about 2 seconds), without a
 * counter and without a lockout.
 */
class ActivationFileImport(
  private val trustedKeys: List<TrustedActivationKey>,
  private val target: ActivationImportTarget,
  private val kdf: Argon2idKdf = PhoneArgon2idKdf(),
  private val wrongCodeDelay: () -> Unit = { Thread.sleep(WRONG_CODE_DELAY_MS) },
) {
  sealed class Checked {
    class Verified(val file: VerifiedActivationFile) : Checked()
    class Refused(val refusal: ImportRefusal) : Checked()
  }

  fun check(file: ByteArray): Checked = when (val r = VerifiedActivationFile.read(file, trustedKeys)) {
    is ActivationResult.Success -> Checked.Verified(r.value)
    is ActivationResult.Refused -> Checked.Refused(ImportRefusal(ImportProblem.NOT_ISSUED, r.reason.code, r.detail))
  }

  /** Steps 4 to 7 with [code] as typed or sent; null when the file was imported. */
  fun open(file: VerifiedActivationFile, code: String): ImportRefusal? {
    val normalized = CalculatorCode.normalize(code)
    if (!CalculatorCode.isActivationCode(normalized)) {
      wrongCodeDelay()
      return ImportRefusal(ImportProblem.WRONG_CODE, RefusalReason.BAD_CODE.code, "the code must be two six-digit numbers and one operator")
    }
    val payload = when (val r = file.openActivation(normalized, DeviceClass.PHONE, kdf)) {
      is ActivationResult.Success -> r.value
      is ActivationResult.Refused -> return when (r.reason) {
        RefusalReason.WRONG_CODE, RefusalReason.BAD_CODE -> {
          wrongCodeDelay()
          ImportRefusal(ImportProblem.WRONG_CODE, r.reason.code, r.detail)
        }
        RefusalReason.DEVICE_CLASS_MISMATCH -> ImportRefusal(ImportProblem.DESKTOP_FILE, r.reason.code, r.detail)
        else -> ImportRefusal(ImportProblem.UNUSABLE, r.reason.code, r.detail)
      }
    }
    try {
      // Right after the decryption and before anything is stored (revision 2, R2)
      if (payload.hasFeatures || payload.hasDirectory) {
        return ImportRefusal(ImportProblem.NEEDS_NEWER_APP, null, "the file carries a feature profile or a directory")
      }
      if (payload.networkMode != NetworkMode.TOR_REQUIRED) {
        return ImportRefusal(ImportProblem.NEEDS_NEWER_APP, null, "the phone has the network mode tor_required only")
      }
      val config = ActivationConfig.of(payload)
      return try {
        target.store(config, normalized)
        null
      } catch (e: Exception) {
        ImportRefusal(ImportProblem.NOT_STORED, null, "the import could not be stored")
      }
    } finally {
      payload.wipe()
    }
  }

  /** [check] and [open] in one call, for the provider. */
  fun import(file: ByteArray, code: String): ImportRefusal? = when (val c = check(file)) {
    is Checked.Refused -> c.refusal
    is Checked.Verified -> open(c.file, code)
  }

  companion object {
    const val WRONG_CODE_DELAY_MS = 2_000L
  }
}

/**
 * The files of the import in the app's private storage that is not backed up, each with its own
 * Keystore key, and the import target that stores them.
 */
object ActivationFiles {
  const val CONFIG_FILE = "activation_config.bin"
  const val CONFIG_KEY_ALIAS = "activation_config_record"
  const val PENDING_FILE = "activation_pending.bin"
  const val PENDING_KEY_ALIAS = "activation_pending_file"

  fun configStore(context: Context) = ActivationConfigStore(File(context.noBackupFilesDir, CONFIG_FILE), KeystoreRecordCipher(context, CONFIG_KEY_ALIAS))

  fun pending(context: Context) = PendingActivationFile(File(context.noBackupFilesDir, PENDING_FILE), KeystoreRecordCipher(context, PENDING_KEY_ALIAS))

  /**
   * The configuration first, then the network mode, then the record of the activation code: the
   * app counts as activated only with the record, so an import that stops halfway is not used.
   */
  fun target(context: Context) = ActivationImportTarget { config, code ->
    val store = configStore(context)
    try {
      store.save(config)
      ImportedActivation.forget()
      chat.simplex.app.servers.NetworkModeStore.set(context, chat.simplex.app.servers.NetworkMode.of(config.networkMode)
        ?: throw IllegalStateException("unknown network mode"))
      Activation.store(context).setCode(code)
    } catch (e: Exception) {
      store.clear()
      ImportedActivation.forget()
      throw e
    }
  }

  fun importer(context: Context) = ActivationFileImport(PhoneActivationKeys.trusted(), target(context))
}

/**
 * The imported configuration as the running app reads it, read once and kept in memory.
 * [Source.BuiltIn]: no file was imported (a code-only activation or an install from before the
 * file import), the built-in servers apply and there is no support contact. [Source.Unreadable]: a stored
 * import cannot be read; nothing falls back to the built-in values then.
 */
object ImportedActivation {
  sealed class Source {
    object BuiltIn : Source()
    object Unreadable : Source()
    class Imported(val config: ActivationConfig) : Source()
  }

  @Volatile
  private var cached: Source? = null

  fun source(context: Context): Source {
    cached?.let { return it }
    val s = try {
      ActivationFiles.configStore(context).load()?.let { Source.Imported(it) } ?: Source.BuiltIn
    } catch (e: Exception) {
      Source.Unreadable
    }
    cached = s
    return s
  }

  /** After an import or a code-only activation: read again on the next use. */
  fun forget() {
    cached = null
  }
}

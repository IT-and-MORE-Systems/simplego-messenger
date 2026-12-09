package chat.simplex.app.unlock

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

/**
 * The [Chip] of the phone: a non-exportable HMAC-SHA256 key in the Android Keystore, in StrongBox
 * when the phone has it and otherwise in the TEE. No user authentication is required (the lab
 * phones have no screen lock). [kind] is read from the key itself ([KeyInfo]).
 */
class KeystoreChip(private val context: Context, private val alias: String = ALIAS) : Chip {
  override val kind: String
    get() = kindOf(key())

  override fun hmac(input: ByteArray): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(key())
    return mac.doFinal(input)
  }

  override fun delete() {
    val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    if (ks.containsAlias(alias)) ks.deleteEntry(alias)
  }

  /** True once the chip key exists (no key is created by asking). */
  fun hasKey(): Boolean = KeyStore.getInstance(KEYSTORE).apply { load(null) }.containsAlias(alias)

  private fun existing(): SecretKey? {
    val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    return ks.getKey(alias, null) as? SecretKey
  }

  @Synchronized
  private fun key(): SecretKey = existing() ?: generate()

  private fun generate(): SecretKey {
    val strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    if (strongBox) {
      try {
        return generate(true)
      } catch (e: StrongBoxUnavailableException) {
        LockLog.i("StrongBox unavailable for the chip key, using the TEE")
      } catch (e: java.security.ProviderException) {
        LockLog.i("StrongBox refused the chip key, using the TEE")
      }
    }
    return generate(false)
  }

  private fun generate(strongBox: Boolean): SecretKey {
    val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
      .setKeySize(256)
      .apply { if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true) }
      .build()
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE)
    generator.init(spec)
    return generator.generateKey()
  }

  private fun kindOf(key: SecretKey): String {
    val info = SecretKeyFactory.getInstance(key.algorithm, KEYSTORE).getKeySpec(key, KeyInfo::class.java) as KeyInfo
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      when (info.securityLevel) {
        KeyProperties.SECURITY_LEVEL_STRONGBOX -> "strongbox"
        KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "tee"
        else -> "software"
      }
    } else {
      @Suppress("DEPRECATION")
      if (info.isInsideSecureHardware) "tee" else "software"
    }
  }

  companion object {
    private const val KEYSTORE = "AndroidKeyStore"
    const val ALIAS = "simplego_chip_hmac"
  }
}

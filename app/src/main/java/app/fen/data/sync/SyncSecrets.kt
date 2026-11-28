package app.fen.data.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SyncKeyStore {
    fun hasKey(): Boolean
    fun load(): ByteArray?
    fun save(key: ByteArray)
    fun clear()
    fun loadWebDavPassword(): String?
    fun saveWebDavPassword(password: String)
    fun clearWebDavPassword()
}

/**
 * 同步密钥与网盘密码只留在本机，用 Android Keystore 里的密钥包一层再存。
 * 云端的同步文件里没有它们。
 */
class SyncSecrets(context: Context) : SyncKeyStore {

    private val sp = context.getSharedPreferences("fen_sync_secrets", Context.MODE_PRIVATE)

    override fun hasKey(): Boolean = sp.contains(KEY_SYNC)

    override fun load(): ByteArray? = decrypt(KEY_SYNC)

    override fun save(key: ByteArray) = encryptInto(KEY_SYNC, key)

    override fun clear() {
        sp.edit {
            remove(KEY_SYNC)
            remove(KEY_WEBDAV)
        }
    }

    override fun loadWebDavPassword(): String? =
        decrypt(KEY_WEBDAV)?.toString(Charsets.UTF_8)

    override fun saveWebDavPassword(password: String) =
        encryptInto(KEY_WEBDAV, password.toByteArray(Charsets.UTF_8))

    override fun clearWebDavPassword() {
        sp.edit { remove(KEY_WEBDAV) }
    }

    private fun encryptInto(key: String, plain: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
        val ciphertext = cipher.doFinal(plain)
        val iv = cipher.iv
        val blob = ByteArray(1 + iv.size + ciphertext.size)
        blob[0] = iv.size.toByte()
        System.arraycopy(iv, 0, blob, 1, iv.size)
        System.arraycopy(ciphertext, 0, blob, 1 + iv.size, ciphertext.size)
        sp.edit { putString(key, Base64.getEncoder().encodeToString(blob)) }
    }

    private fun decrypt(key: String): ByteArray? {
        val raw = sp.getString(key, null) ?: return null
        return runCatching {
            val blob = Base64.getDecoder().decode(raw)
            val ivSize = blob[0].toInt()
            val iv = blob.copyOfRange(1, 1 + ivSize)
            val ciphertext = blob.copyOfRange(1 + ivSize, blob.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        }.getOrElse {
            // Keystore 条目失效或数据损坏：清掉这一项，让用户重新开启同步，
            // 不要带着半个密钥去覆盖云端。
            sp.edit { remove(key) }
            null
        }
    }

    private fun wrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "fen_sync_wrap_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val KEY_SYNC = "sync_key"
        const val KEY_WEBDAV = "webdav_password"
    }
}

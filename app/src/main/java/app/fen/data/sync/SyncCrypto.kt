package app.fen.data.sync

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class SyncFileMeta(
    val format: Int,
    val schema: Int,
    val updatedAt: Long,
    val deviceId: String,
    val deviceName: String,
    val appVersion: String,
    val salt: ByteArray,
    val iterations: Int,
    val generation: Int = 0,
)

data class SyncMetaInput(
    val schema: Int,
    val updatedAt: Long,
    val deviceId: String,
    val deviceName: String,
    val appVersion: String,
    val salt: ByteArray,
    val iterations: Int,
    val generation: Int = 0,
)

data class DecryptedSyncFile(
    val meta: SyncFileMeta,
    val payload: SyncPayload,
)

/**
 * 云端文件的加密与解密。
 *
 * 文件头是明文：格式、版本、写入设备、盐和 IV，用来在不知道密码时
 * 也能看出「这是哪个版本」。正文先 gzip 再 AES-256-GCM 加密。
 *
 * format 2 起把文件头也纳入 AAD，头被改过就无法解密；format 1 的旧文件
 * 仍然能读，只是没有头认证。
 */
object SyncCrypto {

    const val CURRENT_FORMAT = 2
    const val DEFAULT_ITERATIONS = 600_000
    const val KEY_BYTES = 32

    private const val SALT_BYTES = 32
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val ALGORITHM = "AES-256-GCM"
    private const val KDF = "PBKDF2-HMAC-SHA256"
    private const val COMPRESSION = "gzip"

    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also {
        SecureRandom().nextBytes(it)
    }

    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** 只读明文头；不碰密文，也不需要密码。 */
    fun readMeta(fileJson: String): SyncFileMeta {
        val root = parseEnvelope(fileJson)
        val format = root.optInt("format", 0)
        require(format in 1..CURRENT_FORMAT) { "同步文件格式 $format 需要更新的 Fen" }
        val iterations = root.optInt("iterations", DEFAULT_ITERATIONS)
        require(iterations in 1_000..2_000_000) { "同步文件参数异常" }
        val salt = decode(root.optString("salt"))
        require(salt.size in 16..64) { "同步文件参数异常" }
        return SyncFileMeta(
            format = format,
            schema = root.optInt("schema", 0),
            updatedAt = root.optLong("updatedAt", 0L),
            deviceId = root.optString("deviceId"),
            deviceName = root.optString("deviceName"),
            appVersion = root.optString("appVersion"),
            salt = salt,
            iterations = iterations,
            generation = root.optInt("generation", 0),
        )
    }

    fun encrypt(payload: SyncPayload, key: ByteArray, meta: SyncMetaInput): String {
        require(key.size == KEY_BYTES) { "同步密钥长度不对" }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val plain = gzip(SyncCodec.encode(payload).toByteArray(Charsets.UTF_8))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_BITS, iv),
        )
        cipher.updateAAD(
            aad(
                format = CURRENT_FORMAT,
                schema = meta.schema,
                updatedAt = meta.updatedAt,
                deviceId = meta.deviceId,
                deviceName = meta.deviceName,
                appVersion = meta.appVersion,
                salt = meta.salt,
                iterations = meta.iterations,
                generation = meta.generation,
            )
        )
        val ciphertext = cipher.doFinal(plain)

        return JSONObject().apply {
            put("app", "fen")
            put("kind", "sync")
            put("format", CURRENT_FORMAT)
            put("schema", meta.schema)
            put("updatedAt", meta.updatedAt)
            put("deviceId", meta.deviceId)
            put("deviceName", meta.deviceName)
            put("appVersion", meta.appVersion)
            put("algorithm", ALGORITHM)
            put("kdf", KDF)
            put("iterations", meta.iterations)
            put("generation", meta.generation)
            put("compression", COMPRESSION)
            put("salt", encode(meta.salt))
            put("iv", encode(iv))
            put("payload", encode(ciphertext))
        }.toString()
    }

    /** 密码错、头被改或正文被改时抛异常，不会产出一份可上传的载荷。 */
    fun decrypt(fileJson: String, key: ByteArray): DecryptedSyncFile {
        require(key.size == KEY_BYTES) { "同步密钥长度不对" }
        val root = parseEnvelope(fileJson)
        val meta = readMeta(fileJson)
        val iv = decode(root.optString("iv"))
        val ciphertext = decode(root.optString("payload"))

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_BITS, iv),
        )
        if (meta.format >= 2) {
            cipher.updateAAD(
                aad(
                    format = meta.format,
                    schema = meta.schema,
                    updatedAt = meta.updatedAt,
                    deviceId = meta.deviceId,
                    deviceName = meta.deviceName,
                    appVersion = meta.appVersion,
                    salt = meta.salt,
                    iterations = meta.iterations,
                    generation = meta.generation,
                )
            )
        }
        val plain = cipher.doFinal(ciphertext)
        val decoded = if (
            root.optString("compression") == COMPRESSION ||
            (plain.size >= 2 && plain[0] == 0x1F.toByte() && plain[1] == 0x8B.toByte())
        ) {
            gunzip(plain)
        } else {
            plain
        }
        val payload = SyncCodec.decode(String(decoded, Charsets.UTF_8))
        return DecryptedSyncFile(meta, payload)
    }

    private fun aad(
        format: Int,
        schema: Int,
        updatedAt: Long,
        deviceId: String,
        deviceName: String,
        appVersion: String,
        salt: ByteArray,
        iterations: Int,
        generation: Int,
    ): ByteArray = buildString {
        append("fen-sync")
        append('\n').append("format=").append(format)
        append('\n').append("schema=").append(schema)
        append('\n').append("updatedAt=").append(updatedAt)
        append('\n').append("deviceId=").append(deviceId)
        append('\n').append("deviceName=").append(deviceName)
        append('\n').append("appVersion=").append(appVersion)
        append('\n').append("iterations=").append(iterations)
        append('\n').append("generation=").append(generation)
        append('\n').append("salt=").append(encode(salt))
        append('\n')
    }.toByteArray(Charsets.UTF_8)

    private fun gzip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().use { out ->
            GZIPOutputStream(out).use { it.write(bytes) }
            out.toByteArray()
        }

    private fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }

    private fun parseEnvelope(fileJson: String): JSONObject {
        val clean = fileJson.removePrefix("\uFEFF").trim()
        require(clean.startsWith("{")) { "不是同步文件" }
        val root = JSONObject(clean)
        require(root.optString("app") == "fen") { "不是 Fen 的同步文件" }
        require(root.optString("kind") == "sync") { "不是 Fen 的同步文件" }
        return root
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)
}

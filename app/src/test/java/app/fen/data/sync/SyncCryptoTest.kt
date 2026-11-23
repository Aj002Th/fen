package app.fen.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.GeneralSecurityException

class SyncCryptoTest {

    private val payload = SyncPayload(
        transactions = listOf(
            SyncedTx("t1", "EXPENSE", 100, null, "午饭", 1, null, 2, "a")
        )
    )

    private fun encrypted(password: String): Pair<String, ByteArray> {
        val salt = SyncCrypto.newSalt()
        val key = SyncCrypto.deriveKey(password.toCharArray(), salt, iterations = 1000)
        val file = SyncCrypto.encrypt(
            payload,
            key,
            SyncMetaInput(1, 9, "dev", "Pixel", "1.0", salt, 1000),
        )
        return file to key
    }

    @Test
    fun roundTrip() {
        val (file, key) = encrypted("pw")
        val back = SyncCrypto.decrypt(file, key)
        assertEquals(payload, back.payload)
        assertEquals("dev", back.meta.deviceId)
        assertEquals(1000, back.meta.iterations)
    }

    @Test
    fun wrongPasswordFailsWithoutProducingPayload() {
        val (file, _) = encrypted("pw")
        val salt = SyncCrypto.newSalt()
        val wrong = SyncCrypto.deriveKey("nope".toCharArray(), salt, 1000)
        assertThrows(GeneralSecurityException::class.java) { SyncCrypto.decrypt(file, wrong) }
    }

    @Test
    fun metaIsReadableWithoutKey() {
        val (file, _) = encrypted("pw")
        val meta = SyncCrypto.readMeta(file)
        assertEquals(1000, meta.iterations)
        assertEquals(32, meta.salt.size)
        assertEquals("Pixel", meta.deviceName)
    }
}

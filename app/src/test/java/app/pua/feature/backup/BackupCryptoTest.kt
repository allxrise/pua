package app.pua.feature.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class BackupCryptoTest {
    @Test fun roundTrip() {
        val plain = "hello pua".toByteArray()
        val enc = BackupCrypto.encrypt(plain, "pw".toCharArray())
        assertArrayEquals(plain, BackupCrypto.decrypt(enc, "pw".toCharArray()))
    }

    @Test(expected = BackupCrypto.BadPassword::class)
    fun wrongPassword() {
        BackupCrypto.decrypt(BackupCrypto.encrypt("x".toByteArray(), "a".toCharArray()), "b".toCharArray())
    }

    @Test(expected = BackupCrypto.BadPassword::class)
    fun tamperedFails() {
        val enc = BackupCrypto.encrypt("data".toByteArray(), "pw".toCharArray())
        enc[enc.size - 1] = (enc.last() + 1).toByte()
        BackupCrypto.decrypt(enc, "pw".toCharArray())
    }

    @Test fun zipRoundTrip() {
        val f = File.createTempFile("note", ".md").apply { writeText("# Hi") }
        val out = BackupCrypto.unzip(BackupCrypto.zip(mapOf("vault/Hi.md" to f)))
        assertEquals("# Hi", String(out.getValue("vault/Hi.md")))
    }
}

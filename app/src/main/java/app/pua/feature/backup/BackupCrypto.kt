package app.pua.feature.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup file = "PUA1" | salt(16) | iv(12) | AES-256-GCM(zip). Key from PBKDF2-HMAC-SHA256.
 * GCM authenticates, so a wrong password or a corrupted file fails loudly instead of restoring junk.
 */
object BackupCrypto {
    private val MAGIC = "PUA1".toByteArray()
    private const val ITERATIONS = 210_000

    class BadPassword : Exception("Wrong password or damaged backup")

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)) }
        return MAGIC + salt + iv + cipher.doFinal(plain)
    }

    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        if (data.size < 4 + 16 + 12 + 16 || !data.copyOfRange(0, 4).contentEquals(MAGIC)) throw BadPassword()
        val salt = data.copyOfRange(4, 20)
        val iv = data.copyOfRange(20, 32)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)) }
        return try { cipher.doFinal(data, 32, data.size - 32) } catch (e: javax.crypto.AEADBadTagException) { throw BadPassword() }
    }

    /** Zips files as (path in zip → file). */
    fun zip(entries: Map<String, File>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            entries.forEach { (path, f) -> z.putNextEntry(ZipEntry(path)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        }
    }.toByteArray()

    /** Zips in-memory entries (path in zip → bytes). */
    fun zipBytes(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (path, b) -> z.putNextEntry(ZipEntry(path)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    /** Unzips into memory; rejects paths that try to escape ("zip slip"). */
    fun unzip(data: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(data)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                require(!e.name.contains("..") && !e.name.startsWith("/")) { "Bad entry ${e.name}" }
                if (!e.isDirectory) put(e.name, z.readBytes())
            }
        }
    }
}

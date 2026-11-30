package app.pua.feature.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.pua.MainActivity
import app.pua.PuaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.system.exitProcess

/** Encrypted export/import of the notes vault, the database and settings. */
class BackupManager(private val app: PuaApp) {
    private val dbFile get() = app.getDatabasePath("pua.db")
    private val settingsFile get() = File(app.filesDir, "datastore/settings.preferences_pb")

    suspend fun export(uri: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        // Fold the WAL into the main file so a single copy is consistent.
        app.db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        val entries = buildMap {
            put("pua.db", dbFile)
            if (settingsFile.exists()) put("settings.preferences_pb", settingsFile)
            File(app.filesDir, "vault").listFiles()?.filter { it.isFile }?.forEach { put("vault/${it.name}", it) }
        }
        val data = BackupCrypto.encrypt(BackupCrypto.zip(entries), password)
        app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data) }
        entries.size
    }

    /** Decrypts first (so a wrong password changes nothing), then replaces data and restarts. */
    suspend fun import(uri: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        val bytes = app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val files = BackupCrypto.unzip(BackupCrypto.decrypt(bytes, password))
        require("pua.db" in files) { "Not a pua backup" }
        app.db.close()
        listOf("", "-wal", "-shm").forEach { File(dbFile.path + it).delete() }
        dbFile.writeBytes(files.getValue("pua.db"))
        files["settings.preferences_pb"]?.let { settingsFile.parentFile?.mkdirs(); settingsFile.writeBytes(it) }
        val vault = File(app.filesDir, "vault")
        vault.listFiles()?.forEach { it.delete() }
        vault.mkdirs()
        files.filterKeys { it.startsWith("vault/") }.forEach { (path, b) -> File(vault, path.removePrefix("vault/")).writeBytes(b) }
    }

    /** Restart so every repository reopens on the restored data (alarms are re-armed at startup). */
    fun restart(context: Context) {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        exitProcess(0)
    }
}

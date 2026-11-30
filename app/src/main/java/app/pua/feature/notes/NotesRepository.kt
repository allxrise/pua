package app.pua.feature.notes

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class NoteSummary(
    /** File name without `.md`. Doubles as the note's title, Obsidian-style. */
    val name: String,
    val preview: String,
    val modified: Long,
)

/**
 * Notes are plain `.md` files in a vault folder: the file system is the source of truth,
 * so the vault stays portable (Syncthing, Obsidian, any editor). A SQLite FTS index will be
 * layered on top for app-wide search later.
 */
class NotesRepository(private val vault: File, scope: CoroutineScope) {
    private val mutex = Mutex()
    private val _notes = MutableStateFlow<List<NoteSummary>>(emptyList())
    val notes: StateFlow<List<NoteSummary>> = _notes.asStateFlow()

    init {
        scope.launch { refresh() }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        vault.mkdirs()
        _notes.value = vault.listFiles { f -> f.isFile && f.extension == "md" }
            .orEmpty()
            .map { f -> NoteSummary(f.nameWithoutExtension, previewOf(f.readText()), f.lastModified()) }
            .sortedByDescending { it.modified }
    }

    suspend fun read(name: String): String = withContext(Dispatchers.IO) {
        fileOf(name).takeIf { it.exists() }?.readText().orEmpty()
    }

    /** Creates an empty note with a unique "Untitled" name and returns that name. */
    suspend fun create(): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            vault.mkdirs()
            val name = uniqueName("Untitled")
            fileOf(name).writeText("")
            name
        }.also { refresh() }
    }

    suspend fun save(name: String, body: String) {
        mutex.withLock {
            withContext(Dispatchers.IO) { fileOf(name).writeText(body) }
        }
        refresh()
    }

    /**
     * Renames a note. Returns the final name, which may differ from [newTitle]
     * after sanitizing and de-duplicating, or the old name if the title is blank.
     */
    suspend fun rename(name: String, newTitle: String): String {
        val result = mutex.withLock {
            withContext(Dispatchers.IO) {
                val base = sanitize(newTitle)
                if (base.isEmpty() || base == name) return@withContext name
                val target = uniqueName(base)
                if (fileOf(name).renameTo(fileOf(target))) target else name
            }
        }
        refresh()
        return result
    }

    suspend fun delete(name: String) {
        mutex.withLock { withContext(Dispatchers.IO) { fileOf(name).delete() } }
        refresh()
    }

    private fun fileOf(name: String) = vault.resolve("$name.md")

    private fun uniqueName(base: String): String {
        if (!fileOf(base).exists()) return base
        var i = 1
        while (fileOf("$base $i").exists()) i++
        return "$base $i"
    }

    companion object {
        /** Characters that break file names on Android, Linux, Windows or in [[wikilinks]]. */
        private val ILLEGAL = Regex("""[\\/:*?"<>|#^\[\]]""")

        fun sanitize(title: String): String =
            title.replace(ILLEGAL, " ").replace(Regex("\\s+"), " ").trim().take(120)

        fun previewOf(body: String): String =
            body.lineSequence()
                .map { it.trim().trimStart('#', '-', '*', '>', ' ').removePrefix("[ ] ").removePrefix("[x] ") }
                .filter { it.isNotBlank() }
                .take(3)
                .joinToString(" · ")
                .take(160)
    }
}

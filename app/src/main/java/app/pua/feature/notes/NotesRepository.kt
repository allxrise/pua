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

data class NoteSummary(
    /** File name without `.md`. Doubles as the note's title, Obsidian-style. */
    val name: String,
    val preview: String,
    val modified: Long,
)

/**
 * Notes are plain `.md` files in a vault folder: the files are the source of truth, so the vault
 * stays portable (Syncthing, Obsidian, any editor). The folder is a [VaultStore]: app storage by
 * default, or one the user picks.
 */
class NotesRepository(initial: VaultStore, scope: CoroutineScope) {
    @Volatile var store: VaultStore = initial
        private set

    /** Called after every save (inline reminders, search index). */
    var onSaved: (suspend (name: String, body: String) -> Unit)? = null
    var onDeleted: (suspend (name: String) -> Unit)? = null

    private val mutex = Mutex()
    private val _notes = MutableStateFlow<List<NoteSummary>>(emptyList())
    val notes: StateFlow<List<NoteSummary>> = _notes.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    /** False until the first listing finished (so the UI can show a loader, not "no notes"). */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()
    private val _location = MutableStateFlow(initial.label)
    /** Label of the current vault, for Settings. */
    val location: StateFlow<String> = _location.asStateFlow()

    init {
        scope.launch { refresh() }
    }

    /** Switches to another folder. With [copyExisting], notes missing there are copied over first. */
    suspend fun useStore(next: VaultStore, copyExisting: Boolean) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                if (copyExisting) {
                    val old = store
                    old.list().forEach { e -> if (!next.exists(e.name)) old.read(e.name)?.let { next.write(e.name, it) } }
                }
                store = next
            }
        }
        _location.value = next.label
        refresh()
    }

    fun imageModel(relativePath: String): Any? = store.imageModel(relativePath)

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val s = store
        _notes.value = s.list()
            .map { e -> NoteSummary(e.name, previewOf(s.read(e.name).orEmpty()), e.modified) }
            .sortedByDescending { it.modified }
        _loaded.value = true
    }

    suspend fun read(name: String): String = withContext(Dispatchers.IO) { store.read(name).orEmpty() }

    /** Creates an empty note with a unique "Untitled" name and returns that name. */
    suspend fun create(): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            val name = uniqueName("Untitled")
            store.write(name, "")
            name
        }.also { refresh() }
    }

    suspend fun save(name: String, body: String) {
        mutex.withLock {
            withContext(Dispatchers.IO) { store.write(name, body) }
        }
        refresh()
        onSaved?.invoke(name, body)
    }

    suspend fun exists(name: String): Boolean = withContext(Dispatchers.IO) { store.exists(name) }

    /** Creates [name] with [template] unless it already exists. */
    suspend fun ensure(name: String, template: String) {
        val created = mutex.withLock {
            withContext(Dispatchers.IO) {
                if (store.exists(name)) false else { store.write(name, template); true }
            }
        }
        if (created) refresh()
    }

    /** All notes with their bodies (for indexing and backups). */
    suspend fun readAll(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val s = store
        s.list().map { it.name to s.read(it.name).orEmpty() }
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
                if (store.rename(name, target)) target else name
            }
        }
        refresh()
        if (result != name) {
            onDeleted?.invoke(name)
            onSaved?.invoke(result, read(result))
        }
        return result
    }

    suspend fun delete(name: String) {
        mutex.withLock { withContext(Dispatchers.IO) { store.delete(name) } }
        refresh()
        onDeleted?.invoke(name)
    }

    private fun uniqueName(base: String): String {
        if (!store.exists(base)) return base
        var i = 1
        while (store.exists("$base $i")) i++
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

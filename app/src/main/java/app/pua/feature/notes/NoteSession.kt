package app.pua.feature.notes

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Serializes every rename/save of one open note on the app scope, so writes never race
 * each other and the final flush still completes after the editor leaves the screen.
 */
class NoteSession(
    private val repo: NotesRepository,
    scope: CoroutineScope,
    initialName: String,
    initialBody: String,
) {
    private data class Update(val title: String, val body: String, val final: Boolean)

    private val updates = Channel<Update>(Channel.CONFLATED)

    init {
        scope.launch {
            var name = initialName
            var savedBody = initialBody
            for (u in updates) {
                if (u.final && u.title.isBlank() && u.body.isBlank()) {
                    repo.delete(name) // Don't leave empty "Untitled" notes behind.
                    continue
                }
                if (u.title.isNotBlank() && NotesRepository.sanitize(u.title) != name) {
                    name = repo.rename(name, u.title)
                }
                if (u.body != savedBody) {
                    repo.save(name, u.body)
                    savedBody = u.body
                }
            }
        }
    }

    fun submit(title: String, body: String) {
        updates.trySend(Update(title, body, final = false))
    }

    fun finish(title: String, body: String) {
        updates.trySend(Update(title, body, final = true))
        updates.close()
    }
}

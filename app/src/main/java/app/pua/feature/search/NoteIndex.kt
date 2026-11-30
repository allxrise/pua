package app.pua.feature.search

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Query

/** Full-text index of note contents. The .md files stay the source of truth. */
@Fts4
@Entity(tableName = "note_fts")
data class NoteFts(val name: String, val body: String)

data class NoteHit(val name: String, val snippet: String)

@Dao
interface NoteIndexDao {
    @Query("INSERT INTO note_fts(name, body) VALUES (:name, :body)") suspend fun insert(name: String, body: String)
    @Query("DELETE FROM note_fts WHERE name = :name") suspend fun delete(name: String)
    @Query("DELETE FROM note_fts") suspend fun clear()

    @Query("SELECT name, snippet(note_fts, '«', '»', '…', -1, 12) AS snippet FROM note_fts WHERE note_fts MATCH :query LIMIT 30")
    suspend fun search(query: String): List<NoteHit>
}

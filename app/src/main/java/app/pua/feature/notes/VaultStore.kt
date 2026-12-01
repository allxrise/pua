package app.pua.feature.notes

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** A .md file in the vault: name without extension. */
data class VaultEntry(val name: String, val modified: Long)

/**
 * Where notes live. Everything is blocking I/O; callers run it on Dispatchers.IO.
 * Two backends: app-private storage, or any folder the user picks (Syncthing, Obsidian…).
 */
interface VaultStore {
    /** Short human label for Settings. */
    val label: String
    fun list(): List<VaultEntry>
    fun read(name: String): String?
    fun write(name: String, text: String)
    fun exists(name: String): Boolean
    fun rename(from: String, to: String): Boolean
    fun delete(name: String)
    /** Something Coil can load for an image path written relative to the vault. */
    fun imageModel(relativePath: String): Any?
}

class FileStore(private val dir: File) : VaultStore {
    override val label = "App storage"
    private fun f(name: String) = File(dir, "$name.md")
    override fun list() = dir.apply { mkdirs() }.listFiles { x -> x.isFile && x.extension == "md" }.orEmpty()
        .map { VaultEntry(it.nameWithoutExtension, it.lastModified()) }
    override fun read(name: String) = f(name).takeIf { it.exists() }?.readText()
    override fun write(name: String, text: String) { dir.mkdirs(); f(name).writeText(text) }
    override fun exists(name: String) = f(name).exists()
    override fun rename(from: String, to: String) = f(from).renameTo(f(to))
    override fun delete(name: String) { f(name).delete() }
    override fun imageModel(relativePath: String): Any = File(dir, relativePath)
}

/**
 * A user-picked folder via the Storage Access Framework. Directory listings are slow on SAF,
 * so name → document is cached and refreshed by [list].
 */
class SafStore(private val context: Context, val treeUri: Uri) : VaultStore {
    private val root = DocumentFile.fromTreeUri(context, treeUri) ?: error("Folder unavailable")
    override val label: String = root.name ?: "Chosen folder"
    private var cache: Map<String, DocumentFile> = emptyMap()

    private fun doc(name: String): DocumentFile? = cache[name] ?: root.findFile("$name.md")?.also { cache = cache + (name to it) }

    override fun list(): List<VaultEntry> {
        val files = root.listFiles().filter { it.isFile && it.name?.endsWith(".md") == true }
        cache = files.associateBy { it.name!!.removeSuffix(".md") }
        return files.map { VaultEntry(it.name!!.removeSuffix(".md"), it.lastModified()) }
    }

    override fun read(name: String): String? = doc(name)?.let { d ->
        context.contentResolver.openInputStream(d.uri)?.use { it.readBytes().decodeToString() }
    }

    override fun write(name: String, text: String) {
        val d = doc(name) ?: root.createFile("text/markdown", "$name.md")?.also {
            // Some providers append their own extension to unknown MIME types; keep the name exact.
            if (it.name != "$name.md") it.renameTo("$name.md")
            cache = cache + (name to it)
        } ?: error("Couldn't create $name.md")
        context.contentResolver.openOutputStream(d.uri, "wt")!!.use { it.write(text.encodeToByteArray()) }
    }

    override fun exists(name: String) = doc(name)?.exists() == true

    override fun rename(from: String, to: String): Boolean {
        val d = doc(from) ?: return false
        val ok = d.renameTo("$to.md")
        if (ok) cache = cache - from + (to to d)
        return ok
    }

    override fun delete(name: String) {
        doc(name)?.delete()
        cache = cache - name
    }

    override fun imageModel(relativePath: String): Any? {
        var cur: DocumentFile? = root
        for (part in relativePath.split('/').filter { it.isNotEmpty() && it != "." }) cur = cur?.findFile(part)
        return cur?.uri
    }
}

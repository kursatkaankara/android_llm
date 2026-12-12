package io.github.kursatkaankara.localllm.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class ModelEntry(
    /** Stable id: "bundled:<asset path>" or "file:<file name>". */
    val id: String,
    val displayName: String,
    val sizeBytes: Long,
    val bundled: Boolean,
    /** Asset path for bundled models, absolute file path for imported ones. */
    val location: String,
)

/**
 * Models are either packaged inside the APK (assets/models/ *.gguf, read in place)
 * or imported by the user, which copies the file into app-private storage.
 */
class ModelStore(private val context: Context) {
    private val dir = File(context.filesDir, "models").apply { mkdirs() }

    fun list(): List<ModelEntry> = bundled() + imported()

    fun find(id: String?): ModelEntry? = id?.let { wanted -> list().firstOrNull { it.id == wanted } }

    private fun bundled(): List<ModelEntry> {
        val names = try {
            context.assets.list("models")?.toList().orEmpty()
        } catch (e: IOException) {
            emptyList()
        }
        return names.filter { it.endsWith(".gguf", ignoreCase = true) }.sorted().map { name ->
            val path = "models/$name"
            val size = try {
                context.assets.openFd(path).use { it.length }
            } catch (e: IOException) {
                -1L
            }
            ModelEntry("bundled:$path", prettyName(name), size, bundled = true, location = path)
        }
    }

    private fun imported(): List<ModelEntry> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".gguf", ignoreCase = true) }
            .orEmpty()
            .sortedBy { it.name.lowercase() }
            .map { f -> ModelEntry("file:${f.name}", prettyName(f.name), f.length(), bundled = false, location = f.absolutePath) }

    /** Copies a GGUF file chosen with the system file picker into app storage. */
    suspend fun import(uri: Uri, onProgress: (Float) -> Unit): ModelEntry = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "model.gguf"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        name = sanitize(name)
        if (!name.endsWith(".gguf", ignoreCase = true)) name += ".gguf"

        val target = uniqueTarget(name)
        val tmp = File(dir, "${target.name}.part")
        try {
            resolver.openInputStream(uri)?.use { input ->
                val magic = ByteArray(4)
                if (input.read(magic) != 4 || String(magic, Charsets.US_ASCII) != "GGUF") {
                    throw InvalidModelException()
                }
                if (size > 0 && dir.usableSpace < size + 64L * 1024 * 1024) {
                    throw NotEnoughSpaceException(size)
                }
                tmp.outputStream().buffered(1 shl 20).use { out ->
                    out.write(magic)
                    val buf = ByteArray(1 shl 20)
                    var copied = magic.size.toLong()
                    var lastReport = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        copied += n
                        if (size > 0 && copied - lastReport > 8L * 1024 * 1024) {
                            lastReport = copied
                            onProgress((copied.toFloat() / size).coerceIn(0f, 1f))
                        }
                    }
                }
            } ?: throw IOException("Cannot open $uri")
            if (!tmp.renameTo(target)) throw IOException("Cannot move model into place")
            onProgress(1f)
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
        ModelEntry("file:${target.name}", prettyName(target.name), target.length(), bundled = false, location = target.absolutePath)
    }

    fun delete(entry: ModelEntry): Boolean = !entry.bundled && File(entry.location).delete()

    /** Removes half-copied files left behind by an interrupted import. */
    fun cleanup() {
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
    }

    private fun uniqueTarget(name: String): File {
        var f = File(dir, name)
        var i = 2
        while (f.exists()) {
            f = File(dir, name.removeSuffix(".gguf").removeSuffix(".GGUF") + "-$i.gguf")
            i++
        }
        return f
    }

    private fun sanitize(name: String) = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)

    private fun prettyName(file: String) = file.removeSuffix(".gguf").removeSuffix(".GGUF")
}

class InvalidModelException : IOException("Not a GGUF file")
class NotEnoughSpaceException(val required: Long) : IOException("Not enough free space")

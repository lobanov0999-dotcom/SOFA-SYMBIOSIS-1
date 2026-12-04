package com.sofa.symbiosis.runtime

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

data class ImportedModelFile(
    val file: File,
    val originalName: String,
    val sizeBytes: Long,
    val sha256: String
)

/**
 * Copies a user-selected GGUF into SOFA's private files directory.
 * Streaming only: the model is never loaded into the Java heap.
 * No network access and no CORE/journal mutation.
 */
object LocalModelFileImporter {
    private const val BUFFER_SIZE = 64 * 1024
    private const val MAX_MODEL_BYTES = 8L * 1024L * 1024L * 1024L

    fun import(context: Context, uri: Uri): ImportedModelFile {
        val resolver = context.contentResolver
        val originalName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.takeIf { it.isNotBlank() } ?: "selected-model.gguf"

        val modelsDir = File(context.filesDir, "models")
        if (!modelsDir.exists() && !modelsDir.mkdirs()) {
            throw IllegalStateException("Cannot create private model directory")
        }

        val available = modelsDir.usableSpace
        val temp = File(modelsDir, "model-import.tmp")
        val target = File(modelsDir, "local-model.gguf")
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        var firstFour = ByteArray(0)

        try {
            val input = resolver.openInputStream(uri)
                ?: throw IllegalArgumentException("Cannot open selected model file")
            input.buffered(BUFFER_SIZE).use { source ->
                temp.outputStream().buffered(BUFFER_SIZE).use { sink ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_MODEL_BYTES) { "Model exceeds 8 GiB import limit" }
                        if (total > available) throw IllegalStateException("Not enough free storage for model copy")
                        if (firstFour.size < 4) {
                            val take = minOf(4 - firstFour.size, count)
                            firstFour += buffer.copyOfRange(0, take)
                        }
                        digest.update(buffer, 0, count)
                        sink.write(buffer, 0, count)
                    }
                    sink.flush()
                }
            }
            require(total >= 4L && firstFour.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46))) {
                "Selected file is not a GGUF model (missing GGUF header)"
            }
            // Preserve the previous model until the new copy has passed header validation.
            val backup = File(modelsDir, "local-model.gguf.previous")
            if (backup.exists() && !backup.delete()) {
                throw IllegalStateException("Cannot clear previous model backup")
            }
            val hadPrevious = target.exists()
            if (hadPrevious && !target.renameTo(backup)) {
                throw IllegalStateException("Cannot safely stage previous model")
            }
            if (!temp.renameTo(target)) {
                if (hadPrevious) backup.renameTo(target)
                throw IllegalStateException("Cannot finalize model import; previous model was preserved")
            }
            if (backup.exists() && !backup.delete()) {
                // The new model is valid and active; a stale backup is safe to remove later.
                android.util.Log.w("SOFA_MODEL", "Could not remove previous model backup")
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            return ImportedModelFile(target, originalName, total, hash)
        } catch (error: Exception) {
            temp.delete()
            throw error
        }
    }
}

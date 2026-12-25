package com.georgehalltuition.library.data

import android.content.Context
import com.georgehalltuition.library.core.CopilotFile
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.StorageException
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Study sheets one person has downloaded, each beside a note of its title.
 * No part of a conversation is kept, and signing out removes the lot.
 */
class CopilotSheets(context: Context, personId: String) {
    private val folder = File(root(context), safe(personId))

    fun file(id: String) = File(folder, "${safe(id)}.pdf")

    suspend fun has(id: String): Boolean = withContext(Dispatchers.IO) { file(id).length() > 0 }

    suspend fun save(sheet: CopilotFile, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val part = File(folder, "${safe(sheet.id)}.part")
        try {
            folder.mkdirs()
            note(sheet.id).writeText(LibraryJson.encodeToString(CopilotFile.serializer(), sheet))
            part.writeBytes(bytes)
            if (!part.renameTo(file(sheet.id))) throw IOException()
        } catch (e: IOException) {
            part.delete()
            throw StorageException()
        }
    }

    suspend fun forBook(bookId: String): List<CopilotFile> = withContext(Dispatchers.IO) {
        folder.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { f -> runCatching { LibraryJson.decodeFromString(CopilotFile.serializer(), f.readText()) }.getOrNull() }
            .filter { it.bookId == bookId && file(it.id).length() > 0 }
            .sortedByDescending { it.createdAt }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        file(id).delete()
        note(id).delete()
    }

    private fun note(id: String) = File(folder, "${safe(id)}.json")

    companion object {
        private fun root(context: Context) = File(context.filesDir, "copilot")
        private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80).ifEmpty { "_" }

        fun wipe(context: Context) {
            root(context).deleteRecursively()
        }
    }
}

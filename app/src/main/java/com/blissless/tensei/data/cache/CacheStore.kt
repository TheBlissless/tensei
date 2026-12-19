package com.blissless.tensei.data.cache

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Saved data that used to be stored as large JSON strings inside the settings file.
 *
 * Each entry is one file in [directory]. Saving an entry rewrites only that file, and the
 * settings file stays small, so it loads quickly at start and saving a setting does not
 * rewrite the cached data. The modification time of a file is the time its entry was saved.
 *
 * The methods may be called from any thread. Reads and writes are short (one small file
 * each); [writeAsync] and [removeAsync] do the work on a background thread, in call order.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CacheStore(private val directory: File) {

    // One worker, so that a later save of the same entry is always written last.
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val lock = Any()

    init {
        runCatching { directory.mkdirs() }
    }

    /** The saved text of an entry, or null when it has no file. */
    fun read(name: String): String? = synchronized(lock) {
        val file = fileFor(name)
        if (!file.isFile) return null
        try {
            file.readText()
        } catch (e: Exception) {
            Log.w(TAG, "Could not read $name", e)
            null
        }
    }

    fun write(name: String, text: String) {
        synchronized(lock) {
            val file = fileFor(name)
            val temporary = File(file.parentFile, file.name + ".tmp")
            try {
                file.parentFile?.mkdirs()
                // Write next to the target and rename, so that the app being killed in the
                // middle of a write cannot leave a half-written entry behind.
                temporary.writeText(text)
                if (!temporary.renameTo(file)) {
                    temporary.copyTo(file, overwrite = true)
                    temporary.delete()
                }
            } catch (e: Exception) {
                temporary.delete()
                Log.w(TAG, "Could not save $name", e)
            }
        }
    }

    /** Saves [text] on the background thread. */
    fun writeAsync(name: String, text: String) {
        background.launch { write(name, text) }
    }

    /**
     * Converts [value] to text and saves it on the background thread. Large lists are
     * therefore not converted on the calling (main) thread.
     *
     * @param encode must only read [value]; it runs on another thread.
     */
    fun writeAsync(name: String, encode: () -> String) {
        background.launch {
            try {
                write(name, encode())
            } catch (e: Exception) {
                Log.w(TAG, "Could not prepare $name for saving", e)
            }
        }
    }

    fun remove(name: String) {
        synchronized(lock) {
            fileFor(name).delete()
        }
    }

    fun removeAsync(name: String) {
        background.launch { remove(name) }
    }

    /** The time at which the entry was last saved, or 0 when it has no file. */
    fun lastModified(name: String): Long = synchronized(lock) {
        val file = fileFor(name)
        if (file.isFile) file.lastModified() else 0L
    }

    /** Sets the saved time of an existing entry. */
    fun setLastModified(name: String, timeMs: Long) {
        synchronized(lock) {
            val file = fileFor(name)
            if (file.isFile) file.setLastModified(timeMs)
        }
    }

    /** Sets the saved time of an existing entry to now. */
    fun touchAsync(name: String) {
        background.launch {
            synchronized(lock) {
                val file = fileFor(name)
                if (file.isFile) file.setLastModified(System.currentTimeMillis())
            }
        }
    }

    /** The names of the entries in [folder] (without the folder and the file extension). */
    fun names(folder: String): List<String> = synchronized(lock) {
        val dir = File(directory, safeName(folder))
        if (!dir.isDirectory) return emptyList()
        dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(FILE_SUFFIX) && !it.name.endsWith(TEMP_SUFFIX) }
            ?.map { it.name.removeSuffix(FILE_SUFFIX) }
            ?: emptyList()
    }

    /** Deletes every file of [folder]. Call [clearFolderAsync] from the main thread. */
    fun clearFolder(folder: String) {
        synchronized(lock) {
            File(directory, safeName(folder)).deleteRecursively()
        }
    }

    fun clearFolderAsync(folder: String) {
        background.launch { clearFolder(folder) }
    }

    /**
     * Deletes, on the background thread, the files of [folder] whose name starts with
     * [prefix]. Ids are used as names, so [prefix] should consist of safe characters only
     * (letters, digits, dot, underscore, minus).
     */
    fun removeMatchingAsync(folder: String, prefix: String) {
        background.launch {
            synchronized(lock) {
                val safePrefix = safeName(prefix)
                File(directory, safeName(folder)).listFiles()?.forEach { file ->
                    val name = file.name
                    if (file.isFile && name.startsWith(safePrefix) && name.endsWith(FILE_SUFFIX)) file.delete()
                }
            }
        }
    }

    /** Deletes every file of the store. Call [clearAsync] from the main thread. */
    fun clear() {
        synchronized(lock) {
            directory.deleteRecursively()
            directory.mkdirs()
        }
    }

    fun clearAsync() {
        background.launch { clear() }
    }

    /**
     * A name that is safe as a file name. Entries are named with ids, so most names are
     * returned unchanged; when characters had to be replaced, a short hash of the original
     * name keeps two different names apart that would otherwise end up the same.
     */
    private fun safeName(raw: String): String {
        val cleaned = UNSAFE_CHARS.replace(raw, "_")
        if (cleaned == raw) return raw
        return cleaned + "_" + Integer.toHexString(raw.hashCode())
    }

    private fun fileFor(name: String): File {
        val parts = name.split('/')
        var dir = directory
        for (index in 0 until parts.size - 1) {
            dir = File(dir, safeName(parts[index]))
        }
        return File(dir, safeName(parts.last()) + FILE_SUFFIX)
    }

    private companion object {
        const val TAG = "CacheStore"
        const val FILE_SUFFIX = ".json"
        const val TEMP_SUFFIX = ".tmp"

        val UNSAFE_CHARS = Regex("[^A-Za-z0-9._-]")
    }
}

package com.qingning.impression.data

import androidx.core.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.util.logging.Level
import java.util.logging.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Single source of truth for every trace, persisted as a small JSON file. */
class MarkStore(private val file: File) {

    private val atomicFile = AtomicFile(file)
    private val _marks = MutableStateFlow(readFromDisk())
    val marks: StateFlow<List<Mark>> = _marks.asStateFlow()

    @Synchronized
    fun add(mark: Mark): Boolean = persist(_marks.value + mark)

    @Synchronized
    fun update(mark: Mark): Boolean = persist(
        _marks.value.map { if (it.id == mark.id) mark else it },
    )

    @Synchronized
    fun remove(id: String): Boolean = persist(_marks.value.filterNot { it.id == id })

    /** Returns the removed count, zero when there is nothing to remove, or null after a write failure. */
    @Synchronized
    fun removeCompleted(): Int? {
        val removed = _marks.value.count { it.done }
        if (removed == 0) return 0
        return if (persist(_marks.value.filterNot { it.done })) removed else null
    }

    fun find(id: String): Mark? = _marks.value.firstOrNull { it.id == id }

    private fun readFromDisk(): List<Mark> = runCatching {
        if (file.exists()) marksFromJson(atomicFile.readFully().toString(Charsets.UTF_8)) else emptyList()
    }.onFailure {
        LOGGER.log(Level.WARNING, "Failed to read saved marks", it)
    }.getOrDefault(emptyList())

    /** Commits disk first so a failed save never appears successful in the in-memory state. */
    private fun persist(newMarks: List<Mark>): Boolean {
        var output: FileOutputStream? = null
        try {
            output = atomicFile.startWrite()
            output.write(marksToJson(newMarks).toByteArray(Charsets.UTF_8))
            atomicFile.finishWrite(output)
            output = null
        } catch (error: Exception) {
            atomicFile.failWrite(output)
            LOGGER.log(Level.SEVERE, "Failed to save marks", error)
            return false
        }
        if (!file.isFile || File(file.path + ".new").exists()) {
            LOGGER.severe("Atomic save did not replace ${file.name}")
            return false
        }
        _marks.value = newMarks
        return true
    }

    private companion object {
        val LOGGER: Logger = Logger.getLogger(MarkStore::class.java.name)
    }
}

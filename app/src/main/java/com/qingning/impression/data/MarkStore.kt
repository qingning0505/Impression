package com.qingning.impression.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** Single source of truth for every trace, persisted as a small JSON file. */
class MarkStore(private val file: File) {

    private val _marks = MutableStateFlow(readFromDisk())
    val marks: StateFlow<List<Mark>> = _marks.asStateFlow()

    fun add(mark: Mark) {
        _marks.update { it + mark }
        persist()
    }

    fun update(mark: Mark) {
        _marks.update { list -> list.map { if (it.id == mark.id) mark else it } }
        persist()
    }

    fun remove(id: String) {
        _marks.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    /** Removes every completed trace at once; open traces are untouched. Returns the removed count. */
    fun removeCompleted(): Int {
        val removed = _marks.value.count { it.done }
        if (removed == 0) return 0
        _marks.update { list -> list.filterNot { it.done } }
        persist()
        return removed
    }

    fun find(id: String): Mark? = _marks.value.firstOrNull { it.id == id }

    private fun readFromDisk(): List<Mark> = runCatching {
        if (file.exists()) marksFromJson(file.readText()) else emptyList()
    }.getOrDefault(emptyList())

    private fun persist() {
        runCatching {
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(marksToJson(_marks.value))
            if (file.exists()) file.delete()
            temp.renameTo(file)
        }
    }
}

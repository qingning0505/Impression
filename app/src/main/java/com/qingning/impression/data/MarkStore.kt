package com.qingning.impression.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.logging.Level
import java.util.logging.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface MarkRemoveResult {
    data class Success(val removed: Mark?) : MarkRemoveResult
    data object Failed : MarkRemoveResult
}

/**
 * Single source of truth for every trace, persisted as a small JSON file.
 *
 * Writes run sequentially off the main thread in an application-lived scope so callers never stall
 * VR frames on flash fsync, concurrent mutations never reorder or clobber each other, and an
 * in-flight write finishes even if the triggering UI screen closes right away.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MarkStore(
    private val file: File,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) {

    private val newFile = File(file.path + ".new")
    private val legacyBackupFile = File(file.path + ".bak")
    private val writeMutex = Mutex()
    private val storeScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val _marks = MutableStateFlow(readFromDisk())
    val marks: StateFlow<List<Mark>> = _marks.asStateFlow()

    suspend fun add(mark: Mark): Boolean = enqueue {
        persist(_marks.value + mark)
    }

    /**
     * Atomically reads the latest mark for [id], applies [transform], and persists the result.
     * Returns false without writing if [id] does not exist or [transform] returns null.
     */
    suspend fun updateById(id: String, transform: (Mark) -> Mark?): Boolean = enqueue {
        val current = _marks.value
        val existing = current.firstOrNull { it.id == id } ?: return@enqueue false
        val updated = transform(existing) ?: return@enqueue false
        persist(current.map { if (it.id == id) updated else it })
    }

    suspend fun remove(id: String): MarkRemoveResult = enqueue {
        val current = _marks.value
        val existing = current.firstOrNull { it.id == id }
            ?: return@enqueue MarkRemoveResult.Success(null)
        if (persist(current.filterNot { it.id == id })) {
            MarkRemoveResult.Success(existing)
        } else {
            MarkRemoveResult.Failed
        }
    }

    /** Returns the removed completed marks, emptyList when none exist, or null after a write failure. */
    suspend fun removeCompleted(): List<Mark>? = enqueue {
        val current = _marks.value
        val removed = current.filter { it.done }
        if (removed.isEmpty()) return@enqueue emptyList()
        if (persist(current.filterNot { it.done })) removed else null
    }

    fun find(id: String): Mark? = _marks.value.firstOrNull { it.id == id }

    /** Suspends until all previously enqueued disk writes have finished. */
    internal suspend fun awaitIdle() {
        storeScope.async { writeMutex.withLock { } }.await()
    }

    private suspend fun <T> enqueue(block: () -> T): T {
        // Launch on storeScope (not the caller's UI scope) so screen disposal or backgrounding
        // never aborts an atomic disk commit mid-write.
        val deferred = storeScope.async {
            writeMutex.withLock { block() }
        }
        return deferred.await()
    }

    private fun readFromDisk(): List<Mark> {
        if (file.isFile) {
            tryReadMarks(file)?.let { return it }
            LOGGER.warning("Saved marks JSON is corrupt; preserving backup before checking .bak")
            preserveCorruptFile(file)
        }
        if (legacyBackupFile.isFile) {
            val recovered = tryReadMarks(legacyBackupFile)
            if (recovered != null) {
                runCatching { moveReplace(legacyBackupFile, file) }
                    .onFailure { LOGGER.log(Level.WARNING, "Failed to restore legacy backup file", it) }
                return recovered
            }
            LOGGER.warning("Legacy backup marks JSON is also corrupt")
            if (!File(file.path + ".corrupt").isFile) {
                preserveCorruptFile(legacyBackupFile)
            }
        }
        return emptyList()
    }

    private fun tryReadMarks(source: File): List<Mark>? {
        val raw = runCatching {
            source.readText(Charsets.UTF_8)
        }.onFailure {
            LOGGER.log(Level.WARNING, "Failed to read saved marks from ${source.name}", it)
        }.getOrNull() ?: return null
        return marksFromJsonOrNull(raw)
    }

    private fun preserveCorruptFile(source: File) {
        val corruptCopy = File(file.path + ".corrupt")
        runCatching {
            source.copyTo(corruptCopy, overwrite = true)
        }.onFailure {
            LOGGER.log(Level.WARNING, "Failed to preserve corrupt marks file", it)
        }
    }

    /** Commits disk first so a failed save never appears successful in the in-memory state. */
    private fun persist(newMarks: List<Mark>): Boolean {
        if (file.isDirectory) {
            LOGGER.severe("Target marks path is a directory: ${file.name}")
            return false
        }
        try {
            file.parentFile?.mkdirs()
            FileOutputStream(newFile).use { output ->
                output.write(marksToJson(newMarks).toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            moveReplace(newFile, file)
            if (legacyBackupFile.exists()) legacyBackupFile.delete()
        } catch (error: Exception) {
            runCatching { newFile.delete() }
            LOGGER.log(Level.SEVERE, "Failed to save marks", error)
            return false
        }
        if (!file.isFile || newFile.exists()) {
            LOGGER.severe("Atomic save did not replace ${file.name}")
            return false
        }
        _marks.value = newMarks
        return true
    }

    private fun moveReplace(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private companion object {
        val LOGGER: Logger = Logger.getLogger(MarkStore::class.java.name)
    }
}

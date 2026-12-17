package com.qingning.impression

import android.app.Application
import com.pico.pps.sdk.speech.ISpeechClient
import com.pico.pps.sdk.speech.listener.SpeechListener
import com.pico.pps.sdk.speech.model.SpeechAsrError
import com.pico.pps.sdk.speech.model.SpeechAsrResult
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.plane.PlaneOrientation
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.MarkRemoveResult
import com.qingning.impression.data.MarkStore
import com.qingning.impression.data.PlanePose
import com.qingning.impression.data.Pose3
import com.qingning.impression.data.SurfaceKind
import com.qingning.impression.data.marksFromJsonOrNull
import com.qingning.impression.data.marksToJson
import com.qingning.impression.speech.AsrEngine
import com.qingning.impression.speech.AsrState
import com.qingning.impression.stage.PlaneSurface
import com.qingning.impression.stage.SURFACE_OFFSET
import com.qingning.impression.stage.facingQuat
import com.qingning.impression.stage.resolveMarkPose
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoreFlowsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ------------------------------------------------------------------ MarkStore & JSON (#6, #10)

    @Test
    fun markStore_roundTripsAllFieldsAndClearsAnchorOnDone() = runBlocking {
        val file = File(tempFolder.root, "marks.json")
        val store = MarkStore(file)
        val pose = Pose3(Vector3(1f, 1.5f, -2f), facingQuat(Vector3.FORWARD, Vector3.UP))
        val local = Pose3(Vector3(0.2f, 0.3f, 0f), Quat(0f, 0f, 0f, 1f))
        val mark = Mark.create(
            text = "Check hallway keys",
            kind = MarkKind.VOICE,
            surfaceUuid = "wall-1",
            localPose = local,
            worldPose = pose,
            planePose = PlanePose(0.2f, 0.3f, 0f),
            worldAnchorUuid = "anchor-123",
        )
        assertTrue(store.add(mark))

        // Reload from disk and verify every persisted field.
        val reloaded = MarkStore(file)
        val loaded = reloaded.find(mark.id)
        assertNotNull(loaded)
        assertEquals("Check hallway keys", loaded!!.text)
        assertEquals(MarkKind.VOICE, loaded.kind)
        assertEquals("wall-1", loaded.surfaceUuid)
        assertEquals("anchor-123", loaded.worldAnchorUuid)
        assertEquals(0.2f, loaded.planePose!!.u, 0.0001f)
        assertEquals(0.3f, loaded.localPose!!.position.y, 0.0001f)

        // Marking done clears worldAnchorUuid and sets completedAt.
        assertTrue(reloaded.updateById(mark.id) { it.withDone(true, now = 9999L) })
        val done = MarkStore(file).find(mark.id)!!
        assertTrue(done.done)
        assertEquals(9999L, done.completedAt)
        assertNull(done.worldAnchorUuid)
    }

    @Test
    fun markStore_roundTripsSurfaceKindIgnoresLegacyTimerAndPreservesAnchorOnEdit() = runBlocking {
        val file = File(tempFolder.root, "calm-marks.json")
        val store = MarkStore(file)
        val pose = Pose3(Vector3(0.2f, 0.78f, -1.1f), facingQuat(Vector3.UP, Vector3.BACK))
        val createdAt = 10_000L
        val mark = Mark.create(
            text = "Steep herbal tea",
            kind = MarkKind.TEXT,
            surfaceUuid = "table-1",
            localPose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f)),
            worldPose = pose,
            worldAnchorUuid = "anchor-tea",
            surfaceKind = SurfaceKind.TABLE,
            now = createdAt,
        )
        assertTrue(store.add(mark))

        val loaded = MarkStore(file).find(mark.id)!!
        assertEquals(SurfaceKind.TABLE, loaded.surfaceKind)

        // Legacy JSON containing removed timer fields still parses cleanly.
        val legacyJson = mark.toJson().apply {
            put("dueAtMillis", createdAt + 180_000L)
            put("timerDurationMillis", 180_000L)
        }
        val legacyParsed = Mark.fromJson(legacyJson)
        assertNotNull(legacyParsed)
        assertEquals(mark.id, legacyParsed!!.id)

        // In-place edit updates text while preserving spatial anchor and surface metadata.
        assertTrue(
            store.updateById(mark.id) { existing ->
                existing.withEdited(text = "Tea is ready, remove bag")
            },
        )
        val edited = MarkStore(file).find(mark.id)!!
        assertEquals("Tea is ready, remove bag", edited.text)
        assertEquals("anchor-tea", edited.worldAnchorUuid)
        assertEquals("table-1", edited.surfaceUuid)
        assertEquals(SurfaceKind.TABLE, edited.surfaceKind)
    }

    @Test
    fun markStore_serializesConcurrentWritesAndSurvivesCallerCancellation() = runBlocking {
        val file = File(tempFolder.root, "concurrent.json")
        val store = MarkStore(file)
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))

        // Fan out 15 concurrent adds and ensure none are lost or reordered.
        val results = (1..15).map { idx ->
            async(Dispatchers.Default) {
                store.add(Mark.create("note-$idx", MarkKind.TEXT, null, null, pose))
            }
        }.awaitAll()
        assertTrue(results.all { it })
        assertEquals(15, store.marks.value.size)

        // Hold the single-threaded write queue with a barrier, enqueue add() on Dispatchers.Unconfined
        // so storeScope.async starts immediately, cancel the caller before the barrier opens, and verify
        // the write still commits to disk.
        val firstId = store.marks.value.first().id
        val enteredQueue = CountDownLatch(1)
        val releaseQueue = CountDownLatch(1)
        val blocker = launch(Dispatchers.Default) {
            store.updateById(firstId) { existing ->
                enteredQueue.countDown()
                releaseQueue.await(5, TimeUnit.SECONDS)
                existing
            }
        }
        assertTrue(enteredQueue.await(5, TimeUnit.SECONDS))

        val persistedAfterCancel = Mark.create("survives-cancel", MarkKind.TEXT, null, null, pose)
        val shortLived = launch(Dispatchers.Unconfined) {
            store.add(persistedAfterCancel)
        }
        shortLived.cancel(CancellationException("UI closed"))
        releaseQueue.countDown()
        blocker.join()
        store.awaitIdle()

        assertNotNull(store.find(persistedAfterCancel.id))
        val reloaded = MarkStore(file)
        assertNotNull(reloaded.find(persistedAfterCancel.id))
        assertEquals(store.marks.value.map { it.id }, reloaded.marks.value.map { it.id })
    }

    @Test
    fun markStore_removeAndRemoveCompletedReturnRemovedMarksAndReportDiskErrors() = runBlocking {
        val file = File(tempFolder.root, "ops.json")
        val store = MarkStore(file)
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))
        val active = Mark.create("open", MarkKind.TEXT, null, null, pose, worldAnchorUuid = "a-open")
        val doneA = Mark.create("doneA", MarkKind.TEXT, null, null, pose, worldAnchorUuid = "a-1").copy(done = true)
        val doneB = Mark.create("doneB", MarkKind.TEXT, null, null, pose, worldAnchorUuid = "a-2").copy(done = true)
        assertTrue(store.add(active))
        assertTrue(store.add(doneA))
        assertTrue(store.add(doneB))

        val cleared = store.removeCompleted()
        assertEquals(listOf(doneA.id, doneB.id), cleared?.map { it.id })
        assertEquals(listOf(active.id), store.marks.value.map { it.id })

        val removeResult = store.remove(active.id)
        assertTrue(removeResult is MarkRemoveResult.Success)
        assertEquals("a-open", (removeResult as MarkRemoveResult.Success).removed?.worldAnchorUuid)
        assertTrue(store.marks.value.isEmpty())

        // Writing to a directory path fails cleanly without mutating in-memory state.
        val unwritable = tempFolder.newFolder("not-a-file")
        val failingStore = MarkStore(unwritable)
        assertFalse(failingStore.add(active))
        assertTrue(failingStore.marks.value.isEmpty())
    }

    @Test
    fun markStore_skipsMalformedArrayItemBacksUpCorruptJsonAndRecoversBak() = runBlocking {
        val pose = Pose3(Vector3(0f, 1f, -1f), Quat(0f, 0f, 0f, 1f))
        val valid = Mark.create("valid note", MarkKind.TEXT, null, null, pose)

        // One malformed entry in a JSON array must not discard the valid entry.
        val mixedJson = "[${valid.toJson()}, \"corrupt-entry\", {\"id\":\"missing-worldPose\"}]"
        val parsed = marksFromJsonOrNull(mixedJson)
        assertNotNull(parsed)
        assertEquals(listOf(valid.id), parsed!!.map { it.id })

        // Completely corrupt JSON is backed up to .corrupt before returning empty.
        val corruptFile = File(tempFolder.root, "broken.json")
        corruptFile.writeText("{not valid json", Charsets.UTF_8)
        val fromCorrupt = MarkStore(corruptFile)
        assertTrue(fromCorrupt.marks.value.isEmpty())
        val backupCopy = File(corruptFile.path + ".corrupt")
        assertTrue(backupCopy.isFile)
        assertEquals("{not valid json", backupCopy.readText(Charsets.UTF_8))

        // AtomicFile legacy .bak file is recovered even when the main file is absent.
        val bakTarget = File(tempFolder.root, "recovered.json")
        File(bakTarget.path + ".bak").writeText(marksToJson(listOf(valid)), Charsets.UTF_8)
        val recovered = MarkStore(bakTarget)
        assertEquals(listOf(valid.id), recovered.marks.value.map { it.id })

        // Corrupt main file alongside a valid .bak preserves the corrupt main file AND recovers .bak.
        val corruptMainWithBak = File(tempFolder.root, "corrupt-with-bak.json")
        corruptMainWithBak.writeText("{truncated", Charsets.UTF_8)
        File(corruptMainWithBak.path + ".bak").writeText(marksToJson(listOf(valid)), Charsets.UTF_8)
        val recoveredFromBak = MarkStore(corruptMainWithBak)
        assertEquals(listOf(valid.id), recoveredFromBak.marks.value.map { it.id })
        assertEquals("{truncated", File(corruptMainWithBak.path + ".corrupt").readText(Charsets.UTF_8))

        // Zero-byte truncated main file alongside a valid .bak must also recover .bak (empty store writes "[]").
        val emptyMainWithBak = File(tempFolder.root, "zero-byte-with-bak.json")
        emptyMainWithBak.writeText("", Charsets.UTF_8)
        File(emptyMainWithBak.path + ".bak").writeText(marksToJson(listOf(valid)), Charsets.UTF_8)
        val recoveredFromZeroByte = MarkStore(emptyMainWithBak)
        assertEquals(listOf(valid.id), recoveredFromZeroByte.marks.value.map { it.id })
    }

    // ------------------------------------------------------------------ resolveMarkPose (#12)

    @Test
    fun resolveMarkPose_coversAllFiveSpatialFallbackTiers() {
        val wall = PlaneSurface(
            uuid = "wall-1",
            anchorPosition = Vector3(0f, 1.5f, -2f),
            anchorRotation = Quat(0f, 0f, 0f, 1f),
            center = Vector3(0f, 1.5f, -2f),
            normal = Vector3.FORWARD,
            axisU = Vector3.RIGHT,
            axisV = Vector3.UP,
            halfWidth = 1.5f,
            halfHeight = 1.0f,
            orientation = PlaneOrientation.VERTICAL,
        )
        val wallRot = facingQuat(Vector3.FORWARD, Vector3.UP)

        // Tier 1a: WorldAnchor within 4 cm of tracked plane projects onto plane + SURFACE_OFFSET.
        val markWithAnchor = Mark.create(
            text = "anchored",
            kind = MarkKind.TEXT,
            surfaceUuid = wall.uuid,
            localPose = Pose3(Vector3(0.5f, 0.1f, 0f), wallRot),
            worldPose = Pose3(Vector3(0.5f, 1.6f, -2f), wallRot),
            worldAnchorUuid = "wa-1",
        )
        val nearAnchor = Pose3(Vector3(0.4f, 1.7f, -1.98f), wallRot)
        val (pos1a, rot1a) = resolveMarkPose(markWithAnchor, wall, nearAnchor)!!
        assertVector(Vector3(0.4f, 1.7f, -2f + SURFACE_OFFSET), pos1a)
        assertVector(Vector3.FORWARD, rot1a.rotateVector(Vector3.FORWARD))

        // Tier 1b: WorldAnchor far from plane (>= 12 cm) stays at anchor position instead of snapping.
        val farAnchor = Pose3(Vector3(0.4f, 1.7f, -1.5f), wallRot)
        val (pos1b, _) = resolveMarkPose(markWithAnchor, wall, farAnchor)!!
        assertVector(Vector3(0.4f, 1.7f, -1.5f + SURFACE_OFFSET), pos1b)

        // Tier 2: Plane-local pose when anchor is unavailable strips legacy offset and adds SURFACE_OFFSET.
        val markLocal = markWithAnchor.copy(
            worldAnchorUuid = null,
            planePose = PlanePose(0f, 0f, offset = 0.006f),
            localPose = Pose3(Vector3(0.5f, 0.1f, 0.006f), wallRot),
        )
        val (pos2, _) = resolveMarkPose(markLocal, wall, anchorPose = null)!!
        assertVector(Vector3(0.5f, 1.6f, -2f + SURFACE_OFFSET), pos2)

        // Tier 3: Legacy PlanePose (u, v) without localPose recovers on the tracked surface.
        val markLegacyPlane = markLocal.copy(localPose = null, planePose = PlanePose(0.25f, -0.3f, 0f))
        val (pos3, _) = resolveMarkPose(markLegacyPlane, wall, anchorPose = null)!!
        assertVector(Vector3(0.25f, 1.2f, -2f + SURFACE_OFFSET), pos3)

        // Tier 4: Surface mark when plane is not tracked uses worldPose with upright alignment + SURFACE_OFFSET.
        val markNoSurface = markLocal.copy(planePose = PlanePose(0f, 0f, 0.006f))
        val (pos4, rot4) = resolveMarkPose(markNoSurface, surface = null, anchorPose = null)!!
        assertVector(Vector3(0.5f, 1.6f, -2f - 0.006f + SURFACE_OFFSET), pos4)
        assertVector(Vector3.UP, rot4.rotateVector(Vector3.UP))

        // Tier 5: Free-air mark returns its exact saved worldPose untouched.
        val airMark = Mark.create(
            text = "air",
            kind = MarkKind.TEXT,
            surfaceUuid = null,
            localPose = null,
            worldPose = Pose3(Vector3(1f, 2f, -3f), wallRot),
        )
        val (pos5, rot5) = resolveMarkPose(airMark, surface = null, anchorPose = null)!!
        assertVector(Vector3(1f, 2f, -3f), pos5)
        assertVector(Vector3.FORWARD, rot5.rotateVector(Vector3.FORWARD))

        // Floating Shared-Space mark has no room pose yet, so resolveMarkPose returns null cleanly.
        val floating = Mark.createFloating("Check PR #42", MarkKind.TEXT)
        assertFalse(floating.hasSpatialPose)
        assertEquals(SurfaceKind.WINDOW, floating.surfaceKind)
        assertNull(resolveMarkPose(floating, surface = wall, anchorPose = null))

        // Attaching spatial placement turns a floating mark into a room-anchored mark preserving id & text.
        val placed = floating.withSpatialPlacement(
            surfaceUuid = wall.uuid,
            localPose = Pose3(Vector3(0.2f, 0f, 0f), wallRot),
            worldPose = Pose3(Vector3(0.2f, 1.5f, -2f), wallRot),
            surfaceKind = SurfaceKind.WALL,
        )
        assertEquals(floating.id, placed.id)
        assertEquals(floating.text, placed.text)
        assertTrue(placed.hasSpatialPose)
        assertEquals(SurfaceKind.WALL, placed.surfaceKind)
        val (placedPos, _) = resolveMarkPose(placed, surface = wall, anchorPose = null)!!
        assertVector(Vector3(0.2f, 1.5f, -2f + SURFACE_OFFSET), placedPos)
    }

    @Test
    fun markStore_roundTripsFloatingNoteWithoutWorldPose() = runBlocking {
        val file = File(tempFolder.root, "floating-marks.json")
        val store = MarkStore(file)
        val floating = Mark.createFloating("Review design doc beside monitor", MarkKind.TEXT, now = 55_000L)
        assertTrue(store.add(floating))

        val loaded = MarkStore(file).find(floating.id)
        assertNotNull(loaded)
        assertFalse(loaded!!.hasSpatialPose)
        assertNull(loaded.worldPose)
        assertEquals(SurfaceKind.WINDOW, loaded.surfaceKind)
        assertEquals("Review design doc beside monitor", loaded.text)
    }

    // ------------------------------------------------------------------ AsrEngine (#5, #12)

    @Test
    fun asrEngine_queuesStartUntilInitCompletesWithoutRace() = runBlocking {
        val fake = FakeSpeechClient()
        val mainQueue = ArrayDeque<() -> Unit>()
        val engine = AsrEngine(
            application = null,
            client = fake,
            hasMicPermission = { true },
            formatString = { id, args -> "str:$id:${args.joinToString(",")}" },
            postToMain = { mainQueue.addLast(it) },
        )

        // start() while init is pending queues start; callback arrives on main queue strictly after.
        assertTrue(engine.start())
        assertEquals(AsrState.LISTENING, engine.state)
        assertEquals(0, fake.startCalls)

        fake.listener!!.onSpeechInitResult(0, null)
        while (mainQueue.isNotEmpty()) mainQueue.removeFirst().invoke()
        assertEquals(1, fake.startCalls)
        assertEquals(AsrState.LISTENING, engine.state)

        // Partial then final transcript flow.
        fake.listener!!.onSpeechMessage(SpeechAsrResult("buy", false, "s1"))
        while (mainQueue.isNotEmpty()) mainQueue.removeFirst().invoke()
        assertEquals("buy", engine.partial)

        val stopDeferred = async { engine.stopAndAwait(timeoutMillis = 500L) }
        delay(20)
        assertEquals(1, fake.stopCalls)
        fake.listener!!.onSpeechMessage(SpeechAsrResult("  buy milk  ", true, "s1"))
        while (mainQueue.isNotEmpty()) mainQueue.removeFirst().invoke()
        assertEquals("buy milk", stopDeferred.await())
        assertEquals(AsrState.IDLE, engine.state)
    }

    @Test
    fun asrEngine_handlesTimeoutFallbackCancelAndEngineStateError() = runBlocking {
        val fake = FakeSpeechClient()
        val engine = AsrEngine(
            application = null,
            client = fake,
            hasMicPermission = { true },
            formatString = { id, args -> "str:$id:${args.joinToString(",")}" },
            postToMain = { it() },
        )

        // Cancel while init is still pending must prevent delayed startAsr().
        assertTrue(engine.start())
        assertEquals("", engine.stopAndAwait())
        assertEquals(AsrState.IDLE, engine.state)
        fake.listener!!.onSpeechInitResult(0, null)
        assertEquals(0, fake.startCalls)

        // Timeout fallback uses last partial text and returns to IDLE.
        assertTrue(engine.start())
        assertEquals(1, fake.startCalls)
        fake.listener!!.onSpeechMessage(SpeechAsrResult("water plants", false, "s2"))
        assertEquals("water plants", engine.stopAndAwait(timeoutMillis = 40L))
        assertEquals(AsrState.IDLE, engine.state)

        // Coroutine cancellation during stopAndAwait cleans up WAITING_FINAL.
        assertTrue(engine.start())
        val job = launch { engine.stopAndAwait(timeoutMillis = 5_000L) }
        delay(20)
        assertEquals(AsrState.WAITING_FINAL, engine.state)
        job.cancel()
        job.join()
        assertEquals(AsrState.IDLE, engine.state)

        // ENGINE_STATE_ERROR (-1000) calls stopAsr() reset and records lastError.
        val stopsBefore = fake.stopCalls
        assertTrue(engine.start())
        fake.listener!!.onSpeechError(SpeechAsrError(-1000, "bad state", "s3"))
        assertEquals(stopsBefore + 1, fake.stopCalls)
        assertNotNull(engine.lastError)
        assertEquals(AsrState.IDLE, engine.state)

        // A late final/error from a timed-out previous session must not hijack or abort the next recording.
        assertTrue(engine.start())
        fake.listener!!.onSpeechMessage(SpeechAsrResult("old partial", false, "s-old"))
        assertEquals("old partial", engine.stopAndAwait(timeoutMillis = 30L))
        assertEquals(AsrState.IDLE, engine.state)

        assertTrue(engine.start())
        assertEquals(AsrState.LISTENING, engine.state)
        // Late callbacks from s-old arrive while s-new is actively listening.
        fake.listener!!.onSpeechMessage(SpeechAsrResult("stale final", true, "s-old"))
        fake.listener!!.onSpeechError(SpeechAsrError(-500, "stale err", "s-old"))
        assertEquals(AsrState.LISTENING, engine.state)
        assertEquals("", engine.partial)
        assertNull(engine.lastError)

        fake.listener!!.onSpeechMessage(SpeechAsrResult("fresh note", false, "s-new"))
        val newStop = async { engine.stopAndAwait(timeoutMillis = 500L) }
        delay(20)
        fake.listener!!.onSpeechMessage(SpeechAsrResult("fresh note", true, "s-new"))
        assertEquals("fresh note", newStop.await())
        assertEquals(AsrState.IDLE, engine.state)
    }

    @Test
    fun asrEngine_rejectsStartWithoutMicPermission() {
        val fake = FakeSpeechClient()
        val engine = AsrEngine(
            application = null,
            client = fake,
            hasMicPermission = { false },
            formatString = { id, _ -> "str:$id" },
            postToMain = { it() },
        )
        assertFalse(engine.start())
        assertEquals(0, fake.initCalls)
        assertEquals(0, fake.startCalls)
        assertNotNull(engine.lastError)
    }

    private class FakeSpeechClient : ISpeechClient {
        var listener: SpeechListener? = null
        var initCalls = 0
        var startCalls = 0
        var stopCalls = 0

        override fun initAsrEngine(application: Application?) {
            initCalls++
        }

        override fun startAsr(p0: Boolean, p1: Int, p2: Boolean): Int {
            startCalls++
            return 0
        }

        override fun stopAsr(): Int {
            stopCalls++
            return 0
        }

        override fun unInitAsrEngine(): Int = 0

        override fun setAsrResultCallback(listener: SpeechListener?) {
            this.listener = listener
        }
    }

    private fun assertVector(expected: Vector3, actual: Vector3) {
        assertEquals(expected.x, actual.x, 0.0001f)
        assertEquals(expected.y, actual.y, 0.0001f)
        assertEquals(expected.z, actual.z, 0.0001f)
    }
}

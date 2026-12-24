package com.qingning.impression

import android.app.Application
import com.pico.pps.sdk.speech.ISpeechClient
import com.pico.pps.sdk.speech.listener.SpeechListener
import com.pico.pps.sdk.speech.model.SpeechAsrError
import com.pico.pps.sdk.speech.model.SpeechAsrResult
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.plane.PlaneOrientation
import com.qingning.impression.content.MarkDoneOutcome
import com.qingning.impression.content.setMarkDone
import com.qingning.impression.data.MAX_MARK_LENGTH
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkRemoveResult
import com.qingning.impression.data.MarkStore
import com.qingning.impression.data.Pose3
import com.qingning.impression.data.marksFromJsonOrNull
import com.qingning.impression.data.shouldAcceptMarkEdit
import com.qingning.impression.speech.AsrEngine
import com.qingning.impression.speech.AsrState
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.PlaneSurface
import com.qingning.impression.stage.SURFACE_OFFSET
import com.qingning.impression.stage.StageInteractionState
import com.qingning.impression.stage.StageMessage
import com.qingning.impression.stage.StageMode
import com.qingning.impression.stage.StageUiState
import com.qingning.impression.stage.SurfaceHit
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
            surfaceUuid = "wall-1",
            localPose = local,
            worldPose = pose,
            worldAnchorUuid = "anchor-123",
        )
        assertTrue(store.add(mark))

        // Reload from disk and verify every persisted field.
        val reloaded = MarkStore(file)
        val loaded = reloaded.find(mark.id)
        assertNotNull(loaded)
        assertEquals("Check hallway keys", loaded!!.text)
        assertEquals("wall-1", loaded.surfaceUuid)
        assertEquals("anchor-123", loaded.worldAnchorUuid)
        assertEquals(0.3f, loaded.localPose!!.position.y, 0.0001f)

        // Marking done clears worldAnchorUuid and sets completedAt.
        assertTrue(reloaded.updateById(mark.id) { it.withDone(true, now = 9999L) })
        val done = MarkStore(file).find(mark.id)!!
        assertTrue(done.done)
        assertEquals(9999L, done.completedAt)
        assertNull(done.worldAnchorUuid)
    }

    @Test
    fun markStore_preservesAnchorOnEditAndLoadsLegacyKindFieldsCleanly() = runBlocking {
        val file = File(tempFolder.root, "calm-marks.json")
        val store = MarkStore(file)
        val pose = Pose3(Vector3(0.2f, 0.78f, -1.1f), facingQuat(Vector3.UP, Vector3.BACK))
        val createdAt = 10_000L
        val mark = Mark.create(
            text = "Steep herbal tea",
            surfaceUuid = "table-1",
            localPose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f)),
            worldPose = pose,
            worldAnchorUuid = "anchor-tea",
            now = createdAt,
        )
        assertTrue(store.add(mark))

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

        // Legacy JSON containing removed/unknown kind or surfaceKind keys still parses cleanly.
        val legacyJson = """[{"id":"legacy-1","text":"Old note","kind":"FUTURE_KIND","surfaceKind":"TABLE","createdAt":100,"done":false,"surfaceUuid":null,"localPose":null,"worldPose":null}]"""
        val legacyLoaded = marksFromJsonOrNull(legacyJson)
        assertNotNull(legacyLoaded)
        assertEquals(1, legacyLoaded!!.size)
        assertEquals("Old note", legacyLoaded.first().text)
        assertFalse(legacyLoaded.first().hasSpatialPose)
    }

    @Test
    fun markStore_serializesConcurrentWritesAndSurvivesCallerCancellation() = runBlocking {
        val file = File(tempFolder.root, "concurrent.json")
        val store = MarkStore(file)
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))

        // Fan out 15 concurrent adds and ensure none are lost or reordered.
        val results = (1..15).map { idx ->
            async(Dispatchers.Default) {
                store.add(Mark.create("note-$idx", null, null, pose))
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

        val persistedAfterCancel = Mark.create("survives-cancel", null, null, pose)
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
        val active = Mark.create("open", null, null, pose, worldAnchorUuid = "a-open")
        val doneA = Mark.create("doneA", null, null, pose, worldAnchorUuid = "a-1").copy(done = true)
        val doneB = Mark.create("doneB", null, null, pose, worldAnchorUuid = "a-2").copy(done = true)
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
    fun markStore_skipsMalformedArrayItemAndBacksUpCorruptJson() = runBlocking {
        val pose = Pose3(Vector3(0f, 1f, -1f), Quat(0f, 0f, 0f, 1f))
        val valid = Mark.create("valid note", null, null, pose)

        // One malformed entry in a JSON array must not discard the valid entry.
        val mixedJson = "[${valid.toJson()}, \"corrupt-entry\", {\"id\":\"missing-text\"}]"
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
    }

    // ------------------------------------------------------------------ resolveMarkPose (#12)

    @Test
    fun resolveMarkPose_coversAllFourSpatialFallbackTiers() {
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

        // Tier 2: Plane-local pose when anchor is unavailable projects onto plane + SURFACE_OFFSET.
        val markLocal = markWithAnchor.copy(worldAnchorUuid = null)
        val (pos2, _) = resolveMarkPose(markLocal, wall, anchorPose = null)!!
        assertVector(Vector3(0.5f, 1.6f, -2f + SURFACE_OFFSET), pos2)

        // Tier 3: Surface mark when plane is not tracked uses worldPose with upright alignment + SURFACE_OFFSET.
        val (pos3, rot3) = resolveMarkPose(markLocal, surface = null, anchorPose = null)!!
        assertVector(Vector3(0.5f, 1.6f, -2f + SURFACE_OFFSET), pos3)
        assertVector(Vector3.UP, rot3.rotateVector(Vector3.UP))

        // Tier 4: Free-air mark returns its exact saved worldPose untouched.
        val airMark = Mark.create(
            text = "air",
            surfaceUuid = null,
            localPose = null,
            worldPose = Pose3(Vector3(1f, 2f, -3f), wallRot),
        )
        val (pos4, rot4) = resolveMarkPose(airMark, surface = null, anchorPose = null)!!
        assertVector(Vector3(1f, 2f, -3f), pos4)
        assertVector(Vector3.FORWARD, rot4.rotateVector(Vector3.FORWARD))

        // Floating Shared-Space mark has no room pose yet, so resolveMarkPose returns null cleanly.
        val floating = Mark.createFloating("Check PR #42")
        assertFalse(floating.hasSpatialPose)
        assertNull(resolveMarkPose(floating, surface = wall, anchorPose = null))

        // Attaching spatial placement turns a floating mark into a room-anchored mark preserving id & text.
        val placed = floating.withSpatialPlacement(
            surfaceUuid = wall.uuid,
            localPose = Pose3(Vector3(0.2f, 0f, 0f), wallRot),
            worldPose = Pose3(Vector3(0.2f, 1.5f, -2f), wallRot),
        )
        assertEquals(floating.id, placed.id)
        assertEquals(floating.text, placed.text)
        assertTrue(placed.hasSpatialPose)
        val (placedPos, _) = resolveMarkPose(placed, surface = wall, anchorPose = null)!!
        assertVector(Vector3(0.2f, 1.5f, -2f + SURFACE_OFFSET), placedPos)
    }

    @Test
    fun markStore_roundTripsFloatingNoteWithoutWorldPose() = runBlocking {
        val file = File(tempFolder.root, "floating-marks.json")
        val store = MarkStore(file)
        val floating = Mark.createFloating("Review design doc beside monitor", now = 55_000L)
        assertTrue(store.add(floating))

        val loaded = MarkStore(file).find(floating.id)
        assertNotNull(loaded)
        assertFalse(loaded!!.hasSpatialPose)
        assertNull(loaded.worldPose)
        assertEquals("Review design doc beside monitor", loaded.text)
    }

    @Test
    fun shouldAcceptMarkEdit_allowsShorteningOverLimitVoiceNotes() {
        val exactLimit = "a".repeat(MAX_MARK_LENGTH)
        val overLimit = "a".repeat(MAX_MARK_LENGTH + 20)
        assertTrue(shouldAcceptMarkEdit("", exactLimit))
        assertFalse(shouldAcceptMarkEdit(exactLimit, exactLimit + "b"))
        // Cursor/selection update (same length) and Backspace (shorter) must remain editable.
        assertTrue(shouldAcceptMarkEdit(overLimit, overLimit))
        assertTrue(shouldAcceptMarkEdit(overLimit, overLimit.dropLast(1)))
        assertFalse(shouldAcceptMarkEdit(overLimit, overLimit + "b"))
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

        // An empty final frame after a valid partial transcript preserves the partial text.
        assertTrue(engine.start())
        fake.listener!!.onSpeechMessage(SpeechAsrResult("bring umbrella", false, "s-empty-final"))
        val emptyFinalStop = async { engine.stopAndAwait(timeoutMillis = 500L) }
        delay(20)
        fake.listener!!.onSpeechMessage(SpeechAsrResult("   ", true, "s-empty-final"))
        assertEquals("bring umbrella", emptyFinalStop.await())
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

    // ------------------------------------------------------------------ StageInteractionState (#11)

    @Test
    fun stageInteractionState_handlesShortPressTextLongPressVoiceEditGuardAndSinglePlace() = runBlocking {
        MarkFocus.resetForTest()
        val hit = SurfaceHit(
            surface = null,
            point = Vector3(0f, 1.4f, -2f),
            normal = Vector3.FORWARD,
            distance = 2f,
            rotation = facingQuat(Vector3.FORWARD, Vector3.UP),
        )
        var hasMic = true
        var asrRunning = AsrState.IDLE
        var asrPartialText = ""
        var asrFinalText = ""
        var asrCancelled = 0
        val created = mutableListOf<String>()
        val edited = mutableListOf<Pair<String, String>>()
        val placed = mutableListOf<String>()
        val ui = StageUiState()

        val state = StageInteractionState(
            scope = this,
            ui = ui,
            longPressVoiceEnabled = { true },
            hasAudioPermission = { hasMic },
            startAsr = {
                asrRunning = AsrState.LISTENING
                true
            },
            stopAndAwaitAsr = {
                asrRunning = AsrState.IDLE
                asrFinalText
            },
            cancelAsr = {
                asrCancelled++
                asrRunning = AsrState.IDLE
            },
            asrState = { asrRunning },
            asrPartial = { asrPartialText },
            asrLastError = { null },
            onCreateMark = { text, _ ->
                created.add(text)
                true
            },
            onUpdateMarkText = { id, text ->
                edited.add(id to text)
                true
            },
            onPlaceFloatingMark = { id, _ -> placed.add(id) },
            onSuppressHandGesture = {},
            textFor = { it.name },
            nowUptime = { 1000L },
            longPressMillis = 30L,
            toastDurationMillis = 200L,
            voicePollIntervalMillis = 10L,
        )

        // Short press opens TEXT_INPUT; confirmText creates a mark and returns to IDLE.
        assertTrue(state.beginPress(hit))
        state.endPress()
        assertEquals(StageMode.TEXT_INPUT, ui.mode)
        ui.draft = "  Lock balcony door  "
        state.confirmText()
        awaitCondition { ui.mode == StageMode.IDLE }
        assertEquals(listOf("Lock balcony door"), created)
        assertEquals(StageMode.IDLE, ui.mode)

        // Long press with mic permission enters LISTENING, rejects openEditMark, then saves voice mark.
        asrPartialText = "water"
        asrFinalText = "water the fern"
        assertTrue(state.beginPress(hit))
        awaitCondition { ui.mode == StageMode.LISTENING && ui.partial == "water" }
        assertEquals(StageMode.LISTENING, ui.mode)
        assertEquals("water", ui.partial)
        assertFalse(state.openEditMark("m-existing", "old", hit))
        assertEquals(StageMode.LISTENING, ui.mode)
        state.endPress()
        awaitCondition { ui.mode == StageMode.IDLE }
        assertEquals(StageMode.IDLE, ui.mode)
        assertEquals("water the fern", created.last())

        // Long press without mic permission falls back cleanly to TEXT_INPUT with toast.
        hasMic = false
        assertTrue(state.beginPress(hit))
        awaitCondition { ui.mode == StageMode.TEXT_INPUT }
        assertEquals(StageMode.TEXT_INPUT, ui.mode)
        assertEquals(StageMessage.MIC_MISSING_FALLBACK_TEXT.name, ui.toast)
        state.closeInput()
        assertEquals(StageMode.IDLE, ui.mode)

        // Floating-mark placement clears MarkFocus immediately so a fast second press cannot double-place.
        MarkFocus.requestPlace("float-1")
        assertTrue(state.beginPress(hit))
        state.endPress()
        assertNull(MarkFocus.pendingPlaceMarkId)
        assertEquals(listOf("float-1"), placed)

        // Open edit in IDLE updates mark in place.
        assertTrue(state.openEditMark("m-1", "old text", hit))
        assertEquals(StageMode.TEXT_INPUT, ui.mode)
        ui.draft = "updated text"
        state.confirmText()
        awaitCondition { ui.mode == StageMode.IDLE }
        assertEquals(listOf("m-1" to "updated text"), edited)
        assertEquals(StageMode.IDLE, ui.mode)

        // cancelAll aborts active voice capture cleanly.
        hasMic = true
        assertTrue(state.beginPress(hit))
        awaitCondition { ui.mode == StageMode.LISTENING }
        assertEquals(StageMode.LISTENING, ui.mode)
        state.cancelAll(clearToast = true)
        assertEquals(StageMode.IDLE, ui.mode)
        assertTrue(asrCancelled >= 1)
        MarkFocus.resetForTest()
    }

    @Test
    fun setMarkDone_releasesAnchorOnCompleteHandlesIdempotencyAndReportsDiskFailure() = runBlocking {
        MarkFocus.resetForTest()
        val file = File(tempFolder.root, "done-helper.json")
        val store = MarkStore(file)
        val pose = Pose3(Vector3(0f, 1.5f, -2f), Quat(0f, 0f, 0f, 1f))
        val mark = Mark.create("lock door", "wall-1", null, pose, worldAnchorUuid = "wa-lock")
        assertTrue(store.add(mark))
        MarkFocus.requestLocate(mark.id, coldEntry = false)
        assertTrue(MarkFocus.activatePending(mark.id))

        val releasedAnchors = mutableListOf<String>()
        var completedCallbacks = 0

        // Completing updates store, clears MarkFocus, releases OS anchor, and runs onCompleted.
        assertEquals(
            MarkDoneOutcome.UPDATED,
            setMarkDone(
                markId = mark.id,
                done = true,
                store = store,
                releaseAnchor = { releasedAnchors.add(it) },
                onCompleted = { completedCallbacks++ },
            ),
        )
        assertNull(MarkFocus.highlightedMarkId)
        assertEquals(listOf("wa-lock"), releasedAnchors)
        assertEquals(1, completedCallbacks)

        // Repeating completion or targeting a missing mark is ALREADY_IN_STATE with no side effects.
        assertEquals(
            MarkDoneOutcome.ALREADY_IN_STATE,
            setMarkDone(
                markId = mark.id,
                done = true,
                store = store,
                releaseAnchor = { releasedAnchors.add(it) },
                onCompleted = { completedCallbacks++ },
            ),
        )
        assertEquals(
            MarkDoneOutcome.ALREADY_IN_STATE,
            setMarkDone(markId = "non-existent", done = true, store = store),
        )
        assertEquals(1, releasedAnchors.size)
        assertEquals(1, completedCallbacks)

        // Restoring to active returns UPDATED without releasing anchors or invoking onCompleted.
        assertEquals(
            MarkDoneOutcome.UPDATED,
            setMarkDone(
                markId = mark.id,
                done = false,
                store = store,
                releaseAnchor = { releasedAnchors.add(it) },
                onCompleted = { completedCallbacks++ },
            ),
        )
        assertEquals(1, completedCallbacks)

        // Simulate write failure by replacing the store file with a directory while mark stays open in memory.
        assertTrue(file.delete())
        assertTrue(file.mkdir())
        MarkFocus.requestLocate(mark.id, coldEntry = false)
        assertEquals(
            MarkDoneOutcome.FAILED,
            setMarkDone(
                markId = mark.id,
                done = true,
                store = store,
                releaseAnchor = { releasedAnchors.add(it) },
                onCompleted = { completedCallbacks++ },
            ),
        )
        assertEquals(mark.id, MarkFocus.pendingMarkId)
        assertEquals(1, completedCallbacks)
        MarkFocus.resetForTest()
    }

    @Test
    fun stageInteractionState_handlesOrphanedVoiceCancelPollErrorAndEditSaveFailure() = runBlocking {
        MarkFocus.resetForTest()
        val hit = SurfaceHit(
            surface = null,
            point = Vector3(0f, 1.4f, -2f),
            normal = Vector3.FORWARD,
            distance = 2f,
            rotation = facingQuat(Vector3.FORWARD, Vector3.UP),
        )
        var asrRunning = AsrState.IDLE
        var asrError: String? = null
        var asrCancelled = 0
        val created = mutableListOf<String>()
        val ui = StageUiState()

        val state = StageInteractionState(
            scope = this,
            ui = ui,
            longPressVoiceEnabled = { true },
            hasAudioPermission = { true },
            startAsr = {
                asrError = null
                asrRunning = AsrState.LISTENING
                true
            },
            stopAndAwaitAsr = { "" },
            cancelAsr = {
                asrCancelled++
                asrRunning = AsrState.IDLE
            },
            asrState = { asrRunning },
            asrPartial = { "" },
            asrLastError = { asrError },
            onCreateMark = { text, _ ->
                created.add(text)
                true
            },
            onUpdateMarkText = { _, _ -> false },
            onPlaceFloatingMark = { _, _ -> },
            onSuppressHandGesture = {},
            textFor = { it.name },
            nowUptime = { 1000L },
            longPressMillis = 25L,
            toastDurationMillis = 200L,
            voicePollIntervalMillis = 10L,
        )

        // Pointer loss during long-press voice capture cancels ASR cleanly without creating a mark.
        assertTrue(state.beginPress(hit))
        awaitCondition { ui.mode == StageMode.LISTENING }
        assertEquals(StageMode.LISTENING, ui.mode)
        state.cancelActivePress()
        assertEquals(StageMode.IDLE, ui.mode)
        assertFalse(state.pressActive)
        assertEquals(1, asrCancelled)
        assertTrue(created.isEmpty())

        // ASR failure during polling exits LISTENING to IDLE and surfaces the error toast.
        assertTrue(state.beginPress(hit))
        awaitCondition { ui.mode == StageMode.LISTENING }
        assertEquals(StageMode.LISTENING, ui.mode)
        asrError = "mic disconnected"
        asrRunning = AsrState.IDLE
        awaitCondition { ui.mode == StageMode.IDLE && ui.toast == "mic disconnected" }
        assertEquals(StageMode.IDLE, ui.mode)
        assertEquals("mic disconnected", ui.toast)
        state.endPress()

        // Edit write failure keeps TEXT_INPUT open with SAVE_FAILED toast so user text is preserved.
        assertTrue(state.openEditMark("m-1", "existing", hit))
        ui.draft = "edited text"
        state.confirmText()
        awaitCondition { !ui.savingText && ui.toast == StageMessage.SAVE_FAILED.name }
        assertEquals(StageMode.TEXT_INPUT, ui.mode)
        assertEquals("edited text", ui.draft)
        assertEquals(StageMessage.SAVE_FAILED.name, ui.toast)
        state.closeInput()
        MarkFocus.resetForTest()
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

    private suspend fun awaitCondition(timeoutMillis: Long = 1000L, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!condition() && System.nanoTime() < deadline) {
            delay(5)
        }
    }

    private fun assertVector(expected: Vector3, actual: Vector3) {
        assertEquals(expected.x, actual.x, 0.0001f)
        assertEquals(expected.y, actual.y, 0.0001f)
        assertEquals(expected.z, actual.z, 0.0001f)
    }
}

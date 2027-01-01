// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.stslex.workeeper.app.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.stslex.workeeper.app.common.di.AppUiPhase
import io.github.stslex.workeeper.core.core.images.ImageRef
import io.github.stslex.workeeper.core.core.images.ImageStorage
import io.github.stslex.workeeper.core.core.images.model.ImageSaveResult
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreAttempt
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreTerminal
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.backup.api.scheduling.BackupErrorCode
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialog
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserAction
import io.github.stslex.workeeper.feature.app_dialogs.api.model.AppDialogUserChoice
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSThread
import platform.posix.EIO
import platform.posix.ENOSPC
import platform.posix.set_posix_errno
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class IosRuntimeTest {
    @Test
    fun directExerciseReadHoldsFirstLeaseThroughChildCleanup() = onMain {
        val fixture = IosGraphFixture()
        val runtime = IosRuntime(StartupImages, { false }, { fixture.database }, deadlineMillis = 500)
        try {
            runtime.start()
            val first = runtime.awaitGeneration()
            val entered = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            coroutineScope {
                val reader = async {
                    runtime.withDatabase { db ->
                        launch {
                            entered.complete(Unit)
                            try {
                                finish.await()
                            } finally {
                                withContext(NonCancellable) { assertNull(db.exerciseDao.getById(Uuid.NIL)) }
                            }
                        }
                    }
                }
                entered.await()
                try {
                    runtime.refresh(first.id).join()
                    assertEquals(
                        IosHostProblem.TransitionFailed,
                        runtime.problem.value,
                        "Refresh escaped an independent direct DAO lease",
                    )
                } finally {
                    finish.complete(Unit)
                }
                reader.await()
            }
            runtime.retry().join()
            val second = runtime.awaitGeneration()
            assertEquals(first.id + 1, second.id)
            var staleResolved = false
            assertFails { runtime.withDatabase(first.id) { staleResolved = true } }
            assertFalse(staleResolved)
            runtime.withDatabase(second.id) { db -> assertNull(db.exerciseDao.getById(Uuid.NIL)) }
        } finally {
            withContext(NonCancellable) {
                runtime.dispose().join()
                assertTrue(runtime.isDisposed)
                fixture.close(databaseAlreadyClosed = true)
            }
        }
    }

    @Test
    fun refreshDrainsExactUiAndDatabaseUsersBeforePublishing() = onMain {
        val fixture = IosGraphFixture()
        var opens = 0
        val runtime = IosRuntime(StartupImages, { false }, {
            assertFalse(NSThread.isMainThread)
            opens++
            fixture.database
        }, deadlineMillis = 500)
        try {
            runtime.start()
            val first = runtime.awaitGeneration()
            val token = checkNotNull(runtime.admitUiGeneration(first.id))
            val original = runtime.resolve() as IosAppGraph
            val oldHost = original.reinitializer
            val readerStarted = CompletableDeferred<Unit>()
            val releaseReader = CompletableDeferred<Unit>()
            coroutineScope {
                val read = async {
                    original.transactions {
                        val database = original.appDatabase
                        readerStarted.complete(Unit)
                        releaseReader.await()
                        assertNull(database.trainingDao.getById(Uuid.NIL))
                        database
                    }
                }
                readerStarted.await()
                oldHost.reinitialize()
                oldHost.reinitialize()
                runtime.problem.first { it != null }
                assertTrue(original.appScopeLifetime.isActive)
                assertNull(runtime.admitUiGeneration(first.id))
                assertFails { runtime.resolve() }
                runtime.releaseUiGeneration(token)
                runtime.retry().join()
                assertNotNull(runtime.problem.value, "Refresh completed with an admitted Room transaction")
                assertNull(runtime.currentId())
                assertTrue(original.appScopeLifetime.isActive)
                releaseReader.complete(Unit)
                assertSame(original.appDatabase, read.await())
            }
            runtime.retry().join()
            val next = runtime.awaitGeneration()
            assertEquals(first.id + 1, next.id)
            assertNotSame(first.viewModelStoreOwner, next.viewModelStoreOwner)
            assertFalse(original.appScopeLifetime.isActive)
            assertNull(runtime.admitUiGeneration(first.id))
            val grant = checkNotNull(runtime.admitUiGeneration(next.id))
            val graph = runtime.resolve() as IosAppGraph
            assertNotSame(original, graph)
            assertSame(original.appDatabase, graph.appDatabase)
            assertEquals(1, opens)
            runtime.releaseUiGeneration(grant)
            oldHost.reinitialize()
            runtime.openRecovery(null)
            runtime.openRecovery(first.id)
            assertEquals(next.id, runtime.currentId())
            runtime.openRecovery(next.id)
            assertEquals(IosHostProblem.RecoveryRequested, runtime.problem.value)
            assertNull(runtime.currentId())
            assertNull(runtime.admitUiGeneration(next.id))
            assertFails { runtime.resolve() }
            var entered = false
            assertFails { runtime.withDatabase { entered = true } }
            assertFalse(entered)
            runtime.refresh(next.id).join()
            assertEquals(IosHostProblem.RecoveryRequested, runtime.problem.value)
            runtime.retry().join()
            val recovered = runtime.awaitGeneration()
            assertEquals(next.id + 1, recovered.id)
            runtime.withDatabase(recovered.id) { db -> assertSame(original.appDatabase, db) }
        } finally {
            withContext(NonCancellable) {
                runtime.dispose().join()
                assertTrue(runtime.isDisposed, "The fixture still owns its database")
                fixture.close(databaseAlreadyClosed = true)
            }
        }
    }

    @Test
    fun navigationOpensDatabaseIndependentRecovery() {
        val fixture = IosGraphFixture()
        val runtime = IosRuntime(StartupImages, { false }, { fixture.database })
        try {
            // Room opens on IO and publishes on the Darwin main run loop.
            onMain {
                runtime.start()
                val graph = runtime.servingGraph()
                graph.appDialogRepository.publish(AppDialog.RestoreFailure(BackupErrorCode.Unknown, newRestoreOwner()))
            }
            runComposeUiTest {
                setContent { WorkeeperRoot(runtime) }
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodesWithText("Restore failed", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithText("Report").assertDoesNotExist()
                onNodeWithText("Export diagnostics").assertDoesNotExist()
                onNodeWithText("OK").performClick()
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodesWithText("Restore failed", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
                }
                onNodeWithTag("HomeGraph").assertIsDisplayed()
                runOnIdle { (runtime.resolve() as IosAppGraph).navigator.openRecovery() }
                waitForIdle()
                onNodeWithText("Workeeper recovery").assertIsDisplayed()
                onNodeWithText("Retry").assertIsDisplayed()
                onNodeWithTag("HomeGraph").assertDoesNotExist()
                assertNull(runtime.currentId())
            }
        } finally {
            onMain {
                runtime.dispose().join()
                assertTrue(runtime.isDisposed)
                fixture.close(databaseAlreadyClosed = true)
            }
        }
    }

    @Test
    fun supersededUndoDelayedChoiceLeavesNewerUndoUsable() = onMain {
        verifySupersededUndo(SupersededUndoCase.Delayed, StartupImages) { servingGraph() }
    }

    @Test
    fun supersededUndoResurfacedConfirmationKeepsNewerRestoreServing() = onMain {
        verifySupersededUndo(SupersededUndoCase.Resurfaced, StartupImages) { servingGraph() }
    }

    @Test
    fun confirmUndoKeepsServingOneByteShortAndAppliesAtCapacity() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.OneByteShort) { servingGraph() }
    }

    @Test
    fun confirmUndoRestoresExactPreImageAtCapacity() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.Exact) { servingGraph() }
    }

    @Test
    fun confirmUndoKeepsServingAfterValidationCopyEnospc() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.CopyEnospc) { servingGraph() }
    }

    @Test
    fun confirmUndoRechecksCapacityAfterValidationCopy() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.CapacityDrop) { servingGraph() }
    }

    @Test
    fun confirmUndoKeepsServingWhenUndoSchemaValidationFails() = onMain {
        verifyUndoCapacity(StartupImages, UndoCapacityCase.CorruptUndo) { servingGraph() }
    }

    @Test
    fun cleanupRegistrySweepsOnlyVerifiedOrphans() = onMain {
        compareRegistryCleanup { sandbox ->
            IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage())
        }
    }

    @Test
    fun intactIdentityWithMissingTrainingTagsMustBeRejected() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val runtime = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage())
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "P") }
            val initial = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("A"), sandbox.context)
            val prior = UndoRef(assertNotNull(assertIs<IosReplacementResult.Serving>(initial).owner))
            val generation = assertNotNull(runtime.currentId())
            runtime.withDatabase(generation) { it.trainingDao.updateName(sandbox.row, "A with late write") }
            val before = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(prior, before.activeUndo?.ref)
            val priorDigest = sandbox.files.undoDigest(prior)
            val dialogs = runtime.servingGraph().appDialogRepository
            val displayed = assertIs<AppDialog.RestoreSuccess>(dialogs.currentDialog.first())
            assertEquals(prior.owner, displayed.terminalOwner)
            val incoming = sandbox.snapshot("B incomplete")
            removeTrainingTagsWithIntactRoomIdentity(sandbox.files.assets + "/" + incoming)

            sandbox.verifyRejectedStaging(prior, incoming) {
                val result = runtime.replace(generation, incoming, sandbox.context)
                assertIs<IosReplacementResult.Rejected>(result, "Invalid Room schema crossed staging and reached Home")
                assertEquals(generation, runtime.currentId())
                assertEquals(before, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
                assertEquals(priorDigest, sandbox.files.undoDigest(prior))
                assertEquals(displayed, dialogs.currentDialog.first())
                runtime.withDatabase(generation) { db ->
                    assertEquals("A with late write", db.trainingDao.getById(sandbox.row)?.name)
                    assertTrue(db.trainingTagDao.getTagUuids(sandbox.row).isEmpty())
                }
                result.owner
            }
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun damagedOriginalWithoutUndoStaysSealedAcrossRetryAndFreshStart() = onMain {
        verifyDamagedOriginalAdmission(StartupImages)
    }

    @Test
    fun healthyOriginalRemainsUsableAfterPreclaimCapacityRejection() = onMain {
        verifyHealthyOriginalAdmission(StartupImages)
    }

    @Test
    fun incompleteLivePreimageCannotClaimRestore() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val barriers = mutableListOf<IosReplacementBarrier>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            barrier = { phase, _ -> barriers += phase },
        )
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "P") }
            val initial = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("A"), sandbox.context)
            val prior = UndoRef(assertNotNull(assertIs<IosReplacementResult.Serving>(initial).owner))
            val priorDigest = sandbox.files.undoDigest(prior)
            val retained = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(prior, retained.activeUndo?.ref)
            assertNull(retained.attempt)
            assertNull(retained.terminalOutbox)
            runtime.withDatabase { it.trainingDao.updateName(sandbox.row, "A with late write") }
            removeTrainingTagsWithIntactRoomIdentity(sandbox.files.livePath)
            barriers.clear()

            val result = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("B"), sandbox.context)
            assertEquals(listOf(IosReplacementBarrier.Staged), barriers, "Restore claimed an incomplete pre-image")
            assertTrue(result is IosReplacementResult.Rejected || result is IosReplacementResult.RecoveryRequired)
            assertEquals(retained, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
            assertEquals(priorDigest, sandbox.files.undoDigest(prior))
            assertEquals(listOf("A with late write", "P"), sandbox.imageRows(prior))
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun malformedSameInstallRecordMustSealAfterRename() {
        for (raw in listOf("", "not-an-installation-id", null)) {
            onMain { verifyInterruptedRestore(raw) }
        }
    }

    private suspend fun verifyInterruptedRestore(raw: String?) {
        val sandbox = IosRestoreTestSandbox()
        try {
            sandbox.create()
            val (undo, prior) = sandbox.parkAfterRename()
            assertEquals(listOf("B", "A with late write", "P"), sandbox.imageRows(undo, prior))
            val files = sandbox.imageContents()
            val retained = sandbox.breakAttemptEpoch(raw)
            repeat(2) {
                sandbox.verifyColdStartAndRetry {
                    assertEquals(retained, sandbox.store.data.first())
                    assertEquals(files, sandbox.imageContents())
                }
            }
            assertEquals(listOf("B", "A with late write", "P"), sandbox.imageRows(undo, prior))
        } finally {
            sandbox.close()
        }
    }

    private suspend fun IosRestoreTestSandbox.parkAfterRename(): Pair<UndoRef, UndoRef> {
        var interrupt: suspend (IosReplacementBarrier) -> Unit = {}
        val first = IosRuntime(
            StartupImages,
            { false },
            this::open,
            storage = storage(),
            barrier = { phase, _ -> interrupt(phase) },
        )
        try {
            first.start().join()
            first.withDatabase { seed(it, "P") }
            val initial = first.replace(checkNotNull(first.currentId()), snapshot("A"), context)
            assertIs<IosReplacementResult.Serving>(initial)
            val prior = assertNotNull(assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state.activeUndo)
            interrupt = { phase ->
                if (phase == IosReplacementBarrier.Staged) {
                    first.withDatabase { it.trainingDao.updateName(row, "A with late write") }
                }
                check(phase != IosReplacementBarrier.Renamed) { "Stop after synced rename" }
            }
            val result = first.replace(checkNotNull(first.currentId()), snapshot("B"), context)
            val owner = assertIs<IosReplacementResult.RecoveryRequired>(result).owner
            val state = assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state
            assertEquals(owner, state.attempt?.id)
            assertEquals(RestoreAttempt.Phase.Prepared, state.attempt?.phase)
            assertEquals(prior, state.activeUndo)
            assertNull(state.terminalOutbox)
            assertNull(first.currentId())
            return UndoRef(owner) to prior.ref
        } finally {
            first.dispose().join()
        }
    }

    private suspend fun IosRestoreTestSandbox.verifyColdStartAndRetry(checkEvidence: suspend () -> Unit) {
        var opens = 0
        var publications = 0
        val cold = IosRuntime(
            StartupImages,
            { false },
            openDatabase = { create ->
                opens++
                open(create)
            },
            storage = storage(),
            publishTerminal = { graph, terminal ->
                publications++
                graph.appDialogRepository.publish(terminal.toDialog())
            },
        )
        try {
            cold.start().join()
            cold.assertCorruptRecovery(this, IosHostProblem.TransitionFailed)
            checkEvidence()
            cold.retry().join()
            cold.assertCorruptRecovery(this, IosHostProblem.RetryFailed)
            checkEvidence()
            assertEquals(0, publications)
            assertEquals(0, opens)
        } finally {
            cold.dispose().join()
        }
    }

    private suspend fun IosRuntime.assertCorruptRecovery(sandbox: IosRestoreTestSandbox, expected: IosHostProblem) {
        val id = currentId()
        assertNull(id, "Malformed same-install Prepared record admitted a serving generation")
        assertEquals(expected, problem.value)
        assertNull(admitUiGeneration(1))
        assertFails { resolve() }
        var entries = 0
        assertFails {
            withDatabase {
                entries++
                it.trainingDao.getById(sandbox.row)
            }
        }
        assertEquals(0, entries)
        val corrupt = assertIs<RestoreProtocolRead.Corrupt>(sandbox.journal.readProtocol())
        assertContains(corrupt.reason.lowercase(), "epoch")
        assertContains(corrupt.reason.lowercase(), "attempt")
    }

    @Test
    fun corruptJournalSealsOrdinaryRoomAndShowsRecoveryThroughRetry() {
        val sandbox = IosRestoreTestSandbox()
        var opens = 0
        var entered = false
        val runtime = IosRuntime(StartupImages, { false }, {
            opens++
            sandbox.open(it)
        }, storage = sandbox.storage())
        try {
            onMain {
                sandbox.create()
                sandbox.corrupt()
                runtime.start().join()
                assertNotNull(runtime.problem.value)
                assertFails { runtime.withDatabase { entered = true } }
                assertNull(runtime.currentId())
            }
            runComposeUiTest {
                setContent { WorkeeperRoot(runtime) }
                onNodeWithText("Workeeper recovery").assertIsDisplayed()
                onNodeWithTag("HomeGraph").assertDoesNotExist()
            }
            onMain {
                runtime.retry().join()
                assertEquals(IosHostProblem.RetryFailed, runtime.problem.value)
                assertFails { runtime.withDatabase { entered = true } }
                assertNull(runtime.currentId())
            }
            assertFalse(entered)
            assertEquals(0, opens)
        } finally {
            onMain {
                runtime.dispose().join()
                sandbox.close()
            }
        }
    }

    @Test
    fun freshStartCleansAbandonedStageBeforeValidationAndPreservesPrior() = onMain {
        verifyAbandonedStage(StageFault.None)
    }

    @Test
    fun freshStartRetriesAfterUnsafeAbandonedStagePathIsReplaced() = onMain {
        verifyAbandonedStage(StageFault.UnsafePartial)
    }

    @Test
    fun freshStartRetriesAfterOneShotSyncDirectoryFailureDuringStageCleanup() = onMain {
        verifyAbandonedStage(StageFault.OneShotSync)
        verifyAbandonedStage(StageFault.PersistentSync)
    }

    @Test
    fun freshStartReclaimsOtherIssuedValidationScratchBeforeLiveCopy() = onMain {
        val fs = FileSystem.SYSTEM
        val io = object : IosRestoreSyscalls by DarwinRestoreSyscalls {
            var stale = emptyList<Path>()
            var blockedBy = emptyList<Path>()
            val copies = mutableListOf<String>()

            override fun copyLive(live: String, scratch: String) {
                blockedBy = stale.filter(fs::exists)
                check(blockedBy.isEmpty()) { "Stale validation scratch blocks the live copy" }
                DarwinRestoreSyscalls.copyLive(live, scratch)
                copies += scratch
            }
        }
        val sandbox = IosRestoreTestSandbox(io)
        val runtime = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage())
        try {
            sandbox.create()
            val first = RestoreOwnerId("00000000-0000-4000-8000-000000000001")
            val other = RestoreOwnerId("00000000-0000-4000-8000-000000000002")
            val foreign = RestoreOwnerId("00000000-0000-4000-8000-000000000003")
            sandbox.journal.registerAssets(other)
            sandbox.journal.registerAssets(first)
            assertEquals(first, sandbox.journal.issuedOwnerForLiveValidation())

            val assets = sandbox.files.assets.toPath()
            val snapshot = assets / sandbox.snapshot("A")
            val unrelated = listOf(assets / "validation_$foreign.db", assets / sandbox.files.undo(UndoRef(foreign)))
            io.stale = listOf("", ".creating", ".lck", "-wal", "-shm", "-journal").map {
                assets / "validation_$other.db$it"
            }
            withContext(Dispatchers.IO) {
                fs.copy(snapshot, sandbox.files.livePath.toPath())
                io.stale.forEach { fs.write(it) { writeUtf8("stale") } }
                unrelated.forEach { fs.write(it) { writeUtf8("unrelated") } }
            }

            runtime.start().join()
            assertTrue(io.blockedBy.isEmpty(), "The live copy was blocked by ${io.blockedBy}")
            assertEquals(listOf((assets / "validation_$first.db").toString()), io.copies)
            val id = assertNotNull(runtime.currentId())
            assertNull(runtime.problem.value)
            assertEquals("A", runtime.withDatabase(id) { it.trainingDao.getById(sandbox.row)?.name })
            withContext(Dispatchers.IO) {
                assertTrue(io.stale.none(fs::exists))
                unrelated.forEach { assertEquals("unrelated", fs.read(it) { readUtf8() }) }
            }
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    private enum class StageFault { None, UnsafePartial, OneShotSync, PersistentSync }

    private suspend fun verifyAbandonedStage(fault: StageFault) {
        val fs = FileSystem.SYSTEM
        val io = AbandonedStageIo()
        val sandbox = IosRestoreTestSandbox(io)
        fun runtime() = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage())
        val first = runtime()
        val restarted = runtime()
        try {
            sandbox.create()
            first.start().join()
            first.withDatabase { sandbox.seed(it, "P") }
            val result = first.replace(assertNotNull(first.currentId()), sandbox.snapshot("A"), sandbox.context)
            val prior = UndoRef(assertNotNull(assertIs<IosReplacementResult.Serving>(result).owner))
            first.dispose().join()
            assertTrue(first.isDisposed)

            val source = RestoreSourceRef(newRestoreOwner())
            val incoming = sandbox.snapshot("B")
            val files = sandbox.files
            val assets = files.assets.toPath()
            val staged = assets / files.staged(source)
            val partial = assets / "${files.staged(source)}.creating"
            val foreign = assets / files.staged(RestoreSourceRef(newRestoreOwner()))
            val undoPartial = assets / "${files.undo(UndoRef(source.owner))}.creating"
            val foreignUndoPartial = assets / "${files.undo(UndoRef(newRestoreOwner()))}.creating"
            sandbox.journal.registerAssets(source.owner)
            withContext(Dispatchers.IO) {
                files.stage(incoming, source)
                fs.copy(staged, foreign)
                if (fault == StageFault.UnsafePartial) fs.createDirectory(partial)
                if (fault == StageFault.None) {
                    fs.write(undoPartial) { writeUtf8("abandoned undo") }
                    fs.write(foreignUndoPartial) { writeUtf8("unrelated undo") }
                }
            }
            val digest = files.undoDigest(prior)
            val before = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(prior, before.activeUndo?.ref)
            assertNull(before.attempt)
            assertNull(before.terminalOutbox)

            suspend fun assertBlocked(problem: IosHostProblem) {
                assertEquals(0, io.validationWrites, "Undo validation wrote before cleanup synced")
                assertEquals(0, io.liveCopies, "Live validation copied before cleanup synced")
                assertNull(restarted.currentId())
                assertEquals(problem, restarted.problem.value)
                assertEquals(digest, files.undoDigest(prior))
                assertEquals(before, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
            }

            io.blockWhilePresent = listOfNotNull(staged, partial, undoPartial.takeIf { fault == StageFault.None })
            val syncFault = fault in listOf(StageFault.OneShotSync, StageFault.PersistentSync)
            if (syncFault) {
                // An earlier owner can sync the same directory before this owner's staged file is unlinked.
                io.failSync = { !fs.exists(staged) && (fault == StageFault.PersistentSync || io.failedSyncs == 0) }
            }
            restarted.start().join()
            if (fault == StageFault.None) {
                withContext(Dispatchers.IO) {
                    assertEquals("unrelated undo", fs.read(foreignUndoPartial) { readUtf8() })
                }
                assertTrue(
                    io.blockedBy.isEmpty(),
                    "Prior undo validation hit ENOSPC while ${io.blockedBy} still existed",
                )
            } else {
                assertBlocked(IosHostProblem.TransitionFailed)
                assertEquals(if (syncFault) 1 else 0, io.failedSyncs)
                if (syncFault) {
                    withContext(Dispatchers.IO) { assertTrue(io.blockWhilePresent.none(fs::exists)) }
                }
                if (fault == StageFault.UnsafePartial) {
                    withContext(Dispatchers.IO) {
                        assertTrue(fs.metadata(partial).isDirectory)
                        fs.delete(partial)
                        fs.copy(foreign, partial)
                    }
                }
                if (fault == StageFault.PersistentSync) {
                    restarted.retry().join()
                    assertBlocked(IosHostProblem.RetryFailed)
                    assertEquals(2, io.failedSyncs)
                    val syncsBeforeRecovery = io.syncsBeforeValidation
                    io.failSync = null
                    restarted.retry().join()
                    assertTrue(
                        io.syncsBeforeValidation > syncsBeforeRecovery,
                        "Recovery did not sync before validation",
                    )
                } else {
                    restarted.retry().join()
                }
            }
            assertNotNull(restarted.currentId())
            assertNull(restarted.problem.value)
            assertTrue(io.validationWrites > 0)
            assertEquals(1, io.liveCopies)
            assertEquals("A", restarted.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
            assertEquals(before, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
            assertEquals(digest, files.undoDigest(prior))
            withContext(Dispatchers.IO) {
                assertTrue(io.blockWhilePresent.none(fs::exists))
                assertEquals(fs.read(assets / incoming) { readByteString() }, fs.read(foreign) { readByteString() })
            }
        } finally {
            if (!first.isDisposed) first.dispose().join()
            restarted.dispose().join()
            sandbox.close()
        }
    }

    private class AbandonedStageIo : IosRestoreSyscalls by DarwinRestoreSyscalls {
        var blockWhilePresent = emptyList<Path>()
        var blockedBy = emptyList<Path>()
        var failSync: (() -> Boolean)? = null
        var failedSyncs = 0
        var syncsBeforeValidation = 0
        var validationWrites = 0
        var liveCopies = 0

        override fun syncDirectory(dir: Int): Int {
            if (failSync?.invoke() == true) {
                failedSyncs++
                set_posix_errno(EIO)
                return -1
            }
            val result = DarwinRestoreSyscalls.syncDirectory(dir)
            val beforeValidation = validationWrites == 0 && liveCopies == 0
            if (result == 0 && blockWhilePresent.isNotEmpty() && beforeValidation) {
                syncsBeforeValidation++
            }
            return result
        }

        override fun writeBytes(fd: Int, source: CPointer<ByteVar>, size: ULong): Long {
            if (blockWhilePresent.isNotEmpty()) {
                validationWrites++
                blockedBy = blockWhilePresent.filter(FileSystem.SYSTEM::exists)
                if (blockedBy.isNotEmpty()) {
                    set_posix_errno(ENOSPC)
                    return -1
                }
            }
            return DarwinRestoreSyscalls.writeBytes(fd, source, size)
        }

        override fun copyLive(live: String, scratch: String) {
            if (blockWhilePresent.isNotEmpty()) liveCopies++
            DarwinRestoreSyscalls.copyLive(live, scratch)
        }
    }

    @Test
    fun ambiguousConfirmUndoClaimRetiresGenerationBeforeRetry() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val storage = sandbox.storage()
        val protocol = object : RestoreStateRepository by storage.protocol {
            override suspend fun beginAttempt(attempt: RestoreAttempt): Boolean {
                check(storage.protocol.beginAttempt(attempt))
                return attempt !is RestoreAttempt.Rollback
            }
        }
        val epochs = DialogReadEpoch(storage.epochs)
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = IosRestoreStorage(epochs, storage.journal, protocol, storage.files),
        )
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "A") }
            val restoreResult = runtime.replace(
                assertNotNull(runtime.currentId()),
                sandbox.snapshot("B"),
                sandbox.context,
            )
            val restoreOwner = assertNotNull(assertIs<IosReplacementResult.Serving>(restoreResult).owner)
            val serving = runtime.servingGraph()
            val success = assertIs<AppDialog.RestoreSuccess>(serving.appDialogRepository.currentDialog.first())
            assertEquals(restoreOwner, success.terminalOwner)
            chooseThroughStore(runtime, serving, epochs, success, AppDialogUserAction.RequestUndo)
            val confirmation = assertIs<AppDialog.UndoRestoreConfirmation>(
                serving.appDialogRepository.currentDialog.first(),
            )
            assertEquals(UndoRef(restoreOwner), confirmation.undoRef)
            val captured = runtime.captureGeneration("unsaved-undo")
            assertSame(serving, captured.graph)
            chooseThroughStore(runtime, serving, epochs, confirmation, AppDialogUserAction.ConfirmUndo)
            val claimed = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            val rollback = assertIs<RestoreAttempt.Rollback>(claimed.attempt)
            assertEquals(confirmation.undoRef, rollback.sourceRef)
            assertEquals(RestoreAttempt.RollbackOrigin.UserUndo, rollback.origin)
            assertEquals(RestoreAttempt.Phase.Prepared, rollback.phase)
            assertEquals(confirmation.undoRef, claimed.activeUndo?.ref)
            assertNull(claimed.terminalOutbox)
            assertNull(runtime.currentId())
            assertEquals(IosHostProblem.TransitionFailed, runtime.problem.value)
            assertNull(runtime.admitUiGeneration(captured.id))
            assertFails { runtime.resolve() }
            var entered = false
            assertFails { runtime.withDatabase { entered = true } }
            assertFalse(entered)
            captured.assertRetired("before retry after durable ConfirmUndo claim lost reply")
            runtime.retry().join()
            val next = runtime.awaitGeneration()
            assertTrue(captured.id < next.id)
            assertNotSame(captured.viewModelOwner, next.viewModelStoreOwner)
            assertNull(runtime.problem.value)
            val recoveredGraph = runtime.servingGraph()
            assertNotSame(captured.graph, recoveredGraph)
            assertNotSame(captured.lifetime, recoveredGraph.appScopeLifetime)
            assertTrue(recoveredGraph.appScopeLifetime.isActive)
            assertEquals("A", runtime.withDatabase(next.id) { it.trainingDao.getById(sandbox.row)?.name })
            assertFails { runtime.withDatabase(captured.id) { entered = true } }
            assertFalse(entered)
            val terminal = assertIs<AppDialog.UndoRestoreSuccess>(
                recoveredGraph.appDialogRepository.currentDialog.first(),
            )
            assertEquals(rollback.id, terminal.terminalOwner)
            val final = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(final.attempt)
            assertNull(final.activeUndo)
            assertNull(final.terminalOutbox)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun ambiguousPreparedClaimBlocksUntilRetryRestoresExactImage() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val protocol = object : RestoreStateRepository by sandbox.journal {
            override suspend fun beginAttempt(attempt: RestoreAttempt): Boolean {
                check(sandbox.journal.beginAttempt(attempt))
                error("Acknowledgement lost after durable Prepared")
            }
        }
        val runtime = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage(protocol))
        try {
            sandbox.create()
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            runtime.withDatabase(old) { sandbox.seed(it, "A") }
            val captured = runtime.captureGeneration("unsaved-restore")
            val outcome = runtime.replace(old, sandbox.snapshot("B"), sandbox.context)
            assertIs<IosReplacementResult.RecoveryRequired>(outcome)
            assertEquals("Acknowledgement lost after durable Prepared", outcome.reason.message)
            captured.assertRetired("before retry after durable restore claim lost reply")
            val claimed = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(outcome.owner, claimed.attempt?.id)
            assertEquals(RestoreAttempt.Phase.Prepared, claimed.attempt?.phase)
            assertNull(claimed.terminalOutbox)
            assertNull(runtime.currentId())
            var entered = false
            assertFails { runtime.withDatabase { entered = true } }
            assertFalse(entered)
            runtime.retry().join()
            val next = runtime.awaitGeneration()
            assertTrue(old < next.id)
            assertEquals("A", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
            assertFails { runtime.withDatabase(old) { entered = true } }
            assertFalse(entered)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun finalizedCandidateRetriesPublicationWithoutAnotherSwap() = onMain {
        val sandbox = IosRestoreTestSandbox()
        var failArming = true
        val finalized = mutableListOf<RestoreOwnerId>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            barrier = { phase, id ->
                if (phase == IosReplacementBarrier.Finalized) {
                    finalized.add(id)
                    if (failArming) error("Stopped after atomic finalization")
                }
            },
        )
        try {
            sandbox.create()
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            runtime.withDatabase(old) { sandbox.seed(it, "A") }
            val result = runtime.replace(old, sandbox.snapshot("B"), sandbox.context)
            val owner = assertIs<IosReplacementResult.CommittedWithEffectsPending>(result).owner
            val state = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(state.attempt)
            assertEquals(owner, state.activeUndo?.ref?.owner)
            assertEquals(owner, state.terminalOutbox?.owner)
            assertNull(runtime.currentId())
            failArming = false
            runtime.retry().join()
            assertEquals("B", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
            assertEquals(listOf(owner), finalized)
            val done = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(done.terminalOutbox)
            assertEquals(owner, done.activeUndo?.ref?.owner)
            verifyLocalUndoChoices(runtime, sandbox)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun longCollectorFinishesDatabaseCleanupBeforeRefresh() = onMain {
        val fixture = IosGraphFixture()
        val runtime = IosRuntime(StartupImages, { false }, { fixture.database })
        try {
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            val started = CompletableDeferred<Unit>()
            val cleaned = CompletableDeferred<Unit>()
            val collector = runtime.collectDatabase { db ->
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { assertNull(db.exerciseDao.getById(Uuid.NIL)) }
                    cleaned.complete(Unit)
                }
            }
            started.await()
            runtime.refresh(old).join()
            assertTrue(collector.isCompleted && cleaned.isCompleted)
            assertEquals(old + 1, runtime.awaitGeneration().id)
        } finally {
            runtime.dispose().join()
            fixture.close(databaseAlreadyClosed = true)
        }
    }

    @Test
    fun failedTerminalWriteSealsWorkAndRetryDeliversTheOriginalOwner() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val publications = mutableListOf<RestoreTerminal>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            publishTerminal = { graph, terminal ->
                publications.add(terminal)
                if (publications.size == 1) error("Terminal write failed")
                graph.appDialogRepository.publish(terminal.toDialog())
            },
        )
        try {
            sandbox.create()
            runtime.start().join()
            val old = runtime.awaitGeneration().id
            runtime.withDatabase { sandbox.seed(it, "A") }
            val outcome = runtime.replace(old, sandbox.snapshot("B"), sandbox.context)
            val owner = assertIs<IosReplacementResult.CommittedWithEffectsPending>(outcome).owner
            val pending = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(pending.attempt)
            assertEquals(owner, pending.terminalOutbox?.owner)
            assertEquals(owner, pending.activeUndo?.ref?.owner)
            assertNull(runtime.currentId())
            var entered = false
            assertFails { runtime.withDatabase { entered = true } }
            assertFalse(entered)
            runtime.retry().join()
            val next = runtime.awaitGeneration()
            assertTrue(next.id > old)
            assertEquals("B", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
            assertEquals(listOf(pending.terminalOutbox, pending.terminalOutbox), publications)
            assertNull(assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state.terminalOutbox)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun invalidTrainingUuidRejectsStagingBeforeThePickerCanReadIt() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val barriers = mutableListOf<IosReplacementBarrier>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            barrier = { point, _ -> barriers += point },
        )
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "A") }
            val id = assertNotNull(runtime.currentId())
            val incoming = sandbox.snapshot("B")
            withContext(Dispatchers.IO) {
                val path = sandbox.files.assets + "/" + incoming
                BundledSQLiteDriver().open(path).use { db ->
                    db.execSQL("UPDATE training_table SET uuid = 'not-a-uuid'")
                    db.execSQL("PRAGMA wal_checkpoint(TRUNCATE)")
                }
                assertEquals(sandbox.context.backupSchemaVersion, inspectSnapshot(path))
            }
            val result = runtime.replace(id, incoming, sandbox.context)
            assertIs<IosReplacementResult.Rejected>(result)
            assertTrue(barriers.isEmpty())
            val state = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertNull(state.attempt)
            assertNull(state.activeUndo)
            assertNull(state.terminalOutbox)
            val template = runtime.withDatabase(id) { it.trainingDao.observeRecentTemplates(5).first().single() }
            assertEquals(sandbox.row, template.uuid)
            assertEquals("A", template.name)
            assertIs<IosReplacementResult.Serving>(runtime.replace(id, sandbox.snapshot("C"), sandbox.context))
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun nonCanonicalTrainingUuidRejectsStagingAndCanonicalReplacementSupportsLookup() = onMain {
        verifyTrainingKeyAdmission(asBlob = false)
    }

    @Test
    fun canonicalBlobTrainingUuidRejectsStaging() = onMain {
        verifyTrainingKeyAdmission(asBlob = true)
    }

    @Test
    fun trainingUuidWithEmbeddedNulRejectsStagingAndCanonicalReplacementSupportsLookup() = onMain {
        verifyTrainingKeyAdmission(asBlob = false, embeddedNul = true)
    }

    private suspend fun verifyTrainingKeyAdmission(asBlob: Boolean, embeddedNul: Boolean = false) {
        val sandbox = IosRestoreTestSandbox()
        val barriers = mutableListOf<IosReplacementBarrier>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            storage = sandbox.storage(),
            barrier = { point, _ -> barriers += point },
        )
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "A") }
            val id = assertNotNull(runtime.currentId())
            val key = Uuid.parse("12345678-9abc-4def-8123-456789abcdef")
            val rejected = when {
                embeddedNul -> listOf("$key\u0000tail")
                asBlob -> listOf(key.toString())
                else -> listOf(key.toString().uppercase(), key.toHexString())
            }
            for (raw in rejected) {
                assertEquals(key, Uuid.parse(raw.substringBefore('\u0000')))
                val incoming = snapshotWithTrainingKey(sandbox, raw, asBlob)
                val result = assertIs<IosReplacementResult.Rejected>(runtime.replace(id, incoming, sandbox.context))
                assertTrue(barriers.isEmpty())
                val state = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
                assertNull(state.attempt)
                assertNull(state.activeUndo)
                assertNull(state.terminalOutbox)
                withContext(Dispatchers.IO) {
                    assertFalse(sandbox.files.existingAsset(sandbox.files.undo(UndoRef(result.owner))))
                    assertFalse(sandbox.files.existingAsset(sandbox.files.staged(RestoreSourceRef(result.owner))))
                    assertStoredTrainingKey(sandbox.files.assets + "/" + incoming, raw, asBlob)
                }
                runtime.withDatabase(id) { db ->
                    val template = db.trainingDao.observeRecentTemplates(5).first().single()
                    assertEquals(sandbox.row, template.uuid)
                    assertEquals("A", template.name)
                    val loaded = assertNotNull(db.trainingDao.getById(template.uuid))
                    assertEquals(template.uuid, loaded.uuid)
                    assertEquals(template.name, loaded.name)
                }
            }

            val canonical = snapshotWithTrainingKey(sandbox, key.toString())
            assertIs<IosReplacementResult.Serving>(runtime.replace(id, canonical, sandbox.context))
            val nextId = assertNotNull(runtime.currentId())
            assertTrue(nextId > id)
            runtime.withDatabase(nextId) { db ->
                val template = db.trainingDao.observeRecentTemplates(5).first().single()
                assertEquals(key, template.uuid)
                assertEquals("B", template.name)
                val loaded = assertNotNull(db.trainingDao.getById(template.uuid))
                assertEquals(template.uuid, loaded.uuid)
                assertEquals(template.name, loaded.name)
            }
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    private suspend fun snapshotWithTrainingKey(
        sandbox: IosRestoreTestSandbox,
        raw: String,
        asBlob: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val incoming = sandbox.snapshot("B")
        val path = sandbox.files.assets + "/" + incoming
        val text = "'" + raw.replace("\u0000", "' || char(0) || '") + "'"
        val value = if (asBlob) "CAST($text AS BLOB)" else text
        BundledSQLiteDriver().open(path).use { db ->
            db.execSQL("UPDATE training_table SET uuid = $value")
            db.execSQL("PRAGMA wal_checkpoint(TRUNCATE)")
        }
        assertEquals(sandbox.context.backupSchemaVersion, inspectSnapshot(path))
        assertStoredTrainingKey(path, raw, asBlob)
        incoming
    }

    private fun assertStoredTrainingKey(path: String, raw: String, asBlob: Boolean) {
        BundledSQLiteDriver().open(path).use { db ->
            db.prepare("SELECT typeof(uuid), uuid FROM training_table").use { rows ->
                assertTrue(rows.step())
                assertEquals(if (asBlob) "blob" else "text", rows.getText(0))
                if ('\u0000' !in raw) assertEquals(raw, rows.getText(1))
                assertFalse(rows.step())
            }
            if (asBlob || '\u0000' in raw) {
                db.prepare("SELECT CAST(uuid AS BLOB) FROM training_table").use { rows ->
                    assertTrue(rows.step())
                    assertTrue(rows.getBlob(0).contentEquals(raw.encodeToByteArray()))
                    assertFalse(rows.step())
                }
                db.prepare("SELECT name FROM training_table WHERE uuid = ?").use { rows ->
                    rows.bindText(1, raw.substringBefore('\u0000'))
                    assertFalse(rows.step())
                }
            }
        }
    }

    @Test
    fun previousUndoLargerThanLiveAndStagedUsesPeakCapacity() = onMain {
        verifyPreviousUndoCapacity(livePaddingBytes = 65_536, stagedPaddingBytes = 0)
    }

    @Test
    fun previousUndoLargerThanStagedAndLiveUsesPeakCapacity() = onMain {
        verifyPreviousUndoCapacity(livePaddingBytes = 0, stagedPaddingBytes = 65_536)
    }

    @Test
    fun previousUndoSmallerThanLiveUsesPeakCapacity() = onMain {
        verifyPreviousUndoCapacity(livePaddingBytes = 163_840, stagedPaddingBytes = 65_536)
    }

    @Test
    fun previousUndoSmallerThanStagedUsesPeakCapacity() = onMain {
        verifyPreviousUndoCapacity(livePaddingBytes = 65_536, stagedPaddingBytes = 163_840)
    }

    private suspend fun verifyPreviousUndoCapacity(livePaddingBytes: Int, stagedPaddingBytes: Int) {
        val previousPaddingBytes = 131_072
        var available = Long.MAX_VALUE
        var capacityChecks = 0
        var priorValidationPath: String? = null
        val scratchSizes = mutableListOf<Long>()
        val io = object : IosRestoreSyscalls by DarwinRestoreSyscalls {
            override fun availableBytes(path: String): Long {
                capacityChecks++
                return available
            }

            override fun syncDirectory(dir: Int): Int {
                priorValidationPath?.let { FileSystem.SYSTEM.metadataOrNull(it.toPath())?.size }?.let(scratchSizes::add)
                return DarwinRestoreSyscalls.syncDirectory(dir)
            }
        }
        val sandbox = IosRestoreTestSandbox(io)
        val runtime = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage())
        suspend fun sizedSnapshot(label: String, paddingBytes: Int): String = withContext(Dispatchers.IO) {
            val name = sandbox.snapshot(label)
            if (paddingBytes > 0) {
                val path = sandbox.files.assets + "/" + name
                BundledSQLiteDriver().open(path).use { db ->
                    db.execSQL("UPDATE training_table SET description = hex(zeroblob($paddingBytes))")
                    db.execSQL("VACUUM")
                    db.execSQL("PRAGMA wal_checkpoint(TRUNCATE)")
                }
            }
            name
        }
        fun size(path: String) = checkNotNull(FileSystem.SYSTEM.metadata(path.toPath()).size)
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "seed") }
            val seedId = assertNotNull(runtime.currentId())
            val previousImage = sizedSnapshot("P", paddingBytes = previousPaddingBytes)
            assertIs<IosReplacementResult.Serving>(runtime.replace(seedId, previousImage, sandbox.context))
            val previousId = assertNotNull(runtime.currentId())
            val liveImage = sizedSnapshot("A", livePaddingBytes)
            val replaced = assertIs<IosReplacementResult.Serving>(
                runtime.replace(previousId, liveImage, sandbox.context),
            )
            val prior = UndoRef(assertNotNull(replaced.owner))
            val id = assertNotNull(runtime.currentId())
            val before = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(prior, before.activeUndo?.ref)
            assertNull(before.attempt)
            assertNull(before.terminalOutbox)
            val priorDigest = sandbox.files.undoDigest(prior)
            val dialogs = runtime.servingGraph().appDialogRepository
            val displayed = assertIs<AppDialog.RestoreSuccess>(dialogs.currentDialog.first())
            assertEquals(prior.owner, displayed.terminalOwner)
            val incoming = sizedSnapshot("B", stagedPaddingBytes)
            val (previousSize, liveSize, stagedSize) = withContext(Dispatchers.IO) {
                Triple(
                    size(sandbox.files.assets + "/" + sandbox.files.undo(prior)),
                    size(sandbox.files.livePath),
                    size(sandbox.files.assets + "/" + incoming),
                )
            }
            val larger = maxOf(liveSize, stagedSize)
            val smaller = minOf(liveSize, stagedSize)
            if (livePaddingBytes > stagedPaddingBytes) {
                assertTrue(liveSize > stagedSize)
            } else {
                assertTrue(stagedSize > liveSize)
            }
            val margin = 16L * 1024 * 1024
            val required = larger + maxOf(larger, previousSize) + margin
            if (previousPaddingBytes > maxOf(livePaddingBytes, stagedPaddingBytes)) {
                assertTrue(previousSize > larger)
                assertTrue(required - 1 >= larger + larger + margin)
            } else {
                assertTrue(larger > previousSize && previousSize > smaller)
                assertTrue(required - 1 >= larger + previousSize + margin)
            }
            assertTrue(required < liveSize + stagedSize + previousSize + margin)

            available = required - 1
            capacityChecks = 0
            val rejected = assertIs<IosReplacementResult.Rejected>(runtime.replace(id, incoming, sandbox.context))
            assertContains(rejected.reason.message.orEmpty(), "Insufficient restore capacity")
            assertTrue(capacityChecks >= 1)
            assertEquals(id, runtime.currentId())
            assertEquals(before, assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state)
            assertEquals(priorDigest, sandbox.files.undoDigest(prior))
            assertEquals(displayed, dialogs.currentDialog.first())
            withContext(Dispatchers.IO) {
                assertFalse(sandbox.files.existingAsset(sandbox.files.undo(UndoRef(rejected.owner))))
                assertFalse(sandbox.files.existingAsset(sandbox.files.staged(RestoreSourceRef(rejected.owner))))
            }
            assertEquals("A", runtime.withDatabase(id) { it.trainingDao.getById(sandbox.row)?.name })

            available = required
            capacityChecks = 0
            priorValidationPath = sandbox.files.assets + "/validation_${prior.owner}.db"
            val accepted = assertIs<IosReplacementResult.Serving>(runtime.replace(id, incoming, sandbox.context))
            assertTrue(capacityChecks >= 1)
            assertEquals(listOf(stagedSize, liveSize), scratchSizes)
            val nextId = assertNotNull(runtime.currentId())
            assertTrue(nextId > id)
            assertEquals("B", runtime.withDatabase(nextId) { it.trainingDao.getById(sandbox.row)?.name })
            val after = assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state
            assertEquals(UndoRef(assertNotNull(accepted.owner)), after.activeUndo?.ref)
            assertNull(after.attempt)
            assertNull(after.terminalOutbox)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun olderFailureDismissalPreservesTheNewerSuccessOutbox() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val acknowledgements = mutableListOf<RestoreOwnerId>()
        val protocol = object : RestoreStateRepository by sandbox.journal {
            override suspend fun acknowledgeTerminal(owner: RestoreOwnerId): Boolean {
                acknowledgements += owner
                return acknowledgements.size > 1 && sandbox.journal.acknowledgeTerminal(owner)
            }
        }
        val runtime = IosRuntime(StartupImages, { false }, sandbox::open, storage = sandbox.storage(protocol))
        val old = AppDialog.RestoreFailure(BackupErrorCode.Unknown, newRestoreOwner())
        suspend fun dismiss(dialog: AppDialog) {
            val choice = AppDialogUserChoice(dialog, AppDialogUserAction.Acknowledge)
            runtime.react(assertNotNull(runtime.currentId()), choice).join()
        }
        suspend fun pending() =
            assertIs<RestoreProtocolRead.Current>(sandbox.journal.readProtocol()).state.terminalOutbox
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "A") }
            runtime.servingGraph().appDialogRepository.publish(old)
            val result = runtime.replace(assertNotNull(runtime.currentId()), sandbox.snapshot("B"), sandbox.context)
            val owner = assertIs<IosReplacementResult.CommittedWithEffectsPending>(result).owner
            val dialogs = runtime.servingGraph().appDialogRepository
            assertEquals(old, dialogs.currentDialog.first())
            dismiss(old)
            val success = assertIs<AppDialog.RestoreSuccess>(dialogs.currentDialog.first())
            assertEquals(owner, success.terminalOwner)
            dismiss(old)
            assertEquals(success, dialogs.currentDialog.first())
            assertEquals(owner, pending()?.owner)
            assertEquals(listOf(owner), acknowledgements)
            dismiss(success)
            assertNull(pending())
            assertNull(dialogs.currentDialog.first())
            assertEquals(listOf(owner, owner), acknowledgements)
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    @Test
    fun onlyAStagedReplacementBlockedByDatabaseUsersProvesLeaseTimeout() = onMain {
        val sandbox = IosRestoreTestSandbox()
        val staged = mutableListOf<RestoreOwnerId>()
        val runtime = IosRuntime(
            StartupImages,
            { false },
            sandbox::open,
            deadlineMillis = 1_500,
            storage = sandbox.storage(),
            barrier = { point, owner -> if (point == IosReplacementBarrier.Staged) staged += owner },
        )
        try {
            sandbox.create()
            runtime.start().join()
            runtime.withDatabase { sandbox.seed(it, "A") }
            val id = assertNotNull(runtime.currentId())
            val missing = "snapshot-${Uuid.random()}.db"
            val early = assertIs<IosReplacementResult.Rejected>(runtime.replace(id, missing, sandbox.context))
            assertFalse(early.isDatabaseDrainTimeout(id, runtime.currentId(), staged.lastOrNull()))
            assertTrue(staged.isEmpty())
            val incoming = sandbox.snapshot("B")
            val ui = assertNotNull(runtime.admitUiGeneration(id))
            try {
                val blocked = assertIs<IosReplacementResult.Rejected>(runtime.replace(id, incoming, sandbox.context))
                assertContains(blocked.reason.message.orEmpty(), "UI admission drain timed out")
                assertFalse(blocked.isDatabaseDrainTimeout(id, runtime.currentId(), staged.lastOrNull()))
            } finally {
                runtime.releaseUiGeneration(ui)
            }
            coroutineScope {
                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val reader = async {
                    runtime.withDatabase(id) { db ->
                        entered.complete(Unit)
                        release.await()
                        db.trainingDao.getById(sandbox.row)?.name
                    }
                }
                try {
                    entered.await()
                    val held = assertIs<IosReplacementResult.Rejected>(runtime.replace(id, incoming, sandbox.context))
                    assertEquals(held.owner, staged.last())
                    assertTrue(held.isDatabaseDrainTimeout(id, runtime.currentId(), staged.lastOrNull()))
                    assertFalse(held.isDatabaseDrainTimeout(id, null, held.owner))
                    assertFalse(held.isDatabaseDrainTimeout(id, id, newRestoreOwner()))
                } finally {
                    release.complete(Unit)
                }
                assertEquals("A", reader.await())
            }
            assertIs<IosReplacementResult.Serving>(runtime.replace(id, incoming, sandbox.context))
        } finally {
            runtime.dispose().join()
            sandbox.close()
        }
    }

    private suspend fun IosRuntime.servingGraph(): IosAppGraph {
        val token = checkNotNull(admitUiGeneration(awaitGeneration().id))
        return try {
            resolve() as IosAppGraph
        } finally {
            releaseUiGeneration(token)
        }
    }

    private suspend fun verifyLocalUndoChoices(runtime: IosRuntime, sandbox: IosRestoreTestSandbox) {
        val previousId = checkNotNull(runtime.currentId())
        val previousDialogs = runtime.servingGraph().appDialogRepository
        val previous = assertIs<AppDialog.RestoreSuccess>(previousDialogs.currentDialog.first())
        val delayedTap = AppDialogUserChoice(previous, AppDialogUserAction.Acknowledge)
        val result = runtime.replace(previousId, sandbox.snapshot("C"), sandbox.context)
        val owner = assertIs<IosReplacementResult.Serving>(result).owner
        val id = checkNotNull(runtime.currentId())
        val dialogs = runtime.servingGraph().appDialogRepository
        val success = assertIs<AppDialog.RestoreSuccess>(dialogs.currentDialog.first())
        suspend fun choose(dialog: AppDialog, action: AppDialogUserAction) =
            runtime.react(id, AppDialogUserChoice(dialog, action)).join()

        assertEquals(owner, success.terminalOwner)
        assertTrue(previous.terminalOwner != owner)
        runtime.react(previousId, delayedTap).join()
        runtime.react(id, delayedTap).join()
        assertEquals(success, dialogs.currentDialog.first())
        choose(success, AppDialogUserAction.RequestUndo)
        val confirmation = assertIs<AppDialog.UndoRestoreConfirmation>(dialogs.currentDialog.first())
        assertEquals(success.terminalOwner, confirmation.undoRef.owner)
        choose(confirmation, AppDialogUserAction.Cancel)
        assertNull(dialogs.currentDialog.first())

        dialogs.publish(success)
        choose(success, AppDialogUserAction.RequestUndo)
        assertEquals(confirmation, dialogs.currentDialog.first())
        choose(confirmation, AppDialogUserAction.ConfirmUndo)
        val next = runtime.awaitGeneration()
        assertTrue(next.id > id)
        assertEquals("B", runtime.withDatabase { it.trainingDao.getById(sandbox.row)?.name })
        val restoredDialogs = runtime.servingGraph().appDialogRepository
        val undone = assertIs<AppDialog.UndoRestoreSuccess>(restoredDialogs.currentDialog.first())
        assertNotNull(undone.terminalOwner)
        val acknowledgement = AppDialogUserChoice(undone, AppDialogUserAction.Acknowledge)
        runtime.react(next.id, acknowledgement).join()
        runtime.react(next.id, acknowledgement).join()
        assertNull(restoredDialogs.currentDialog.first())
    }

    private suspend fun IosRuntime.awaitGeneration(): AppUiPhase.Generation =
        appUiPhases.filterIsInstance<AppUiPhase.Generation>().first()

    private object StartupImages : ImageStorage {
        override suspend fun cleanupTempFiles() = Unit
        override suspend fun saveImage(sourceRef: ImageRef, exerciseUuid: String): ImageSaveResult =
            error("No media in this test")
        override suspend fun createTempCaptureRef(): ImageRef = error("No media in this test")
        override suspend fun deleteImage(path: String): Boolean = error("No media in this test")
        override suspend fun lastModified(path: String): Long = error("No media in this test")
    }
}

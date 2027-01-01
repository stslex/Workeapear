// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.room3.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import androidx.sqlite.execSQL
import io.github.stslex.workeeper.core.core.logger.Log
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.database.AppDatabase
import io.github.stslex.workeeper.core.data.database.buildIosDatabaseAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal class IosStagingValidation(
    private val process: CoroutineScope,
    private val deadline: Long,
    private val files: IosRestoreFiles,
) {
    private class Probe(val owner: RestoreOwnerId, var room: IosRoomOwner? = null)
    private var probe: Probe? = null

    suspend fun verify(
        source: RestoreSourceRef,
        schema: Int,
        requireCanonicalKeys: Boolean = true,
        scratchOwner: RestoreOwnerId = source.owner,
    ) = verifyCopy(scratchOwner, requireCanonicalKeys) {
        files.validationCopy(source.owner, files.staged(source), schema, scratchOwner = scratchOwner)
    }

    suspend fun verifyUndo(undo: UndoRef, scratchOwner: RestoreOwnerId = undo.owner) = verifyCopy(scratchOwner) {
        files.validationCopy(undo.owner, files.undo(undo), scratchOwner = scratchOwner)
    }

    suspend fun canClaimUndo(undo: UndoRef): Boolean = runCatching {
        if (!hasRollbackCapacity(undo)) return@runCatching false
        verifyUndo(undo)
        hasRollbackCapacity(undo)
    }.onFailure { Log.tag("IosReplacement").e(it, "Undo preflight failed before rollback claim") }.getOrDefault(false)

    private suspend fun hasRollbackCapacity(undo: UndoRef) = withContext(Dispatchers.IO) {
        files.hasRollbackCapacity(undo)
    }

    suspend fun verifyLive(owner: RestoreOwnerId) = verifyCopy(owner) { files.liveValidationCopy(owner) }

    private suspend fun verifyCopy(
        owner: RestoreOwnerId,
        requireCanonicalKeys: Boolean = false,
        copy: () -> String,
    ) {
        finish()
        val owned = Probe(owner)
        probe = owned
        try {
            val path = withContext(Dispatchers.IO) {
                files.removeValidation(owner)
                copy()
            }
            owned.verify(path) { db ->
                db.useReaderConnection { it.usePrepared("SELECT 1") { row -> check(row.step()) } }
            }
            owned.room?.close()
            // A matching identity skips Room's generated schema check. Force it only on the private copy.
            withContext(Dispatchers.IO) {
                BundledSQLiteDriver().open(path, SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use {
                    it.execSQL("DROP TABLE IF EXISTS room_master_table")
                }
            }
            // Query training rows only after Room can report structural errors for compensation.
            owned.verify(path) { db ->
                db.useReaderConnection { connection ->
                    // Native getText can stop at NUL even when SQLite stores a longer key.
                    val keys = "SELECT uuid, typeof(uuid), instr(uuid, char(0)) FROM training_table"
                    connection.usePrepared(keys) { rows ->
                        while (rows.step()) {
                            check(!requireCanonicalKeys || rows.getText(1) == "text") {
                                "Training UUID is not SQLite TEXT"
                            }
                            val stored = rows.getText(0)
                            val parsed = Uuid.parse(stored)
                            check(!requireCanonicalKeys || (parsed.toString() == stored && rows.getLong(2) == 0L)) {
                                "Noncanonical training UUID"
                            }
                        }
                    }
                }
            }
        } finally {
            finish()
        }
    }

    private suspend fun Probe.verify(path: String, query: suspend (AppDatabase) -> Unit) {
        val candidate = IosRoomOwner(process, deadline, queryRoom = query) {
            buildIosDatabaseAt(path, allowCreate = false)
        }
        room = candidate
        candidate.verified(allowCreate = false)
    }

    suspend fun finish() {
        val owned = probe ?: return
        owned.room?.close()
        withContext(Dispatchers.IO) { files.removeValidation(owned.owner) }
        probe = null
    }
}

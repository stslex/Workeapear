// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import io.github.stslex.workeeper.core.data.database.AppDatabase
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.posix.AT_SYMLINK_NOFOLLOW
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_DIRECTORY
import platform.posix.O_EXCL
import platform.posix.O_NOFOLLOW
import platform.posix.O_NONBLOCK
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.RENAME_EXCL
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.errno
import platform.posix.fstat
import platform.posix.fstatat
import platform.posix.fsync
import platform.posix.open
import platform.posix.openat
import platform.posix.read
import platform.posix.renameat
import platform.posix.renameatx_np
import platform.posix.stat
import platform.posix.unlinkat
import platform.posix.write

/** All methods run on the host's serialized I/O path after epoch reconciliation. */
internal class IosRestoreFiles(
    private val io: IosRestoreSyscalls = DarwinRestoreSyscalls,
    supportRoot: () -> String,
) {
    private val support by lazy(supportRoot)

    val assets get() = "$support/$INSTALLATION_DIRECTORY"
    val liveDirectory get() = "$support/Workeeper"
    val livePath get() = "$liveDirectory/${AppDatabase.NAME}"

    fun staged(ref: RestoreSourceRef) = "staged_restore_${ref.owner}.db"
    fun undo(ref: UndoRef) = "undo_${ref.owner}.db"

    fun removeStaging(owner: RestoreOwnerId) {
        val stage = staged(RestoreSourceRef(owner))
        val undo = undo(UndoRef(owner))
        directory(assets) { owned ->
            removeStagingFiles(owned, stage, undo)
            removeValidationFiles(owned, "validation_$owner.db")
            // An earlier pass may have unlinked the files without syncing the directory.
            check(io.syncDirectory(owned) == 0) { "Cannot sync restore assets: $errno" }
        }
    }

    fun removeUnused(owner: RestoreOwnerId, keepUndo: Boolean) {
        val stage = staged(RestoreSourceRef(owner))
        val undo = undo(UndoRef(owner))
        val validation = "validation_$owner.db"
        directory(assets) { owned ->
            removeValidationFiles(owned, validation)
            removeStagingFiles(owned, stage, undo)
            if (!keepUndo) removeRegular(owned, undo)
            check(fsync(owned) == 0)
        }
        removeLivePartials(stage, undo)
    }

    fun removeRollbackPartial(ref: UndoRef) = removeLivePartials(undo(ref))

    fun removeRestorePartial(ref: RestoreSourceRef) = removeLivePartials(staged(ref))

    private fun removeLivePartials(vararg sources: String) {
        withLiveDirectoryIfPresent { live ->
            sources.forEach { removeRegular(live, "$it.creating") }
            check(io.syncDirectory(live) == 0) { "Cannot sync live directory: $errno" }
        }
    }

    private fun <T> withLiveDirectoryIfPresent(block: (Int) -> T): T? {
        val descriptor = open(liveDirectory, O_RDONLY or O_DIRECTORY or O_NOFOLLOW)
        if (descriptor < 0 && errno == ENOENT) return null
        return installEpochDescriptor(descriptor, "open directory", liveDirectory, block)
    }

    fun stage(input: String, ref: RestoreSourceRef) {
        val owner = RestoreOwnerId(input.removePrefix("snapshot-").removeSuffix(".db"))
        require(input == "snapshot-$owner.db")
        directory(assets) { owned ->
            requireNoSidecars(owned, input)
            publishCopy(io, owned, input, owned, staged(ref), replace = false)
            requireNoSidecars(owned, input)
        }
    }

    fun validationCopy(
        owner: RestoreOwnerId,
        source: String,
        expected: Int? = null,
        scratchOwner: RestoreOwnerId = owner,
    ): String {
        check(source == staged(RestoreSourceRef(owner)) || source == undo(UndoRef(owner)))
        val version = verifyAsset(source)
        check(expected == null || version == expected) { "Snapshot schema differs from restore context" }
        val name = "validation_$scratchOwner.db"
        directory(assets) { owned -> publishCopy(io, owned, source, owned, name, replace = false) }
        return "$assets/$name"
    }

    fun liveValidationCopy(owner: RestoreOwnerId): String {
        requireLive()
        val name = "validation_$owner.db"
        val path = "$assets/$name"
        directory(assets) { owned ->
            val fd = openat(owned, name, O_CREAT or O_EXCL or O_NOFOLLOW or O_WRONLY, PRIVATE_FILE_MODE)
            installEpochDescriptor(fd, "reserve validation copy", name) { io.copyLive(livePath, path) }
        }
        return path
    }

    fun removeValidation(owner: RestoreOwnerId) {
        directory(assets) { owned -> removeValidationFiles(owned, "validation_$owner.db") }
    }

    fun captureUndo(source: RestoreSourceRef, ref: UndoRef, previous: UndoRef? = null) {
        directory(assets) { owned ->
            directory(liveDirectory) { live ->
                val liveSize = fileSize(live, AppDatabase.NAME)
                val stagedSize = fileSize(owned, staged(source))
                val previousSize = previous?.let { fileSize(owned, undo(it)) } ?: 0L
                // The previous undo may need the larger validation copy. Keep the terms separate to avoid overflow.
                val larger = maxOf(liveSize, stagedSize)
                requireRestoreCapacity(io.availableBytes(assets), larger, maxOf(larger, previousSize))
                publishCopy(io, live, AppDatabase.NAME, owned, undo(ref), replace = false)
            }
        }
    }

    fun hasRollbackCapacity(ref: UndoRef): Boolean = directory(assets) { owned ->
        val undoSize = fileSize(owned, undo(ref))
        val liveSize = withLiveDirectoryIfPresent { regularSizeOrNull(it, AppDatabase.NAME) } ?: 0L
        // After rename only the outgoing live file can offset the next validation copy.
        hasRestoreCapacity(io.availableBytes(assets), undoSize, (undoSize - liveSize).coerceAtLeast(0L))
    }

    fun checkRollbackCapacity(ref: UndoRef) {
        check(hasRollbackCapacity(ref)) { "Insufficient restore capacity" }
    }

    fun existingAsset(name: String): Boolean = directory(assets) { owned -> existsRegular(owned, name) }
    fun verifyAsset(name: String): Int = directory(assets) { owned ->
        check(existsRegular(owned, name)) { "Missing restore asset $name" }
        requireNoSidecars(owned, name)
        inspectSnapshot("$assets/$name")
    }

    fun requireLive() = directory(liveDirectory) { live ->
        fileSize(live, AppDatabase.NAME)
        sidecars.forEach { suffix -> existsRegular(live, AppDatabase.NAME + suffix) }
    }

    fun install(name: String) = directory(assets) { owned ->
        val owner = RestoreOwnerId(name.substringAfterLast('_').removeSuffix(".db"))
        require(name == staged(RestoreSourceRef(owner)) || name == undo(UndoRef(owner)))
        requireNoSidecars(owned, name)
        directory(liveDirectory) { live ->
            publishCopy(io, owned, name, live, AppDatabase.NAME, replace = true)
        }
    }
}

internal fun requireRestoreCapacity(available: Long, vararg sizes: Long) {
    check(hasRestoreCapacity(available, *sizes)) { "Insufficient restore capacity" }
}

private fun hasRestoreCapacity(available: Long, vararg sizes: Long): Boolean {
    var remaining = available
    require(remaining >= 0) { "Invalid capacity" }
    for (size in sizes) {
        require(size >= 0) { "Invalid restore size" }
        if (size > remaining) return false
        remaining -= size
    }
    return remaining >= CAPACITY_MARGIN
}

private const val CAPACITY_MARGIN = 16L * 1024 * 1024
private const val PRIVATE_FILE_MODE = 0x180
private const val COPY_BUFFER_SIZE = 64 * 1024
private val sidecars = listOf("-wal", "-shm", "-journal")

private fun <T> directory(path: String, block: (Int) -> T): T =
    installEpochDescriptor(open(path, O_RDONLY or O_DIRECTORY or O_NOFOLLOW), "open directory", path, block)

private fun existsRegular(directory: Int, name: String) = regularSizeOrNull(directory, name) != null

private fun regularSizeOrNull(directory: Int, name: String): Long? = memScoped {
    val metadata = alloc<stat>()
    if (fstatat(directory, name, metadata.ptr, AT_SYMLINK_NOFOLLOW) != 0) {
        check(errno == ENOENT) { "Cannot inspect $name: $errno" }
        null
    } else {
        check(metadata.st_mode.toInt() and S_IFMT == S_IFREG && metadata.st_nlink.toInt() == 1) {
            "Unsafe database file $name"
        }
        check(metadata.st_size >= 0L) { "Invalid database file size" }
        metadata.st_size
    }
}

private fun removeStagingFiles(dir: Int, stage: String, undo: String) {
    listOf(stage, "$stage.creating", "$undo.creating").forEach { removeRegular(dir, it) }
}

private fun removeRegular(dir: Int, name: String) {
    if (!existsRegular(dir, name)) return
    check(unlinkat(dir, name, 0) == 0) { "Cannot remove $name: $errno" }
}

private fun requireNoSidecars(dir: Int, name: String) {
    sidecars.forEach { suffix -> check(!existsRegular(dir, name + suffix)) { "Snapshot has $suffix" } }
}

private fun removeValidationFiles(dir: Int, name: String) {
    for (suffix in listOf("", ".creating", ".lck") + sidecars) {
        removeRegular(dir, name + suffix)
    }
}

private fun fileSize(dir: Int, name: String): Long = withInput(dir, name) { _, size -> size }

private fun <T> withInput(dir: Int, name: String, body: (Int, Long) -> T): T {
    val flags = O_RDONLY or O_NOFOLLOW or O_NONBLOCK
    return installEpochDescriptor(openat(dir, name, flags), "open database file", name) { fd ->
        memScoped {
            val metadata = alloc<stat>()
            check(fstat(fd, metadata.ptr) == 0 && metadata.st_mode.toInt() and S_IFMT == S_IFREG)
            check(metadata.st_nlink.toInt() == 1 && metadata.st_size > 0) { "Unsafe or empty database file $name" }
            val result = body(fd, metadata.st_size)
            val current = alloc<stat>()
            check(fstatat(dir, name, current.ptr, AT_SYMLINK_NOFOLLOW) == 0)
            check(
                current.st_ino == metadata.st_ino && current.st_dev == metadata.st_dev &&
                    current.st_nlink == metadata.st_nlink && current.st_size == metadata.st_size &&
                    current.st_ctimespec.tv_sec == metadata.st_ctimespec.tv_sec &&
                    current.st_ctimespec.tv_nsec == metadata.st_ctimespec.tv_nsec,
            ) { "Database image changed during copy: $name" }
            result
        }
    }
}

private fun publishCopy(
    io: IosRestoreSyscalls,
    sourceDir: Int,
    source: String,
    targetDir: Int,
    target: String,
    replace: Boolean,
) {
    val temporary = if (replace) "$source.creating" else "$target.creating"
    // A replay of this exact undo may itself have died while copying into its live-directory slot.
    if (replace) removeRegular(targetDir, temporary)
    val fd = openat(targetDir, temporary, O_CREAT or O_EXCL or O_NOFOLLOW or O_WRONLY, PRIVATE_FILE_MODE)
    check(fd >= 0) { "Cannot create temporary $temporary: $errno" }
    try {
        installEpochDescriptor(fd, "open temporary", temporary) { output ->
            withInput(sourceDir, source) { input, size -> copyBytes(io, input, size, output) }
            check(fsync(output) == 0) { "Cannot sync $temporary: $errno" }
        }
        if (replace) {
            // A rollback journal may contain the only pre-image of an unfinished SQLite transaction.
            check(!existsRegular(targetDir, "$target-journal")) { "Unexpected rollback journal" }
            val oldSidecars = listOf("$target-wal", "$target-shm").filter { existsRegular(targetDir, it) }
            existsRegular(targetDir, target)
            oldSidecars.forEach { check(unlinkat(targetDir, it, 0) == 0) { "Cannot remove $it: $errno" } }
            check(io.install(targetDir, temporary, target) == 0) { "Cannot install $target: $errno" }
        } else {
            check(renameatx_np(targetDir, temporary, targetDir, target, RENAME_EXCL.toUInt()) == 0) {
                "Cannot publish immutable $target: $errno"
            }
        }
        check(io.syncDirectory(targetDir) == 0) { "Cannot sync directory for $target: $errno" }
    } finally {
        // Only this call could have created the partial. Failed cleanup is retryable by the owner sweep.
        unlinkat(targetDir, temporary, 0)
    }
}

private fun copyBytes(io: IosRestoreSyscalls, input: Int, size: Long, output: Int) {
    val bytes = ByteArray(COPY_BUFFER_SIZE)
    var total = 0L
    bytes.usePinned { pinned ->
        while (true) {
            var count: Long
            do {
                count = read(input, pinned.addressOf(0), bytes.size.toULong())
            } while (count < 0 && errno == EINTR)
            check(count >= 0 && count <= size - total) { "Cannot read stable database image: $errno" }
            if (count == 0L) break
            var at = 0
            while (at < count) {
                val n = io.writeBytes(output, pinned.addressOf(at), (count - at).toULong())
                if (n < 0 && errno == EINTR) continue
                check(n > 0) { "Cannot write database image: $errno" }
                at += n.toInt()
            }
            total += count
        }
    }
    check(total == size) { "Incomplete database image" }
}

internal interface IosRestoreSyscalls {
    fun availableBytes(path: String): Long
    fun writeBytes(fd: Int, source: CPointer<ByteVar>, size: ULong): Long
    fun copyLive(live: String, scratch: String) = copyLiveSnapshot(live, scratch)
    fun install(dir: Int, temporary: String, name: String): Int
    fun syncDirectory(dir: Int): Int
}

internal object DarwinRestoreSyscalls : IosRestoreSyscalls {
    override fun availableBytes(path: String): Long {
        val free = NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null)
            ?.get(NSFileSystemFreeSize) as? NSNumber ?: error("Cannot query restore capacity")
        return free.longLongValue
    }

    override fun writeBytes(fd: Int, source: CPointer<ByteVar>, size: ULong): Long = write(fd, source, size)

    override fun install(dir: Int, temporary: String, name: String): Int = renameat(dir, temporary, dir, name)

    override fun syncDirectory(dir: Int): Int = fsync(dir)
}

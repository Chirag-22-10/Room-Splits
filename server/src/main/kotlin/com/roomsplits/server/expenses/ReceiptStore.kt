package com.roomsplits.server.expenses

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.uuid.Uuid

/**
 * Receipt images on local disk, one file per expense named by its id. Paths never include anything
 * a client sent, so there's no way to read or write outside [directory].
 */
class ReceiptStore(private val directory: Path) {
    init {
        Files.createDirectories(directory)
    }

    suspend fun write(expenseId: Uuid, bytes: ByteArray) = withContext(Dispatchers.IO) {
        // Write then move, so a reader never sees a half-written file.
        val temp = Files.createTempFile(directory, "upload-", ".tmp")
        Files.write(temp, bytes)
        Files.move(temp, fileFor(expenseId), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    suspend fun read(expenseId: Uuid): ByteArray? = withContext(Dispatchers.IO) {
        fileFor(expenseId).takeIf(Files::exists)?.let(Files::readAllBytes)
    }

    suspend fun delete(expenseId: Uuid) = withContext(Dispatchers.IO) {
        Files.deleteIfExists(fileFor(expenseId))
        Unit
    }

    private fun fileFor(expenseId: Uuid): Path = directory.resolve("$expenseId.img")
}

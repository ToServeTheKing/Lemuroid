package com.swordfish.lemuroid.lib.saves

import com.swordfish.lemuroid.common.kotlin.runCatchingWithRetry
import com.swordfish.lemuroid.common.kotlin.writeBytesAtomic
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.RetroArchFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class SavesManager(
    private val directoriesManager: DirectoriesManager,
) {
    suspend fun getSaveRAM(game: Game): ByteArray? =
        withContext(Dispatchers.IO) {
            val result =
                runCatchingWithRetry(FILE_ACCESS_RETRIES) {
                    val saveFile = getSaveFile(game)
                    if (saveFile.exists() && saveFile.length() > 0) {
                        saveFile.readBytes()
                    } else {
                        null
                    }
                }
            result.getOrNull()
        }

    suspend fun setSaveRAM(
        game: Game,
        data: ByteArray,
    ) {
        withContext(Dispatchers.IO) {
            val result =
                runCatchingWithRetry(FILE_ACCESS_RETRIES) {
                    if (data.isEmpty()) {
                        return@runCatchingWithRetry
                    }

                    val saveFile = getSaveFile(game)
                    val current = if (saveFile.exists()) saveFile.readBytes() else ByteArray(0)
                    if (!isSameSave(current, data)) {
                        saveFile.writeBytesAtomic(data)
                    }
                }
            result.getOrNull()
        }
    }

    suspend fun getSaveRAMInfo(game: Game): SaveInfo =
        withContext(Dispatchers.IO) {
            val saveFile = getSaveFile(game)
            val fileExists = saveFile.exists() && saveFile.length() > 0
            SaveInfo(fileExists, saveFile.lastModified())
        }

    private suspend fun getSaveFile(game: Game): File =
        withContext(Dispatchers.IO) {
            RetroArchFolder.saveFile(game)
                ?: File(directoriesManager.getSavesDirectory(), getSaveRAMFileName(game))
        }

    /**
     * Skips writes that carry nothing new, so other devices don't see a newer file for the same save.
     * mGBA reports 128 KB until it knows a game's real save size, so blank padding is nothing new either.
     */
    private fun isSameSave(
        current: ByteArray,
        data: ByteArray,
    ): Boolean {
        if (data.size < current.size) return false
        if (current.indices.any { current[it] != data[it] }) return false
        if (data.size == current.size) return true
        val padding = data[current.size]
        return (padding == 0.toByte() || padding == 0xFF.toByte()) &&
            (current.size until data.size).all { data[it] == padding }
    }

    /** This name should make it compatible with RetroArch so that users can freely sync saves across the two application. */
    private fun getSaveRAMFileName(game: Game) = "${game.fileName.substringBeforeLast(".")}.srm"

    companion object {
        private const val FILE_ACCESS_RETRIES = 3
    }
}

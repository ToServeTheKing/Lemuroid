package com.swordfish.lemuroid.lib.saves

import com.swordfish.lemuroid.common.kotlin.runCatchingWithRetry
import com.swordfish.lemuroid.common.kotlin.writeBytesAtomic
import com.swordfish.lemuroid.lib.library.SystemID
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
                        withoutPadding(game, saveFile.readBytes())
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
                    if (shouldWrite(game, current, data)) {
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
     * Drops the blank end mGBA can add to a save: it reports 128 KB until it knows a game's real size.
     * The engine ignores a save larger than the game's memory, so the padding would cost the whole save.
     */
    private fun withoutPadding(
        game: Game,
        data: ByteArray,
    ): ByteArray {
        if (game.systemId != SystemID.GBA.dbname) return data
        val used = data.indexOfLast { it != BLANK } + 1
        val size = SAVE_SIZES.firstOrNull { it >= used } ?: return data
        return if (size < data.size) data.copyOf(size) else data
    }

    private fun isBlank(data: ByteArray) = data.all { it == BLANK } || data.all { it == 0.toByte() }

    /** Skips saves that carry nothing new, so other devices don't see a newer file, and blank ones over real ones. */
    private fun shouldWrite(
        game: Game,
        current: ByteArray,
        data: ByteArray,
    ): Boolean {
        if (isBlank(data) && !isBlank(current)) return false
        val sameContent = withoutPadding(game, current).contentEquals(withoutPadding(game, data))
        return !sameContent || data.size < current.size
    }

    /** This name should make it compatible with RetroArch so that users can freely sync saves across the two application. */
    private fun getSaveRAMFileName(game: Game) = "${game.fileName.substringBeforeLast(".")}.srm"

    companion object {
        private const val FILE_ACCESS_RETRIES = 3
        private const val BLANK = 0xFF.toByte()
        private val SAVE_SIZES = listOf(512, 8 * 1024, 32 * 1024, 64 * 1024, 128 * 1024)
    }
}

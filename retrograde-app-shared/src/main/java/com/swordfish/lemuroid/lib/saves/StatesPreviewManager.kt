package com.swordfish.lemuroid.lib.saves

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import com.swordfish.lemuroid.common.kotlin.writeBytesAtomic
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.RetroArchFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

class StatesPreviewManager(
    private val directoriesManager: DirectoriesManager,
) {
    suspend fun getPreviewForSlot(
        game: Game,
        coreID: CoreID,
        index: Int,
        size: Int,
    ): Bitmap? =
        withContext(Dispatchers.IO) {
            val file =
                RetroArchFolder.slotStateFile(game, index)?.let { RetroArchFolder.screenshotFile(it) }
                    ?: getPreviewFile(getSlotScreenshotName(game, index), coreID.coreName)
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            ThumbnailUtils.extractThumbnail(bitmap, size, size)
        }

    suspend fun setPreviewForSlot(
        game: Game,
        bitmap: Bitmap,
        coreID: CoreID,
        index: Int,
    ) = withContext(Dispatchers.IO) {
        val sharedState = RetroArchFolder.slotStateFile(game, index)
        if (sharedState != null) {
            writeScreenshot(RetroArchFolder.screenshotFile(sharedState), bitmap)
            return@withContext
        }

        val file = getPreviewFile(getSlotScreenshotName(game, index), coreID.coreName)
        FileOutputStream(file).use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
    }

    /** Replaces the picture other devices show for the auto save, or removes it when there is no new one. */
    suspend fun setPreviewForAutoSave(
        game: Game,
        bitmap: Bitmap?,
    ) = withContext(Dispatchers.IO) {
        val file = RetroArchFolder.autoStateFile(game)?.let { RetroArchFolder.screenshotFile(it) }
        if (file != null && bitmap != null) {
            writeScreenshot(file, bitmap)
        } else {
            file?.delete()
        }
    }

    private fun writeScreenshot(
        file: File,
        bitmap: Bitmap,
    ) {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        file.writeBytesAtomic(output.toByteArray())
    }

    private fun getPreviewFile(
        fileName: String,
        coreName: String,
    ): File {
        val statesDirectories = File(directoriesManager.getStatesPreviewDirectory(), coreName)
        statesDirectories.mkdirs()
        return File(statesDirectories, fileName)
    }

    private fun getSlotScreenshotName(
        game: Game,
        index: Int,
    ) = "${game.fileName}.slot${index + 1}.jpg"

    companion object {
        val PREVIEW_SIZE_DP = 96f
    }
}

package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.content.Context
import android.graphics.Bitmap
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager
import com.swordfish.lemuroid.common.graphics.GraphicsUtils
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.IncompatibleStateException
import com.swordfish.lemuroid.lib.saves.SaveState
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.saves.StatesPreviewManager
import com.swordfish.libretrodroid.session.LibretroDroidSession
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.math.roundToInt

class GameViewModelSaves(
    private val appContext: Context,
    private val system: GameSystem,
    private val game: Game,
    private val systemCoreConfig: SystemCoreConfig,
    private val settingsManager: SettingsManager,
    private val savesManager: SavesManager,
    private val statesManager: StatesManager,
    private val statesPreviewManager: StatesPreviewManager,
    private val sideEffects: GameViewModelSideEffects,
) {
    private var knownAutoSaveDate: Long? = null
    private var savesBlocked = false
    private var currentQuickSave: SaveState? = null

    data class SaveSnapshot(
        val sram: ByteArray,
        val autoSave: SaveState?,
        val screenshot: Bitmap? = null,
    )

    suspend fun saveSlot(index: Int) {
        statesManager.setSlotSave(game, getCurrentSaveState(), systemCoreConfig.coreID, index)

        val previewSize = GraphicsUtils.convertDpToPixel(StatesPreviewManager.PREVIEW_SIZE_DP, appContext).roundToInt()
        val previewResult =
            runCatching {
                LibretroDroidSession.takeScreenshot(previewSize, previewSize)
            }

        previewResult
            .onSuccess {
                statesPreviewManager.setPreviewForSlot(game, it, systemCoreConfig.coreID, index)
            }.onFailure {
                Timber.w(it, "Could not capture slot preview")
            }
    }

    suspend fun loadSlot(index: Int) {
        try {
            statesManager.getSlotSave(game, systemCoreConfig.coreID, index)?.let {
                val loaded = loadSaveState(it)

                if (!loaded) {
                    sideEffects.showToast(appContext.getString(R.string.game_toast_load_state_failed))
                }
            }
        } catch (e: Throwable) {
            val errorMessageId =
                when (e) {
                    is IncompatibleStateException -> R.string.error_message_incompatible_state
                    else -> R.string.game_toast_load_state_failed
                }
            sideEffects.showToast(appContext.getString(errorMessageId))
        }
    }

    /**
     * The engine starts a game without its save when the file is larger than the game's memory.
     * Playing on would then write an empty save over the real one, so nothing is saved from such a session.
     */
    suspend fun isSaveLoaded(saveRAM: ByteArray?): Boolean {
        savesBlocked = saveRAM != null && saveRAM.size > LibretroDroidSession.serializeSRAM().size
        return !savesBlocked
    }

    /** Remembers which auto save this session is based on. */
    suspend fun onAutoSaveKnown() {
        knownAutoSaveDate = statesManager.getAutoSaveInfo(game, systemCoreConfig.coreID).date
    }

    /** Picks up an auto save that arrived from another device while this game sat in the background. */
    suspend fun loadNewerAutoSave() {
        val known = knownAutoSaveDate ?: return
        val info = statesManager.getAutoSaveInfo(game, systemCoreConfig.coreID)
        if (!isAutoSaveEnabled() || !info.exists || info.date <= known) return
        statesManager.getAutoSave(game, systemCoreConfig.coreID)?.let { loadSaveState(it) }
        knownAutoSaveDate = info.date
    }

    suspend fun captureSaveSnapshot(withScreenshot: Boolean = false): SaveSnapshot {
        val sramState = LibretroDroidSession.serializeSRAM()
        val autoSaveState = if (isAutoSaveEnabled()) getCurrentSaveState() else null
        val screenshot =
            if (withScreenshot && autoSaveState != null) {
                withTimeoutOrNull(SCREENSHOT_TIMEOUT_MS) {
                    runCatching { LibretroDroidSession.takeScreenshot(SCREENSHOT_SIZE, SCREENSHOT_SIZE) }.getOrNull()
                }
            } else {
                null
            }
        return SaveSnapshot(sramState, autoSaveState, screenshot)
    }

    suspend fun writeSaveSnapshot(snapshot: SaveSnapshot) {
        if (savesBlocked) return
        Timber.i(
            "GameViewModelSaves.write game=%s core=%s writingSram=%s writingAutoSave=%s",
            game.id,
            systemCoreConfig.coreID,
            true,
            snapshot.autoSave != null,
        )
        savesManager.setSaveRAM(game, snapshot.sram)
        snapshot.autoSave?.let {
            statesManager.setAutoSave(game, systemCoreConfig.coreID, it)
            statesPreviewManager.setPreviewForAutoSave(game, snapshot.screenshot)
            onAutoSaveKnown()
        }
    }

    private suspend fun getCurrentSaveState(): SaveState {
        val currentDisk =
            if (system.hasMultiDiskSupport) {
                LibretroDroidSession.getCurrentDisk()
            } else {
                0
            }
        return SaveState(
            LibretroDroidSession.serializeState(),
            SaveState.Metadata(currentDisk, systemCoreConfig.statesVersion),
        )
    }

    private suspend fun isAutoSaveEnabled(): Boolean = systemCoreConfig.statesSupported && settingsManager.autoSave()

    private suspend fun loadSaveState(saveState: SaveState): Boolean {
        if (systemCoreConfig.statesVersion != saveState.metadata.version) {
            throw IncompatibleStateException()
        }

        if (system.hasMultiDiskSupport &&
            LibretroDroidSession.getAvailableDisks() > 1 &&
            LibretroDroidSession.getCurrentDisk() != saveState.metadata.diskIndex
        ) {
            LibretroDroidSession.changeDisk(saveState.metadata.diskIndex)
        }

        return LibretroDroidSession.unserializeState(saveState.state)
    }

    suspend fun saveQuickSave() {
        currentQuickSave = getCurrentSaveState()
        sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_saved))
    }

    suspend fun loadQuickSave() {
        loadSaveState(currentQuickSave ?: return)
        sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_loaded))
    }

    companion object {
        private const val SCREENSHOT_SIZE = 480
        private const val SCREENSHOT_TIMEOUT_MS = 2000L
    }
}

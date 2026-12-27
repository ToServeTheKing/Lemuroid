package com.swordfish.lemuroid.lib.storage

import android.net.Uri
import android.os.Environment
import com.swordfish.lemuroid.lib.library.db.entity.Game
import java.io.File

/**
 * The RetroArch folder in shared storage: roms/<console>, saves/<console> and states/<console>.
 *
 * Saves are named after the game's file, zip or not, inside a folder named after the game's own
 * folder. That is RetroArch's layout with "sort saves by content directory" turned on.
 */
object RetroArchFolder {
    /** The consoles kept in step between devices. Games for any other console keep Lemuroid's own saves. */
    private val CONSOLES = setOf("nes", "snes", "gb", "gbc", "gba", "megadrive", "mastersystem", "gamegear", "ngp")

    val root: File get() = File(Environment.getExternalStorageDirectory(), "RetroArch")
    val roms: File get() = File(root, "roms")

    fun isReadable(): Boolean = roms.listFiles()?.isNotEmpty() == true

    fun saveFile(game: Game): File? = find("saves", game, ".srm")

    fun autoStateFile(game: Game): File? = find("states", game, ".state.auto")

    fun screenshotFile(stateFile: File): File = File(stateFile.path + ".png")

    /** RetroArch's slot 0 has no number. */
    fun slotStateFile(
        game: Game,
        index: Int,
    ): File? = find("states", game, if (index == 0) ".state" else ".state$index")

    private fun find(
        kind: String,
        game: Game,
        suffix: String,
    ): File? {
        val uri = Uri.parse(game.fileUri)
        val rom = uri.path?.takeIf { uri.scheme == "file" }?.let { File(it) } ?: return null
        val console = rom.parentFile?.takeIf { it.startsWith(roms) && it.name in CONSOLES } ?: return null
        val directory = File(File(root, kind), console.name).apply { mkdirs() }
        return File(directory, rom.name.substringBeforeLast(".") + suffix)
    }
}

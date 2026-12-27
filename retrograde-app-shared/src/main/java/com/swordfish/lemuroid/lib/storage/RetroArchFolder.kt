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
    private val CONSOLES =
        mapOf(
            "nes" to "Nintendo - Nintendo Entertainment System",
            "snes" to "Nintendo - Super Nintendo Entertainment System",
            "gb" to "Nintendo - Game Boy",
            "gbc" to "Nintendo - Game Boy Color",
            "gba" to "Nintendo - Game Boy Advance",
            "megadrive" to "Sega - Mega Drive - Genesis",
            "mastersystem" to "Sega - Master System - Mark III",
            "gamegear" to "Sega - Game Gear",
            "ngp" to "SNK - Neo Geo Pocket",
        )
    private val INVALID_COVER_CHARS = Regex("[&*/:`<>?|\"\\\\]")
    private val TRAILING_TAGS = Regex("(\\s*[\\[(][^\\[\\]()]*[\\])])+\\s*$")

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

    /** RetroArch's box art for the game, named after its file with or without the region tags. */
    fun coverFile(game: Game): File? {
        val rom = romFile(game) ?: return null
        val directory = File(root, "thumbnails/${CONSOLES[rom.parentFile?.name]}/Named_Boxarts")
        val name = rom.name.substringBeforeLast(".").replace(INVALID_COVER_CHARS, "_")
        return listOf(name, name.replace(TRAILING_TAGS, ""))
            .map { File(directory, "$it.png") }
            .firstOrNull { it.isFile }
    }

    /** The game's file, when it sits directly in one of the shared console folders. */
    private fun romFile(game: Game): File? {
        val uri = Uri.parse(game.fileUri)
        val rom = uri.path?.takeIf { uri.scheme == "file" }?.let { File(it) } ?: return null
        return rom.takeIf { it.startsWith(roms) && it.parentFile?.name in CONSOLES }
    }

    private fun find(
        kind: String,
        game: Game,
        suffix: String,
    ): File? {
        val rom = romFile(game) ?: return null
        val directory = File(File(root, kind), rom.parentFile!!.name).apply { mkdirs() }
        return File(directory, rom.name.substringBeforeLast(".") + suffix)
    }
}

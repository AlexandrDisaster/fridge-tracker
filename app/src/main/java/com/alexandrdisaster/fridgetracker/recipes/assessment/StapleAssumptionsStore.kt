package com.alexandrdisaster.fridgetracker.recipes.assessment

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

class StapleAssumptionsStore(private val file: File) {
    @Synchronized fun load(): Set<String> {
        if (!file.exists()) return DEFAULT
        val p = Properties()
        file.inputStream().use(p::load)
        return KEYS.filter { p.getProperty(it) == "true" }.toSet()
    }

    @Synchronized fun save(enabled: Set<String>) {
        val clean = enabled.map(::key).toSet().intersect(KEYS)
        val p = Properties()
        KEYS.forEach { p.setProperty(it, (it in clean).toString()) }
        try {
            file.parentFile?.let { Files.createDirectories(it.toPath()) }
            val temp = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "staples-", ".tmp")
            try {
                Files.newOutputStream(temp).use { p.store(it, "Fridge Tracker pantry staple assumptions") }
                try { Files.move(temp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
                catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally { Files.deleteIfExists(temp) }
        } catch (e: Exception) { throw IOException("Could not save pantry staple assumptions", e) }
    }

    private fun key(value: String) = value.trim().lowercase().replace(Regex("\\s+"), " ")

    companion object {
        val DEFAULT = setOf("water", "salt", "ground black pepper")
        private val KEYS = DEFAULT
    }
}

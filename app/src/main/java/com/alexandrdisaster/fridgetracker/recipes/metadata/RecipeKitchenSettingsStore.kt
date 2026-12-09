package com.alexandrdisaster.fridgetracker.recipes.metadata

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.Locale

data class RecipeKitchenSettings(
    val ownedEquipment: Set<String> = emptySet(),
    val preferredAppliance: String = "",
    val onlyEquipmentOwned: Boolean = false,
)

class RecipeKitchenSettingsStore(private val file: File) {
    @Synchronized
    fun load(): RecipeKitchenSettings {
        if (!file.exists()) return RecipeKitchenSettings()
        val properties = Properties().apply { file.inputStream().use(::load) }
        val count = properties.getProperty("owned.count")?.toIntOrNull()?.coerceIn(0, 100) ?: 0
        val owned = (0 until count).mapNotNull { properties.getProperty("owned.$it")?.trim()?.takeIf(String::isNotEmpty) }
            .toSet()
        return RecipeKitchenSettings(
            ownedEquipment = owned,
            preferredAppliance = properties.getProperty("preferredAppliance", ""),
            onlyEquipmentOwned = properties.getProperty("onlyEquipmentOwned") == "true",
        )
    }

    @Synchronized
    fun save(settings: RecipeKitchenSettings) {
        val properties = Properties()
        val owned = settings.ownedEquipment.map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase(Locale.ROOT) }
        properties.setProperty("owned.count", owned.size.toString())
        owned.forEachIndexed { index, item -> properties.setProperty("owned.$index", item) }
        properties.setProperty("preferredAppliance", settings.preferredAppliance.trim())
        properties.setProperty("onlyEquipmentOwned", settings.onlyEquipmentOwned.toString())
        try {
            file.parentFile?.let { Files.createDirectories(it.toPath()) }
            val parent = file.parentFile?.toPath() ?: File(".").toPath()
            val temporary = Files.createTempFile(parent, "kitchen-settings-", ".tmp")
            try {
                Files.newOutputStream(temporary).use { properties.store(it, "Fridge Tracker kitchen settings") }
                try { Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
                catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } catch (e: Exception) {
                throw e
            } finally { Files.deleteIfExists(temporary) }
        } catch (e: Exception) { throw IOException("Could not save kitchen settings", e) }
    }
}

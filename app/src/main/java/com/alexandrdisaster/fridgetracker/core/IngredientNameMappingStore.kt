package com.alexandrdisaster.fridgetracker.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

data class ProviderIngredientSearchMapping(val ingredientName: String, val providerTerm: String) {
    init { require(ingredientName.isNotBlank() && providerTerm.isNotBlank()) }
}

/** App-private, versionless-by-design user mappings. A missing file is the empty v1 state. */
class IngredientNameMappingStore(private val file: File) {
    @Synchronized
    fun mappings(): List<IngredientNameMapping> = load().let { properties ->
        (0 until (properties.getProperty("mapping.count")?.toIntOrNull() ?: 0)).mapNotNull { index ->
            val alias = properties.getProperty("mapping.$index.alias") ?: return@mapNotNull null
            val canonical = properties.getProperty("mapping.$index.canonical") ?: return@mapNotNull null
            runCatching { IngredientNameMapping(alias, canonical) }.getOrNull()
        }
    }

    @Synchronized
    fun providerSearchMappings(): List<ProviderIngredientSearchMapping> = load().let { properties ->
        (0 until (properties.getProperty("provider.count")?.toIntOrNull() ?: 0)).mapNotNull { index ->
            val name = properties.getProperty("provider.$index.ingredient") ?: return@mapNotNull null
            val term = properties.getProperty("provider.$index.term") ?: return@mapNotNull null
            runCatching { ProviderIngredientSearchMapping(name, term) }.getOrNull()
        }
    }

    @Synchronized
    fun put(mapping: IngredientNameMapping) {
        val entries = mappings().filterNot { IngredientResolver.normalize(it.alias) == IngredientResolver.normalize(mapping.alias) } + mapping
        write(load().apply {
            setProperty("mapping.count", entries.size.toString())
            clearIndexed("mapping.")
            entries.forEachIndexed { i, item ->
                setProperty("mapping.$i.alias", item.alias.trim())
                setProperty("mapping.$i.canonical", item.canonical.trim())
            }
        })
    }

    @Synchronized
    fun remove(alias: String) {
        val entries = mappings().filterNot { IngredientResolver.normalize(it.alias) == IngredientResolver.normalize(alias) }
        write(load().apply {
            clearIndexed("mapping.")
            setProperty("mapping.count", entries.size.toString())
            entries.forEachIndexed { i, item ->
                setProperty("mapping.$i.alias", item.alias)
                setProperty("mapping.$i.canonical", item.canonical)
            }
        })
    }

    @Synchronized
    fun putProviderSearch(mapping: ProviderIngredientSearchMapping) {
        val entries = providerSearchMappings().filterNot {
            IngredientResolver.normalize(it.ingredientName) == IngredientResolver.normalize(mapping.ingredientName)
        } + mapping
        write(load().apply {
            clearIndexed("provider.")
            setProperty("provider.count", entries.size.toString())
            entries.forEachIndexed { i, item ->
                setProperty("provider.$i.ingredient", item.ingredientName.trim())
                setProperty("provider.$i.term", item.providerTerm.trim())
            }
        })
    }

    @Synchronized
    fun removeProviderSearch(ingredientName: String) {
        val entries = providerSearchMappings().filterNot {
            IngredientResolver.normalize(it.ingredientName) == IngredientResolver.normalize(ingredientName)
        }
        write(load().apply {
            clearIndexed("provider.")
            setProperty("provider.count", entries.size.toString())
            entries.forEachIndexed { i, item ->
                setProperty("provider.$i.ingredient", item.ingredientName)
                setProperty("provider.$i.term", item.providerTerm)
            }
        })
    }

    private fun load() = Properties().also { if (file.exists()) file.inputStream().use(it::load) }

    private fun write(properties: Properties) {
        try {
            file.parentFile?.let { Files.createDirectories(it.toPath()) }
            val parent = file.parentFile?.toPath() ?: File(".").toPath()
            val temporary = Files.createTempFile(parent, "ingredient-mappings-", ".tmp")
            try {
                Files.newOutputStream(temporary).use { properties.store(it, "Fridge Tracker ingredient mappings") }
                try { Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
                catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally { Files.deleteIfExists(temporary) }
        } catch (e: Exception) { throw IOException("Could not save ingredient mappings", e) }
    }

    private fun Properties.clearIndexed(prefix: String) {
        stringPropertyNames().filter { it.startsWith(prefix) && it.removePrefix(prefix).substringBefore('.').toIntOrNull() != null }
            .forEach(::remove)
    }
}

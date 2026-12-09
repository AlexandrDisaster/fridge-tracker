package com.alexandrdisaster.fridgetracker.recipes

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID

data class RecipeDraft(
    val name: String = "",
    val ingredients: List<RecipeIngredient> = emptyList(),
    val instructions: String = "",
) {
    fun build(id: String = "personal:" + UUID.randomUUID()): Recipe {
        require(name.isNotBlank()) { "Enter a recipe name" }
        require(ingredients.isNotEmpty() && ingredients.none { it.name.isBlank() }) { "Enter ingredient names" }
        require(instructions.isNotBlank()) { "Enter preparation instructions" }
        return Recipe(id, name.trim(), ingredients.map {
            RecipeIngredient(it.name.trim(), it.measure?.trim()?.ifEmpty { null })
        }, instructions.trim(), providerId = id, attribution = "Personal recipe")
    }

    companion object {
        fun from(recipe: Recipe) = RecipeDraft(recipe.name, recipe.ingredients, recipe.instructions.orEmpty())
    }
}

/** Use an app-private directory dedicated to recipes; run disk calls on an IO dispatcher. */
class PersonalRecipeStore(private val directory: File) {
    private fun file(id: String): File {
        require(id.startsWith("personal:"))
        val uuid = UUID.fromString(id.removePrefix("personal:"))
        require(id == "personal:" + uuid.toString())
        return File(directory, "$uuid.recipe")
    }

    fun list(): List<Recipe> {
        if (!directory.exists()) return emptyList()
        val files = directory.listFiles() ?: throw IOException("Cannot list personal recipes")
        return files.filter { it.extension == "recipe" }.map { source ->
            val p = Properties().apply { source.inputStream().use(::load) }
            RecipeDraft(p.getProperty("name"), (0 until p.getProperty("count").toInt()).map {
                RecipeIngredient(p.getProperty("ingredient.$it"), p.getProperty("measure.$it"))
            }, p.getProperty("instructions")).build("personal:" + source.nameWithoutExtension)
        }.sortedWith(compareBy<Recipe> { it.name }.thenBy { it.id })
    }

    fun save(draft: RecipeDraft, editingId: String? = null): Recipe {
        val recipe = editingId?.let(draft::build) ?: draft.build()
        val destination = file(recipe.id)
        Files.createDirectories(directory.toPath())
        val p = Properties().apply {
            setProperty("name", recipe.name)
            setProperty("instructions", recipe.instructions.orEmpty())
            setProperty("count", recipe.ingredients.size.toString())
            recipe.ingredients.forEachIndexed { i, line ->
                setProperty("ingredient.$i", line.name)
                line.measure?.let { setProperty("measure.$i", it) }
            }
        }
        val temporary = Files.createTempFile(directory.toPath(), "personal-", ".tmp")
        try {
            Files.newOutputStream(temporary).use { p.store(it, null) }
            Files.move(temporary, destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
        return recipe
    }

    fun delete(id: String): Boolean = Files.deleteIfExists(file(id).toPath())
}

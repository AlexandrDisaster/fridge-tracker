package com.alexandrdisaster.fridgetracker.recipes

data class RecipeSummary(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    val providerId: String? = null,
)

data class RecipeIngredient(val name: String, val measure: String? = null)

data class Recipe(
    val id: String,
    val name: String,
    val ingredients: List<RecipeIngredient>,
    val instructions: String? = null,
    val thumbnailUrl: String? = null,
    val category: String? = null,
    val area: String? = null,
    val sourceUrl: String? = null,
    val providerId: String? = null,
    val attribution: String? = null,
)

/** No matches return an empty list (or null for an ID). Request/format failures throw IOException. */
interface RecipeProvider {
    suspend fun searchByName(name: String): List<Recipe>
    suspend fun searchByIngredient(ingredient: String): List<RecipeSummary>
    suspend fun getDetails(id: String): Recipe?
}

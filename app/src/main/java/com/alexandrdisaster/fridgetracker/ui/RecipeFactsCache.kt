package com.alexandrdisaster.fridgetracker.ui

import com.alexandrdisaster.fridgetracker.recipes.Recipe
import com.alexandrdisaster.fridgetracker.recipes.metadata.RECIPE_FACTS_PARSER_VERSION
import com.alexandrdisaster.fridgetracker.recipes.metadata.RecipeFacts

/** In-memory extraction cache keyed by every recipe source field and the parser version. */
internal class RecipeFactsCache(private val parserVersion: Int = RECIPE_FACTS_PARSER_VERSION) {
    private data class Key(val recipe: Recipe, val parserVersion: Int)
    private val extracted = mutableMapOf<Key, RecipeFacts>()

    fun get(recipe: Recipe): RecipeFacts? = extracted[Key(recipe, parserVersion)]

    fun put(recipe: Recipe, facts: RecipeFacts) {
        extracted[Key(recipe, parserVersion)] = facts
    }

    fun invalidate(recipeId: String) {
        extracted.keys.removeAll { it.recipe.id == recipeId }
    }
}

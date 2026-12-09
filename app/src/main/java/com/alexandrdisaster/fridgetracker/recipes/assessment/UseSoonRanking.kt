package com.alexandrdisaster.fridgetracker.recipes.assessment

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.IngredientNameMapping
import com.alexandrdisaster.fridgetracker.core.RecipeIngredientApproval
import com.alexandrdisaster.fridgetracker.recipes.Recipe
import com.alexandrdisaster.fridgetracker.recipes.RecipeMatcher
import com.alexandrdisaster.fridgetracker.recipes.IngredientStatus
import java.time.LocalDate
import java.util.Locale

data class UseSoonRecipeScore(
    val recipe: Recipe,
    val expiringIngredientsUsed: Int,
    val expiringUsageScore: Double,
    val coveredIngredients: Int,
    val missingIngredients: Int,
    val uncertainIngredients: Int,
)

object UseSoonRanking {
    fun rank(
        recipes: List<Recipe>,
        pantry: List<GroceryItem>,
        today: LocalDate,
        horizonDays: Int = 3,
        staples: StapleAssumptions = StapleAssumptions(),
        mappings: List<IngredientNameMapping> = emptyList(),
        recipeApprovals: List<RecipeIngredientApproval> = emptyList(),
    ): List<UseSoonRecipeScore> {
        require(horizonDays >= 0)
        return recipes.map { recipe ->
            val match = RecipeMatcher.match(recipe, pantry, today, staples, horizonDays.toLong(), mappings, recipeApprovals)
            val used = match.ingredients.filter { it.status == IngredientStatus.PRESENT && it.usesNearExpiry }
            UseSoonRecipeScore(
                recipe,
                used.size,
                used.sumOf { it.expiringUseFraction },
                match.ingredients.count { it.status == IngredientStatus.PRESENT },
                match.ingredients.count { it.status == IngredientStatus.MISSING },
                match.ingredients.count { it.status == IngredientStatus.UNCERTAIN },
            )
        }.filter { it.expiringIngredientsUsed > 0 }
            .sortedWith(
                compareByDescending<UseSoonRecipeScore> { it.expiringUsageScore }
                    .thenByDescending { it.expiringIngredientsUsed }
                    .thenByDescending { it.coveredIngredients }
                    .thenBy { it.missingIngredients }
                    .thenBy { it.uncertainIngredients }
                    .thenBy { it.recipe.name.lowercase(Locale.ROOT) }
                    .thenBy { it.recipe.id },
            )
    }
}

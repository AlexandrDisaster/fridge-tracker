package com.alexandrdisaster.fridgetracker.recipes.assessment

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.recipes.Recipe
import com.alexandrdisaster.fridgetracker.recipes.RecipeIngredient
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class UseSoonRankingTest {
    @Test fun ranksMeasuredUseOfUnexpiredSoonStockAndRefreshesAcrossDates() {
        val day = LocalDate.of(2026, 11, 30)
        val stock = listOf(
            GroceryItem("s", "spinach", 200.0, "g", day.plusDays(1)),
            GroceryItem("old", "tomato", 100.0, "g", day.minusDays(1)),
        )
        val good = Recipe("1", "Spinach plate", listOf(RecipeIngredient("spinach", "100 g")))
        val short = Recipe("2", "Too much spinach", listOf(RecipeIngredient("spinach", "500 g")))
        val expired = Recipe("3", "Old tomato", listOf(RecipeIngredient("tomato", "50 g")))
        assertEquals(listOf("1"), UseSoonRanking.rank(listOf(good, short, expired), stock, day).map { it.recipe.id })
        assertEquals(listOf("1"), UseSoonRanking.rank(listOf(good), stock, day.plusDays(1)).map { it.recipe.id })
        assertEquals(emptyList<String>(), UseSoonRanking.rank(listOf(good), stock, day.plusDays(2)).map { it.recipe.id })
    }

    @Test fun ranksRecipesWithMoreUsefulExpiringIngredientsFirst() {
        val today = LocalDate.of(2026, 11, 30)
        val stock = listOf(
            GroceryItem("s", "spinach", 100.0, "g", today.plusDays(1)),
            GroceryItem("c", "carrot", 100.0, "g", today.plusDays(2)),
        )
        val one = Recipe("1", "One", listOf(RecipeIngredient("spinach", "50 g")))
        val two = Recipe("2", "Two", listOf(RecipeIngredient("spinach", "50 g"), RecipeIngredient("carrot", "50 g")))
        assertEquals("2", UseSoonRanking.rank(listOf(one, two), stock, today).first().recipe.id)
        assertEquals(1.0, UseSoonRanking.rank(listOf(one), stock, today).single().expiringUsageScore, 0.001)
    }
}

package com.alexandrdisaster.fridgetracker.recipes

import com.alexandrdisaster.fridgetracker.core.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecipeDomainTest {
    @get:Rule val temp = TemporaryFolder()
    private val today = LocalDate.of(2026, 8, 2)
    private fun food(name: String, n: Double, unit: String, days: Long) =
        GroceryItem(name + days, name, n, unit, today.plusDays(days))
    private fun dish(vararg lines: Pair<String, String>) =
        Recipe("1", "Dish", lines.map { RecipeIngredient(it.first, it.second) })

    @Test fun allocatesAcrossLotsWithoutCountingExpiredOrReusingStock() {
        val pantry = listOf(food("yogurt", 100.0, "g", 0), food("YOGHURT", .25, "kg", 10),
            food("yogurt", 1.0, "kg", -1), food("yogurt", 0.0, "kg", 1))
        val m = RecipeMatcher.match(dish("yoghurt" to "1/4 kg", "yogurt" to "120g"), pantry, today)
        assertEquals(listOf(IngredientStatus.PRESENT, IngredientStatus.MISSING), m.ingredients.map { it.status })
        assertEquals(1, m.nearExpiryCount)
        assertEquals(ShoppingEntry("yogurt", 20.0, "g"), m.ingredients.last().shortfall)
    }

    @Test fun incompatibleUnitsAndUnsupportedMeasuresDoNotImplyEnoughStock() {
        val pantry = listOf(food("milk", 1.0, "L", 1), food("tomato sauce", 1.0, "jar", 3))
        val m = RecipeMatcher.match(dish("milk" to "50 g", "milk" to "to taste", "tomatoes" to "2"), pantry, today)
        assertEquals(listOf(IngredientStatus.UNCERTAIN, IngredientStatus.UNCERTAIN, IngredientStatus.MISSING),
            m.ingredients.map { it.status })
    }

    @Test fun shoppingAdditionsSubtractOnlyCompatibleActiveQuantities() {
        val m = RecipeMatcher.match(dish("eggs" to "2", "egg" to "3", "tomatoes" to "4"), emptyList(), today)
        val existing = listOf(ShoppingItem("a", "tomato", 1.0, "pcs"), ShoppingItem("b", "egg", 2.0, "pcs", true))
        assertEquals(listOf(ShoppingEntry("eggs", 5.0, "pcs"), ShoppingEntry("tomatoes", 3.0, "pcs")),
            RecipeMatcher.shoppingAdditions(m, existing))
    }

    @Test fun recipeAllocationAndShoppingDedupUseTheSameUserMapping() {
        val mappings = listOf(IngredientNameMapping("scallions", "spring onion"))
        val recipe = dish("spring onion" to "3 pcs", "scallion" to "2 pcs")
        val match = RecipeMatcher.match(recipe, listOf(food("scallions", 3.0, "pcs", 4)), today, mappings = mappings)
        assertEquals(listOf(IngredientStatus.PRESENT, IngredientStatus.MISSING), match.ingredients.map { it.status })
        val additions = RecipeMatcher.shoppingAdditions(match,
            listOf(ShoppingItem("s", "spring onions", 1.0, "pcs")), mappings)
        assertEquals(listOf(ShoppingEntry("scallion", 1.0, "pcs")), additions)
    }

    @Test fun rankingPrefersCoverageThenNearExpiry() {
        val dishes = listOf(dish("apple" to "1"), dish("egg" to "1"), dish("onion" to "1"))
        val pantry = listOf(food("apple", 2.0, "pcs", 8), food("eggs", 4.0, "pcs", 2))
        assertEquals(listOf(dishes[1], dishes[0], dishes[2]), RecipeMatcher.rank(dishes, pantry, today).map { it.recipe })
    }

    @Test fun personalDraftRoundTripsAndEditsKeepIdentity() {
        val store = PersonalRecipeStore(temp.root)
        val draft = RecipeDraft(" Crêpes ", listOf(RecipeIngredient(" eggs ", " 2 ")), "Beat\nthen fry.")
        val saved = store.save(draft)
        assertEquals("Crêpes", saved.name)
        val updated = store.save(RecipeDraft.from(saved).copy(name = "Breakfast"), saved.id)
        assertEquals(listOf(updated), PersonalRecipeStore(temp.root).list())
        assertThrows(IllegalArgumentException::class.java) { store.save(draft.copy(ingredients = emptyList()), saved.id) }
        assertEquals(listOf(updated), store.list())
        assertTrue(store.delete(saved.id))
        assertTrue(store.list().isEmpty())
    }
}

package com.alexandrdisaster.fridgetracker.recipes

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecipeFavoritesStoreTest {
    private val folder = TemporaryFolder().apply { create() }

    @Test fun favouriteSurvivesStoreRecreationAndDuplicatePut() {
        val file = File(folder.root, "favorites.properties")
        val first = RecipeFavoritesStore(file)
        val meal = RecipeFavorite("themealdb", "52772", "Teriyaki Chicken", "https://example.test/meal.jpg")
        first.put(meal)
        first.put(meal.copy(name = "Teriyaki Chicken Updated"))

        val restored = RecipeFavoritesStore(file).list()
        assertEquals(1, restored.size)
        assertEquals(meal.key, restored.single().key)
        assertEquals("Teriyaki Chicken Updated", restored.single().name)
    }

    @Test fun personalRecipeDeletionDoesNotDeleteItsSavedFavouriteCard() {
        val recipeStore = PersonalRecipeStore(File(folder.root, "recipes"))
        val recipe = recipeStore.save(RecipeDraft("Soup", listOf(RecipeIngredient("carrot")), "Boil."))
        val favourites = RecipeFavoritesStore(File(folder.root, "favorites.properties"))
        favourites.put(RecipeFavorite("personal", recipe.id, recipe.name))
        recipeStore.delete(recipe.id)
        assertEquals(recipe.id, RecipeFavoritesStore(File(folder.root, "favorites.properties")).list().single().id)
        assertTrue(recipeStore.list().isEmpty())
    }

    @Test fun personalFavouriteCanBeRemovedWithoutTouchingRecipeStore() {
        val file = File(folder.root, "favorites.properties")
        val store = RecipeFavoritesStore(file)
        store.put(RecipeFavorite("personal", "personal:uuid", "My soup"))
        assertTrue(store.list().any { it.provider == "personal" })
        store.remove("personal", "personal:uuid")
        assertFalse(store.list().any { it.provider == "personal" })
    }
}

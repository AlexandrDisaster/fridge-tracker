package com.alexandrdisaster.fridgetracker.ui

import com.alexandrdisaster.fridgetracker.recipes.Recipe
import com.alexandrdisaster.fridgetracker.recipes.metadata.Fact
import com.alexandrdisaster.fridgetracker.recipes.metadata.Minutes
import com.alexandrdisaster.fridgetracker.recipes.metadata.Provenance
import com.alexandrdisaster.fridgetracker.recipes.metadata.RecipeFacts
import com.alexandrdisaster.fridgetracker.recipes.metadata.mergeRecipeFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeFactsCacheTest {
    @Test fun editingSameRecipeIdMissesOldFactsAndReopeningEditedContentReusesFreshFacts() {
        val cache = RecipeFactsCache(parserVersion = 4)
        val original = Recipe("personal:1", "Soup", emptyList(), "Bake for 20 minutes")
        val edited = original.copy(instructions = "Bake for 35 minutes")
        val oldFacts = RecipeFacts(cook = Fact(Minutes(20.0), Provenance.EXTRACTED, "Bake for 20 minutes"))
        val newFacts = RecipeFacts(cook = Fact(Minutes(35.0), Provenance.EXTRACTED, "Bake for 35 minutes"))

        cache.put(original, oldFacts)
        assertNull(cache.get(edited))
        cache.put(edited, newFacts)
        assertEquals(newFacts, cache.get(edited))
        assertEquals(oldFacts, cache.get(original))
    }

    @Test fun parserVersionInvalidatesExtractionButUserOverrideStillMerges() {
        val recipe = Recipe("mealdb:1", "Soup", emptyList(), "Bake for 20 minutes")
        val versionTwo = RecipeFactsCache(parserVersion = 2).apply {
            put(recipe, RecipeFacts(cook = Fact(Minutes(20.0), Provenance.EXTRACTED)))
        }
        val versionThree = RecipeFactsCache(parserVersion = 3)
        assertNull(versionThree.get(recipe))
        val manual = RecipeFacts(cook = Fact(Minutes(22.0), Provenance.USER_ENTERED), timingOverride = true)
        val updated = RecipeFacts(cook = Fact(Minutes(25.0), Provenance.EXTRACTED))
        assertEquals(Minutes(22.0), mergeRecipeFacts(updated, manual).cook.value)
        assertEquals(Minutes(20.0), versionTwo.get(recipe)?.cook?.value)
    }
}

package com.alexandrdisaster.fridgetracker.recipes.metadata

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecipeKitchenSettingsStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun missingSettingsAreEmptyAndSettingsRoundTrip() {
        val file = File(folder.root, "kitchen.properties")
        val store = RecipeKitchenSettingsStore(file)
        assertEquals(RecipeKitchenSettings(), store.load())
        val expected = RecipeKitchenSettings(setOf("Oven", "Air fryer"), "Air fryer", true)
        store.save(expected)
        assertEquals(expected, RecipeKitchenSettingsStore(file).load())
    }
}

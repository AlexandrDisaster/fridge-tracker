package com.alexandrdisaster.fridgetracker.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IngredientNameMappingStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun missingStoreIsEmptyAndMappingsCanBeEditedAndRemoved() {
        val store = IngredientNameMappingStore(File(temporary.root, "settings/ingredient-mappings.properties"))
        assertTrue(store.mappings().isEmpty())
        store.put(IngredientNameMapping("scallion", "spring onion"))
        store.put(IngredientNameMapping("scallion", "green onion"))
        assertEquals(listOf(IngredientNameMapping("scallion", "green onion")), store.mappings())
        store.remove("scallions")
        assertTrue(store.mappings().isEmpty())
    }

    @Test fun providerSearchTermsAreStoredSeparatelyFromIdentityMappings() {
        val path = File(temporary.root, "mappings.properties")
        val store = IngredientNameMappingStore(path)
        store.put(IngredientNameMapping("courgette", "zucchini"))
        store.putProviderSearch(ProviderIngredientSearchMapping("zucchini", "courgette"))
        val reopened = IngredientNameMappingStore(path)
        assertEquals(IngredientNameMapping("courgette", "zucchini"), reopened.mappings().single())
        assertEquals(ProviderIngredientSearchMapping("zucchini", "courgette"), reopened.providerSearchMappings().single())
        reopened.removeProviderSearch("courgette")
        assertTrue(reopened.providerSearchMappings().isEmpty())
        assertEquals(1, reopened.mappings().size)
    }
}

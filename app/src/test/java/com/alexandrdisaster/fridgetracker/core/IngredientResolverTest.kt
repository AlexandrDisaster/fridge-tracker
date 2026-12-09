package com.alexandrdisaster.fridgetracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IngredientResolverTest {
    @Test fun exactSynonymSpellingAndPreparationDescriptorsResolve() {
        val cases = listOf(
            "courgette" to "zucchini",
            "aubergine" to "eggplant",
            "yoghurt" to "yogurt",
            "cheddar cheese" to "cheddar",
            "finely chopped onion" to "onion",
            "onions" to "onion",
            "spring onions" to "spring onion",
        )
        cases.forEach { (required, candidate) ->
            assertTrue("$required should match $candidate",
                IngredientResolver.resolve(required, candidate).satisfiesRequirement)
        }
    }

    @Test fun cheddarSatisfiesGenericCheeseOnlyInTheSafeDirection() {
        val specificAvailable = IngredientResolver.resolve("cheese", "cheddar")
        assertEquals(IngredientRelation.CATEGORY, specificAvailable.relation)
        assertTrue(specificAvailable.satisfiesRequirement)
        val genericAvailable = IngredientResolver.resolve("cheddar", "cheese")
        assertEquals(IngredientRelation.CATEGORY, genericAvailable.relation)
        assertFalse(genericAvailable.satisfiesRequirement)
        assertTrue(genericAvailable.requiresConfirmation)
    }

    @Test fun qualifiersAndDistinctProductsAreNotErased() {
        listOf(
            "milk" to "coconut milk",
            "flour" to "gluten-free flour",
            "cheddar" to "smoked cheddar",
            "cheese" to "dairy-free cheese",
            "milk" to "low-fat milk",
        ).forEach { (required, candidate) ->
            assertFalse("$required must not be satisfied by $candidate",
                IngredientResolver.resolve(required, candidate).satisfiesRequirement)
        }
    }

    @Test fun substitutesArePossibleButNeedConfirmation() {
        val result = IngredientResolver.resolve("butter", "margarine")
        assertEquals(IngredientRelation.SUBSTITUTE, result.relation)
        assertFalse(result.satisfiesRequirement)
        assertTrue(result.requiresConfirmation)
    }

    @Test fun localMappingsAreUserConfirmedEquivalents() {
        val mappings = listOf(IngredientNameMapping("scallions", "spring onions"))
        val result = IngredientResolver.resolve("spring onion", "scallion", mappings)
        assertEquals(IngredientRelation.EQUIVALENT, result.relation)
        assertTrue(result.satisfiesRequirement)
        assertFalse(result.requiresConfirmation)
    }

    @Test fun knownSubstitutionsAndCategoriesCannotBeSavedAsGlobalSynonyms() {
        assertFalse(IngredientResolver.maySaveAsGlobalSynonym("butter", "margarine"))
        assertFalse(IngredientResolver.maySaveAsGlobalSynonym("cheese", "cheddar"))
        assertFalse(IngredientResolver.maySaveAsGlobalSynonym("cheddar", "cheese"))
        assertTrue(IngredientResolver.maySaveAsGlobalSynonym("courgette", "zucchini"))
    }

    @Test fun substringAndEmptyInputsNeverCreateMatches() {
        assertEquals(IngredientRelation.UNKNOWN, IngredientResolver.resolve("pepper", "pepperoni").relation)
        assertEquals(IngredientRelation.UNKNOWN, IngredientResolver.resolve("salt", "").relation)
        assertEquals(IngredientRelation.UNKNOWN, IngredientResolver.resolve("   ", "onion").relation)
    }
}

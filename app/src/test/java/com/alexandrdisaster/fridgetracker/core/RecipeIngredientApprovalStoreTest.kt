package com.alexandrdisaster.fridgetracker.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecipeIngredientApprovalStoreTest {
    private val folder = TemporaryFolder().apply { create() }

    @Test fun substitutionApprovalIsDirectionalAndScopedToOneRecipe() {
        val store = RecipeIngredientApprovalStore(File(folder.root, "approvals.properties"))
        val approval = RecipeIngredientApproval("recipe:1", "butter", "margarine", IngredientRelation.SUBSTITUTE)
        store.approve(approval)
        val reloaded = RecipeIngredientApprovalStore(File(folder.root, "approvals.properties")).approvals().single()
        assertEquals(approval, reloaded)
        assertTrue(reloaded.applies("recipe:1", "butter", "margarine"))
        assertFalse(reloaded.applies("recipe:1", "margarine", "butter"))
        assertFalse(reloaded.applies("recipe:2", "butter", "margarine"))
    }

    @Test fun genericCheeseForCheddarKeepsTheReverseCategoryDirection() {
        val approval = RecipeIngredientApproval("recipe:1", "cheddar", "cheese", IngredientRelation.CATEGORY)
        assertTrue(approval.applies("recipe:1", "cheddar", "cheese"))
        assertFalse(approval.applies("recipe:1", "cheese", "cheddar"))
        assertFalse(approval.applies("recipe:1", "cheddar", "cheddar"))
    }
}

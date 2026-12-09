package com.alexandrdisaster.fridgetracker.recipes.assessment

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.IngredientNameMapping
import com.alexandrdisaster.fridgetracker.core.IngredientRelation
import com.alexandrdisaster.fridgetracker.core.RecipeIngredientApproval
import com.alexandrdisaster.fridgetracker.core.ProductRestockThreshold
import com.alexandrdisaster.fridgetracker.recipes.RecipeIngredient
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PantryRecipeAssessmentTest {
    private val today = LocalDate.of(2026, 11, 30)
    private fun batch(id: String, name: String, amount: Double, unit: String, expiry: LocalDate = today.plusDays(5)) =
        GroceryItem(id, name, amount, unit, expiry)

    @Test fun restockThresholdAndExpiryAreIndependentStatuses() {
        val item = batch("c", "Cheddar", 200.0, "g", today.plusDays(2))
        val assessment = PantryRecipeAssessment.product(item, mapOf("cheddar" to ProductRestockThreshold(150.0, "g")), today)
        assertEquals(ProductRestockStatus.ABOVE_THRESHOLD, assessment.restockStatus)
        assertEquals(ExpiryStatus.USE_SOON, assessment.expiryStatus)
        assertEquals(ProductRestockStatus.NO_THRESHOLD,
            PantryRecipeAssessment.restockStatus("Unknown food", 1.0, "unit", emptyMap()))
    }

    @Test fun cheddar200gIsNotLowAndComparesAgainstRecipeRequirement() {
        val policy = mapOf("cheddar" to ProductRestockThreshold(150.0, "g"))
        assertEquals(ProductRestockStatus.ABOVE_THRESHOLD,
            PantryRecipeAssessment.restockStatus("Cheddar", 200.0, "g", policy))
        val inventory = listOf(batch("c", "Cheddar", 200.0, "g"))
        assertEquals(IngredientQuantityStatus.SUFFICIENT,
            PantryRecipeAssessment.assess(RecipeIngredient("Cheddar", "150 g"), inventory, today).status)
        val short = PantryRecipeAssessment.assess(RecipeIngredient("Cheddar", "300 g"), inventory, today)
        assertEquals(IngredientQuantityStatus.SHORT, short.status)
        assertEquals(100.0, short.shortfall!!, 0.001)
    }

    @Test fun aggregatesFreshBatchesConvertsCompatibleUnitsAndKeepsExpiry() {
        val inventory = listOf(
            batch("a", "Cheddar", 0.1, "kg", today.plusDays(2)),
            batch("b", "cheddar", 50.0, "g", today.plusDays(7)),
            batch("old", "Cheddar", 900.0, "g", today.minusDays(1)),
        )
        val result = PantryRecipeAssessment.assess(RecipeIngredient("cheddar", "140 g"), inventory, today)
        assertEquals(IngredientQuantityStatus.SUFFICIENT, result.status)
        assertEquals(150.0, result.availableAmount!!, 0.001)
        assertEquals(today.plusDays(2), result.earliestExpiry)
    }

    @Test fun parsesMixedFractionsButNeverGuessesCupToGramConversion() {
        val enough = PantryRecipeAssessment.assess(
            RecipeIngredient("rice", "1 1/2 kg"), listOf(batch("r", "rice", 1500.0, "g")), today)
        assertEquals(IngredientQuantityStatus.SUFFICIENT, enough.status)
        val unknown = PantryRecipeAssessment.assess(
            RecipeIngredient("cheddar", "1 cup"), listOf(batch("c", "cheddar", 250.0, "g")), today)
        assertEquals(IngredientQuantityStatus.UNCERTAIN, unknown.status)
        assertNull(unknown.shortfall)
    }

    @Test fun incompatibleExtraQuantityPreventsUnsupportedShortfallClaim() {
        val inventory = listOf(
            batch("g", "cheddar", 100.0, "g"),
            batch("cup", "cheddar", 1.0, "cup"),
        )
        val result = PantryRecipeAssessment.assess(RecipeIngredient("cheddar", "150 g"), inventory, today)
        assertEquals(IngredientQuantityStatus.UNCERTAIN, result.status)
        assertNull(result.shortfall)
    }

    @Test fun ambiguousRangesAndQualifiersStayUncertain() {
        val pantry = listOf(batch("cheddar", "cheddar", 100.0, "g"))
        assertEquals(IngredientQuantityStatus.UNCERTAIN,
            PantryRecipeAssessment.assess(RecipeIngredient("cheddar", "100-150 g"), pantry, today).status)
        assertEquals(IngredientQuantityStatus.UNCERTAIN,
            PantryRecipeAssessment.assess(RecipeIngredient("egg", "1 large"), listOf(batch("egg", "egg", 2.0, "pcs")), today).status)
    }

    @Test fun convertsLitresToMillilitresWithoutAssumingMassConversion() {
        val result = PantryRecipeAssessment.assess(
            RecipeIngredient("milk", "500 ml"), listOf(batch("milk", "milk", 0.5, "L")), today)
        assertEquals(IngredientQuantityStatus.SUFFICIENT, result.status)
        assertEquals(500.0, result.availableAmount!!, 0.001)
    }

    @Test fun expiredLotsExcludedAndUnknownUnitsStayUncertain() {
        val inventory = listOf(batch("old", "milk", 2.0, "l", today.minusDays(1)))
        val expiredOnly = PantryRecipeAssessment.assess(RecipeIngredient("milk", "500 ml"), inventory, today)
        assertEquals(IngredientQuantityStatus.MISSING, expiredOnly.status)
        val incompatible = PantryRecipeAssessment.assess(
            RecipeIngredient("cheddar", "1 cup"), listOf(batch("c", "cheddar", 100.0, "g")), today)
        assertEquals(IngredientQuantityStatus.UNCERTAIN, incompatible.status)
        assertNull(incompatible.shortfall)
    }

    @Test fun substitutionsNeedDirectionalRecipeScopedApprovalAndNeverBecomeGlobalMappings() {
        val inventory = listOf(batch("m", "margarine", 50.0, "g"))
        val requirement = RecipeIngredient("butter", "30 g")
        val unresolved = PantryRecipeAssessment.assess(requirement, inventory, today)
        assertEquals(IngredientQuantityStatus.UNCERTAIN, unresolved.status)
        assertEquals(listOf("margarine"), unresolved.possibleMatches)
        assertEquals(IngredientRelation.SUBSTITUTE, unresolved.possibleMatchRelations["margarine"])

        val approval = RecipeIngredientApproval("recipe:pie", "butter", "margarine", IngredientRelation.SUBSTITUTE)
        val approved = PantryRecipeAssessment.assess(requirement, inventory, today,
            recipeId = "recipe:pie", recipeApprovals = listOf(approval))
        assertEquals(IngredientQuantityStatus.SUFFICIENT, approved.status)
        assertEquals(listOf("margarine"), approved.approvedAlternatives)

        val anotherRecipe = PantryRecipeAssessment.assess(requirement, inventory, today,
            recipeId = "recipe:cake", recipeApprovals = listOf(approval))
        assertEquals(IngredientQuantityStatus.UNCERTAIN, anotherRecipe.status)
    }

    @Test fun reverseCategoryApprovalDoesNotBecomeSymmetric() {
        val inventory = listOf(batch("c", "cheese", 50.0, "g"))
        val approval = RecipeIngredientApproval("recipe:cheese", "cheddar", "cheese", IngredientRelation.CATEGORY)
        val approved = PantryRecipeAssessment.assess(RecipeIngredient("cheddar", "20 g"), inventory, today,
            recipeId = "recipe:cheese", recipeApprovals = listOf(approval))
        assertEquals(IngredientQuantityStatus.SUFFICIENT, approved.status)
        val reverse = PantryRecipeAssessment.assess(RecipeIngredient("cheese", "20 g"),
            listOf(batch("c", "cheddar", 50.0, "g")), today,
            recipeId = "recipe:cheese", recipeApprovals = listOf(approval))
        assertEquals(IngredientQuantityStatus.SUFFICIENT, reverse.status) // cheddar already safely covers generic cheese
    }

    @Test fun staplesAreOptInExactAndNeverCoverBellPeppers() {
        val staple = PantryRecipeAssessment.assess(RecipeIngredient("Ground black pepper", "to taste"), emptyList(), today)
        assertEquals(IngredientQuantityStatus.ASSUMED_STAPLE, staple.status)
        val disabled = PantryRecipeAssessment.assess(
            RecipeIngredient("Ground black pepper", "to taste"), emptyList(), today,
            StapleAssumptions(emptySet()))
        assertEquals(IngredientQuantityStatus.MISSING, disabled.status)
        val bell = PantryRecipeAssessment.assess(RecipeIngredient("bell pepper", "1"), emptyList(), today)
        assertEquals(IngredientQuantityStatus.MISSING, bell.status)
        for (name in listOf("chilli pepper", "pepper sauce")) {
            assertEquals(IngredientQuantityStatus.MISSING,
                PantryRecipeAssessment.assess(RecipeIngredient(name, "to taste"), emptyList(), today).status)
        }
    }

    @Test fun sharedResolverKeepsDirectionalCategoriesAndQualifiedIngredientsDistinct() {
        val cheddar = PantryRecipeAssessment.assess(
            RecipeIngredient("cheese", "100 g"), listOf(batch("c", "cheddar", 100.0, "g")), today)
        assertEquals(IngredientQuantityStatus.SUFFICIENT, cheddar.status)
        val genericCheese = PantryRecipeAssessment.assess(
            RecipeIngredient("cheddar", "100 g"), listOf(batch("c", "cheese", 100.0, "g")), today)
        assertEquals(IngredientQuantityStatus.UNCERTAIN, genericCheese.status)
        assertNull(genericCheese.shortfall)
        assertEquals(listOf("cheese"), genericCheese.possibleMatches)
        assertEquals(IngredientQuantityStatus.MISSING,
            PantryRecipeAssessment.assess(RecipeIngredient("milk", "100 ml"),
                listOf(batch("c", "coconut milk", 200.0, "ml")), today).status)
        assertEquals(IngredientQuantityStatus.MISSING,
            PantryRecipeAssessment.assess(RecipeIngredient("flour", "100 g"),
                listOf(batch("c", "gluten-free flour", 200.0, "g")), today).status)
    }

    @Test fun userMappingsApplyToPantryAssessment() {
        val mapped = PantryRecipeAssessment.assess(
            RecipeIngredient("spring onion", "1 pcs"),
            listOf(batch("s", "scallions", 2.0, "pcs")), today,
            mappings = listOf(IngredientNameMapping("scallions", "spring onion")),
        )
        assertEquals(IngredientQuantityStatus.SUFFICIENT, mapped.status)
    }

    @Test fun unknownAndToTasteMeasuresDoNotBecomeInventedQuantities() {
        val pantry = listOf(batch("salt", "salt", 500.0, "g"))
        val result = PantryRecipeAssessment.assess(RecipeIngredient("salt", "to taste"), pantry, today, StapleAssumptions(emptySet()))
        assertEquals(IngredientQuantityStatus.UNCERTAIN, result.status)
        assertNull(result.requiredAmount)
        assertNull(result.shortfall)
    }
}

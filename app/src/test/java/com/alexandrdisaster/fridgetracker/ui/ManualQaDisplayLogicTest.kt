package com.alexandrdisaster.fridgetracker.ui

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.ShoppingItem
import com.alexandrdisaster.fridgetracker.recipes.RecipeIngredient
import com.alexandrdisaster.fridgetracker.recipes.assessment.IngredientQuantityStatus
import com.alexandrdisaster.fridgetracker.recipes.assessment.PantryRecipeAssessment
import com.alexandrdisaster.fridgetracker.recipes.metadata.Fact
import com.alexandrdisaster.fridgetracker.recipes.metadata.Minutes
import com.alexandrdisaster.fridgetracker.recipes.metadata.Provenance
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualQaDisplayLogicTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test fun restockDefaultUsesTrackedUnitAndPreservesSavedUnit() {
        val groceries = listOf(
            GroceryItem("c", "Carrots", 3.0, "pcs", today.plusDays(5)),
            GroceryItem("f", "Flour", 500.0, "g", today.plusDays(5)),
            GroceryItem("m", "Milk", 750.0, "ml", today.plusDays(5)),
        )
        assertEquals("pcs", restockRuleDefaultUnit("Carrots", groceries, null))
        assertEquals("g", restockRuleDefaultUnit("Flour", groceries, null))
        assertEquals("ml", restockRuleDefaultUnit("Milk", groceries, null))
        assertEquals("kg", restockRuleDefaultUnit("Flour", groceries, "kg"))
        assertEquals("pcs", restockRuleDefaultUnit("New product", emptyList(), null))
    }

    @Test fun sufficientFridgeStockHasNoShoppingStatusOrAddCoverage() {
        val assessment = PantryRecipeAssessment.assess(
            RecipeIngredient("Onion", "2 pcs"),
            listOf(GroceryItem("o", "Onion", 2.0, "pcs", today.plusDays(5))),
            today,
        )
        assertEquals(IngredientQuantityStatus.SUFFICIENT, assessment.status)
        val result = recipeShoppingCoverage(assessment.shortfall, "Onion", assessment.unit, emptyList())
        assertEquals(ShoppingCoverageStatus.NONE, result.status)
        assertFalse(result.pendingTransfer)
    }

    @Test fun partialFridgeStockAndPartialShoppingDoNotClaimCoverage() {
        val assessment = PantryRecipeAssessment.assess(
            RecipeIngredient("Onion", "3 pcs"),
            listOf(GroceryItem("o", "Onion", 1.0, "pcs", today.plusDays(5))),
            today,
        )
        assertEquals(IngredientQuantityStatus.SHORT, assessment.status)
        assertEquals(2.0, assessment.shortfall!!, 0.0)
        val result = recipeShoppingCoverage(assessment.shortfall, "Onion", assessment.unit,
            listOf(ShoppingItem("s", "Onion", 1.0, "pcs")))
        assertEquals(ShoppingCoverageStatus.PARTIAL, result.status)
        assertEquals(1.0, result.listedAmount, 0.0)
    }

    @Test fun activeEntryCoversShortfall() {
        val result = recipeShoppingCoverage(2.0, "Onion", "pcs", listOf(ShoppingItem("s", "Onion", 2.0, "pcs")))
        assertEquals(ShoppingCoverageStatus.COVERED, result.status)
    }

    @Test fun checkedItemIsPendingTransferAndDoesNotCoverShortfall() {
        val result = recipeShoppingCoverage(2.0, "Onion", "pcs", listOf(ShoppingItem("s", "Onion", 2.0, "pcs", isChecked = true)))
        assertEquals(ShoppingCoverageStatus.NONE, result.status)
        assertTrue(result.pendingTransfer)
    }

    @Test fun incompatibleUnitsAreNotTreatedAsCoverage() {
        val result = recipeShoppingCoverage(100.0, "Onion", "g", listOf(ShoppingItem("s", "Onion", 2.0, "pcs")))
        assertEquals(ShoppingCoverageStatus.INCOMPATIBLE, result.status)
    }

    @Test fun equalExtractedAndSourceDurationsAreShownOnce() {
        val fact = Fact(Minutes(120.0), Provenance.EXTRACTED, "2 hours")
        assertEquals("Step · 120 min · extracted", stepTimingLabel(fact))
        assertNull(stepTimingEvidence(fact))
    }

    @Test fun multipleStepDurationsRemainSeparateAndUnSummed() {
        val first = Fact(Minutes(15.0, 20.0), Provenance.EXTRACTED, "Bake for 15 to 20 min")
        val second = Fact(Minutes(120.0), Provenance.EXTRACTED, "Let rest 2 hours")
        assertEquals("Step · 15–20 min · extracted", stepTimingLabel(first))
        assertEquals("Step · 120 min · extracted", stepTimingLabel(second))
        assertNull(stepTimingEvidence(first))
        assertNull(stepTimingEvidence(second))
    }

    @Test fun timingEditorParsesRangesAndMarksCorrectionsAsUserEntered() {
        assertEquals(Minutes(12.0), parseUserMinutes("12").value)
        val range = parseUserMinutes("15–25")
        assertEquals(Minutes(15.0, 25.0), range.value)
        assertEquals(Provenance.USER_ENTERED, range.provenance)
        assertEquals("Prep 12m · Cook 15–25m · Rest — · Total —",
            compactTimingSummary(com.alexandrdisaster.fridgetracker.recipes.metadata.RecipeFacts(
                prep = Fact(Minutes(12.0), Provenance.USER_ENTERED),
                cook = range,
            )))
    }

    @Test fun missingOverallTimesRemainUnspecified() {
        val fact = Fact<Minutes>(null)
        assertEquals("Prep: Not specified", timeFactLabel("Prep", fact))
        assertEquals("Cook: Not specified", timeFactLabel("Cook", fact))
        assertEquals("Total: Not specified", timeFactLabel("Total", fact))
    }
}

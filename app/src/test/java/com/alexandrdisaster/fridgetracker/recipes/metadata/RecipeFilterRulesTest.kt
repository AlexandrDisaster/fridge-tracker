package com.alexandrdisaster.fridgetracker.recipes.metadata

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeFilterRulesTest {
    @Test fun airFryerUseDoesNotMeanAirFryerOnlyWhenMicrowaveAlsoRequired() {
        val facts = RecipeFacts(equipment = listOf(
            Fact(Equipment("air fryer", Requirement.REQUIRED), Provenance.EXTRACTED, "Cook in air fryer."),
            Fact(Equipment("microwave", Requirement.REQUIRED), Provenance.EXTRACTED, "Heat in microwave."),
        ))
        assertTrue(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.AIR_FRYER_USE, facts, null))
        assertFalse(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.AIR_FRYER_ONLY, facts, null))
        val uncertain = facts.copy(equipment = facts.equipment + Fact(
            Equipment("oven", Requirement.UNKNOWN), Provenance.EXTRACTED, "An oven is also mentioned.",
        ))
        assertFalse(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.AIR_FRYER_ONLY, uncertain, null))
    }

    @Test fun repeatedMentionOfSameRequiredEquipmentStillQualifiesAsAirFryerOnly() {
        val facts = RecipeFacts(equipment = listOf(
            Fact(Equipment("air fryer", Requirement.REQUIRED), Provenance.EXTRACTED, "Cook in air fryer."),
            Fact(Equipment("air fryer", Requirement.REQUIRED), Provenance.EXTRACTED, "Return to air fryer."),
        ))
        assertTrue(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.AIR_FRYER_ONLY, facts, null))
    }

    @Test fun noEquipmentMentionIsUnknownNotNoCook() {
        val facts = RecipeFacts()
        assertTrue(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.UNKNOWN, facts, "Mix ingredients."))
        assertFalse(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.NO_COOK, facts, "Mix ingredients."))
        assertTrue(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.NO_COOK, facts, "This is a no-cook salad."))
    }

    @Test fun combinedPanAndOvenRequirementsDoNotPassAirFryerOnlyOrOvenOnlyOwnership() {
        val facts = RecipeFacts(equipment = listOf(
            Fact(Equipment("frying pan", Requirement.REQUIRED), Provenance.EXTRACTED, "Heat pan."),
            Fact(Equipment("oven", Requirement.REQUIRED), Provenance.EXTRACTED, "Bake."),
        ))
        assertFalse(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.AIR_FRYER_ONLY, facts, null))
        assertFalse(RecipeFilterRules.onlyOwnedEquipment(facts, setOf("Oven")))
        assertTrue(RecipeFilterRules.onlyOwnedEquipment(facts, setOf("Oven", "Hob / pan")))
    }

    @Test fun microwaveOvenIsClassifiedAsMicrowaveForFiltersAndOwnership() {
        val facts = RecipeFacts(equipment = listOf(Fact(Equipment("microwave oven", Requirement.REQUIRED))))
        assertTrue(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.MICROWAVE, facts, null))
        assertFalse(RecipeFilterRules.equipmentMatches(RecipeEquipmentFilter.OVEN, facts, null))
        assertTrue(RecipeFilterRules.onlyOwnedEquipment(facts, setOf("Microwave")))
        assertFalse(RecipeFilterRules.onlyOwnedEquipment(facts, setOf("Oven")))
    }

    @Test fun unknownEquipmentIsExcludedFromOwnedEquipmentVerification() {
        val unknown = RecipeFacts(equipment = listOf(Fact(Equipment("appliance", Requirement.UNKNOWN))))
        assertFalse(RecipeFilterRules.onlyOwnedEquipment(unknown, setOf("oven")))
    }

    @Test fun preferredApplianceRanksExactRequiredMethodAhead() {
        val facts = RecipeFacts(equipment = listOf(
            Fact(Equipment("air-fryer", Requirement.REQUIRED), Provenance.EXTRACTED),
        ))
        assertTrue(RecipeFilterRules.preferredApplianceRank(facts, "Air fryer") <
            RecipeFilterRules.preferredApplianceRank(RecipeFacts(), "Air fryer"))
    }

    @Test fun unknownAndEstimatedDurationsNeedExplicitEstimateChoice() {
        val unknown = RecipeFacts()
        val estimate = RecipeFacts(total = Fact(Minutes(12.0), Provenance.ESTIMATED, "heuristic"))
        assertFalse(RecipeFilterRules.durationWithin(unknown, 15.0))
        assertFalse(RecipeFilterRules.durationWithin(estimate, 15.0))
        assertTrue(RecipeFilterRules.durationWithin(estimate, 15.0, includeEstimates = true))
        assertTrue(RecipeFilterRules.durationSortKey(unknown).isInfinite())
        assertTrue(RecipeFilterRules.durationSortKey(estimate).isInfinite())
        assertTrue(RecipeFilterRules.durationSortKey(estimate, includeEstimates = true) == 12.0)
    }
}

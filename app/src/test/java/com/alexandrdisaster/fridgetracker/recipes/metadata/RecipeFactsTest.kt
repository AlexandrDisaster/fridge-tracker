package com.alexandrdisaster.fridgetracker.recipes.metadata

import com.alexandrdisaster.fridgetracker.recipes.Recipe
import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeFactsTest {
    private fun recipe(text: String?) = Recipe("1", "Dish", emptyList(), text)

    @Test fun unknownWithoutInstructions() {
        assertEquals(RecipeFacts(), recipeFacts(recipe(null)))
    }

    @Test fun durationsRemainSeparate() {
        val facts = recipeFacts(recipe("Soak 1–2 hours; bake 15 to 20 min."))
        assertEquals(listOf(Minutes(60.0, 120.0), Minutes(15.0, 20.0)), facts.stages.map { it.value })
        assertEquals("1–2 hours", facts.stages.first().evidence)
        assertEquals(Provenance.UNKNOWN, facts.total.provenance)
        assertEquals(null, facts.total.value)
    }

    @Test fun distinguishesApplianceStagesAndInternalEndpoint() {
        val facts = recipeFacts(recipe("Preheat oven to 180°C fan. Bake at 200 C conventional until internal temperature reaches 165°F."))
        assertEquals(listOf(Temperature(180, 'C', Target.APPLIANCE, OvenMode.FAN),
            Temperature(200, 'C', Target.APPLIANCE, OvenMode.CONVENTIONAL),
            Temperature(165, 'F', Target.FOOD_INTERNAL, null)), facts.temperatures.map { it.value })
    }

    @Test fun multipleAppliancesKeepEvidenceAndRole() {
        val facts = recipeFacts(recipe("Heat the oven. Optionally use a blender. A microwave is mentioned."))
        assertEquals(listOf(Requirement.REQUIRED, Requirement.OPTIONAL, Requirement.UNKNOWN),
            facts.equipment.map { it.value?.requirement })
        assertEquals("Optionally use a blender", facts.equipment[1].evidence)
    }

    @Test fun multipleRequiredAppliancesRemainDistinct() {
        val facts = recipeFacts(recipe("Preheat the air fryer. Heat the microwave."))
        assertEquals(listOf("air fryer", "microwave"), facts.equipment.map { it.value?.name })
        assertEquals(listOf(Requirement.REQUIRED, Requirement.REQUIRED), facts.equipment.map { it.value?.requirement })
    }

    @Test fun explicitOverridesDoNotEraseStages() {
        val total = Fact(Minutes(25.0), Provenance.USER_ENTERED, "25 min")
        val facts = recipeFacts(recipe("Bake 20 min.")) { copy(total = total) }
        assertEquals(total, facts.total)
        assertEquals(Provenance.EXTRACTED, facts.stages.single().provenance)
    }
}

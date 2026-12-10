package com.alexandrdisaster.fridgetracker.recipes.metadata

import com.alexandrdisaster.fridgetracker.recipes.Recipe
import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeFactsTest {
    private fun recipe(text: String?) = Recipe("1", "Dish", emptyList(), text)

    @Test fun mixedActionsUseTheNearestPrecedingAction() {
        val facts = recipeFacts(recipe("Rest for 5 minutes, then bake for 20 minutes, then chop for 2 minutes."))
        assertEquals(Minutes(5.0), facts.rest.value)
        assertEquals(Minutes(20.0), facts.cook.value)
        assertEquals(Minutes(2.0), facts.prep.value)
        assertEquals(null, facts.total.value)
        val reverse = recipeFacts(recipe("Bake for 20 minutes, then let it stand for 5 minutes."))
        assertEquals(Minutes(20.0), reverse.cook.value)
        assertEquals(Minutes(5.0), reverse.rest.value)
        assertEquals(null, reverse.total.value)
    }

    @Test fun explicitEquipmentAfterThenIsRequiredButConditionalUseIsNot() {
        val facts = recipeFacts(recipe("Rest for 5 minutes, then bake in the oven at 180 C for 20 minutes."))
        assertEquals(Requirement.REQUIRED, facts.equipment.single().value?.requirement)
        assertEquals(Minutes(5.0), facts.rest.value)
        assertEquals(Minutes(20.0), facts.cook.value)
        for (text in listOf("Rest, then do not use an oven.", "Rest, then if needed use an oven.")) {
            assertEquals(Requirement.UNKNOWN, recipeFacts(recipe(text)).equipment.single().value?.requirement)
        }
        assertEquals(Requirement.OPTIONAL,
            recipeFacts(recipe("Rest, then optionally use an oven.")).equipment.single().value?.requirement)
        assertEquals(Requirement.UNKNOWN,
            recipeFacts(recipe("An oven is mentioned, then bake for 20 minutes.")).equipment.single().value?.requirement)
    }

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

    @Test fun clearActionsClassifyStageTimesWithoutInventingTotal() {
        val baked = recipeFacts(recipe("Bake for 25 minutes."))
        assertEquals(Minutes(25.0), baked.cook.value)
        assertEquals(Provenance.EXTRACTED, baked.cook.provenance)
        assertEquals("Bake for 25 minutes", baked.cook.evidence)
        assertEquals(null, baked.total.value)

        val prepared = recipeFacts(recipe("Chop for 10 minutes."))
        assertEquals(Minutes(10.0), prepared.prep.value)
        val rested = recipeFacts(recipe("Let rest for 1 hour 20 minutes."))
        assertEquals(Minutes(80.0), rested.rest.value)
    }

    @Test fun multipleCookingStepsAreNotSummedAndDuplicateLabelsAreDeduplicatedOnlyWhenEqual() {
        val parallel = recipeFacts(recipe("Bake for 25 minutes. Meanwhile bake for 25 minutes."))
        assertEquals(null, parallel.cook.value)
        assertEquals(null, parallel.total.value)
        assertEquals(2, parallel.stages.size)

        val duplicate = recipeFacts(recipe("Cook: 25 minutes; Cook: 25 min."))
        assertEquals(Minutes(25.0), duplicate.cook.value)
        val conflicting = recipeFacts(recipe("Cook: 25 minutes; Cook: 30 min."))
        assertEquals(null, conflicting.cook.value)
    }

    @Test fun repeatedEquivalentDurationInOneStepIsShownOnce() {
        val facts = recipeFacts(recipe("Bake for 120–120 min (2 hours)."))
        assertEquals(Minutes(120.0), facts.cook.value)
        assertEquals(1, facts.steps.single().durations.size)
        assertEquals(null, facts.total.value)
    }

    @Test fun alternativeFanTemperaturesDoNotMakeTheOvenOptional() {
        val facts = recipeFacts(recipe("Preheat oven to 180 C or 160 C fan."))
        assertEquals(listOf("oven"), facts.equipment.mapNotNull { it.value?.name })
        assertEquals(Requirement.REQUIRED, facts.equipment.single().value?.requirement)
        assertEquals(listOf(null, OvenMode.FAN), facts.temperatures.map { it.value?.mode })
        val applianceAlternatives = recipeFacts(recipe("Use an air fryer or an oven."))
        assertEquals(listOf(Requirement.UNKNOWN, Requirement.UNKNOWN),
            applianceAlternatives.equipment.mapNotNull { it.value?.requirement })
    }

    @Test fun explicitOverridesDoNotEraseStages() {
        val total = Fact(Minutes(25.0), Provenance.USER_ENTERED, "25 min")
        val facts = recipeFacts(recipe("Bake 20 min.")) { copy(total = total) }
        assertEquals(total, facts.total)
        assertEquals(Provenance.EXTRACTED, facts.stages.single().provenance)
    }
    @Test fun explicitTimingKeepsTotalSeparate() {
        val facts = recipeFacts(recipe("Prep: 10 minutes; Cook: 20–25 mins; Rest: half an hour; Total time: 1 hour 20 minutes."))
        assertEquals(Minutes(10.0), facts.prep.value)
        assertEquals(Minutes(20.0, 25.0), facts.cook.value)
        assertEquals(Minutes(30.0), facts.rest.value)
        assertEquals(Minutes(80.0), facts.total.value)
        assertEquals("Total time: 1 hour 20 minutes", facts.total.evidence)
        assertEquals(3, facts.stages.size)
    }

    @Test fun parallelStepsAreNotSummed() {
        val facts = recipeFacts(recipe("Marinate for 1 hour 20 minutes. Meanwhile simmer 1.5 hours."))
        assertEquals(Minutes(80.0), facts.rest.value)
        assertEquals(listOf(Minutes(80.0), Minutes(90.0)), facts.stages.map { it.value })
        assertEquals(null, facts.total.value)
    }

    @Test fun settingsStayWithTheirStep() {
        val facts = recipeFacts(recipe("Heat pan over medium-high heat. Preheat oven to 180 C fan. Microwave at 800 W. Air-fryer at 200°F."))
        assertEquals(listOf("pan", "oven", "microwave", "air-fryer"), facts.equipment.map { it.value?.name })
        assertEquals(listOf("medium-high heat", "Preheat", "800 W"), facts.steps.flatMap { it.settings }.map { it.value?.text })
        assertEquals(Target.APPLIANCE, facts.steps.last().temperatures.single().value?.target)
    }
}

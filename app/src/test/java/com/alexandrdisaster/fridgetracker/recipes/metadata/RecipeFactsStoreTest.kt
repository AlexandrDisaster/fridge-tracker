package com.alexandrdisaster.fridgetracker.recipes.metadata

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecipeFactsStoreTest {
    private val folder = TemporaryFolder().apply { create() }

    @Test fun legacyFilesWithoutRestLoadWithoutLosingExistingOverrides() {
        val id = "legacy"
        val filename = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(id.toByteArray()) + ".facts"
        File(folder.root, filename).writeText("prep.low=12\nprep.high=12\ntiming.override=true\n")
        val restored = RecipeFactsStore(folder.root).load(id)!!
        assertEquals(Minutes(12.0), restored.prep.value)
        assertEquals(null, restored.rest.value)
        assertEquals(emptyList<InstructionStep>(), restored.steps)
    }

    @Test fun equipmentAndUserTimesPersistByRecipeId() {
        val store = RecipeFactsStore(folder.root)
        val facts = RecipeFacts(
            prep = Fact(Minutes(10.0), Provenance.USER_ENTERED, "user"),
            rest = Fact(Minutes(20.0), Provenance.USER_ENTERED, "my rest"),
            equipment = listOf(Fact(Equipment("air fryer", Requirement.REQUIRED), Provenance.USER_ENTERED, "corrected")),
            timingOverride = true,
            equipmentOverride = true,
        )
        store.save("personal:one", facts)
        val restored = RecipeFactsStore(folder.root).load("personal:one")!!
        assertEquals(facts.prep.value, restored.prep.value)
        assertEquals(Provenance.USER_ENTERED, restored.prep.provenance)
        assertEquals(facts.rest, restored.rest)
        assertEquals(facts.equipment.single().value, restored.equipment.single().value)
        assertEquals("corrected", restored.equipment.single().evidence)
        assertEquals(true, restored.timingOverride)
        assertEquals(true, restored.equipmentOverride)

        val emptyOverride = RecipeFacts(equipmentOverride = true, timingOverride = true)
        store.save("personal:empty", emptyOverride)
        assertEquals(emptyOverride, RecipeFactsStore(folder.root).load("personal:empty"))
    }

    @Test fun userOverridesSurviveFreshExtractionWithoutFreezingExtractedFields() {
        val edited = RecipeFacts(
            prep = Fact(Minutes(15.0), Provenance.USER_ENTERED, "corrected prep"),
            total = Fact(null, Provenance.USER_ENTERED),
            timingOverride = true,
            equipment = listOf(Fact(Equipment("air fryer", Requirement.REQUIRED), Provenance.USER_ENTERED)),
            equipmentOverride = true,
        )
        val store = RecipeFactsStore(folder.root)
        store.save("mealdb:1", edited)
        val fresh = RecipeFacts(
            prep = Fact(Minutes(10.0), Provenance.EXTRACTED, "Prep: 10 min"),
            cook = Fact(Minutes(20.0), Provenance.EXTRACTED, "Cook: 20 min"),
            equipment = listOf(Fact(Equipment("oven", Requirement.REQUIRED), Provenance.EXTRACTED)),
        )

        val merged = mergeRecipeFacts(fresh, RecipeFactsStore(folder.root).load("mealdb:1"))
        assertEquals(edited.prep.value, merged.prep.value)
        assertEquals(Provenance.USER_ENTERED, merged.prep.provenance)
        assertEquals(null, merged.total.value)
        assertEquals(null, merged.cook.value) // timingOverride is an explicit whole-section correction
        assertEquals("air fryer", merged.equipment.single().value?.name)
    }
}

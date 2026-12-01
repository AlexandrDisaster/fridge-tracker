package com.alexandrdisaster.fridgetracker.recipes.metadata

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecipeFactsStoreTest {
    private val folder = TemporaryFolder().apply { create() }

    @Test fun equipmentAndUserTimesPersistByRecipeId() {
        val store = RecipeFactsStore(folder.root)
        val facts = RecipeFacts(
            prep = Fact(Minutes(10.0), Provenance.USER_ENTERED, "user"),
            equipment = listOf(Fact(Equipment("air fryer", Requirement.REQUIRED), Provenance.USER_ENTERED, "corrected")),
            timingOverride = true,
            equipmentOverride = true,
        )
        store.save("personal:one", facts)
        val restored = RecipeFactsStore(folder.root).load("personal:one")!!
        assertEquals(facts.prep.value, restored.prep.value)
        assertEquals(Provenance.USER_ENTERED, restored.prep.provenance)
        assertEquals(facts.equipment.single().value, restored.equipment.single().value)
        assertEquals("corrected", restored.equipment.single().evidence)
        assertEquals(true, restored.timingOverride)
        assertEquals(true, restored.equipmentOverride)

        val emptyOverride = RecipeFacts(equipmentOverride = true, timingOverride = true)
        store.save("personal:empty", emptyOverride)
        assertEquals(emptyOverride, RecipeFactsStore(folder.root).load("personal:empty"))
    }
}

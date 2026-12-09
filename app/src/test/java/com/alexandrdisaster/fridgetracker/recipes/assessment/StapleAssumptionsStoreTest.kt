package com.alexandrdisaster.fridgetracker.recipes.assessment

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StapleAssumptionsStoreTest {
    private val folder = TemporaryFolder().apply { create() }

    @Test fun enabledDefaultsPersistAndCanBeDisabledIndividually() {
        val file = File(folder.root, "staples.properties")
        val store = StapleAssumptionsStore(file)
        assertEquals(StapleAssumptionsStore.DEFAULT, store.load())
        val changed = StapleAssumptionsStore.DEFAULT - "salt"
        store.save(changed)
        assertEquals(changed, StapleAssumptionsStore(file).load())
    }
}

package com.alexandrdisaster.fridgetracker.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProductRestockThresholdTest {
    private val folder = TemporaryFolder().apply { create() }

    @Test fun userRulePersistsAndCanDisableSuggestedCheddarPolicy() {
        val file = File(folder.root, "thresholds.properties")
        val store = ProductRestockThresholdStore(file)
        store.save("CHEDDAR", ProductRestockThreshold(100.0, "g"))
        assertEquals(100.0, ProductRestockThresholdStore.effective(
            ProductRestockThresholdStore.SUGGESTED, store.list(), store.disabled()
        )["cheddar"]!!.amount, 0.0)

        store.save("cheddar", null)
        assertTrue(ProductRestockThresholdStore.effective(
            ProductRestockThresholdStore.SUGGESTED,
            ProductRestockThresholdStore(file).list(),
            ProductRestockThresholdStore(file).disabled(),
        ).isEmpty())
    }
}

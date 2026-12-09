package com.alexandrdisaster.fridgetracker.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingItemTest {
    @Test
    fun checkedItemIsPendingTransferAndUncheckedItemIsNot() {
        val checked = ShoppingItem("checked", "qaflour", 1.0, "kg", isChecked = true)
        val unchecked = checked.copy(id = "unchecked", isChecked = false)

        assertTrue(checked.isPendingTransfer)
        assertFalse(unchecked.isPendingTransfer)
    }
}

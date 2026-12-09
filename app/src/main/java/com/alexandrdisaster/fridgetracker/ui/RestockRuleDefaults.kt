package com.alexandrdisaster.fridgetracker.ui

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.ProductRestockThresholdStore

internal fun restockRuleDefaultUnit(
    productName: String,
    groceries: List<GroceryItem>,
    savedUnit: String?,
): String {
    if (savedUnit != null) return savedUnit
    val key = ProductRestockThresholdStore.normalize(productName)
    return groceries.firstOrNull { ProductRestockThresholdStore.normalize(it.name) == key }?.unit ?: "pcs"
}

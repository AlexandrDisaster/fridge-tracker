package com.alexandrdisaster.fridgetracker.core

import java.time.LocalDate

data class ShoppingSuggestion(
    val groceryId: String,
    val name: String,
    val suggestedAmount: Double,
    val unit: String,
    val reason: String,
)

object ShoppingSuggestionEngine {
    private data class RankedSuggestion(
        val priority: Int,
        val inputOrder: Int,
        val suggestion: ShoppingSuggestion,
    )

    fun generate(
        groceries: List<GroceryItem>,
        shoppingItems: List<ShoppingItem>,
        today: LocalDate,
        expiryWindowDays: Long = 3,
        thresholds: Map<String, ProductRestockThreshold> = ProductRestockThresholdStore.SUGGESTED,
    ): List<ShoppingSuggestion> {
        require(expiryWindowDays >= 0) { "Expiry window cannot be negative." }

        val existingNames = shoppingItems.mapTo(mutableSetOf()) { normalizeName(it.name) }
        val lastSuggestedDay = today.plusDays(expiryWindowDays)
        val freshByProduct = groceries.filter { !it.expiryDate.isBefore(today) }
            .groupBy { normalizeName(it.name) }

        return groceries.mapIndexedNotNull { index, grocery ->
            val normalizedName = normalizeName(grocery.name)
            if (normalizedName.isEmpty() || normalizedName in existingNames) return@mapIndexedNotNull null
            if (grocery.expiryDate.isBefore(today)) return@mapIndexedNotNull null

            val expiresSoon = !grocery.expiryDate.isAfter(lastSuggestedDay)
            val threshold = thresholds[ProductRestockThresholdStore.normalize(grocery.name)]
            val groupedAmount = threshold?.let { aggregateToUnit(freshByProduct[normalizedName].orEmpty(), it.unit) }
            val lowAmount = threshold != null && groupedAmount != null && groupedAmount <= threshold.amount
            if (!expiresSoon && !lowAmount) return@mapIndexedNotNull null

            val reasons = buildList {
                if (lowAmount) add("Low remaining amount")
                if (expiresSoon) add("Expires soon (${grocery.expiryDate})")
            }
            val suggestion = ShoppingSuggestion(
                groceryId = grocery.id,
                name = grocery.name,
                suggestedAmount = grocery.amount,
                unit = grocery.unit,
                reason = reasons.joinToString(" and "),
            )
            RankedSuggestion(
                priority = if (expiresSoon) 0 else 1,
                inputOrder = index,
                suggestion = suggestion,
            )
        }.sortedWith(compareBy<RankedSuggestion> { it.priority }.thenBy { it.inputOrder })
            .map(RankedSuggestion::suggestion)
            .distinctBy { normalizeName(it.name) }
    }

    private fun aggregateToUnit(items: List<GroceryItem>, targetUnit: String): Double? {
        if (items.isEmpty() || items.any { !it.amount.isFinite() || it.amount <= 0 }) return null
        val target = normalizeQuantity(1.0, targetUnit)
        if (target != null) {
            val quantities = items.map { normalizeQuantity(it.amount, it.unit) ?: return null }
            if (quantities.any { it.first != target.first }) return null
            return quantities.sumOf { it.second } / target.second
        }
        if (items.any { normalizeUnitName(it.unit) != normalizeUnitName(targetUnit) }) return null
        return items.sumOf { it.amount }
    }

    private fun normalizeQuantity(amount: Double, rawUnit: String): Pair<String, Double>? {
        val unit = rawUnit.trim().lowercase()
        val pair = when (unit) {
            "g", "gram", "grams" -> "g" to amount
            "kg", "kilogram", "kilograms" -> "g" to amount * 1000
            "ml", "milliliter", "milliliters" -> "ml" to amount
            "l", "liter", "liters", "litre", "litres" -> "ml" to amount * 1000
            "pc", "pcs", "piece", "pieces" -> "pcs" to amount
            else -> return null
        }
        return pair.takeIf { it.second.isFinite() && it.second > 0 }
    }

    private fun normalizeUnitName(unit: String): String = unit.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun normalizeName(name: String): String =
        name.trim().lowercase().replace(Regex("\\s+"), "")
}

package com.alexandrdisaster.fridgetracker.ui

import com.alexandrdisaster.fridgetracker.core.IngredientNameMapping
import com.alexandrdisaster.fridgetracker.core.IngredientResolver
import com.alexandrdisaster.fridgetracker.core.ShoppingItem

internal enum class ShoppingCoverageStatus { NONE, PARTIAL, COVERED, INCOMPATIBLE }

internal data class RecipeShoppingCoverage(
    val status: ShoppingCoverageStatus,
    val listedAmount: Double = 0.0,
    val pendingTransfer: Boolean = false,
)

/** Only unchecked, compatible entries can cover an ingredient shortfall. */
internal fun recipeShoppingCoverage(
    shortfall: Double?,
    name: String,
    unit: String?,
    shopping: List<ShoppingItem>,
    mappings: List<IngredientNameMapping> = emptyList(),
): RecipeShoppingCoverage {
    if (shortfall == null || shortfall <= 0.0 || unit == null)
        return RecipeShoppingCoverage(ShoppingCoverageStatus.NONE)
    val matching = shopping.filter { IngredientResolver.resolve(name, it.name, mappings).satisfiesRequirement }
    val pending = matching.any(ShoppingItem::isPendingTransfer)
    val active = matching.filterNot(ShoppingItem::isPendingTransfer)
    if (active.isEmpty()) return RecipeShoppingCoverage(ShoppingCoverageStatus.NONE, pendingTransfer = pending)
    val amount = shoppingAmount(active, unit)
        ?: return RecipeShoppingCoverage(ShoppingCoverageStatus.INCOMPATIBLE, pendingTransfer = pending)
    return RecipeShoppingCoverage(
        if (amount >= shortfall) ShoppingCoverageStatus.COVERED else ShoppingCoverageStatus.PARTIAL,
        amount, pending,
    )
}

private fun shoppingAmount(items: List<ShoppingItem>, unit: String): Double? {
    fun canonical(amount: Double, raw: String): Pair<String, Double>? = when (raw.trim().lowercase()) {
        "g", "gram", "grams" -> "mass" to amount
        "kg", "kilogram", "kilograms" -> "mass" to amount * 1000
        "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "volume" to amount
        "l", "liter", "liters", "litre", "litres" -> "volume" to amount * 1000
        "pc", "pcs", "piece", "pieces" -> "count" to amount
        else -> null
    }
    val target = canonical(1.0, unit) ?: return null
    val amounts = items.map { canonical(it.amount, it.unit) ?: return null }
    if (amounts.any { it.first != target.first }) return null
    return amounts.sumOf { it.second } / target.second
}

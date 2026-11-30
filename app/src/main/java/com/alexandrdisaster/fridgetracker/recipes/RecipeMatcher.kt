package com.alexandrdisaster.fridgetracker.recipes

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.ShoppingEntry
import com.alexandrdisaster.fridgetracker.core.ShoppingItem
import java.time.LocalDate
import java.util.Locale

enum class IngredientStatus { PRESENT, MISSING, UNCERTAIN }

data class IngredientMatch(
    val ingredient: RecipeIngredient,
    val status: IngredientStatus,
    val shortfall: ShoppingEntry? = null,
    val usesNearExpiry: Boolean = false,
)

data class RecipeMatch(val recipe: Recipe, val ingredients: List<IngredientMatch>) {
    val presentCount get() = ingredients.count { it.status == IngredientStatus.PRESENT }
    val missingCount get() = ingredients.count { it.status == IngredientStatus.MISSING }
    val nearExpiryCount get() = ingredients.count { it.usesNearExpiry }
    val coverage get() = if (ingredients.isEmpty()) 0.0 else presentCount.toDouble() / ingredients.size
}

object RecipeMatcher {
    private val whitespace = Regex("\\s+")
    private fun normalize(s: String) = s.trim().lowercase(Locale.ROOT).replace(whitespace, " ")
    private val aliases = mapOf(
        "eggs" to "egg", "tomatoes" to "tomato", "potatoes" to "potato",
        "onions" to "onion", "carrots" to "carrot", "apples" to "apple",
        "courgette" to "zucchini", "yoghurt" to "yogurt", "aubergine" to "eggplant",
    )
    private fun key(s: String) = normalize(s).let { aliases[it] ?: it }

    private data class Quantity(val amount: Double, val unit: String)
    private fun quantity(amount: Double, unit: String): Quantity? = when (normalize(unit)) {
        "g", "gram", "grams" -> Quantity(amount, "g")
        "kg", "kilogram", "kilograms" -> Quantity(amount * 1000, "g")
        "ml", "milliliter", "milliliters" -> Quantity(amount, "ml")
        "l", "litre", "litres", "liter", "liters" -> Quantity(amount * 1000, "ml")
        "pcs", "pc", "piece", "pieces" -> Quantity(amount, "pcs")
        else -> null
    }?.takeIf { it.amount.isFinite() && it.amount > 0 }

    private val measurePattern = Regex("""(\d+(?:\.\d+)?(?:/\d+)?)\s*([a-z]*)""")
    private fun parse(raw: String?): Quantity? {
        val groups = measurePattern.matchEntire(normalize(raw.orEmpty()))?.groupValues ?: return null
        val parts = groups[1].split('/')
        val amount = parts[0].toDoubleOrNull() ?: return null
        val divisor = if (parts.size == 1) 1.0 else parts[1].toDoubleOrNull() ?: return null
        return quantity(amount / divisor, groups[2].ifEmpty { "pcs" })
    }

    private data class Lot(val unit: String?, var remaining: Double, val nearExpiry: Boolean)

    fun match(recipe: Recipe, pantry: List<GroceryItem>, today: LocalDate = LocalDate.now()): RecipeMatch {
        val cutoff = today.plusDays(3)
        val stock = pantry.filter { !it.expiryDate.isBefore(today) && it.amount.isFinite() && it.amount > 0 }
            .sortedBy { it.expiryDate }.groupBy({ key(it.name) }) {
                val qty = quantity(it.amount, it.unit)
                Lot(qty?.unit, qty?.amount ?: it.amount, !it.expiryDate.isAfter(cutoff))
            }
        return RecipeMatch(recipe, recipe.ingredients.map { ingredient ->
            val lots = stock[key(ingredient.name)].orEmpty().filter { it.remaining > 0 }
            val need = parse(ingredient.measure)
            if (ingredient.name.isBlank()) return@map IngredientMatch(ingredient, IngredientStatus.UNCERTAIN)
            if (need == null) {
                return@map IngredientMatch(ingredient,
                    if (lots.isEmpty()) IngredientStatus.MISSING else IngredientStatus.UNCERTAIN)
            }
            var left = need.amount
            var near = false
            for (lot in lots.filter { it.unit == need.unit }) {
                val used = minOf(left, lot.remaining)
                near = near || (used > 0 && lot.nearExpiry)
                lot.remaining -= used
                left -= used
            }
            when {
                left <= Math.ulp(need.amount) * 2 && left < need.amount ->
                    IngredientMatch(ingredient, IngredientStatus.PRESENT, usesNearExpiry = near)
                lots.any { it.unit != need.unit } -> IngredientMatch(ingredient, IngredientStatus.UNCERTAIN)
                else -> IngredientMatch(ingredient, IngredientStatus.MISSING,
                    ShoppingEntry(ingredient.name, left, need.unit), near)
            }
        })
    }

    fun rank(recipes: List<Recipe>, pantry: List<GroceryItem>, today: LocalDate = LocalDate.now()) =
        recipes.map { match(it, pantry, today) }.sortedWith(
            compareByDescending<RecipeMatch> { it.coverage }.thenBy { it.missingCount }
                .thenByDescending { it.nearExpiryCount }.thenBy { normalize(it.recipe.name) }.thenBy { it.recipe.id })

    /** Unknown measures are one recipe requirement, never an invented weight or piece count. */
    fun shoppingAdditions(match: RecipeMatch, existing: List<ShoppingItem>): List<ShoppingEntry> {
        val queued = existing.filterNot { it.isChecked }.map { key(it.name) }.toSet()
        return match.ingredients.filter { it.status == IngredientStatus.MISSING && key(it.ingredient.name) !in queued }
            .groupBy { key(it.ingredient.name) }.values.map { lines ->
                val first = lines.first()
                val unit = first.shortfall?.unit
                if (unit != null && lines.all { it.shortfall?.unit == unit }) {
                    ShoppingEntry(first.ingredient.name, lines.sumOf { it.shortfall!!.amount }, unit)
                } else ShoppingEntry(first.ingredient.name, 1.0, "recipe requirement")
            }
    }
}

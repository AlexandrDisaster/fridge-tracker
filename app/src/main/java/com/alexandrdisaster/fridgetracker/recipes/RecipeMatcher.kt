package com.alexandrdisaster.fridgetracker.recipes

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.ShoppingEntry
import com.alexandrdisaster.fridgetracker.core.ShoppingItem
import com.alexandrdisaster.fridgetracker.recipes.assessment.IngredientQuantityStatus
import com.alexandrdisaster.fridgetracker.recipes.assessment.PantryRecipeAssessment
import com.alexandrdisaster.fridgetracker.recipes.assessment.StapleAssumptions
import java.time.LocalDate
import java.util.Locale

enum class IngredientStatus { PRESENT, MISSING, UNCERTAIN }

data class IngredientMatch(
    val ingredient: RecipeIngredient,
    val status: IngredientStatus,
    val shortfall: ShoppingEntry? = null,
    val usesNearExpiry: Boolean = false,
    val expiringUseFraction: Double = 0.0,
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

    fun match(
        recipe: Recipe,
        pantry: List<GroceryItem>,
        today: LocalDate = LocalDate.now(),
        staples: StapleAssumptions = StapleAssumptions(),
        horizonDays: Long = 3,
    ): RecipeMatch {
        val remainingPantry = pantry.toMutableList()
        val matches = recipe.ingredients.map { ingredient ->
        if (ingredient.name.isBlank()) return@map IngredientMatch(ingredient, IngredientStatus.UNCERTAIN)
        val assessment = PantryRecipeAssessment.assess(ingredient, remainingPantry, today, staples, horizonDays)
        val status = when (assessment.status) {
            IngredientQuantityStatus.SUFFICIENT, IngredientQuantityStatus.ASSUMED_STAPLE -> IngredientStatus.PRESENT
            IngredientQuantityStatus.MISSING, IngredientQuantityStatus.SHORT -> IngredientStatus.MISSING
            IngredientQuantityStatus.UNCERTAIN -> IngredientStatus.UNCERTAIN
        }
        val shortfall = assessment.shortfall?.takeIf { it > 0.0 }?.let { amount ->
            assessment.unit?.let { ShoppingEntry(ingredient.name, amount, it) }
        }
        val expiringFraction = if (assessment.requiredAmount != null && assessment.requiredAmount > 0)
            (assessment.expiringAmountUsed / assessment.requiredAmount).coerceIn(0.0, 1.0) else 0.0
        if (status == IngredientStatus.PRESENT || status == IngredientStatus.MISSING) {
            assessment.requiredAmount?.let { amount -> assessment.unit?.let { unit ->
                consume(ingredient.name, amount, unit, remainingPantry, today)
            } }
        }
        IngredientMatch(ingredient, status, shortfall, status == IngredientStatus.PRESENT && expiringFraction > 0.0, expiringFraction)
        }
        return RecipeMatch(recipe, matches)
    }

    private fun consume(name: String, amount: Double, unit: String, pantry: MutableList<GroceryItem>, today: LocalDate) {
        val target = canonicalUnit(unit) ?: return
        var left = amount
        val indices = pantry.indices.sortedBy { pantry[it].expiryDate }
        for (index in indices) {
            val batch = pantry[index]
            if (key(batch.name) != key(name) || batch.expiryDate.isBefore(today) || batch.amount <= 0) continue
            val source = canonicalUnit(batch.unit) ?: continue
            if (source.first != target.first) continue
            val available = batch.amount * source.second
            val used = minOf(left, available)
            if (used <= 0) continue
            pantry[index] = batch.copy(amount = ((available - used).coerceAtLeast(0.0) / source.second))
            left -= used
            if (left <= 0) break
        }
    }

    private fun canonicalUnit(raw: String): Pair<String, Double>? = when (normalize(raw)) {
        "g", "gram", "grams" -> "mass" to 1.0
        "kg", "kilogram", "kilograms" -> "mass" to 1000.0
        "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "volume" to 1.0
        "l", "litre", "litres", "liter", "liters" -> "volume" to 1000.0
        "pcs", "pc", "piece", "pieces" -> "count" to 1.0
        else -> null
    }

    fun rank(
        recipes: List<Recipe>,
        pantry: List<GroceryItem>,
        today: LocalDate = LocalDate.now(),
        staples: StapleAssumptions = StapleAssumptions(),
        horizonDays: Long = 3,
    ) = recipes.map { match(it, pantry, today, staples, horizonDays) }.sortedWith(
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

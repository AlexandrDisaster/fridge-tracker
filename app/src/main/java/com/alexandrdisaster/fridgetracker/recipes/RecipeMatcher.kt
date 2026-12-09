package com.alexandrdisaster.fridgetracker.recipes

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.IngredientNameMapping
import com.alexandrdisaster.fridgetracker.core.IngredientResolver
import com.alexandrdisaster.fridgetracker.core.RecipeIngredientApproval
import com.alexandrdisaster.fridgetracker.core.ShoppingEntry
import com.alexandrdisaster.fridgetracker.recipes.assessment.PantryAssessment
import com.alexandrdisaster.fridgetracker.core.ShoppingItem
import com.alexandrdisaster.fridgetracker.recipes.assessment.IngredientQuantityStatus
import com.alexandrdisaster.fridgetracker.recipes.assessment.PantryRecipeAssessment
import com.alexandrdisaster.fridgetracker.recipes.assessment.StapleAssumptions
import java.time.LocalDate

enum class IngredientStatus { PRESENT, MISSING, UNCERTAIN }

data class IngredientMatch(
    val ingredient: RecipeIngredient,
    val status: IngredientStatus,
    val shortfall: ShoppingEntry? = null,
    val usesNearExpiry: Boolean = false,
    val expiringUseFraction: Double = 0.0,
    val assessment: PantryAssessment? = null,
)

data class RecipeMatch(val recipe: Recipe, val ingredients: List<IngredientMatch>) {
    val presentCount get() = ingredients.count { it.status == IngredientStatus.PRESENT }
    val missingCount get() = ingredients.count { it.status == IngredientStatus.MISSING }
    val nearExpiryCount get() = ingredients.count { it.usesNearExpiry }
    val coverage get() = if (ingredients.isEmpty()) 0.0 else presentCount.toDouble() / ingredients.size
}

object RecipeMatcher {
    private fun normalize(s: String) = IngredientResolver.normalize(s)

    fun match(
        recipe: Recipe,
        pantry: List<GroceryItem>,
        today: LocalDate = LocalDate.now(),
        staples: StapleAssumptions = StapleAssumptions(),
        horizonDays: Long = 3,
        mappings: List<IngredientNameMapping> = emptyList(),
        recipeApprovals: List<RecipeIngredientApproval> = emptyList(),
    ): RecipeMatch {
        val remainingPantry = pantry.toMutableList()
        val matches = recipe.ingredients.map { ingredient ->
        if (ingredient.name.isBlank()) return@map IngredientMatch(ingredient, IngredientStatus.UNCERTAIN)
        val assessment = PantryRecipeAssessment.assess(ingredient, remainingPantry, today, staples, horizonDays,
            mappings, recipe.id, recipeApprovals)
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
                consume(recipe.id, ingredient.name, amount, unit, remainingPantry, today, mappings, recipeApprovals)
            } }
        }
        IngredientMatch(ingredient, status, shortfall, status == IngredientStatus.PRESENT && expiringFraction > 0.0,
            expiringFraction, assessment)
        }
        return RecipeMatch(recipe, matches)
    }

    private fun consume(recipeId: String, name: String, amount: Double, unit: String, pantry: MutableList<GroceryItem>, today: LocalDate,
        mappings: List<IngredientNameMapping>, approvals: List<RecipeIngredientApproval>) {
        val target = canonicalUnit(unit) ?: return
        var left = amount
        val indices = pantry.indices.sortedBy { pantry[it].expiryDate }
        for (index in indices) {
            val batch = pantry[index]
            val resolution = IngredientResolver.resolve(name, batch.name, mappings)
            val approved = approvals.any { it.applies(recipeId, name, batch.name, mappings) }
            if ((!resolution.satisfiesRequirement && !approved) || batch.expiryDate.isBefore(today) || batch.amount <= 0) continue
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
        mappings: List<IngredientNameMapping> = emptyList(),
        recipeApprovals: List<RecipeIngredientApproval> = emptyList(),
    ) = recipes.map { match(it, pantry, today, staples, horizonDays, mappings, recipeApprovals) }.sortedWith(
            compareByDescending<RecipeMatch> { it.coverage }.thenBy { it.missingCount }
                .thenByDescending { it.nearExpiryCount }.thenBy { normalize(it.recipe.name) }.thenBy { it.recipe.id })

    /** Unknown measures are one recipe requirement, never an invented weight or piece count. */
    fun shoppingAdditions(
        match: RecipeMatch,
        existing: List<ShoppingItem>,
        mappings: List<IngredientNameMapping> = emptyList(),
        recipeApprovals: List<RecipeIngredientApproval> = emptyList(),
    ): List<ShoppingEntry> {
        val queued = existing.filterNot { it.isChecked }
        return match.ingredients.filter { it.status == IngredientStatus.MISSING }
            .groupBy { IngredientResolver.normalize(it.ingredient.name, mappings) }.values.mapNotNull { lines ->
                val first = lines.first()
                val unit = first.shortfall?.unit?.takeIf { candidate ->
                    lines.all { it.shortfall?.unit?.equals(candidate, ignoreCase = true) == true }
                } ?: return@mapNotNull ShoppingEntry(first.ingredient.name, 1.0, "recipe requirement")
                val target = canonicalUnit(unit) ?: return@mapNotNull null
                val requiredBase = lines.sumOf { it.shortfall!!.amount * target.second }
                val sameName = queued.filter { item ->
                    val resolution = IngredientResolver.resolve(first.ingredient.name, item.name, mappings)
                    resolution.satisfiesRequirement || recipeApprovals.any { approval ->
                        approval.applies(match.recipe.id, first.ingredient.name, item.name, mappings)
                    }
                }
                val compatible = sameName.mapNotNull { item ->
                    canonicalUnit(item.unit)?.takeIf { it.first == target.first }?.let { item.amount * it.second }
                }
                if (sameName.isNotEmpty() && compatible.isEmpty()) return@mapNotNull null
                val remaining = (requiredBase - compatible.sum()).coerceAtLeast(0.0) / target.second
                if (remaining <= 1e-9) null else ShoppingEntry(first.ingredient.name, remaining, unit)
            }
    }
}

package com.alexandrdisaster.fridgetracker.recipes.assessment

import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.ProductRestockThreshold
import com.alexandrdisaster.fridgetracker.recipes.RecipeIngredient
import java.time.LocalDate
import java.util.Locale

enum class IngredientQuantityStatus { SUFFICIENT, SHORT, MISSING, UNCERTAIN, ASSUMED_STAPLE }
enum class ProductRestockStatus { LOW, ABOVE_THRESHOLD, NO_THRESHOLD }
enum class ExpiryStatus { EXPIRED, USE_SOON, NOT_SOON }

data class StapleAssumptions(
    val assumedAvailable: Set<String> = setOf("water", "salt", "ground black pepper"),
) {
    fun covers(ingredient: String): Boolean = exactKey(ingredient) in assumedAvailable.map(::exactKey).toSet()
}

data class PantryAssessment(
    val ingredient: RecipeIngredient,
    val status: IngredientQuantityStatus,
    val requiredAmount: Double? = null,
    val availableAmount: Double? = null,
    val shortfall: Double? = null,
    val unit: String? = null,
    val earliestExpiry: LocalDate? = null,
    val expiringAmountUsed: Double = 0.0,
)

data class ProductAssessment(
    val name: String,
    val amount: Double,
    val unit: String,
    val restockStatus: ProductRestockStatus,
    val expiryStatus: ExpiryStatus,
    val threshold: ProductRestockThreshold? = null,
)

/** Honest, conservative assessment over compatible units and unexpired matching batches. */
object PantryRecipeAssessment {
    private data class Quantity(val amount: Double, val unit: String)
    private val amountPattern = Regex(
        """^\s*(\d+\s+\d+\s*/\s*\d+|\d+(?:\.\d+)?|\d+\s*/\s*\d+)\s*([\p{L}]+)?(?:\s+.*)?$""",
        RegexOption.IGNORE_CASE,
    )

    fun assess(
        ingredient: RecipeIngredient,
        pantry: List<GroceryItem>,
        today: LocalDate = LocalDate.now(),
        staples: StapleAssumptions = StapleAssumptions(),
        horizonDays: Long = 3,
    ): PantryAssessment {
        require(horizonDays >= 0)
        val key = exactKey(ingredient.name)
        if (key.isEmpty()) return PantryAssessment(ingredient, IngredientQuantityStatus.UNCERTAIN)
        if (staples.covers(ingredient.name)) {
            return PantryAssessment(ingredient, IngredientQuantityStatus.ASSUMED_STAPLE)
        }
        val requested = parseIngredientMeasure(ingredient.measure)
        val batches = pantry.filter {
            !it.expiryDate.isBefore(today) && it.amount > 0 && exactKey(it.name) == key
        }
        if (requested == null) {
            return PantryAssessment(ingredient, if (batches.isEmpty()) IngredientQuantityStatus.MISSING
                else IngredientQuantityStatus.UNCERTAIN, earliestExpiry = batches.minOfOrNull { it.expiryDate })
        }
        if (batches.isEmpty()) return PantryAssessment(
            ingredient, IngredientQuantityStatus.MISSING, requested.amount, 0.0, requested.amount, requested.unit,
        )
        val converted = batches.mapNotNull { item ->
            normalize(item.amount, item.unit)?.takeIf { it.unit == requested.unit }?.let { item to it.amount }
        }.sortedBy { it.first.expiryDate }
        if (converted.isEmpty()) return PantryAssessment(ingredient, IngredientQuantityStatus.UNCERTAIN,
            requested.amount, unit = requested.unit, earliestExpiry = batches.minOfOrNull { it.expiryDate })
        val available = converted.sumOf { it.second }
        val shortfall = (requested.amount - available).coerceAtLeast(0.0)
        val sufficient = shortfall <= maxOf(1e-9, requested.amount * 1e-9)
        val hasIncompatibleQuantity = converted.size < batches.size
        var demandLeft = requested.amount
        var expiringAmountUsed = 0.0
        for ((batch, amount) in converted) {
            if (demandLeft <= 0.0) break
            val used = minOf(demandLeft, amount)
            if (!batch.expiryDate.isAfter(today.plusDays(horizonDays))) expiringAmountUsed += used
            demandLeft -= used
        }
        return PantryAssessment(
            ingredient,
            when {
                sufficient -> IngredientQuantityStatus.SUFFICIENT
                hasIncompatibleQuantity -> IngredientQuantityStatus.UNCERTAIN
                else -> IngredientQuantityStatus.SHORT
            },
            requested.amount, available, if (hasIncompatibleQuantity && !sufficient) null else shortfall, requested.unit,
            converted.minOfOrNull { it.first.expiryDate }, expiringAmountUsed,
        )
    }

    fun restockStatus(
        name: String,
        amount: Double,
        unit: String,
        thresholds: Map<String, ProductRestockThreshold>,
    ): ProductRestockStatus {
        if (!amount.isFinite() || amount <= 0 || unit.isBlank()) return ProductRestockStatus.NO_THRESHOLD
        val threshold = thresholds[exactKey(name)] ?: return ProductRestockStatus.NO_THRESHOLD
        val current = normalize(amount, unit)
        val limit = normalize(threshold.amount, threshold.unit)
        if (current != null && limit != null) {
            if (current.unit != limit.unit) return ProductRestockStatus.NO_THRESHOLD
            return if (current.amount <= limit.amount) ProductRestockStatus.LOW else ProductRestockStatus.ABOVE_THRESHOLD
        }
        if (unit.trim().equals(threshold.unit.trim(), ignoreCase = true)) {
            return if (amount <= threshold.amount) ProductRestockStatus.LOW else ProductRestockStatus.ABOVE_THRESHOLD
        }
        return ProductRestockStatus.NO_THRESHOLD
    }

    fun product(
        item: GroceryItem,
        thresholds: Map<String, ProductRestockThreshold>,
        today: LocalDate,
        horizonDays: Long = 3,
    ): ProductAssessment {
        val threshold = thresholds[exactKey(item.name)]
        val expiry = when {
            item.expiryDate.isBefore(today) -> ExpiryStatus.EXPIRED
            !item.expiryDate.isAfter(today.plusDays(horizonDays)) -> ExpiryStatus.USE_SOON
            else -> ExpiryStatus.NOT_SOON
        }
        return ProductAssessment(item.name, item.amount, item.unit,
            restockStatus(item.name, item.amount, item.unit, thresholds), expiry, threshold)
    }

    private fun parseIngredientMeasure(raw: String?): Quantity? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        if (s.contains("to taste", true) || s.contains("as needed", true) ||
            s.contains("pinch", true) || s.contains("some", true)) return null
        if (Regex("""^\s*(?:\d+(?:\.\d+)?|\d+\s*/\s*\d+)\s*(?:[-–]\s*\d+(?:\.\d+)?|\bto\b\s*\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE).containsMatchIn(s)) return null
        val match = amountPattern.matchEntire(s) ?: return null
        val amountText = match.groupValues[1].trim()
        val amount = if ('/' in amountText) {
            val mixed = amountText.split(Regex("\\s+"))
            val fraction = mixed.last().split('/')
            val top = fraction.getOrNull(0)?.toDoubleOrNull() ?: return null
            val bottom = fraction.getOrNull(1)?.toDoubleOrNull()?.takeIf { it != 0.0 } ?: return null
            val whole = if (mixed.size > 1) mixed.first().toDoubleOrNull() ?: return null else 0.0
            whole + top / bottom
        } else amountText.toDoubleOrNull() ?: return null
        val unitToken = match.groupValues[2]
        if (unitToken.isEmpty() && amountText.replace(Regex("\\s+"), "") != s.replace(Regex("\\s+"), "")) return null
        val unit = unitToken.ifEmpty { "pcs" }
        return normalize(amount, unit)
    }

    private fun normalize(amount: Double, rawUnit: String): Quantity? {
        if (!amount.isFinite() || amount <= 0) return null
        val unit = rawUnit.trim().lowercase(Locale.ROOT).removeSuffix(".")
        return when (unit) {
            "g", "gram", "grams" -> Quantity(amount, "g")
            "kg", "kilogram", "kilograms" -> Quantity(amount * 1000.0, "g")
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> Quantity(amount, "ml")
            "l", "liter", "liters", "litre", "litres" -> Quantity(amount * 1000.0, "ml")
            "pc", "pcs", "piece", "pieces" -> Quantity(amount, "pcs")
            else -> null
        }?.takeIf { it.amount.isFinite() }
    }
}

private val conservativeAliases = mapOf(
    "eggs" to "egg", "tomatoes" to "tomato", "potatoes" to "potato", "onions" to "onion",
    "carrots" to "carrot", "apples" to "apple", "courgette" to "zucchini",
    "yoghurt" to "yogurt", "aubergine" to "eggplant",
)
private fun exactKey(value: String): String {
    val normalized = value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    return conservativeAliases[normalized] ?: normalized
}

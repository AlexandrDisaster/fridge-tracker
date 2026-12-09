package com.alexandrdisaster.fridgetracker.core

import java.util.Locale

/** A user-confirmed synonym. The mapping is scoped to ingredient identity, not search-provider syntax. */
data class IngredientNameMapping(val alias: String, val canonical: String) {
    init { require(alias.isNotBlank() && canonical.isNotBlank()) }
}

enum class IngredientRelation { EXACT, EQUIVALENT, CATEGORY, SUBSTITUTE, UNKNOWN }

data class IngredientResolution(
    val relation: IngredientRelation,
    val requiredCanonical: String?,
    val candidateCanonical: String?,
    val confidence: Double,
    val satisfiesRequirement: Boolean,
    val requiresConfirmation: Boolean,
)

object IngredientResolver {
    private val preparationWords = setOf(
        "chopped", "finely", "roughly", "diced", "minced", "sliced", "grated",
        "shredded", "crushed", "mashed", "peeled", "deboned", "trimmed",
        "seeded", "deseeded", "cubed", "julienned",
    )
    private val pluralForms = mapOf(
        "onions" to "onion", "shallots" to "shallot", "scallions" to "scallion",
        "spring onions" to "spring onion", "green onions" to "green onion",
        "garlic cloves" to "garlic clove", "tomatoes" to "tomato",
        "potatoes" to "potato", "carrots" to "carrot", "apples" to "apple",
        "pears" to "pear", "bananas" to "banana", "eggs" to "egg",
        "peppers" to "pepper", "zucchinis" to "zucchini", "courgettes" to "courgette",
        "aubergines" to "aubergine", "eggplants" to "eggplant", "mushrooms" to "mushroom",
        "beans" to "bean", "peas" to "pea", "lentils" to "lentil",
        "chickpeas" to "chickpea", "strawberries" to "strawberry",
        "blueberries" to "blueberry", "raspberries" to "raspberry",
        "lemons" to "lemon", "limes" to "lime", "oranges" to "orange",
        "cheeses" to "cheese", "flours" to "flour",
    )
    private val synonyms = mapOf(
        "courgette" to "zucchini", "aubergine" to "eggplant", "yoghurt" to "yogurt",
        "cheddar cheese" to "cheddar",
    )
    private val specificCategories = mapOf("cheddar" to setOf("cheese"))
    private val substitutePairs = setOf(
        setOf("butter", "margarine"),
        setOf("zucchini", "yellow squash"),
        setOf("eggplant", "zucchini"),
    )

    fun normalize(value: String, mappings: List<IngredientNameMapping> = emptyList()): String {
        var name = lexicalNormalize(value)
        if (name.isEmpty()) return ""
        val mappingIndex = mappings.mapNotNull { mapping ->
            val alias = lexicalNormalize(mapping.alias)
            val canonical = lexicalNormalize(mapping.canonical)
            if (alias.isNotEmpty() && canonical.isNotEmpty()) alias to canonical else null
        }.toMap()
        name = mappingIndex[name] ?: name
        return synonyms[name] ?: name
    }

    /** Prevent known substitutions and directional category links from becoming global synonyms. */
    fun maySaveAsGlobalSynonym(alias: String, canonical: String): Boolean =
        resolve(alias, canonical).relation !in setOf(IngredientRelation.CATEGORY, IngredientRelation.SUBSTITUTE)

    fun resolve(
        required: String,
        candidate: String,
        mappings: List<IngredientNameMapping> = emptyList(),
    ): IngredientResolution {
        val requiredLexical = lexicalNormalize(required)
        val candidateLexical = lexicalNormalize(candidate)
        if (requiredLexical.isEmpty() || candidateLexical.isEmpty()) return unknown()
        val requiredCanonical = normalize(required, mappings)
        val candidateCanonical = normalize(candidate, mappings)
        if (requiredCanonical == candidateCanonical) {
            val relation = if (requiredLexical == candidateLexical) IngredientRelation.EXACT else IngredientRelation.EQUIVALENT
            return IngredientResolution(relation, requiredCanonical, candidateCanonical, 1.0, true, false)
        }
        if (candidateCanonical in specificCategories &&
            requiredCanonical in specificCategories.getValue(candidateCanonical)) {
            return IngredientResolution(IngredientRelation.CATEGORY, requiredCanonical, candidateCanonical, .94, true, false)
        }
        if (requiredCanonical in specificCategories &&
            candidateCanonical in specificCategories.getValue(requiredCanonical)) {
            return IngredientResolution(IngredientRelation.CATEGORY, requiredCanonical, candidateCanonical, .62, false, true)
        }
        if (setOf(requiredCanonical, candidateCanonical) in substitutePairs) {
            return IngredientResolution(IngredientRelation.SUBSTITUTE, requiredCanonical, candidateCanonical, .55, false, true)
        }
        return IngredientResolution(IngredientRelation.UNKNOWN, requiredCanonical, candidateCanonical, 0.0, false, false)
    }

    private fun unknown() = IngredientResolution(IngredientRelation.UNKNOWN, null, null, 0.0, false, false)

    private fun lexicalNormalize(value: String): String {
        var text = value.trim().lowercase(Locale.ROOT)
            .replace(Regex("[’']"), "")
            .replace(Regex("[,;:()]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (text.isEmpty()) return ""
        text = text.replace(Regex("^(?:a|an|some)\\s+"), "")
        val tokens = text.split(' ').filterNot { it in preparationWords }
        text = tokens.joinToString(" ").trim()
        if (text.isEmpty()) return ""
        return pluralForms[text] ?: synonyms[text] ?: text
    }
}

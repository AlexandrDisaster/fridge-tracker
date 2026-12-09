package com.alexandrdisaster.fridgetracker.core

import java.util.Locale

/** Conservative aliases used only for product identity; distinct pepper varieties stay distinct. */
object ProductNameNormalizer {
    private val aliases = mapOf(
        "eggs" to "egg", "tomatoes" to "tomato", "potatoes" to "potato",
        "onions" to "onion", "carrots" to "carrot", "apples" to "apple",
        "courgette" to "zucchini", "yoghurt" to "yogurt", "aubergine" to "eggplant",
    )

    fun normalize(value: String): String {
        val normalized = value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        return aliases[normalized] ?: normalized
    }
}

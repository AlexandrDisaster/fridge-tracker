package com.alexandrdisaster.fridgetracker.ui

import com.alexandrdisaster.fridgetracker.recipes.metadata.Fact
import com.alexandrdisaster.fridgetracker.recipes.metadata.Minutes
import com.alexandrdisaster.fridgetracker.recipes.metadata.Provenance

internal fun parseUserMinutes(raw: String): Fact<Minutes> {
    val value = raw.trim()
    val range = Regex("""^(\\d+(?:\\.\\d+)?)\\s*[-–]\\s*(\\d+(?:\\.\\d+)?)$""").matchEntire(value)
    val minutes = range?.let {
        val low = it.groupValues[1].toDoubleOrNull() ?: return Fact(null)
        val high = it.groupValues[2].toDoubleOrNull() ?: return Fact(null)
        if (low <= 0 || high < low) return Fact(null)
        Minutes(low, high)
    } ?: value.toDoubleOrNull()?.takeIf { it > 0 }?.let(::Minutes)
    return minutes?.let { Fact(it, Provenance.USER_ENTERED, "Entered by user") } ?: Fact(null)
}

internal fun compactTimingSummary(facts: com.alexandrdisaster.fridgetracker.recipes.metadata.RecipeFacts): String {
    fun time(fact: Fact<Minutes>): String = fact.value?.let {
        if (it.low == it.high) "${it.high.toInt()}m" else "${it.low.toInt()}–${it.high.toInt()}m"
    } ?: "—"
    return "Prep ${time(facts.prep)} · Cook ${time(facts.cook)} · Rest ${time(facts.rest)} · Total ${time(facts.total)}"
}

internal fun stepTimingLabel(fact: Fact<Minutes>): String {
    val duration = fact.value?.let {
        if (it.low == it.high) "${it.high.toInt()} min"
        else "${it.low.toInt()}–${it.high.toInt()} min"
    } ?: "Duration unclear"
    return "Step · $duration · ${fact.provenance.name.lowercase().replace('_', ' ')}"
}

/** Avoid repeating a source duration already represented by the extracted step value. */
internal fun stepTimingEvidence(fact: Fact<Minutes>): String? {
    val evidence = fact.evidence?.takeIf(String::isNotBlank) ?: return null
    val value = fact.value ?: return evidence
    val durationPattern = Regex("""(?<![\d./])\b(\d+(?:\.\d+)?)(?:\s*(?:[-–—]|to)\s*(\d+(?:\.\d+)?))?\s*(minutes?|mins?|hours?|hrs?)\b""", RegexOption.IGNORE_CASE)
    val evidenceDurations = durationPattern.findAll(evidence).map { match ->
        val factor = if (match.groupValues[3].startsWith("h", true)) 60.0 else 1.0
        val low = match.groupValues[1].toDouble() * factor
        val high = match.groupValues[2].toDoubleOrNull()?.times(factor) ?: low
        low to high
    }.toList()
    return if (evidenceDurations.any { (low, high) -> low == value.low && high == value.high }) null else evidence
}

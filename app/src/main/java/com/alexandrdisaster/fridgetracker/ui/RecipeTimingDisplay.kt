package com.alexandrdisaster.fridgetracker.ui

import com.alexandrdisaster.fridgetracker.recipes.metadata.Fact
import com.alexandrdisaster.fridgetracker.recipes.metadata.Minutes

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

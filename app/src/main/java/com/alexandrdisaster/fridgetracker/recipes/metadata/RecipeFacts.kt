package com.alexandrdisaster.fridgetracker.recipes.metadata

import com.alexandrdisaster.fridgetracker.recipes.Recipe

enum class Provenance { SOURCE_PROVIDED, EXTRACTED, USER_ENTERED, ESTIMATED, UNKNOWN }
enum class Requirement { REQUIRED, OPTIONAL, UNKNOWN }
enum class Target { APPLIANCE, FOOD_INTERNAL, UNKNOWN }
enum class OvenMode { FAN, CONVENTIONAL }

data class Fact<T>(val value: T?, val provenance: Provenance = Provenance.UNKNOWN, val evidence: String? = null)
data class Minutes(val low: Double, val high: Double = low)
data class Temperature(val degrees: Int, val scale: Char, val target: Target, val mode: OvenMode?)
data class Equipment(val name: String, val requirement: Requirement)

data class RecipeFacts(
    val prep: Fact<Minutes> = Fact(null),
    val cook: Fact<Minutes> = Fact(null),
    val total: Fact<Minutes> = Fact(null),
    val difficulty: Fact<String> = Fact(null),
    val stages: List<Fact<Minutes>> = emptyList(),
    val temperatures: List<Fact<Temperature>> = emptyList(),
    val equipment: List<Fact<Equipment>> = emptyList(),
    val timingOverride: Boolean = false,
    val equipmentOverride: Boolean = false,
)

private fun pattern(s: String) = Regex(s, RegexOption.IGNORE_CASE)
private val duration = pattern("""(?<![\d./])\b(\d+(?:\.\d+)?)(?:\s*(?:[-–]|to)\s*(\d+(?:\.\d+)?))?\s*(minutes?|mins?|hours?|hrs?)\b""")
private val heat = pattern("""(?<![\d.-])\b(\d{1,3})\s*°?\s*([cf])\b""")
private val appliances = pattern("""\b(?:air fryer|slow cooker|pressure cooker|oven|microwave|blender|food processor|skillet|hob|stovetop|stove|saucepan|sauce pan|pot|frying pan|grill)\b""")
private val optional = pattern("""\b(?:optional(?:ly)?|if available|alternatively|or)\b""")
private val required = pattern("""^\s*(?:preheat|use|heat|place|transfer|cook|bake|blend)\b""")
private val uncertain = pattern("""\b(?:not|never|avoid|without|if|unless|don't)\b""")
private val internalCue = pattern("""\b(?:internal(?: temperature)?|core temperature|thermometer)\b""")
private val applianceCue = pattern("""\b(?:oven|preheat|bake|roast|air fryer|fan|conventional)\b""")
private val modeAfter = pattern("""^\s*(fan|conventional)\b""")
private val modeBefore = pattern("""\b(fan|conventional)(?:\s+oven)?(?:\s+(?:at|to))?\s*$""")
private fun <T> extracted(value: T, evidence: String) = Fact(value, Provenance.EXTRACTED, evidence)

/** Explicit facts can replace or clear any extracted field using copy in [overrideFacts]. */
fun recipeFacts(recipe: Recipe, overrideFacts: RecipeFacts.() -> RecipeFacts = { this }): RecipeFacts {
    val stages = mutableListOf<Fact<Minutes>>()
    val temperatures = mutableListOf<Fact<Temperature>>()
    val equipment = mutableListOf<Fact<Equipment>>()
    val instructions = recipe.instructions.orEmpty()
    for (m in duration.findAll(instructions)) {
        val factor = if (m.groupValues[3].startsWith("h", true)) 60 else 1
        val low = m.groupValues[1].toDouble() * factor
        val high = m.groupValues[2].toDoubleOrNull()?.times(factor) ?: low
        if (low <= high && high.isFinite()) stages += extracted(Minutes(low, high), m.value)
    }
    for (clause in instructions.split(Regex("""[.;!?\n]"""))) {
        for (m in appliances.findAll(clause)) {
            val requirement = when {
                optional.containsMatchIn(clause) -> Requirement.OPTIONAL
                uncertain.containsMatchIn(clause) -> Requirement.UNKNOWN
                required.containsMatchIn(clause) -> Requirement.REQUIRED
                else -> Requirement.UNKNOWN
            }
            equipment += extracted(Equipment(m.value.lowercase(), requirement), clause.trim())
        }
        var previousEnd = 0
        for (m in heat.findAll(clause)) {
            val before = clause.substring(previousEnd, m.range.first)
            previousEnd = m.range.last + 1
            val after = clause.substring(previousEnd)
            val modeText = (modeAfter.find(after) ?: modeBefore.find(before))?.groupValues?.get(1)
            val mode = modeText?.let { if (it.equals("fan", true)) OvenMode.FAN else OvenMode.CONVENTIONAL }
            val target = when {
                internalCue.containsMatchIn(before) || after.trimStart().startsWith("internal", true) -> Target.FOOD_INTERNAL
                mode != null || applianceCue.containsMatchIn(before) -> Target.APPLIANCE
                else -> Target.UNKNOWN
            }
            temperatures += extracted(Temperature(m.groupValues[1].toInt(), m.groupValues[2][0].uppercaseChar(), target, mode), clause.trim())
        }
    }
    return RecipeFacts(stages = stages, temperatures = temperatures, equipment = equipment).overrideFacts()
}

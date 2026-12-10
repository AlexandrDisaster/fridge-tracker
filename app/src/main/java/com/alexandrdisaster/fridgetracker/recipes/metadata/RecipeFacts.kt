package com.alexandrdisaster.fridgetracker.recipes.metadata

import com.alexandrdisaster.fridgetracker.recipes.Recipe

enum class Provenance { SOURCE_PROVIDED, EXTRACTED, USER_ENTERED, ESTIMATED, UNKNOWN }
enum class Requirement { REQUIRED, OPTIONAL, UNKNOWN }
enum class Target { APPLIANCE, FOOD_INTERNAL, UNKNOWN }
enum class OvenMode { FAN, CONVENTIONAL }

const val RECIPE_FACTS_PARSER_VERSION = 5

data class Fact<T>(val value: T?, val provenance: Provenance = Provenance.UNKNOWN, val evidence: String? = null)
data class Minutes(val low: Double, val high: Double = low)
data class Temperature(val degrees: Int, val scale: Char, val target: Target, val mode: OvenMode?)
data class Equipment(val name: String, val requirement: Requirement)

enum class SettingKind { PREHEAT, PAN_HEAT, MICROWAVE_POWER }
data class StepSetting(val kind: SettingKind, val text: String)
data class InstructionStep(val text: String, val durations: List<Fact<Minutes>>,
    val temperatures: List<Fact<Temperature>>, val settings: List<Fact<StepSetting>>)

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
    val rest: Fact<Minutes> = Fact(null),
    val steps: List<InstructionStep> = emptyList(),
)

private fun pattern(s: String) = Regex(s, RegexOption.IGNORE_CASE)
private val label = pattern("""\b(prep(?:aration)?|cook(?:ing)?|rest(?:ing)?|marinat(?:e|ing|ion)|total)(?:\s+time)?\s*(?::|for|=|-)?\s*$""")
private val settingPatterns = mapOf(
    SettingKind.PREHEAT to pattern("""\bpre[- ]?heat\b"""),
    SettingKind.PAN_HEAT to pattern("""\b(?:medium[- ](?:high|low)|medium|low|high)\s+heat\b"""),
    SettingKind.MICROWAVE_POWER to pattern("""\b\d+(?:\.\d+)?\s*(?:watts?|[kw]?w)\b|\b\d+\s*%\s*power\b"""),
)
private val duration = pattern("""(?<![\d./])\b(?:half\s+an?\s+hour|(\d+(?:\.\d+)?)(?:\s*(?:[-–]|to)\s*(\d+(?:\.\d+)?))?\s*(?:(hours?|hrs?)\b(?:\s+(?:and\s+)?(\d+(?:\.\d+)?)\s*(?:minutes?|mins?)\b)?|(minutes?|mins?)\b))""")
private val heat = pattern("""(?<![\d.-])\b(\d{1,3})\s*°?\s*([cf])\b""")
private val appliances = pattern("""\b(?:air[- ]fryer|microwave(?:\s+oven)?|slow cooker|pressure cooker|blender|food processor|skillet|hob|stovetop|stove|saucepan|sauce pan|pot|frying pan|oven|pan|grill)\b""")
private val applianceAlternative = pattern("""\b(?:air[- ]fryer|microwave(?:\s+oven)?|slow cooker|pressure cooker|oven|hob|stove|stovetop|pan|grill)\b[^.!?;]{0,50}\bor\b[^.!?;]{0,50}\b(?:air[- ]fryer|microwave(?:\s+oven)?|slow cooker|pressure cooker|oven|hob|stove|stovetop|pan|grill)\b""")
private val optional = pattern("""\b(?:optional(?:ly)?|if available)\b""")
private val prepAction = pattern("""\b(?:prepare|chop|dice|mince|slice|grate|peel|shred|mix|combine|whisk|measure|assemble|knead|blend)\b""")
private val cookAction = pattern("""\b(?:bake|roast|cook|simmer|boil|fry|saute|sauté|grill|broil|air[- ]fry|microwave|steam|poach|toast|sear)\b""")
private val restAction = pattern("""\b(?:rest|marinate|soak|chill|refrigerate|rise|proof)\b|\blet\s+(?:it\s+)?(?:stand|sit)\b""")
private val required = pattern("""(?:^\s*|\bthen\s+)(?:preheat|use|heat|place|transfer|cook|bake|blend)\b""")
private val uncertain = pattern("""\b(?:not|never|avoid|without|if|unless|don't)\b""")
private val internalCue = pattern("""\b(?:internal(?: temperature)?|core temperature|thermometer)\b""")
private val applianceCue = pattern("""\b(?:oven|preheat|bake|roast|air[- ]fryer|fan|conventional)\b""")
private val modeAfter = pattern("""^\s*(fan|conventional)\b""")
private val modeBefore = pattern("""\b(fan|conventional)(?:\s+oven)?(?:\s+(?:at|to))?\s*$""")
private fun <T> extracted(value: T, evidence: String) = Fact(value, Provenance.EXTRACTED, evidence)

/** Explicit facts can replace or clear any extracted field using copy in [overrideFacts]. */
fun recipeFacts(recipe: Recipe, overrideFacts: RecipeFacts.() -> RecipeFacts = { this }): RecipeFacts {
    val stages = mutableListOf<Fact<Minutes>>()
    val temperatures = mutableListOf<Fact<Temperature>>()
    val equipment = mutableListOf<Fact<Equipment>>()
    val instructions = recipe.instructions.orEmpty()
    val steps = mutableListOf<InstructionStep>()
    val labelled = mutableMapOf<String, MutableList<Fact<Minutes>>>()
    val inferred = mutableMapOf<String, MutableList<Fact<Minutes>>>()
    for (raw in instructions.split(Regex("""(?<!\d)\.|\.(?!\d)|[;!?\n]"""))) {
        val clause = raw.trim()
        if (clause.isEmpty()) continue
        val stepTimes = mutableListOf<Fact<Minutes>>()
        val tempStart = temperatures.size
        for (m in duration.findAll(clause)) {
            val factor = if (m.groupValues[3].isNotEmpty()) 60 else 1
            val extra = m.groupValues[4].toDoubleOrNull() ?: 0.0
            val first = m.groupValues[1].toDoubleOrNull()
            val low = first?.let { it * factor + extra } ?: 30.0
            val high = m.groupValues[2].toDoubleOrNull()?.let { it * factor + extra } ?: low
            if (low > high || !high.isFinite()) continue
            val fact = extracted(Minutes(low, high), m.value)
            val before = clause.substring(0, m.range.first)
            val explicit = label.find(before)?.groupValues?.get(1)?.lowercase()
            val field = when {
                explicit?.startsWith("prep") == true -> "prep"
                explicit?.startsWith("cook") == true -> "cook"
                explicit == "total" -> "total"
                explicit != null -> "rest"
                else -> listOf("rest" to restAction, "cook" to cookAction, "prep" to prepAction)
                    .mapNotNull { (kind, regex) -> regex.findAll(before).lastOrNull()?.let { kind to it.range.first } }
                    .maxByOrNull { it.second }?.first
            }
            if (field != null) {
                val stageFact = extracted(Minutes(low, high), clause)
                if (explicit != null) labelled.getOrPut(field) { mutableListOf() }.add(stageFact)
                else {
                    val inferredForStage = inferred.getOrPut(field) { mutableListOf() }
                    if (inferredForStage.none { it.evidence == clause && it.value == stageFact.value }) inferredForStage.add(stageFact)
                }
            }
            if (field != "total" && stepTimes.none { it.value == fact.value }) stepTimes += fact
        }
        stages += stepTimes
        for (m in appliances.findAll(clause)) {
            val requirement = when {
                applianceAlternative.containsMatchIn(clause) -> Requirement.UNKNOWN
                optional.containsMatchIn(clause) -> Requirement.OPTIONAL
                uncertain.containsMatchIn(clause) -> Requirement.UNKNOWN
                required.containsMatchIn(clause.substring(0, m.range.first)) -> Requirement.REQUIRED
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
        val settings = settingPatterns.flatMap { (kind, regex) ->
            regex.findAll(clause).map { extracted(StepSetting(kind, it.value), clause) }.toList()
        }
        steps += InstructionStep(clause, stepTimes, temperatures.drop(tempStart), settings)
    }
    fun field(name: String): Fact<Minutes> {
        val explicit = labelled[name].orEmpty().distinctBy { it.value }
        if (explicit.isNotEmpty()) return explicit.singleOrNull() ?: Fact(null)
        return inferred[name].orEmpty().singleOrNull() ?: Fact(null)
    }
    return RecipeFacts(prep = field("prep"), cook = field("cook"), rest = field("rest"),
        total = field("total"), steps = steps, stages = stages, temperatures = temperatures, equipment = equipment).overrideFacts()
}

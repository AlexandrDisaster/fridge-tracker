package com.alexandrdisaster.fridgetracker.recipes.metadata

enum class RecipeEquipmentFilter {
    ANY, AIR_FRYER_USE, AIR_FRYER_ONLY, OVEN, HOB, MICROWAVE, BLENDER, NO_COOK, UNKNOWN
}

object RecipeFilterRules {
    fun equipmentMatches(filter: RecipeEquipmentFilter, facts: RecipeFacts, instructions: String?): Boolean {
        val known = facts.equipment.mapNotNull { it.value }
        val required = known.filter { it.requirement == Requirement.REQUIRED }.map { normalize(it.name) }.distinct()
        return when (filter) {
            RecipeEquipmentFilter.ANY -> true
            RecipeEquipmentFilter.UNKNOWN -> known.isEmpty() || known.any { it.requirement == Requirement.UNKNOWN }
            RecipeEquipmentFilter.AIR_FRYER_USE -> required.any { it.contains("air fryer") }
            RecipeEquipmentFilter.AIR_FRYER_ONLY -> required.size == 1 && required.single().contains("air fryer") &&
                known.none { it.requirement == Requirement.UNKNOWN }
            RecipeEquipmentFilter.OVEN -> required.any { it == "oven" || it.contains(" oven") }
            RecipeEquipmentFilter.HOB -> required.any { it in setOf("hob", "stove", "stovetop") }
            RecipeEquipmentFilter.MICROWAVE -> required.any { it.contains("microwave") }
            RecipeEquipmentFilter.BLENDER -> required.any { it.contains("blender") }
            RecipeEquipmentFilter.NO_COOK -> instructions.orEmpty().contains("no-cook", true) ||
                instructions.orEmpty().contains("no cook", true) ||
                instructions.orEmpty().contains("without cooking", true)
        }
    }

    /** Unknown totals never pass a duration ceiling; estimates require an explicit opt-in. */
    fun durationWithin(facts: RecipeFacts, maxMinutes: Double, includeEstimates: Boolean = false): Boolean {
        val total = facts.total.value ?: return false
        if (facts.total.provenance == Provenance.ESTIMATED && !includeEstimates) return false
        if (facts.total.provenance == Provenance.UNKNOWN) return false
        return total.high <= maxMinutes
    }

    fun durationSortKey(facts: RecipeFacts, includeEstimates: Boolean = false): Double =
        facts.total.value?.high?.takeIf {
            facts.total.provenance != Provenance.UNKNOWN &&
                (includeEstimates || facts.total.provenance != Provenance.ESTIMATED)
        } ?: Double.POSITIVE_INFINITY

    private fun normalize(value: String) = value.trim().lowercase().replace(Regex("\\s+"), " ")
}

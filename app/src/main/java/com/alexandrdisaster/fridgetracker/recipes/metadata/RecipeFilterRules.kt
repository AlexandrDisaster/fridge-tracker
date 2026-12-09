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
            RecipeEquipmentFilter.AIR_FRYER_USE -> required.any { equipmentCategory(it) == "air fryer" }
            RecipeEquipmentFilter.AIR_FRYER_ONLY -> required.size == 1 && equipmentCategory(required.single()) == "air fryer" &&
                known.none { it.requirement == Requirement.UNKNOWN }
            RecipeEquipmentFilter.OVEN -> required.any { equipmentCategory(it) == "oven" }
            RecipeEquipmentFilter.HOB -> required.any { equipmentCategory(it) == "hob" }
            RecipeEquipmentFilter.MICROWAVE -> required.any { equipmentCategory(it) == "microwave" }
            RecipeEquipmentFilter.BLENDER -> required.any { equipmentCategory(it) == "blender" }
            RecipeEquipmentFilter.NO_COOK -> instructions.orEmpty().contains("no-cook", true) ||
                instructions.orEmpty().contains("no cook", true) ||
                instructions.orEmpty().contains("without cooking", true)
        }
    }

    /** Strict owned-equipment filtering excludes absent metadata and any unknown requirement. */
    fun onlyOwnedEquipment(facts: RecipeFacts, owned: Set<String>): Boolean {
        if (facts.equipment.isEmpty() || facts.equipment.any { it.value == null || it.value.requirement == Requirement.UNKNOWN }) return false
        val required = facts.equipment.filter { it.value?.requirement == Requirement.REQUIRED }
            .mapNotNull { it.value?.name }.map(::equipmentCategory).toSet()
        if (required.isEmpty()) return false
        val available = owned.map(::equipmentCategory).toSet()
        return required.all { it in available }
    }

    /** Rank matching preferred equipment first; this never implies an alternate cooking method. */
    fun preferredApplianceRank(facts: RecipeFacts, preferred: String): Int {
        if (preferred.isBlank()) return 1
        if (facts.equipment.any { it.value?.requirement == Requirement.UNKNOWN || it.value == null }) return 2
        val wanted = equipmentCategory(preferred)
        val required = facts.equipment.filter { it.value?.requirement == Requirement.REQUIRED }
            .mapNotNull { it.value?.name }.map(::equipmentCategory)
        return if (required.any { it == wanted }) 0 else 1
    }

    private fun equipmentCategory(value: String): String {
        val normalized = value.lowercase().replace('-', ' ').replace('/', ' ').replace(Regex("\\s+"), " ").trim()
        return when {
            normalized == "air fryer" || normalized == "airfryer" -> "air fryer"
            normalized.contains("oven") -> "oven"
            normalized.contains("microwave") -> "microwave"
            normalized == "blender" -> "blender"
            normalized in setOf("hob", "hob pan", "stove", "stovetop", "pan", "frying pan", "skillet", "saucepan", "sauce pan", "pot") -> "hob"
            normalized == "food processor" || normalized == "processor" -> "food processor"
            else -> normalized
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

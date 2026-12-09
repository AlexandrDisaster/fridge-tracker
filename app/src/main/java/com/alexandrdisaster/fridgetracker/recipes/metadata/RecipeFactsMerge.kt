package com.alexandrdisaster.fridgetracker.recipes.metadata

/** Applies only persisted user overrides, leaving freshly extracted source facts intact otherwise. */
fun mergeRecipeFacts(extracted: RecipeFacts, user: RecipeFacts?): RecipeFacts {
    if (user == null) return extracted
    return extracted.copy(
        prep = if (user.timingOverride) user.prep else extracted.prep,
        cook = if (user.timingOverride) user.cook else extracted.cook,
        rest = if (user.timingOverride) user.rest else extracted.rest,
        total = if (user.timingOverride) user.total else extracted.total,
        equipment = if (user.equipmentOverride) user.equipment else extracted.equipment,
    )
}

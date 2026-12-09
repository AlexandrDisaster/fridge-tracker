package com.alexandrdisaster.fridgetracker.recipes.metadata

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties

/** Local user overrides keyed by stable recipe ID; no remote recipe text is copied into this store. */
class RecipeFactsStore(private val directory: File) {
    fun load(recipeId: String): RecipeFacts? {
        val file = file(recipeId)
        if (!file.exists()) return null
        val p = Properties()
        file.inputStream().use(p::load)
        fun time(name: String): Fact<Minutes> {
            val low = p.getProperty("$name.low")?.toDoubleOrNull() ?: return Fact(null)
            val high = p.getProperty("$name.high")?.toDoubleOrNull() ?: low
            val evidence = p.getProperty("$name.evidence")
            return Fact(Minutes(low, high), Provenance.USER_ENTERED, evidence)
        }
        val equipmentCount = p.getProperty("equipment.count")?.toIntOrNull() ?: 0
        val equipment = (0 until equipmentCount).mapNotNull { i ->
            val name = p.getProperty("equipment.$i.name") ?: return@mapNotNull null
            val requirement = runCatching { Requirement.valueOf(p.getProperty("equipment.$i.requirement")) }.getOrNull()
                ?: Requirement.UNKNOWN
            val evidence = p.getProperty("equipment.$i.evidence")
            Fact(Equipment(name, requirement), Provenance.USER_ENTERED, evidence)
        }
        return RecipeFacts(
            prep = time("prep"), cook = time("cook"), rest = time("rest"), total = time("total"), equipment = equipment,
            timingOverride = p.getProperty("timing.override") == "true",
            equipmentOverride = p.getProperty("equipment.override") == "true",
        )
    }

    fun delete(recipeId: String) { Files.deleteIfExists(file(recipeId).toPath()) }

    fun save(recipeId: String, facts: RecipeFacts) {
        val p = Properties()
        fun time(name: String, fact: Fact<Minutes>) {
            fact.value?.let {
                p.setProperty("$name.low", it.low.toString())
                p.setProperty("$name.high", it.high.toString())
                fact.evidence?.let { evidence -> p.setProperty("$name.evidence", evidence) }
            }
        }
        time("prep", facts.prep); time("cook", facts.cook); time("rest", facts.rest); time("total", facts.total)
        p.setProperty("timing.override", facts.timingOverride.toString())
        p.setProperty("equipment.override", facts.equipmentOverride.toString())
        p.setProperty("equipment.count", facts.equipment.size.toString())
        facts.equipment.forEachIndexed { i, fact ->
            fact.value?.let {
                p.setProperty("equipment.$i.name", it.name)
                p.setProperty("equipment.$i.requirement", it.requirement.name)
                fact.evidence?.let { evidence -> p.setProperty("equipment.$i.evidence", evidence) }
            }
        }
        val destination = file(recipeId)
        try {
            Files.createDirectories(directory.toPath())
            val temp = Files.createTempFile(directory.toPath(), "recipe-facts-", ".tmp")
            try {
                Files.newOutputStream(temp).use { p.store(it, "Fridge Tracker user recipe metadata") }
                try { Files.move(temp, destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
                catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temp, destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally { Files.deleteIfExists(temp) }
        } catch (e: Exception) { throw IOException("Could not save recipe metadata", e) }
    }

    private fun file(id: String): File {
        require(id.isNotBlank())
        val safe = Base64.getUrlEncoder().withoutPadding().encodeToString(id.toByteArray(Charsets.UTF_8))
        return File(directory, "$safe.facts")
    }
}

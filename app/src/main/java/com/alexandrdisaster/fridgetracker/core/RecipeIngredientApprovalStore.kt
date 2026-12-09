package com.alexandrdisaster.fridgetracker.core

import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties

/** Directional, recipe-scoped approval; never an ingredient synonym or global mapping. */
data class RecipeIngredientApproval(
    val recipeId: String,
    val requiredName: String,
    val candidateName: String,
    val relation: IngredientRelation,
) {
    init {
        require(recipeId.isNotBlank() && requiredName.isNotBlank() && candidateName.isNotBlank())
        require(relation == IngredientRelation.CATEGORY || relation == IngredientRelation.SUBSTITUTE)
    }

    fun applies(recipeId: String, required: String, candidate: String,
        mappings: List<IngredientNameMapping> = emptyList()): Boolean {
        val resolution = IngredientResolver.resolve(required, candidate, mappings)
        return this.recipeId == recipeId && !resolution.satisfiesRequirement &&
            resolution.requiresConfirmation && resolution.relation == relation &&
            IngredientResolver.normalize(required, mappings) == IngredientResolver.normalize(requiredName, mappings) &&
            IngredientResolver.normalize(candidate, mappings) == IngredientResolver.normalize(candidateName, mappings)
    }
}

/** Local approvals persist the relation and direction, separate from globally confirmed synonyms. */
class RecipeIngredientApprovalStore(private val file: File) {
    @Synchronized fun approvals(): List<RecipeIngredientApproval> {
        val p = load()
        val count = p.getProperty("approval.count")?.toIntOrNull()?.coerceIn(0, 1000) ?: 0
        return (0 until count).mapNotNull { index ->
            runCatching {
                RecipeIngredientApproval(
                    decode(p.getProperty("approval.$index.recipe") ?: return@mapNotNull null),
                    decode(p.getProperty("approval.$index.required") ?: return@mapNotNull null),
                    decode(p.getProperty("approval.$index.candidate") ?: return@mapNotNull null),
                    IngredientRelation.valueOf(p.getProperty("approval.$index.relation") ?: return@mapNotNull null),
                )
            }.getOrNull()
        }
    }

    @Synchronized fun approve(approval: RecipeIngredientApproval) {
        val rows = approvals().filterNot { it == approval } + approval
        write(rows)
    }

    @Synchronized fun remove(approval: RecipeIngredientApproval) {
        write(approvals().filterNot { it == approval })
    }

    private fun load() = Properties().also { if (file.exists()) file.inputStream().use(it::load) }

    private fun write(rows: List<RecipeIngredientApproval>) {
        val p = Properties().apply { setProperty("approval.count", rows.size.toString()) }
        rows.forEachIndexed { index, row ->
            p.setProperty("approval.$index.recipe", encode(row.recipeId))
            p.setProperty("approval.$index.required", encode(row.requiredName))
            p.setProperty("approval.$index.candidate", encode(row.candidateName))
            p.setProperty("approval.$index.relation", row.relation.name)
        }
        try {
            file.parentFile?.let { Files.createDirectories(it.toPath()) }
            val parent = file.parentFile?.toPath() ?: File(".").toPath()
            val temp = Files.createTempFile(parent, "recipe-ingredient-approvals-", ".tmp")
            try {
                Files.newOutputStream(temp).use { p.store(it, "Fridge Tracker recipe-scoped ingredient approvals") }
                try { Files.move(temp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
                catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally { Files.deleteIfExists(temp) }
        } catch (e: Exception) { throw IOException("Could not save recipe ingredient approvals", e) }
    }

    private fun encode(value: String) = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(value.toByteArray(StandardCharsets.UTF_8))
    private fun decode(value: String) = String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)
}

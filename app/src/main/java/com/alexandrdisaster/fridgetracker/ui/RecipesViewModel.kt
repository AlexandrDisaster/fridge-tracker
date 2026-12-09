package com.alexandrdisaster.fridgetracker.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alexandrdisaster.fridgetracker.core.*
import com.alexandrdisaster.fridgetracker.recipes.*
import com.alexandrdisaster.fridgetracker.recipes.assessment.IngredientQuantityStatus
import com.alexandrdisaster.fridgetracker.recipes.assessment.PantryRecipeAssessment
import com.alexandrdisaster.fridgetracker.recipes.assessment.StapleAssumptions
import com.alexandrdisaster.fridgetracker.recipes.assessment.StapleAssumptionsStore
import com.alexandrdisaster.fridgetracker.recipes.assessment.UseSoonRanking
import com.alexandrdisaster.fridgetracker.recipes.metadata.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

internal enum class RecipeMode { Discover, Favorites, Personal }

private data class RecipeMatchCacheKey(
    val recipe: Recipe,
    val pantry: List<GroceryItem>,
    val today: LocalDate,
    val staples: Set<String>,
    val mappings: List<IngredientNameMapping>,
    val approvals: List<RecipeIngredientApproval>,
    val horizonDays: Long,
)

internal class RecipesViewModel(
    private val provider: RecipeProvider,
    private val store: PersonalRecipeStore,
    private val pantry: PantryRepository,
    private val favouritesStore: RecipeFavoritesStore,
    private val stapleStore: StapleAssumptionsStore,
    private val factsStore: RecipeFactsStore,
    private val ingredientMappingStore: IngredientNameMappingStore,
    private val kitchenSettingsStore: RecipeKitchenSettingsStore,
    private val recipeIngredientApprovalStore: RecipeIngredientApprovalStore,
) : ViewModel() {
    var mode by mutableStateOf(RecipeMode.Discover)
        private set
    var query by mutableStateOf("")
    var results by mutableStateOf(emptyList<Recipe>())
        private set
    var useSoonResults by mutableStateOf(emptyList<Recipe>())
        private set
    var personal by mutableStateOf(emptyList<Recipe>())
        private set
    var favourites by mutableStateOf(emptyList<RecipeFavorite>())
        private set
    var detail by mutableStateOf<Recipe?>(null)
    var userFacts by mutableStateOf<RecipeFacts?>(null)
        private set
    var savedFacts by mutableStateOf<Map<String, RecipeFacts?>>(emptyMap())
        private set
    var extractedFactsById by mutableStateOf<Map<String, RecipeFacts>>(emptyMap())
        private set
    private var extractedRecipesById by mutableStateOf<Map<String, Recipe>>(emptyMap())
    private val factsCache = RecipeFactsCache()
    private val loadingFacts = mutableSetOf<Recipe>()
    private val latestFactsRequestById = mutableMapOf<String, Recipe>()
    private var recipeMatches by mutableStateOf<Map<RecipeMatchCacheKey, RecipeMatch>>(emptyMap())
    private val computingMatches = mutableSetOf<RecipeMatchCacheKey>()
    var loading by mutableStateOf(false)
        private set
    var useSoonLoading by mutableStateOf(false)
        private set
    var searched by mutableStateOf(false)
        private set
    var networkError by mutableStateOf<String?>(null)
        private set
    var useSoonError by mutableStateOf<String?>(null)
        private set
    var localMessage by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
        private set
    var fridgeSearch by mutableStateOf(false)
    var useSoonDays by mutableStateOf(3)
    var assumedStaples by mutableStateOf(StapleAssumptionsStore.DEFAULT)
        private set
    var ingredientMappings by mutableStateOf(emptyList<IngredientNameMapping>())
        private set
    var providerSearchMappings by mutableStateOf(emptyList<ProviderIngredientSearchMapping>())
        private set
    var kitchenSettings by mutableStateOf(RecipeKitchenSettings())
        private set
    var recipeIngredientApprovals by mutableStateOf(emptyList<RecipeIngredientApproval>())
        private set
    private var request: Job? = null
    private var soonRequest: Job? = null
    private val shoppingLock = Mutex()

    init { reload() }

    fun reload() = local { refresh() }

    private suspend fun refresh() {
        personal = withContext(Dispatchers.IO) { store.list() }
        favourites = withContext(Dispatchers.IO) { favouritesStore.list() }
        assumedStaples = withContext(Dispatchers.IO) { stapleStore.load() }
        ingredientMappings = withContext(Dispatchers.IO) { ingredientMappingStore.mappings() }
        providerSearchMappings = withContext(Dispatchers.IO) { ingredientMappingStore.providerSearchMappings() }
        kitchenSettings = withContext(Dispatchers.IO) { kitchenSettingsStore.load() }
        recipeIngredientApprovals = withContext(Dispatchers.IO) { recipeIngredientApprovalStore.approvals() }
    }

    fun setStapleAssumed(name: String, enabled: Boolean) {
        val updated = if (enabled) assumedStaples + name else assumedStaples - name
        assumedStaples = updated
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { stapleStore.save(updated) } }
            catch (e: Exception) { localMessage = "Could not save pantry staple settings." }
        }
    }

    fun saveIngredientMapping(alias: String, canonical: String) {
        if (alias.isBlank() || canonical.isBlank()) return
        viewModelScope.launch {
            try {
                if (!IngredientResolver.maySaveAsGlobalSynonym(alias, canonical)) {
                    localMessage = "This is a possible substitution or directional category match. Approve it for one recipe instead of saving a global synonym."
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    ingredientMappingStore.put(IngredientNameMapping(alias.trim(), canonical.trim()))
                }
                ingredientMappings = withContext(Dispatchers.IO) { ingredientMappingStore.mappings() }
                providerSearchMappings = withContext(Dispatchers.IO) { ingredientMappingStore.providerSearchMappings() }
            } catch (e: Exception) { localMessage = "Could not save ingredient mapping." }
        }
    }

    fun removeIngredientMapping(alias: String) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ingredientMappingStore.remove(alias) }
                ingredientMappings = withContext(Dispatchers.IO) { ingredientMappingStore.mappings() }
            } catch (e: Exception) { localMessage = "Could not remove ingredient mapping." }
        }
    }

    fun saveProviderSearchMapping(ingredientName: String, providerTerm: String) {
        if (ingredientName.isBlank() || providerTerm.isBlank()) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ingredientMappingStore.putProviderSearch(ProviderIngredientSearchMapping(ingredientName.trim(), providerTerm.trim()))
                }
                providerSearchMappings = withContext(Dispatchers.IO) { ingredientMappingStore.providerSearchMappings() }
            } catch (e: Exception) { localMessage = "Could not save provider search term." }
        }
    }

    fun removeProviderSearchMapping(ingredientName: String) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ingredientMappingStore.removeProviderSearch(ingredientName) }
                providerSearchMappings = withContext(Dispatchers.IO) { ingredientMappingStore.providerSearchMappings() }
            } catch (e: Exception) { localMessage = "Could not remove provider search term." }
        }
    }

    fun setOwnedEquipment(name: String, enabled: Boolean) {
        val owned = kitchenSettings.ownedEquipment.toMutableSet()
        if (enabled) owned += name else owned -= name
        saveKitchenSettings(kitchenSettings.copy(ownedEquipment = owned))
    }

    fun setOnlyEquipmentOwned(enabled: Boolean) =
        saveKitchenSettings(kitchenSettings.copy(onlyEquipmentOwned = enabled))

    fun setPreferredAppliance(name: String) =
        saveKitchenSettings(kitchenSettings.copy(preferredAppliance = name))

    private fun saveKitchenSettings(updated: RecipeKitchenSettings) {
        kitchenSettings = updated
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { kitchenSettingsStore.save(updated) } }
            catch (e: Exception) { localMessage = "Could not save kitchen equipment settings." }
        }
    }

    fun providerSearchTerm(ingredientName: String): String =
        providerSearchMappings.firstOrNull {
            IngredientResolver.resolve(ingredientName, it.ingredientName, ingredientMappings).satisfiesRequirement
        }?.providerTerm ?: ingredientName

    fun switch(to: RecipeMode) {
        request?.cancel()
        mode = to
        detail = null
        networkError = null
        results = emptyList()
        loading = false
        searched = false
    }

    fun discover(stock: List<GroceryItem>) {
        val term = query.trim()
        val useFridge = fridgeSearch
        request?.cancel()
        results = emptyList()
        searched = true
        networkError = null
        loading = true
        request = viewModelScope.launch {
            try {
                results = if (!useFridge) {
                    if (term.isBlank()) emptyList() else provider.searchByName(term)
                } else fetchFridgeCandidates(stock, LocalDate.now(), useSoonDays, useSoonOnly = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                networkError = "Could not load recipes. Check your connection and retry. Your saved recipes remain available offline."
            } finally {
                if (isActive) loading = false
            }
        }
    }

    fun refreshUseSoon(stock: List<GroceryItem>, today: LocalDate = LocalDate.now()) {
        soonRequest?.cancel()
        useSoonError = null
        useSoonLoading = true
        soonRequest = viewModelScope.launch {
            try {
                useSoonResults = fetchFridgeCandidates(stock, today, useSoonDays, useSoonOnly = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                useSoonError = "Use-it-soon suggestions need a connection. You can still search and cook from saved recipes."
                useSoonResults = emptyList()
            } finally {
                if (isActive) useSoonLoading = false
            }
        }
    }

    private suspend fun fetchFridgeCandidates(
        stock: List<GroceryItem>, today: LocalDate, horizon: Int, useSoonOnly: Boolean,
    ): List<Recipe> {
        val relevant = stock.filter {
            it.amount > 0 && !it.expiryDate.isBefore(today) &&
                (!useSoonOnly || !it.expiryDate.isAfter(today.plusDays(horizon.toLong())))
        }.sortedBy { it.expiryDate }
        val personalCandidates = if (relevant.isEmpty()) emptyList() else personal
        val remoteDetails = try {
            if (relevant.isEmpty()) emptyList() else {
                val seeds = relevant.map { providerSearchTerm(it.name).trim() }
                    .distinctBy { it.lowercase(Locale.ROOT) }.take(3)
                coroutineScope {
                    val summaries = seeds.map { seed -> async { provider.searchByIngredient(seed).take(6) } }.awaitAll()
                        .flatten().distinctBy { it.id }.take(12)
                    summaries.map { summary -> async { provider.getDetails(summary.id) } }
                        .awaitAll().filterNotNull()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = "TheMealDB suggestions need a connection. Saved personal recipes still work offline."
            if (useSoonOnly) useSoonError = message else networkError = message
            emptyList()
        }
        val details = (remoteDetails + personalCandidates).distinctBy { it.id }
        return withContext(Dispatchers.Default) {
            if (useSoonOnly) {
                UseSoonRanking.rank(details, stock, today, horizon, StapleAssumptions(assumedStaples), ingredientMappings, recipeIngredientApprovals).map { it.recipe }
            } else {
                RecipeMatcher.rank(details, stock, today, StapleAssumptions(assumedStaples), horizon.toLong(), ingredientMappings, recipeIngredientApprovals).map { it.recipe }
            }
        }
    }

    private fun local(action: suspend () -> Unit) {
        if (saving) return
        saving = true
        localMessage = null
        viewModelScope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { localMessage = e.message ?: "Could not access saved recipes." }
            finally { saving = false }
        }
    }

    fun loadFactsFor(recipe: Recipe) {
        val cached = factsCache.get(recipe)
        if (cached != null) {
            extractedFactsById = extractedFactsById + (recipe.id to cached)
            extractedRecipesById = extractedRecipesById + (recipe.id to recipe)
            return
        }
        if (!loadingFacts.add(recipe)) return
        latestFactsRequestById[recipe.id] = recipe
        viewModelScope.launch {
            try {
                val extracted = withContext(Dispatchers.Default) { recipeFacts(recipe) }
                val loaded = if (savedFacts.containsKey(recipe.id)) savedFacts[recipe.id]
                    else withContext(Dispatchers.IO) { factsStore.load(recipe.id) }
                factsCache.put(recipe, extracted)
                savedFacts = savedFacts + (recipe.id to loaded)
                if (latestFactsRequestById[recipe.id] == recipe) {
                    extractedFactsById = extractedFactsById + (recipe.id to extracted)
                    extractedRecipesById = extractedRecipesById + (recipe.id to recipe)
                }
                if (detail?.id == recipe.id) userFacts = loaded
            } catch (_: Exception) {
                if (latestFactsRequestById[recipe.id] == recipe) {
                    extractedFactsById = extractedFactsById + (recipe.id to RecipeFacts())
                    extractedRecipesById = extractedRecipesById + (recipe.id to recipe)
                }
                if (!savedFacts.containsKey(recipe.id)) savedFacts = savedFacts + (recipe.id to null)
                if (detail?.id == recipe.id) userFacts = null
                localMessage = "Could not load saved recipe corrections."
            } finally {
                loadingFacts.remove(recipe)
            }
        }
    }

    fun factsFor(recipe: Recipe): RecipeFacts {
        val extracted = factsCache.get(recipe)
            ?: (if (extractedRecipesById[recipe.id] == recipe) extractedFactsById[recipe.id] else null)
            ?: RecipeFacts()
        val saved = if (savedFacts.containsKey(recipe.id)) savedFacts[recipe.id]
            else if (detail?.id == recipe.id) userFacts else null
        return mergeRecipeFacts(extracted, saved)
    }

    private fun matchKey(recipe: Recipe, pantry: List<GroceryItem>, today: LocalDate, horizonDays: Long) =
        RecipeMatchCacheKey(recipe, pantry, today, assumedStaples, ingredientMappings, recipeIngredientApprovals, horizonDays)

    fun loadRecipeMatch(recipe: Recipe, pantry: List<GroceryItem>, today: LocalDate, horizonDays: Long = 3) {
        val key = matchKey(recipe, pantry, today, horizonDays)
        if (recipeMatches.containsKey(key) || !computingMatches.add(key)) return
        viewModelScope.launch {
            try {
                val match = withContext(Dispatchers.Default) {
                    RecipeMatcher.match(recipe, pantry, today, StapleAssumptions(assumedStaples),
                        horizonDays, ingredientMappings, recipeIngredientApprovals)
                }
                recipeMatches = recipeMatches + (key to match)
            } finally {
                computingMatches.remove(key)
            }
        }
    }

    fun matchFor(recipe: Recipe, pantry: List<GroceryItem>, today: LocalDate, horizonDays: Long = 3) =
        recipeMatches[matchKey(recipe, pantry, today, horizonDays)]

    fun openRecipe(recipe: Recipe) {
        detail = recipe
        userFacts = savedFacts[recipe.id]
        loadFactsFor(recipe)
    }

    fun approveRecipeIngredient(recipe: Recipe, required: String, candidate: String,
        relation: IngredientRelation, pantry: List<GroceryItem>, today: LocalDate) {
        val resolution = IngredientResolver.resolve(required, candidate, ingredientMappings)
        if (resolution.satisfiesRequirement || !resolution.requiresConfirmation || resolution.relation != relation ||
            (relation != IngredientRelation.CATEGORY && relation != IngredientRelation.SUBSTITUTE)) {
            localMessage = "This candidate is not an eligible recipe-scoped substitution."
            return
        }
        val approval = RecipeIngredientApproval(recipe.id, required, candidate, relation)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { recipeIngredientApprovalStore.approve(approval) }
                recipeIngredientApprovals = withContext(Dispatchers.IO) { recipeIngredientApprovalStore.approvals() }
                recipeMatches = recipeMatches.filterKeys { it.recipe.id != recipe.id }
                loadRecipeMatch(recipe, pantry, today)
                localMessage = "Approved $candidate for ${recipe.name} only (${relation.name.lowercase()}); no global synonym was added."
            } catch (e: Exception) { localMessage = "Could not save this recipe-scoped approval." }
        }
    }

    fun saveFacts(recipeId: String, facts: RecipeFacts) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { factsStore.save(recipeId, facts) }
                userFacts = withContext(Dispatchers.IO) { factsStore.load(recipeId) }
                savedFacts = savedFacts + (recipeId to userFacts)
                localMessage = "Recipe metadata saved."
            } catch (e: Exception) { localMessage = "Could not save recipe metadata." }
        }
    }

    fun save(draft: RecipeDraft, id: String?, done: () -> Unit) = local {
        val recipe = withContext(Dispatchers.IO) { store.save(draft, id) }
        refresh()
        detail = recipe
        done()
    }

    fun delete(id: String) = local {
        withContext(Dispatchers.IO) { store.delete(id); factsStore.delete(id) }
        savedFacts = savedFacts - id
        refresh()
        detail = null
    }

    fun isFavourite(recipe: Recipe): Boolean {
        val providerKey = if (recipe.id.startsWith("personal:")) "personal" else "themealdb"
        return favourites.any { it.provider == providerKey && it.id == recipe.id }
    }

    fun toggleFavourite(recipe: Recipe) {
        val providerKey = if (recipe.id.startsWith("personal:")) "personal" else "themealdb"
        local {
            withContext(Dispatchers.IO) {
                if (favourites.any { it.provider == providerKey && it.id == recipe.id }) {
                    favouritesStore.remove(providerKey, recipe.id)
                } else {
                    favouritesStore.put(RecipeFavorite(providerKey, recipe.id, recipe.name, recipe.thumbnailUrl))
                }
            }
            refresh()
        }
    }

    fun openFavourite(favourite: RecipeFavorite) {
        request?.cancel()
        loading = true
        request = viewModelScope.launch {
            try {
                detail = if (favourite.provider == "personal") {
                    personal.firstOrNull { it.id == favourite.id }
                        ?: Recipe(favourite.id, favourite.name, emptyList(),
                            providerId = favourite.id, attribution = "Personal recipe")
                } else {
                    provider.getDetails(favourite.id)
                        ?: Recipe(favourite.id, favourite.name, emptyList(), thumbnailUrl = favourite.thumbnailUrl,
                            providerId = favourite.id, attribution = "TheMealDB")
                }
                userFacts = withContext(Dispatchers.IO) { factsStore.load(favourite.id) }
                savedFacts = savedFacts + (favourite.id to userFacts)
                detail?.let(::loadFactsFor)
                if (detail?.ingredients.isNullOrEmpty()) {
                    localMessage = "Saved favourite; full recipe details are currently unavailable."
                } else localMessage = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detail = Recipe(favourite.id, favourite.name, emptyList(), thumbnailUrl = favourite.thumbnailUrl,
                    providerId = favourite.id, attribution = if (favourite.provider == "personal") "Personal recipe" else "TheMealDB")
                localMessage = "Saved favourite; full recipe details could not be loaded offline."
            } finally {
                if (isActive) loading = false
            }
        }
    }

    fun addConfirmedShoppingIngredient(name: String, amount: Double, unit: String) {
        if (name.isBlank() || !amount.isFinite() || amount <= 0 || unit.isBlank()) {
            localMessage = "Enter a positive amount and a unit first."
            return
        }
        viewModelScope.launch {
            try {
                shoppingLock.withLock {
                    val added = pantry.ensureShoppingAmount(ShoppingEntry(name.trim(), amount, unit.trim()))
                    localMessage = if (added) "Added to your shopping list." else "Already on your list or unit needs review."
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { localMessage = "Could not update the shopping list." }
        }
    }

    fun addMissing(recipe: Recipe, selected: Set<Int>) {
        viewModelScope.launch {
            try {
                shoppingLock.withLock {
                    val currentPantry = pantry.observeGroceries().first()
                    val picked = recipe.ingredients.filterIndexed { index, _ -> index in selected }
                    var added = 0
                    var needsConfirmation = false
                    for (ingredient in picked) {
                        val assessed = PantryRecipeAssessment.assess(ingredient, currentPantry,
                            staples = StapleAssumptions(assumedStaples), mappings = ingredientMappings)
                        if (assessed.status == IngredientQuantityStatus.ASSUMED_STAPLE ||
                            assessed.status == IngredientQuantityStatus.SUFFICIENT) continue
                        val missing = assessed.shortfall
                        val unit = assessed.unit
                        if (missing == null || unit == null) {
                            needsConfirmation = true
                            continue
                        }
                        if (pantry.ensureShoppingAmount(ShoppingEntry(ingredient.name, missing, unit))) added++
                    }
                    localMessage = when {
                        added > 0 && needsConfirmation -> "Added calculable gaps. Confirm amounts for ingredients with unclear measures."
                        added > 0 -> "Added missing amounts to your shopping list."
                        needsConfirmation -> "Confirm an amount and unit for unclear recipe measures before adding."
                        else -> "Already on your list or nothing selected."
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { localMessage = "Could not update the shopping list. Please retry." }
        }
    }

    private fun normalize(value: String) = value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun convert(amount: Double, unit: String, to: String): Double? {
        val source = normalizeUnit(unit) ?: return null
        val target = normalizeUnit(to) ?: return null
        if (source.first != target.first) return null
        return amount * source.second / target.second
    }

    private fun normalizeUnit(unit: String): Pair<String, Double>? = when (unit.trim().lowercase()) {
        "g", "gram", "grams" -> "mass" to 1.0
        "kg", "kilogram", "kilograms" -> "mass" to 1000.0
        "ml", "milliliter", "milliliters" -> "volume" to 1.0
        "l", "liter", "liters", "litre", "litres" -> "volume" to 1000.0
        "pc", "pcs", "piece", "pieces" -> "count" to 1.0
        else -> null
    }
}

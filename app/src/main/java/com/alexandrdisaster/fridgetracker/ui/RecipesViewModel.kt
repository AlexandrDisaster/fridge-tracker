package com.alexandrdisaster.fridgetracker.ui

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alexandrdisaster.fridgetracker.core.*
import com.alexandrdisaster.fridgetracker.recipes.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

internal enum class RecipeMode { Search, Fridge, Personal }

internal class RecipesViewModel(
    private val provider: RecipeProvider,
    private val store: PersonalRecipeStore,
    private val pantry: PantryRepository,
) : ViewModel() {
    var mode by mutableStateOf(RecipeMode.Search)
        private set
    var query by mutableStateOf("")
    var results by mutableStateOf(emptyList<Recipe>())
        private set
    var personal by mutableStateOf(emptyList<Recipe>())
        private set
    var detail by mutableStateOf<Recipe?>(null)
    var loading by mutableStateOf(false)
        private set
    var searched by mutableStateOf(false)
        private set
    var networkError by mutableStateOf<String?>(null)
        private set
    var localMessage by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
        private set
    private var request: Job? = null
    private val shoppingLock = Mutex()

    init { reload() }

    fun reload() = local { refresh() }
    private suspend fun refresh() {
        personal = withContext(Dispatchers.IO) { store.list() }
    }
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
        val fridge = mode == RecipeMode.Fridge
        request?.cancel()
        results = emptyList()
        searched = true
        networkError = null
        loading = true
        request = viewModelScope.launch {
            try {
                results = if (!fridge) provider.searchByName(term) else coroutineScope {
                    // Bound fan-out; start with the next usable ingredients to expire.
                    val seeds = stock.filter { !it.expiryDate.isBefore(LocalDate.now()) && it.amount > 0 }
                        .sortedBy { it.expiryDate }.map { it.name.trim() }.distinctBy { it.lowercase() }.take(3)
                    val groups = seeds.map { async { provider.searchByIngredient(it).take(4) } }.awaitAll()
                    groups.flatten().distinctBy { it.id }.map { async { provider.getDetails(it.id) } }
                        .awaitAll().filterNotNull()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                networkError = "Could not load TheMealDB recipes. Check your connection and retry. Personal recipes work offline."
            } finally {
                if (isActive) loading = false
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
            catch (e: Exception) { localMessage = e.message ?: "Could not access personal recipes." }
            finally { saving = false }
        }
    }

    fun save(draft: RecipeDraft, id: String?, done: () -> Unit) = local {
        val recipe = withContext(Dispatchers.IO) { store.save(draft, id) }
        refresh()
        detail = recipe
        done()
    }
    fun delete(id: String) = local {
        withContext(Dispatchers.IO) { store.delete(id) }
        refresh()
        detail = null
    }

    fun addMissing(recipe: Recipe, selected: Set<Int>) {
        viewModelScope.launch {
            try {
                shoppingLock.withLock {
                    val match = RecipeMatcher.match(recipe, pantry.observeGroceries().first())
                    val chosen = match.copy(ingredients = match.ingredients.filterIndexed { i, _ -> i in selected })
                    val entries = RecipeMatcher.shoppingAdditions(chosen, pantry.observeShoppingItems().first())
                    entries.forEach { pantry.addShoppingItem(it) }
                    localMessage = if (entries.isEmpty()) "Nothing new to add." else "Added to shopping: " + entries.joinToString { it.name }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { localMessage = "Could not finish adding ingredients. Check your shopping list and retry." }
        }
    }
}

package com.alexandrdisaster.fridgetracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.ProductRestockThreshold
import com.alexandrdisaster.fridgetracker.core.ProductRestockThresholdStore
import com.alexandrdisaster.fridgetracker.core.PantryRepository
import com.alexandrdisaster.fridgetracker.core.ShoppingEntry
import com.alexandrdisaster.fridgetracker.core.ShoppingItem
import com.alexandrdisaster.fridgetracker.core.ShoppingSuggestion
import com.alexandrdisaster.fridgetracker.core.ShoppingSuggestionEngine
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PantryUiState(
    val groceries: List<GroceryItem> = emptyList(),
    val shoppingItems: List<ShoppingItem> = emptyList(),
    val suggestions: List<ShoppingSuggestion> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val restockThresholds: Map<String, ProductRestockThreshold> = emptyMap(),
)

class GroceryViewModel(
    private val repository: PantryRepository,
    private val thresholdStore: ProductRestockThresholdStore,
) : ViewModel() {
    private val errors = MutableStateFlow<String?>(null)
    private val thresholdValues = MutableStateFlow(ProductRestockThresholdStore.SUGGESTED)

    val state: StateFlow<PantryUiState> = combine(
        repository.observeGroceries(),
        repository.observeShoppingItems(),
        errors,
        thresholdValues,
    ) { groceries, shoppingItems, error, thresholds ->
        PantryUiState(
            groceries = groceries,
            shoppingItems = shoppingItems,
            suggestions = ShoppingSuggestionEngine.generate(groceries, shoppingItems, LocalDate.now(), thresholds = thresholds),
            isLoading = false,
            error = error,
            restockThresholds = thresholds,
        )
    }.catch { cause ->
        emit(PantryUiState(isLoading = false, error = cause.message ?: "Could not load pantry data."))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PantryUiState())

    init {
        viewModelScope.launch {
            thresholdValues.value = withContext(kotlinx.coroutines.Dispatchers.IO) {
                ProductRestockThresholdStore.effective(
                    ProductRestockThresholdStore.SUGGESTED,
                    thresholdStore.list(), thresholdStore.disabled(),
                )
            }
        }
        launchOperation { repository.processExpiredItems(LocalDate.now()) }
    }

    fun saveRestockThreshold(name: String, amount: Double?, unit: String) {
        if (name.isBlank() || (amount != null && (!amount.isFinite() || amount <= 0 || unit.isBlank()))) return
        viewModelScope.launch {
            try {
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    thresholdStore.save(name, amount?.let { ProductRestockThreshold(it, unit) })
                }
                thresholdValues.value = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ProductRestockThresholdStore.effective(
                        ProductRestockThresholdStore.SUGGESTED,
                        thresholdStore.list(), thresholdStore.disabled(),
                    )
                }
            } catch (e: Exception) { errors.value = e.message ?: "Could not save threshold." }
        }
    }

    fun saveGrocery(
        name: String,
        amount: Double,
        unit: String,
        expiryDate: LocalDate,
        existingId: String? = null,
    ) {
        val cleanName = name.trim()
        val cleanUnit = unit.trim()
        if (cleanName.isEmpty() || cleanUnit.isEmpty() || !amount.isFinite() || amount <= 0.0) {
            errors.value = "Enter a name, a positive amount, and a unit."
            return
        }
        val item = GroceryItem(
            id = existingId ?: UUID.randomUUID().toString(),
            name = cleanName,
            amount = amount,
            unit = cleanUnit,
            expiryDate = expiryDate,
        )
        launchOperation { repository.saveGrocery(item) }
    }

    fun adjustAmount(item: GroceryItem, delta: Double) {
        if (!delta.isFinite() || delta == 0.0) return
        launchOperation { repository.adjustAmount(item.id, delta) }
    }

    fun finishGrocery(item: GroceryItem) = adjustAmount(item, -item.amount)

    fun removeGrocery(groceryId: String) =
        launchOperation { repository.removeGrocery(groceryId) }

    fun addShoppingItem(name: String, amount: Double, unit: String) {
        val cleanName = name.trim()
        val cleanUnit = unit.trim()
        if (cleanName.isEmpty() || cleanUnit.isEmpty() || !amount.isFinite() || amount <= 0.0) {
            errors.value = "Enter a name, a positive amount, and a unit."
            return
        }
        launchOperation { repository.addShoppingItem(ShoppingEntry(cleanName, amount, cleanUnit)) }
    }

    fun addSuggestion(suggestion: ShoppingSuggestion) {
        addShoppingItem(suggestion.name, suggestion.suggestedAmount, suggestion.unit)
    }

    fun restockShoppingItem(
        shoppingItemId: String,
        name: String,
        amount: Double,
        unit: String,
        expiryDate: LocalDate,
    ) {
        val cleanName = name.trim()
        val cleanUnit = unit.trim()
        if (cleanName.isEmpty() || cleanUnit.isEmpty() || !amount.isFinite() || amount <= 0.0) {
            errors.value = "Enter a name, a positive amount, and a unit."
            return
        }
        launchOperation {
            repository.restockShoppingItem(shoppingItemId, cleanName, amount, cleanUnit, expiryDate)
        }
    }

    fun setShoppingItemChecked(itemId: String, checked: Boolean) =
        launchOperation { repository.setShoppingItemChecked(itemId, checked) }

    fun removeShoppingItem(itemId: String) =
        launchOperation { repository.removeShoppingItem(itemId) }

    fun clearError() {
        errors.value = null
    }

    private fun launchOperation(operation: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                operation()
            } catch (cause: Exception) {
                errors.value = cause.message ?: "Something went wrong. Please try again."
            }
        }
    }
}

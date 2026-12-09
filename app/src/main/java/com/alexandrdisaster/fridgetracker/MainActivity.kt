package com.alexandrdisaster.fridgetracker

import com.alexandrdisaster.fridgetracker.ui.RecipesViewModel
import com.alexandrdisaster.fridgetracker.recipes.PersonalRecipeStore
import com.alexandrdisaster.fridgetracker.recipes.RecipeFavoritesStore
import com.alexandrdisaster.fridgetracker.core.ProductRestockThresholdStore
import com.alexandrdisaster.fridgetracker.core.IngredientNameMappingStore
import com.alexandrdisaster.fridgetracker.core.RecipeIngredientApprovalStore
import com.alexandrdisaster.fridgetracker.recipes.TheMealDbProvider
import com.alexandrdisaster.fridgetracker.recipes.assessment.StapleAssumptionsStore
import com.alexandrdisaster.fridgetracker.recipes.metadata.RecipeFactsStore
import com.alexandrdisaster.fridgetracker.recipes.metadata.RecipeKitchenSettingsStore
import java.io.File
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alexandrdisaster.fridgetracker.data.RoomPantryRepository
import com.alexandrdisaster.fridgetracker.notifications.ExpiryNotificationScheduler
import com.alexandrdisaster.fridgetracker.ui.FridgeTheme
import com.alexandrdisaster.fridgetracker.ui.GroceryScreen
import com.alexandrdisaster.fridgetracker.ui.GroceryViewModel

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ExpiryNotificationScheduler.schedule(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val ingredientMappings = IngredientNameMappingStore(File(filesDir, "ingredient-mappings.properties"))
        val recipeIngredientApprovals = RecipeIngredientApprovalStore(File(filesDir, "recipe-ingredient-approvals.properties"))
        val kitchenSettings = RecipeKitchenSettingsStore(File(filesDir, "recipe-kitchen.properties"))
        val repository = RoomPantryRepository(applicationContext, ingredientMappings)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                when (modelClass) {
                    GroceryViewModel::class.java -> GroceryViewModel(repository, ProductRestockThresholdStore(File(filesDir, "restock-thresholds.properties")))
                    RecipesViewModel::class.java -> RecipesViewModel(TheMealDbProvider(), PersonalRecipeStore(File(filesDir, "recipes")), repository, RecipeFavoritesStore(File(filesDir, "recipe-favourites.properties")), StapleAssumptionsStore(File(filesDir, "recipe-staples.properties")), RecipeFactsStore(File(filesDir, "recipe-facts")), ingredientMappings, kitchenSettings, recipeIngredientApprovals)
                    else -> error("Unknown ViewModel: $modelClass")
                } as T
        }

        setContent {
            FridgeTheme {
                val groceryViewModel: GroceryViewModel = viewModel(factory = factory)
                GroceryScreen(groceryViewModel, viewModel(factory = factory))
            }
        }
    }
}

package com.alexandrdisaster.fridgetracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.alexandrdisaster.fridgetracker.recipes.*

@Composable
internal fun RecipesScreen(vm: RecipesViewModel, pantry: PantryUiState, modifier: Modifier) {
    var editor by rememberSaveable { mutableStateOf(false) }
    val detail = vm.detail
    val back = { if (editor) editor = false else vm.detail = null }
    BackHandler(enabled = editor || detail != null) { if (!vm.saving) back() }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        vm.localMessage?.let { message ->
            TextButton(onClick = { vm.localMessage = null }) { Text("$message · Dismiss") }
        }
        when {
            editor -> RecipeEditor(detail, vm.saving, { editor = false }) {
                vm.save(it, detail?.id) { editor = false }
            }
            detail != null -> {
                TextButton(onClick = back, enabled = !vm.saving) { Text("Back to recipes") }
                RecipeDetails(detail, pantry, vm, onEdit = { editor = true })
            }
            else -> {
                TabRow(selectedTabIndex = vm.mode.ordinal) {
                    RecipeMode.entries.forEach { mode ->
                        Tab(selected = vm.mode == mode, onClick = { if (vm.mode != mode) vm.switch(mode) },
                            text = { Text(when (mode) {
                                RecipeMode.Search -> "Search"
                                RecipeMode.Fridge -> "My fridge"
                                RecipeMode.Personal -> "Personal"
                            }) })
                    }
                }
                when (vm.mode) {
                    RecipeMode.Personal -> {
                        Row {
                            Button(onClick = { editor = true }, enabled = !vm.saving) { Text("Create recipe") }
                            TextButton(onClick = vm::reload, enabled = !vm.saving) { Text("Refresh") }
                        }
                        if (!vm.saving && vm.personal.isEmpty()) Text("No personal recipes yet. Saved recipes are available offline.")
                    }
                    RecipeMode.Search -> {
                        OutlinedTextField(vm.query, { vm.query = it }, Modifier.fillMaxWidth(),
                            label = { Text("Recipe name") }, singleLine = true)
                        Button(onClick = { vm.discover(pantry.groceries) }, enabled = vm.query.isNotBlank() && !vm.loading) {
                            Text("Search TheMealDB")
                        }
                    }
                    RecipeMode.Fridge -> {
                        Text("Cook with my fridge", style = MaterialTheme.typography.titleMedium)
                        Text("Find meals using your next ingredients to expire. Personal recipes are matched offline.")
                        Button(onClick = { vm.discover(pantry.groceries) }, enabled = !vm.loading && pantry.groceries.isNotEmpty()) {
                            Text("Find TheMealDB matches")
                        }
                        if (pantry.groceries.isEmpty()) Text("Add items to your fridge to discover matches.")
                    }
                }
                if (vm.loading || vm.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                vm.networkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val ranked = remember(vm.results, vm.personal, vm.mode, pantry.groceries) {
                    val recipes = when (vm.mode) {
                        RecipeMode.Fridge -> vm.results + vm.personal
                        RecipeMode.Search -> vm.results
                        RecipeMode.Personal -> vm.personal
                    }
                    if (vm.mode == RecipeMode.Fridge) RecipeMatcher.rank(recipes, pantry.groceries)
                    else recipes.map { RecipeMatcher.match(it, pantry.groceries) }
                }
                if (vm.searched && !vm.loading && vm.networkError == null && ranked.isEmpty()) Text("No recipes found.")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ranked) { match ->
                        OutlinedCard(onClick = { vm.detail = match.recipe }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(match.recipe.name, style = MaterialTheme.typography.titleMedium)
                                Text(source(match.recipe))
                                if (vm.mode == RecipeMode.Fridge) Text("${match.presentCount} present · ${match.missingCount} missing · ${match.nearExpiryCount} use soon")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun source(recipe: Recipe) = if (recipe.id.startsWith("personal:")) "Personal recipe" else "Source: TheMealDB"

@Composable
private fun RecipeDetails(recipe: Recipe, pantry: PantryUiState, vm: RecipesViewModel, onEdit: () -> Unit) {
    val match = remember(recipe, pantry.groceries) { RecipeMatcher.match(recipe, pantry.groceries) }
    var selected by remember(match, pantry.shoppingItems) { mutableStateOf(emptySet<Int>()) }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(recipe.name, style = MaterialTheme.typography.headlineSmall)
        Text(source(recipe))
        Text(listOfNotNull(recipe.category, recipe.area).joinToString(" · "))
        Text("Ingredients", style = MaterialTheme.typography.titleMedium)
        match.ingredients.forEachIndexed { i, line ->
            val missing = line.status == IngredientStatus.MISSING
            val queued = missing && RecipeMatcher.shoppingAdditions(match.copy(ingredients = listOf(line)), pantry.shoppingItems).isEmpty()
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (missing) Checkbox(i in selected, onCheckedChange = { checked ->
                    selected = if (checked) selected + i else selected - i
                }, enabled = !queued)
                val label = if (queued) "on shopping list" else line.status.name.lowercase()
                Text(listOfNotNull(line.ingredient.measure, line.ingredient.name).joinToString(" ") + " · " + label)
            }
        }
        Button(onClick = { vm.addMissing(recipe, selected); selected = emptySet() }, enabled = selected.isNotEmpty()) {
            Text("Add selected missing ingredients")
        }
        Text("Preparation", style = MaterialTheme.typography.titleMedium)
        Text(recipe.instructions?.takeIf { it.isNotBlank() } ?: "No instructions supplied.")
        if (recipe.id.startsWith("personal:")) Row {
            Button(onClick = onEdit, enabled = !vm.saving) { Text("Edit") }
            TextButton(onClick = { confirm = true }, enabled = !vm.saving) { Text("Delete") }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete ${recipe.name}?") },
        text = { Text("This cannot be undone.") },
        confirmButton = { TextButton(onClick = { confirm = false; vm.delete(recipe.id) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable
private fun RecipeEditor(recipe: Recipe?, saving: Boolean, cancel: () -> Unit, save: (RecipeDraft) -> Unit) {
    var name by rememberSaveable { mutableStateOf(recipe?.name.orEmpty()) }
    var instructions by rememberSaveable { mutableStateOf(recipe?.instructions.orEmpty()) }
    var names by rememberSaveable { mutableStateOf(ArrayList(recipe?.ingredients?.map { it.name } ?: listOf(""))) }
    var measures by rememberSaveable { mutableStateOf(ArrayList(recipe?.ingredients?.map { it.measure.orEmpty() } ?: listOf(""))) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (recipe == null) "Create personal recipe" else "Edit recipe", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it }, label = { Text("Recipe name") })
        names.indices.forEach { i ->
            OutlinedTextField(names[i], { names = ArrayList(names).apply { set(i, it) } }, label = { Text("Ingredient ${i + 1}") })
            OutlinedTextField(measures[i], { measures = ArrayList(measures).apply { set(i, it) } }, label = { Text("Measure (optional)") })
            if (names.size > 1) TextButton(onClick = {
                names = ArrayList(names).apply { removeAt(i) }; measures = ArrayList(measures).apply { removeAt(i) }
            }) { Text("Remove ingredient ${i + 1}") }
        }
        TextButton(onClick = { names = ArrayList(names + ""); measures = ArrayList(measures + "") }) { Text("Add ingredient") }
        OutlinedTextField(instructions, { instructions = it }, label = { Text("Preparation instructions") })
        Row {
            Button(enabled = !saving && name.isNotBlank() && names.all(String::isNotBlank) && instructions.isNotBlank(),
                onClick = { save(RecipeDraft(name, names.indices.map { RecipeIngredient(names[it], measures[it]) }, instructions)) }) { Text("Save") }
            TextButton(onClick = cancel, enabled = !saving) { Text("Cancel") }
        }
    }
}

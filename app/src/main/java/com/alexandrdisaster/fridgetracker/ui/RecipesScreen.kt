package com.alexandrdisaster.fridgetracker.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.alexandrdisaster.fridgetracker.core.GroceryItem
import com.alexandrdisaster.fridgetracker.core.IngredientNameMapping
import com.alexandrdisaster.fridgetracker.core.IngredientRelation
import com.alexandrdisaster.fridgetracker.core.IngredientResolver
import com.alexandrdisaster.fridgetracker.core.ShoppingItem
import com.alexandrdisaster.fridgetracker.recipes.*
import com.alexandrdisaster.fridgetracker.recipes.assessment.*
import com.alexandrdisaster.fridgetracker.recipes.metadata.*
import com.alexandrdisaster.fridgetracker.recipes.metadata.Target as RecipeTemperatureTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.time.LocalDate
import javax.net.ssl.HttpsURLConnection

@Composable
internal fun RecipesScreen(vm: RecipesViewModel, pantry: PantryUiState, modifier: Modifier) {
    var editor by rememberSaveable { mutableStateOf(false) }
    val detail = vm.detail
    val owner = LocalLifecycleOwner.current
    var today by remember { mutableStateOf(LocalDate.now()) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) today = LocalDate.now() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(pantry.groceries, today, vm.useSoonDays, vm.personal) { vm.refreshUseSoon(pantry.groceries, today) }
    LaunchedEffect(vm.results, pantry.groceries, today, vm.ingredientMappings, vm.assumedStaples, vm.recipeIngredientApprovals) {
        vm.results.forEach { recipe ->
            vm.loadFactsFor(recipe)
            vm.loadRecipeMatch(recipe, pantry.groceries, today)
        }
    }
    BackHandler(editor || detail != null) { if (!vm.saving) { if (editor) editor = false else vm.detail = null } }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        vm.localMessage?.let { TextButton(onClick = { vm.localMessage = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("$it  ·  Dismiss") } }
        when {
            editor -> RecipeEditor(detail, vm.saving, { editor = false }) { vm.save(it, detail?.id) { editor = false } }
            detail != null -> RecipeDetail(detail, pantry.groceries, pantry.shoppingItems, today, vm) { editor = true }
            else -> {
                Text("Recipes", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
                TabRow(selectedTabIndex = vm.mode.ordinal) {
                    listOf(RecipeMode.Discover, RecipeMode.Favorites, RecipeMode.Personal).forEach { mode ->
                        Tab(vm.mode == mode, { if (vm.mode != mode) vm.switch(mode) }, text = {
                            Text(when (mode) { RecipeMode.Discover -> "Discover"; RecipeMode.Favorites -> "Favourites"; RecipeMode.Personal -> "My Recipes" })
                        })
                    }
                }
                when (vm.mode) {
                    RecipeMode.Discover -> Discover(vm, pantry.groceries, today)
                    RecipeMode.Favorites -> Favorites(vm)
                    RecipeMode.Personal -> Personal(vm) { editor = true }
                }
            }
        }
    }
}

@Composable
private fun Discover(vm: RecipesViewModel, groceries: List<GroceryItem>, today: LocalDate) {
    var equipment by rememberSaveable { mutableStateOf("Any equipment") }
    var sort by rememberSaveable { mutableStateOf("Best fridge match") }
    var duration by rememberSaveable { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf("") }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var showStaples by rememberSaveable { mutableStateOf(false) }
    var showKitchen by rememberSaveable { mutableStateOf(false) }
    var showMappings by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(vm.query, { vm.query = it }, Modifier.fillMaxWidth().padding(top = 10.dp),
                label = { Text("Search recipes by name") }, singleLine = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.fridgeSearch = false; vm.discover(groceries) }, enabled = vm.query.isNotBlank() && !vm.loading, modifier = Modifier.weight(0.8f)) { Text("Search") }
                OutlinedButton(onClick = { vm.fridgeSearch = true; vm.discover(groceries) }, enabled = !vm.loading, modifier = Modifier.weight(1.2f)) { Text("Cook with my fridge", maxLines = 2) }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CookbookDoodle(Modifier.size(42.dp)); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Use it soon", style = MaterialTheme.typography.titleLarge)
                            Text("Fresh ingredients approaching their date")
                        }
                        TextButton(onClick = { showMore = !showMore }) { Text(if (showMore) "Less" else "More") }
                    }
                    Text("Recommendation horizon: ${vm.useSoonDays} days")
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { showKitchen = true }) { Text("My kitchen") }
                        TextButton(onClick = { showMappings = true }) { Text("Ingredient mappings") }
                    }
                    TextButton(onClick = { showStaples = true }) { Text("Edit assumed pantry staples") }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1, 3, 5, 7).forEach { days ->
                            FilterChip(vm.useSoonDays == days, { vm.useSoonDays = days }, label = { Text("${days}d") })
                        }
                    }
                    when {
                        vm.useSoonLoading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        vm.useSoonError != null -> Text(vm.useSoonError!!, color = MaterialTheme.colorScheme.error)
                        vm.useSoonResults.isEmpty() -> Text(
                            if (groceries.none { !it.expiryDate.isBefore(today) && !it.expiryDate.isAfter(today.plusDays(vm.useSoonDays.toLong())) })
                                "Nothing fresh is near its expiry date. Check pantry dates for relevant ideas."
                            else "No suitable recipes found for these ingredients yet.",
                        )
                    }
                }
            }
        }
        if (!vm.useSoonLoading) {
            items(vm.useSoonResults.take(if (showMore) 10 else 3), key = { "soon-${it.id}" }) { recipe ->
                RecipeCard(recipe, groceries, today, vm, soon = true)
            }
        }
        item {
            Text("Browse recipes", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterMenu("Sort", sort, menu == "sort", { menu = if (menu == "sort") "" else "sort" },
                    listOf("Best fridge match", "Use soon-expiring", "Fastest known time", "Preferred appliance", "Quick & easy")) { sort = it; menu = "" }
                FilterMenu("Time", durationName(duration), menu == "time", { menu = if (menu == "time") "" else "time" },
                    listOf("Any time", "Up to 15 min", "Up to 30 min", "Up to 60 min", "Include estimates")) {
                    duration = listOf("Any time", "Up to 15 min", "Up to 30 min", "Up to 60 min", "Include estimates").indexOf(it); menu = ""
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Any equipment", "Air fryer", "Air fryer only", "Oven", "Hob", "Microwave", "Blender", "No-cook", "Unknown").forEach { option ->
                    FilterChip(selected = equipment == option, onClick = { equipment = option }, label = { Text(option) })
                }
                FilterChip(selected = vm.kitchenSettings.onlyEquipmentOwned,
                    onClick = { vm.setOnlyEquipmentOwned(!vm.kitchenSettings.onlyEquipmentOwned) },
                    label = { Text("Only equipment I own") })
            }
            Text("Filters use stated equipment only; they do not infer alternative cooking methods.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.networkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (vm.searched && !vm.loading && vm.networkError == null && vm.results.isEmpty()) Text("No matches. Try another search.")
        }
        items(sortRecipes(vm.results, groceries, today, sort, equipment, duration, vm.assumedStaples,
            vm.ingredientMappings, vm.kitchenSettings, { vm.factsFor(it) },
            { vm.matchFor(it, groceries, today) }), key = { "r-${it.id}" }) { recipe ->
            RecipeCard(recipe, groceries, today, vm, quickEasy = sort == "Quick & easy")
        }
    }
    if (showStaples) AlertDialog(
        onDismissRequest = { showStaples = false },
        title = { Text("Assumed pantry staples") },
        text = {
            Column {
                Text("When enabled, these are treated as assumed available—not measured stock.")
                listOf("water", "salt", "ground black pepper").forEach { name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(name in vm.assumedStaples, { vm.setStapleAssumed(name, it) })
                        Text(name.replaceFirstChar(Char::uppercase))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showStaples = false }) { Text("Done") } },
    )
    if (showKitchen) KitchenSettingsDialog(vm) { showKitchen = false }
    if (showMappings) IngredientMappingsDialog(vm) { showMappings = false }
    }
}

@Composable
private fun FilterMenu(label: String, value: String, expanded: Boolean, click: () -> Unit, choices: List<String>, select: (String) -> Unit) {
    Box {
        OutlinedButton(onClick = click, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { Text(value) }
        DropdownMenu(expanded, onDismissRequest = { if (expanded) click() }) {
            choices.forEach { choice -> DropdownMenuItem(text = { Text(choice) }, onClick = { select(choice) }) }
        }
    }
}

@Composable
private fun KitchenSettingsDialog(vm: RecipesViewModel, onDismiss: () -> Unit) {
    var preferred by rememberSaveable { mutableStateOf(vm.kitchenSettings.preferredAppliance) }
    val choices = listOf("Oven", "Air fryer", "Hob / pan", "Microwave", "Blender", "Food processor", "Slow cooker", "Pressure cooker")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("My kitchen equipment") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                choices.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item in vm.kitchenSettings.ownedEquipment,
                            { vm.setOwnedEquipment(item, it) })
                        Text(item)
                    }
                }
                OutlinedTextField(preferred, { preferred = it }, label = { Text("Preferred appliance") },
                    supportingText = { Text("Used for ranking only; it does not imply a valid substitution.") })
            }
        },
        confirmButton = { TextButton(onClick = { vm.setPreferredAppliance(preferred); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun IngredientMappingsDialog(vm: RecipesViewModel, onDismiss: () -> Unit) {
    var alias by rememberSaveable { mutableStateOf("") }
    var canonical by rememberSaveable { mutableStateOf("") }
    var localIngredient by rememberSaveable { mutableStateOf("") }
    var providerTerm by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ingredient mappings") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Mappings are stored only on this device. Confirm an alias only when you consider the ingredients equivalent.")
                OutlinedTextField(alias, { alias = it }, label = { Text("Ingredient alias") }, singleLine = true)
                OutlinedTextField(canonical, { canonical = it }, label = { Text("Canonical ingredient") }, singleLine = true)
                TextButton(enabled = alias.isNotBlank() && canonical.isNotBlank(), onClick = {
                    vm.saveIngredientMapping(alias, canonical); alias = ""; canonical = ""
                }) { Text("Save ingredient mapping") }
                vm.ingredientMappings.forEach { mapping ->
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${mapping.alias} → ${mapping.canonical}", Modifier.weight(1f))
                            TextButton(onClick = { vm.removeIngredientMapping(mapping.alias) }) { Text("Remove") }
                        }
                        val relation = IngredientResolver.resolve(mapping.alias, mapping.canonical)
                        if (relation.relation == IngredientRelation.SUBSTITUTE || relation.relation == IngredientRelation.CATEGORY) {
                            Text("Review: this existing global mapping is a ${relation.relation.name.lowercase()} match, not an equivalent synonym. It has not been rewritten.",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                HorizontalDivider()
                Text("Provider search terms are separate from ingredient identity.")
                OutlinedTextField(localIngredient, { localIngredient = it }, label = { Text("Local ingredient name") }, singleLine = true)
                OutlinedTextField(providerTerm, { providerTerm = it }, label = { Text("TheMealDB search name") }, singleLine = true)
                TextButton(enabled = localIngredient.isNotBlank() && providerTerm.isNotBlank(), onClick = {
                    vm.saveProviderSearchMapping(localIngredient, providerTerm); localIngredient = ""; providerTerm = ""
                }) { Text("Save provider search name") }
                vm.providerSearchMappings.forEach { mapping ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${mapping.ingredientName} → ${mapping.providerTerm}", Modifier.weight(1f))
                        TextButton(onClick = { vm.removeProviderSearchMapping(mapping.ingredientName) }) { Text("Remove") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun Favorites(vm: RecipesViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
        label = { Text("Search favourites") }, singleLine = true)
    val filtered = vm.favourites.filter { it.name.contains(query, true) }
    if (filtered.isEmpty()) EmptyCookbook("No favourites yet", "Tap a heart to save a recipe here.")
    else LazyColumn(contentPadding = PaddingValues(bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(filtered, key = { it.key }) { fav ->
            Card(onClick = { vm.openFavourite(fav) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RecipePhoto(fav.thumbnailUrl, fav.name, Modifier.size(width = 108.dp, height = 88.dp))
                    Column(Modifier.weight(1f).padding(10.dp)) {
                        Text(fav.name, style = MaterialTheme.typography.titleMedium)
                        Text(if (fav.provider == "personal") "Your recipe" else "TheMealDB · saved card")
                    }
                    IconButton(onClick = {
                        vm.toggleFavourite(Recipe(fav.id, fav.name, emptyList(), thumbnailUrl = fav.thumbnailUrl))
                    }) { Text("♥", color = MaterialTheme.colorScheme.secondary) }
                }
            }
        }
    }
}

@Composable
private fun Personal(vm: RecipesViewModel, create: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = create, enabled = !vm.saving) { Text("Create recipe") }
        TextButton(onClick = vm::reload, enabled = !vm.saving) { Text("Refresh") }
    }
    Text("Saved on this device · available offline", style = MaterialTheme.typography.bodySmall)
    if (!vm.saving && vm.personal.isEmpty()) EmptyCookbook("Your cookbook is waiting", "Add your own ingredients and method.")
    else LazyColumn(contentPadding = PaddingValues(bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(vm.personal, key = { it.id }) { recipe ->
            RecipeCard(recipe, emptyList(), LocalDate.now(), vm, personalEditor = { selected -> vm.openRecipe(selected); create() })
        }
    }
}

@Composable
private fun RecipeCard(
    recipe: Recipe, groceries: List<GroceryItem>, today: LocalDate, vm: RecipesViewModel,
    soon: Boolean = false, personalEditor: ((Recipe) -> Unit)? = null, quickEasy: Boolean = false,
) {
    LaunchedEffect(recipe, groceries, today, vm.assumedStaples, vm.ingredientMappings, vm.recipeIngredientApprovals) {
        vm.loadFactsFor(recipe)
        vm.loadRecipeMatch(recipe, groceries, today)
    }
    val recipeMatch = vm.matchFor(recipe, groceries, today)
    val assessments = recipeMatch?.ingredients?.mapNotNull { it.assessment }.orEmpty()
    Card(onClick = { vm.openRecipe(recipe) }, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column {
            Box {
                RecipePhoto(recipe.thumbnailUrl, recipe.name, Modifier.fillMaxWidth(), 182.dp)
                Row(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    personalEditor?.let { action ->
                        TextButton(onClick = { action(recipe) }, modifier = Modifier.background(MaterialTheme.colorScheme.surface.copy(.92f), CircleShape)) { Text("Edit") }
                    }
                    IconButton(onClick = { vm.toggleFavourite(recipe) },
                        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(.92f))) {
                        Text(if (vm.isFavourite(recipe)) "♥" else "♡", color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(recipe.name, style = MaterialTheme.typography.titleLarge)
                Text(recommendationReason(recipe, groceries, today, recipeMatch, soon, vm.useSoonDays,
                    vm.ingredientMappings), color = MaterialTheme.colorScheme.primary)
                if (recipeMatch == null) Text("Checking pantry match…", style = MaterialTheme.typography.bodySmall)
                else Text("${assessments.count { it.status == IngredientQuantityStatus.SUFFICIENT }} measured · ${assessments.count { it.status == IngredientQuantityStatus.ASSUMED_STAPLE }} staples assumed · ${assessments.count { it.status == IngredientQuantityStatus.MISSING || it.status == IngredientQuantityStatus.SHORT }} missing/short · ${assessments.count { it.status == IngredientQuantityStatus.UNCERTAIN }} uncertain",
                    style = MaterialTheme.typography.bodySmall)
                val facts = vm.factsFor(recipe)
                Text(compactTimingSummary(facts), style = MaterialTheme.typography.labelMedium)
                val equipment = facts.equipment.mapNotNull { fact ->
                    fact.value?.takeIf { it.requirement == Requirement.REQUIRED }?.name
                }.distinct()
                val uncertainEquipment = facts.equipment.any { it.value?.requirement == Requirement.UNKNOWN }
                if (equipment.isNotEmpty()) Text("Requires ${equipment.joinToString()}", style = MaterialTheme.typography.labelMedium)
                if (uncertainEquipment || facts.equipment.isEmpty()) Text("Equipment uncertain", style = MaterialTheme.typography.labelSmall)
                if (quickEasy) Text("Quick & easy ordering is an estimate, not a verified difficulty rating.", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun RecipeDetail(recipe: Recipe, groceries: List<GroceryItem>, shopping: List<ShoppingItem>,
    today: LocalDate, vm: RecipesViewModel, onEdit: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(recipe, groceries, today, vm.ingredientMappings, vm.assumedStaples, vm.recipeIngredientApprovals) {
        vm.loadFactsFor(recipe)
        vm.loadRecipeMatch(recipe, groceries, today)
    }
    val facts = vm.factsFor(recipe)
    val manualFacts = vm.userFacts
    val match = vm.matchFor(recipe, groceries, today)
    var selected by remember(recipe.id) { mutableStateOf(emptySet<Int>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var amountIngredient by remember { mutableStateOf<RecipeIngredient?>(null) }
    var confirmedAmount by rememberSaveable { mutableStateOf("1") }
    var confirmedUnit by rememberSaveable { mutableStateOf("pcs") }
    var editFacts by rememberSaveable { mutableStateOf(false) }
    var requiredEquipment by remember(recipe.id, vm.userFacts) { mutableStateOf(facts.equipment.filter { it.value?.requirement == Requirement.REQUIRED }.joinToString { it.value!!.name }) }
    var optionalEquipment by remember(recipe.id, vm.userFacts) { mutableStateOf(facts.equipment.filter { it.value?.requirement == Requirement.OPTIONAL }.joinToString { it.value!!.name }) }
    var prepMinutes by remember(recipe.id, vm.userFacts) { mutableStateOf(facts.prep.value?.high?.toString().orEmpty()) }
    var cookMinutes by remember(recipe.id, vm.userFacts) { mutableStateOf(facts.cook.value?.high?.toString().orEmpty()) }
    var restMinutes by remember(recipe.id, vm.userFacts) { mutableStateOf(facts.rest.value?.high?.toString().orEmpty()) }
    var totalMinutes by remember(recipe.id, vm.userFacts) { mutableStateOf(facts.total.value?.high?.toString().orEmpty()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { vm.detail = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Back to recipes") }
        RecipePhoto(recipe.thumbnailUrl, recipe.name, Modifier.fillMaxWidth(), 230.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(recipe.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { vm.toggleFavourite(recipe) }) { Text(if (vm.isFavourite(recipe)) "♥" else "♡", color = MaterialTheme.colorScheme.secondary) }
        }
        Text(recipe.attribution ?: if (recipe.id.startsWith("personal:")) "Your recipe" else "Recipe data and image attribution: TheMealDB")
        if (!recipe.id.startsWith("personal:")) recipe.sourceUrl?.let { source ->
            TextButton(onClick = { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(source))) } }) {
                Text("Open original source")
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(12.dp)) {
                Text("Cooking times", style = MaterialTheme.typography.titleMedium)
                listOf("Prep" to facts.prep, "Cook" to facts.cook, "Rest / marinate" to facts.rest,
                    "Total" to facts.total).forEach { (label, fact) ->
                    Text(timeFactLabel(label, fact))
                    stepTimingEvidence(fact)?.let { Text("Source: $it", style = MaterialTheme.typography.bodySmall) }
                }
                val overallEvidence = listOf(facts.prep, facts.cook, facts.rest, facts.total)
                    .mapNotNull { fact -> fact.value?.let { it to fact.evidence } }
                val timedSteps = facts.steps.mapIndexedNotNull { index, step ->
                    val durations = step.durations.filterNot { duration ->
                        overallEvidence.any { (value, evidence) -> value == duration.value && evidence == step.text }
                    }
                    if (durations.isEmpty()) null else index to (step to durations)
                }
                if (timedSteps.isNotEmpty()) {
                    Text("Instruction-step timings (not summed)", style = MaterialTheme.typography.titleSmall)
                    timedSteps.forEach { (index, entry) ->
                        val (step, durations) = entry
                        Text("Step ${index + 1}: ${step.text}")
                        durations.forEach { fact ->
                            SuggestionChip(onClick = {}, label = { Text(stepTimingLabel(fact)) })
                            stepTimingEvidence(fact)?.let { Text("Source: $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                } else if (facts.steps.isEmpty() && facts.stages.isNotEmpty()) {
                    Text("Step timings (not summed)")
                    facts.stages.forEach { fact ->
                        SuggestionChip(onClick = {}, label = { Text(stepTimingLabel(fact)) })
                        stepTimingEvidence(fact)?.let { Text("Source: $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
        Text("Equipment and settings by step", style = MaterialTheme.typography.titleLarge)
        val settingSteps = facts.steps.mapIndexedNotNull { index, step ->
            val equipmentForStep = facts.equipment.filter { it.evidence == step.text }
            if (step.temperatures.isEmpty() && step.settings.isEmpty() && equipmentForStep.isEmpty()) null
            else Triple(index, step, equipmentForStep)
        }
        if (settingSteps.isEmpty()) Text("Not specified")
        settingSteps.forEach { (index, step, equipmentForStep) ->
            Text("Step ${index + 1}: ${step.text}", style = MaterialTheme.typography.titleSmall)
            if (equipmentForStep.isEmpty()) Text("Equipment: Not specified", style = MaterialTheme.typography.bodySmall)
            equipmentForStep.forEach { fact -> fact.value?.let { Text("${it.name}: ${it.requirement.name.lowercase()} · ${fact.provenance.name.lowercase()}") } }
            if (step.temperatures.isEmpty()) Text("Temperature: Not specified", style = MaterialTheme.typography.bodySmall)
            step.temperatures.forEach { fact ->
                val t = fact.value ?: return@forEach
                Text("${t.degrees}°${t.scale} · ${when(t.target) { RecipeTemperatureTarget.APPLIANCE -> "appliance"; RecipeTemperatureTarget.FOOD_INTERNAL -> "food internal"; RecipeTemperatureTarget.UNKNOWN -> "target unclear" }}${t.mode?.let { " · ${it.name.lowercase()}" }.orEmpty()} · ${fact.provenance.name.lowercase()}")
                fact.evidence?.let { Text("Source: $it", style = MaterialTheme.typography.bodySmall) }
            }
            if (step.settings.isEmpty()) Text("Additional settings: Not specified", style = MaterialTheme.typography.bodySmall)
            step.settings.forEach { fact -> fact.value?.let { setting ->
                Text("${setting.kind.name.lowercase().replace('_', ' ')}: ${setting.text} · ${fact.provenance.name.lowercase()}")
                fact.evidence?.let { Text("Source: $it", style = MaterialTheme.typography.bodySmall) }
            } }
        }
        if (facts.equipment.isEmpty()) Text("Equipment: Unknown (no explicit equipment detected).")
        else {
            Text("Equipment mentioned", style = MaterialTheme.typography.titleMedium)
            facts.equipment.forEach { fact -> fact.value?.let { Text("${it.name} · ${it.requirement.name.lowercase().replace('_', ' ')} — ${fact.evidence.orEmpty()}") } }
        }
        Text("Ingredients", style = MaterialTheme.typography.titleLarge)
        if (match == null) CircularProgressIndicator()
        match?.ingredients?.forEachIndexed { index, item ->
            val assessment = item.assessment ?: PantryAssessment(item.ingredient, IngredientQuantityStatus.UNCERTAIN)
            val status = when (assessment.status) {
                IngredientQuantityStatus.SUFFICIENT -> "Enough"
                IngredientQuantityStatus.SHORT -> "${assessment.shortfall} ${assessment.unit} short"
                IngredientQuantityStatus.MISSING -> "Missing"
                IngredientQuantityStatus.UNCERTAIN -> "Quantity uncertain"
                IngredientQuantityStatus.ASSUMED_STAPLE -> "Pantry staple — assumed available"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(index in selected, { yes -> selected = if (yes) selected + index else selected - index },
                    enabled = assessment.status != IngredientQuantityStatus.SUFFICIENT && assessment.status != IngredientQuantityStatus.ASSUMED_STAPLE)
                Column(Modifier.weight(1f)) {
                    Text(listOfNotNull(item.ingredient.measure, item.ingredient.name).joinToString(" "))
                    Text(status, style = MaterialTheme.typography.bodySmall)
                    if (assessment.availableAmount != null) Text("Available: ${assessment.availableAmount} ${assessment.unit.orEmpty()}",
                        style = MaterialTheme.typography.labelSmall)
                    assessment.approvedAlternatives.forEach { candidate ->
                        val approvedRelation = assessment.approvedAlternativeRelations[candidate]
                        Text("Using approved ${approvedRelation?.name?.lowercase() ?: "alternative"} for this recipe only: $candidate.",
                            color = MaterialTheme.colorScheme.secondary)
                    }
                    assessment.possibleMatches.forEach { candidate ->
                        val relation = assessment.possibleMatchRelations[candidate] ?: assessment.matchRelation
                        Text("Possible ${relation?.name?.lowercase() ?: "uncertain"} match: $candidate; not counted as available.")
                        if (relation == IngredientRelation.CATEGORY || relation == IngredientRelation.SUBSTITUTE) {
                            TextButton(onClick = {
                                vm.approveRecipeIngredient(recipe, item.ingredient.name, candidate, relation, groceries, today)
                            }) { Text("Use $candidate for this recipe only") }
                            Text("Approval keeps its direction (${item.ingredient.name} needs $candidate) and does not add a global synonym.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    val gap = assessment.shortfall
                    if (assessment.status != IngredientQuantityStatus.SUFFICIENT &&
                        assessment.status != IngredientQuantityStatus.ASSUMED_STAPLE) {
                        val coverage = recipeShoppingCoverage(gap, item.ingredient.name, assessment.unit, shopping, vm.ingredientMappings)
                        if (coverage.pendingTransfer) Text("Checked · awaiting transfer to fridge", color = MaterialTheme.colorScheme.secondary)
                        when (coverage.status) {
                            ShoppingCoverageStatus.COVERED -> Text("Already on list", color = MaterialTheme.colorScheme.primary)
                            ShoppingCoverageStatus.PARTIAL -> {
                                val toAdd = (gap!! - coverage.listedAmount).coerceAtLeast(0.0)
                                TextButton(onClick = { vm.addMissing(recipe, setOf(index)) }) {
                                    Text("Add missing amount: $toAdd ${assessment.unit} (short $gap)")
                                }
                            }
                            ShoppingCoverageStatus.INCOMPATIBLE ->
                                Text("Shopping amount/unit is incompatible; check it before relying on it.")
                            ShoppingCoverageStatus.NONE -> if (gap != null && assessment.unit != null && gap > 0) {
                                TextButton(onClick = { vm.addMissing(recipe, setOf(index)) }) {
                                    Text("Add missing amount: $gap ${assessment.unit}")
                                }
                            } else if (assessment.status == IngredientQuantityStatus.UNCERTAIN || assessment.requiredAmount == null) {
                                TextButton(onClick = {
                                    amountIngredient = item.ingredient
                                    confirmedAmount = "1"
                                    confirmedUnit = "pcs"
                                }) { Text("Confirm amount & add") }
                            }
                        }
                    }
                }
            }
        }
        Button(onClick = { vm.addMissing(recipe, selected); selected = emptySet() },
            enabled = selected.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Add selected missing ingredients")
        }
        if (recipe.id.startsWith("personal:") && vm.personal.any { it.id == recipe.id }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit) { Text("Edit recipe") }
                TextButton(onClick = { editFacts = true }) { Text("Equipment & times") }
                TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
            }
        } else if (recipe.id.startsWith("personal:")) Text("This personal recipe was deleted; remove its favourite using the heart.")
        else if (vm.isFavourite(recipe)) TextButton(onClick = { editFacts = true }) { Text("Correct saved recipe equipment & times") }
        Text("Preparation", style = MaterialTheme.typography.titleLarge)
        Text(recipe.instructions?.takeIf(String::isNotBlank) ?: "No instructions supplied.")
        recipe.sourceUrl?.let { Text("Original source: $it", style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(24.dp))
    }
    if (editFacts) AlertDialog(
        onDismissRequest = { editFacts = false },
        title = { Text("Equipment and timing") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("User-entered corrections override extracted notes. Enter totals only when known; step times are never added.")
                Text("Corrections currently apply to overall prep, cook, rest, total and equipment. Per-step setting corrections are not supported.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(requiredEquipment, { requiredEquipment = it }, label = { Text("Required equipment (comma-separated)") })
                OutlinedTextField(optionalEquipment, { optionalEquipment = it }, label = { Text("Optional equipment") })
                OutlinedTextField(prepMinutes, { prepMinutes = it }, label = { Text("Prep minutes") })
                OutlinedTextField(cookMinutes, { cookMinutes = it }, label = { Text("Cook minutes") })
                OutlinedTextField(restMinutes, { restMinutes = it }, label = { Text("Rest / marinate minutes") })
                OutlinedTextField(totalMinutes, { totalMinutes = it }, label = { Text("Total minutes") })
            }
        },
        confirmButton = { TextButton(onClick = {
            fun time(value: String): Fact<Minutes> = parseUserMinutes(value)
            val equipmentFacts = buildList {
                requiredEquipment.split(',').map(String::trim).filter(String::isNotEmpty).forEach { add(Fact(Equipment(it, Requirement.REQUIRED), Provenance.USER_ENTERED, "Entered by user")) }
                optionalEquipment.split(',').map(String::trim).filter(String::isNotEmpty).forEach { add(Fact(Equipment(it, Requirement.OPTIONAL), Provenance.USER_ENTERED, "Entered by user")) }
            }
            vm.saveFacts(recipe.id, RecipeFacts(prep = time(prepMinutes), cook = time(cookMinutes),
                rest = time(restMinutes), total = time(totalMinutes), equipment = equipmentFacts,
                timingOverride = true, equipmentOverride = true))
            editFacts = false
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { editFacts = false }) { Text("Cancel") } },
    )
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${recipe.name}?") },
        text = { Text("The personal recipe is removed. Its favourite card may remain until removed.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(recipe.id) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    amountIngredient?.let { ingredient ->
        AlertDialog(
            onDismissRequest = { amountIngredient = null },
            title = { Text("Confirm shopping amount") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ingredient.name)
                    OutlinedTextField(confirmedAmount, { confirmedAmount = it }, label = { Text("Amount") }, singleLine = true)
                    OutlinedTextField(confirmedUnit, { confirmedUnit = it }, label = { Text("Unit") }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = {
                confirmedAmount.toDoubleOrNull()?.let { vm.addConfirmedShoppingIngredient(ingredient.name, it, confirmedUnit) }
                amountIngredient = null
            }) { Text("Add to list") } },
            dismissButton = { TextButton(onClick = { amountIngredient = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RecipeEditor(recipe: Recipe?, saving: Boolean, cancel: () -> Unit, save: (RecipeDraft) -> Unit) {
    var name by rememberSaveable { mutableStateOf(recipe?.name.orEmpty()) }
    var instructions by rememberSaveable { mutableStateOf(recipe?.instructions.orEmpty()) }
    var names by rememberSaveable { mutableStateOf(ArrayList(recipe?.ingredients?.map { it.name } ?: listOf(""))) }
    var measures by rememberSaveable { mutableStateOf(ArrayList(recipe?.ingredients?.map { it.measure.orEmpty() } ?: listOf(""))) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (recipe == null) "Create a recipe" else "Edit your recipe", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(name, { name = it }, label = { Text("Recipe name") }, modifier = Modifier.fillMaxWidth())
        names.indices.forEach { i ->
            OutlinedTextField(names[i], { names = ArrayList(names).apply { set(i, it) } }, label = { Text("Ingredient ${i + 1}") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(measures[i], { measures = ArrayList(measures).apply { set(i, it) } }, label = { Text("Measure (optional)") }, modifier = Modifier.fillMaxWidth())
            if (names.size > 1) TextButton(onClick = { names = ArrayList(names).apply { removeAt(i) }; measures = ArrayList(measures).apply { removeAt(i) } }) { Text("Remove ingredient ${i + 1}") }
        }
        OutlinedButton(onClick = { names = ArrayList(names + ""); measures = ArrayList(measures + "") }) { Text("Add ingredient") }
        OutlinedTextField(instructions, { instructions = it }, label = { Text("Method") }, minLines = 4, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !saving && name.isNotBlank() && names.all(String::isNotBlank) && instructions.isNotBlank(),
                onClick = { save(RecipeDraft(name, names.indices.map { RecipeIngredient(names[it], measures[it]) }, instructions)) }) { Text("Save") }
            TextButton(onClick = cancel, enabled = !saving) { Text("Cancel") }
        }
    }
}

private data class LoadedPhoto(val bitmap: android.graphics.Bitmap?, val finished: Boolean)
private object RecipePhotoCache {
    private val cache = android.util.LruCache<String, android.graphics.Bitmap>(8)
    fun get(url: String) = cache.get(url)
    fun put(url: String, bitmap: android.graphics.Bitmap) = cache.put(url, bitmap)
}

@Composable
private fun RecipePhoto(url: String?, title: String, modifier: Modifier = Modifier, photoHeight: Dp = 182.dp) {
    var photo by remember(url) { mutableStateOf<LoadedPhoto?>(null) }
    LaunchedEffect(url) {
        photo = LoadedPhoto(null, false)
        val loaded = withContext(Dispatchers.IO) {
            if (url.isNullOrBlank() || !url.startsWith("https://")) null
            else RecipePhotoCache.get(url) ?: runCatching {
                val c = URL(url).openConnection() as HttpsURLConnection
                c.connectTimeout = 5000
                c.readTimeout = 7000
                try { c.inputStream.use { BitmapFactory.decodeStream(it) }?.also { bitmap -> RecipePhotoCache.put(url, bitmap) } }
                finally { c.disconnect() }
            }.getOrNull()
        }
        photo = LoadedPhoto(loaded, true)
    }
    val bitmap = photo?.bitmap
    if (bitmap == null) {
        Box(modifier.heightIn(min = 48.dp, max = 64.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text(if (photo?.finished == true) "Photo unavailable" else "Loading recipe photo…",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else Image(bitmap.asImageBitmap(), title, modifier.height(photoHeight), contentScale = ContentScale.Crop)
}

@Composable
private fun EmptyCookbook(title: String, hint: String) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CookbookDoodle(Modifier.size(72.dp)); Text(title, style = MaterialTheme.typography.titleLarge); Text(hint)
    }
}

@Composable
private fun CookbookDoodle(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sage = Color(0xFF82997E)
        drawCircle(sage.copy(alpha = .18f), size.minDimension * .48f)
        drawCircle(sage, size.minDimension * .28f, style = androidx.compose.ui.graphics.drawscope.Stroke(size.minDimension * .04f))
        drawCircle(Color(0xFFC97855), size.minDimension * .07f)
        drawOval(sage, androidx.compose.ui.geometry.Offset(size.width * .57f, size.height * .16f),
            androidx.compose.ui.geometry.Size(size.width * .19f, size.height * .34f))
        drawLine(sage, androidx.compose.ui.geometry.Offset(size.width * .60f, size.height * .47f),
            androidx.compose.ui.geometry.Offset(size.width * .72f, size.height * .22f), size.minDimension * .025f)
    }
}

private fun sortRecipes(
    recipes: List<Recipe>, pantry: List<GroceryItem>, today: LocalDate, sort: String, equip: String,
    duration: Int, staples: Set<String>, mappings: List<IngredientNameMapping>, kitchen: RecipeKitchenSettings,
    factsFor: (Recipe) -> RecipeFacts,
    matchFor: (Recipe) -> RecipeMatch?,
): List<Recipe> {
    val filtered = recipes.filter { recipe ->
        val facts = factsFor(recipe)
        val filter = when (equip) {
            "Air fryer" -> RecipeEquipmentFilter.AIR_FRYER_USE
            "Air fryer only" -> RecipeEquipmentFilter.AIR_FRYER_ONLY
            "Oven" -> RecipeEquipmentFilter.OVEN
            "Hob" -> RecipeEquipmentFilter.HOB
            "Microwave" -> RecipeEquipmentFilter.MICROWAVE
            "Blender" -> RecipeEquipmentFilter.BLENDER
            "No-cook" -> RecipeEquipmentFilter.NO_COOK
            "Unknown" -> RecipeEquipmentFilter.UNKNOWN
            else -> RecipeEquipmentFilter.ANY
        }
        val equipmentOkay = RecipeFilterRules.equipmentMatches(filter, facts, recipe.instructions) &&
            (!kitchen.onlyEquipmentOwned || RecipeFilterRules.onlyOwnedEquipment(facts, kitchen.ownedEquipment))
        val cap = when (duration) { 1 -> 15.0; 2 -> 30.0; 3 -> 60.0; else -> null }
        val timeOkay = when {
            cap != null -> RecipeFilterRules.durationWithin(facts, cap)
            duration == 4 -> facts.total.value != null && facts.total.provenance != Provenance.UNKNOWN
            else -> true
        }
        equipmentOkay && timeOkay
    }
    fun score(recipe: Recipe) = matchFor(recipe)?.ingredients?.mapNotNull { it.assessment }.orEmpty()
    fun expiring(recipe: Recipe) = score(recipe).count { it.status == IngredientQuantityStatus.SUFFICIENT &&
        it.earliestExpiry != null && !it.earliestExpiry.isAfter(today.plusDays(3)) }
    fun covered(recipe: Recipe) = score(recipe).count { it.status == IngredientQuantityStatus.SUFFICIENT || it.status == IngredientQuantityStatus.ASSUMED_STAPLE }
    fun missing(recipe: Recipe) = score(recipe).count { it.status == IngredientQuantityStatus.MISSING || it.status == IngredientQuantityStatus.SHORT }
    return when (sort) {
        "Use soon-expiring" -> filtered.sortedWith(compareByDescending<Recipe> { expiring(it) }.thenByDescending { covered(it) }.thenBy { missing(it) })
        "Quickest", "Fastest known time" -> filtered.sortedWith(compareBy<Recipe> {
            RecipeFilterRules.durationSortKey(factsFor(it), includeEstimates = duration == 4)
        }.thenBy { it.name })
        "Preferred appliance" -> filtered.sortedWith(compareBy<Recipe> {
            RecipeFilterRules.preferredApplianceRank(factsFor(it), kitchen.preferredAppliance)
        }.thenBy { RecipeFilterRules.durationSortKey(factsFor(it), includeEstimates = duration == 4) }.thenBy { it.name })
        "Quick & easy" -> filtered.sortedWith(compareBy<Recipe> { RecipeFilterRules.durationSortKey(factsFor(it), includeEstimates = duration == 4) }
            .thenBy { factsFor(it).equipment.count { fact -> fact.value?.requirement == Requirement.REQUIRED } }
            .thenBy { it.ingredients.size }.thenBy { it.name })
        else -> filtered.sortedWith(compareByDescending<Recipe> { covered(it) }.thenByDescending { expiring(it) }
            .thenBy { missing(it) }.thenBy { it.name })
    }
}

internal fun timeFactLabel(label: String, fact: Fact<Minutes>): String {
    val duration = fact.value?.let { minutes ->
        if (minutes.low == minutes.high) "${minutes.high.toInt()} min"
        else "${minutes.low.toInt()}–${minutes.high.toInt()} min"
    } ?: "Not specified"
    val provenance = fact.value?.let { " · ${fact.provenance.name.lowercase().replace('_', ' ')}" }.orEmpty()
    return "$label: $duration$provenance"
}

private fun recommendationReason(
    recipe: Recipe, pantry: List<GroceryItem>, today: LocalDate, match: RecipeMatch?,
    useSoon: Boolean = false, horizonDays: Int = 3,
    mappings: List<IngredientNameMapping> = emptyList(),
): String {
    val used = match?.ingredients?.asSequence()
        ?.mapNotNull { matched ->
            val expiry = matched.assessment?.earliestExpiry ?: return@mapNotNull null
            matched.ingredient.name to expiry
        }?.filter { (_, expiry) -> !useSoon || !expiry.isAfter(today.plusDays(horizonDays.toLong())) }
        ?.minByOrNull { it.second }?.first?.let { ingredientName ->
            pantry.filter { IngredientResolver.resolve(ingredientName, it.name, mappings).satisfiesRequirement &&
                !it.expiryDate.isBefore(today) }.minByOrNull { it.expiryDate }
        }
    if (used == null) return "Explore this recipe"
    if (!useSoon) return "Uses your ${used.name}"
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, used.expiryDate)
    val dateLabel = when (days) { 0L -> "today"; 1L -> "tomorrow"; else -> "in $days days" }
    return "Uses ${used.name} expiring $dateLabel"
}

private fun durationName(index: Int) = listOf("Any time", "Up to 15 min", "Up to 30 min", "Up to 60 min", "Include estimates").getOrElse(index) { "Any time" }

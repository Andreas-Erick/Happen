package com.happen.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.happen.app.R
import com.happen.app.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalTime

private fun slotNow() = LocalTime.now().let { slotFor(it.hour * 60 + it.minute) }

@Composable
fun HappenNavigation(vm: HappenViewModel, openAdd: MutableStateFlow<Boolean>) {
    val nav = rememberNavController()
    val add by openAdd.collectAsState()
    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun add(slot: MealSlot) { vm.slot.value = slot; go("add/false") }
    fun editSupplement(id: Long) { vm.forgetLabel(); go("supplement/$id") }
    fun home() { nav.popBackStack("home", false) }
    fun back() { if (nav.previousBackStackEntry != null) nav.popBackStack() }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        // The library's own fade takes 700 ms, and the log button waits for it
        NavHost(
            nav, "home",
            enterTransition = { slideIntoContainer(SlideDirection.Start, tween(240)) { it / 12 } + fadeIn(tween(180, 60)) },
            exitTransition = { fadeOut(tween(90)) },
            popEnterTransition = { EnterTransition.None }, // it was underneath all along
            popExitTransition = { slideOutOfContainer(SlideDirection.End, tween(200)) { it / 12 } + fadeOut(tween(160)) },
        ) {
            composable("home") {
                Home(vm, { add(it) }, { id -> go("entry/$id") }, { go("settings") }, { go("goal/false") }, { go("goal/true") }, { if (vm.supplements.value.isEmpty()) editSupplement(0) else go("supplements") })
            }
            composable("add/{pick}", listOf(navArgument("pick") { type = NavType.BoolType })) {
                val pick = it.arguments!!.getBoolean("pick")
                if (pick && vm.draft.collectAsState().value == null) return@composable Leave(nav) // or the ingredient would be logged as eaten
                AddScreen(
                    vm, pick, ::back, { f -> vm.selected.value = f; go("food/$pick") },
                    { code -> vm.barcode = code; vm.selected.value = null; go("own/$pick") },
                    { go("quick") }, { vm.estimateMessage.value = null; go("estimate") }, { go("meals") },
                )
            }
            composable("food/{pick}", listOf(navArgument("pick") { type = NavType.BoolType })) {
                val pick = it.arguments!!.getBoolean("pick")
                val food = vm.selected.collectAsState().value ?: return@composable Leave(nav)
                FoodScreen(vm, food, pick, ::back, { f -> vm.selected.value = f; go("own/$pick") }) { f, amount ->
                    val draft = vm.draft.value
                    if (pick && draft != null) {
                        vm.launch { vm.draft.value = draft.copy(items = draft.items + (vm.repo.keep(f) to amount)) }
                        nav.popBackStack("meal", false)
                    } else {
                        val place = Place(vm.day.value, vm.slot.value)
                        vm.launch { vm.repo.logFood(f, amount, place) }
                        home()
                    }
                }
            }
            composable("own/{pick}", listOf(navArgument("pick") { type = NavType.BoolType })) {
                val pick = it.arguments!!.getBoolean("pick")
                val editing = rememberSaveable { vm.selected.value != null }
                val barcode by rememberSaveable { mutableStateOf(vm.barcode) }
                val food = remember { vm.selected.value }
                if (editing && food == null) return@composable Leave(nav) // or saving would create the Food a second time
                FoodEditor(vm, food, barcode, pick, ::back, { saved ->
                    vm.selected.value = saved
                    nav.navigate("food/$pick") { popUpTo("add/{pick}") }
                }, { nav.popBackStack("add/{pick}", false) })
            }
            composable("quick") { QuickAddScreen(vm, null, ::back, ::home) }
            composable("estimate") { EstimateScreen(vm, ::back, { go("settings") }, ::home) }
            composable("meals") {
                MealsScreen(vm, ::back, { id -> go("logMeal/$id") }) {
                    vm.draft.value = MealDraft(SavedMeal(name = ""), emptyList()); go("meal")
                }
            }
            composable("meal") {
                val draft = vm.draft.collectAsState().value ?: return@composable Leave(nav)
                MealEditor(vm, draft, ::back, { go("add/true") }) { nav.popBackStack("meals", false) }
            }
            composable("logMeal/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                val id = it.arguments!!.getLong("id")
                val meal = vm.meals.collectAsState().value.find { m -> m.meal.id == id } ?: return@composable
                key(meal.meal, meal.items.map { i -> i.item }) { // a Food is never equal to itself read again
                    LogMealScreen(vm, meal, ::back, {
                        vm.draft.value = MealDraft(meal.meal, meal.items.map { i -> i.food to i.item.amount }); go("meal")
                    }, ::home)
                }
            }
            composable("entry/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                val id = it.arguments!!.getLong("id")
                var slotSet by rememberSaveable { mutableStateOf(false) }
                val entry by produceState<Entry?>(null) {
                    value = vm.repo.dao.entry(id)?.also { e -> if (!slotSet) { vm.slot.value = e.slot; slotSet = true } }
                }
                entry?.let { e -> EntryScreen(vm, e, ::back) }
            }
            composable("supplements") { SupplementsScreen(vm, ::back, ::editSupplement) }
            composable("supplement/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                val id = it.arguments!!.getLong("id")
                val all by vm.repo.dao.supplements().collectAsState(null)
                val supplement = remember(all == null) { all?.find { s -> s.id == id } }
                if (all != null) SupplementEditor(vm, supplement, ::back, { go("settings") }, ::back)
            }
            composable("settings") { SettingsScreen(vm, ::back) { go("goal/false") } }
            composable("goal/{wayBack}", listOf(navArgument("wayBack") { type = NavType.BoolType })) {
                GoalScreen(vm, it.arguments!!.getBoolean("wayBack"), ::back)
            }
        }
    }
    LaunchedEffect(add) {
        if (add) { openAdd.value = false; home(); vm.day.value = today(); add(slotNow()) }
    }
}

/** After Android has ended the app in the background, the chosen Food or Saved Meal is gone and the screen closes. */
@Composable
private fun Leave(nav: NavHostController) = LaunchedEffect(Unit) { nav.popBackStack() }

@Composable
private fun Home(vm: HappenViewModel, onAdd: (MealSlot) -> Unit, onEntry: (Long) -> Unit, onSettings: () -> Unit, onGoal: () -> Unit, onWayBack: () -> Unit, onSupplements: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(R.string.tab_day to Icons.Rounded.Today, R.string.tab_nutrients to Icons.Rounded.Spa, R.string.tab_trend to Icons.AutoMirrored.Rounded.TrendingUp)
    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(stringResource(label)) })
                }
            }
        },
        floatingActionButton = {
            if (tab == 0) ExtendedFloatingActionButton(
                { Text(stringResource(R.string.add_food)) }, { Icon(Icons.Rounded.Add, stringResource(R.string.add_food)) }, { onAdd(slotNow()) },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) { 0 -> DayScreen(vm, onAdd, onEntry, onSettings, onGoal, onSupplements); 1 -> NutrientsScreen(vm, onGoal); else -> TrendScreen(vm, onGoal, onWayBack) }
        }
    }
}

package com.tylor.repwise

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tylor.repwise.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { RepWiseTheme { RepWiseRoot(); UpdatePrompt() } }
    }
}

private enum class Tab(val label: String) { FOOD("Food"), TRAIN("Train"), KITCHEN("Recipes"), ME("Me") }

@Composable
private fun RepWiseRoot(vm: AppViewModel = viewModel()) {
    var tab by rememberSaveable { mutableStateOf(Tab.FOOD) }
    val holder = rememberSaveableStateHolder()
    var setup by rememberSaveable { mutableStateOf(false) }
    if (setup) {
        val profile by vm.profile.collectAsStateWithLifecycle()
        GuidedSetup(vm, profile, { setup = false }) {
            setup = false
            holder.removeState(Tab.TRAIN.name)
            tab = Tab.TRAIN
        }
        return
    }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        label = { Text(t.label) },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.TRAIN -> Icons.Default.FitnessCenter
                                    Tab.FOOD -> Icons.Default.Restaurant
                                    Tab.KITCHEN -> Icons.AutoMirrored.Filled.MenuBook
                                    Tab.ME -> Icons.Default.Person
                                }, contentDescription = null
                            )
                        },
                    )
                }
            }
        }
    ) { padding ->
        val modifier = Modifier.padding(padding)
        holder.SaveableStateProvider(tab.name) {
            when (tab) {
                Tab.TRAIN -> TrainScreen(vm, modifier)
                Tab.FOOD -> FoodScreen(vm, modifier)
                Tab.KITCHEN -> KitchenScreen(vm, modifier)
                Tab.ME -> MeScreen(vm, modifier) { setup = true }
            }
        }
    }
}

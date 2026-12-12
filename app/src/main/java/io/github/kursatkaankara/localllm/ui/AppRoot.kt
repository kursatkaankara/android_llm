package io.github.kursatkaankara.localllm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel

enum class Screen { CHAT, MODELS, SETTINGS }

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    var screen by rememberSaveable { mutableStateOf(Screen.CHAT) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        vm.notices.collect { n ->
            val base = context.getString(n.text)
            snackbar.showSnackbar(if (n.arg.isNullOrBlank()) base else "$base (${n.arg})")
        }
    }

    val back = {
        if (screen == Screen.SETTINGS) vm.applyRuntimeSettings()
        screen = Screen.CHAT
    }
    BackHandler(enabled = screen != Screen.CHAT) { back() }

    when (screen) {
        Screen.CHAT -> ChatScreen(
            vm = vm,
            snackbar = snackbar,
            onOpenModels = { screen = Screen.MODELS },
            onOpenSettings = { screen = Screen.SETTINGS },
        )
        Screen.MODELS -> ModelsScreen(vm = vm, snackbar = snackbar, onBack = back)
        Screen.SETTINGS -> SettingsScreen(vm = vm, snackbar = snackbar, onBack = back)
    }
}

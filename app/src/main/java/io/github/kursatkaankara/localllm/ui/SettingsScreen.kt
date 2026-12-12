package io.github.kursatkaankara.localllm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kursatkaankara.localllm.BuildConfig
import io.github.kursatkaankara.localllm.R
import io.github.kursatkaankara.localllm.data.AppSettings
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: AppViewModel, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val cores = remember { Runtime.getRuntime().availableProcessors() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(onClick = vm::resetSettings) { Text(stringResource(R.string.reset)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle(stringResource(R.string.section_assistant))
            OutlinedTextField(
                value = s.systemPrompt,
                onValueChange = { v -> vm.updateSettings { it.copy(systemPrompt = v) } },
                label = { Text(stringResource(R.string.system_prompt)) },
                placeholder = { Text(stringResource(R.string.default_system_prompt)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 6,
            )

            SectionTitle(stringResource(R.string.section_sampling))
            SliderSetting(
                label = stringResource(R.string.temperature),
                hint = stringResource(R.string.temperature_hint),
                value = s.temperature,
                range = 0f..2f,
                steps = 39,
                format = { String.format(Locale.US, "%.2f", it) },
                onChange = { v -> vm.updateSettings { it.copy(temperature = v) } },
            )
            SliderSetting(
                label = "Top-p",
                value = s.topP,
                range = 0.05f..1f,
                steps = 18,
                format = { String.format(Locale.US, "%.2f", it) },
                onChange = { v -> vm.updateSettings { it.copy(topP = v) } },
            )
            SliderSetting(
                label = "Top-k",
                value = s.topK.toFloat(),
                range = 0f..100f,
                steps = 19,
                format = { if (it.roundToInt() == 0) "off" else it.roundToInt().toString() },
                onChange = { v -> vm.updateSettings { it.copy(topK = v.roundToInt()) } },
            )
            SliderSetting(
                label = "Min-p",
                value = s.minP,
                range = 0f..0.3f,
                steps = 29,
                format = { String.format(Locale.US, "%.2f", it) },
                onChange = { v -> vm.updateSettings { it.copy(minP = v) } },
            )
            SliderSetting(
                label = stringResource(R.string.repeat_penalty),
                value = s.repeatPenalty,
                range = 1f..1.5f,
                steps = 9,
                format = { String.format(Locale.US, "%.2f", it) },
                onChange = { v -> vm.updateSettings { it.copy(repeatPenalty = v) } },
            )
            SliderSetting(
                label = stringResource(R.string.max_tokens),
                value = s.maxTokens.toFloat(),
                range = 128f..4096f,
                steps = 30,
                format = { it.roundToInt().toString() },
                onChange = { v -> vm.updateSettings { it.copy(maxTokens = (v / 128).roundToInt() * 128) } },
            )

            SectionTitle(stringResource(R.string.section_performance))
            Text(stringResource(R.string.context_size), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.context_size_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSettings.CONTEXT_SIZES.forEach { size ->
                    FilterChip(
                        selected = s.contextSize == size,
                        onClick = { vm.updateSettings { it.copy(contextSize = size) } },
                        label = { Text(if (size >= 1024) "${size / 1024}K" else size.toString()) },
                    )
                }
            }
            SliderSetting(
                label = stringResource(R.string.threads),
                hint = stringResource(R.string.threads_hint, cores),
                value = s.threads.toFloat(),
                range = 1f..cores.coerceAtLeast(2).toFloat(),
                steps = (cores - 2).coerceAtLeast(0),
                format = { it.roundToInt().toString() },
                onChange = { v -> vm.updateSettings { it.copy(threads = v.roundToInt()) } },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.use_mmap), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.use_mmap_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.useMmap, onCheckedChange = { v -> vm.updateSettings { it.copy(useMmap = v) } })
            }
            Text(
                stringResource(R.string.runtime_settings_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle(stringResource(R.string.section_data))
            OutlinedButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.delete_all_chats)) }

            SectionTitle(stringResource(R.string.section_about))
            Text(
                stringResource(R.string.about_text, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.delete_all_chats)) },
            text = { Text(stringResource(R.string.delete_all_chats_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteAllChats()
                    confirmClear = false
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Column {
        HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 8.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun SliderSetting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    hint: String? = null,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(format(value), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps)
    }
}

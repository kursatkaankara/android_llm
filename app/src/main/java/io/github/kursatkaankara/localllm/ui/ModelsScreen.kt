package io.github.kursatkaankara.localllm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kursatkaankara.localllm.R
import io.github.kursatkaankara.localllm.data.ModelEntry
import io.github.kursatkaankara.localllm.llm.EngineState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(vm: AppViewModel, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val models by vm.models.collectAsStateWithLifecycle()
    val engine by vm.engineState.collectAsStateWithLifecycle()
    val importProgress by vm.importProgress.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<ModelEntry?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.models)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { LoadedModelCard(engine, vm.systemInfo, onUnload = vm::unloadModel) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val progress = importProgress
                    if (progress != null) {
                        Text(stringResource(R.string.importing), style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = vm::cancelImport) { Text(stringResource(R.string.cancel)) }
                    } else {
                        Button(
                            onClick = { picker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.import_model))
                        }
                    }
                }
            }

            if (models.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.no_models),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(models, key = { it.id }) { entry ->
                val loaded = (engine as? EngineState.Ready)?.model?.id == entry.id
                val loading = (engine as? EngineState.Loading)?.model?.id == entry.id
                ModelRow(
                    entry = entry,
                    loaded = loaded,
                    loading = loading,
                    onLoad = { vm.loadModel(entry) },
                    onDelete = { pendingDelete = entry },
                )
            }

            item { HelpCard() }
        }
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_model_title)) },
            text = { Text(entry.displayName) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteModel(entry)
                    pendingDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun LoadedModelCard(engine: EngineState, systemInfo: String, onUnload: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (engine) {
                is EngineState.Ready -> {
                    Text(stringResource(R.string.active_model), style = MaterialTheme.typography.labelMedium)
                    Text(engine.model.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(engine.info.description, style = MaterialTheme.typography.bodySmall)
                    Text(
                        stringResource(
                            R.string.model_details,
                            formatCount(engine.info.nParams),
                            engine.contextSize,
                            engine.info.nCtxTrain,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = onUnload, modifier = Modifier.padding(top = 4.dp)) {
                        Text(stringResource(R.string.unload))
                    }
                }
                is EngineState.Loading -> {
                    Text(stringResource(R.string.loading_model_name, engine.model.displayName))
                    LinearProgressIndicator(progress = { engine.progress }, modifier = Modifier.fillMaxWidth())
                }
                is EngineState.Failed -> Text(
                    stringResource(loadErrorText(engine.error)) + (engine.detail?.let { "\n$it" } ?: ""),
                    color = MaterialTheme.colorScheme.error,
                )
                EngineState.Empty -> Text(stringResource(R.string.no_model_loaded))
            }
            if (systemInfo.isNotBlank()) {
                Text(
                    systemInfo.lines().firstOrNull { it.contains("=") }?.let { cpuFeatures(it) } ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** "CPU : NEON = 1 | ARM_FMA = 1 | ..." -> "CPU: NEON, ARM_FMA, ..." */
private fun cpuFeatures(line: String): String {
    val enabled = line.split('|')
        .mapNotNull { part ->
            val kv = part.split('=')
            if (kv.size == 2 && kv[1].trim() == "1") kv[0].substringAfterLast(':').trim() else null
        }
    return "CPU: " + enabled.joinToString(", ")
}

@Composable
private fun ModelRow(
    entry: ModelEntry,
    loaded: Boolean,
    loading: Boolean,
    onLoad: () -> Unit,
    onDelete: () -> Unit,
) {
    Card {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (entry.bundled) Icons.Filled.Inventory2 else Icons.Filled.PhoneAndroid,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(entry.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    formatBytes(entry.sizeBytes) + " · " +
                        stringResource(if (entry.bundled) R.string.model_bundled else R.string.model_imported),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                loaded -> Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.active_model),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                loading -> Text(stringResource(R.string.loading_short), modifier = Modifier.padding(horizontal = 12.dp))
                else -> TextButton(onClick = onLoad) { Text(stringResource(R.string.load)) }
            }
            if (!entry.bundled) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                }
            }
        }
    }
}

@Composable
private fun HelpCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.help_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.help_body), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.help_models), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes < 0 -> "?"
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.0f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
}

private fun formatCount(n: Long): String = when {
    n >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", n / 1e9)
    n >= 1_000_000 -> String.format(Locale.US, "%.0fM", n / 1e6)
    else -> n.toString()
}

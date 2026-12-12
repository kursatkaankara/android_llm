package io.github.kursatkaankara.localllm.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kursatkaankara.localllm.R
import io.github.kursatkaankara.localllm.data.ChatMessage
import io.github.kursatkaankara.localllm.data.Conversation
import io.github.kursatkaankara.localllm.data.Role
import io.github.kursatkaankara.localllm.llm.EngineState
import io.github.kursatkaankara.localllm.llm.LoadError
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: AppViewModel,
    snackbar: SnackbarHostState,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val streaming by vm.streaming.collectAsStateWithLifecycle()
    val engine by vm.engineState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // Keep the display on while the model is writing.
    val view = LocalView.current
    val busy = streaming != null
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ConversationDrawer(
                conversations = conversations,
                currentId = current.id,
                onNew = {
                    vm.newChat()
                    scope.launch { drawerState.close() }
                },
                onOpen = { id ->
                    vm.openChat(id)
                    scope.launch { drawerState.close() }
                },
                onDelete = vm::deleteChat,
            )
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = current.title.ifEmpty { stringResource(R.string.new_chat) },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = engineSubtitle(engine),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.chats))
                        }
                    },
                    actions = {
                        IconButton(onClick = vm::newChat) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_chat))
                        }
                        IconButton(onClick = onOpenModels) {
                            Icon(Icons.Filled.Memory, contentDescription = stringResource(R.string.models))
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                        }
                    },
                )
            },
            bottomBar = {
                InputBar(
                    enabled = engine is EngineState.Ready,
                    generating = streaming != null,
                    onSend = vm::send,
                    onStop = vm::stop,
                    modifier = Modifier.navigationBarsPadding().imePadding(),
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                EngineBanner(engine, onOpenModels, vm::cancelLoading)
                if (current.messages.isEmpty() && streaming == null) {
                    EmptyChat(engine, onOpenModels, Modifier.weight(1f))
                } else {
                    MessageList(
                        messages = current.messages,
                        streaming = streaming,
                        onRegenerate = vm::regenerate,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun engineSubtitle(engine: EngineState): String = when (engine) {
    is EngineState.Ready -> engine.model.displayName
    is EngineState.Loading -> stringResource(R.string.loading_model)
    is EngineState.Failed -> stringResource(R.string.model_failed)
    EngineState.Empty -> stringResource(R.string.no_model_loaded)
}

@Composable
private fun EngineBanner(engine: EngineState, onOpenModels: () -> Unit, onCancel: () -> Unit) {
    when (engine) {
        is EngineState.Loading -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.loading_model_name, engine.model.displayName),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
            LinearProgressIndicator(progress = { engine.progress }, modifier = Modifier.fillMaxWidth())
        }
        is EngineState.Failed -> Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenModels),
        ) {
            Text(
                text = stringResource(loadErrorText(engine.error)) + (engine.detail?.let { "\n$it" } ?: ""),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(16.dp),
            )
        }
        else -> Unit
    }
}

fun loadErrorText(error: LoadError): Int = when (error) {
    LoadError.LIBRARY -> R.string.error_native_library
    LoadError.MODEL -> R.string.error_load_model
    LoadError.CONTEXT -> R.string.error_create_context
    LoadError.CANCELLED -> R.string.loading_cancelled
}

@Composable
private fun EmptyChat(engine: EngineState, onOpenModels: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Filled.Memory,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Text(
                stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(if (engine is EngineState.Ready) R.string.welcome_ready else R.string.welcome_no_model),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (engine is EngineState.Empty || engine is EngineState.Failed) {
                Button(onClick = onOpenModels) { Text(stringResource(R.string.choose_model)) }
            }
        }
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    streaming: Streaming?,
    onRegenerate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // reverseLayout keeps the newest message anchored at the bottom while it grows.
    LaunchedEffect(messages.size) { listState.animateScrollToItem(0) }
    val lastAssistant = messages.indexOfLast { it.role == Role.ASSISTANT }.takeIf { it == messages.lastIndex }
    val reversed = remember(messages) { messages.withIndex().reversed() }

    LazyColumn(
        state = listState,
        reverseLayout = true,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (streaming != null) {
            item(key = "streaming") {
                AssistantMessage(
                    text = streaming.text,
                    stats = null,
                    streaming = true,
                    waiting = streaming.processingPrompt || streaming.text.isEmpty(),
                    onRegenerate = null,
                )
            }
        }
        items(reversed, key = { it.index }) { (index, msg) ->
            if (msg.role == Role.USER) {
                UserMessage(msg.content)
            } else {
                AssistantMessage(
                    text = msg.content,
                    stats = msg.stats,
                    streaming = false,
                    waiting = false,
                    onRegenerate = if (index == lastAssistant && streaming == null) onRegenerate else null,
                )
            }
        }
    }
}

@Composable
private fun UserMessage(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            SelectionContainer {
                Text(
                    text,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun AssistantMessage(
    text: String,
    stats: String?,
    streaming: Boolean,
    waiting: Boolean,
    onRegenerate: (() -> Unit)?,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
        ) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (waiting && text.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            stringResource(R.string.thinking),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    SelectionContainer {
                        MessageContent(text = text, streaming = streaming)
                    }
                }
            }
        }
        if (!streaming) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { copyToClipboard(context, AppViewModel.stripThinking(text)) }) {
                    Icon(Icons.Filled.ContentCopy, stringResource(R.string.copy), Modifier.size(18.dp))
                }
                if (onRegenerate != null) {
                    IconButton(onClick = onRegenerate) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.regenerate), Modifier.size(18.dp))
                    }
                }
                if (stats != null) {
                    Text(
                        stats,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("message", text))
}

@Composable
private fun InputBar(
    enabled: Boolean,
    generating: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf("") }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(stringResource(if (enabled) R.string.input_hint else R.string.input_hint_no_model))
                },
                enabled = enabled,
                maxLines = 6,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Spacer(Modifier.size(8.dp))
            if (generating) {
                FilledIconButton(onClick = onStop) {
                    Icon(Icons.Filled.Stop, contentDescription = stringResource(R.string.stop))
                }
            } else {
                FilledIconButton(
                    onClick = {
                        onSend(text)
                        text = ""
                    },
                    enabled = enabled && text.isNotBlank(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.send))
                }
            }
        }
    }
}

@Composable
private fun ConversationDrawer(
    conversations: List<Conversation>,
    currentId: String,
    onNew: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<Conversation?>(null) }
    ModalDrawerSheet {
        Text(
            stringResource(R.string.chats),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 12.dp),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.new_chat)) },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            selected = false,
            onClick = onNew,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (conversations.isEmpty()) {
            Text(
                stringResource(R.string.no_chats),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            items(conversations, key = { it.id }) { c ->
                NavigationDrawerItem(
                    label = {
                        Text(
                            c.title.ifEmpty { stringResource(R.string.new_chat) },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    selected = c.id == currentId,
                    onClick = { onOpen(c.id) },
                    badge = {
                        IconButton(onClick = { pendingDelete = c }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), Modifier.size(20.dp))
                        }
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    pendingDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_chat_title)) },
            text = { Text(c.title.ifEmpty { stringResource(R.string.new_chat) }) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(c.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

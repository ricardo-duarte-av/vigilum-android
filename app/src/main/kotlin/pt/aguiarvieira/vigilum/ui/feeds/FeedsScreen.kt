package pt.aguiarvieira.vigilum.ui.feeds

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.FeedItem
import pt.aguiarvieira.vigilum.data.db.FolderEntity
import pt.aguiarvieira.vigilum.data.db.SubscriptionEntity
import pt.aguiarvieira.vigilum.ui.common.FeedIcon

/** Adding, organizing and removing feeds; OPML import and export. */
@Composable
fun FeedsScreen(
    account: Account,
    addUrl: String?,
    onBack: () -> Unit,
    viewModel: FeedsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    var adding by rememberSaveable { mutableStateOf(addUrl != null) }
    var addText by rememberSaveable { mutableStateOf(addUrl.orEmpty()) }
    LaunchedEffect(addUrl) {
        if (addUrl != null) {
            addText = addUrl
            adding = true
        }
    }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var folderDialog by remember { mutableStateOf<FolderDialog?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importOpml)
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        uri?.let(viewModel::exportOpml)
    }

    val folders = state.overview?.folders.orEmpty()
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feeds)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { folderDialog = FolderDialog.New }) {
                        Icon(painterResource(R.drawable.ic_folder), contentDescription = stringResource(R.string.new_folder))
                    }
                    FeedsMenu(
                        onImport = { importer.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "application/octet-stream", "*/*")) },
                        onExport = { exporter.launch("vigilum.opml") },
                    )
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { addText = ""; adding = true },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(stringResource(R.string.add_feed)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                for (f in folders) {
                    item(key = "folder-${f.folder.id}") {
                        FolderHeader(
                            f.folder,
                            onRename = { folderDialog = FolderDialog.Rename(f.folder) },
                            onDelete = { folderDialog = FolderDialog.Delete(f.folder) },
                        )
                    }
                    items(f.feeds, key = { "feed-${it.subscription.id}" }) { FeedRow(account, it) { editing = it.subscription.id } }
                }
                val unfiled = state.overview?.unfiled.orEmpty()
                if (unfiled.isNotEmpty()) {
                    if (folders.isNotEmpty()) item(key = "unfiled") { SectionTitle(stringResource(R.string.not_in_folder)) }
                    items(unfiled, key = { "feed-${it.subscription.id}" }) { FeedRow(account, it) { editing = it.subscription.id } }
                }
            }
        }
    }

    if (adding) {
        AddFeedDialog(
            text = addText,
            onText = { addText = it },
            folders = folders.map { it.folder },
            onDismiss = { adding = false },
            onSubscribe = { url, folder ->
                adding = false
                viewModel.subscribe(url, folder)
            },
        )
    }
    if (state.choices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.choose(null) },
            title = { Text(stringResource(R.string.choose_feed)) },
            text = {
                Column {
                    state.choices.forEach { c ->
                        Column(Modifier.fillMaxWidth().clickable { viewModel.choose(c) }.padding(vertical = 10.dp)) {
                            Text(c.title.ifBlank { c.url }, style = MaterialTheme.typography.bodyLarge)
                            Text(c.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { viewModel.choose(null) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val allFeeds = folders.flatMap { it.feeds } + state.overview?.unfiled.orEmpty()
    editing?.let { id ->
        val sub = allFeeds.firstOrNull { it.subscription.id == id }?.subscription
        if (sub != null) {
            FeedSheet(
                sub = sub,
                folders = folders.map { it.folder },
                onDismiss = { editing = null },
                onRename = { viewModel.rename(sub.id, it) },
                onMove = { viewModel.move(sub.id, it) },
                onNotify = { viewModel.setNotify(sub.id, it) },
                onFetch = { viewModel.fetchNow(sub.id) },
                onUnsubscribe = { editing = null; viewModel.unsubscribe(sub.id) },
            )
        }
    }
    when (val d = folderDialog) {
        FolderDialog.New -> NameDialog(R.string.new_folder, "", R.string.create, { folderDialog = null }) {
            folderDialog = null
            viewModel.createFolder(it)
        }
        is FolderDialog.Rename -> NameDialog(R.string.rename_folder, d.folder.name, R.string.save, { folderDialog = null }) {
            folderDialog = null
            viewModel.renameFolder(d.folder.id, it)
        }
        is FolderDialog.Delete -> AlertDialog(
            onDismissRequest = { folderDialog = null },
            title = { Text(stringResource(R.string.delete_folder)) },
            text = { Text(stringResource(R.string.delete_folder_text, d.folder.name)) },
            confirmButton = {
                TextButton(onClick = { folderDialog = null; viewModel.deleteFolder(d.folder.id) }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { folderDialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
        null -> Unit
    }
}

private sealed interface FolderDialog {
    data object New : FolderDialog
    data class Rename(val folder: FolderEntity) : FolderDialog
    data class Delete(val folder: FolderEntity) : FolderDialog
}

@Composable
private fun FeedsMenu(onImport: () -> Unit, onExport: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.import_opml)) }, onClick = { open = false; onImport() })
            DropdownMenuItem(text = { Text(stringResource(R.string.export_opml)) }, onClick = { open = false; onExport() })
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun FolderHeader(folder: FolderEntity, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_folder), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            folder.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Box {
            IconButton(onClick = { open = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more_options))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { open = false; onRename() })
                DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { open = false; onDelete() })
            }
        }
    }
}

@Composable
private fun FeedRow(account: Account, item: FeedItem, onClick: () -> Unit) {
    val sub = item.subscription
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FeedIcon(account, sub.icon, sub.title, size = 32.dp)
        Column(Modifier.weight(1f)) {
            Text(sub.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.errorCount > 0 && sub.lastError.isNotBlank()) {
                Text(
                    stringResource(R.string.feed_error, sub.lastError),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    host(sub.siteUrl.ifBlank { sub.feedUrl }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (sub.push) {
            Icon(
                painterResource(R.drawable.ic_notifications),
                contentDescription = stringResource(R.string.notify_new),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun host(url: String): String = url.substringAfter("://").substringBefore('/').removePrefix("www.")

@Composable
private fun AddFeedDialog(
    text: String,
    onText: (String) -> Unit,
    folders: List<FolderEntity>,
    onDismiss: () -> Unit,
    onSubscribe: (String, Long?) -> Unit,
) {
    var folder by rememberSaveable { mutableStateOf<Long?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_feed)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = onText,
                    label = { Text(stringResource(R.string.add_feed_hint)) },
                    supportingText = { Text(stringResource(R.string.add_feed_text)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (folders.isNotEmpty()) FolderPicker(folders, folder) { folder = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubscribe(text, folder) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.subscribe)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun FolderPicker(folders: List<FolderEntity>, selected: Long?, onSelect: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = folders.firstOrNull { it.id == selected }?.name ?: stringResource(R.string.no_folder)
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.ic_folder), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.folder) + ": " + name,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.no_folder)) }, onClick = { open = false; onSelect(null) })
            folders.forEach { f ->
                DropdownMenuItem(text = { Text(f.name) }, onClick = { open = false; onSelect(f.id) })
            }
        }
    }
}

@Composable
private fun FeedSheet(
    sub: SubscriptionEntity,
    folders: List<FolderEntity>,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onMove: (Long?) -> Unit,
    onNotify: (Boolean) -> Unit,
    onFetch: () -> Unit,
    onUnsubscribe: () -> Unit,
) {
    var title by rememberSaveable(sub.id) { mutableStateOf(sub.customTitle) }
    var confirm by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(sub.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(sub.feedUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.errorCount > 0 && sub.lastError.isNotBlank()) {
                Text(stringResource(R.string.feed_error, sub.lastError), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.feed_title)) },
                    placeholder = { Text(stringResource(R.string.feed_title_hint)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onRename(title) }, enabled = title.trim() != sub.customTitle) { Text(stringResource(R.string.save)) }
            }
            FolderPicker(folders, sub.folderId?.takeIf { id -> folders.any { it.id == id } }) { if (it != sub.folderId) onMove(it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.notify_new), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = sub.push, onCheckedChange = onNotify)
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onFetch) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.fetch_now), modifier = Modifier.padding(start = 8.dp))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { confirm = true }) {
                    Text(stringResource(R.string.unsubscribe), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.unsubscribe)) },
            text = { Text(stringResource(R.string.unsubscribe_text, sub.title)) },
            confirmButton = { TextButton(onClick = { confirm = false; onUnsubscribe() }) { Text(stringResource(R.string.unsubscribe)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun NameDialog(title: Int, initial: String, confirmLabel: Int, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.folder_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(stringResource(confirmLabel)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

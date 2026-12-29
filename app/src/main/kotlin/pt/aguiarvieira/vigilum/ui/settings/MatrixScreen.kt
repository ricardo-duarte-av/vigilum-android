package pt.aguiarvieira.vigilum.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.data.SourcesOverview
import pt.aguiarvieira.vigilum.net.ApiMatrix
import pt.aguiarvieira.vigilum.net.ApiMatrixRoom
import pt.aguiarvieira.vigilum.net.ApiMatrixStatus

/** Settings › Matrix: linked accounts, each room's settings and, for admins, the bot. */
@Composable
fun MatrixScreen(onBack: () -> Unit, viewModel: MatrixViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.matrix)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.matrix != null,
            onRefresh = viewModel::load,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            val matrix = state.matrix
            when {
                matrix == null && state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                matrix == null -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = viewModel::load) { Text(stringResource(R.string.retry)) }
                }
                else -> MatrixContent(matrix, state.status, state.sources, viewModel)
            }
        }
    }
}

@Composable
private fun MatrixContent(matrix: ApiMatrix, status: ApiMatrixStatus?, sources: SourcesOverview?, viewModel: MatrixViewModel) {
    var unlink by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
        if (!matrix.enabled) {
            Paragraph(stringResource(R.string.matrix_off))
            return@Column
        }
        Paragraph(stringResource(R.string.matrix_how, matrix.botId))

        Heading(R.string.matrix_accounts)
        if (matrix.links.isEmpty()) Paragraph(stringResource(R.string.matrix_no_accounts))
        matrix.links.forEach { who ->
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(who, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                TextButton(onClick = { unlink = who }) { Text(stringResource(R.string.matrix_unlink), color = MaterialTheme.colorScheme.error) }
            }
        }

        Heading(R.string.matrix_rooms)
        if (matrix.rooms.isEmpty()) Paragraph(stringResource(R.string.matrix_no_rooms))
        matrix.rooms.forEach { room ->
            RoomCard(room, sources, onChange = viewModel::updateRoom, onRemove = { viewModel.removeRoom(room.roomId) })
        }

        status?.let { BotStatus(it) }
    }
    unlink?.let { who ->
        AlertDialog(
            onDismissRequest = { unlink = null },
            title = { Text(stringResource(R.string.matrix_unlink_title, who)) },
            text = { Text(stringResource(R.string.matrix_unlink_text)) },
            confirmButton = { TextButton(onClick = { unlink = null; viewModel.unlink(who) }) { Text(stringResource(R.string.matrix_unlink)) } },
            dismissButton = { TextButton(onClick = { unlink = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RoomCard(room: ApiMatrixRoom, sources: SourcesOverview?, onChange: (ApiMatrixRoom) -> Unit, onRemove: () -> Unit) {
    var dialog by remember { mutableStateOf<RoomDialog?>(null) }
    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(room.name.ifBlank { room.roomId }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                if (room.paused) AssistChip(onClick = { onChange(room.copy(paused = false)) }, label = { Text(stringResource(R.string.matrix_paused)) })
            }
            Text(
                stringResource(R.string.matrix_room_owner, room.matrixUser),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            SwitchRow(stringResource(R.string.matrix_pause), stringResource(R.string.matrix_pause_text), room.paused) { onChange(room.copy(paused = it)) }
            SwitchRow(stringResource(R.string.matrix_quiet), stringResource(R.string.matrix_quiet_text), room.quiet) { onChange(room.copy(quiet = it)) }
            SwitchRow(stringResource(R.string.matrix_reactions), stringResource(R.string.matrix_reactions_text), room.reactions) { onChange(room.copy(reactions = it)) }
            Clickable(stringResource(R.string.matrix_digest), digestLabel(room.digestOver)) { dialog = RoomDialog.Digest }
            Clickable(stringResource(R.string.matrix_feeds), feedsLabel(room)) { dialog = RoomDialog.Feeds }
            Clickable(stringResource(R.string.matrix_mutes), pluralStringResource(R.plurals.matrix_muted, room.mutedFeedIds.size, room.mutedFeedIds.size)) {
                dialog = RoomDialog.Mutes
            }
            TextButton(onClick = { dialog = RoomDialog.Remove }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.matrix_remove_room), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    when (dialog) {
        RoomDialog.Digest -> DigestDialog(room.digestOver, onDismiss = { dialog = null }) { dialog = null; onChange(room.copy(digestOver = it)) }
        RoomDialog.Feeds -> FeedsDialog(room, sources, onDismiss = { dialog = null }) { dialog = null; onChange(it) }
        RoomDialog.Mutes -> MutesDialog(room, sources, onDismiss = { dialog = null }) { dialog = null; onChange(room.copy(mutedFeedIds = it)) }
        RoomDialog.Remove -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.matrix_remove_title, room.name.ifBlank { room.roomId })) },
            text = { Text(stringResource(R.string.matrix_remove_text)) },
            confirmButton = { TextButton(onClick = { dialog = null; onRemove() }) { Text(stringResource(R.string.matrix_remove_room)) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
        null -> {}
    }
}

private enum class RoomDialog { Digest, Feeds, Mutes, Remove }

@Composable
private fun digestLabel(over: Int): String = when {
    over == 0 -> stringResource(R.string.matrix_digest_always)
    over < 0 -> stringResource(R.string.matrix_digest_never)
    else -> stringResource(R.string.matrix_digest_over, over)
}

@Composable
private fun feedsLabel(room: ApiMatrixRoom): String =
    if (!room.limited) stringResource(R.string.matrix_feeds_all)
    else stringResource(R.string.matrix_feeds_only, room.feedIds.size + room.folderIds.size)

private val digestChoices = listOf(5, 10, 15, 25, 50)

@Composable
private fun DigestDialog(current: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    val options = buildList {
        addAll((digestChoices + listOf(current).filter { it > 0 }).distinct().sorted())
        add(0)
        add(-1)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.matrix_digest)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.matrix_digest_text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(option == current, role = Role.RadioButton) { onSelect(option) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == current, onClick = null)
                        Text(digestLabel(option), modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** All feeds, or only the ticked feeds and folders. */
@Composable
private fun FeedsDialog(room: ApiMatrixRoom, sources: SourcesOverview?, onDismiss: () -> Unit, onSave: (ApiMatrixRoom) -> Unit) {
    var all by remember { mutableStateOf(!room.limited) }
    var feeds by remember { mutableStateOf(room.feedIds.toSet()) }
    var folders by remember { mutableStateOf(room.folderIds.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.matrix_feeds)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Radio(stringResource(R.string.matrix_feeds_all), all) { all = true }
                Radio(stringResource(R.string.matrix_feeds_some), !all) { all = false }
                if (!all) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    SourceChecks(sources, feeds, folders, withFolders = true,
                        onFeed = { id, on -> feeds = if (on) feeds + id else feeds - id },
                        onFolder = { id, on -> folders = if (on) folders + id else folders - id })
                }
            }
        },
        confirmButton = {
            TextButton(
                // "Only" with nothing ticked would be all feeds again: not allowed.
                enabled = all || feeds.isNotEmpty() || folders.isNotEmpty(),
                onClick = {
                    onSave(if (all) room.copy(feedIds = emptyList(), folderIds = emptyList()) else room.copy(feedIds = feeds.toList(), folderIds = folders.toList()))
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MutesDialog(room: ApiMatrixRoom, sources: SourcesOverview?, onDismiss: () -> Unit, onSave: (List<Long>) -> Unit) {
    var muted by remember { mutableStateOf(room.mutedFeedIds.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.matrix_mutes)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.matrix_mutes_text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                SourceChecks(sources, muted, emptySet(), withFolders = false, onFeed = { id, on -> muted = if (on) muted + id else muted - id }, onFolder = { _, _ -> })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(muted.toList()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The user's feeds by folder, with a box each (and for folders, if [withFolders]). Feeds are known by feed ID. */
@Composable
private fun SourceChecks(
    sources: SourcesOverview?,
    feeds: Set<Long>,
    folders: Set<Long>,
    withFolders: Boolean,
    onFeed: (Long, Boolean) -> Unit,
    onFolder: (Long, Boolean) -> Unit,
) {
    if (sources == null) return
    sources.folders.forEach { folder ->
        if (withFolders) {
            Check(stringResource(R.string.matrix_folder, folder.folder.name), folder.folder.id in folders) { onFolder(folder.folder.id, it) }
        } else {
            Text(folder.folder.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        }
        folder.feeds.forEach { item ->
            val id = item.subscription.feedId
            Check(item.subscription.title, id in feeds, indent = true) { onFeed(id, it) }
        }
    }
    sources.unfiled.forEach { item ->
        val id = item.subscription.feedId
        Check(item.subscription.title, id in feeds) { onFeed(id, it) }
    }
}

@Composable
private fun BotStatus(status: ApiMatrixStatus) {
    Heading(R.string.matrix_bot)
    Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (status.running) R.string.matrix_bot_running else R.string.matrix_bot_stopped),
            style = MaterialTheme.typography.bodyLarge,
            color = if (status.running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
    Fact(R.string.matrix_bot_account, status.userId)
    Fact(R.string.matrix_bot_homeserver, status.homeserver)
    if (status.deviceId.isNotBlank()) Fact(R.string.matrix_bot_device, status.deviceId)
    Fact(R.string.matrix_bot_users, stringResource(R.string.matrix_bot_users_value, status.users, status.links))
    Fact(R.string.matrix_bot_rooms, status.rooms.toString())
    Fact(R.string.matrix_bot_posts, status.posts.toString())
    if (status.lastError.isNotBlank()) {
        Paragraph(stringResource(R.string.matrix_bot_error, status.lastError), error = true)
    }
    Paragraph(stringResource(R.string.matrix_bot_key_web))
}

@Composable
private fun Fact(label: Int, value: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Heading(title: Int) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Paragraph(text: String, error: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

@Composable
private fun SwitchRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Clickable(title: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Radio(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun Check(label: String, checked: Boolean, indent: Boolean = false, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(start = if (indent) 24.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, modifier = Modifier.padding(start = 16.dp))
    }
}

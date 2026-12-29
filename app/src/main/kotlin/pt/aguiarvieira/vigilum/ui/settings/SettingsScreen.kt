package pt.aguiarvieira.vigilum.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.BuildConfig
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.Downloads
import pt.aguiarvieira.vigilum.data.LinkOpening
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.PushChoice
import pt.aguiarvieira.vigilum.data.ReaderSettings
import pt.aguiarvieira.vigilum.data.SwipeAction
import pt.aguiarvieira.vigilum.data.ThemeMode
import pt.aguiarvieira.vigilum.push.PushMode
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    account: Account,
    onBack: () -> Unit,
    onManageFeeds: () -> Unit,
    onMatrix: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    var confirmSignOut by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Section(R.string.settings_appearance)
            Choice(
                R.string.theme, s.theme,
                listOf(
                    ThemeMode.System to stringResource(R.string.theme_system),
                    ThemeMode.Light to stringResource(R.string.theme_light),
                    ThemeMode.Dark to stringResource(R.string.theme_dark),
                    ThemeMode.Black to stringResource(R.string.theme_black),
                ),
                viewModel::setTheme,
            )

            Section(R.string.settings_reading)
            Choice(
                R.string.default_layout, s.layout,
                listOf(
                    ListLayout.List to stringResource(R.string.layout_list),
                    ListLayout.Cards to stringResource(R.string.layout_cards),
                    ListLayout.Gallery to stringResource(R.string.layout_gallery),
                ),
                viewModel::setLayout,
            )
            val swipes = listOf(
                SwipeAction.Read to stringResource(R.string.swipe_read),
                SwipeAction.Star to stringResource(R.string.swipe_star),
                SwipeAction.None to stringResource(R.string.swipe_none),
            )
            Choice(R.string.swipe_right, s.swipeRight, swipes, viewModel::setSwipeRight)
            Choice(R.string.swipe_left, s.swipeLeft, swipes, viewModel::setSwipeLeft)
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.text_size), style = MaterialTheme.typography.bodyLarge)
                Text("${(s.reader.textScale * 100).roundToInt()} %", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = s.reader.textScale,
                    onValueChange = { viewModel.setReader(s.reader.copy(textScale = (it * 20).roundToInt() / 20f)) },
                    valueRange = ReaderSettings.MIN_SCALE..ReaderSettings.MAX_SCALE,
                )
            }
            Toggle(stringResource(R.string.serif_text), null, s.reader.serif) { viewModel.setReader(s.reader.copy(serif = it)) }
            Choice(
                R.string.open_links_in, s.links,
                listOf(
                    LinkOpening.InApp to stringResource(R.string.links_in_app),
                    LinkOpening.Browser to stringResource(R.string.links_browser),
                ),
                viewModel::setLinks,
            )

            Section(R.string.settings_offline)
            Choice(
                R.string.downloads, s.downloads,
                listOf(
                    Downloads.Off to stringResource(R.string.downloads_off),
                    Downloads.Light to stringResource(R.string.downloads_light),
                    Downloads.Full to stringResource(R.string.downloads_full),
                ),
                viewModel::setDownloads,
            )
            Toggle(stringResource(R.string.downloads_unmetered), null, s.downloadsUnmeteredOnly, enabled = s.downloads != Downloads.Off, onChange = viewModel::setUnmeteredOnly)

            Section(R.string.settings_notifications)
            val upAvailable = remember { viewModel.unifiedPushAvailable() }
            val pushOptions = buildList {
                add(PushChoice.Automatic to stringResource(R.string.push_automatic))
                add(PushChoice.UnifiedPush to stringResource(R.string.push_mode_unifiedpush))
                add(PushChoice.Off to stringResource(R.string.push_off))
            }
            Choice(
                R.string.push_method, s.push, pushOptions, viewModel::setPush,
                summary = stringResource(
                    R.string.push_now,
                    when (state.pushMode) {
                        PushMode.Fcm -> stringResource(R.string.push_mode_fcm)
                        PushMode.UnifiedPush -> stringResource(R.string.push_mode_unifiedpush)
                        PushMode.None -> stringResource(R.string.push_none)
                    },
                ),
                describe = {
                    when (it) {
                        PushChoice.Automatic -> stringResource(R.string.push_automatic_text)
                        PushChoice.UnifiedPush -> stringResource(if (upAvailable) R.string.push_unifiedpush_text else R.string.push_unifiedpush_missing)
                        PushChoice.Off -> stringResource(R.string.push_off_text)
                    }
                },
                enabledOption = { it != PushChoice.UnifiedPush || upAvailable },
            )
            Action(stringResource(R.string.push_test), enabled = s.push != PushChoice.Off, onClick = viewModel::testPush)
            Action(stringResource(R.string.system_notification_settings)) {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }

            Section(R.string.settings_account)
            Text(
                stringResource(R.string.account_on_server, account.displayName, Uri.parse(account.serverUrl).host.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Action(stringResource(R.string.manage_feeds), onClick = onManageFeeds)
            Column(Modifier.fillMaxWidth().clickable(onClick = onMatrix).padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text(stringResource(R.string.matrix_settings), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.matrix_settings_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Action(stringResource(R.string.sign_out)) { confirmSignOut = true }

            Section(R.string.settings_about)
            Text(
                stringResource(R.string.version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).padding(bottom = 24.dp),
            )
        }
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.sign_out)) },
            text = { Text(stringResource(R.string.account_on_server, account.displayName, Uri.parse(account.serverUrl).host.orEmpty())) },
            confirmButton = { TextButton(onClick = { confirmSignOut = false; viewModel.signOut() }) { Text(stringResource(R.string.sign_out)) } },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Section(title: Int) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Action(title: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
    )
}

@Composable
private fun Toggle(title: String, summary: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A setting with one of several values, chosen in a dialog. */
@Composable
private fun <T> Choice(
    title: Int,
    value: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    summary: String? = null,
    describe: (@Composable (T) -> String?)? = null,
    enabledOption: (T) -> Boolean = { true },
) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        Text(
            options.firstOrNull { it.first == value }?.second.orEmpty() + (summary?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(title)) },
            text = {
                Column {
                    options.forEach { (option, label) ->
                        val enabled = enabledOption(option)
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = option == value, enabled = enabled, role = Role.RadioButton) {
                                    open = false
                                    onSelect(option)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == value, onClick = null, enabled = enabled)
                            Column(Modifier.padding(start = 16.dp)) {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                describe?.invoke(option)?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

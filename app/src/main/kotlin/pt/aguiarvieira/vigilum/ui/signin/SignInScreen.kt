package pt.aguiarvieira.vigilum.ui.signin

import android.content.ActivityNotFoundException
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.auth.SignInError
import pt.aguiarvieira.vigilum.auth.SignInProgress
import pt.aguiarvieira.vigilum.net.ServerInfo

@Composable
fun SignInScreen(expired: Boolean, viewModel: SignInViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val noBrowser = stringResource(R.string.signin_no_browser)

    LaunchedEffect(Unit) {
        viewModel.openBrowser.collect { uri ->
            try {
                CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
            } catch (_: ActivityNotFoundException) {
                android.widget.Toast.makeText(context, noBrowser, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Logo()
                Text(
                    stringResource(R.string.signin_title),
                    style = MaterialTheme.typography.displaySmall,
                    textAlign = TextAlign.Center,
                )
                if (expired) {
                    Notice(stringResource(R.string.signin_session_ended), error = false)
                }
                AnimatedContent(
                    targetState = when {
                        progress is SignInProgress.Completing -> Step.Completing
                        state.server != null -> Step.Confirm
                        else -> Step.Address
                    },
                    label = "signin-step",
                ) { step ->
                    when (step) {
                        Step.Completing -> Completing()
                        Step.Confirm -> state.server?.let { server ->
                            Confirm(
                                server = server,
                                failure = progress as? SignInProgress.Failed,
                                onSignIn = { viewModel.startSignIn() },
                                onChange = { viewModel.clearError(); viewModel.changeServer() },
                            )
                        }
                        Step.Address -> Address(
                            state = state,
                            onChange = viewModel::onAddressChange,
                            onContinue = viewModel::check,
                        )
                    }
                }
            }
        }
    }

    if (state.confirmInsecure) {
        AlertDialog(
            onDismissRequest = viewModel::dismissInsecure,
            title = { Text(stringResource(R.string.signin_insecure_title)) },
            text = { Text(stringResource(R.string.signin_insecure_text, state.server?.host.orEmpty())) },
            confirmButton = {
                TextButton(onClick = { viewModel.startSignIn(insecureConfirmed = true) }) {
                    Text(stringResource(R.string.signin_insecure_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissInsecure) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private enum class Step { Address, Confirm, Completing }

@Composable
private fun Logo() {
    Surface(
        shape = MaterialShapes.Cookie9Sided.toShape(),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(112.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(
                painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(112.dp),
            )
        }
    }
}

@Composable
private fun Address(state: SignInUiState, onChange: (String) -> Unit, onContinue: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.signin_address_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.address,
            onValueChange = onChange,
            label = { Text(stringResource(R.string.signin_address_label)) },
            placeholder = { Text("vigilum.example.org") },
            singleLine = true,
            enabled = !state.checking,
            isError = state.addressError != null,
            supportingText = state.addressError?.let { { Text(addressErrorText(it, state.errorDetail)) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { onContinue() }),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.checking) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        } else {
            Button(
                onClick = onContinue,
                enabled = state.address.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.signin_continue), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun Confirm(server: ServerInfo, failure: SignInProgress.Failed?, onSignIn: () -> Unit, onChange: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(server.host, style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.signin_server_version, server.version),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (server.enteredUrl != server.publicUrl) {
                    Text(
                        stringResource(R.string.signin_server_public_url, server.publicUrl),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    server.ssoLabel?.let { stringResource(R.string.signin_how_sso, it) } ?: stringResource(R.string.signin_how),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (server.insecure) Notice(stringResource(R.string.signin_insecure_notice), error = true)
        failure?.let { Notice(signInErrorText(it), error = it.error != SignInError.Cancelled) }
        Button(
            onClick = onSignIn,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.signin_button), style = MaterialTheme.typography.titleMedium) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = onChange) { Text(stringResource(R.string.signin_change_server)) }
        }
    }
}

@Composable
private fun Completing() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LoadingIndicator(Modifier.size(72.dp))
        Text(stringResource(R.string.signin_completing), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Notice(text: String, error: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun addressErrorText(error: AddressError, detail: String): String = when (error) {
    AddressError.Invalid -> stringResource(R.string.signin_error_invalid)
    AddressError.Unreachable -> stringResource(R.string.signin_error_unreachable, detail)
    AddressError.NotVigilum -> stringResource(R.string.signin_error_not_vigilum)
    AddressError.AppsNotSupported -> stringResource(R.string.signin_error_apps)
    AddressError.Misconfigured -> stringResource(R.string.signin_error_misconfigured, detail)
}

@Composable
private fun signInErrorText(failure: SignInProgress.Failed): String = when (failure.error) {
    SignInError.Cancelled -> stringResource(R.string.signin_error_cancelled)
    SignInError.Expired -> stringResource(R.string.signin_error_expired)
    SignInError.StateMismatch -> stringResource(R.string.signin_error_state)
    SignInError.Server -> stringResource(R.string.signin_error_server, failure.detail)
    SignInError.Network -> stringResource(R.string.signin_error_network, failure.detail)
}

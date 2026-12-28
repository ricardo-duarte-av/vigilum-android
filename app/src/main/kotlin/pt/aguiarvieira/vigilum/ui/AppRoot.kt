package pt.aguiarvieira.vigilum.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.ui.navigation.VigilumNavigation
import pt.aguiarvieira.vigilum.ui.signin.SignInScreen

/** Once, after sign-in: notifications need permission (Android 13+). */
@Composable
private fun AskForNotifications(viewModel: AppViewModel) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !granted && viewModel.shouldAskNotifications()) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Sign-in when nobody is signed in, else the reader. */
@Composable
fun AppRoot(viewModel: AppViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Crossfade(targetState = state::class, label = "session") { kind ->
        when (kind) {
            SessionState.Loading::class -> Box(Modifier.fillMaxSize())
            SessionState.SignedIn::class -> (state as? SessionState.SignedIn)?.let {
                AskForNotifications(viewModel)
                VigilumNavigation(account = it.account, onSignOut = viewModel::signOut)
            }
            else -> SignInScreen(expired = (state as? SessionState.SignedOut)?.expired == true)
        }
    }
}

package pt.aguiarvieira.vigilum.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.ui.navigation.VigilumNavigation
import pt.aguiarvieira.vigilum.ui.signin.SignInScreen

/** Sign-in when nobody is signed in, else the reader. */
@Composable
fun AppRoot(viewModel: AppViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Crossfade(targetState = state::class, label = "session") { kind ->
        when (kind) {
            SessionState.Loading::class -> Box(Modifier.fillMaxSize())
            SessionState.SignedIn::class -> (state as? SessionState.SignedIn)?.let {
                VigilumNavigation(account = it.account, onSignOut = viewModel::signOut)
            }
            else -> SignInScreen(expired = (state as? SessionState.SignedOut)?.expired == true)
        }
    }
}

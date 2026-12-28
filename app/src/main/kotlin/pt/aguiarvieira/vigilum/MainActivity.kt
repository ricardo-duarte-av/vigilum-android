package pt.aguiarvieira.vigilum

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dagger.hilt.android.AndroidEntryPoint
import pt.aguiarvieira.vigilum.account.Session
import pt.aguiarvieira.vigilum.account.SessionState
import pt.aguiarvieira.vigilum.auth.SignInManager
import pt.aguiarvieira.vigilum.push.ArticleNotifications
import pt.aguiarvieira.vigilum.ui.AppRoot
import pt.aguiarvieira.vigilum.ui.theme.VigilumTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var session: Session
    @Inject lateinit var signIn: SignInManager

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the splash until we know whether someone is signed in.
        installSplashScreen().setKeepOnScreenCondition { session.state.value is SessionState.Loading }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            VigilumTheme {
                AppRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** The OAuth redirect from the browser, or an article from a notification. */
    private fun handle(intent: Intent?) {
        ArticleNotifications.openRequest(intent)?.let {
            ArticleNotifications.openRequests.value = it
            return
        }
        intent?.data?.let(signIn::handleRedirect)
    }
}

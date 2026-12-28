package pt.aguiarvieira.vigilum

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dagger.hilt.android.AndroidEntryPoint
import pt.aguiarvieira.vigilum.ui.navigation.VigilumNavigation
import pt.aguiarvieira.vigilum.ui.theme.VigilumTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            VigilumTheme {
                VigilumNavigation()
            }
        }
    }
}

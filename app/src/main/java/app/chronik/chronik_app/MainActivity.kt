package app.chronik.chronik_app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chronik.chronik_app.ui.AppRoot
import app.chronik.chronik_app.ui.theme.ChronikTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ChronikApp).container
        setContent {
            val mode by container.preferences.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            ChronikTheme(
                darkTheme = if (mode == "dark") true else if (mode == "white") false else systemDark,
                whiteTheme = mode == "white"
            ) {
                AppRoot()
            }
        }
    }
}

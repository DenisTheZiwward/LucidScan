package ro.denis.scanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import ro.denis.scanner.ui.navigation.ScannerNavHost
import ro.denis.scanner.ui.theme.ScannerTheme

/** Single-activity host for the Scanner Compose UI. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ScannerTheme {
                ScannerNavHost()
            }
        }
    }
}

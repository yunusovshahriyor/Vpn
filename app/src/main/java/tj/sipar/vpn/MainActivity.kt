package tj.sipar.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tj.sipar.vpn.ui.navigation.SiparApp
import tj.sipar.vpn.ui.theme.SiparTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings = viewModel.settings.collectAsStateWithLifecycle().value
            SiparTheme(themeMode = settings.themeMode) {
                SiparApp(viewModel)
            }
        }
    }
}

package app.nearby

import android.content.Context
import android.os.Bundle
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NearbyApp() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }
}


@Composable
internal actual fun SettingsBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled, onBack)
}

@Composable
internal actual fun KeepScreenOnSetting(visible: Boolean) {
    val view = LocalView.current
    val preferences = remember(view) {
        view.context.getSharedPreferences("nearby_settings", Context.MODE_PRIVATE)
    }
    var enabled by remember(preferences) {
        mutableStateOf(preferences.getBoolean("keep_screen_on", true))
    }

    DisposableEffect(view, enabled) {
        val previous = view.keepScreenOn
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = previous }
    }

    if (visible) {
        Row(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .toggleable(value = enabled, role = Role.Switch, onValueChange = { keepOn ->
                    enabled = keepOn
                    preferences.edit().putBoolean("keep_screen_on", keepOn).apply()
                })
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Keep screen on", Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = null)
        }
    }
}

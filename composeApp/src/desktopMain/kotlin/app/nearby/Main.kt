package app.nearby

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "Nearby") {
        NearbyApp()
    }
}


@Composable
internal actual fun SettingsBackHandler(enabled: Boolean, onBack: () -> Unit) {
}

@Composable
internal actual fun KeepScreenOnSetting(visible: Boolean) {
}

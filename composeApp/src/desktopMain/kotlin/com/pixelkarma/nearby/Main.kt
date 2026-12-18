package com.pixelkarma.nearby

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

internal val LocalFileError = staticCompositionLocalOf<(String) -> Unit> { {} }

fun main() {
    if (System.getProperty("os.name").startsWith("Mac")) {
        System.setProperty("apple.awt.application.appearance", "system")
    }
    application {
        Window(onCloseRequest = ::exitApplication, title = "Nearby") {
            var fileError by remember { mutableStateOf<String?>(null) }
            CompositionLocalProvider(LocalFileError provides { fileError = it }) {
                NearbyApp()
                fileError?.let { message ->
                    NearbyTheme {
                        AlertDialog(
                            onDismissRequest = { fileError = null },
                            text = { Text(message) },
                            confirmButton = { TextButton(onClick = { fileError = null }) { Text("OK") } },
                        )
                    }
                }
            }
        }
    }
}


@Composable
internal actual fun KeepScreenOnSetting(visible: Boolean) {
}

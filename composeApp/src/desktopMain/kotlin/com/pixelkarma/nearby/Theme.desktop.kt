package com.pixelkarma.nearby

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.jetbrains.skiko.SystemTheme
import org.jetbrains.skiko.currentSystemTheme

@Composable
actual fun systemDarkTheme(): Boolean {
    var dark by remember { mutableStateOf(currentSystemTheme == SystemTheme.DARK) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            val latest = currentSystemTheme == SystemTheme.DARK
            if (dark != latest) dark = latest
        }
    }
    return dark
}


package com.pixelkarma.nearby

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable

@Composable
actual fun systemDarkTheme(): Boolean = isSystemInDarkTheme()


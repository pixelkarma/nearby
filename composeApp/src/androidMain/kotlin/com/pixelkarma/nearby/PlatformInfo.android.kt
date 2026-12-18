package com.pixelkarma.nearby

import android.os.Build

actual fun machineName(): String =
    Build.MODEL.trim().ifBlank { Build.DEVICE.trim().ifBlank { "unknown" } }

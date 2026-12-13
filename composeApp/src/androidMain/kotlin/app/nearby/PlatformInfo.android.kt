package app.nearby

import android.os.Build

actual fun machineName(): String =
    Build.MODEL.trim().ifBlank { Build.DEVICE.trim().ifBlank { "unknown" } }

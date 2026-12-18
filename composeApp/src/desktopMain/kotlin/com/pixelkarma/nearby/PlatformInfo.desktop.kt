package com.pixelkarma.nearby

import java.net.InetAddress

actual fun machineName(): String = runCatching { InetAddress.getLocalHost().hostName.trim() }
    .getOrNull()
    ?.takeIf(String::isNotBlank)
    ?: System.getenv("HOSTNAME")?.trim()?.takeIf(String::isNotBlank)
    ?: "unknown"

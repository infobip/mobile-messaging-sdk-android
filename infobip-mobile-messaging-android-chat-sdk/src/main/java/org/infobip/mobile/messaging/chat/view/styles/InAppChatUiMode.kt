/*
 * InAppChatUiMode.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.view.styles

enum class InAppChatUiMode {
    AUTO,
    DARK,
    LIGHT
}

internal const val LEGACY_DESIGN_DEPRECATION_MESSAGE =
    "Legacy design API is deprecated. Migrate to the new design: " +
        "https://github.com/infobip/mobile-messaging-sdk-android/wiki/In%E2%80%90app-chat#new-design"

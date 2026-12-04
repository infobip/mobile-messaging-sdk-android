/*
 * MobileMessagingChatProperty.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.properties;

import org.infobip.mobile.messaging.chat.view.styles.InAppChatUiMode;

public enum MobileMessagingChatProperty {

    IN_APP_CHAT_WIDGET_ID("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_ID", null),
    IN_APP_CHAT_WIDGET_TITLE("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_TITLE", null),
    IN_APP_CHAT_WIDGET_PRIMARY_COLOR("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_PRIMARY_COLOR", null),
    IN_APP_CHAT_WIDGET_LIGHT_PRIMARY_COLOR("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_LIGHT_PRIMARY_COLOR", null),
    IN_APP_CHAT_WIDGET_DARK_PRIMARY_COLOR("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_DARK_PRIMARY_COLOR", null),
    IN_APP_CHAT_WIDGET_DEFAULT_UI_MODE("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_DEFAULT_UI_MODE", InAppChatUiMode.LIGHT.name()),
    IN_APP_CHAT_WIDGET_BACKGROUND_COLOR("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_BACKGROUND_COLOR", null),
    IN_APP_CHAT_WIDGET_PRIMARY_TEXT_COLOR("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_PRIMARY_TEXT_COLOR", null),
    IN_APP_CHAT_WIDGET_MULTITHREAD("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_MULTITHREAD", false),
    IN_APP_CHAT_WIDGET_MULTICHANNEL_CONVERSATION("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_MULTICHANNEL_CONVERSATION", false),
    IN_APP_CHAT_WIDGET_CALLS_ENABLED("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_CALLS_ENABLED", false),
    IN_APP_CHAT_WIDGET_NEW_DESIGN_ENABLED("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_NEW_DESIGN_ENABLED", false),
    IN_APP_CHAT_WIDGET_THEMES("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_THEMES", null),
    IN_APP_CHAT_WIDGET_ATTACHMENT_ENABLED("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_ATTACHMENT_ENABLED", true),
    IN_APP_CHAT_WIDGET_ATTACHMENT_MAX_SIZE("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_ATTACHMENT_MAX_SIZE", 10_485_760L),  //10 MiB
    IN_APP_CHAT_WIDGET_ATTACHMENT_ALLOWED_EXTENSIONS("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_WIDGET_ATTACHMENT_ALLOWED_EXTENSIONS", null),
    IN_APP_CHAT_ACTIVATED("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_ACTIVATED", false),
    IN_APP_CHAT_PUSH_NAVIGATION_ENABLED("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_PUSH_NAVIGATION_ENABLED", false),
    IN_APP_CHAT_LANGUAGE("org.infobip.mobile.messaging.infobip.IN_APP_CHAT_LANGUAGE", null),
    UNREAD_CHAT_MESSAGES_COUNT("org.infobip.mobile.messaging.infobip.UNREAD_CHAT_MESSAGES_COUNT", 0);

    private final String key;
    private final Object defaultValue;

    MobileMessagingChatProperty(String key, Object defaultValue) {
        this.key = key;
        this.defaultValue = defaultValue;
    }

    public String getKey() {
        return key;
    }

    public Object getDefaultValue() {
        return defaultValue;
    }
}


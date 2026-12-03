/*
 * InAppView.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.interactive.inapp.view;

import android.content.Context;

import org.infobip.mobile.messaging.Message;
import org.infobip.mobile.messaging.interactive.NotificationAction;
import org.infobip.mobile.messaging.interactive.NotificationCategory;

import androidx.annotation.NonNull;

/**
 * @author sslavin
 * @since 13/04/2018.
 */
public interface InAppView {
    interface Callback {
        void buttonPressedFor(@NonNull InAppNativeView inAppView, @NonNull Message message, NotificationCategory category, @NonNull NotificationAction action);

        void actionButtonPressedFor(@NonNull InAppWebView inAppView, @NonNull Message message, NotificationCategory category, @NonNull NotificationAction action);

        void notificationPressedFor(@NonNull InAppWebView inAppView, @NonNull Message message, @NonNull NotificationAction action, Context context);

        void dismissed(@NonNull InAppView inAppView);

        default boolean canPresent(@NonNull InAppWebView view) { return true; }

        /** Deliberately deferred, not a user dismissal or a retryable load failure. */
        default void deferred(@NonNull InAppWebView view) { dismissed(view); }

        /** The dialog's Activity stopped. Unlike a dismissal, this must not start the next queued dialog. */
        default void activityStopped(@NonNull InAppWebView view) {
            if (view.wasShown()) dismissed(view);
            else deferred(view);
        }
    }
}


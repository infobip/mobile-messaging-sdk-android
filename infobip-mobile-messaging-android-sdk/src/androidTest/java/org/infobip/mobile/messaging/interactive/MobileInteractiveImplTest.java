/*
 * MobileInteractiveImplTest.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.interactive;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;

import org.infobip.mobile.messaging.Message;
import org.infobip.mobile.messaging.MessageHandlerModule;
import org.infobip.mobile.messaging.MobileMessagingCore;
import org.infobip.mobile.messaging.MobileMessagingProperty;
import org.infobip.mobile.messaging.interactive.inapp.InAppNotificationHandler;
import org.infobip.mobile.messaging.interactive.inapp.InAppWebViewMessage;
import org.infobip.mobile.messaging.interactive.predefined.PredefinedActionsProvider;
import org.infobip.mobile.messaging.util.PreferenceHelper;
import org.junit.Before;
import org.junit.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * @author sslavin
 * @since 18/04/2018.
 */
public class MobileInteractiveImplTest {

    private MessageHandlerModule mobileInteractive;

    private InAppNotificationHandler inAppNotificationHandler = mock(InAppNotificationHandler.class);

    // TODO: test remaining features and migrate tests from NotificationCategoriesTest

    @Before
    public void before() {
        reset(inAppNotificationHandler);
        mobileInteractive = new MobileInteractiveImpl(mock(Context.class), mock(MobileMessagingCore.class), inAppNotificationHandler, mock(PredefinedActionsProvider.class));
    }

    @Test
    public void shouldCallInAppHandlerWhenMessageReceived() {
        Message message = message();

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> mobileInteractive.handleMessage(message));

        verify(inAppNotificationHandler, times(1)).handleMessage(eq(message));
    }

    @Test
    public void shouldInvokeInAppHandlerWhenGoesToForeground() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> mobileInteractive.applicationInForeground());

        verify(inAppNotificationHandler, times(1)).appWentToForeground();
    }

    @Test
    public void shouldIgnoreFullFeaturedMessageWithoutRenderingOptIn() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        MessageHandlerModule interactive = new MobileInteractiveImpl(context, mock(MobileMessagingCore.class), inAppNotificationHandler, mock(PredefinedActionsProvider.class));
        Message message = fullFeaturedMessage();
        try {
            PreferenceHelper.saveBoolean(context, MobileMessagingProperty.FULL_FEATURE_IN_APPS_ENABLED, false);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> interactive.handleMessage(message));
            verify(inAppNotificationHandler, never()).handleMessage(any(InAppWebViewMessage.class));
            verify(inAppNotificationHandler, never()).handleMessage(any(Message.class));

            PreferenceHelper.saveBoolean(context, MobileMessagingProperty.FULL_FEATURE_IN_APPS_ENABLED, true);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> interactive.handleMessage(message));
            verify(inAppNotificationHandler, times(1)).handleMessage(any(InAppWebViewMessage.class));
        } finally {
            PreferenceHelper.remove(context, MobileMessagingProperty.FULL_FEATURE_IN_APPS_ENABLED);
        }
    }

    private Message message() {
        return new Message();
    }

    private Message fullFeaturedMessage() {
        Message message = new Message();
        message.setMessageId("ff");
        message.setInternalData("{\"inAppDetails\":{\"url\":\"https://example.invalid/inapp\",\"type\":1}}");
        return message;
    }
}

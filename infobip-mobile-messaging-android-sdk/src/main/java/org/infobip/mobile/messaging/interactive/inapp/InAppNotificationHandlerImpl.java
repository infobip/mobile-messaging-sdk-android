/*
 * InAppNotificationHandlerImpl.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.interactive.inapp;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import org.infobip.mobile.messaging.Message;
import org.infobip.mobile.messaging.MessageHandlerModule;
import org.infobip.mobile.messaging.MobileMessagingCore;
import org.infobip.mobile.messaging.OpenLivechatAction;
import org.infobip.mobile.messaging.logging.MobileMessagingLogger;
import org.infobip.mobile.messaging.app.ActivityStarterWrapper;
import org.infobip.mobile.messaging.app.ContentIntentWrapper;
import org.infobip.mobile.messaging.interactive.MobileInteractive;
import org.infobip.mobile.messaging.interactive.NotificationAction;
import org.infobip.mobile.messaging.interactive.NotificationCategory;
import org.infobip.mobile.messaging.interactive.inapp.cache.OneMessageCache;
import org.infobip.mobile.messaging.interactive.inapp.cache.OneMessagePreferenceCache;
import org.infobip.mobile.messaging.interactive.inapp.foreground.ForegroundStateMonitorImpl;
import org.infobip.mobile.messaging.interactive.inapp.rules.InAppRules;
import org.infobip.mobile.messaging.interactive.inapp.rules.ShowOrNot;
import org.infobip.mobile.messaging.interactive.inapp.view.DialogStack;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppNativeView;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppView;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppViewFactory;
import org.infobip.mobile.messaging.interactive.inapp.view.InAppWebView;
import org.infobip.mobile.messaging.interactive.inapp.view.QueuedDialogStack;
import org.infobip.mobile.messaging.interactive.inapp.view.ctx.InAppCtx;
import org.infobip.mobile.messaging.interactive.inapp.view.ctx.InAppNativeCtx;
import org.infobip.mobile.messaging.interactive.inapp.view.ctx.InAppWebCtx;
import org.infobip.mobile.messaging.interactive.platform.AndroidInteractiveBroadcaster;
import org.infobip.mobile.messaging.interactive.platform.InteractiveBroadcaster;
import org.infobip.mobile.messaging.interactive.predefined.PredefinedActionsProvider;
import org.infobip.mobile.messaging.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

/**
 * @author sslavin
 * @since 11/04/2018.
 */

public class InAppNotificationHandlerImpl implements InAppNotificationHandler, InAppView.Callback {
    private static final String TAG = "[InAppNotificationHandler]";
    private static final int RETRY_DELAY_MS = 500;
    private static final int MAX_WEBVIEW_RETRIES = 3;
    private final MobileInteractive mobileInteractive;
    private final InAppViewFactory inAppViewFactory;
    private final InAppRules inAppRules;
    private final OneMessageCache oneMessageCache;
    private final DialogStack dialogStack;
    private final InteractiveBroadcaster interactiveBroadcaster;
    private final ActivityStarterWrapper activityStarterWrapper;
    private final MessageHandlerModule inAppChatModule;
    private ContentIntentWrapper contentIntentWrapper;
    private final FullFeaturedInAppDisplayController<InAppWebViewMessage> fullFeaturedDisplay = new FullFeaturedInAppDisplayController<>();
    private final Map<InAppWebView, FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage>> presentations = new IdentityHashMap<>();
    private final Map<Long, Integer> retryCounts = new HashMap<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @VisibleForTesting
    InAppNotificationHandlerImpl(MobileInteractive mobileInteractive, InAppViewFactory inAppViewFactory, InAppRules inAppRules, OneMessageCache oneMessageCache, DialogStack dialogStack,
                                 InteractiveBroadcaster interactiveBroadcaster, ActivityStarterWrapper activityStarterWrapper, MessageHandlerModule inAppChatModule) {
        this.mobileInteractive = mobileInteractive;
        this.inAppViewFactory = inAppViewFactory;
        this.inAppRules = inAppRules;
        this.oneMessageCache = oneMessageCache;
        this.dialogStack = dialogStack;
        this.interactiveBroadcaster = interactiveBroadcaster;
        this.activityStarterWrapper = activityStarterWrapper;
        this.inAppChatModule = inAppChatModule;
    }

    public InAppNotificationHandlerImpl(Context context) {
        this(MobileInteractive.getInstance(context),
                new InAppViewFactory(),
                new InAppRules(
                        MobileInteractive.getInstance(context),
                        new ForegroundStateMonitorImpl(context),
                        new PredefinedActionsProvider(context),
                        MobileMessagingCore.getInstance(context).getNotificationSettings()
                ),
                new OneMessagePreferenceCache(context),
                new QueuedDialogStack(),
                new AndroidInteractiveBroadcaster(context),
                new ActivityStarterWrapper(context, MobileMessagingCore.getInstance(context)),
                MobileMessagingCore.getInstance(context).findMessageHandlerModule(MobileMessagingCore.IN_APP_CHAT_MESSAGE_HANDLER_MODULE_NAME)
        );
        fullFeaturedDisplay.setEnabled(MobileMessagingCore.getInstance(context).isFullFeaturedInAppDisplayEnabled());
    }

    @Override
    public void handleMessage(Message message) {
        ShowOrNot showOrNot = inAppRules.shouldDisplayDialogFor(message);

        if (!showOrNot.shouldShowNow() && showOrNot.shouldShowWhenInForeground()) {
            oneMessageCache.save(message);
            return;
        }
        displayDialogFor(message, inAppRules.areModalInAppNotificationsEnabled());
    }

    @Override
    public void handleMessage(InAppWebViewMessage message) {
        if (fullFeaturedDisplay.received(message, false, message.getSentTimestamp()) == null) {
            MobileMessagingLogger.d(TAG, "Ignoring FF older than the pending one: " + message.getMessageId());
            return;
        }
        MobileMessagingLogger.d(TAG, "Latest FF pending message: " + message.getMessageId());
        retryCounts.clear();
        resumeFullFeaturedInApp();
    }

    @Override
    public void fullFeaturedInAppDisplayChanged(boolean enabled) {
        fullFeaturedDisplay.setEnabled(enabled);
        MobileMessagingLogger.d(TAG, "FF display enabled: " + enabled);
        if (!enabled) {
            suspendUnshownFullFeaturedInApps();
        } else {
            resumeFullFeaturedInApp();
        }
    }

    @Override
    public void clearPendingInApps() {
        oneMessageCache.getAndRemove(); // A persisted (possibly personalized) mirror must not replay after a reset.
        fullFeaturedDisplay.clear();
        retryCounts.clear();
        // Drop queued contexts first, so cancelling a queued head can't start the next entry after cleanup.
        dialogStack.clear();
        suspendUnshownFullFeaturedInApps();
        presentations.clear();
    }

    @VisibleForTesting
    String pendingFullFeaturedForTest() {
        FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending = fullFeaturedDisplay.peek();
        return pending != null ? pending.message.getMessageId() : null;
    }

    private void suspendUnshownFullFeaturedInApps() {
        for (InAppWebView view : new ArrayList<>(presentations.keySet())) {
            if (!view.wasShown()) view.cancelPendingPresentation();
        }
    }

    private void resumeFullFeaturedInApp() {
        FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending = fullFeaturedDisplay.peek();
        if (pending == null) return;
        ShowOrNot conditions = inAppRules.shouldDisplayDialogFor(pending.message);
        if (!conditions.shouldShowNow() && !conditions.shouldShowWhenInForeground()) {
            MobileMessagingLogger.d(TAG, "Discarding expired/ineligible FF: " + pending.message.getMessageId());
            fullFeaturedDisplay.consume(pending); // Expired/invalid latest: no fallback.
            retryCounts.remove(pending.sequence);
            return;
        }
        if (!fullFeaturedDisplay.isEnabled() || !conditions.shouldShowNow()) return;
        fullFeaturedDisplay.consume(pending);
        if (pending.manual || inAppRules.areModalInAppNotificationsEnabled()) {
            MobileMessagingLogger.d(TAG, "Submitting FF presentation: " + pending.message.getMessageId());
            dialogStack.add(createInAppWebCtx(pending, conditions));
        } else {
            interactiveBroadcaster.inAppNotificationIsReadyToDisplay(pending.message);
        }
    }

    @Override
    public void appWentToForeground() {
        // Drop old Activity contexts first, so cancelling a queued head can't start the next stale entry.
        dialogStack.clear();
        // Finish unshown Activity-bound attempts; deferral puts their message back as pending.
        suspendUnshownFullFeaturedInApps();
        presentations.clear();
        Message message = oneMessageCache.getAndRemove();
        if (message != null) {
            InAppWebViewMessage legacyWebMessage = InAppWebViewMessage.createInAppWebViewMessage(message);
            // Previous SDK versions shared this disk cache with native mirrors.
            // Do not replay stale FF content from it; new FF pending state is memory-only.
            if (legacyWebMessage == null) handleMessage(message);
        }
        resumeFullFeaturedInApp();
    }

    @Override
    public void displayDialogFor(Message message) {
        InAppWebViewMessage wvMessage = InAppWebViewMessage.createInAppWebViewMessage(message);

        if (wvMessage != null) {
            fullFeaturedDisplay.received(wvMessage, true, wvMessage.getSentTimestamp());
            retryCounts.clear();
            resumeFullFeaturedInApp();
        } else {
            displayDialogFor(message, true);
        }
    }

    private void displayDialogFor(Message message, Boolean displayingEnabled) {
        ShowOrNot showOrNot = inAppRules.shouldDisplayDialogFor(message);

        if (!showOrNot.shouldShowNow()) {
            return;
        }

        if (displayingEnabled) {
            dialogStack.add(createInAppNativeCtx(message, showOrNot));
        } else {
            interactiveBroadcaster.inAppNotificationIsReadyToDisplay(message);
        }
    }

    private InAppCtx createInAppWebCtx(FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending, ShowOrNot showOrNot) {
        InAppWebView view = inAppViewFactory.create(showOrNot.getBaseActivityForDialog(), this, pending.message);
        presentations.put(view, pending);
        return new InAppWebCtx(view, pending.message, showOrNot.getActionsToShowFor());
    }

    @Override
    public boolean canPresent(@NonNull InAppWebView view) {
        FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending = presentations.get(view);
        return pending != null && fullFeaturedDisplay.isEnabled()
                && inAppRules.shouldDisplayDialogFor(pending.message).shouldShowNow();
    }

    @Override
    public void deferred(@NonNull InAppWebView view) {
        FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending = presentations.remove(view);
        if (pending == null) return; // Ignore callbacks from an already cancelled WebView.
        fullFeaturedDisplay.defer(pending);
        dialogStack.remove(view);
        // No retry timer for a deliberate pause/background transition.
    }

    @Override
    public void activityStopped(@NonNull InAppWebView view) {
        // Queued entries belong to the stopping Activity: drop them instead of starting the next one,
        // as appWentToForeground() does. Unshown FF attempts are deferred, so the newest stays pending.
        dialogStack.clear();
        FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending = presentations.remove(view);
        if (pending != null) {
            retryCounts.remove(pending.sequence);
            if (!view.wasShown()) fullFeaturedDisplay.defer(pending);
        }
        suspendUnshownFullFeaturedInApps();
    }

    private InAppCtx createInAppNativeCtx(Message message, ShowOrNot showOrNot) {
        InAppNativeView view = inAppViewFactory.create(showOrNot.getBaseActivityForDialog(), this, message);
        return new InAppNativeCtx(view, message, showOrNot.getCategory(), showOrNot.getActionsToShowFor());
    }

    @Override
    public void userPressedNotificationButtonForMessage(@NonNull Message message) {
        oneMessageCache.remove(message);
        removePendingFullFeatured(message);
    }

    private void removePendingFullFeatured(Message message) {
        FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending = fullFeaturedDisplay.peek();
        if (pending != null && TextUtils.equals(pending.message.getMessageId(), message.getMessageId())) {
            fullFeaturedDisplay.consume(pending);
        }
    }

    @Override
    public void userTappedNotificationForMessage(@NonNull Message message) {
        if (TextUtils.isEmpty(message.getCategory())) {
            oneMessageCache.remove(message);
            removePendingFullFeatured(message);
        }
    }

    @Override
    public void buttonPressedFor(@NonNull InAppNativeView inAppView, @NonNull Message message, NotificationCategory category, @NonNull NotificationAction action) {
        mobileInteractive.triggerSdkActionsFor(action, message);
        Intent callbackIntent = interactiveBroadcaster.notificationActionTapped(message, category, action);
        handleButtonPress(message, action, callbackIntent);
    }

    @Override
    public void actionButtonPressedFor(@NonNull InAppWebView inAppView, @NonNull Message message, NotificationCategory category, @NonNull NotificationAction action) {
        Intent callbackIntent = interactiveBroadcaster.notificationActionTapped(message, category, action);
        handleButtonPress(message, action, callbackIntent);
    }

    @Override
    public void notificationPressedFor(@NonNull InAppWebView inAppView, @NonNull Message message, @NonNull NotificationAction action, Context context) {
        Intent callbackIntent;
        if (StringUtils.isNotBlank(message.getWebViewUrl())) {
            callbackIntent = contentIntentWrapper(context).createWebViewContentIntent(message);
        } else if (StringUtils.isNotBlank(message.getBrowserUrl())) {
            callbackIntent = contentIntentWrapper(context).createBrowserIntent(message.getBrowserUrl());
        } else {
            callbackIntent = contentIntentWrapper(context).createContentIntent(message, MobileMessagingCore.getInstance(context).getNotificationSettings());
        }
        handleButtonPress(message, action, callbackIntent);
    }

    private void handleButtonPress(@NonNull Message message, @NonNull NotificationAction action, Intent callbackIntent) {
        if (PredefinedActionsProvider.isOpenAction(action.getId()) || action.bringsAppToForeground()) {
            if (StringUtils.isNotBlank(message.getWebViewUrl())) {
                activityStarterWrapper.startWebViewActivity(callbackIntent, message.getWebViewUrl());
            } else if (StringUtils.isNotBlank(message.getBrowserUrl())) {
                activityStarterWrapper.startBrowser(message.getBrowserUrl());
            } else if (OpenLivechatAction.parseFrom(message) != null && inAppChatModule != null) {
                inAppChatModule.messageTapped(message);
            } else {
                activityStarterWrapper.startCallbackActivity(callbackIntent);
            }
        }
    }

    private ContentIntentWrapper contentIntentWrapper(Context context) {
        if (contentIntentWrapper == null) {
            contentIntentWrapper = new ContentIntentWrapper(context);
        }
        return contentIntentWrapper;
    }

    @Override
    public void dismissed(@NonNull InAppView inAppView) {
        FullFeaturedInAppDisplayController.Pending<InAppWebViewMessage> pending =
                inAppView instanceof InAppWebView ? presentations.remove(inAppView) : null;
        dialogStack.remove(inAppView);
        if (pending != null && !((InAppWebView) inAppView).wasShown() && ((InAppWebView) inAppView).canRetryPresentation()) {
            int attempts = retryCounts.containsKey(pending.sequence) ? retryCounts.get(pending.sequence) : 0;
            if (attempts < MAX_WEBVIEW_RETRIES && fullFeaturedDisplay.defer(pending)) {
                retryCounts.put(pending.sequence, attempts + 1);
                MobileMessagingLogger.w(TAG, "Retrying FF presentation " + (attempts + 1));
                mainHandler.postDelayed(() -> {
                    if (fullFeaturedDisplay.peek() == pending) resumeFullFeaturedInApp();
                }, RETRY_DELAY_MS);
                return;
            }
        }
        if (pending != null) retryCounts.remove(pending.sequence);
    }
}

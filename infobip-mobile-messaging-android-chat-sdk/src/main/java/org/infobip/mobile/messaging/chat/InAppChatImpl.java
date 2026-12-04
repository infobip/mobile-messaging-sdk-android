/*
 * InAppChatImpl.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import org.infobip.mobile.messaging.Message;
import org.infobip.mobile.messaging.MessageHandlerModule;
import org.infobip.mobile.messaging.MobileMessaging;
import org.infobip.mobile.messaging.MobileMessagingCore;
import org.infobip.mobile.messaging.MobileMessagingProperty;
import org.infobip.mobile.messaging.NotificationSettings;
import org.infobip.mobile.messaging.OpenLivechatAction;
import org.infobip.mobile.messaging.app.ActivityLifecycleMonitor;
import org.infobip.mobile.messaging.app.ActivityStarterWrapper;
import org.infobip.mobile.messaging.app.ContentIntentWrapper;
import org.infobip.mobile.messaging.chat.core.InAppChatBroadcasterImpl;
import org.infobip.mobile.messaging.chat.core.InAppChatNotificationInteractionHandler;
import org.infobip.mobile.messaging.chat.core.InAppChatScreenImpl;
import org.infobip.mobile.messaging.chat.core.MultithreadStrategy;
import org.infobip.mobile.messaging.chat.core.SessionStorage;
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetApi;
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetApiImpl;
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetLanguage;
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetWebView;
import org.infobip.mobile.messaging.chat.mobileapi.InAppChatSynchronizer;
import org.infobip.mobile.messaging.chat.mobileapi.IsChatAvailable;
import org.infobip.mobile.messaging.chat.mobileapi.LivechatRegistrationChecker;
import org.infobip.mobile.messaging.chat.mobileapi.LivechatWidgetConfigSynchronizer;
import org.infobip.mobile.messaging.chat.models.ContextualData;
import org.infobip.mobile.messaging.chat.properties.MobileMessagingChatProperty;
import org.infobip.mobile.messaging.chat.properties.PropertyHelper;
import org.infobip.mobile.messaging.chat.utils.WebViewDataDirectoryHelper;
import org.infobip.mobile.messaging.chat.view.InAppChatActivity;
import org.infobip.mobile.messaging.chat.view.InAppChatView;
import org.infobip.mobile.messaging.chat.view.styles.InAppChatTheme;
import org.infobip.mobile.messaging.chat.view.styles.InAppChatUiMode;
import org.infobip.mobile.messaging.logging.MobileMessagingLogger;
import org.infobip.mobile.messaging.mobileapi.MobileApiResourceProvider;
import org.infobip.mobile.messaging.mobileapi.MobileMessagingError;
import org.infobip.mobile.messaging.mobileapi.Result;
import org.infobip.mobile.messaging.platform.AndroidBroadcaster;
import org.infobip.mobile.messaging.util.PreferenceHelper;
import org.infobip.mobile.messaging.util.StringUtils;

import java.util.concurrent.Executors;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class InAppChatImpl extends InAppChat implements MessageHandlerModule {

    private final static String TAG = "InAppChat";
    @SuppressLint("StaticFieldLeak")
    private static InAppChatImpl instance;
    private MobileMessagingCore mmCore;
    private Context context;
    private AndroidBroadcaster coreBroadcaster;
    private InAppChatBroadcasterImpl inAppChatBroadcaster;
    private InAppChatScreenImpl inAppChatScreen;
    private PropertyHelper propertyHelper;
    private MobileApiResourceProvider mobileApiResourceProvider;
    private InAppChatSynchronizer inAppChatSynchronizer;
    private LivechatWidgetConfigSynchronizer lcWidgetConfigSynchronizer;
    private LivechatRegistrationChecker lcRegIgChecker;
    private LivechatWidgetApi lcWidgetApi;
    private InAppChatNotificationInteractionHandler defaultNotificationTapHandler;
    private ContentIntentWrapper contentIntentWrapper;
    private ActivityStarterWrapper activityStarterWrapper;

    //region MessageHandlerModule
    public InAppChatImpl() {
    }

    @Override
    public void init(Context appContext) {
        this.context = appContext;
        WebViewDataDirectoryHelper.INSTANCE.cleanupStaleDataDirectoryIfNeeded(appContext);
    }

    @Override
    public boolean handleMessage(Message message) {
        if (!message.isChatMessage()) {
            return false;
        }
        int unreadChatMessageCount = propertyHelper().findInt(MobileMessagingChatProperty.UNREAD_CHAT_MESSAGES_COUNT) + 1;
        propertyHelper().saveInt(MobileMessagingChatProperty.UNREAD_CHAT_MESSAGES_COUNT, unreadChatMessageCount);
        inAppChatBroadcaster().unreadMessagesCounterUpdated(unreadChatMessageCount);
        coreBroadcaster().messageReceived(message);
        if (!isChatWidgetOnForeground() && !message.isSilent()) {
            int notificationId = mobileMessagingCore().getNotificationHandler().displayNotification(message);
            coreBroadcaster().notificationDisplayed(message, notificationId);
        }
        MobileMessagingLogger.d(TAG, "Message with id: " + message.getMessageId() + " was handled by inAppChat MessageHandler");
        return true;
    }

    private boolean isChatWidgetOnForeground() {
        Activity activity = null;
        ActivityLifecycleMonitor activityLifecycleMonitor = mobileMessagingCore().getActivityLifecycleMonitor();
        if (activityLifecycleMonitor != null) {
            activity = activityLifecycleMonitor.getForegroundActivity();
        }
        if (activity == null) return false;

        //InAppChatActivity is on foreground
        if (activity.getClass().toString().equals(InAppChatActivity.class.toString())) return true;

        //InAppChatView is visible
        return isInAppChatViewPresent(activity);
    }

    private boolean isInAppChatViewPresent(Activity activity) {
        View rootView = activity.findViewById(android.R.id.content).getRootView();
        if (rootView instanceof ViewGroup) {
            View inAppChatView = findViewByType((ViewGroup) rootView, InAppChatView.class);
            return inAppChatView != null && inAppChatView.getVisibility() == View.VISIBLE;
        }
        else {
            return false;
        }
    }

    private View findViewByType(ViewGroup viewGroup, Class<?> type) {
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View childView = viewGroup.getChildAt(i);

            if (type.isInstance(childView)) {
                return childView;
            }
            else if (childView instanceof ViewGroup) {
                View foundView = findViewByType((ViewGroup) childView, type);
                if (foundView != null) {
                    return foundView;
                }
            }
        }
        return null;
    }

    @Override
    public boolean messageTapped(Message message) {
        OpenLivechatAction action = OpenLivechatAction.parseFrom(message);
        if (message == null || (!message.isChatMessage() && action == null)) {
            return false;
        }

        InAppChatNotificationInteractionHandler handler = getNotificationInteractionHandler();
        if (handler == null) {
            handler = getDefaultNotificationInteractionHandler();
        }
        handler.onNotificationInteracted(message);

        coreBroadcaster().notificationTapped(message);
        NotificationSettings notificationSettings = mobileMessagingCore().getNotificationSettings();
        if (notificationSettings != null && notificationSettings.markSeenOnTap()) {
            mobileMessagingCore().setMessagesSeen(message.getMessageId());
        }
        return true;
    }

    private void onOpenChatActionTriggered(@NonNull Message message, @NonNull OpenLivechatAction action) {
        MobileMessagingLogger.d(TAG, "onOpenChatActionTriggered() for message: " + message.getBody() + " with action: " + action);
        Intent chatIntent = InAppChatActivity.startIntent(
                context,
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP,
                message
        );
        context.startActivity(chatIntent);
    }

    private void onChatNotificationTapped(@NonNull Message message) {
        MobileMessagingLogger.d(TAG, "onChatNotificationTapped() for message: " + message.getBody());
        NotificationSettings notificationSettings = mobileMessagingCore().getNotificationSettings();
        if (notificationSettings != null) {
            Intent callbackIntent = contentIntentWrapper().createContentIntent(message, notificationSettings);
            if (callbackIntent != null) {
                activityStarterWrapper().startCallbackActivity(callbackIntent);
            }
        }
    }

    @Override
    public void applicationInForeground() {
        performSyncActions();
    }

    // must be done on separate thread if it's not invoked by UI thread
    private void cleanupWidgetData() {
        sessionStorage().setLcWidgetConfigSyncResult(null);
        try {
            new Handler(Looper.getMainLooper()).post(() -> {
                getLivechatWidgetApi().reset();
            });
        } catch (Throwable t) {
            MobileMessagingLogger.e(TAG, "Error while cleaning up widget data: " + t.getMessage());
        }
    }

    @Override
    public void depersonalize() {
        cleanupWidgetData();
        resetMessageCounter();
    }

    @Override
    public void performSyncActions() {
        inAppChatSynchronizer().sync(mobileMessagingCore().getPushRegistrationId());
    }

    //endregion

    //region InAppChat public functions
    @NonNull
    public static InAppChat getInstance(Context context) {
        if (instance == null) {
            instance = MobileMessagingCore.getInstance(context).getMessageHandlerModule(InAppChatImpl.class);
        }
        try {
            new PropertyHelper(context).saveBoolean(MobileMessagingChatProperty.IN_APP_CHAT_ACTIVATED, true);
        } catch (Exception e) {
            MobileMessagingLogger.e(TAG, "In-app chat wasn't activated, call activate()");
        }
        return instance;
    }

    @Override
    public void activate() {
        propertyHelper().saveBoolean(MobileMessagingChatProperty.IN_APP_CHAT_ACTIVATED, true);
    }

    @Override
    public boolean isChatAvailable() {
        return IsChatAvailable.check(propertyHelper(), mobileMessagingCore());
    }

    @Override
    @NonNull
    public InAppChatScreenImpl inAppChatScreen() {
        if (inAppChatScreen == null) {
            inAppChatScreen = new InAppChatScreenImpl(context, sessionStorage());
        }
        if (!isActivated()) {
            MobileMessagingLogger.w(TAG, "In-app chat wasn't activated, call activate()");
        }
        return inAppChatScreen;
    }

    @Override
    public void cleanup() {
        mobileApiResourceProvider = null;
        inAppChatSynchronizer = null;
        lcRegIgChecker = null;
        lcWidgetApi = null;
        lcWidgetConfigSynchronizer = null;
        contentIntentWrapper = null;
        activityStarterWrapper = null;
        mmCore = null;
        coreBroadcaster = null;
        inAppChatBroadcaster = null;
        inAppChatScreen = null;
        propertyHelper = null;
        sessionStorage().clean();
        cleanupWidgetData();
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ID);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_TITLE);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_PRIMARY_COLOR);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_LIGHT_PRIMARY_COLOR);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_DARK_PRIMARY_COLOR);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_DEFAULT_UI_MODE);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_BACKGROUND_COLOR);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_PRIMARY_TEXT_COLOR);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_MULTITHREAD);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_MULTICHANNEL_CONVERSATION);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_CALLS_ENABLED);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_THEMES);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ATTACHMENT_ENABLED);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ATTACHMENT_MAX_SIZE);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ATTACHMENT_ALLOWED_EXTENSIONS);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_ACTIVATED);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_PUSH_NAVIGATION_ENABLED);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_LANGUAGE);
        propertyHelper().remove(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_NEW_DESIGN_ENABLED);
        PreferenceHelper.remove(context, MobileMessagingProperty.DEFAULT_IN_APP_CHAT_PUSH_TITLE);
        PreferenceHelper.remove(context, MobileMessagingProperty.DEFAULT_IN_APP_CHAT_PUSH_BODY);
        resetMessageCounter();
    }

    @Override
    public void resetMessageCounter() {
        MobileMessagingLogger.d(TAG, "Resetting unread message counter to 0");
        propertyHelper().remove(MobileMessagingChatProperty.UNREAD_CHAT_MESSAGES_COUNT);
        inAppChatBroadcaster().unreadMessagesCounterUpdated(0);
    }

    @Override
    public int getMessageCounter() {
        return propertyHelper().findInt(MobileMessagingChatProperty.UNREAD_CHAT_MESSAGES_COUNT);
    }

    @Override
    public void setLanguage(@NonNull LivechatWidgetLanguage language) {
        setLanguage(language, new MobileMessaging.ResultListener<LivechatWidgetLanguage>() {
            @Override
            public void onResult(Result<LivechatWidgetLanguage, MobileMessagingError> result) {
                if (!result.isSuccess()) {
                    MobileMessagingLogger.e(TAG, "Set language error: " + result.getError().getMessage());
                }
            }
        });
    }

    @Override
    public void setLanguage(@NonNull LivechatWidgetLanguage language, @Nullable MobileMessaging.ResultListener<LivechatWidgetLanguage> resultListener) {
        try {
            propertyHelper().saveString(MobileMessagingChatProperty.IN_APP_CHAT_LANGUAGE, language.getWidgetCode());
            if (resultListener != null) {
                resultListener.onResult(new Result<>(language));
            }
        } catch (Throwable t) {
            if (resultListener != null) {
                resultListener.onResult(new Result<>(MobileMessagingError.createFrom(t)));
            }
        }
    }

    @NonNull
    @Override
    public LivechatWidgetLanguage getLanguage() {
        String storedLanguage = propertyHelper().findString(MobileMessagingChatProperty.IN_APP_CHAT_LANGUAGE);
        String language = null;
        if (StringUtils.isNotBlank(storedLanguage)) {
            language = storedLanguage;
        }
        else if (mobileMessagingCore() != null && mobileMessagingCore().getInstallation() != null) {
            language = mobileMessagingCore().getInstallation().getLanguage();
        }
        return LivechatWidgetLanguage.findLanguageOrDefault(language);
    }

    @Override
    public void sendContextualData(@Nullable String data) {
        sendContextualData(data, MultithreadStrategy.ACTIVE, null);
    }

    @Override
    public void sendContextualData(@Nullable String data, @Nullable MultithreadStrategy flag) {
        sendContextualData(data, flag, null);
    }

    @Override
    public void sendContextualData(@Nullable String data, @Nullable MultithreadStrategy flag, @Nullable MobileMessaging.ResultListener<Void> resultListener) {
        Result<Void, MobileMessagingError> result = null;
        try {
            if (data == null || data.isEmpty()) {
                sessionStorage().setContextualData(null);
                result = new Result<>(MobileMessagingError.createFrom(new IllegalArgumentException("Could not send contextual data. Data is null or empty.")));
            }
            else if (flag == null) {
                sessionStorage().setContextualData(null);
                result = new Result<>(MobileMessagingError.createFrom(new IllegalArgumentException("Could not send contextual data. Strategy flag is null.")));
            }
            else {
                sessionStorage().setContextualData(new ContextualData(data, flag));
                MobileMessagingLogger.d(TAG, "Contextual data is stored, will be sent once chat is loaded.");
                result = new Result<>(null);
            }
        } catch (Throwable throwable) {
            result = new Result<>(MobileMessagingError.createFrom(throwable));
        } finally {
            if (result != null) {
                if (resultListener != null) {
                    resultListener.onResult(result);
                }
                else if (!result.isSuccess()) {
                    MobileMessagingLogger.e(TAG, "sendContextualData() failed: " + result.getError().getMessage());
                }
            }
        }
    }

    @Override
    public void setWidgetJwtProvider(org.infobip.mobile.messaging.chat.core.JwtProvider jwtProvider) {
        sessionStorage().setJwtProvider(jwtProvider);
    }

    @Nullable
    @Override
    public org.infobip.mobile.messaging.chat.core.JwtProvider getWidgetJwtProvider() {
        return sessionStorage().getJwtProvider();
    }

    @Deprecated
    @Override
    public void setTheme(@Nullable InAppChatTheme theme) {
        sessionStorage().setTheme(theme);
    }

    @Deprecated
    @Override
    @Nullable
    public InAppChatTheme getTheme() {
        return sessionStorage().getTheme();
    }

    @Deprecated
    @Override
    public void setWidgetTheme(@Nullable String widgetThemeName) {
        sessionStorage().setWidgetTheme(widgetThemeName);
    }

    @Deprecated
    @Override
    @Nullable
    public String getWidgetTheme() {
        return sessionStorage().getWidgetTheme();
    }

    @Override
    public void setUiMode(@NonNull InAppChatUiMode mode) {
        sessionStorage().setInAppChatUiMode(mode);
    }

    @NonNull
    @Override
    public InAppChatUiMode getUiMode() {
        InAppChatUiMode result = sessionStorage().getInAppChatUiMode();
        if (result == null) {
            try {
                String mode = propertyHelper().findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_DEFAULT_UI_MODE);
                if (StringUtils.isNotBlank(mode))
                    result = InAppChatUiMode.valueOf(mode);
            } catch (Exception e) {
                MobileMessagingLogger.w(TAG, "Failed to parse InAppChatUiMode from property: " + e.getMessage());
            }
        }
        if (result == null) {
            result = InAppChatUiMode.LIGHT;
        }
        return result;
    }

    @Override
    public String getDomain() {
        return sessionStorage().getDomain();
    }

    @Override
    public void setDomain(String domain) {
        sessionStorage().setDomain(domain);
    }

    @Override
    public void setChatPushTitle(@Nullable String title) {
        PreferenceHelper.saveString(context, MobileMessagingProperty.DEFAULT_IN_APP_CHAT_PUSH_TITLE, title);
    }

    @Nullable
    @Override
    public String getChatPushTitle() {
        return PreferenceHelper.findString(context, MobileMessagingProperty.DEFAULT_IN_APP_CHAT_PUSH_TITLE);
    }

    @Override
    public void setChatPushBody(@Nullable String body) {
        PreferenceHelper.saveString(context, MobileMessagingProperty.DEFAULT_IN_APP_CHAT_PUSH_BODY, body);
    }

    @Nullable
    @Override
    public String getChatPushBody() {
        return PreferenceHelper.findString(context, MobileMessagingProperty.DEFAULT_IN_APP_CHAT_PUSH_BODY);
    }

    @Override
    public LivechatWidgetApi getLivechatWidgetApi() {
        return livechatWidgetApi();
    }

    @Override
    public void setPushNavigationEnabled(boolean enabled) {
        propertyHelper().saveBoolean(MobileMessagingChatProperty.IN_APP_CHAT_PUSH_NAVIGATION_ENABLED, enabled);
    }

    @Override
    public boolean isPushNavigationEnabled() {
        return propertyHelper().findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_PUSH_NAVIGATION_ENABLED);
    }

    @Override
    public void setNotificationInteractionHandler(@Nullable InAppChatNotificationInteractionHandler notificationTapHandler) {
        sessionStorage().setInAppChatNotificationInteractionHandler(notificationTapHandler);
    }

    @Nullable
    @Override
    public InAppChatNotificationInteractionHandler getNotificationInteractionHandler() {
        return sessionStorage().getInAppChatNotificationInteractionHandler();
    }

    @NonNull
    @Override
    public InAppChatNotificationInteractionHandler getDefaultNotificationInteractionHandler() {
        if (defaultNotificationTapHandler == null) {
            defaultNotificationTapHandler = new InAppChatNotificationInteractionHandler() {
                @Override
                public void onNotificationInteracted(@NonNull Message message) {
                    MobileMessagingLogger.d(TAG, "onNotificationInteracted() for message: " + message.getBody());
                    OpenLivechatAction action = OpenLivechatAction.parseFrom(message);
                    if (action != null && action.threadId == null) {
                        onOpenChatActionTriggered(message, action); //from broadcast
                    } else if (action != null && StringUtils.isNotBlank(action.threadId) && isPushNavigationEnabled()) {
                        onOpenChatActionTriggered(message, action); //from LC message
                    } else if (message.isChatMessage()) {
                        onChatNotificationTapped(message);
                    }
                }
            };
        }
        return defaultNotificationTapHandler;
    }
    //endregion

    // region private functions
    synchronized private LivechatWidgetApi livechatWidgetApi() {
        if (lcWidgetApi == null) {
            lcWidgetApi = createLivechatWidgetApi();
        }
        return lcWidgetApi;
    }

    // java
    private LivechatWidgetApi createLivechatWidgetApi() {
        LivechatWidgetWebView webView = createWebViewWithProcessLockHandling();
        return new LivechatWidgetApiImpl(
                LivechatWidgetApi.INSTANCE_ID_LC_WIDGET_API,
                webView,
                mobileMessagingCore(),
                this,
                propertyHelper(),
                sessionStorage().getScope()
        );
    }

    private LivechatWidgetWebView createWebViewWithProcessLockHandling() {
        try {
            return new LivechatWidgetWebView(context);
        } catch (RuntimeException e) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("Using WebView from more than one process")) {
                MobileMessagingLogger.w(TAG, "WebView multi-process lock on first creation, attempting cleanup...", e);
                boolean cleaned = WebViewDataDirectoryHelper.INSTANCE.cleanupStaleDataDirectory(context);
                if (cleaned) {
                    MobileMessagingLogger.d(TAG, "Retrying WebView creation after data directory cleanup...");
                    return new LivechatWidgetWebView(context);
                }
            }
            throw e;
        }
    }

    synchronized private AndroidBroadcaster coreBroadcaster() {
        if (coreBroadcaster == null) {
            coreBroadcaster = new AndroidBroadcaster(context);
        }
        return coreBroadcaster;
    }

    synchronized private InAppChatBroadcasterImpl inAppChatBroadcaster() {
        if (inAppChatBroadcaster == null) {
            inAppChatBroadcaster = new InAppChatBroadcasterImpl(context);
        }
        return inAppChatBroadcaster;
    }

    private MobileApiResourceProvider mobileApiResourceProvider() {
        if (mobileApiResourceProvider == null) {
            mobileApiResourceProvider = new MobileApiResourceProvider();
        }
        return mobileApiResourceProvider;
    }

    synchronized private LivechatWidgetConfigSynchronizer livechatWidgetConfigSynchronizer() {
        if (lcWidgetConfigSynchronizer == null) {
            lcWidgetConfigSynchronizer = new LivechatWidgetConfigSynchronizer(
                    context,
                    mobileMessagingCore(),
                    coreBroadcaster(),
                    inAppChatBroadcaster(),
                    mobileApiResourceProvider().getMobileApiChat(context));
        }
        return lcWidgetConfigSynchronizer;
    }

    synchronized private InAppChatSynchronizer inAppChatSynchronizer() {
        if (inAppChatSynchronizer == null) {
            inAppChatSynchronizer = new InAppChatSynchronizer(
                    TAG,
                    sessionStorage(),
                    propertyHelper(),
                    livechatWidgetConfigSynchronizer(),
                    livechatRegistrationIdChecker()
            );
        }
        return inAppChatSynchronizer;
    }

    synchronized private PropertyHelper propertyHelper() {
        if (propertyHelper == null) {
            propertyHelper = new PropertyHelper(context);
        }
        return propertyHelper;
    }

    synchronized private MobileMessagingCore mobileMessagingCore() {
        if (mmCore == null) {
            mmCore = MobileMessagingCore.getInstance(context);
        }
        return mmCore;
    }

    synchronized private LivechatRegistrationChecker livechatRegistrationIdChecker() {
        if (lcRegIgChecker == null) {
            lcRegIgChecker = new LivechatRegistrationChecker(
                    mobileMessagingCore(),
                    propertyHelper(),
                    inAppChatBroadcaster(),
                    mobileApiResourceProvider().getMobileApiAppInstance(context),
                    Executors.newSingleThreadExecutor()
            );
        }
        return lcRegIgChecker;
    }

    synchronized private SessionStorage sessionStorage() {
        return SessionStorage.INSTANCE;
    }

    synchronized private ContentIntentWrapper contentIntentWrapper() {
        if (contentIntentWrapper == null) {
            contentIntentWrapper = new ContentIntentWrapper(context);
        }
        return contentIntentWrapper;
    }

    synchronized private ActivityStarterWrapper activityStarterWrapper() {
        if (activityStarterWrapper == null) {
            activityStarterWrapper = new ActivityStarterWrapper(context, mobileMessagingCore());
        }
        return activityStarterWrapper;
    }

    private boolean isActivated() {
        return propertyHelper().findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_ACTIVATED);
    }
    //endregion
}

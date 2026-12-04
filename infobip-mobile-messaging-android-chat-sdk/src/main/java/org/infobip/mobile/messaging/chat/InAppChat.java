/*
 * InAppChat.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat;

import android.content.Context;

import org.infobip.mobile.messaging.MobileMessaging;
import org.infobip.mobile.messaging.chat.core.InAppChatNotificationInteractionHandler;
import org.infobip.mobile.messaging.chat.core.JwtProvider;
import org.infobip.mobile.messaging.chat.core.MultithreadStrategy;
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetApi;
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetLanguage;
import org.infobip.mobile.messaging.chat.view.styles.InAppChatTheme;
import org.infobip.mobile.messaging.chat.view.styles.InAppChatUiMode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Main interface for in-app chat communication
 */
@SuppressWarnings("unused")
public abstract class InAppChat {

    /**
     * Returns instance of chat api
     *
     * @param context android context
     * @return instance of chat api
     */
    @NonNull
    public synchronized static InAppChat getInstance(Context context) {
        return InAppChatImpl.getInstance(context);
    }

    /**
     * Activates In-app chat service, what ensures all chat necessary configurations are synced with the server.
     */
    public abstract void activate();

    /**
     * Checks whether the in-app chat is ready to be shown to the user.
     * <p>
     * In-app chat is considered ready when the widget configuration has been synced and
     * Infobip's unique push registration ID has been issued.
     * Widget configuration sync requires In-app chat service to be activated by calling {@code activate()} method.
     * </p>
     * @return {@code true} if the in-app chat is ready to be presented to the user,
     *         {@code false} otherwise.
     * @see org.infobip.mobile.messaging.chat.core.InAppChatEvent#IN_APP_CHAT_AVAILABILITY_UPDATED
     */
    public abstract boolean isChatAvailable();

    /**
     * Creates in-app chat screen
     *
     * @return chat view object
     * @see InAppChatScreen#show()
     */
    @NonNull
    public abstract InAppChatScreen inAppChatScreen();

    /**
     * Cleans up all in-app chat data.
     * <p>NOTE: There is no need to invoke this method manually as library manages web view data</p>
     */
    public abstract void cleanup();

    /**
     * Resets current unread chat push message counter to zero. MM SDK automatically resets the counter when InAppChatFragment/Activity appears on screen.
     */
    public abstract void resetMessageCounter();

    /**
     * Returns current unread chat push message counter.
     */
    public abstract int getMessageCounter();

    /**
     * Set an in-app chat's language
     *
     * @param language language is used by livechat widget and in-app chat native parts
     * @see MobileMessaging.ResultListener
     */
    public abstract void setLanguage(@NonNull LivechatWidgetLanguage language);

    /**
     * Set an in-app chat's language
     *
     * @param language       language is used by livechat widget and in-app chat native parts
     * @param resultListener listener to report the result on
     * @see MobileMessaging.ResultListener
     */
    public abstract void setLanguage(@NonNull LivechatWidgetLanguage language, @Nullable MobileMessaging.ResultListener<LivechatWidgetLanguage> resultListener);

    /**
     * Returns current in-app chat language
     *
     * @return current in-app chat language or default {@code LivechatWidgetLanguage.ENGLISH}
     */
    @NonNull
    public abstract LivechatWidgetLanguage getLanguage();

    /**
     * Set contextual data of the livechat widget.
     * If the function is called when the chat is loaded,
     * data will be sent immediately, otherwise they will be sent to the chat once it is loaded.
     * Every function invocation will overwrite the previous contextual data.
     *
     * @param data contextual data in the form of JSON string
     * @param flag multithread strategy {@code MultithreadStrategy}
     */
    public abstract void sendContextualData(@Nullable String data, @Nullable MultithreadStrategy flag);

    /**
     * Set contextual data of the livechat widget with false ({@code MultithreadStrategy.ACTIVE}) value for multithread strategy.
     * If the function is called when the chat is loaded,
     * data will be sent immediately, otherwise they will be sent to the chat once it is loaded.
     * Every function invocation will overwrite the previous contextual data.
     *
     * @param data contextual data in the form of JSON string
     */
    public abstract void sendContextualData(@Nullable String data);

    /**
     * Set contextual data of the livechat widget.
     * If the function is called when the chat is loaded,
     * data will be sent immediately, otherwise they will be sent to the chat once it is loaded.
     * Every function invocation will overwrite the previous contextual data.
     *
     * @param data contextual data in the form of JSON string
     * @param flag multithread strategy {@code MultithreadStrategy}
     * @param resultListener listener to report the result on
     * @see MobileMessaging.ResultListener
     */
    public abstract void sendContextualData(@Nullable String data, @Nullable MultithreadStrategy flag, @Nullable MobileMessaging.ResultListener<Void> resultListener);

    /**
     * Set {@link JwtProvider} to give in-app chat ability to authenticate.
     *
     * @param jwtProvider provider instance
     * @see JwtProvider
     */
    public abstract void setWidgetJwtProvider(JwtProvider jwtProvider);

    /**
     * Returns instance of {@link JwtProvider}
     *
     * @return instance of {@link JwtProvider}
     * @see JwtProvider
     */
    @Nullable
    public abstract JwtProvider getWidgetJwtProvider();

    /**
     * Set theme, it is alternative to `IB_AppTheme.Chat` defined in xml, if set xml values are replaced.
     * It allows to customise native views of In-app chat.
     *
     * @param theme data object holding all style attributes
     * @deprecated Legacy design API is deprecated. Migrate to the
     * <a href="https://github.com/infobip/mobile-messaging-sdk-android/wiki/In%E2%80%90app-chat#new-design">new design</a>.
     */
    @Deprecated
    public abstract void setTheme(@Nullable InAppChatTheme theme);

    /**
     * Get current theme. Theme is alternative to `IB_AppTheme.Chat` defined in xml.
     *
     * @return theme data object holding all style attributes
     * @deprecated Legacy design API is deprecated. Migrate to the
     * <a href="https://github.com/infobip/mobile-messaging-sdk-android/wiki/In%E2%80%90app-chat#new-design">new design</a>.
     */
    @Deprecated
    @Nullable
    public abstract InAppChatTheme getTheme();

    /**
     * Sets a livechat widget's theme.
     * You can define widget themes in <a href="https://portal.infobip.com/apps/livechat/widgets">Live chat widget setup page</a> in Infobip Portal, section `Advanced customization`.
     * Please check widget <a href="https://www.infobip.com/docs/live-chat/widget-customization">documentation</a> for more details.
     *
     * <p>You must set widget theme before chat is shown. Function does not change theme once chat is already presented - in runtime.</p>
     *
     * @param widgetThemeName unique theme name, empty or blank value is ignored
     * @deprecated Legacy design API is deprecated. Migrate to the
     * <a href="https://github.com/infobip/mobile-messaging-sdk-android/wiki/In%E2%80%90app-chat#new-design">new design</a>.
     */
    @Deprecated
    public abstract void setWidgetTheme(@Nullable String widgetThemeName);

    /**
     * Get current livechat widget theme.
     *
     * @return applied theme name of livechat widget
     * @deprecated Legacy design API is deprecated. Migrate to the
     * <a href="https://github.com/infobip/mobile-messaging-sdk-android/wiki/In%E2%80%90app-chat#new-design">new design</a>.
     */
    @Deprecated
    @Nullable
    public abstract String getWidgetTheme();

    /**
     * Sets the in app chat's UI mode.
     *
     * <p>You must set the UI mode before chat is shown. This function does not change the UI mode once chat is already presented.</p>
     *
     * @param mode UI mode to be applied to the livechat widget
     */
    public abstract void setUiMode(@NonNull InAppChatUiMode mode);

    /**
     * Gets the current in app chat UI mode.
     *
     * @return applied livechat widget UI mode
     */
    @NonNull
    public abstract InAppChatUiMode getUiMode();

    /**
     * Set the domain of the livechat widget.
     *
     * @param domain domain of the widget
     */
    public abstract void setDomain(String domain);

    /**
     * Get current domain of the livechat widget.
     *
     * @return domain of the widget
     */
    @Nullable
    public abstract String getDomain();

    /**
     * Set custom title for in-app chat notifications
     *
     * @param title custom title to be set for notifications
     */
    public abstract void setChatPushTitle(@Nullable String title);

    /**
     * Get current custom in-app chat notifications title
     *
     * @return custom title for chat notifications
     */
    @Nullable
    public abstract String getChatPushTitle();

    /**
     * Set custom body for in-app chat notifications
     *
     * @param body custom body to be set for notifications
     */
    public abstract void setChatPushBody(@Nullable String body);

    /**
     * Get current custom in-app chat notifications body
     *
     * @return custom body for chat notifications
     */
    @Nullable
    public abstract String getChatPushBody();

    /**
     * Enables or disables automatic navigation to in-app chat for chat message pushes with a valid thread ID.
     * The setting is persisted and is {@code false} by default.
     * The "Open chatbot in LiveChat" action without a thread ID still opens in-app chat.
     *
     * @param enabled whether automatic chat push navigation is enabled
     */
    public abstract void setPushNavigationEnabled(boolean enabled);

    /**
     * Returns the stored automatic navigation setting for chat message pushes with a valid thread ID.
     * The setting is {@code false} by default.
     *
     * @return {@code true} if automatic chat push navigation is enabled
     */
    public abstract boolean isPushNavigationEnabled();

    /**
     * Get instance of {@link LivechatWidgetApi} to interact with livechat widget
     * without need to show either {@code InAppChatView} or {@code InAppChatFragment} in UI.
     *
     * Before using this API, you must ensure that the In-app chat service is activated by calling {@link InAppChat#activate()}.
     * You can also check if the {@code LivechatWidgetApi} is ready to use by {@link InAppChat#isChatAvailable()}
     * or {@code InAppChatEvent.IN_APP_CHAT_AVAILABILITY_UPDATED} broadcast event.
     *
     * @return {@link LivechatWidgetApi} instance
     * @see org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetApi
     */
    public abstract LivechatWidgetApi getLivechatWidgetApi();

    /**
     * Sets a custom {@link InAppChatNotificationInteractionHandler} to handle user interactions
     * with in-app chat-related notifications.
     * <p><strong>If not set, the default tap handler will be used.</strong></p>
     *
     * <p>The handler is triggered when the user interacts with any of the following:</p>
     * <ul>
     *     <li>An in-app chat message push notification</li>
     *     <li>A <a href="https://www.infobip.com/docs/mobile-app-messaging/push-notification">push notification</a> with the "Open chatbot in LiveChat" tap action</li>
     *     <li>A <a href="https://www.infobip.com/docs/mobile-app-messaging/push-notification#mirror-push-notifications">mirror push notification</a> with the primary button action "Open chatbot in LiveChat"</li>
     *     <li>An <a href="https://www.infobip.com/docs/mobile-app-messaging/send-in-app-message#create-in-app-message"> in-app message</a> with the "Open chatbot in LiveChat" tap action</li>
     * </ul>
     *
     * @param notificationTapHandler the handler to process in-app chat notification taps
     */
    public abstract void setNotificationInteractionHandler(@Nullable InAppChatNotificationInteractionHandler notificationTapHandler);

    /**
     * Returns the currently set {@link InAppChatNotificationInteractionHandler}, which handles user interactions with in-app chat notifications.
     *
     * @return the {@link InAppChatNotificationInteractionHandler} currently handling in-app chat notification taps, or {@code null} if none is set
     * @see org.infobip.mobile.messaging.chat.core.InAppChatNotificationInteractionHandler
     */
    @Nullable
    public abstract InAppChatNotificationInteractionHandler getNotificationInteractionHandler();

    /**
     * Returns the default {@link InAppChatNotificationInteractionHandler}.
     *
     * <p>The default handler parses the notification's {@link org.infobip.mobile.messaging.OpenLivechatAction}:</p>
     * <ul>
     *     <li>If the action has no thread ID, as with the "Open chatbot in LiveChat" action,
     *     it opens {@link org.infobip.mobile.messaging.chat.view.InAppChatActivity}.</li>
     *     <li>If the action contains a valid chat thread ID and push navigation is enabled,
     *     it opens {@link org.infobip.mobile.messaging.chat.view.InAppChatActivity}.</li>
     *     <li>Otherwise, an in-app chat message push notification opens the callback activity
     *     defined in {@link org.infobip.mobile.messaging.NotificationSettings#getCallbackActivity()}.</li>
     * </ul>
     *
     * <p>In multi-thread mode, the chat activity opens the specified thread when a thread ID is present.
     * Without a thread ID, it creates a thread with the optional keyword or opens the new-thread screen.
     * In single-thread mode, the optional keyword is sent to the current chat and the thread ID is ignored.</p>
     *
     * @return the default {@link InAppChatNotificationInteractionHandler} used to handle in-app chat notification taps
     * @see org.infobip.mobile.messaging.chat.core.InAppChatNotificationInteractionHandler
     * @see org.infobip.mobile.messaging.NotificationSettings#getCallbackActivity()
     */
    @NonNull
    public abstract InAppChatNotificationInteractionHandler getDefaultNotificationInteractionHandler();

}

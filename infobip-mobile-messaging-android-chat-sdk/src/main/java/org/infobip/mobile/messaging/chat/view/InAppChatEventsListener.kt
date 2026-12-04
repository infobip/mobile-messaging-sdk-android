/*
 * InAppChatEventsListener.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.view

import org.infobip.mobile.messaging.api.chat.WidgetInfo
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetMessage
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetResult
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetThread
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetThreads
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetView
import org.infobip.mobile.messaging.chat.view.styles.LEGACY_DESIGN_DEPRECATION_MESSAGE

/**
 * Events listener propagates InAppChat related events.
 *
 * You can use [DefaultInAppChatEventsListener] to override only necessary methods.
 */
interface InAppChatEventsListener {

    /**
     * Called when chat loading finished.
     */
    fun onChatLoadingFinished(result: LivechatWidgetResult<Unit>)

    /**
     * Called when chat connection has been paused by [InAppChatView.pauseChatConnection].
     * Chat loaded and connected state is not the same. Chat can be loaded but connection can be stopped.
     */
    fun onChatConnectionPaused(result: LivechatWidgetResult<Unit>)

    /**
     * Called when chat connection has been resumed by [InAppChatView.resumeChatConnection].
     */
    fun onChatConnectionResumed(result: LivechatWidgetResult<Unit>)

    /**
     * Called when any chat message payload is sent.
     */
    fun onChatSent(result: LivechatWidgetResult<LivechatWidgetMessage?>)

    /**
     * Called when chat contextual data are sent.
     */
    fun onChatContextualDataSent(result: LivechatWidgetResult<String?>)

    /**
     * Called when livechat widget thread is created.
     */
    fun onChatThreadCreated(result: LivechatWidgetResult<LivechatWidgetMessage?>)

    /**
     * Called when chat threads were requested.
     */
    fun onChatThreadsReceived(result: LivechatWidgetResult<LivechatWidgetThreads>)

    /**
     * Called when chat active thread was requested.
     * Success result can contains null if there is no existing thread for current user session or current widget destination is not [LivechatWidgetView.THREAD].
     */
    fun onChatActiveThreadReceived(result: LivechatWidgetResult<LivechatWidgetThread?>)

    /**
     * Called when chat thread is shown.
     */
    fun onChatThreadShown(result: LivechatWidgetResult<LivechatWidgetThread>)

    /**
     * Called when chat thread list is shown.
     */
    fun onChatThreadListShown(result: LivechatWidgetResult<Unit>)

    /**
     * Called when chat language has been changed.
     */
    fun onChatLanguageChanged(result: LivechatWidgetResult<String?>)

    /**
     * Called when chat theme has been changed.
     */
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    fun onChatWidgetThemeChanged(result: LivechatWidgetResult<String?>)

    /**
     * Called when the chat UI mode has been changed.
     */
    fun onChatUiModeChanged(result: LivechatWidgetResult<String?>)

    /**
     * Chat controls visibility has changed.
     *
     * @param isVisible true if controls are visible, false otherwise
     */
    fun onChatControlsVisibilityChanged(isVisible: Boolean)

    /**
     * Chat view has changed.
     *
     * @param widgetView current chat view
     */
    fun onChatViewChanged(widgetView: LivechatWidgetView)

    /**
     * Chat [WidgetInfo] has been updated.
     *
     * @param widgetInfo updated widget info
     */
    fun onChatWidgetInfoUpdated(widgetInfo: WidgetInfo)

    /**
     * Chat message has been received.
     *
     * @param rawMessage raw message received by the chat
     */
    fun onChatRawMessageReceived(rawMessage: String)

    /**
     * Called when a URL inside the chat was interacted.
     *
     * Allows the host application to intercept and handle URL clicks from the chat
     * (e.g. to open a deep link, an in-app browser, or a custom flow).
     *
     * Return `true` if you handled URL interaction.
     * Return `false` to let the SDK handle it: `http`/`https` URLs are opened via
     * [android.content.Intent.ACTION_VIEW]; other schemes are discarded.
     *
     * Only called for non-blank URLs.
     *
     * @param url the non-blank URL being interacted with
     * @return `true` if the URL was handled by the caller, `false` otherwise
     */
    fun onChatUrlInteracted(url: String): Boolean

}

/**
 * Default implementation of [InAppChatEventsListener] with empty methods.
 * It allows you to override only necessary methods.
 */
open class DefaultInAppChatEventsListener : InAppChatEventsListener {
    override fun onChatLoadingFinished(result: LivechatWidgetResult<Unit>) {}
    override fun onChatConnectionPaused(result: LivechatWidgetResult<Unit>) {}
    override fun onChatConnectionResumed(result: LivechatWidgetResult<Unit>) {}
    override fun onChatSent(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onChatContextualDataSent(result: LivechatWidgetResult<String?>) {}
    override fun onChatThreadCreated(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onChatControlsVisibilityChanged(isVisible: Boolean) {}
    override fun onChatViewChanged(widgetView: LivechatWidgetView) {}
    override fun onChatWidgetInfoUpdated(widgetInfo: WidgetInfo) {}
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    override fun onChatWidgetThemeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onChatUiModeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onChatRawMessageReceived(rawMessage: String) {}
    override fun onChatThreadsReceived(result: LivechatWidgetResult<LivechatWidgetThreads>) {}
    override fun onChatActiveThreadReceived(result: LivechatWidgetResult<LivechatWidgetThread?>) {}
    override fun onChatThreadShown(result: LivechatWidgetResult<LivechatWidgetThread>) {}
    override fun onChatThreadListShown(result: LivechatWidgetResult<Unit>) {}
    override fun onChatLanguageChanged(result: LivechatWidgetResult<String?>) {}
    override fun onChatUrlInteracted(url: String): Boolean = false
}

/**
 * Default implementation of [InAppChatFragment.EventsListener] with empty methods.
 * It allows you to override only necessary methods.
 */
open class DefaultInAppChatFragmentEventsListener : InAppChatFragment.EventsListener {
    override fun onChatAttachmentPreviewOpened(url: String?, type: String?, caption: String?): Boolean = false
    override fun onExitChatPressed() {}
    override fun onChatLoadingFinished(result: LivechatWidgetResult<Unit>) {}
    override fun onChatConnectionPaused(result: LivechatWidgetResult<Unit>) {}
    override fun onChatConnectionResumed(result: LivechatWidgetResult<Unit>) {}
    override fun onChatSent(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onChatContextualDataSent(result: LivechatWidgetResult<String?>) {}
    override fun onChatThreadCreated(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onChatThreadsReceived(result: LivechatWidgetResult<LivechatWidgetThreads>) {}
    override fun onChatActiveThreadReceived(result: LivechatWidgetResult<LivechatWidgetThread?>) {}
    override fun onChatThreadShown(result: LivechatWidgetResult<LivechatWidgetThread>) {}
    override fun onChatThreadListShown(result: LivechatWidgetResult<Unit>) {}
    override fun onChatLanguageChanged(result: LivechatWidgetResult<String?>) {}
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    override fun onChatWidgetThemeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onChatUiModeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onChatControlsVisibilityChanged(isVisible: Boolean) {}
    override fun onChatViewChanged(widgetView: LivechatWidgetView) {}
    override fun onChatWidgetInfoUpdated(widgetInfo: WidgetInfo) {}
    override fun onChatRawMessageReceived(rawMessage: String) {}
    override fun onChatUrlInteracted(url: String): Boolean = false
}

/**
 * Default implementation of [InAppChatView.EventsListener] with empty methods.
 * It allows you to override only necessary methods.
 */
open class DefaultInAppChatViewEventsListener : InAppChatView.EventsListener {
    override fun onChatAttachmentPreviewOpened(url: String?, type: String?, caption: String?) {}
    override fun onChatLoadingFinished(result: LivechatWidgetResult<Unit>) {}
    override fun onChatConnectionPaused(result: LivechatWidgetResult<Unit>) {}
    override fun onChatConnectionResumed(result: LivechatWidgetResult<Unit>) {}
    override fun onChatSent(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onChatContextualDataSent(result: LivechatWidgetResult<String?>) {}
    override fun onChatThreadCreated(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onChatThreadsReceived(result: LivechatWidgetResult<LivechatWidgetThreads>) {}
    override fun onChatActiveThreadReceived(result: LivechatWidgetResult<LivechatWidgetThread?>) {}
    override fun onChatThreadShown(result: LivechatWidgetResult<LivechatWidgetThread>) {}
    override fun onChatThreadListShown(result: LivechatWidgetResult<Unit>) {}
    override fun onChatLanguageChanged(result: LivechatWidgetResult<String?>) {}
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    override fun onChatWidgetThemeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onChatUiModeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onChatControlsVisibilityChanged(isVisible: Boolean) {}
    override fun onChatViewChanged(widgetView: LivechatWidgetView) {}
    override fun onChatWidgetInfoUpdated(widgetInfo: WidgetInfo) {}
    override fun onChatRawMessageReceived(rawMessage: String) {}
    override fun onChatUrlInteracted(url: String): Boolean = false
}

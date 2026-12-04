/*
 * LivechatWidgetEventsListener.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.core.widget

import org.infobip.mobile.messaging.chat.view.styles.LEGACY_DESIGN_DEPRECATION_MESSAGE

/**
 * Interface for listening to events from livechat widget.
 *
 * You can use [DefaultLivechatWidgetEventsListener] to override only necessary methods.
 */
interface LivechatWidgetEventsListener {

    //Loading events
    /**
     * Called when livechat widget page starts loading.
     */
    fun onPageStarted(url: String?)

    /**
     * Called when livechat widget page loading finished.
     */
    fun onPageFinished(url: String?)

    /**
     * Called when the livechat widget has finished loading.
     * A success result indicates that the loading process is complete.
     * The boolean flag in the payload specifies whether the widget is fully loaded and ready for use.
     * Typically, this flag will be true. However, there are scenarios where the loading completes successfully, but the widget is not loaded,
     * such as when [LivechatWidgetApi.reset] is called.
     */
    fun onLoadingFinished(result: LivechatWidgetResult<Boolean>)

    //Widget API callbacks
    /**
     * Called when livechat widget connection is paused.
     */
    fun onConnectionPaused(result: LivechatWidgetResult<Unit>)

    /**
     * Called when livechat widget connection is resumed.
     */
    fun onConnectionResumed(result: LivechatWidgetResult<Unit>)

    /**
     * Called when any message payload is sent.
     */
    fun onSent(result: LivechatWidgetResult<LivechatWidgetMessage?>)

    /**
     * Called when contextual data is sent.
     */
    fun onContextualDataSent(result: LivechatWidgetResult<String?>)

    /**
     * Called when livechat widget threads were requested.
     */
    fun onThreadsReceived(result: LivechatWidgetResult<LivechatWidgetThreads>)

    /**
     * Called when livechat widget active thread was requested.
     * Success result can contains null if there is no existing thread for current user session or current widget destination is not [LivechatWidgetView.THREAD].
     */
    fun onActiveThreadReceived(result: LivechatWidgetResult<LivechatWidgetThread?>)

    /**
     * Called when livechat widget thread was created.
     */
    fun onThreadCreated(result: LivechatWidgetResult<LivechatWidgetMessage?>)

    /**
     * Called when livechat widget thread is shown.
     */
    fun onThreadShown(result: LivechatWidgetResult<LivechatWidgetThread>)

    /**
     * Called when livechat widget thread list is shown.
     */
    fun onThreadListShown(result: LivechatWidgetResult<Unit>)

    /**
     * Called when livechat widget language is changed.
     */
    fun onLanguageChanged(result: LivechatWidgetResult<String?>)

    /**
     * Called when livechat widget theme is changed.
     */
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    fun onThemeChanged(result: LivechatWidgetResult<String?>)

    /**
     * Called when the livechat widget UI mode is changed.
     */
    fun onUiModeChanged(result: LivechatWidgetResult<String?>)

    //Widget events
    /**
     * Called when livechat widget controls visibility changes.
     * It says when you can show or hide input field.
     */
    fun onControlsVisibilityChanged(visible: Boolean)

    /**
     * Called when livechat widget attachment preview is interacted.
     */
    fun onAttachmentPreviewOpened(url: String?, type: String?, caption: String?)

    /**
     * Called when livechat widget view changes.
     */
    fun onWidgetViewChanged(view: LivechatWidgetView)

    /**
     * Called when raw message is received from livechat widget.
     */
    fun onRawMessageReceived(message: String?)

    /**
     * Called when a URL inside the livechat widget was interacted.
     *
     * Use this to intercept URL interactions at the raw widget level.
     *
     * Return `true` if you handled URL interaction.
     * Return `false` to let the SDK handle it: `http`/`https` URLs are opened via
     * [android.content.Intent.ACTION_VIEW]; other schemes are discarded.
     *
     * @param url the URL being interacted with
     * @return `true` if the URL was handled, `false` otherwise
     */
    fun onWidgetUrlInteracted(url: String?): Boolean

}

/**
 * Default implementation of [LivechatWidgetEventsListener] with empty methods.
 * It allows you to override only necessary methods.
 */
open class DefaultLivechatWidgetEventsListener : LivechatWidgetEventsListener {
    override fun onPageStarted(url: String?) {}
    override fun onPageFinished(url: String?) {}
    override fun onLoadingFinished(result: LivechatWidgetResult<Boolean>) {}
    override fun onControlsVisibilityChanged(visible: Boolean) {}
    override fun onAttachmentPreviewOpened(url: String?, type: String?, caption: String?) {}
    override fun onWidgetViewChanged(view: LivechatWidgetView) {}
    override fun onRawMessageReceived(message: String?) {}
    override fun onWidgetUrlInteracted(url: String?): Boolean = false
    override fun onThreadsReceived(result: LivechatWidgetResult<LivechatWidgetThreads>) {}
    override fun onActiveThreadReceived(result: LivechatWidgetResult<LivechatWidgetThread?>) {}
    override fun onThreadCreated(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onThreadShown(result: LivechatWidgetResult<LivechatWidgetThread>) {}
    override fun onConnectionPaused(result: LivechatWidgetResult<Unit>) {}
    override fun onConnectionResumed(result: LivechatWidgetResult<Unit>) {}
    override fun onSent(result: LivechatWidgetResult<LivechatWidgetMessage?>) {}
    override fun onContextualDataSent(result: LivechatWidgetResult<String?>) {}
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    override fun onThemeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onUiModeChanged(result: LivechatWidgetResult<String?>) {}
    override fun onLanguageChanged(result: LivechatWidgetResult<String?>) {}
    override fun onThreadListShown(result: LivechatWidgetResult<Unit>) {}
}

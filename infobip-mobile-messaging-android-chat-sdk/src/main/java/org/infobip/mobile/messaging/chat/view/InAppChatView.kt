/*
 * InAppChatView.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.view

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retry
import org.infobip.mobile.messaging.BroadcastParameter
import org.infobip.mobile.messaging.Event
import org.infobip.mobile.messaging.MessageHandlerModule
import org.infobip.mobile.messaging.MobileMessagingCore
import org.infobip.mobile.messaging.api.chat.WidgetAttachmentConfig
import org.infobip.mobile.messaging.api.chat.WidgetInfo
import org.infobip.mobile.messaging.api.support.http.client.DefaultApiClient
import org.infobip.mobile.messaging.chat.InAppChat
import org.infobip.mobile.messaging.chat.R
import org.infobip.mobile.messaging.chat.core.InAppChatBroadcaster
import org.infobip.mobile.messaging.chat.core.InAppChatBroadcasterImpl
import org.infobip.mobile.messaging.chat.core.InAppChatEvent
import org.infobip.mobile.messaging.chat.core.InAppChatException
import org.infobip.mobile.messaging.chat.core.MultithreadStrategy
import org.infobip.mobile.messaging.chat.core.SessionStorage
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetApi
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetApiImpl
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetEventsListener
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetLanguage
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetMessage
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetResult
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetThread
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetThreads
import org.infobip.mobile.messaging.chat.core.widget.LivechatWidgetView
import org.infobip.mobile.messaging.chat.databinding.IbViewChatBinding
import org.infobip.mobile.messaging.chat.mobileapi.LivechatRegistrationChecker
import org.infobip.mobile.messaging.chat.models.ContextualData
import org.infobip.mobile.messaging.chat.models.MessagePayload
import org.infobip.mobile.messaging.chat.properties.MobileMessagingChatProperty
import org.infobip.mobile.messaging.chat.properties.PropertyHelper
import org.infobip.mobile.messaging.chat.utils.LocalizationUtils
import org.infobip.mobile.messaging.chat.utils.NetworkState
import org.infobip.mobile.messaging.chat.utils.WebViewDataDirectoryHelper
import org.infobip.mobile.messaging.chat.utils.hide
import org.infobip.mobile.messaging.chat.utils.networkStateFlow
import org.infobip.mobile.messaging.chat.utils.setProgressTint
import org.infobip.mobile.messaging.chat.utils.show
import org.infobip.mobile.messaging.chat.utils.toColorStateList
import org.infobip.mobile.messaging.chat.view.styles.InAppChatStyle
import org.infobip.mobile.messaging.chat.view.styles.InAppChatUiMode
import org.infobip.mobile.messaging.chat.view.styles.LEGACY_DESIGN_DEPRECATION_MESSAGE
import org.infobip.mobile.messaging.chat.view.styles.factory.StyleFactory
import org.infobip.mobile.messaging.logging.MobileMessagingLogger
import org.infobip.mobile.messaging.mobileapi.InternalSdkError
import org.infobip.mobile.messaging.mobileapi.MobileMessagingError
import org.infobip.mobile.messaging.util.SystemInformation

class InAppChatView @JvmOverloads constructor(
    context: Context,
    private val attributes: AttributeSet? = null,
    defStyle: Int = 0,
    defStyleRes: Int = 0,
) : ConstraintLayout(context, attributes, defStyle, defStyleRes) {

    /**
     * [InAppChatView] events listener propagates chat related events
     */
    interface EventsListener : InAppChatEventsListener {
        /**
         * Attachment from chat has been interacted.
         */
        fun onChatAttachmentPreviewOpened(url: String?, type: String?, caption: String?)
    }

    /**
     * [InAppChatView] errors handler allows you to define custom way to process [InAppChatView] errors.
     * You can use [DefaultInAppChatErrorsHandler] to override only necessary methods.
     */
    interface ErrorsHandler : InAppChatErrorsHandler

    companion object {
        private const val CHAT_SERVICE_ERROR = "12"
        private const val CHAT_WIDGET_NOT_FOUND = "24"
        private const val TAG = "InAppChatView"
    }

    private val propertyHelper = PropertyHelper(context)
    private val inAppChat = InAppChat.getInstance(context)
    private val connectivityManager: ConnectivityManager by lazy { context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    private val binding = inflateWithProcessLockHandling()
    private var style = StyleFactory.create(context, _uiMode,attributes, prepareWidgetInfo()).chatStyle()
    private val mmCore: MobileMessagingCore by lazy { MobileMessagingCore.getInstance(context) }
    private val lcRegIdChecker by lazy { LivechatRegistrationChecker(context) }
    private var inAppChatBroadcaster: InAppChatBroadcaster = InAppChatBroadcasterImpl(context)
    private val localizationUtils = LocalizationUtils.getInstance(context)
    private var widgetInfo: WidgetInfo? = null
    private var lastControlsVisibility: Boolean? = null
    private var lifecycle: Lifecycle? = null
    private val pushRegistrationId
        get() = mmCore.pushRegistrationId
    private val coroutineScope: CoroutineScope
        get() = findViewTreeLifecycleOwner()?.lifecycleScope ?: SessionStorage.scope //when View is attached to the window, it has a lifecycle owner otherwise use session scope
    private val livechatWidgetApi: LivechatWidgetApi by lazy {
        LivechatWidgetApiImpl(
            LivechatWidgetApi.INSTANCE_ID_IN_APP_CHAT_VIEW,
            binding.ibLcWebView,
            mmCore,
            inAppChat,
            propertyHelper,
            coroutineScope
        ).apply { eventsListener = livechatWidgetEventsListener }
    }
    private val isWidgetLoaded: Boolean
        get() = livechatWidgetApi.isWidgetLoaded
    private val isWidgetLoadingInProgress: Boolean
        get() = binding.ibLcSpinner.isVisible
    private var errorSnackbar: Snackbar? = null
    private val _uiMode: InAppChatUiMode
        get() = getUiMode()

    /**
     * [InAppChatView] event listener allows you to listen to livechat widget events.
     * You can use [DefaultInAppChatViewEventsListener] to override only necessary methods.
     */
    var eventsListener: EventsListener? = null

    /**
     * Returns true if chat is synchronized and multithread feature is enabled, otherwise returns false.
     */
    val isMultiThread: Boolean
        get() = widgetInfo?.isMultiThread ?: false

    val defaultErrorsHandler: ErrorsHandler = object : ErrorsHandler {

        private fun getLocalisedMessage(exception: InAppChatException): String {
            val reason = getErrorReason(exception)
            return localizationUtils.getString(R.string.ib_chat_error) + ": " + reason
        }

        override fun handleError(exception: InAppChatException): Boolean {
            if (exception is InAppChatException.NoInternetConnection) {
                InAppChatSnackbar.showConnectionError(
                    view = binding.root,
                    style = style,
                    onSnackbarShown = { errorSnackbar = it },
                    onSnackbarDismissed = { errorSnackbar = null }
                )
            } else {
                InAppChatSnackbar.showChatError(
                    view = binding.root,
                    message = getLocalisedMessage(exception),
                    style = style,
                    onSnackbarShown = { errorSnackbar = it },
                    onSnackbarDismissed = { errorSnackbar = null }
                )
            }
            return true
        }

    }

    /**
     * Allows you to set custom [InAppChatView.ErrorsHandler] handler to process chat errors on your own.
     */
    var errorsHandler: ErrorsHandler = defaultErrorsHandler

    /**
     * Timeout duration for loading chat in milliseconds.
     *
     * This value must be set **before** calling [init].
     *
     * - **Minimum allowed:** 5,000 ms (5 seconds)
     * - **Maximum allowed:** 300,000 ms (5 minutes)
     * - **Default value:** 10,000 ms (10 seconds)
     *
     * @throws InAppChatException.LivechatWidgetInvalidLoadingTimeoutValue if the value is set outside the allowed range.
     */
    @set:Throws(InAppChatException.LivechatWidgetInvalidLoadingTimeoutValue::class)
    var loadingTimeoutMillis: Long by livechatWidgetApi::loadingTimeoutMillis

    init {
        applyStyle(style, _uiMode)
    }

    //region Public
    /**
     * Initialize [InAppChatView] with enclosing android component [Lifecycle].
     *
     * Loads chat and establish connection to be able to receive real time updates - new messages.
     * Chat connection is established and stopped based on provided [Lifecycle].
     * Chat connection is active only when [Lifecycle.State] is at least [Lifecycle.State.STARTED].
     *
     * @param lifecycle lifecycle of android Activity or Fragment
     */
    fun init(lifecycle: Lifecycle) {
        this.lifecycle = lifecycle
        localizationUtils.setLanguage(inAppChat.language.locale)
        updateWidgetInfo()
        inAppChat.activate()
        lifecycle.addObserver(lifecycleObserver)
        observerNetworkConnection(lifecycle)
        binding.ibLcErrorView.setAction { loadWidget() }
        loadWidget()
    }

    /**
     * Pauses chat connection.
     *
     * It is not needed to use it in most cases as chat connection is established and paused based on [Lifecycle] provided in [init].
     * Chat connection is paused when [Lifecycle.State] is below [Lifecycle.State.STARTED].
     *
     * By chat connection you can control push notifications.
     * Push notifications are active only when chat connection is not active.
     *
     * Can be used to enable chat's push notifications when [InAppChatView] is not visible.
     * Use [resumeChatConnection] to reestablish chat connection.
     *
     * To detect if chat connection is paused use [EventsListener.onChatConnectionPaused] event from [EventsListener].
     */
    fun pauseChatConnection() {
        livechatWidgetApi.pauseConnection()
    }

    /**
     * Use it to resume chat connection when you previously called [pauseChatConnection].
     *
     * It is not needed to use it in most cases as chat connection is established and stopped based on [Lifecycle] provided in [init].
     * Chat connection is active only when [Lifecycle.State] is at least [Lifecycle.State.STARTED].
     *
     * By chat connection you can control push notifications.
     * Push notifications are suppressed while the chat connection is active.
     *
     * To detect if chat connection was resumed use [EventsListener.onChatConnectionResumed] event from [EventsListener].
     */
    fun resumeChatConnection() {
        if (widgetInfo == null)
            updateWidgetInfo()
        livechatWidgetApi.resumeConnection()
    }

    /**
     * Sends a message defined by the given [payload] to the specified [threadId], if provided.
     * Otherwise, the message will be sent to the currently active thread.
     *
     * You can observe the result via the [InAppChatView.EventsListener.onChatSent] event.
     *
     * @param payload The message payload to sent.
     * @param threadId The ID of the existing thread to send the message to. If `null`, the active thread will be used.
     */
    @JvmOverloads
    fun send(payload: MessagePayload, threadId: String? = null) {
        livechatWidgetApi.send(payload, threadId)
    }

    /**
     * Set contextual data of the livechat widget.
     *
     * If the function is called when the chat is loaded,
     * data will be sent immediately, otherwise they will be sent to the chat once it is loaded.
     *
     * Every function invocation will overwrite the previous contextual data.
     *
     * @param data contextual data in the form of JSON string
     * @param flag multithread strategy [MultithreadStrategy]
     * @see [InAppChatView.EventsListener.onChatLoadingFinished] to detect if chat is loaded
     */
    fun sendContextualData(data: String, flag: MultithreadStrategy) {
        if (isWidgetLoaded) {
            livechatWidgetApi.sendContextualData(data, flag)
        } else {
            SessionStorage.contextualData = ContextualData(data, flag)
            MobileMessagingLogger.d(TAG, "Contextual data is stored, will be sent once chat is loaded.")
        }
    }

    /**
     * Creates a new thread with an initial message defined by the given [payload].
     *
     * You can observe the result via the [InAppChatView.EventsListener.onChatThreadCreated] event.
     *
     * @param payload The message payload used to start the new thread.
     */
    fun createThread(payload: MessagePayload) {
        livechatWidgetApi.createThread(payload)
    }

    /**
     * Requests current threads from livechat widget.
     *
     * You can observe result by [InAppChatView.EventsListener.onChatThreadsReceived] event.
     */
    fun getThreads() {
        livechatWidgetApi.getThreads()
    }

    /**
     * Requests shown thread - active from livechat widget.
     *
     * You can observe result by [InAppChatView.EventsListener.onChatActiveThreadReceived] event.
     */
    fun getActiveThread() {
        livechatWidgetApi.getActiveThread()
    }

    /**
     * Navigates livechat widget to thread specified by provided [threadId].
     *
     * You can observe result by [InAppChatView.EventsListener.onChatThreadShown] event.
     *
     * @param threadId thread to be shown
     */
    fun showThread(threadId: String) {
        livechatWidgetApi.showThread(threadId)
    }

    /**
     * Navigates livechat widget from [LivechatWidgetView.THREAD] back to [LivechatWidgetView.THREAD_LIST] destination in multithread widget. It does nothing if widget is not multithread.
     */
    fun showThreadList() {
        livechatWidgetApi.showThreadList()
    }

    /**
     * Set an in-app chat's language
     * @param language language is used by livechat widget and in-app chat native parts
     */
    fun setLanguage(language: LivechatWidgetLanguage) {
        MobileMessagingLogger.d(TAG, "setLanguage($language)")
        propertyHelper.saveString(MobileMessagingChatProperty.IN_APP_CHAT_LANGUAGE, language.widgetCode)
        if (isWidgetLoaded) {
            livechatWidgetApi.setLanguage(language)
        }
        localizationUtils.setLanguage(language.locale)
        updateWidgetInfo()
    }

    /**
     * Returns current in-app chat language
     *
     * @return current in-app chat language or default [LivechatWidgetLanguage.ENGLISH]
     */
    fun getLanguage(): LivechatWidgetLanguage {
        return inAppChat.language
    }

    /**
     * Sets a livechat widget's theme.
     *
     * You can define widget themes in <a href="https://portal.infobip.com/apps/livechat/widgets">Live chat widget setup page</a> in Infobip Portal, section `Advanced customization`.
     * Please check widget <a href="https://www.infobip.com/docs/live-chat/widget-customization">documentation</a> for more details.
     *
     * Function allows to change widget theme while chat is shown - in runtime.
     * If you set widget theme before chat is initialized by [InAppChatView.init] the theme will be used once chat is loaded.
     *
     * @param widgetThemeName unique theme name, empty or blank value is ignored
     */
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    fun setWidgetTheme(widgetThemeName: String) {
        inAppChat.widgetTheme = widgetThemeName
        if (widgetThemeName.isNotBlank() && isWidgetLoaded) {
            livechatWidgetApi.setTheme(widgetThemeName)
        }
    }

    /**
     * Get current livechat widget theme.
     *
     * @return applied theme name of livechat widget
     */
    @Deprecated(message = LEGACY_DESIGN_DEPRECATION_MESSAGE)
    fun getWidgetTheme(): String? {
        return inAppChat.widgetTheme
    }

    /**
     * Sets the in app chat's UI mode.
     *
     * Function allows to change widget UI mode while chat is shown - in runtime.
     * If you set widget UI mode before chat is initialized by [InAppChatView.init] the UI mode will be used once chat is loaded.
     *
     * @param mode UI mode to be applied to the livechat widget
     */
    fun setUiMode(mode: InAppChatUiMode) {
        inAppChat.uiMode = mode
        if (isWidgetLoaded) {
            livechatWidgetApi.setUiMode(mode)
        }
        widgetInfo?.let { updateStyle(it, mode) }
    }

    /**
     * Gets the current in app chat UI mode.
     *
     * @return applied livechat widget UI mode
     */
    fun getUiMode(): InAppChatUiMode {
        return inAppChat.uiMode
    }

    override fun setForceDarkAllowed(allow: Boolean) {
        super.setForceDarkAllowed(allow)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            binding.ibLcWebView.isForceDarkAllowed = allow
        }
    }
    //endregion

    //region Internal
    /**
     * Prepares the widget to start a new conversation by setting its destination to [LivechatWidgetView.THREAD].
     *
     * Note: This does not create the actual thread until the initial message is sent by the user.
     * Internal method to be used by [InAppChat] only.
     * @param resultListener Optional listener to receive the result of the operation.
     */
    internal fun openNewThread(resultListener: ((LivechatWidgetResult<Unit>) -> Unit)? = null) {
        (livechatWidgetApi as? LivechatWidgetApiImpl)?.openNewThread(resultListener)
    }
    //endregion

    //region Lifecycle
    private val lifecycleObserver = object : DefaultLifecycleObserver {

        override fun onCreate(owner: LifecycleOwner) {
            if (livechatWidgetApi.eventsListener == null) {
                livechatWidgetApi.eventsListener = livechatWidgetEventsListener
            }
        }

        override fun onStart(owner: LifecycleOwner) {
            //do not call widget API when chat is not loaded yet - initial loading
            if (isWidgetLoaded)
                resumeChatConnection()
        }

        override fun onResume(owner: LifecycleOwner) {
            binding.ibLcWebView.onResume()
            registerReceivers()
            updateErrors()
            syncInAppChatConfigIfNeeded()
        }

        override fun onPause(owner: LifecycleOwner) {
            binding.ibLcWebView.onPause()
            unregisterReceivers()
        }

        override fun onStop(owner: LifecycleOwner) {
            pauseChatConnection()
        }

        override fun onDestroy(owner: LifecycleOwner) {
            (livechatWidgetApi as? LivechatWidgetApiImpl)?.release()
            binding.ibLcWebView.destroy()
            lifecycle?.removeObserver(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lifecycle?.addObserver(lifecycleObserver)
    }
    //endregion

    //region LivechatWidgetEventsListener
    private val livechatWidgetEventsListener: LivechatWidgetEventsListener = object : LivechatWidgetEventsListener {

        override fun onPageStarted(url: String?) {}

        override fun onPageFinished(url: String?) {}

        override fun onLoadingFinished(result: LivechatWidgetResult<Boolean>) {
            val mappedResult: LivechatWidgetResult<Unit> = when (result) {
                is LivechatWidgetResult.Error -> result
                is LivechatWidgetResult.Success -> {
                    if (result.payload) {
                        LivechatWidgetResult.Success(Unit)
                    } else {
                        LivechatWidgetResult.Error(InAppChatException.ChatResetExecuted())
                    }
                }
            }

            binding.ibLcSpinner.hide()
            binding.ibLcErrorView.show(!mappedResult.isSuccess)
            binding.ibLcWebView.show(mappedResult.isSuccess)
            when (mappedResult) {
                is LivechatWidgetResult.Error -> binding.ibLcErrorView.setReason(getErrorReason(mappedResult.throwable))

                is LivechatWidgetResult.Success -> {
                    hideSnackbar()
                    inAppChat.resetMessageCounter()
                    SessionStorage.contextualData?.let {
                        sendContextualData(it.data, it.allMultiThreadStrategy)
                    }
                }
            }

            eventsListener?.onChatLoadingFinished(mappedResult)
            lcRegIdChecker.sync()
            if (eventsListener == null && mappedResult.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not load:", mappedResult.errorOrNull())
            }
        }

        override fun onConnectionPaused(result: LivechatWidgetResult<Unit>) {
            eventsListener?.onChatConnectionPaused(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not pause connection:", result.errorOrNull())
            }
        }

        override fun onConnectionResumed(result: LivechatWidgetResult<Unit>) {
            eventsListener?.onChatConnectionResumed(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not resume connection:", result.errorOrNull())
            }
        }

        override fun onSent(result: LivechatWidgetResult<LivechatWidgetMessage?>) {
            eventsListener?.onChatSent(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not send:", result.errorOrNull())
            }
        }

        override fun onContextualDataSent(result: LivechatWidgetResult<String?>) {
            eventsListener?.onChatContextualDataSent(result)
            if (result.isSuccess) {
                SessionStorage.contextualData = null
            }
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not send contextual data:", result.errorOrNull())
            }
        }

        override fun onThreadListShown(result: LivechatWidgetResult<Unit>) {
            eventsListener?.onChatThreadListShown(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not show thread list:", result.errorOrNull())
            }
        }

        override fun onLanguageChanged(result: LivechatWidgetResult<String?>) {
            eventsListener?.onChatLanguageChanged(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not set language:", result.errorOrNull())
            }
        }

        override fun onThemeChanged(result: LivechatWidgetResult<String?>) {
            eventsListener?.onChatWidgetThemeChanged(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not set widget theme:", result.errorOrNull())
            }
        }

        override fun onUiModeChanged(result: LivechatWidgetResult<String?>) {
            eventsListener?.onChatUiModeChanged(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not set UI mode:", result.errorOrNull())
            }
        }

        override fun onControlsVisibilityChanged(visible: Boolean) {
            if (lastControlsVisibility != isVisible) {
                eventsListener?.onChatControlsVisibilityChanged(isVisible)
            }
            lastControlsVisibility = isVisible
        }

        override fun onAttachmentPreviewOpened(url: String?, type: String?, caption: String?) {
            eventsListener?.onChatAttachmentPreviewOpened(url, type, caption)
        }

        override fun onWidgetViewChanged(view: LivechatWidgetView) {
            eventsListener?.onChatViewChanged(view)
            inAppChatBroadcaster.chatViewChanged(view)
        }

        override fun onRawMessageReceived(message: String?) {
            if (message?.isNotBlank() == true)
                eventsListener?.onChatRawMessageReceived(message)
        }

        override fun onWidgetUrlInteracted(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            return eventsListener?.onChatUrlInteracted(url) ?: false
        }

        override fun onThreadsReceived(result: LivechatWidgetResult<LivechatWidgetThreads>) {
            eventsListener?.onChatThreadsReceived(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not obtain threads:", result.errorOrNull())
            }
        }

        override fun onActiveThreadReceived(result: LivechatWidgetResult<LivechatWidgetThread?>) {
            eventsListener?.onChatActiveThreadReceived(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not obtain active thread:", result.errorOrNull())
            }
        }

        override fun onThreadCreated(result: LivechatWidgetResult<LivechatWidgetMessage?>) {
            eventsListener?.onChatThreadCreated(result)
        }

        override fun onThreadShown(result: LivechatWidgetResult<LivechatWidgetThread>) {
            eventsListener?.onChatThreadShown(result)
            if (eventsListener == null && result.isError) {
                MobileMessagingLogger.e(TAG, "Chat could not show thread:", result.errorOrNull())
            }
        }

    }
    //endregion

    //region Error handling
    //region BroadcastReceiver
    private var receiversRegistered = false
    private val broadcastEventsReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            if (action == InAppChatEvent.CHAT_CONFIGURATION_SYNCED.key) {
                onWidgetSynced()
            } else if (action == Event.API_COMMUNICATION_ERROR.key && intent.hasExtra(BroadcastParameter.EXTRA_EXCEPTION)) {
                val mobileMessagingError: MobileMessagingError? = intent.getSerializableExtra(BroadcastParameter.EXTRA_EXCEPTION) as? MobileMessagingError
                val errorCode = mobileMessagingError?.code
                when {
                    errorCode == CHAT_SERVICE_ERROR -> handleError(InAppChatException.ChatServiceError())
                    errorCode == CHAT_WIDGET_NOT_FOUND -> handleError(InAppChatException.LivechatWidgetNotFound())
                    mobileMessagingError != null -> MobileMessagingLogger.e("Unhandled MobileMessagingError: $mobileMessagingError")
                }
            }
        }
    }

    @SuppressLint("WrongConstant")
    private fun registerReceivers() {
        if (!receiversRegistered) {
            val intentFilter = IntentFilter()
            intentFilter.addAction(InAppChatEvent.CHAT_CONFIGURATION_SYNCED.key)
            intentFilter.addAction(Event.API_COMMUNICATION_ERROR.key)
            if (SystemInformation.isUpsideDownCakeOrAbove()) {
                ContextCompat.registerReceiver(context, broadcastEventsReceiver, intentFilter, ContextCompat.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(broadcastEventsReceiver, intentFilter)
            }
            receiversRegistered = true
        }
    }

    private fun unregisterReceivers() {
        if (receiversRegistered) {
            context.unregisterReceiver(broadcastEventsReceiver)
            receiversRegistered = false
        }
    }
    //endregion

    private fun observerNetworkConnection(lifecycle: Lifecycle) {
        connectivityManager.networkStateFlow(lifecycle.coroutineScope)
            .flowWithLifecycle(lifecycle)
            .onEach { networkState ->
                when (networkState) {
                    NetworkState.AVAILABLE -> onInternetConnectionRestored()
                    NetworkState.UNAVAILABLE -> onInternetConnectionLost()
                }
            }
            .retry(3)
            .catch { MobileMessagingLogger.e(TAG, "Failed to observe network state changes.", it) }
            .launchIn(lifecycle.coroutineScope)
    }

    private fun updateErrors() {
        val configSyncResult = SessionStorage.lcWidgetConfigSyncResult
        if (configSyncResult != null && !configSyncResult.isSuccess) {
            val error = configSyncResult.error
            val isInternetConnectionError = DefaultApiClient.ErrorCode.API_IO_ERROR.value == error.code && error.type == MobileMessagingError.Type.SERVER_ERROR
            val isPushRegIdMissing = pushRegistrationId == null
            val isRegistrationPendingError = InternalSdkError.NO_VALID_REGISTRATION.error.code == error.code && mmCore.isRegistrationIdReported

            /**
             * 1. connection error handled separately by broadcast receiver
             * 2. sync is triggered again after registration, do not show error
             * 3. ignore any error immediately after initial app installation when pushRegId is not present yet
             */
            if (isInternetConnectionError || isPushRegIdMissing || isRegistrationPendingError)
                return

            handleError(InAppChatException.MobileMessagingError(error))
        }
    }

    private fun handleError(exception: InAppChatException) {
        if (!errorsHandler.handleError(exception))
            defaultErrorsHandler.handleError(exception)
    }

    private fun getErrorReason(throwable: Throwable): String {
        val code = (throwable as? InAppChatException)?.code
        val message: String? = throwable.message
        return when {
            code != null -> localizationUtils.getString(R.string.ib_chat_error_code, code)
            message?.isNotBlank() == true -> message
            else -> throwable.toString()
        }
    }

    private fun onInternetConnectionLost() {
        handleError(InAppChatException.NoInternetConnection())
    }

    private fun onInternetConnectionRestored() {
        hideSnackbar()
        if (!isWidgetLoaded && !isWidgetLoadingInProgress) {
            loadWidget()
        }
    }
    //endregion

    //region Helpers
    private fun inflateWithProcessLockHandling(): IbViewChatBinding {
        return try {
            IbViewChatBinding.inflate(LayoutInflater.from(context), this)
        } catch (e: RuntimeException) {
            val msg = e.message
            if (msg != null && msg.contains("Using WebView from more than one process")) {
                MobileMessagingLogger.w(TAG, "WebView multi-process lock during inflation, attempting cleanup...", e)
                removeAllViews()
                val cleaned = WebViewDataDirectoryHelper.cleanupStaleDataDirectory(context)
                if (cleaned) {
                    MobileMessagingLogger.d(TAG, "Retrying inflation after data directory cleanup...")
                    IbViewChatBinding.inflate(LayoutInflater.from(context), this)
                } else {
                    throw e
                }
            } else {
                throw e
            }
        }
    }

    private fun hideSnackbar() {
        // the dismiss() fade out animation causes blinking, this alternative looks fine
        errorSnackbar?.view?.visibility = android.view.View.GONE
        errorSnackbar = null
    }

    private fun loadWidget() {
        with(binding) {
            hideSnackbar()
            ibLcSpinner.show()
            ibLcWebView.hide()
            ibLcErrorView.hide()
            livechatWidgetApi.loadWidget(widgetId = widgetInfo?.id)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyStyle(style: InAppChatStyle, uiMode: InAppChatUiMode) = with(binding) {
        root.setBackgroundColor(style.backgroundColor)
        ibLcWebView.setBackgroundColor(style.backgroundColor)
        ibLcSpinner.setProgressTint(style.progressBarColor.toColorStateList())
        ibLcErrorView.applyStyle(style, widgetInfo, uiMode)
    }

    private fun updateStyle(widgetInfo: WidgetInfo, uiMode: InAppChatUiMode) {
        style = StyleFactory.create(context, uiMode,attributes, widgetInfo).chatStyle()
        applyStyle(style, uiMode)
    }

    private fun updateWidgetInfo() {
        MobileMessagingLogger.d(TAG, "Update widget info")
        widgetInfo = prepareWidgetInfo()
        widgetInfo?.let {
            updateStyle(it, _uiMode)
            eventsListener?.onChatWidgetInfoUpdated(it)
        }
    }

    private fun onWidgetSynced() {
        if (widgetInfo == null || !isWidgetLoaded) {
            MobileMessagingLogger.d(TAG, "Widget synced")
            updateWidgetInfo()
            loadWidget()
        }
    }

    private fun syncInAppChatConfigIfNeeded() {
        if (pushRegistrationId != null && widgetInfo == null) {
            (inAppChat as? MessageHandlerModule)?.performSyncActions()
        }
    }

    private fun prepareWidgetInfo(): WidgetInfo? {
        val widgetId = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ID)
        return widgetId?.let {
            val widgetTitle = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_TITLE)
            val widgetPrimaryColor = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_PRIMARY_COLOR)
            val widgetLightPrimaryColor = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_LIGHT_PRIMARY_COLOR)
            val widgetDarkPrimaryColor = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_DARK_PRIMARY_COLOR)
            val widgetDefaultUiMode = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_DEFAULT_UI_MODE)
            val widgetBackgroundColor = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_BACKGROUND_COLOR)
            val widgetPrimaryTextColor = propertyHelper.findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_PRIMARY_TEXT_COLOR)
            val widgetMultiThread = propertyHelper.findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_MULTITHREAD)
            val widgetMultichannelConversation = propertyHelper.findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_MULTICHANNEL_CONVERSATION)
            val callsEnabled = propertyHelper.findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_CALLS_ENABLED)
            val useNewDesign = propertyHelper.findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_NEW_DESIGN_ENABLED)
            val themeNames: Set<String>? = propertyHelper.findStringSet(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_THEMES)
            val attachmentMaxSize = propertyHelper.findLong(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ATTACHMENT_MAX_SIZE)
            val attachmentIsEnabled = propertyHelper.findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ATTACHMENT_ENABLED)
            val attachmentAllowedExtensions = propertyHelper.findStringSet(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_ATTACHMENT_ALLOWED_EXTENSIONS)
            WidgetInfo(
                it,
                widgetTitle,
                widgetPrimaryColor,
                widgetLightPrimaryColor,
                widgetDarkPrimaryColor,
                widgetDefaultUiMode,
                widgetBackgroundColor,
                widgetPrimaryTextColor,
                widgetMultiThread,
                widgetMultichannelConversation,
                callsEnabled,
                useNewDesign,
                themeNames?.toList(),
                WidgetAttachmentConfig(
                    attachmentMaxSize,
                    attachmentIsEnabled,
                    attachmentAllowedExtensions
                )
            )
        }
    }
    //endregion
}

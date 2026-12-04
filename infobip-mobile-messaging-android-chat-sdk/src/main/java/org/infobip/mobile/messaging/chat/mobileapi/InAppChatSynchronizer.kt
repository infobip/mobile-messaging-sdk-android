/*
 * InAppChatSynchronizer.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.mobileapi

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.infobip.mobile.messaging.MobileMessaging
import org.infobip.mobile.messaging.api.chat.WidgetInfo
import org.infobip.mobile.messaging.chat.core.SessionStorage
import org.infobip.mobile.messaging.chat.core.widget.InstanceId
import org.infobip.mobile.messaging.chat.properties.MobileMessagingChatProperty
import org.infobip.mobile.messaging.chat.properties.PropertyHelper
import org.infobip.mobile.messaging.logging.MobileMessagingLogger
import org.infobip.mobile.messaging.mobileapi.MobileMessagingError
import org.infobip.mobile.messaging.mobileapi.Result
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.hours

/**
 * Synchronizes all in-app chat related data, such as widget configuration - [WidgetInfo] and livechat registration ID.
 */
internal class InAppChatSynchronizer(
    private val instanceId: InstanceId,
    private val sessionStorage: SessionStorage,
    private val propertyHelper: PropertyHelper,
    private val lcWidgetInfoSynchronizer: LivechatWidgetConfigSynchronizer,
    private val lcRegistrationChecker: LivechatRegistrationChecker,
) {
    companion object {
        private const val TAG = "InAppChatSynchronizer"
        private val widgetConfigRefreshIntervalMillis = 24.hours.inWholeMilliseconds
        private val isSyncInProgress: AtomicBoolean = AtomicBoolean(false)
    }

    constructor(context: Context, instanceId: InstanceId) : this(
        instanceId = instanceId,
        sessionStorage = SessionStorage,
        propertyHelper = PropertyHelper(context),
        lcWidgetInfoSynchronizer = LivechatWidgetConfigSynchronizer(context),
        lcRegistrationChecker = LivechatRegistrationChecker(context),
    )

    @JvmOverloads
    fun sync(
        pushRegistrationId: String?,
        delay: Long = 0L,
    ) {
        if (pushRegistrationId.isNullOrBlank()) {
            MobileMessagingLogger.d(
                LivechatWidgetConfigSynchronizer.TAG,
                "In-app chat sync from $instanceId skipped. Push registration ID is not available yet.",
            )
            return
        }
        if (!isSyncInProgress.compareAndSet(false, true)) {
            MobileMessagingLogger.d(TAG, "In-app chat sync from $instanceId skipped. Another sync is in progress.")
            return
        }
        if (!propertyHelper.findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_ACTIVATED)) {
            MobileMessagingLogger.d(TAG, "In-app chat sync from $instanceId skipped. In-app chat is not activated.")
            isSyncInProgress.set(false)
            return
        }
        val previousResult = synchronized(sessionStorage) {
            //Fill up empty value so we can differentiate when depersonalization or cleanup clears the value.
            if (sessionStorage.lcWidgetConfigSyncResult == null)
                sessionStorage.lcWidgetConfigSyncResult = Result<WidgetInfo, MobileMessagingError>(null, null)
            sessionStorage.lcWidgetConfigSyncResult
        }
        val cachedResult = previousResult as? CachedWidgetConfigResult
        val isCacheFresh = cachedResult != null && SystemClock.elapsedRealtime() < cachedResult.nextRefreshAtMillis
        if (!isCacheFresh) {
            MobileMessagingLogger.d(TAG, "In-app chat sync started from $instanceId")
            val syncAction = syncAction@{
                if (sessionStorage.lcWidgetConfigSyncResult !== previousResult) {
                    isSyncInProgress.set(false)
                    return@syncAction
                }
                cachedResult?.nextRefreshAtMillis = SystemClock.elapsedRealtime() + widgetConfigRefreshIntervalMillis
                lcWidgetInfoSynchronizer.getWidgetConfiguration(
                    object : MobileMessaging.ResultListener<WidgetInfo>() {
                        override fun onResult(result: Result<WidgetInfo, MobileMessagingError>?) {
                            val widgetInfo = result?.data
                            val updatedResult =
                                widgetInfo?.let {
                                    CachedWidgetConfigResult(it, SystemClock.elapsedRealtime() + widgetConfigRefreshIntervalMillis)
                                } ?: cachedResult ?: result
                            synchronized(sessionStorage) {
                                //It prevents a late network callback from repopulating the cache after depersonalization or SDK cleanup clears it.
                                if (sessionStorage.lcWidgetConfigSyncResult === previousResult) {
                                    sessionStorage.lcWidgetConfigSyncResult = updatedResult
                                }
                            }
                            lcRegistrationChecker.sync(
                                widgetId = widgetInfo?.id,
                                pushRegistrationId = pushRegistrationId,
                                callsEnabled = widgetInfo?.isCallsEnabled,
                            )
                            isSyncInProgress.set(false)
                        }
                    },
                )
            }

            if (delay > 0L) {
                Handler(Looper.getMainLooper()).postDelayed({
                    syncAction()
                }, delay)
            } else {
                syncAction()
            }
        } else {
            MobileMessagingLogger.d(TAG, "In-app chat sync from $instanceId skipped. In-app chat is already synced.")
            isSyncInProgress.set(false)
        }
    }

    private class CachedWidgetConfigResult(
        widgetInfo: WidgetInfo,
        var nextRefreshAtMillis: Long,
    ) : Result<WidgetInfo, MobileMessagingError>(widgetInfo)
}

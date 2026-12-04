/*
 * InAppChatSynchronizerTest.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.mobileapi

import android.os.SystemClock
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import org.infobip.mobile.messaging.MobileMessaging
import org.infobip.mobile.messaging.api.chat.WidgetInfo
import org.infobip.mobile.messaging.chat.core.SessionStorage
import org.infobip.mobile.messaging.chat.properties.MobileMessagingChatProperty
import org.infobip.mobile.messaging.chat.properties.PropertyHelper
import org.infobip.mobile.messaging.mobileapi.MobileMessagingError
import org.infobip.mobile.messaging.mobileapi.Result
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.hours

class InAppChatSynchronizerTest {
    private var elapsedTimeMillis = 1.hours.inWholeMilliseconds
    private var widgetConfigResult = Result<WidgetInfo, MobileMessagingError>(mockk<WidgetInfo>(relaxed = true))
    private val propertyHelper = mockk<PropertyHelper>()
    private val widgetConfigSynchronizer = mockk<LivechatWidgetConfigSynchronizer>()
    private val registrationChecker = mockk<LivechatRegistrationChecker>(relaxUnitFun = true)

    @Before
    fun setUp() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { elapsedTimeMillis }
        every { propertyHelper.findBoolean(MobileMessagingChatProperty.IN_APP_CHAT_ACTIVATED) } returns true
        every { widgetConfigSynchronizer.getWidgetConfiguration(any()) } answers {
            firstArg<MobileMessaging.ResultListener<WidgetInfo>>().onResult(widgetConfigResult)
        }
    }

    @After
    fun tearDown() {
        SessionStorage.lcWidgetConfigSyncResult = null
        unmockkStatic(SystemClock::class)
    }

    //region sync
    @Test
    fun `another synchronizer refreshes the configuration exactly 24 hours after it was stored`() {
        synchronizer("core").sync("push-registration-id")
        val receiverSynchronizer = synchronizer("registration-receiver")

        elapsedTimeMillis += 24.hours.inWholeMilliseconds - 1
        receiverSynchronizer.sync("push-registration-id")
        verify(exactly = 1) { widgetConfigSynchronizer.getWidgetConfiguration(any()) }

        elapsedTimeMillis += 1
        receiverSynchronizer.sync("push-registration-id")
        verify(exactly = 2) { widgetConfigSynchronizer.getWidgetConfiguration(any()) }
    }

    @Test
    fun `refreshing the widget configuration starts a new 24 hour window`() {
        val synchronizer = synchronizer("core")
        synchronizer.sync("push-registration-id")
        val refreshedResult = Result<WidgetInfo, MobileMessagingError>(mockk<WidgetInfo>(relaxed = true))
        widgetConfigResult = refreshedResult
        elapsedTimeMillis += 24.hours.inWholeMilliseconds
        synchronizer.sync("push-registration-id")

        assertSame(refreshedResult.data, SessionStorage.lcWidgetConfigSyncResult?.data)
        elapsedTimeMillis += 23.hours.inWholeMilliseconds
        synchronizer.sync("push-registration-id")
        verify(exactly = 2) { widgetConfigSynchronizer.getWidgetConfiguration(any()) }
    }

    @Test
    fun `failed refresh keeps the last good configuration and waits 24 hours from the attempt`() {
        val synchronizer = synchronizer("core")
        synchronizer.sync("push-registration-id")
        val initialResult = SessionStorage.lcWidgetConfigSyncResult
        assertSame(widgetConfigResult.data, initialResult?.data)

        val refreshListener = slot<MobileMessaging.ResultListener<WidgetInfo>>()
        every { widgetConfigSynchronizer.getWidgetConfiguration(capture(refreshListener)) } just Runs
        elapsedTimeMillis += 24.hours.inWholeMilliseconds
        synchronizer.sync("push-registration-id")
        assertSame(initialResult, SessionStorage.lcWidgetConfigSyncResult)

        elapsedTimeMillis += 1.hours.inWholeMilliseconds
        val failure = Result<WidgetInfo, MobileMessagingError>(MobileMessagingError("-4", "Network unavailable"))
        refreshListener.captured.onResult(failure)
        assertSame(initialResult, SessionStorage.lcWidgetConfigSyncResult)

        elapsedTimeMillis += 23.hours.inWholeMilliseconds - 1
        synchronizer.sync("push-registration-id")
        verify(exactly = 2) { widgetConfigSynchronizer.getWidgetConfiguration(any()) }

        elapsedTimeMillis += 1
        synchronizer.sync("push-registration-id")
        refreshListener.captured.onResult(failure)
        verify(exactly = 3) { widgetConfigSynchronizer.getWidgetConfiguration(any()) }
    }

    @Test
    fun `clearing session state during a refresh allows a fresh initial fetch`() {
        val synchronizer = synchronizer("core")
        synchronizer.sync("push-registration-id")

        val refreshListener = slot<MobileMessaging.ResultListener<WidgetInfo>>()
        every { widgetConfigSynchronizer.getWidgetConfiguration(capture(refreshListener)) } just Runs
        elapsedTimeMillis += 24.hours.inWholeMilliseconds
        synchronizer.sync("push-registration-id")

        SessionStorage.clean()
        refreshListener.captured.onResult(widgetConfigResult)

        assertNull(SessionStorage.lcWidgetConfigSyncResult)
        synchronizer.sync("push-registration-id")
        refreshListener.captured.onResult(widgetConfigResult)
        verify(exactly = 3) { widgetConfigSynchronizer.getWidgetConfiguration(any()) }
        assertSame(widgetConfigResult.data, SessionStorage.lcWidgetConfigSyncResult?.data)
    }

    @Test
    fun `initial failure is stored and the next sync can retry immediately`() {
        val synchronizer = synchronizer("core")
        widgetConfigResult = Result(MobileMessagingError("-4", "Network unavailable"))
        synchronizer.sync("push-registration-id")
        assertSame(widgetConfigResult, SessionStorage.lcWidgetConfigSyncResult)

        synchronizer.sync("push-registration-id")
        verify(exactly = 2) { widgetConfigSynchronizer.getWidgetConfiguration(any()) }
    }
    //endregion

    private fun synchronizer(instanceId: String) =
        InAppChatSynchronizer(instanceId, SessionStorage, propertyHelper, widgetConfigSynchronizer, registrationChecker)
}

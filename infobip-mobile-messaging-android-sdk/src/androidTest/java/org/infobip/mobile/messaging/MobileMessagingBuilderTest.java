/*
 * MobileMessagingBuilderTest.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import android.app.Application;
import android.content.Context;

import com.google.firebase.FirebaseOptions;

import org.infobip.mobile.messaging.api.appinstance.AppInstance;
import org.infobip.mobile.messaging.cloud.MobileMessagingCloudHandler;
import org.infobip.mobile.messaging.platform.Lazy;
import org.infobip.mobile.messaging.platform.Platform;
import org.infobip.mobile.messaging.tools.MobileMessagingTestCase;
import org.infobip.mobile.messaging.util.DomainHelper;
import org.infobip.mobile.messaging.util.PreferenceHelper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashSet;
import java.util.concurrent.atomic.AtomicReference;

public class MobileMessagingBuilderTest extends MobileMessagingTestCase {

    private Application application;
    private FirebaseOptions firebaseOptions;
    private Lazy<MobileMessagingCore, Context> originalMobileMessagingCore;
    private Lazy<MobileMessagingCloudHandler, Context> originalMobileMessagingCloudHandler;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        application = (Application) context.getApplicationContext();
        firebaseOptions = new FirebaseOptions.Builder().setProjectId("project_id").setApiKey("api_key").setApplicationId("application_id").build();
        // avoid forced token reset on init, it's not what is tested here
        PreferenceHelper.saveString(context, MobileMessagingProperty.REPORTED_PUSH_SERVICE_TYPE, Platform.usedPushServiceType.name());

        // build() replaces platform singletons, restore them afterwards so other tests are not affected
        originalMobileMessagingCore = Platform.mobileMessagingCore;
        originalMobileMessagingCloudHandler = Platform.mobileMessagingCloudHandler;
    }

    @Override
    @After
    public void tearDown() throws Exception {
        Platform.mobileMessagingCore = originalMobileMessagingCore;
        Platform.mobileMessagingCloudHandler = originalMobileMessagingCloudHandler;
        super.tearDown();
    }

    @Test
    public void test_app_managed_fcm_token_lifecycle_is_disabled_by_default() {
        MobileMessagingCore core = build(givenBuilder());

        assertFalse(core.isAppManagedFcmTokenLifecycle());
    }

    @Test
    public void test_app_managed_fcm_token_lifecycle_is_enabled_via_builder() {
        MobileMessagingCore core = build(givenBuilder().withAppManagedFcmTokenLifecycle(true));

        assertTrue(core.isAppManagedFcmTokenLifecycle());
        assertTrue(PreferenceHelper.findBoolean(context, MobileMessagingProperty.APP_MANAGED_FCM_TOKEN_LIFECYCLE));
    }

    @Test
    public void test_app_managed_fcm_token_lifecycle_is_disabled_when_omitted_on_subsequent_build() {
        build(givenBuilder().withAppManagedFcmTokenLifecycle(true));

        MobileMessagingCore core = build(givenBuilder());

        assertFalse(core.isAppManagedFcmTokenLifecycle());
    }

    @Test
    public void test_same_token_is_registered_after_app_code_change_with_app_managed_fcm_token_lifecycle() {
        given(mobileApiAppInstance.createInstance(any(AppInstance.class))).willReturn(new AppInstance("NewDeviceRegId"));
        String existingToken = mobileMessagingCore.getCloudToken();
        build(givenBuilder().withApplicationCode("NewApplicationCode").withAppManagedFcmTokenLifecycle(true));
        mobileMessagingCore = MobileMessagingTestable.create(context, broadcaster, mobileApiResourceProvider, firebaseAppProvider);

        // the token wasn't deleted, so Firebase provides the same one again
        mobileMessagingCore.setCloudToken(existingToken);
        mobileMessagingCore.syncInstallation();

        ArgumentCaptor<AppInstance> captor = ArgumentCaptor.forClass(AppInstance.class);
        verify(mobileApiAppInstance, timeout(1000)).createInstance(captor.capture());
        assertEquals(existingToken, captor.getValue().getPushServiceToken());
        verify(broadcaster, timeout(1000)).registrationCreated(existingToken, "NewDeviceRegId");
        assertEquals("NewDeviceRegId", mobileMessagingCore.getPushRegistrationId());
    }

    @Test
    public void test_full_featured_in_app_display_is_enabled_by_default() {
        MobileMessagingCore core = build(givenBuilder());

        assertTrue(core.isFullFeaturedInAppDisplayEnabled());
    }

    @Test
    public void test_full_featured_in_app_display_initial_policy_survives_runtime_changes() {
        MobileMessagingCore core = build(givenBuilder().withFullFeaturedInAppDisplayEnabled(false));
        assertFalse(core.isFullFeaturedInAppDisplayEnabled());

        getInstrumentation().runOnMainSync(() -> core.setFullFeaturedInAppDisplayEnabled(true));

        assertTrue(core.isFullFeaturedInAppDisplayEnabled());
        // Only the builder's initial policy is persisted, so a new process starts paused again.
        assertFalse(PreferenceHelper.findBoolean(context, MobileMessagingProperty.FULL_FEATURE_IN_APP_DISPLAY_ENABLED));
    }

    @Test
    public void test_full_featured_in_app_display_initial_policy_survives_cleanup() {
        MobileMessagingCore core = build(givenBuilder().withFullFeaturedInAppDisplayEnabled(false));

        core.cleanup();

        // A process started in background before the next build() must not fall back to "enabled".
        assertFalse(PreferenceHelper.findBoolean(context, MobileMessagingProperty.FULL_FEATURE_IN_APP_DISPLAY_ENABLED));
    }

    @Test
    public void test_full_featured_in_app_display_is_reset_to_initial_policy_on_subsequent_build() {
        MobileMessagingCore core = build(givenBuilder().withFullFeaturedInAppDisplayEnabled(false));
        getInstrumentation().runOnMainSync(() -> core.setFullFeaturedInAppDisplayEnabled(true));

        MobileMessagingCore rebuilt = build(givenBuilder().withFullFeaturedInAppDisplayEnabled(false));

        assertFalse(rebuilt.isFullFeaturedInAppDisplayEnabled());
        build(givenBuilder()); // Restore the default for other tests.
    }

    @Test
    public void test_trusted_domains_from_builder_are_applied_after_process_restart() {
        HashSet<String> trustedDomains = new HashSet<>();
        trustedDomains.add("example.com");
        build(givenBuilder().withTrustedDomains(trustedDomains));

        // core instance without in-memory trusted domains, as created when a push starts the app process before the SDK is initialized
        MobileMessagingTestable.create(context, broadcaster, mobileApiResourceProvider, firebaseAppProvider);

        DomainHelper domainHelper = new DomainHelper(context);
        assertFalse(domainHelper.isTrustedDomain("https://www.bla.com"));
        assertTrue(domainHelper.isTrustedDomain("https://some.example.com"));
    }

    @Test
    public void test_trusted_domains_are_removed_when_omitted_on_subsequent_build() {
        HashSet<String> trustedDomains = new HashSet<>();
        trustedDomains.add("example.com");
        build(givenBuilder().withTrustedDomains(trustedDomains));

        MobileMessagingCore core = build(givenBuilder());

        assertNull(core.getTrustedDomains());
        assertFalse(PreferenceHelper.contains(context, MobileMessagingProperty.TRUSTED_DOMAINS));
    }

    private MobileMessaging.Builder givenBuilder() {
        return new MobileMessaging.Builder(application)
                .withApplicationCode("TestApplicationCode")
                .withFirebaseOptions(firebaseOptions);
    }

    // SDK is initialized on the main thread in apps (Application.onCreate), build() relies on it
    private MobileMessagingCore build(MobileMessaging.Builder builder) {
        AtomicReference<MobileMessaging> mobileMessaging = new AtomicReference<>();
        getInstrumentation().runOnMainSync(() -> mobileMessaging.set(builder.build()));
        return (MobileMessagingCore) mobileMessaging.get();
    }
}

/*
 * AppManagedFcmTokenLifecycleTest.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.platform;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import com.google.firebase.FirebaseOptions;

import org.infobip.mobile.messaging.MobileMessaging;
import org.infobip.mobile.messaging.MobileMessagingCore;
import org.infobip.mobile.messaging.MobileMessagingProperty;
import org.infobip.mobile.messaging.MobileMessagingTestable;
import org.infobip.mobile.messaging.cloud.MobileMessageHandler;
import org.infobip.mobile.messaging.cloud.MobileMessagingCloudHandler;
import org.infobip.mobile.messaging.cloud.RegistrationTokenHandler;
import org.infobip.mobile.messaging.tools.MobileMessagingTestCase;
import org.infobip.mobile.messaging.util.PreferenceHelper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Verifies which FCM token actions are triggered by {@link MobileMessaging.Builder#build()} and {@link MobileMessaging#cleanup()}.
 */
public class AppManagedFcmTokenLifecycleTest extends MobileMessagingTestCase {

    private static final String SAME_APP_CODE = "TestApplicationCode";
    private static final String NEW_APP_CODE = "NewApplicationCode";

    private Application application;
    private RegistrationTokenHandler tokenHandler;
    private Lazy<MobileMessagingCore, Context> originalMobileMessagingCore;
    private Lazy<MobileMessagingCloudHandler, Context> originalMobileMessagingCloudHandler;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        PreferenceHelper.saveString(context, MobileMessagingProperty.REPORTED_PUSH_SERVICE_TYPE, Platform.usedPushServiceType.name());

        // build() replaces platform singletons, restore them afterwards so other tests are not affected
        originalMobileMessagingCore = Platform.mobileMessagingCore;
        originalMobileMessagingCloudHandler = Platform.mobileMessagingCloudHandler;

        // Dispatch cloud actions synchronously (pre-Oreo path without WAKE_LOCK) instead of via WorkManager,
        // so that they reach the mock before build() replaces the cloud handler
        application = new ApplicationWithoutWakeLock(context.getApplicationContext());
        Platform.reset(Build.VERSION_CODES.N_MR1);
        Platform.reset(Runnable::run);
        tokenHandler = mock(RegistrationTokenHandler.class);
        Platform.reset(new MobileMessagingCloudHandler(tokenHandler, mock(MobileMessageHandler.class)));
        mobileMessagingCore = MobileMessagingTestable.create(application, broadcaster, mobileApiResourceProvider, firebaseAppProvider);
    }

    @Override
    @After
    public void tearDown() throws Exception {
        Platform.reset(Build.VERSION.SDK_INT);
        Platform.reset(new AsyncTaskExecutor());
        Platform.mobileMessagingCore = originalMobileMessagingCore;
        Platform.mobileMessagingCloudHandler = originalMobileMessagingCloudHandler;
        MobileMessagingCore.setAppManagedFcmTokenLifecycle(context, false);
        super.tearDown();
    }

    @Test
    public void test_app_code_change_deletes_token_by_default() {
        build(NEW_APP_CODE, false);

        verify(tokenHandler).cleanupToken();
        verifyInstallationDataCleanedUp();
    }

    @Test
    public void test_app_code_change_with_app_managed_fcm_token_lifecycle_cleans_up_data_but_keeps_token() {
        build(NEW_APP_CODE, true);

        verifyTokenNotDeletedNorReissued();
        verify(tokenHandler).acquireNewToken();
        verifyInstallationDataCleanedUp();
        assertEquals(NEW_APP_CODE, PreferenceHelper.findString(context, MobileMessagingProperty.APPLICATION_CODE));
    }

    @Test
    public void test_cleanup_deletes_token_by_default() {
        mobileMessagingCore.cleanup();

        verify(tokenHandler).cleanupToken();
        verifyInstallationDataCleanedUp();
    }

    @Test
    public void test_cleanup_with_app_managed_fcm_token_lifecycle_keeps_token() {
        MobileMessagingCore.setAppManagedFcmTokenLifecycle(context, true);

        mobileMessagingCore.cleanup();

        verifyTokenNotDeletedNorReissued();
        verifyInstallationDataCleanedUp();
    }

    @Test
    public void test_push_service_type_change_reissues_token_by_default() {
        PreferenceHelper.saveString(context, MobileMessagingProperty.REPORTED_PUSH_SERVICE_TYPE, "HMS");

        build(SAME_APP_CODE, false);

        verify(tokenHandler).reissueToken();
    }

    @Test
    public void test_push_service_type_change_with_app_managed_fcm_token_lifecycle_keeps_token() {
        PreferenceHelper.saveString(context, MobileMessagingProperty.REPORTED_PUSH_SERVICE_TYPE, "HMS");

        build(SAME_APP_CODE, true);

        verifyTokenNotDeletedNorReissued();
        verify(tokenHandler).acquireNewToken();
    }

    private void verifyTokenNotDeletedNorReissued() {
        verify(tokenHandler, never()).cleanupToken();
        verify(tokenHandler, never()).reissueToken();
    }

    private void verifyInstallationDataCleanedUp() {
        assertNull(PreferenceHelper.findString(context, MobileMessagingProperty.INFOBIP_REGISTRATION_ID));
        assertNull(PreferenceHelper.findString(context, MobileMessagingProperty.CLOUD_TOKEN));
        assertFalse(PreferenceHelper.findBoolean(context, MobileMessagingProperty.CLOUD_TOKEN_REPORTED));
    }

    private void build(String applicationCode, boolean appManagedFcmTokenLifecycle) {
        FirebaseOptions firebaseOptions = new FirebaseOptions.Builder().setProjectId("project_id").setApiKey("api_key").setApplicationId("application_id").build();
        MobileMessaging.Builder builder = new MobileMessaging.Builder(application)
                .withApplicationCode(applicationCode)
                .withFirebaseOptions(firebaseOptions)
                .withAppManagedFcmTokenLifecycle(appManagedFcmTokenLifecycle);
        getInstrumentation().runOnMainSync(builder::build);
    }

    private static class ApplicationWithoutWakeLock extends Application {

        ApplicationWithoutWakeLock(Context base) {
            attachBaseContext(base);
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }

        @Override
        public int checkPermission(String permission, int pid, int uid) {
            if (Manifest.permission.WAKE_LOCK.equals(permission)) {
                return PackageManager.PERMISSION_DENIED;
            }
            return super.checkPermission(permission, pid, uid);
        }
    }
}

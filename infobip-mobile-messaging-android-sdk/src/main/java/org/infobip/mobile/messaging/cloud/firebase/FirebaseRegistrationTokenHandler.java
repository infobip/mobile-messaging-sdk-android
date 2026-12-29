/*
 * FirebaseRegistrationTokenHandler.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.cloud.firebase;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.messaging.FirebaseMessaging;

import org.infobip.mobile.messaging.MobileMessagingCore;
import org.infobip.mobile.messaging.cloud.RegistrationTokenHandler;
import org.infobip.mobile.messaging.logging.MobileMessagingLogger;
import org.infobip.mobile.messaging.platform.Broadcaster;
import org.infobip.mobile.messaging.util.StringUtils;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import androidx.annotation.NonNull;

/**
 * @author sslavin
 * @since 03/09/2018.
 */
public class FirebaseRegistrationTokenHandler extends RegistrationTokenHandler {

    private static final String TAG = FirebaseRegistrationTokenHandler.class.getSimpleName();
    private static final long TOKEN_DELETION_TIMEOUT_SECONDS = 90;

    private final Broadcaster broadcaster;

    public FirebaseRegistrationTokenHandler(MobileMessagingCore mobileMessagingCore, Broadcaster broadcaster) {
        super(mobileMessagingCore);
        this.broadcaster = broadcaster;
    }

    public void handleNewToken(String token) {
        if (StringUtils.isBlank(token)) {
            MobileMessagingLogger.w("Not processing empty FCM token");
            return;
        }
        MobileMessagingLogger.v(TAG, "RECEIVED FCM TOKEN", token);
        broadcaster.tokenReceived(token);
        sendRegistrationToServer(token);
    }

    public void cleanupToken() {
        try {
            awaitTokenDeletion(FirebaseMessaging.getInstance().deleteToken());
        } catch (Exception e) {
            MobileMessagingLogger.e(TAG, "Error while deleting token", e);
        }
    }

    public void acquireNewToken() {
        FirebaseMessaging.getInstance().getToken().addOnSuccessListener(new OnSuccessListener<String>() {
            @Override
            public void onSuccess(String s) {
                handleNewToken(s);
            }
        }).addOnFailureListener(new OnFailureListener() {
            @Override
            public void onFailure(@NonNull Exception e) {
                MobileMessagingLogger.e(TAG, "Error while acquiring token", e);
            }
        });
    }

    public void reissueToken() {
        try {
            awaitTokenDeletion(FirebaseMessaging.getInstance().deleteToken().addOnSuccessListener(new OnSuccessListener<Void>() {
                @Override
                public void onSuccess(Void unused) {
                    acquireNewToken();
                }
            }));
        } catch (Exception e) {
            MobileMessagingLogger.e(TAG, "Error while deleting token", e);
        }
    }

    private void awaitTokenDeletion(Task<Void> tokenDeletion) throws ExecutionException, TimeoutException {
        try {
            Tasks.await(tokenDeletion, TOKEN_DELETION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            MobileMessagingLogger.e(TAG, "Interrupted while deleting token", e);
        }
    }
}

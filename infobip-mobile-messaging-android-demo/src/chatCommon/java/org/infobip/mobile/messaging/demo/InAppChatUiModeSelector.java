/*
 * InAppChatUiModeSelector.java
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.demo;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.RadioGroup;

import org.infobip.mobile.messaging.chat.view.styles.InAppChatUiMode;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class InAppChatUiModeSelector extends RadioGroup {

    public InAppChatUiModeSelector(@NonNull Context context) {
        this(context, null);
    }

    public InAppChatUiModeSelector(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        LayoutInflater.from(context).inflate(R.layout.view_in_app_chat_ui_mode_selector, this, true);
    }

    public void bind(@NonNull InAppChatUiMode initialMode, @NonNull OnUiModeSelectedListener listener) {
        setOnCheckedChangeListener(null);
        check(buttonIdForMode(initialMode));
        setOnCheckedChangeListener((group, checkedId) -> {
            InAppChatUiMode mode = modeForButtonId(checkedId);
            if (mode != null) {
                listener.onUiModeSelected(mode);
            }
        });
    }

    @Nullable
    static InAppChatUiMode modeForButtonId(@IdRes int buttonId) {
        if (buttonId == R.id.uiModeLight) {
            return InAppChatUiMode.LIGHT;
        }
        else if (buttonId == R.id.uiModeDark) {
            return InAppChatUiMode.DARK;
        }
        else if (buttonId == R.id.uiModeAuto) {
            return InAppChatUiMode.AUTO;
        }
        return null;
    }

    @IdRes
    static int buttonIdForMode(@NonNull InAppChatUiMode mode) {
        switch (mode) {
            case LIGHT:
                return R.id.uiModeLight;
            case DARK:
                return R.id.uiModeDark;
            case AUTO:
                return R.id.uiModeAuto;
            default:
                throw new IllegalArgumentException("Unsupported UI mode: " + mode);
        }
    }

    public interface OnUiModeSelectedListener {
        void onUiModeSelected(@NonNull InAppChatUiMode mode);
    }
}

/*
 * UiModeStyleDecorator.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.view.styles.factory

import android.content.Context
import androidx.annotation.ColorInt
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.toColorInt
import com.infobip.mobile.livechat.ui.theme.LivechatColorScheme
import org.infobip.mobile.messaging.api.chat.WidgetInfo
import org.infobip.mobile.messaging.chat.R
import org.infobip.mobile.messaging.chat.properties.MobileMessagingChatProperty
import org.infobip.mobile.messaging.chat.properties.PropertyHelper
import org.infobip.mobile.messaging.chat.utils.isSystemDarkMode
import org.infobip.mobile.messaging.chat.utils.toWidgetValue
import org.infobip.mobile.messaging.chat.view.styles.InAppChatInputViewStyle
import org.infobip.mobile.messaging.chat.view.styles.InAppChatStyle
import org.infobip.mobile.messaging.chat.view.styles.InAppChatToolbarStyle
import org.infobip.mobile.messaging.chat.view.styles.InAppChatUiMode
import kotlin.math.pow
import androidx.compose.ui.graphics.Color as ComposeColor

internal class UiModeStyleDecorator(
    val context: Context,
    val factory: StyleFactory,
    val uiMode: InAppChatUiMode,
    val widgetInfo: WidgetInfo?,
) : StyleFactory {

    //region New design colors
    @get:ColorInt
    private val backgroundColor
        get() = uiMode.newDesignColorScheme(context, widgetInfo, resolveBrand = false).background.toArgb()

    @get:ColorInt
    private val onBackgroundColor
        get() = uiMode.newDesignColorScheme(context, widgetInfo, resolveBrand = false).onBackground.toArgb()

    @get:ColorInt
    private val primaryColor
        get() = uiMode.newDesignColorScheme(context, widgetInfo, resolveBrand = true).primary.toArgb()

    @get:ColorInt
    private val errorColor
        get() = uiMode.newDesignColorScheme(context, widgetInfo, resolveBrand = false).error.toArgb()

    @get:ColorInt
    private val onErrorColor
        get() = uiMode.newDesignColorScheme(context, widgetInfo, resolveBrand = false).onError.toArgb()

    @get:ColorInt
    private val hintTextColor
        get() = uiMode.newDesignColorScheme(context, widgetInfo, resolveBrand = false).onSurfaceContainer.copy(alpha = 0.6f).toArgb()

    @get:ColorInt
    private val dividerColor
        get() = uiMode.newDesignColorScheme(context, widgetInfo, resolveBrand = false).divider.toArgb()
    //endregion

    override fun chatToolbarStyle(): InAppChatToolbarStyle {
        return factory.chatToolbarStyle().copy(
            toolbarBackgroundColor = backgroundColor,
            statusBarBackgroundColor = backgroundColor,
            lightStatusBarIcons = uiMode == InAppChatUiMode.DARK || (uiMode == InAppChatUiMode.AUTO && context.isSystemDarkMode),
            navigationIcon = AppCompatResources.getDrawable(context, R.drawable.ic_chat_arrow_back),
            navigationIconTint = onBackgroundColor,
            saveAttachmentMenuItemIcon = AppCompatResources.getDrawable(context, R.drawable.ib_chat_attachment_save_btn_icon),
            menuItemsIconTint = onBackgroundColor,
            titleTextAppearance = null,
            titleTextColor = onBackgroundColor,
            isTitleCentered = InAppChatToolbarStyle.Defaults.isTitleCentered,
            subtitleTextAppearance = null,
            subtitleTextColor = onBackgroundColor,
            isSubtitleCentered = InAppChatToolbarStyle.Defaults.isSubtitleCentered
        )
    }

    override fun attachmentToolbarStyle(): InAppChatToolbarStyle {
        return factory.attachmentToolbarStyle().copy(
            toolbarBackgroundColor = backgroundColor,
            statusBarBackgroundColor = backgroundColor,
            lightStatusBarIcons = uiMode == InAppChatUiMode.DARK || (uiMode == InAppChatUiMode.AUTO && context.isSystemDarkMode),
            navigationIcon = AppCompatResources.getDrawable(context, R.drawable.ic_chat_arrow_back),
            navigationIconTint = onBackgroundColor,
            saveAttachmentMenuItemIcon = AppCompatResources.getDrawable(context, R.drawable.ib_chat_attachment_save_btn_icon),
            menuItemsIconTint = onBackgroundColor,
            titleTextAppearance = null,
            titleTextColor = onBackgroundColor,
            isTitleCentered = InAppChatToolbarStyle.Defaults.isTitleCentered,
            subtitleTextAppearance = null,
            subtitleTextColor = onBackgroundColor,
            isSubtitleCentered = InAppChatToolbarStyle.Defaults.isSubtitleCentered
        )
    }

    override fun chatStyle(): InAppChatStyle {
        return factory.chatStyle().copy(
            backgroundColor = backgroundColor,
            progressBarColor = primaryColor,
            //both type of snackbar have same design
            networkConnectionErrorTextAppearance = null,
            networkConnectionErrorTextColor = onErrorColor,
            networkConnectionErrorBackgroundColor = errorColor,
            networkConnectionErrorIcon = null,
            chatSnackbarErrorTextAppearance = null,
            chatSnackbarErrorTextColor = onErrorColor,
            chatSnackbarErrorBackgroundColor = errorColor,
            chatSnackbarErrorIcon = null,
            //chatFullScreenError* not needed to override as ErrorView shows new Compose LcErrorLayout
        )
    }

    override fun chatInputViewStyle(): InAppChatInputViewStyle {
        return factory.chatInputViewStyle().copy(
            textAppearance = InAppChatInputViewStyle.Defaults.textAppearance,
            textColor = onBackgroundColor,
            backgroundColor = backgroundColor,
            hintTextColor = hintTextColor,
            attachmentIcon = AppCompatResources.getDrawable(context, R.drawable.ib_chat_attachment_btn_icon),
            attachmentIconTint = InAppChatInputViewStyle.Defaults.iconTint,
            attachmentBackgroundDrawable = null,
            attachmentBackgroundColor = null,
            sendIcon = AppCompatResources.getDrawable(context, R.drawable.ib_chat_send_btn_icon),
            sendIconTint = InAppChatInputViewStyle.Defaults.iconTint,
            sendBackgroundDrawable = null,
            sendBackgroundColor = null,
            separatorLineColor = dividerColor,
            isSeparatorLineVisible = true,
            cursorColor = primaryColor,
            charCounterTextAppearance = null,
            charCounterDefaultColor = hintTextColor,
            charCounterAlertColor = errorColor
        )
    }

}

//region Livechat color scheme
private fun @receiver:ColorInt Int?.toCompose(): ComposeColor? {
    return this?.let { ComposeColor(it) }
}

private val WidgetInfo.newDarkColorPrimary: ComposeColor?
    get() = runCatching { this.darkPrimaryColor?.toColorInt()?.toCompose() }.getOrNull()

private val WidgetInfo.newLightColorPrimary: ComposeColor?
    get() = runCatching { this.lightPrimaryColor?.toColorInt()?.toCompose() }.getOrNull()

private val Context.newDarkColorPrimary: ComposeColor?
    get() {
        return runCatching {
            val primaryColor = PropertyHelper(this).findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_DARK_PRIMARY_COLOR)
            primaryColor?.toColorInt()?.toCompose()
        }.getOrNull()
    }

private val Context.newLightColorPrimary: ComposeColor?
    get() {
        return runCatching {
            val primaryColor = PropertyHelper(this).findString(MobileMessagingChatProperty.IN_APP_CHAT_WIDGET_LIGHT_PRIMARY_COLOR)
            primaryColor?.toColorInt()?.toCompose()
        }.getOrNull()
    }

internal fun InAppChatUiMode.newDesignColorScheme(
    context: Context,
    widgetInfo: WidgetInfo?,
    resolveBrand: Boolean = true,
): LivechatColorScheme {
    val uiMode = this.toWidgetValue(context)
    val colorScheme = if (uiMode == InAppChatUiMode.LIGHT) LivechatColorScheme.light else LivechatColorScheme.dark

    val primaryColor =
        if (resolveBrand) {
            if (uiMode == InAppChatUiMode.LIGHT) {
                widgetInfo?.newLightColorPrimary ?: context.newLightColorPrimary
            } else {
                widgetInfo?.newDarkColorPrimary ?: context.newDarkColorPrimary
            }
        } else {
            null
        }

    return if (primaryColor != null) {
        val onPrimaryColor =
            ComposeColor(
                resolveOnPrimaryColor(
                    primaryColor = primaryColor.toArgb(),
                    configuredTextColor = colorScheme.onPrimary.toArgb(),
                ),
            )
        colorScheme.branded(
            primaryColor = primaryColor,
            onPrimaryColor = onPrimaryColor,
        )
    } else {
        colorScheme
    }
}
//endregion

//region Contrast
private const val MINIMUM_ON_PRIMARY_CONTRAST_RATIO = 4.5
private val whiteOnPrimaryColor = LivechatColorScheme.light.onPrimary.toArgb()
private val darkOnPrimaryColor = LivechatColorScheme.dark.onPrimary.toArgb()

@ColorInt
internal fun resolveOnPrimaryColor(
    @ColorInt primaryColor: Int,
    @ColorInt configuredTextColor: Int,
): Int {
    if (contrastRatio(primaryColor, configuredTextColor) >= MINIMUM_ON_PRIMARY_CONTRAST_RATIO) {
        return configuredTextColor
    }

    val whiteContrast = contrastRatio(primaryColor, whiteOnPrimaryColor)
    val darkContrast = contrastRatio(primaryColor, darkOnPrimaryColor)
    return if (whiteContrast >= darkContrast) whiteOnPrimaryColor else darkOnPrimaryColor
}

private fun contrastRatio(
    @ColorInt firstColor: Int,
    @ColorInt secondColor: Int,
): Double {
    val firstLuminance = relativeLuminance(firstColor)
    val secondLuminance = relativeLuminance(secondColor)
    val lighterLuminance = maxOf(firstLuminance, secondLuminance)
    val darkerLuminance = minOf(firstLuminance, secondLuminance)
    return (lighterLuminance + 0.05) / (darkerLuminance + 0.05)
}

private fun relativeLuminance(
    @ColorInt color: Int,
): Double {
    val red = linearizeSrgbChannel((color shr 16) and 0xFF)
    val green = linearizeSrgbChannel((color shr 8) and 0xFF)
    val blue = linearizeSrgbChannel(color and 0xFF)
    return 0.2126 * red + 0.7152 * green + 0.0722 * blue
}

private fun linearizeSrgbChannel(channel: Int): Double {
    val srgbChannel = channel / 255.0
    return if (srgbChannel <= 0.04045) {
        srgbChannel / 12.92
    } else {
        ((srgbChannel + 0.055) / 1.055).pow(2.4)
    }
}
//endregion

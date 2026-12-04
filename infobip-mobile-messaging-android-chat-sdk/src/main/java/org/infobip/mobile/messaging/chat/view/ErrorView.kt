/*
 * ErrorView.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.view

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import androidx.annotation.StringRes
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import com.infobip.mobile.livechat.ui.components.LcErrorLayout
import com.infobip.mobile.livechat.ui.theme.LivechatTheme
import org.infobip.mobile.messaging.api.chat.WidgetInfo
import org.infobip.mobile.messaging.chat.R
import org.infobip.mobile.messaging.chat.databinding.IbViewErrorBinding
import org.infobip.mobile.messaging.chat.utils.LocalizationUtils
import org.infobip.mobile.messaging.chat.utils.hide
import org.infobip.mobile.messaging.chat.utils.show
import org.infobip.mobile.messaging.chat.view.styles.InAppChatStyle
import org.infobip.mobile.messaging.chat.view.styles.InAppChatUiMode
import org.infobip.mobile.messaging.chat.view.styles.factory.newDesignColorScheme
import org.infobip.mobile.messaging.logging.MobileMessagingLogger

/**
 * Full screen chat error view supporting both the legacy (Android Views) and the new (Compose) design.
 */
class ErrorView @JvmOverloads constructor(
    context: Context,
    attributes: AttributeSet? = null,
    defStyle: Int = 0,
    defStyleRes: Int = 0,
) : ConstraintLayout(context, attributes, defStyle, defStyleRes) {

    companion object {
        private const val TAG = "ErrorView"
    }

    private val binding = IbViewErrorBinding.inflate(LayoutInflater.from(context), this)
    private val localizationUtils = LocalizationUtils.getInstance(context)
    private val defaultDescription = localizationUtils.getString(R.string.ib_chat_error_description)
    private var style: InAppChatStyle? = null
    private var widgetInfo: WidgetInfo? = null
    private var uiMode: InAppChatUiMode = InAppChatUiMode.LIGHT
    private var reason: String? = null
    private var action: OnClickListener? = null
    private val useNewDesign: Boolean
        get() = widgetInfo?.isUseNewDesign == true

    //region Public
    fun setAction(clickAction: OnClickListener) {
        action = clickAction
        binding.ibLcErrorViewActionBtn.setOnClickListener(clickAction)
    }

    fun setReason(reason: String?) {
        this.reason = reason
        updateDescription(binding.ibLcErrorViewDesc.text.toString(), reason)
        if (isVisible && useNewDesign) {
            showError()
        }
    }

    @JvmOverloads
    fun applyStyle(
        style: InAppChatStyle,
        widgetInfo: WidgetInfo? = null,
        uiMode: InAppChatUiMode = InAppChatUiMode.LIGHT,
    ) {
        this.style = style
        this.widgetInfo = widgetInfo
        this.uiMode = uiMode
        with(binding) {
            setBackgroundColor(style.chatFullScreenErrorBackgroundColor)
            style.titleText()?.let { ibLcErrorViewTitle.text = it }
            style.chatFullScreenErrorTitleTextAppearance?.let {
                TextViewCompat.setTextAppearance(
                    ibLcErrorViewTitle,
                    it
                )
            }
            ibLcErrorViewTitle.setTextColor(style.chatFullScreenErrorTitleTextColor)
            style.descriptionText()?.let { updateDescription(it, this@ErrorView.reason) }
            style.chatFullScreenErrorDescriptionTextAppearance?.let {
                TextViewCompat.setTextAppearance(
                    ibLcErrorViewDesc,
                    it
                )
            }
            ibLcErrorViewDesc.setTextColor(style.chatFullScreenErrorDescriptionTextColor)
            style.chatFullScreenErrorIcon?.let { ibLcErrorViewImage.setImageDrawable(it) }
            style.chatFullScreenErrorIconTint?.let { ibLcErrorViewImage.setColorFilter(it) }
            style.refreshButtonText()?.let { ibLcErrorViewActionBtn.text = it }
            ibLcErrorViewActionBtn.setTextColor(style.chatFullScreenErrorRefreshButtonTextColor)
        }
        if (isVisible) {
            showError()
        }
    }
    //endregion

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isVisible) {
            showError()
        }
    }

    //region Design
    private fun showError() {
        val composeView = binding.ibLcErrorViewCompose
        if (useNewDesign && composeView != null && showNewDesign(composeView)) {
            showLegacyDesign(false)
        } else {
            composeView?.hide()
            showLegacyDesign(true)
        }
    }

    private fun showLegacyDesign(show: Boolean) {
        with(binding) {
            ibLcErrorViewImage.show(show)
            ibLcErrorViewTitle.show(show)
            ibLcErrorViewDesc.show(show)
            ibLcErrorViewActionBtn.show(show && style?.chatFullScreenErrorRefreshButtonVisible != false)
        }
    }

    private fun showNewDesign(composeView: ComposeView): Boolean {
        return runCatching {
            val colorScheme = uiMode.newDesignColorScheme(context, widgetInfo)
            composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            composeView.setContent {
                LivechatTheme(colorScheme = colorScheme) {
                    LcErrorLayout(
                        title = localizationUtils.getString(R.string.ib_chat_error_title),
                        message = defaultDescription,
                        errorCode = reason.orEmpty(),
                        refreshButtonText = localizationUtils.getString(R.string.ib_chat_refresh),
                        onRefreshClick = { action?.onClick(this@ErrorView) }
                    )
                }
            }
            composeView.show()
        }.onFailure {
            MobileMessagingLogger.e(TAG, "Failed to show new design error view, falling back to legacy design.", it)
        }.isSuccess
    }
    //endregion

//region Helpers
    @SuppressLint("SetTextI18n")
    private fun updateDescription(description: String, reason: String?) {
        binding.ibLcErrorViewDesc.text = if (description.startsWith(defaultDescription) && reason?.isNotBlank() == true) {
            defaultDescription + "\n$reason"
        } else {
            description
        }
    }

    private fun InAppChatStyle?.titleText(): String? =
        this?.let { resolveText(it.chatFullScreenErrorTitleTextRes, it.chatFullScreenErrorTitleText) }

    private fun InAppChatStyle?.descriptionText(): String? =
        this?.let { resolveText(it.chatFullScreenErrorDescriptionTextRes, it.chatFullScreenErrorDescriptionText) }

    private fun InAppChatStyle?.refreshButtonText(): String? =
        this?.let { resolveText(it.chatFullScreenErrorRefreshButtonTextRes, it.chatFullScreenErrorRefreshButtonText) }

    private fun resolveText(@StringRes textRes: Int?, text: String?): String? =
        textRes?.let { localizationUtils.getString(it) } ?: text
    //endregion
}

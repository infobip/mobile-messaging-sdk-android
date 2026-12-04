/*
 * InAppChatAttachmentPicker.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.view

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.infobip.mobile.livechat.ui.theme.LivechatColorScheme
import com.infobip.mobile.livechat.ui.theme.LivechatTheme
import kotlinx.coroutines.launch
import org.infobip.mobile.messaging.chat.models.AttachmentSource
import org.infobip.mobile.messaging.chat.models.AttachmentSourceSpecification

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InAppChatAttachmentPicker(
    sources: List<AttachmentSourceSpecification>,
    visible: Boolean,
    colorScheme: LivechatColorScheme,
    onDismiss: () -> Unit,
    onStarted: (AttachmentSource) -> Unit,
    onPicked: (Uri?, AttachmentSource) -> Unit,
    onError: (AttachmentSource, Throwable) -> Unit,
) {
    LivechatTheme(colorScheme = colorScheme) {
        val emptyLauncher = remember { AttachmentActionLauncher {} }

        val cameraSource = sources.filterIsInstance<AttachmentSourceSpecification.Camera>().firstOrNull()
        val takePhoto = if (cameraSource != null) {
            rememberCameraActionLauncher(
                contract = remember { ActivityResultContracts.TakePicture() },
                fileExtension = cameraSource.photoFileExtension,
                onStarted = { onStarted(AttachmentSource.Camera) },
                onPicked = { onPicked(it, AttachmentSource.Camera) },
                onError = { onError(AttachmentSource.Camera, it) },
            )
        } else {
            emptyLauncher
        }

        val videoSource = sources.filterIsInstance<AttachmentSourceSpecification.VideoRecorder>().firstOrNull()
        val recordVideo = if (videoSource != null) {
            rememberCameraActionLauncher(
                contract = remember { ActivityResultContracts.CaptureVideo() },
                fileExtension = videoSource.videoFileExtension,
                onStarted = { onStarted(AttachmentSource.VideoRecorder) },
                onPicked = { onPicked(it, AttachmentSource.VideoRecorder) },
                onError = { onError(AttachmentSource.VideoRecorder, it) },
            )
        } else {
            emptyLauncher
        }

        val mediaSource = sources.filterIsInstance<AttachmentSourceSpecification.VisualMediaPicker>().firstOrNull()
        val pickMedia = if (mediaSource != null) {
            rememberVisualMediaPickerLauncher(
                mediaType = mediaSource.type,
                onStarted = { onStarted(AttachmentSource.VisualMediaPicker) },
                onPicked = { onPicked(it, AttachmentSource.VisualMediaPicker) },
                onError = { onError(AttachmentSource.VisualMediaPicker, it) },
            )
        } else {
            emptyLauncher
        }

        val fileSource = sources.filterIsInstance<AttachmentSourceSpecification.FilePicker>().firstOrNull()
        val pickFile = if (fileSource != null) {
            rememberFilePickerLauncher(
                mimeTypes = fileSource.mimeTypes,
                onStarted = { onStarted(AttachmentSource.FilePicker) },
                onPicked = { onPicked(it, AttachmentSource.FilePicker) },
                onError = { onError(AttachmentSource.FilePicker, it) },
            )
        } else {
            emptyLauncher
        }

        if (visible && sources.isNotEmpty()) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val scope = rememberCoroutineScope()
            var selecting by remember { mutableStateOf(false) }
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                sheetState = sheetState,
                containerColor = colorScheme.surface,
                contentColor = colorScheme.onSurface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp),
                ) {
                    sources.forEach { selected ->
                        Text(
                            text = stringResource(selected.nameRes),
                            color = colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !selecting, role = Role.Button) {
                                    selecting = true
                                    scope.launch {
                                        sheetState.hide()
                                        onDismiss()
                                        when (selected.attachmentSource) {
                                            AttachmentSource.Camera -> takePhoto()
                                            AttachmentSource.VideoRecorder -> recordVideo()
                                            AttachmentSource.VisualMediaPicker -> pickMedia()
                                            AttachmentSource.FilePicker -> pickFile()
                                        }
                                    }
                                }
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

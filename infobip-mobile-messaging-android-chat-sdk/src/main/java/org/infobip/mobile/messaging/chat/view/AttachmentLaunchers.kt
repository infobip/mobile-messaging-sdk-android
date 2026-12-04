/*
 * AttachmentLaunchers.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.view

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import org.infobip.mobile.messaging.chat.R
import org.infobip.mobile.messaging.chat.attachments.InAppChatAttachment
import org.infobip.mobile.messaging.chat.attachments.InAppChatAttachmentFileProvider
import org.infobip.mobile.messaging.chat.utils.showPermissionRationale
import java.io.File

/**
 * Launches a remembered attachment action without exposing an Activity Result launcher to Views.
 */
@Stable
internal fun interface AttachmentActionLauncher {
    operator fun invoke()
}

/**
 * Remembers a document picker with current MIME filters and result callbacks.
 */
@Composable
internal fun rememberFilePickerLauncher(
    mimeTypes: Set<String>,
    onStarted: () -> Unit,
    onPicked: (Uri?) -> Unit,
    onError: (Throwable) -> Unit,
): AttachmentActionLauncher {
    val currentMimeTypes by rememberUpdatedState(mimeTypes)
    val currentOnStarted by rememberUpdatedState(onStarted)
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnError by rememberUpdatedState(onError)
    val launcher = rememberLauncherForActivityResult(remember { GetContentContract() }) { uri ->
        currentOnPicked(uri)
    }
    return remember(launcher) {
        AttachmentActionLauncher {
            try {
                require(currentMimeTypes.isNotEmpty()) { "No MIME types configured for attachment selection." }
                currentOnStarted()
                launcher.launch(currentMimeTypes.toTypedArray())
            } catch (exception: Exception) {
                currentOnError(exception)
            }
        }
    }
}

/**
 * Remembers a photo picker with the latest image/video restriction and callbacks.
 */
@Composable
internal fun rememberVisualMediaPickerLauncher(
    mediaType: ActivityResultContracts.PickVisualMedia.VisualMediaType,
    onStarted: () -> Unit,
    onPicked: (Uri?) -> Unit,
    onError: (Throwable) -> Unit,
): AttachmentActionLauncher {
    val currentMediaType by rememberUpdatedState(mediaType)
    val currentOnStarted by rememberUpdatedState(onStarted)
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnError by rememberUpdatedState(onError)
    val launcher = rememberLauncherForActivityResult(remember { ActivityResultContracts.PickVisualMedia() }) { uri ->
        currentOnPicked(uri)
    }
    return remember(launcher) {
        AttachmentActionLauncher {
            try {
                val request = PickVisualMediaRequest(currentMediaType)
                currentOnStarted()
                launcher.launch(request)
            } catch (exception: Exception) {
                currentOnError(exception)
            }
        }
    }
}

/**
 * Remembers a camera action, its permission/settings flow and saveable output location.
 *
 * Only files created for this capture are deleted on cancellation or a failed launch.
 * Successful captures are handed to the caller, which owns their subsequent cleanup.
 */
@Composable
internal fun rememberCameraActionLauncher(
    contract: ActivityResultContract<Uri, Boolean>,
    fileExtension: String,
    onStarted: () -> Unit,
    onPicked: (Uri?) -> Unit,
    onError: (Throwable) -> Unit,
): AttachmentActionLauncher {
    val context = LocalContext.current
    val currentExtension by rememberUpdatedState(fileExtension)
    val currentOnStarted by rememberUpdatedState(onStarted)
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnError by rememberUpdatedState(onError)
    var outputUri by rememberSaveable { mutableStateOf<String?>(null) }
    var outputPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExtension by rememberSaveable { mutableStateOf<String?>(null) }
    var showRationale by rememberSaveable { mutableStateOf(false) }

    fun clearOutput(delete: Boolean) {
        if (delete) outputPath?.let { File(it).delete() }
        outputUri = null
        outputPath = null
        pendingExtension = null
    }

    fun cancel() {
        clearOutput(delete = true)
        currentOnPicked(null)
    }

    fun fail(throwable: Throwable) {
        clearOutput(delete = true)
        currentOnError(throwable)
    }

    val cameraActionLauncher = rememberLauncherForActivityResult(contract) { success ->
        val uri = outputUri?.toUri()
        if (success && uri != null) {
            clearOutput(delete = false)
            currentOnPicked(uri)
        } else {
            cancel()
        }
    }
    val launchCapture = {
        try {
            val extension = requireNotNull(pendingExtension) { "No capture format configured." }
            val name = InAppChatAttachment.generateCaptureFileName(extension)
            val file = checkNotNull(InAppChatAttachmentFileProvider.createFile(context, name))
            outputPath = file.absolutePath
            val uri = checkNotNull(InAppChatAttachmentFileProvider.getFileUri(context, file))
            outputUri = uri.toString()
            currentOnStarted()
            cameraActionLauncher.launch(uri)
        } catch (exception: Exception) {
            fail(exception)
        }
    }
    val currentLaunchCapture by rememberUpdatedState(launchCapture)
    val permissionLauncher = rememberLauncherForActivityResult(remember { ActivityResultContracts.RequestPermission() }) { granted ->
        if (granted) currentLaunchCapture() else cancel()
    }
    val settingsLauncher = rememberLauncherForActivityResult(remember { ActivityResultContracts.StartActivityForResult() }) {
        if (context.hasCameraPermission()) currentLaunchCapture() else cancel()
    }

    if (showRationale) {
        AlertDialog(
            onDismissRequest = {
                showRationale = false
                cancel()
            },
            title = { Text(stringResource(R.string.ib_chat_permissions_not_granted_title)) },
            text = { Text(stringResource(R.string.ib_chat_permissions_not_granted_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    try {
                        currentOnStarted()
                        settingsLauncher.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    } catch (exception: Exception) {
                        fail(exception)
                    }
                }) {
                    Text(stringResource(org.infobip.mobile.messaging.resources.R.string.mm_button_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRationale = false
                    cancel()
                }) {
                    Text(stringResource(org.infobip.mobile.messaging.resources.R.string.mm_button_cancel))
                }
            },
        )
    }

    return AttachmentActionLauncher {
        pendingExtension = currentExtension
        when {
            context.hasCameraPermission() -> currentLaunchCapture()
            context.showPermissionRationale(Manifest.permission.CAMERA) -> showRationale = true
            else -> try {
                currentOnStarted()
                permissionLauncher.launch(Manifest.permission.CAMERA)
            } catch (exception: Exception) {
                fail(exception)
            }
        }
    }
}

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/**
 * Opens document selection with an explicit, non-null set of MIME filters.
 */
internal class GetContentContract : ActivityResultContract<Array<String>, Uri?>() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.data.takeIf { resultCode == Activity.RESULT_OK }
}

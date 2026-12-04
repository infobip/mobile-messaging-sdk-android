/*
 * AttachmentUtils.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.attachments

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraManager
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.VideoOnly
import androidx.annotation.RequiresApi
import androidx.core.graphics.scale
import org.infobip.mobile.messaging.chat.models.AttachmentSourceSpecification
import org.infobip.mobile.messaging.logging.MobileMessagingLogger
import java.io.File
import java.util.Locale

/**
 * Builds attachment sources for the extensions allowed by the LiveChat widget.
 *
 * The photo picker is limited to visual media and the document picker receives every allowed MIME
 * type, matching the Conversations attachment utility behavior while remaining widget-driven.
 *
 * @param allowedExtensions Extensions configured by the widget, normalized before lookup.
 * @param isCameraAvailable True when the device has a usable camera.
 * @return Sources in display order, retaining capture actions when MIME lookup is unavailable.
 */
internal fun resolveAttachmentSources(
    allowedExtensions: Set<String>,
    isCameraAvailable: Boolean,
): List<AttachmentSourceSpecification> {
    if (allowedExtensions.isEmpty()) return emptyList()

    val normalizedExtensions = allowedExtensions.map { it.trim().removePrefix(".").lowercase(Locale.ROOT) }.toSet()
    val mimeTypeMap = MimeTypeMap.getSingleton()
    val allowedMimeTypes = normalizedExtensions.mapNotNull(mimeTypeMap::getMimeTypeFromExtension).toSet()
    val sources = mutableListOf<AttachmentSourceSpecification>()

    val imageAllowed = allowedMimeTypes.any { it.startsWith(InAppChatAttachment.IMAGE_MIME_TYPE_PREFIX) }
    val videoAllowed = allowedMimeTypes.any { it.startsWith(InAppChatAttachment.VIDEO_MIME_TYPE_PREFIX) }

    if (isCameraAvailable) {
        // Capture formats are known independently of Android's extension-to-MIME mapping.
        preferredExtension(normalizedExtensions, AttachmentSourceSpecification.Camera.allowedFileExtension)?.let { extension ->
            sources += AttachmentSourceSpecification.Camera(extension)
        }
        preferredExtension(normalizedExtensions, AttachmentSourceSpecification.VideoRecorder.allowedFileExtension)?.let { extension ->
            sources += AttachmentSourceSpecification.VideoRecorder(extension)
        }
    }
    if (imageAllowed || videoAllowed) {
        sources += AttachmentSourceSpecification.VisualMediaPicker(
            type = when {
                imageAllowed && videoAllowed -> ImageAndVideo
                imageAllowed -> ImageOnly
                else -> VideoOnly
            },
        )
    }
    if (allowedMimeTypes.isNotEmpty()) {
        sources += AttachmentSourceSpecification.FilePicker(allowedMimeTypes)
    }

    return sources
}

/**
 * Returns the preferred capture extension for the extensions allowed by the widget.
 */
internal fun preferredExtension(allowedExtensions: Set<String>, supportedExtensions: Collection<String>): String? {
    return supportedExtensions.firstOrNull { candidate ->
        allowedExtensions.any { it.trim().removePrefix(".").equals(candidate, ignoreCase = true) }
    }
}

/**
 * Returns whether the device has a camera available for attachments.
 */
internal fun Context.hasCameraForAttachments(): Boolean {
    return runCatching {
        packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) &&
            (getSystemService(Context.CAMERA_SERVICE) as CameraManager).cameraIdList.isNotEmpty()
    }.onFailure {
        MobileMessagingLogger.e(TAG, "Failed to check camera feature.", it)
    }.getOrDefault(false)
}

/**
 * Creates an image or video thumbnail, or returns null when no preview can be decoded.
 *
 * Call this function off the main thread because it decodes the attachment payload.
 *
 * @param context Context used for temporary video files on older Android versions.
 * @return A thumbnail [Bitmap], or null for unsupported or undecodable attachments.
 */
internal fun InAppChatAttachment.createThumbnail(context: Context): Bitmap? {
    val mimeType = mimeType ?: return null
    return when {
        mimeType.startsWith(InAppChatAttachment.IMAGE_MIME_TYPE_PREFIX, ignoreCase = true) -> imageThumbnail(this)
        mimeType.startsWith(InAppChatAttachment.VIDEO_MIME_TYPE_PREFIX, ignoreCase = true) -> videoThumbnail(context, this)
        else -> null
    }
}

private fun imageThumbnail(attachment: InAppChatAttachment): Bitmap? {
    return runCatching {
        val bytes = android.util.Base64.decode(attachment.base64, android.util.Base64.DEFAULT)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        var sampleSize = 1
        while (options.outWidth / sampleSize > THUMBNAIL_MAX_DIMENSION || options.outHeight / sampleSize > THUMBNAIL_MAX_DIMENSION) {
            sampleSize *= 2
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sampleSize })
    }.getOrNull()
}

private fun videoThumbnail(context: Context, attachment: InAppChatAttachment): Bitmap? {
    val bytes = runCatching {
        android.util.Base64.decode(attachment.base64, android.util.Base64.DEFAULT)
    }.getOrNull() ?: return null
    val retriever = MediaMetadataRetriever()
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            setInMemoryDataSource(retriever, bytes)
        } else {
            setTemporaryFileDataSource(context, retriever, bytes)
        }
        val frame = retriever.getFrameAtTime(
            VIDEO_THUMBNAIL_FRAME_TIME_MS * 1000,
            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
        ) ?: retriever.frameAtTime
        frame?.let { scaleThumbnail(it, THUMBNAIL_MAX_DIMENSION) }
    } catch (t: Throwable) {
        MobileMessagingLogger.e(TAG, "Failed to decode video thumbnail.", t)
        null
    } finally {
        retriever.release()
    }
}

@RequiresApi(Build.VERSION_CODES.M)
private fun setInMemoryDataSource(retriever: MediaMetadataRetriever, bytes: ByteArray) {
    retriever.setDataSource(InMemoryMediaDataSource(bytes))
}

private fun setTemporaryFileDataSource(context: Context, retriever: MediaMetadataRetriever, bytes: ByteArray) {
    val cacheDir = File(context.cacheDir, VIDEO_THUMBNAIL_CACHE_DIR).apply { mkdirs() }
    val file = File(cacheDir, VIDEO_THUMBNAIL_CACHE_FILE)
    try {
        file.writeBytes(bytes)
        retriever.setDataSource(file.absolutePath)
    } finally {
        file.delete()
        cacheDir.delete()
    }
}

@RequiresApi(Build.VERSION_CODES.M)
private class InMemoryMediaDataSource(private val data: ByteArray) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= data.size) return -1
        val readSize = minOf(size, data.size - position.toInt())
        System.arraycopy(data, position.toInt(), buffer, offset, readSize)
        return readSize
    }

    override fun getSize(): Long = data.size.toLong()

    override fun close() = Unit
}

private fun scaleThumbnail(bitmap: Bitmap, maxDimension: Int): Bitmap {
    val largestDimension = maxOf(bitmap.width, bitmap.height)
    if (largestDimension <= maxDimension) return bitmap
    val scale = maxDimension.toFloat() / largestDimension
    val thumbnail = bitmap.scale(
        (bitmap.width * scale).toInt().coerceAtLeast(1),
        (bitmap.height * scale).toInt().coerceAtLeast(1),
        true,
    )
    if (thumbnail !== bitmap) bitmap.recycle()
    return thumbnail
}

private const val THUMBNAIL_MAX_DIMENSION = 384
private const val VIDEO_THUMBNAIL_FRAME_TIME_MS = 1000L
private const val VIDEO_THUMBNAIL_CACHE_DIR = "ib_chat_video_thumbnail"
private const val VIDEO_THUMBNAIL_CACHE_FILE = "thumbnail-source"
private const val TAG = "AttachmentUtils"

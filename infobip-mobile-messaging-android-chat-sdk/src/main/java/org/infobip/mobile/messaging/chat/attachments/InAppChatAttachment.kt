/*
 * InAppChatAttachment.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2025 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.attachments

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import org.infobip.mobile.messaging.chat.core.InAppChatException
import org.infobip.mobile.messaging.chat.utils.fileName
import org.infobip.mobile.messaging.chat.utils.mimeType
import org.infobip.mobile.messaging.logging.MobileMessagingLogger
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class InAppChatAttachment(
    val mimeType: String? = null,
    val base64: String? = null,
    val fileName: String? = null,
) {

    val isValid: Boolean
        get() = mimeType?.isNotBlank() == true && base64?.isNotBlank() == true && fileName?.isNotBlank() == true

    companion object {

        private const val TAG = "InAppChatAttachment"
        private const val CAMERA_CAPTURE_PREFIX = "livechat"
        const val IMAGE_MIME_TYPE_PREFIX = "image/"
        const val VIDEO_MIME_TYPE_PREFIX = "video/"

        val ATTACHMENT_URL_REGEX = Regex("""(?<prefix>data:)(?<mimeType>[^;]+)(?<base64Prefix>;base64,)(?<base64Value>[A-Za-z0-9+\\/=\n]+)""")

        /**
         * Creates [InAppChatAttachment] from given [Uri].
         * @param context Context to access the content resolver.
         * @param uri Uri of the attachment.
         * @param maxBytesSize Maximum allowed size in bytes for the attachment. If the attachment exceeds this size, an [InAppChatException] is thrown.
         * @return InAppChatAttachment created from the given Uri.
         * @throws InAppChatException if the attachment exceeds the specified maxBytesSize or if there is an error during processing.
         */
        @Throws(InAppChatException::class)
        @JvmStatic
        fun makeAttachment(
            context: Context,
            uri: Uri,
            maxBytesSize: Int,
        ): InAppChatAttachment {
            val mimeType: String? = uri.mimeType(context)
            if (mimeType.isNullOrBlank())
                throw InAppChatException.AttachmentCreationFailed("Could not get mime type.")
            val contentResolver: ContentResolver? = context.contentResolver
            if (contentResolver != null) {
                val inputStream = contentResolver.openInputStream(uri)
                val data = inputStream?.use { input ->
                    val format = bitmapCompressionFormat(mimeType)
                    if (format != null) {
                        val bitmap = BitmapFactory.decodeStream(input)
                            ?: throw InAppChatException.AttachmentCreationFailed("Failed to decode bitmap.")
                        try {
                            scaleCompressAndRotateImage(context, uri, bitmap, format, maxBytesSize)
                        } finally {
                            bitmap.recycle()
                        }
                    } else {
                        input.readBytes()
                    }
                }

                if (data == null)
                    throw InAppChatException.AttachmentCreationFailed("Attachment data is null.")
                if (data.isEmpty())
                    throw InAppChatException.AttachmentCreationFailed("Attachment data is empty.")
                if (data.size > maxBytesSize)
                    throw InAppChatException.AttachmentCreationFailed("Attachment exceeds maximum allowed size of $maxBytesSize bytes.")

                val encodedData: String? = Base64.encodeToString(data, Base64.DEFAULT)
                val fileName = requireFileName(context, uri, mimeType)
                return if (encodedData?.isNotBlank() == true && fileName.isNotBlank())
                    InAppChatAttachment(mimeType, encodedData, fileName)
                else
                    throw InAppChatException.AttachmentCreationFailed("Failed to encode attachment data or determine file name.")
            } else {
                throw InAppChatException.AttachmentCreationFailed("Could not access content resolver.")
            }
        }

        //region file name
        /**
         * Returns file name for provided uri. Value for file name is resolved from multiple source-by-source priority.
         * The source with the highest priority defines a final file name value. If source does not provide file name value,
         * there is fallback to the source with lower priority.
         * Sources:
         * 1. Real file name from ContentResolver
         * 2. Last path segment from Uri
         * 3. Generated random UUID
         * @param context context
         * @param uri file's uri
         * @param mimeType file's mime type
         * @return file name
         */
        private fun requireFileName(context: Context, uri: Uri, mimeType: String): String {
            var fileName: String?
            fileName = uri.fileName(context)
            if (fileName?.isNotBlank() == true)
                return fileName
            fileName = uri.lastPathSegment
            if (fileName.isNullOrBlank()) {
                fileName = UUID.randomUUID().toString()
            }
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            if (extension != null) {
                fileName += ".$extension"
            }
            return fileName
        }

        internal fun generateCaptureFileName(extension: String): String {
            val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss.SSS", Locale.getDefault()).format(Date(System.currentTimeMillis()))
            return "${CAMERA_CAPTURE_PREFIX}_$timestamp.${extension}"
        }
        //endregion

        //region bitmap scaling and compression
        @Suppress("DEPRECATION") // The legacy WebP encoder also supports the SDK's API 21 minimum.
        private fun bitmapCompressionFormat(mimeType: String): Bitmap.CompressFormat? = when (mimeType.lowercase(Locale.ROOT)) {
            "image/jpeg" -> Bitmap.CompressFormat.JPEG
            "image/png" -> Bitmap.CompressFormat.PNG
            "image/webp" -> Bitmap.CompressFormat.WEBP
            else -> null
        }

        private fun Bitmap.toByteArray(format: Bitmap.CompressFormat, quality: Int): ByteArray {
            return ByteArrayOutputStream().use { output ->
                if (!compress(format, quality, output)) {
                    throw InAppChatException.AttachmentCreationFailed("Failed to compress bitmap.")
                }
                output.toByteArray()
            }
        }

        private fun scaleCompressAndRotateImage(
            context: Context,
            uri: Uri,
            originalBitmap: Bitmap,
            format: Bitmap.CompressFormat,
            targetSizeInBytes: Int,
        ): ByteArray {
            var scaledBitmap = originalBitmap
            try {
                scaledBitmap = when (getImageOrientation(context, uri)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> rotateImage(originalBitmap, 90f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> rotateImage(originalBitmap, 180f)
                    ExifInterface.ORIENTATION_ROTATE_270 -> rotateImage(originalBitmap, 270f)
                    else -> originalBitmap
                }
                while (true) {
                    var quality = 100
                    var data = scaledBitmap.toByteArray(format, quality)
                    // PNG is lossless and ignores quality, so only resizing can reduce its size.
                    while (format != Bitmap.CompressFormat.PNG && data.size > targetSizeInBytes && quality > 10) {
                        quality -= 10
                        data = scaledBitmap.toByteArray(format, quality)
                    }
                    if (data.size <= targetSizeInBytes || (scaledBitmap.width == 1 && scaledBitmap.height == 1)) {
                        return data
                    }

                    val resized = scaledBitmap.scale(
                        (scaledBitmap.width / 2).coerceAtLeast(1),
                        (scaledBitmap.height / 2).coerceAtLeast(1),
                    )
                    if (scaledBitmap !== originalBitmap) scaledBitmap.recycle()
                    scaledBitmap = resized
                }
            } finally {
                if (scaledBitmap !== originalBitmap) scaledBitmap.recycle()
            }
        }

        private fun getImageOrientation(
            context: Context,
            uri: Uri,
        ): Int? {
            val cr = context.applicationContext.contentResolver
            if (cr == null) {
                MobileMessagingLogger.e(TAG, "Failed to get content resolver")
                return null
            }
            return runCatching {
                cr.openInputStream(uri)?.use { input ->
                    ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
                } ?: uri.path?.let {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
                }
            }.getOrNull()
        }

        private fun rotateImage(bitmap: Bitmap, degrees: Float): Bitmap {
            val matrix = Matrix()
            matrix.postRotate(degrees)
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        //endregion

    }

}
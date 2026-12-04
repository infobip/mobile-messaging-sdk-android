/*
 * AttachmentUtilsTest.kt
 * Mobile Messaging SDK
 *
 * Copyright (c) 2016-2026 Infobip Limited
 * Licensed under the Apache License, Version 2.0
 */
package org.infobip.mobile.messaging.chat.attachments

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.webkit.MimeTypeMap
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.infobip.mobile.messaging.chat.R
import org.infobip.mobile.messaging.chat.models.AttachmentSource
import org.infobip.mobile.messaging.chat.models.AttachmentSourceSpecification
import org.junit.After
import org.junit.Before
import org.junit.Test

class AttachmentUtilsTest {

    private val mimeTypeMap: MimeTypeMap = mockk()

    @Before
    fun setUp() {
        mockkStatic(MimeTypeMap::class)
        every { MimeTypeMap.getSingleton() } returns mimeTypeMap
        every { mimeTypeMap.getMimeTypeFromExtension(any()) } returns null
        mapOf(
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "png" to "image/png",
            "bmp" to "image/bmp",
            "svg" to "image/svg+xml",
            "mp4" to "video/mp4",
            "3gp" to "video/3gpp",
            "webm" to "video/webm",
            "m4v" to "video/x-m4v",
            "avi" to "video/x-msvideo",
            "pdf" to "application/pdf",
            "txt" to "text/plain",
        ).forEach { (extension, mimeType) ->
            every { mimeTypeMap.getMimeTypeFromExtension(extension) } returns mimeType
        }
    }

    @After
    fun tearDown() {
        unmockkStatic(MimeTypeMap::class)
    }

    //region resolveAttachmentSources
    @Test
    fun `returns no sources when the widget permits no extensions`() {
        assertThat(resolveAttachmentSources(emptySet(), isCameraAvailable = true))
            .describedAs("Empty widget configuration disables every source")
            .isEmpty()
        verify(exactly = 0) { mimeTypeMap.getMimeTypeFromExtension(any()) }
    }

    @Test
    fun `returns complete launch metadata in display order`() {
        val result = resolveAttachmentSources(setOf("jpg", "mp4", "txt"), isCameraAvailable = true)

        assertThat(result)
            .describedAs("Capture, gallery and document actions contain all required launch metadata")
            .containsExactly(
                AttachmentSourceSpecification.Camera("jpg"),
                AttachmentSourceSpecification.VideoRecorder("mp4"),
                AttachmentSourceSpecification.VisualMediaPicker(PickVisualMedia.ImageAndVideo),
                AttachmentSourceSpecification.FilePicker(
                    mimeTypes = setOf("image/jpeg", "video/mp4", "text/plain"),
                ),
            )
        assertThat(result.map { it.nameRes }).containsExactly(
            R.string.ib_chat_attachments_take_a_photo,
            R.string.ib_chat_attachments_record_video,
            R.string.ib_chat_attachments_select_from_gallery,
            R.string.ib_chat_attachments_select_file,
        )
    }

    @Test
    fun `without a camera only gallery and document selection remain`() {
        val result = resolveAttachmentSources(setOf("jpg", "mp4"), isCameraAvailable = false)

        assertThat(result.map { it.attachmentSource })
            .describedAs("No capture actions are shown without camera hardware")
            .containsExactly(AttachmentSource.VisualMediaPicker, AttachmentSource.FilePicker)
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.FilePicker>().single().mimeTypes)
            .describedAs("The document picker keeps every allowed MIME type")
            .containsExactlyInAnyOrder("image/jpeg", "video/mp4")
    }

    @Test
    fun `known capture extensions remain available when MIME lookup fails`() {
        every { mimeTypeMap.getMimeTypeFromExtension(any()) } returns null
        val result = resolveAttachmentSources(setOf("jpg", "mp4", "txt"), isCameraAvailable = true)

        assertThat(result)
            .describedAs("Capture actions do not depend on Android MIME lookup; unrestricted pickers are not offered")
            .containsExactly(
                AttachmentSourceSpecification.Camera("jpg"),
                AttachmentSourceSpecification.VideoRecorder("mp4"),
            )
    }

    @Test
    fun `missing MIME lookup without a camera produces no sources`() {
        every { mimeTypeMap.getMimeTypeFromExtension(any()) } returns null

        assertThat(resolveAttachmentSources(setOf("jpg", "mp4"), isCameraAvailable = false))
            .describedAs("No source can handle unresolved MIME types without a camera")
            .isEmpty()
    }

    @Test
    fun `image configuration creates image only gallery and capture actions`() {
        val result = resolveAttachmentSources(setOf("jpg", "png"), isCameraAvailable = true)

        assertThat(result.map { it.attachmentSource })
            .describedAs("Image-only widget omits video recording")
            .containsExactly(AttachmentSource.Camera, AttachmentSource.VisualMediaPicker, AttachmentSource.FilePicker)
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.VisualMediaPicker>().single().type)
            .describedAs("Gallery cannot select videos")
            .isEqualTo(PickVisualMedia.ImageOnly)
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.FilePicker>().single().mimeTypes)
            .describedAs("File picker keeps only allowed image MIME types")
            .containsExactlyInAnyOrder("image/jpeg", "image/png")
    }

    @Test
    fun `image capture uses the most compatible allowed extension`() {
        val result = resolveAttachmentSources(setOf("jpeg", "bmp", "jpg", "png"), isCameraAvailable = true)

        assertThat(result.filterIsInstance<AttachmentSourceSpecification.Camera>().single().photoFileExtension)
            .describedAs("Original camera format preference is preserved")
            .isEqualTo("jpg")
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.FilePicker>().single().mimeTypes)
            .describedAs("Duplicate MIME mappings are deduplicated")
            .containsExactlyInAnyOrder("image/jpeg", "image/bmp", "image/png")
    }

    @Test
    fun `video configuration creates video only gallery and recording actions`() {
        val result = resolveAttachmentSources(setOf("mp4", "3gp"), isCameraAvailable = true)

        assertThat(result.map { it.attachmentSource })
            .describedAs("Video-only widget omits photo capture")
            .containsExactly(AttachmentSource.VideoRecorder, AttachmentSource.VisualMediaPicker, AttachmentSource.FilePicker)
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.VisualMediaPicker>().single().type)
            .describedAs("Gallery cannot select images")
            .isEqualTo(PickVisualMedia.VideoOnly)
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.FilePicker>().single().mimeTypes)
            .describedAs("File picker keeps allowed video MIME types")
            .containsExactlyInAnyOrder("video/mp4", "video/3gpp")
    }

    @Test
    fun `video capture uses the most compatible allowed extension`() {
        val result = resolveAttachmentSources(setOf("webm", "m4v", "mp4", "3gp"), isCameraAvailable = true)

        assertThat(result.filterIsInstance<AttachmentSourceSpecification.VideoRecorder>().single().videoFileExtension)
            .describedAs("Original video format preference is preserved")
            .isEqualTo("mp4")
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.FilePicker>().single().mimeTypes)
            .describedAs("The preference does not remove other allowed file types")
            .containsExactlyInAnyOrder("video/webm", "video/x-m4v", "video/mp4", "video/3gpp")
    }

    @Test
    fun `document configuration creates only a MIME restricted file picker`() {
        val result = resolveAttachmentSources(setOf("txt", "pdf"), isCameraAvailable = true)

        assertThat(result)
            .describedAs("Nonvisual files do not offer capture or gallery actions")
            .containsExactly(
                AttachmentSourceSpecification.FilePicker(
                    mimeTypes = setOf("text/plain", "application/pdf"),
                ),
            )
    }

    @Test
    fun `normalizes dotted mixed case extensions before filtering sources`() {
        val result = resolveAttachmentSources(setOf(" .JPG ", ".MP4"), isCameraAvailable = true)

        assertThat(result.filterIsInstance<AttachmentSourceSpecification.Camera>().single().photoFileExtension)
            .describedAs("Normalized image capture extension").isEqualTo("jpg")
        assertThat(result.filterIsInstance<AttachmentSourceSpecification.FilePicker>().single().mimeTypes)
            .describedAs("Normalized document MIME filters").containsExactlyInAnyOrder("image/jpeg", "video/mp4")
    }

    @Test
    fun `unknown extension does not create an unrestricted file picker`() {
        assertThat(resolveAttachmentSources(setOf("unknown"), isCameraAvailable = true))
            .describedAs("Unrecognized formats cannot broaden selection")
            .isEmpty()
    }

    @Test
    fun `unsupported photo capture format remains selectable without offering camera`() {
        val result = resolveAttachmentSources(setOf("svg"), isCameraAvailable = true)

        assertThat(result.map { it.attachmentSource })
            .describedAs("SVG remains selectable but is not a supported camera output")
            .containsExactly(AttachmentSource.VisualMediaPicker, AttachmentSource.FilePicker)
    }

    @Test
    fun `unsupported video capture format remains selectable without offering recorder`() {
        val result = resolveAttachmentSources(setOf("avi"), isCameraAvailable = true)

        assertThat(result.map { it.attachmentSource })
            .describedAs("AVI remains selectable but is not a supported recording output")
            .containsExactly(AttachmentSource.VisualMediaPicker, AttachmentSource.FilePicker)
    }
    //endregion

    //region preferredExtension
    @Test
    fun `prefers the highest compatibility allowed capture extension`() {
        assertThat(preferredExtension(setOf("png", "jpg"), AttachmentSourceSpecification.Camera.allowedFileExtension))
            .describedAs("JPEG is preferred over PNG")
            .isEqualTo("jpg")
        assertThat(preferredExtension(setOf("webm", "mp4"), AttachmentSourceSpecification.VideoRecorder.allowedFileExtension))
            .describedAs("MP4 is preferred over WebM")
            .isEqualTo("mp4")
    }

    @Test
    fun `returns no capture extension when none is supported`() {
        assertThat(preferredExtension(setOf("svg"), AttachmentSourceSpecification.Camera.allowedFileExtension))
            .describedAs("Unsupported photo capture extension")
            .isNull()
        assertThat(preferredExtension(setOf("avi"), AttachmentSourceSpecification.VideoRecorder.allowedFileExtension))
            .describedAs("Unsupported video capture extension")
            .isNull()
    }

    @Test
    fun `normalizes capture extensions consistently with MIME lookup`() {
        assertThat(preferredExtension(setOf(" .JPEG "), AttachmentSourceSpecification.Camera.allowedFileExtension))
            .describedAs("Dotted uppercase capture format")
            .isEqualTo("jpeg")
    }
    //endregion

    //region hasCameraForAttachments
    @Test
    fun `device without camera feature does not access the camera service`() {
        val context: Context = mockk()
        every { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) } returns false

        assertThat(context.hasCameraForAttachments())
            .describedAs("No camera feature means capture is unavailable")
            .isFalse()
        verify(exactly = 0) { context.getSystemService(Context.CAMERA_SERVICE) }
    }

    @Test
    fun `device with no available camera IDs cannot capture attachments`() {
        val context: Context = mockk()
        val cameraManager: CameraManager = mockk()
        every { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) } returns true
        every { context.getSystemService(Context.CAMERA_SERVICE) } returns cameraManager
        every { cameraManager.cameraIdList } returns emptyArray()

        assertThat(context.hasCameraForAttachments())
            .describedAs("A camera feature alone is insufficient without an available camera")
            .isFalse()
    }

    @Test
    fun `device with camera feature and camera ID supports attachment capture`() {
        val context: Context = mockk()
        val cameraManager: CameraManager = mockk()
        every { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) } returns true
        every { context.getSystemService(Context.CAMERA_SERVICE) } returns cameraManager
        every { cameraManager.cameraIdList } returns arrayOf("camera1")

        assertThat(context.hasCameraForAttachments())
            .describedAs("A usable camera is available")
            .isTrue()
    }
    //endregion
}

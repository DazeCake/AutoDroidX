package com.dazecake.autodroidx.runtime.vision

import android.graphics.Bitmap
import java.nio.ByteBuffer
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ScreenshotMetadata
import com.dazecake.autodroidx.runtime.shell.ShellUiRuntime

data class FrameSourceState(
    val enabled: Boolean,
    val providerName: String,
    val detail: String? = null,
)

data class FramePixelBuffer(
    val width: Int,
    val height: Int,
    val pixelStride: Int,
    val rowStride: Int,
    val pixels: ByteArray,
    val layout: String = "rgba_8888",
)

data class CapturedFrame(
    val providerName: String,
    val remotePath: String?,
    val format: String,
    val bytes: Int,
    val frameSourceType: String,
    val originX: Int = 0,
    val originY: Int = 0,
    @Transient val bitmap: Bitmap? = null,
    val pixelBuffer: FramePixelBuffer? = null,
) {
    val hasBitmap: Boolean
        get() = bitmap != null

    val hasPixelBuffer: Boolean
        get() = pixelBuffer != null

    fun cloneForAnalysis(): CapturedFrame =
        if (pixelBuffer != null) {
            this
        } else if (bitmap == null) {
            this
        } else {
            copy(
                remotePath = null,
                bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false),
            )
        }

    fun release() {
        bitmap?.takeIf { !it.isRecycled }?.recycle()
    }
}

interface FrameSourceRuntime {
    fun state(): FrameSourceState
    fun captureFrame(): CapturedFrame?
}

interface RegionCapableFrameSourceRuntime {
    fun captureFrameRegion(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame?
}

interface StreamCapableFrameSourceRuntime {
    fun onStreamSessionStart() {}
    fun onStreamSessionStop() {}
}

class RootFrameSourceRuntime(
    private val rootRuntime: RootRuntime,
) : FrameSourceRuntime {
    override fun state(): FrameSourceState {
        val rootState = rootRuntime.state()
        return FrameSourceState(
            enabled = rootState.enabled,
            providerName = "root_frame_source",
            detail = rootState.detail,
        )
    }

    override fun captureFrame(): CapturedFrame? =
        rootRuntime.screenshot()?.toCapturedFrame(
            providerName = "root",
            frameSourceType = "root_screencap",
        )
}

class ShellFrameSourceRuntime(
    private val shellUiRuntime: ShellUiRuntime,
) : FrameSourceRuntime {
    override fun state(): FrameSourceState = FrameSourceState(
        enabled = true,
        providerName = "shell_frame_source",
        detail = "shell_screencap",
    )

    override fun captureFrame(): CapturedFrame =
        shellUiRuntime.screenshot().toCapturedFrame(
            providerName = "shell",
            frameSourceType = "shell_screencap",
        )
}

private fun ScreenshotMetadata.toCapturedFrame(
    providerName: String,
    frameSourceType: String,
): CapturedFrame = CapturedFrame(
    providerName = providerName,
    remotePath = remotePath,
    format = format,
    bytes = bytes,
    frameSourceType = frameSourceType,
)

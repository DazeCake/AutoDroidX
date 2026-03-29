package com.dazecake.autodroidx.runtime.vision

import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import com.dazecake.autodroidx.loader.JNI
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import com.dazecake.autodroidx.utils.Log
import java.nio.ByteBuffer
import java.util.concurrent.locks.LockSupport
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class SurfaceControlMirrorAtomicVisionRuntime(
    private val shell: ShellCommandExecutor,
    private val rootRuntime: RootRuntime,
    private val jni: JNI = JNI(),
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val classExistsChecker: (String) -> Boolean = { className ->
        runCatching {
            Class.forName(className)
            true
        }.getOrDefault(false)
    },
    private val shellCommandChecker: (String) -> Boolean = { command ->
        runCatching {
            shell.run(command)
            true
        }.getOrDefault(false)
    },
) : AtomicVisionRuntime {
    private val stateLock = Object()
    private val latestFrameRef = AtomicReference<SurfaceAtomicFrame?>()
    private val stats = SurfaceAtomicStats()
    private val directBufferPool = SurfaceAtomicDirectBufferPool(slotCount = 6)
    private val roiSessionController = SurfaceAtomicRoiSessionController(
        stats = stats,
        jni = jni,
        frameSourceType = "${FRAME_SOURCE_TYPE}_roi",
        sessionFactory = ::createSurfaceAtomicMirrorSession,
    )
    private val sequence = AtomicLong(0L)

    @Volatile
    private var runtimeDisableReason: String? = null

    @Volatile
    private var captureThread: HandlerThread? = null

    @Volatile
    private var mirrorSession: SurfaceAtomicMirrorSession? = null

    override fun isAvailable(): Boolean {
        if (runtimeDisableReason != null) {
            return false
        }
        val probe = probe()
        if (!probe.supportsReflectionCapture()) {
            return false
        }
        return ensureSessionReady()
    }

    override fun samplePixel(x: Int, y: Int): AtomicPixelSampleResult? {
        if (!ensureSessionReady()) {
            return null
        }
        roiSessionController.acquirePointFrame(
            x = x,
            y = y,
            radiusPx = PIXEL_ROI_RADIUS_PX,
            timeoutMs = ROI_FRAME_WAIT_TIMEOUT_MS,
        )?.let { roi ->
            return AtomicPixelSampleResult(
                providerName = PROVIDER_NAME,
                frameSourceType = roi.frameSourceType,
                format = roi.format,
                bytes = roi.bytes,
                sequence = roi.sequence,
                x = roi.x,
                y = roi.y,
                color = roi.color,
            )
        }
        val frame = latestFrameRef.get() ?: return null
        val clampedX = x.coerceIn(0, frame.pixelBuffer.width - 1)
        val clampedY = y.coerceIn(0, frame.pixelBuffer.height - 1)
        val color = frame.pixelBuffer.sampleColor(clampedX, clampedY, jni)
        return AtomicPixelSampleResult(
            providerName = PROVIDER_NAME,
            frameSourceType = FRAME_SOURCE_TYPE,
            format = frame.pixelBuffer.layout,
            bytes = frame.pixelBuffer.byteCount,
            sequence = frame.sequence,
            x = clampedX,
            y = clampedY,
            color = color,
        )
    }

    override fun findColor(
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): AtomicColorMatchResult? {
        if (!ensureSessionReady()) {
            return null
        }
        val frame = latestFrameRef.get() ?: return null
        val bounds = normalizeBounds(
            width = frame.pixelBuffer.width,
            height = frame.pixelBuffer.height,
            x = x ?: 0,
            y = y ?: 0,
            x2 = x2 ?: frame.pixelBuffer.width - 1,
            y2 = y2 ?: frame.pixelBuffer.height - 1,
        )
        val analysisStartedAtMs = SystemClock.elapsedRealtime()
        val match = frame.pixelBuffer.findColor(bounds, target, tolerance, jni)
        val analysisMs = (SystemClock.elapsedRealtime() - analysisStartedAtMs).coerceAtLeast(0L)
        return AtomicColorMatchResult(
            providerName = PROVIDER_NAME,
            frameSourceType = FRAME_SOURCE_TYPE,
            format = frame.pixelBuffer.layout,
            bytes = frame.pixelBuffer.byteCount,
            sequence = frame.sequence,
            frameAcquireWaitMs = 0L,
            frameAnalysisMs = analysisMs,
            target = target,
            tolerance = tolerance,
            matched = match != null,
            x = match?.first,
            y = match?.second,
            color = match?.third,
        )
    }

    override fun waitPixel(
        target: RgbColor,
        tolerance: Int,
        x: Int,
        y: Int,
        timeoutMs: Long,
        pollMs: Long,
    ): AtomicWaitPixelResult? {
        if (!ensureSessionReady()) {
            return null
        }
        roiSessionController.waitPointColor(
            x = x,
            y = y,
            target = target,
            tolerance = tolerance,
            timeoutMs = timeoutMs,
            radiusPx = WAIT_PIXEL_ROI_RADIUS_PX,
        )?.let { roi ->
            return AtomicWaitPixelResult(
                providerName = PROVIDER_NAME,
                frameSourceType = roi.frameSourceType,
                format = roi.format,
                bytes = roi.bytes,
                sequence = roi.sequence,
                frameAcquireWaitMs = roi.frameAcquireWaitMs,
                frameAnalysisMs = roi.frameAnalysisMs,
                matchedFrameElapsedMs = roi.matchedFrameElapsedMs,
                roiLastFrameIntervalMs = roi.roiLastFrameIntervalMs,
                roiAverageFrameIntervalMs = roi.roiAverageFrameIntervalMs,
                matched = roi.matched,
                x = roi.x,
                y = roi.y,
                color = roi.color,
            )
        }
        val startedAtMs = SystemClock.elapsedRealtime()
        val deadline = startedAtMs + timeoutMs
        var lastSequence = latestFrameRef.get()?.sequence ?: -1L
        var totalAnalysisMs = 0L
        while (SystemClock.elapsedRealtime() <= deadline) {
            val frame = latestFrameRef.get()
            if (frame != null && frame.sequence > lastSequence) {
                lastSequence = frame.sequence
                val clampedX = x.coerceIn(0, frame.pixelBuffer.width - 1)
                val clampedY = y.coerceIn(0, frame.pixelBuffer.height - 1)
                val analysisStartedAtMs = SystemClock.elapsedRealtime()
                val color = frame.pixelBuffer.sampleColor(clampedX, clampedY, jni)
                totalAnalysisMs += (SystemClock.elapsedRealtime() - analysisStartedAtMs).coerceAtLeast(0L)
                if (colorCloseEnough(color, target, tolerance)) {
                    val totalDurationMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                    val waitMs = (totalDurationMs - totalAnalysisMs).coerceAtLeast(0L)
                    stats.recordWait(waitMs)
                    return AtomicWaitPixelResult(
                        providerName = PROVIDER_NAME,
                        frameSourceType = FRAME_SOURCE_TYPE,
                        format = frame.pixelBuffer.layout,
                        bytes = frame.pixelBuffer.byteCount,
                        sequence = frame.sequence,
                        frameAcquireWaitMs = waitMs,
                        frameAnalysisMs = totalAnalysisMs,
                        matchedFrameElapsedMs = frame.capturedAtElapsedMs,
                        roiLastFrameIntervalMs = stats.lastFrameIntervalMs,
                        roiAverageFrameIntervalMs = stats.averageFrameIntervalMs(),
                        matched = true,
                        x = clampedX,
                        y = clampedY,
                        color = color,
                    )
                }
            }
            synchronized(stateLock) {
                val remainingMs = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                stateLock.wait(minOf(remainingMs, pollMs.coerceAtLeast(1L)))
            }
        }
        val lastFrame = latestFrameRef.get() ?: return null
        val totalDurationMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
        val waitMs = (totalDurationMs - totalAnalysisMs).coerceAtLeast(0L)
        stats.recordWait(waitMs)
        return AtomicWaitPixelResult(
            providerName = PROVIDER_NAME,
            frameSourceType = FRAME_SOURCE_TYPE,
            format = lastFrame.pixelBuffer.layout,
            bytes = lastFrame.pixelBuffer.byteCount,
            sequence = lastFrame.sequence,
            frameAcquireWaitMs = waitMs,
            frameAnalysisMs = totalAnalysisMs,
            matchedFrameElapsedMs = -1L,
            roiLastFrameIntervalMs = stats.lastFrameIntervalMs,
            roiAverageFrameIntervalMs = stats.averageFrameIntervalMs(),
            matched = false,
            x = null,
            y = null,
            color = null,
        )
    }

    override fun stateSnapshot(): RootVideoBridgeStateSnapshot? =
        if (!ensureSessionReady()) {
            null
        } else {
            RootVideoBridgeStateSnapshot(
                bridgeProtocol = 1,
                captureCount = stats.captureCount,
                lastCaptureMs = stats.lastCaptureDurationMs,
                averageCaptureMs = stats.averageCaptureDurationMs(),
                maxCaptureMs = stats.maxCaptureDurationMs,
                lastCopyMs = stats.lastCopyDurationMs,
                averageCopyMs = stats.averageCopyDurationMs(),
                maxCopyMs = stats.maxCopyDurationMs,
                lastFrameIntervalMs = stats.lastFrameIntervalMs,
                averageFrameIntervalMs = stats.averageFrameIntervalMs(),
                roiHitCount = stats.waitCount,
                roiLastWaitMs = stats.lastWaitDurationMs,
                roiAverageWaitMs = stats.averageWaitDurationMs(),
                roiLastFrameIntervalMs = stats.lastFrameIntervalMs,
                roiAverageFrameIntervalMs = stats.averageFrameIntervalMs(),
                roiLastCommand = "WAIT_PIXEL",
                roiLastSourceType = FRAME_SOURCE_TYPE,
                lastCommand = "WAIT_PIXEL",
                lastCommandMs = stats.lastWaitDurationMs,
            )
        }

    private fun ensureSessionReady(): Boolean {
        if (runtimeDisableReason != null) {
            return false
        }
        mirrorSession?.let { return true }
        synchronized(stateLock) {
            mirrorSession?.let { return true }
            val probe = probe()
            if (!probe.supportsReflectionCapture()) {
                return false
            }
            return runCatching {
                allowHiddenApisForSurfaceAtomic()
                val session = createSurfaceAtomicMirrorSession()
        val thread = HandlerThread("adx-surface-mirror-atomic-capture").apply { start() }
                val handler = Handler(thread.looper)
                session.imageReader.setOnImageAvailableListener({ reader ->
                    processLatestImage(reader)
                }, handler)
                captureThread = thread
                mirrorSession = session
                true
            }.getOrElse { error ->
                runtimeDisableReason = buildString {
                    append("init_failed:")
                    append(error::class.java.simpleName)
                    error.message?.takeIf { it.isNotBlank() }?.let {
                        append(':')
                        append(it.replace(' ', '_'))
                    }
                }
                Log.w("surface atomic init failed: ${error.message}")
                false
            }
        }
    }

    private fun processLatestImage(reader: ImageReader) {
        var latest: Image? = null
        try {
            while (true) {
                val image = reader.acquireLatestImage() ?: break
                latest?.close()
                latest = image
            }
            val acquired = latest ?: return
            val captureStartedAtMs = SystemClock.elapsedRealtime()
            val pixelBuffer = acquired.toSurfaceAtomicPixelBuffer(
                width = acquired.width,
                height = acquired.height,
                bufferPool = directBufferPool,
            )
            val capturedAtElapsedMs = SystemClock.elapsedRealtime()
            val previous = latestFrameRef.getAndSet(
                SurfaceAtomicFrame(
                    sequence = sequence.incrementAndGet(),
                    capturedAtElapsedMs = capturedAtElapsedMs,
                    pixelBuffer = pixelBuffer,
                )
            )
            stats.recordCapture(
                captureDurationMs = (capturedAtElapsedMs - captureStartedAtMs).coerceAtLeast(0L),
                copyDurationMs = SurfaceAtomicCopyMetricsHolder.lastCopyDurationMs.coerceAtLeast(0L),
                previousFrameAtMs = previous?.capturedAtElapsedMs,
                currentFrameAtMs = capturedAtElapsedMs,
            )
            synchronized(stateLock) {
                stateLock.notifyAll()
            }
        } catch (error: Throwable) {
            runtimeDisableReason = "capture_failed:${error::class.java.simpleName}"
            Log.w("surface atomic capture failed: ${error.message}")
        } finally {
            latest?.close()
        }
    }

    private fun probe(): SurfaceControlProbe = SurfaceControlProbe(
        sdkInt = sdkIntProvider(),
        hasSurfaceControlClass = classExistsChecker("android.view.SurfaceControl"),
        hasScreenCaptureClass = classExistsChecker("android.window.ScreenCapture"),
        hasDisplayControlClass = classExistsChecker("com.android.server.display.DisplayControl"),
        surfaceFlingerRegistered = shellCommandChecker("service list | grep -i SurfaceFlinger"),
        cmdDisplayAvailable = shellCommandChecker("cmd -l | grep -E '^display$'"),
        rootAvailable = rootRuntime.state().enabled,
    )

    private fun createSurfaceAtomicMirrorSession(sourceCrop: Rect? = null): SurfaceAtomicMirrorSession {
        val displayInfo = loadSurfaceAtomicDisplayInfo()
        val normalizedCrop = sourceCrop?.let {
            Rect(
                it.left.coerceIn(0, displayInfo.width - 1),
                it.top.coerceIn(0, displayInfo.height - 1),
                it.right.coerceIn(1, displayInfo.width),
                it.bottom.coerceIn(1, displayInfo.height),
            )
        } ?: Rect(0, 0, displayInfo.width, displayInfo.height)
        val outputWidth = normalizedCrop.width().coerceAtLeast(1)
        val outputHeight = normalizedCrop.height().coerceAtLeast(1)
        val imageReader = ImageReader.newInstance(
            outputWidth,
            outputHeight,
            PixelFormat.RGBA_8888,
            3,
        )
        val surfaceControlClass = Class.forName("android.view.SurfaceControl")
        val createDisplay = surfaceControlClass.getDeclaredMethod(
            "createDisplay",
            String::class.java,
            Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        val openTransaction = surfaceControlClass.getDeclaredMethod("openTransaction").apply { isAccessible = true }
        val closeTransaction = surfaceControlClass.getDeclaredMethod("closeTransaction").apply { isAccessible = true }
        val setDisplaySurface = surfaceControlClass.getDeclaredMethod(
            "setDisplaySurface",
            Class.forName("android.os.IBinder"),
            Surface::class.java,
        ).apply { isAccessible = true }
        val setDisplayProjection = surfaceControlClass.getDeclaredMethod(
            "setDisplayProjection",
            Class.forName("android.os.IBinder"),
            Int::class.javaPrimitiveType,
            Rect::class.java,
            Rect::class.java,
        ).apply { isAccessible = true }
        val setDisplayLayerStack = surfaceControlClass.getDeclaredMethod(
            "setDisplayLayerStack",
            Class.forName("android.os.IBinder"),
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        val destroyDisplay = surfaceControlClass.getDeclaredMethod(
            "destroyDisplay",
            Class.forName("android.os.IBinder"),
        ).apply { isAccessible = true }
        val displayToken = requireNotNull(createDisplay.invoke(null, "adx_surface_mirror_atomic", false)) {
            "SurfaceControl.createDisplay returned null"
        }
        openTransaction.invoke(null)
        try {
            setDisplaySurface.invoke(null, displayToken, imageReader.surface)
            setDisplayProjection.invoke(
                null,
                displayToken,
                displayInfo.rotation,
                normalizedCrop,
                Rect(0, 0, outputWidth, outputHeight),
            )
            setDisplayLayerStack.invoke(null, displayToken, displayInfo.layerStack)
        } finally {
            closeTransaction.invoke(null)
        }
        return SurfaceAtomicMirrorSession(
            imageReader = imageReader,
            displayToken = displayToken,
            destroyDisplay = destroyDisplay,
            width = outputWidth,
            height = outputHeight,
            frameBufferPool = directBufferPool,
        )
    }

    companion object {
        const val PROVIDER_NAME: String = "surface_control_mirror_atomic"
        const val FRAME_SOURCE_TYPE: String = "surface_control_mirror_atomic"
        const val ROI_FRAME_WAIT_TIMEOUT_MS: Long = 500L
        const val PIXEL_ROI_RADIUS_PX: Int = 16
        const val WAIT_PIXEL_ROI_RADIUS_PX: Int = 16
    }
}

private data class SurfaceAtomicFrame(
    val sequence: Long,
    val capturedAtElapsedMs: Long,
    val pixelBuffer: SurfaceAtomicPixelBuffer,
)

private data class SurfaceAtomicPixelBuffer(
    val width: Int,
    val height: Int,
    val pixelStride: Int,
    val rowStride: Int,
    val byteCount: Int,
    val layout: String,
    val directBuffer: ByteBuffer,
) {
    fun sampleColor(x: Int, y: Int, jni: JNI): RgbColor {
        val packed = if (jni.isLoaded()) {
            jni.samplePixelRgbaDirect(directBuffer, rowStride, pixelStride, x, y)
        } else {
            -1
        }
        if (packed >= 0) {
            return RgbColor(
                red = packed shr 16 and 0xFF,
                green = packed shr 8 and 0xFF,
                blue = packed and 0xFF,
            )
        }
        val duplicate = directBuffer.duplicate()
        val offset = y * rowStride + x * pixelStride
        return RgbColor(
            red = duplicate.get(offset).toInt() and 0xFF,
            green = duplicate.get(offset + 1).toInt() and 0xFF,
            blue = duplicate.get(offset + 2).toInt() and 0xFF,
        )
    }

    fun findColor(bounds: RegionBounds, target: RgbColor, tolerance: Int, jni: JNI): Triple<Int, Int, RgbColor>? {
        if (jni.isLoaded()) {
            val packed = jni.findColorRgbaDirect(
                directBuffer,
                width,
                height,
                rowStride,
                pixelStride,
                bounds.left,
                bounds.top,
                bounds.right,
                bounds.bottom,
                target.red,
                target.green,
                target.blue,
                tolerance,
                1,
                1,
            )
            if (packed != null && packed.size >= 3) {
                val color = packed[2].toInt()
                return Triple(
                    packed[0].toInt(),
                    packed[1].toInt(),
                    RgbColor(
                        red = color shr 16 and 0xFF,
                        green = color shr 8 and 0xFF,
                        blue = color and 0xFF,
                    ),
                )
            }
        }
        for (py in bounds.top..bounds.bottom) {
            for (px in bounds.left..bounds.right) {
                val color = sampleColor(px, py, jni)
                if (colorCloseEnough(color, target, tolerance)) {
                    return Triple(px, py, color)
                }
            }
        }
        return null
    }
}

private class SurfaceAtomicDirectBufferPool(
    slotCount: Int,
) {
    private val slots: Array<ByteBuffer?> = arrayOfNulls(slotCount.coerceAtLeast(2))
    private var nextSlotIndex: Int = 0

    @Synchronized
    fun acquire(minCapacity: Int): ByteBuffer {
        val slotIndex = nextSlotIndex
        nextSlotIndex = (nextSlotIndex + 1) % slots.size
        val current = slots[slotIndex]
        val buffer = if (current == null || current.capacity() < minCapacity) {
            ByteBuffer.allocateDirect(minCapacity).also { slots[slotIndex] = it }
        } else {
            current
        }
        buffer.clear()
        buffer.limit(minCapacity)
        return buffer
    }
}

private class SurfaceAtomicStats {
    @Volatile var captureCount: Long = 0L
    @Volatile var lastCaptureDurationMs: Long = -1L
    @Volatile var totalCaptureDurationMs: Long = 0L
    @Volatile var maxCaptureDurationMs: Long = -1L
    @Volatile var lastCopyDurationMs: Long = -1L
    @Volatile var totalCopyDurationMs: Long = 0L
    @Volatile var maxCopyDurationMs: Long = -1L
    @Volatile var lastFrameIntervalMs: Long = -1L
    @Volatile var totalFrameIntervalMs: Long = 0L
    @Volatile var waitCount: Long = 0L
    @Volatile var lastWaitDurationMs: Long = -1L
    @Volatile var totalWaitDurationMs: Long = 0L

    @Synchronized
    fun recordCapture(captureDurationMs: Long, copyDurationMs: Long, previousFrameAtMs: Long?, currentFrameAtMs: Long) {
        captureCount += 1L
        lastCaptureDurationMs = captureDurationMs
        totalCaptureDurationMs += captureDurationMs
        maxCaptureDurationMs = maxOf(maxCaptureDurationMs, captureDurationMs)
        lastCopyDurationMs = copyDurationMs
        totalCopyDurationMs += copyDurationMs
        maxCopyDurationMs = maxOf(maxCopyDurationMs, copyDurationMs)
        previousFrameAtMs?.let {
            val interval = (currentFrameAtMs - it).coerceAtLeast(0L)
            lastFrameIntervalMs = interval
            totalFrameIntervalMs += interval
        }
    }

    @Synchronized
    fun recordWait(waitMs: Long) {
        waitCount += 1L
        lastWaitDurationMs = waitMs
        totalWaitDurationMs += waitMs
    }

    fun averageCaptureDurationMs(): Long =
        if (captureCount <= 0L) -1L else totalCaptureDurationMs / captureCount

    fun averageCopyDurationMs(): Long =
        if (captureCount <= 0L) -1L else totalCopyDurationMs / captureCount

    fun averageFrameIntervalMs(): Long =
        if (captureCount <= 1L) -1L else totalFrameIntervalMs / (captureCount - 1L)

    fun averageWaitDurationMs(): Long =
        if (waitCount <= 0L) -1L else totalWaitDurationMs / waitCount
}

private data class SurfaceAtomicRoiSessionConfig(
    val centerX: Int,
    val centerY: Int,
    val radiusPx: Int,
    val crop: Rect,
)

private data class SurfaceAtomicPointFrameSample(
    val sequence: Long,
    val x: Int,
    val y: Int,
    val color: RgbColor,
    val bytes: Int,
    val format: String,
    val frameSourceType: String,
)

private data class SurfaceAtomicWaitPointColorResult(
    val sequence: Long,
    val matched: Boolean,
    val x: Int?,
    val y: Int?,
    val color: RgbColor?,
    val bytes: Int,
    val format: String,
    val frameSourceType: String,
    val frameAcquireWaitMs: Long,
    val frameAnalysisMs: Long,
    val matchedFrameElapsedMs: Long,
    val roiLastFrameIntervalMs: Long,
    val roiAverageFrameIntervalMs: Long,
)

private class SurfaceAtomicRoiSessionController(
    private val stats: SurfaceAtomicStats,
    private val jni: JNI,
    private val frameSourceType: String,
    private val sessionFactory: (Rect?) -> SurfaceAtomicMirrorSession,
) {
    private var config: SurfaceAtomicRoiSessionConfig? = null
    private var session: SurfaceAtomicMirrorSession? = null
    private var sequence: Long = 0L
    private var previousFrameAtMs: Long = -1L
    private var lastFrameIntervalMs: Long = -1L
    private var totalFrameIntervalMs: Long = 0L
    private var frameIntervalCount: Long = 0L

    @Synchronized
    fun acquirePointFrame(x: Int, y: Int, radiusPx: Int, timeoutMs: Long): SurfaceAtomicPointFrameSample? {
        val configured = ensureSession(x, y, radiusPx) ?: return null
        val acquired = session?.acquireNextPixelBuffer(timeoutMs) ?: return null
        recordFrameArrival(acquired.acquiredAtElapsedMs)
        sequence += 1L
        val pixelBuffer = acquired.pixelBuffer
        val localX = (x - configured.crop.left).coerceIn(0, pixelBuffer.width - 1)
        val localY = (y - configured.crop.top).coerceIn(0, pixelBuffer.height - 1)
        val color = pixelBuffer.sampleColor(localX, localY, jni)
        return SurfaceAtomicPointFrameSample(
            sequence = sequence,
            x = localX + configured.crop.left,
            y = localY + configured.crop.top,
            color = color,
            bytes = pixelBuffer.byteCount,
            format = pixelBuffer.layout,
            frameSourceType = frameSourceType,
        )
    }

    @Synchronized
    fun waitPointColor(
        x: Int,
        y: Int,
        target: RgbColor,
        tolerance: Int,
        timeoutMs: Long,
        radiusPx: Int,
    ): SurfaceAtomicWaitPointColorResult? {
        val configured = ensureSession(x, y, radiusPx) ?: return null
        val startedAtMs = SystemClock.elapsedRealtime()
        var totalAnalysisMs = 0L
        while (SystemClock.elapsedRealtime() - startedAtMs <= timeoutMs) {
            val remainingMs = (timeoutMs - (SystemClock.elapsedRealtime() - startedAtMs)).coerceAtLeast(1L)
            val acquired = session?.acquireNextPixelBuffer(remainingMs) ?: break
            recordFrameArrival(acquired.acquiredAtElapsedMs)
            sequence += 1L
            val pixelBuffer = acquired.pixelBuffer
            val localX = (x - configured.crop.left).coerceIn(0, pixelBuffer.width - 1)
            val localY = (y - configured.crop.top).coerceIn(0, pixelBuffer.height - 1)
            val analysisStartedAtMs = SystemClock.elapsedRealtime()
            val color = pixelBuffer.sampleColor(localX, localY, jni)
            totalAnalysisMs += (SystemClock.elapsedRealtime() - analysisStartedAtMs).coerceAtLeast(0L)
            if (colorCloseEnough(color, target, tolerance)) {
                val durationMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                val waitMs = (durationMs - totalAnalysisMs).coerceAtLeast(0L)
                stats.recordWait(waitMs)
                return SurfaceAtomicWaitPointColorResult(
                    sequence = sequence,
                    matched = true,
                    x = localX + configured.crop.left,
                    y = localY + configured.crop.top,
                    color = color,
                    bytes = pixelBuffer.byteCount,
                    format = pixelBuffer.layout,
                    frameSourceType = frameSourceType,
                    frameAcquireWaitMs = waitMs,
                    frameAnalysisMs = totalAnalysisMs,
                    matchedFrameElapsedMs = acquired.acquiredAtElapsedMs,
                    roiLastFrameIntervalMs = lastFrameIntervalMs,
                    roiAverageFrameIntervalMs = averageFrameIntervalMs(),
                )
            }
        }
        return null
    }

    @Synchronized
    fun close() {
        session?.close()
        session = null
        config = null
    }

    private fun ensureSession(x: Int, y: Int, radiusPx: Int): SurfaceAtomicRoiSessionConfig? {
        val displayInfo = loadSurfaceAtomicDisplayInfo()
        val crop = Rect(
            (x - radiusPx).coerceIn(0, displayInfo.width - 1),
            (y - radiusPx).coerceIn(0, displayInfo.height - 1),
            (x + radiusPx + 1).coerceIn(1, displayInfo.width),
            (y + radiusPx + 1).coerceIn(1, displayInfo.height),
        )
        val nextConfig = SurfaceAtomicRoiSessionConfig(
            centerX = x,
            centerY = y,
            radiusPx = radiusPx,
            crop = crop,
        )
        if (config == nextConfig && session != null) {
            return nextConfig
        }
        runCatching { session?.close() }
        session = runCatching {
            sessionFactory(crop)
        }.getOrNull()
        config = session?.let { nextConfig }
        previousFrameAtMs = -1L
        lastFrameIntervalMs = -1L
        totalFrameIntervalMs = 0L
        frameIntervalCount = 0L
        return config
    }

    private fun recordFrameArrival(nowMs: Long) {
        if (previousFrameAtMs >= 0L) {
            lastFrameIntervalMs = (nowMs - previousFrameAtMs).coerceAtLeast(0L)
            totalFrameIntervalMs += lastFrameIntervalMs
            frameIntervalCount += 1L
        }
        previousFrameAtMs = nowMs
    }

    private fun averageFrameIntervalMs(): Long =
        if (frameIntervalCount <= 0L) -1L else totalFrameIntervalMs / frameIntervalCount
}

private data class SurfaceAtomicDisplayInfoSnapshot(
    val width: Int,
    val height: Int,
    val rotation: Int,
    val layerStack: Int,
)

private class SurfaceAtomicMirrorSession(
    val imageReader: ImageReader,
    private val displayToken: Any,
    private val destroyDisplay: java.lang.reflect.Method,
    private val width: Int,
    private val height: Int,
    private val frameBufferPool: SurfaceAtomicDirectBufferPool,
) : AutoCloseable {
    fun acquireNextPixelBuffer(timeoutMs: Long): SurfaceAtomicAcquiredFrame? {
        val waitDeadlineMs = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() <= waitDeadlineMs) {
            val image = imageReader.acquireLatestImage()
            if (image != null) {
                val acquiredAtElapsedMs = SystemClock.elapsedRealtime()
                return SurfaceAtomicAcquiredFrame(
                    pixelBuffer = image.toSurfaceAtomicPixelBuffer(
                        width = width,
                        height = height,
                        bufferPool = frameBufferPool,
                    ),
                    acquiredAtElapsedMs = acquiredAtElapsedMs,
                )
            }
            LockSupport.parkNanos(IMAGE_POLL_INTERVAL_NS)
        }
        return null
    }

    override fun close() {
        runCatching { destroyDisplay.invoke(null, displayToken) }
        imageReader.close()
    }

    private companion object {
        const val IMAGE_POLL_INTERVAL_NS: Long = 1_000_000L
    }
}

private data class SurfaceAtomicAcquiredFrame(
    val pixelBuffer: SurfaceAtomicPixelBuffer,
    val acquiredAtElapsedMs: Long,
)

private fun allowHiddenApisForSurfaceAtomic() {
    runCatching {
        val vmRuntimeClass = Class.forName("dalvik.system.VMRuntime")
        val getRuntime = vmRuntimeClass.getDeclaredMethod("getRuntime").apply { isAccessible = true }
        val setHiddenApiExemptions = vmRuntimeClass.getDeclaredMethod(
            "setHiddenApiExemptions",
            Array<String>::class.java,
        ).apply { isAccessible = true }
        val runtime = getRuntime.invoke(null)
        setHiddenApiExemptions.invoke(runtime, arrayOf("L"))
    }
}

private fun loadSurfaceAtomicDisplayInfo(): SurfaceAtomicDisplayInfoSnapshot {
    val displayManagerGlobalClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
    val getInstance = displayManagerGlobalClass.getDeclaredMethod("getInstance").apply { isAccessible = true }
    val getDisplayInfo = displayManagerGlobalClass.getDeclaredMethod(
        "getDisplayInfo",
        Int::class.javaPrimitiveType,
    ).apply { isAccessible = true }
    val global = getInstance.invoke(null)
    val displayInfo = getDisplayInfo.invoke(global, 0) ?: error("DisplayInfo unavailable")
    val infoClass = displayInfo.javaClass
    return SurfaceAtomicDisplayInfoSnapshot(
        width = infoClass.getDeclaredField("logicalWidth").apply { isAccessible = true }.getInt(displayInfo),
        height = infoClass.getDeclaredField("logicalHeight").apply { isAccessible = true }.getInt(displayInfo),
        rotation = infoClass.getDeclaredField("rotation").apply { isAccessible = true }.getInt(displayInfo),
        layerStack = infoClass.getDeclaredField("layerStack").apply { isAccessible = true }.getInt(displayInfo),
    )
}

private fun Image.toSurfaceAtomicPixelBuffer(
    width: Int,
    height: Int,
    bufferPool: SurfaceAtomicDirectBufferPool,
): SurfaceAtomicPixelBuffer {
    val plane = planes.firstOrNull() ?: error("Image has no planes")
    val source = plane.buffer.duplicate()
    source.position(0)
    val copyStartedAtMs = SystemClock.elapsedRealtime()
    val directBuffer = bufferPool.acquire(source.remaining())
    return try {
        directBuffer.put(source)
        directBuffer.position(0)
        SurfaceAtomicPixelBuffer(
            width = width,
            height = height,
            pixelStride = plane.pixelStride,
            rowStride = plane.rowStride,
            byteCount = directBuffer.limit(),
            layout = "rgba_8888",
            directBuffer = directBuffer,
        )
    } finally {
        SurfaceAtomicCopyMetricsHolder.lastCopyDurationMs =
            (SystemClock.elapsedRealtime() - copyStartedAtMs).coerceAtLeast(0L)
        close()
    }
}

private object SurfaceAtomicCopyMetricsHolder {
    @Volatile
    var lastCopyDurationMs: Long = -1L
}

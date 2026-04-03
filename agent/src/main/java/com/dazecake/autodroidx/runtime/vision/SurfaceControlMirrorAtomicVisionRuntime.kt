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
        displayInfoProvider = ::currentDisplayInfo,
    )
    private val sequence = AtomicLong(0L)

    @Volatile
    private var runtimeDisableReason: String? = null

    @Volatile
    private var cachedDisplayInfo: CachedSurfaceAtomicDisplayInfo? = null

    @Volatile
    private var captureThread: HandlerThread? = null

    @Volatile
    private var mirrorSession: SurfaceAtomicMirrorSession? = null

    override fun isAvailable(): Boolean {
        if (runtimeDisableReason != null) {
            return false
        }
        val probe = probe()
        return probe.supportsReflectionCapture()
    }

    private fun currentDisplayInfo(): SurfaceAtomicDisplayInfoSnapshot =
        cachedDisplayInfo
            ?.takeIf { !it.isExpired() }
            ?.snapshot
            ?: loadSurfaceAtomicDisplayInfo().also { snapshot ->
                cachedDisplayInfo = CachedSurfaceAtomicDisplayInfo(
                    snapshot = snapshot,
                    checkedAtElapsedMs = SystemClock.elapsedRealtime(),
                )
            }

    override fun samplePixel(x: Int, y: Int): AtomicPixelSampleResult? {
        if (!ensureCaptureAvailable()) {
            return null
        }
        if (!ensureSessionReady()) {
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
            return null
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
        strategy: String?,
    ): AtomicWaitPixelResult? {
        if (!ensureCaptureAvailable()) {
            return null
        }
        val normalizedStrategy = normalizeAtomicWaitStrategy(strategy)
        if (normalizedStrategy == ATOMIC_WAIT_STRATEGY_ROI) {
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
                    matchedFrameListenerElapsedMs = roi.matchedFrameListenerElapsedMs,
                    matchedFrameSampledElapsedMs = roi.matchedFrameSampledElapsedMs,
                    resultReturnedElapsedMs = roi.resultReturnedElapsedMs,
                    roiPreWaitMs = roi.roiPreWaitMs,
                    roiSessionBuildMs = roi.roiSessionBuildMs,
                    roiSessionReused = roi.roiSessionReused,
                    roiLastFrameIntervalMs = roi.roiLastFrameIntervalMs,
                    roiAverageFrameIntervalMs = roi.roiAverageFrameIntervalMs,
                    matched = roi.matched,
                    x = roi.x,
                    y = roi.y,
                    color = roi.color,
                )
            }
            return AtomicWaitPixelResult(
                providerName = PROVIDER_NAME,
                frameSourceType = "${FRAME_SOURCE_TYPE}_roi",
                format = "rgba_8888",
                bytes = -1,
                sequence = -1L,
                frameAcquireWaitMs = timeoutMs,
                frameAnalysisMs = 0L,
                matchedFrameElapsedMs = -1L,
                matchedFrameListenerElapsedMs = -1L,
                matchedFrameSampledElapsedMs = -1L,
                resultReturnedElapsedMs = -1L,
                roiPreWaitMs = -1L,
                roiSessionBuildMs = -1L,
                roiSessionReused = false,
                roiLastFrameIntervalMs = roiSessionController.lastFrameIntervalMs(),
                roiAverageFrameIntervalMs = roiSessionController.averageFrameIntervalMsSnapshot(),
                matched = false,
                x = null,
                y = null,
                color = null,
            )
        }
        if (!ensureSessionReady()) {
            return null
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
                        frameSourceType = "${FRAME_SOURCE_TYPE}_full_frame",
                        format = frame.pixelBuffer.layout,
                        bytes = frame.pixelBuffer.byteCount,
                        sequence = frame.sequence,
                        frameAcquireWaitMs = waitMs,
                        frameAnalysisMs = totalAnalysisMs,
                        matchedFrameElapsedMs = frame.capturedAtElapsedMs,
                        matchedFrameListenerElapsedMs = -1L,
                        matchedFrameSampledElapsedMs = -1L,
                        resultReturnedElapsedMs = SystemClock.elapsedRealtime(),
                        roiPreWaitMs = -1L,
                        roiSessionBuildMs = -1L,
                        roiSessionReused = false,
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
            frameSourceType = "${FRAME_SOURCE_TYPE}_full_frame",
            format = lastFrame.pixelBuffer.layout,
            bytes = lastFrame.pixelBuffer.byteCount,
            sequence = lastFrame.sequence,
            frameAcquireWaitMs = waitMs,
            frameAnalysisMs = totalAnalysisMs,
            matchedFrameElapsedMs = -1L,
            matchedFrameListenerElapsedMs = -1L,
            matchedFrameSampledElapsedMs = -1L,
            resultReturnedElapsedMs = SystemClock.elapsedRealtime(),
            roiPreWaitMs = -1L,
            roiSessionBuildMs = -1L,
            roiSessionReused = false,
            roiLastFrameIntervalMs = stats.lastFrameIntervalMs,
            roiAverageFrameIntervalMs = stats.averageFrameIntervalMs(),
            matched = false,
            x = null,
            y = null,
            color = null,
        )
    }

    override fun stateSnapshot(): RootVideoBridgeStateSnapshot? =
        if (!ensureCaptureAvailable()) {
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

    override fun measureFullFrameAcquireMs(): Long? {
        if (!ensureCaptureAvailable()) {
            return null
        }
        return runCatching {
            allowHiddenApisForSurfaceAtomic()
            val measurementLock = Object()
            var measuredNativeMs: Long? = null
            val session = createSurfaceAtomicMirrorSession(
                onImageAvailableListener = { reader ->
                    var latest: Image? = null
                    try {
                        while (true) {
                            val image = reader.acquireLatestImage() ?: break
                            latest?.close()
                            latest = image
                        }
                        val acquired = latest ?: return@createSurfaceAtomicMirrorSession
                        acquired.toSurfaceAtomicPixelBuffer(
                            width = acquired.width,
                            height = acquired.height,
                            bufferPool = directBufferPool,
                        )
                        synchronized(measurementLock) {
                            measuredNativeMs = SurfaceAtomicCopyMetricsHolder.lastCopyDurationMs
                                .takeIf { it >= 0L }
                            measurementLock.notifyAll()
                        }
                    } finally {
                        latest?.close()
                    }
                }
            )
            try {
                val deadline = SystemClock.elapsedRealtime() + ROI_FRAME_WAIT_TIMEOUT_MS
                synchronized(measurementLock) {
                    while (measuredNativeMs == null && SystemClock.elapsedRealtime() <= deadline) {
                        val remainingMs = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                        measurementLock.wait(remainingMs)
                    }
                }
            } finally {
                session.close()
            }
            measuredNativeMs
        }.getOrNull()
    }

    private fun ensureCaptureAvailable(): Boolean {
        if (runtimeDisableReason != null) {
            return false
        }
        val probe = probe()
        return probe.supportsReflectionCapture()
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
                val session = createSurfaceAtomicMirrorSession(onImageAvailableListener = ::processLatestImage)
                captureThread = session.listenerThread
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

    private fun createSurfaceAtomicMirrorSession(
        sourceCrop: Rect? = null,
        onImageAvailableListener: ((ImageReader) -> Unit)? = null,
        pointSample: SurfaceAtomicPointSampleConfig? = null,
    ): SurfaceAtomicMirrorSession {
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
        val listenerThread = HandlerThread(
            if (sourceCrop == null) "adx-surface-mirror-atomic-image" else "adx-surface-mirror-atomic-roi-image"
        ).apply { start() }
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
            listenerThread = listenerThread,
            onImageAvailableListener = onImageAvailableListener,
            pointSample = pointSample,
        )
    }

    companion object {
        const val PROVIDER_NAME: String = "surface_control_mirror_atomic"
        const val FRAME_SOURCE_TYPE: String = "surface_control_mirror_atomic"
        const val ROI_FRAME_WAIT_TIMEOUT_MS: Long = 500L
        const val PIXEL_ROI_RADIUS_PX: Int = 4
        const val WAIT_PIXEL_ROI_RADIUS_PX: Int = 4
    }
}

private data class SurfaceAtomicFrame(
    val sequence: Long,
    val capturedAtElapsedMs: Long,
    val pixelBuffer: SurfaceAtomicPixelBuffer,
)

private data class SurfaceAtomicPointSampleConfig(
    val localX: Int,
    val localY: Int,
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
    val acquiredAtElapsedMs: Long,
    val listenerReceivedAtElapsedMs: Long,
    val sampledAtElapsedMs: Long,
    val publishedAtElapsedMs: Long,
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
    val matchedFrameListenerElapsedMs: Long,
    val matchedFrameSampledElapsedMs: Long,
    val resultReturnedElapsedMs: Long,
    val roiPreWaitMs: Long,
    val roiSessionBuildMs: Long,
    val roiSessionReused: Boolean,
    val roiLastFrameIntervalMs: Long,
    val roiAverageFrameIntervalMs: Long,
)

private class SurfaceAtomicRoiSessionController(
    private val stats: SurfaceAtomicStats,
    private val jni: JNI,
    private val frameSourceType: String,
    private val sessionFactory: (Rect?) -> SurfaceAtomicMirrorSession,
    private val displayInfoProvider: () -> SurfaceAtomicDisplayInfoSnapshot,
) {
    private var config: SurfaceAtomicRoiSessionConfig? = null
    private var session: SurfaceAtomicMirrorSession? = null
    private var sequence: Long = 0L
    private var previousFrameAtMs: Long = -1L
    private var lastFrameIntervalMs: Long = -1L
    private var totalFrameIntervalMs: Long = 0L
    private var frameIntervalCount: Long = 0L
    private var lastSessionBuildMs: Long = -1L
    private var lastSessionReused: Boolean = false

    @Synchronized
    fun acquirePointFrame(x: Int, y: Int, radiusPx: Int, timeoutMs: Long): SurfaceAtomicPointFrameSample? {
        val configured = ensureSession(x, y, radiusPx) ?: return null
        val acquired = session?.acquireNextPointFrame(timeoutMs) ?: return null
        recordFrameArrival(acquired.acquiredAtElapsedMs)
        return SurfaceAtomicPointFrameSample(
            sequence = acquired.sequence,
            x = acquired.x + configured.crop.left,
            y = acquired.y + configured.crop.top,
            color = acquired.color,
            bytes = acquired.bytes,
            format = acquired.format,
            frameSourceType = frameSourceType,
            acquiredAtElapsedMs = acquired.acquiredAtElapsedMs,
            listenerReceivedAtElapsedMs = acquired.listenerReceivedAtElapsedMs,
            sampledAtElapsedMs = acquired.sampledAtElapsedMs,
            publishedAtElapsedMs = acquired.publishedAtElapsedMs,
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
        val callStartedAtMs = SystemClock.elapsedRealtime()
        val configured = ensureSession(x, y, radiusPx) ?: return null
        val startedAtMs = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - startedAtMs <= timeoutMs) {
            val remainingMs = (timeoutMs - (SystemClock.elapsedRealtime() - startedAtMs)).coerceAtLeast(1L)
            val acquired = session?.acquireNextPointFrame(remainingMs) ?: break
            recordFrameArrival(acquired.acquiredAtElapsedMs)
            if (colorCloseEnough(acquired.color, target, tolerance)) {
                val durationMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                val waitMs = durationMs.coerceAtLeast(0L)
                stats.recordWait(waitMs)
                return SurfaceAtomicWaitPointColorResult(
                    sequence = acquired.sequence,
                    matched = true,
                    x = acquired.x + configured.crop.left,
                    y = acquired.y + configured.crop.top,
                    color = acquired.color,
                    bytes = acquired.bytes,
                    format = acquired.format,
                    frameSourceType = frameSourceType,
                    frameAcquireWaitMs = waitMs,
                    frameAnalysisMs = 0L,
                    matchedFrameElapsedMs = acquired.acquiredAtElapsedMs,
                    matchedFrameListenerElapsedMs = acquired.listenerReceivedAtElapsedMs,
                    matchedFrameSampledElapsedMs = acquired.sampledAtElapsedMs,
                    resultReturnedElapsedMs = SystemClock.elapsedRealtime(),
                    roiPreWaitMs = (startedAtMs - callStartedAtMs).coerceAtLeast(0L),
                    roiSessionBuildMs = lastSessionBuildMs,
                    roiSessionReused = lastSessionReused,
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
        val displayInfo = displayInfoProvider()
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
            lastSessionBuildMs = 0L
            lastSessionReused = true
            return nextConfig
        }
        val rebuildStartedAtMs = SystemClock.elapsedRealtime()
        runCatching { session?.close() }
        val localX = (x - crop.left).coerceIn(0, crop.width().coerceAtLeast(1) - 1)
        val localY = (y - crop.top).coerceIn(0, crop.height().coerceAtLeast(1) - 1)
        session = runCatching {
            sessionFactory(crop).also { created ->
                created.updatePointSampleConfig(
                    SurfaceAtomicPointSampleConfig(
                        localX = localX,
                        localY = localY,
                    )
                )
            }
        }.getOrNull()
        config = session?.let { nextConfig }
        lastSessionBuildMs = (SystemClock.elapsedRealtime() - rebuildStartedAtMs).coerceAtLeast(0L)
        lastSessionReused = false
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

    @Synchronized
    fun lastFrameIntervalMs(): Long = lastFrameIntervalMs

    @Synchronized
    fun averageFrameIntervalMsSnapshot(): Long = averageFrameIntervalMs()
}

private data class SurfaceAtomicDisplayInfoSnapshot(
    val width: Int,
    val height: Int,
    val rotation: Int,
    val layerStack: Int,
)

private data class CachedSurfaceAtomicDisplayInfo(
    val snapshot: SurfaceAtomicDisplayInfoSnapshot,
    val checkedAtElapsedMs: Long,
) {
    fun isExpired(nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
        nowMs - checkedAtElapsedMs > DISPLAY_INFO_CACHE_TTL_MS

    private companion object {
        const val DISPLAY_INFO_CACHE_TTL_MS: Long = 60_000L
    }
}

private class SurfaceAtomicMirrorSession(
    val imageReader: ImageReader,
    private val displayToken: Any,
    private val destroyDisplay: java.lang.reflect.Method,
    private val width: Int,
    private val height: Int,
    private val frameBufferPool: SurfaceAtomicDirectBufferPool,
    val listenerThread: HandlerThread,
    private val onImageAvailableListener: ((ImageReader) -> Unit)?,
    pointSample: SurfaceAtomicPointSampleConfig?,
) : AutoCloseable {
    private val frameLock = Object()
    private val lifecycleLock = Object()
    private var latestFrame: SessionFrameHolder? = null
    private var latestPointFrame: SessionPointFrameHolder? = null
    private var lastConsumedSequence: Long = -1L
    private var lastConsumedPointSequence: Long = -1L
    @Volatile
    private var pointSampleConfig: SurfaceAtomicPointSampleConfig? = pointSample
    @Volatile
    private var closed: Boolean = false

    init {
        val handler = Handler(listenerThread.looper)
        imageReader.setOnImageAvailableListener(
            listener@{ reader ->
                synchronized(lifecycleLock) {
                    if (closed) {
                        return@listener
                    }
                    onImageAvailableListener?.invoke(reader) ?: processAvailableImageLocked(reader)
                }
            },
            handler,
        )
    }

    fun acquireNextPixelBuffer(timeoutMs: Long): SurfaceAtomicAcquiredFrame? {
        val deadlineMs = SystemClock.elapsedRealtime() + timeoutMs
        synchronized(frameLock) {
            while (SystemClock.elapsedRealtime() <= deadlineMs) {
                val current = latestFrame
                if (current != null && current.sequence > lastConsumedSequence) {
                    lastConsumedSequence = current.sequence
                    return current.frame
                }
                val remainingMs = (deadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                frameLock.wait(remainingMs)
            }
        }
        return null
    }

    fun updatePointSampleConfig(config: SurfaceAtomicPointSampleConfig) {
        pointSampleConfig = config
    }

    fun acquireNextPointFrame(timeoutMs: Long): SurfaceAtomicPointFrameSample? {
        val deadlineMs = SystemClock.elapsedRealtime() + timeoutMs
        synchronized(frameLock) {
            while (SystemClock.elapsedRealtime() <= deadlineMs) {
                val current = latestPointFrame
                if (current != null && current.sequence > lastConsumedPointSequence) {
                    lastConsumedPointSequence = current.sequence
                    return current.frame
                }
                val remainingMs = (deadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                frameLock.wait(remainingMs)
            }
        }
        return null
    }

    private fun processAvailableImageLocked(reader: ImageReader) {
        val listenerReceivedAtElapsedMs = SystemClock.elapsedRealtime()
        var latestImage: Image? = null
        try {
            while (true) {
                val image = reader.acquireLatestImage() ?: break
                latestImage?.close()
                latestImage = image
            }
            val image = latestImage ?: return
            val acquiredAtElapsedMs = SystemClock.elapsedRealtime()
            val pointSample = pointSampleConfig
            val pointFrame = pointSample?.let {
                runCatching {
                    image.toSurfaceAtomicPointFrameSample(
                        sampleX = it.localX,
                        sampleY = it.localY,
                        sequence = (latestPointFrame?.sequence ?: 0L) + 1L,
                        frameSourceType = "${SurfaceControlMirrorAtomicVisionRuntime.FRAME_SOURCE_TYPE}_roi",
                        acquiredAtElapsedMs = acquiredAtElapsedMs,
                        listenerReceivedAtElapsedMs = listenerReceivedAtElapsedMs,
                    )
                }.onFailure { error ->
                    Log.w("surface atomic roi sample dropped: ${error.message}")
                }.getOrNull()
            }
            val frame = if (pointSample == null) {
                SurfaceAtomicAcquiredFrame(
                    pixelBuffer = image.toSurfaceAtomicPixelBuffer(
                        width = width,
                        height = height,
                        bufferPool = frameBufferPool,
                    ),
                    acquiredAtElapsedMs = acquiredAtElapsedMs,
                )
            } else {
                null
            }
            synchronized(frameLock) {
                frame?.let {
                    latestFrame = SessionFrameHolder(
                        sequence = (latestFrame?.sequence ?: 0L) + 1L,
                        frame = it,
                    )
                }
                pointFrame?.let {
                    latestPointFrame = SessionPointFrameHolder(
                        sequence = it.sequence,
                        frame = it.copy(publishedAtElapsedMs = SystemClock.elapsedRealtime()),
                    )
                }
                frameLock.notifyAll()
            }
        } finally {
            latestImage?.close()
        }
    }

    override fun close() {
        synchronized(lifecycleLock) {
            if (closed) {
                return
            }
            closed = true
            runCatching { imageReader.setOnImageAvailableListener(null, null) }
            runCatching { destroyDisplay.invoke(null, displayToken) }
            runCatching { imageReader.close() }
        }
        runCatching { listenerThread.quitSafely() }
    }
}

private data class SurfaceAtomicAcquiredFrame(
    val pixelBuffer: SurfaceAtomicPixelBuffer,
    val acquiredAtElapsedMs: Long,
)

private data class SessionFrameHolder(
    val sequence: Long,
    val frame: SurfaceAtomicAcquiredFrame,
)

private data class SessionPointFrameHolder(
    val sequence: Long,
    val frame: SurfaceAtomicPointFrameSample,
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

private fun Image.toSurfaceAtomicPointFrameSample(
    sampleX: Int,
    sampleY: Int,
    sequence: Long,
    frameSourceType: String,
    acquiredAtElapsedMs: Long,
    listenerReceivedAtElapsedMs: Long,
): SurfaceAtomicPointFrameSample {
    val plane = planes.firstOrNull() ?: error("Image has no planes")
    val buffer = plane.buffer.duplicate().apply { position(0) }
    val clampedX = sampleX.coerceIn(0, width.coerceAtLeast(1) - 1)
    val clampedY = sampleY.coerceIn(0, height.coerceAtLeast(1) - 1)
    val sampleStartedAtElapsedMs = SystemClock.elapsedRealtime()
    val offset = clampedY * plane.rowStride + clampedX * plane.pixelStride
    val color = RgbColor(
        red = buffer.get(offset).toInt() and 0xFF,
        green = buffer.get(offset + 1).toInt() and 0xFF,
        blue = buffer.get(offset + 2).toInt() and 0xFF,
    )
    val sampledAtElapsedMs = SystemClock.elapsedRealtime()
    return SurfaceAtomicPointFrameSample(
        sequence = sequence,
        x = clampedX,
        y = clampedY,
        color = color,
        bytes = plane.buffer.remaining(),
        format = "rgba_8888",
        frameSourceType = frameSourceType,
        acquiredAtElapsedMs = acquiredAtElapsedMs,
        listenerReceivedAtElapsedMs = listenerReceivedAtElapsedMs,
        sampledAtElapsedMs = sampledAtElapsedMs,
        publishedAtElapsedMs = sampledAtElapsedMs,
    )
}

private object SurfaceAtomicCopyMetricsHolder {
    @Volatile
    var lastCopyDurationMs: Long = -1L
}

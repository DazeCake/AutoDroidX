package com.dazecake.autodroidx.runtime.vision

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.view.Surface
import com.dazecake.autodroidx.runtime.root.RootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import java.lang.reflect.Modifier

class SurfaceControlFrameSourceRuntime(
    private val shell: ShellCommandExecutor,
    private val rootRuntime: RootRuntime,
    private val captureBridge: SurfaceControlCaptureBridge = ReflectionSurfaceControlCaptureBridge(),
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
) : FrameSourceRuntime, StreamCapableFrameSourceRuntime {
    @Volatile
    private var runtimeDisableReason: String? = null
    @Volatile
    private var lastCaptureMode: String? = null

    override fun state(): FrameSourceState {
        val probe = probe()
        return FrameSourceState(
            enabled = probe.supportsReflectionCapture() && runtimeDisableReason == null,
            providerName = "surface_control_frame_source",
            detail = probe.toDetailString(
                runtimeDisableReason = runtimeDisableReason,
                lastCaptureMode = lastCaptureMode,
            ),
        )
    }

    override fun captureFrame(): CapturedFrame? {
        if (runtimeDisableReason != null) {
            return null
        }
        val probe = probe()
        if (!probe.supportsReflectionCapture()) {
            return null
        }

        val result = captureWithTimeout(probe) ?: return null
        lastCaptureMode = result.captureMode
        return CapturedFrame(
            providerName = "surface_control",
            remotePath = null,
            format = result.pixelBuffer.layout,
            bytes = result.bytes,
            frameSourceType = "surface_control_reflection",
            pixelBuffer = result.pixelBuffer,
        )
    }

    override fun onStreamSessionStart() {
        if (runtimeDisableReason != null) {
            return
        }
        val probe = probe()
        if (!probe.supportsReflectionCapture()) {
            return
        }
        val started = runCatching {
            captureBridge.onStreamSessionStart(probe)
            true
        }.getOrElse { error ->
            val detail = buildString {
                append("stream_session_init_failed:")
                append(error::class.java.simpleName)
                error.message?.takeIf { it.isNotBlank() }?.let {
                    append(':')
                    append(it.replace(' ', '_'))
                }
            }
            runtimeDisableReason = detail
            false
        }
        if (!started) {
            runtimeDisableReason = runtimeDisableReason ?: "stream_session_init_failed"
        }
    }

    override fun onStreamSessionStop() {
        captureBridge.onStreamSessionStop()
    }

    private fun captureWithTimeout(probe: SurfaceControlProbe): SurfaceControlCaptureResult? {
        var result: SurfaceControlCaptureResult? = null
        var completed = false
        val worker = Thread(
            {
                result = captureBridge.capture(probe)
                completed = true
            },
            "adx_surface_control_capture",
        ).apply { isDaemon = true }
        worker.start()
        worker.join(CAPTURE_TIMEOUT_MS)
        if (!completed) {
            runtimeDisableReason = "capture_timeout"
            return null
        }
        return result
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

    private companion object {
        const val CAPTURE_TIMEOUT_MS: Long = 300
    }
}

class SurfaceControlNativeSnapshotFrameSourceRuntime(
    private val shell: ShellCommandExecutor,
    private val rootRuntime: RootRuntime,
    private val captureBridge: SurfaceControlCaptureBridge = ReflectionSurfaceControlCaptureBridge(),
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
) : FrameSourceRuntime, RegionCapableFrameSourceRuntime {
    @Volatile
    private var lastStrategy: String? = null
    @Volatile
    private var lastCaptureDurationMs: Long = -1L
    @Volatile
    private var captureCount: Long = 0L

    override fun state(): FrameSourceState {
        val probe = probe()
        return FrameSourceState(
            enabled = probe.supportsReflectionCapture(),
            providerName = "surface_control_native_snapshot",
            detail = buildString {
                append(probe.toDetailString(lastCaptureMode = lastStrategy))
                append(";captureCount=").append(captureCount)
                append(";lastCaptureMs=").append(lastCaptureDurationMs)
            },
        )
    }

    override fun captureFrame(): CapturedFrame? {
        val probe = probe()
        if (!probe.supportsReflectionCapture()) {
            return null
        }
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        val snapshot = captureBridge.captureBitmapSnapshot(probe, null) ?: return null
        lastStrategy = snapshot.strategyName
        val normalizedBitmap = snapshot.bitmap.normalizeForAnalysis()
        return CapturedFrame(
            providerName = "surface_control_native",
            remotePath = null,
            format = "bitmap_argb_8888",
            bytes = normalizedBitmap.byteCount,
            frameSourceType = "surface_control_native_snapshot",
            bitmap = normalizedBitmap,
        ).also {
            recordCapture(startedAtMs)
        }
    }

    override fun captureFrameRegion(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame? {
        val probe = probe()
        if (!probe.supportsReflectionCapture()) {
            return null
        }
        val displayInfo = loadDisplayInfoSnapshot()
        val crop = normalizeCropRect(displayInfo.width, displayInfo.height, x, y, x2, y2)
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        val snapshot = captureBridge.captureBitmapSnapshot(probe, crop) ?: return null
        lastStrategy = snapshot.strategyName
        val normalizedBitmap = snapshot.bitmap.normalizeForAnalysis()
        val croppedBitmap =
            if (normalizedBitmap.width == crop.width() && normalizedBitmap.height == crop.height()) {
                normalizedBitmap
            } else {
                Bitmap.createBitmap(normalizedBitmap, 0, 0, crop.width(), crop.height())
            }
        if (croppedBitmap !== normalizedBitmap && !normalizedBitmap.isRecycled) {
            normalizedBitmap.recycle()
        }
        return CapturedFrame(
            providerName = "surface_control_native",
            remotePath = null,
            format = "bitmap_argb_8888",
            bytes = croppedBitmap.byteCount,
            frameSourceType = "surface_control_native_snapshot_roi",
            originX = crop.left,
            originY = crop.top,
            bitmap = croppedBitmap,
        ).also {
            recordCapture(startedAtMs)
        }
    }

    private fun probe(): SurfaceControlProbe =
        probeSurfaceControlSupport(
            shell = shell,
            rootRuntime = rootRuntime,
            sdkIntProvider = sdkIntProvider,
            classExistsChecker = classExistsChecker,
            shellCommandChecker = shellCommandChecker,
        )

    private fun loadDisplayInfoSnapshot(): DisplayInfoSnapshot {
        val displayManagerGlobalClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
        val getInstance = displayManagerGlobalClass.getDeclaredMethod("getInstance").apply { isAccessible = true }
        val getDisplayInfo = displayManagerGlobalClass.getDeclaredMethod(
            "getDisplayInfo",
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        val global = getInstance.invoke(null)
        val displayInfo = getDisplayInfo.invoke(global, 0) ?: error("DisplayInfo unavailable")
        val infoClass = displayInfo.javaClass
        return DisplayInfoSnapshot(
            width = infoClass.getDeclaredField("logicalWidth").apply { isAccessible = true }.getInt(displayInfo),
            height = infoClass.getDeclaredField("logicalHeight").apply { isAccessible = true }.getInt(displayInfo),
            rotation = infoClass.getDeclaredField("rotation").apply { isAccessible = true }.getInt(displayInfo),
            layerStack = infoClass.getDeclaredField("layerStack").apply { isAccessible = true }.getInt(displayInfo),
        )
    }

    private fun recordCapture(startedAtMs: Long) {
        captureCount += 1L
        lastCaptureDurationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
    }
}

data class SurfaceControlProbe(
    val sdkInt: Int,
    val hasSurfaceControlClass: Boolean,
    val hasScreenCaptureClass: Boolean,
    val hasDisplayControlClass: Boolean,
    val surfaceFlingerRegistered: Boolean,
    val cmdDisplayAvailable: Boolean,
    val rootAvailable: Boolean,
) {
    fun supportsReflectionCapture(): Boolean =
        sdkInt >= 28 &&
            hasSurfaceControlClass &&
            surfaceFlingerRegistered

    fun toDetailString(
        runtimeDisableReason: String? = null,
        lastCaptureMode: String? = null,
    ): String = buildString {
        append(if (supportsReflectionCapture()) "reflection_capture_ready" else "reflection_capture_unavailable")
        append(";sdk=").append(sdkInt)
        append(";surfaceControl=").append(hasSurfaceControlClass)
        append(";screenCapture=").append(hasScreenCaptureClass)
        append(";displayControl=").append(hasDisplayControlClass)
        append(";surfaceFlinger=").append(surfaceFlingerRegistered)
        append(";cmdDisplay=").append(cmdDisplayAvailable)
        append(";root=").append(rootAvailable)
        append(";bitmapStrategies=").append(surfaceControlBitmapStrategies(sdkInt).joinToString(",") { it.strategyName })
        lastCaptureMode?.let {
            append(";lastCaptureMode=").append(it)
        }
        runtimeDisableReason?.let {
            append(";runtimeDisabled=").append(it)
        }
    }
}

data class SurfaceControlCaptureResult(
    val pixelBuffer: FramePixelBuffer,
    val bytes: Int,
    val captureMode: String,
)

interface SurfaceControlCaptureBridge {
    fun onStreamSessionStart(probe: SurfaceControlProbe) {}
    fun onStreamSessionStop() {}
    fun capture(probe: SurfaceControlProbe): SurfaceControlCaptureResult?
    fun captureBitmapSnapshot(probe: SurfaceControlProbe, sourceCrop: Rect? = null): SurfaceControlBitmapSnapshot? = null
}

class ReflectionSurfaceControlCaptureBridge : SurfaceControlCaptureBridge {
    @Volatile
    private var mirrorSession: SurfaceControlMirrorSession? = null

    override fun onStreamSessionStart(probe: SurfaceControlProbe) {
        allowHiddenApis()
        if (mirrorSession != null) {
            return
        }
        mirrorSession = createMirrorSession()
    }

    override fun onStreamSessionStop() {
        mirrorSession?.close()
        mirrorSession = null
    }

    override fun capture(probe: SurfaceControlProbe): SurfaceControlCaptureResult? {
        return runCatching {
            allowHiddenApis()
            val mirrorBuffer = mirrorSession?.acquireLatestPixelBuffer()
            if (mirrorBuffer != null) {
                return@runCatching SurfaceControlCaptureResult(
                    pixelBuffer = mirrorBuffer,
                    bytes = mirrorBuffer.pixels.size,
                    captureMode = "mirror_session",
                )
            }
            val snapshot = captureBitmapSnapshot(probe) ?: return null
            SurfaceControlCaptureResult(
                pixelBuffer = snapshot.bitmap.toFramePixelBuffer(),
                bytes = snapshot.bitmap.byteCount,
                captureMode = snapshot.strategyName,
            )
        }.getOrNull()
    }

    override fun captureBitmapSnapshot(probe: SurfaceControlProbe, sourceCrop: Rect?): SurfaceControlBitmapSnapshot? {
        allowHiddenApis()
        val displayInfo = loadDisplayInfo()
        return surfaceControlBitmapStrategies(probe.sdkInt).firstNotNullOfOrNull { strategy ->
            runCatching {
                strategy.capture(displayInfo, sourceCrop)
            }.getOrNull()?.let { bitmap ->
                SurfaceControlBitmapSnapshot(
                    bitmap = bitmap,
                    strategyName = strategy.strategyName,
                    isHardwareBitmap = bitmap.config == Bitmap.Config.HARDWARE,
                )
            }
        }
    }

    private fun createMirrorSession(): SurfaceControlMirrorSession {
        val displayInfo = loadDisplayInfo()
        val imageReader = ImageReader.newInstance(
            displayInfo.width,
            displayInfo.height,
            PixelFormat.RGBA_8888,
            4,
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
        val displayToken = requireNotNull(createDisplay.invoke(null, "adx_stream_mirror", false)) {
            "SurfaceControl.createDisplay returned null"
        }

        openTransaction.invoke(null)
        try {
            setDisplaySurface.invoke(null, displayToken, imageReader.surface)
            setDisplayProjection.invoke(
                null,
                displayToken,
                displayInfo.rotation,
                Rect(0, 0, displayInfo.width, displayInfo.height),
                Rect(0, 0, displayInfo.width, displayInfo.height),
            )
            setDisplayLayerStack.invoke(null, displayToken, displayInfo.layerStack)
        } finally {
            closeTransaction.invoke(null)
        }

        return SurfaceControlMirrorSession(
            imageReader = imageReader,
            displayToken = displayToken,
            destroyDisplay = destroyDisplay,
            width = displayInfo.width,
            height = displayInfo.height,
        )
    }

    private fun allowHiddenApis() {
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

    private fun loadDisplayInfo(): DisplayInfoSnapshot {
        val displayManagerGlobalClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
        val getInstance = displayManagerGlobalClass.getDeclaredMethod("getInstance").apply { isAccessible = true }
        val getDisplayInfo = displayManagerGlobalClass.getDeclaredMethod(
            "getDisplayInfo",
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        val global = getInstance.invoke(null)
        val displayInfo = getDisplayInfo.invoke(global, 0) ?: error("DisplayInfo unavailable")
        val infoClass = displayInfo.javaClass
        return DisplayInfoSnapshot(
            width = infoClass.getDeclaredField("logicalWidth").apply { isAccessible = true }.getInt(displayInfo),
            height = infoClass.getDeclaredField("logicalHeight").apply { isAccessible = true }.getInt(displayInfo),
            rotation = infoClass.getDeclaredField("rotation").apply { isAccessible = true }.getInt(displayInfo),
            layerStack = infoClass.getDeclaredField("layerStack").apply { isAccessible = true }.getInt(displayInfo),
        )
    }
}

private fun probeSurfaceControlSupport(
    shell: ShellCommandExecutor,
    rootRuntime: RootRuntime,
    sdkIntProvider: () -> Int,
    classExistsChecker: (String) -> Boolean,
    shellCommandChecker: (String) -> Boolean,
): SurfaceControlProbe = SurfaceControlProbe(
    sdkInt = sdkIntProvider(),
    hasSurfaceControlClass = classExistsChecker("android.view.SurfaceControl"),
    hasScreenCaptureClass = classExistsChecker("android.window.ScreenCapture"),
    hasDisplayControlClass = classExistsChecker("com.android.server.display.DisplayControl"),
    surfaceFlingerRegistered = shellCommandChecker("service list | grep -i SurfaceFlinger"),
    cmdDisplayAvailable = shellCommandChecker("cmd -l | grep -E '^display$'"),
    rootAvailable = rootRuntime.state().enabled,
)

class SurfaceControlBitmapSnapshotFrameSourceRuntime(
    private val shell: ShellCommandExecutor,
    private val rootRuntime: RootRuntime,
    private val captureBridge: SurfaceControlCaptureBridge = ReflectionSurfaceControlCaptureBridge(),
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
) : FrameSourceRuntime, RegionCapableFrameSourceRuntime {
    @Volatile
    private var lastStrategy: String? = null
    @Volatile
    private var lastBitmapConfig: String? = null
    private val stats = SurfaceControlBitmapSnapshotStats()

    override fun state(): FrameSourceState {
        val probe = probe()
        return FrameSourceState(
            enabled = probe.supportsReflectionCapture(),
            providerName = "surface_control_bitmap_frame_source",
            detail = buildString {
                append(probe.toDetailString(lastCaptureMode = lastStrategy))
                lastBitmapConfig?.let {
                    append(";lastBitmapConfig=").append(it)
                }
                append(";captureCount=").append(stats.captureCount)
                append(";regionCaptureCount=").append(stats.regionCaptureCount)
                append(";lastCaptureMs=").append(stats.lastCaptureDurationMs)
                append(";avgCaptureMs=").append(stats.averageCaptureDurationMs())
                stats.lastRegionBounds?.let {
                    append(";lastRegion=").append(it.left).append(',').append(it.top).append(',').append(it.right).append(',').append(it.bottom)
                }
            },
        )
    }

    override fun captureFrame(): CapturedFrame? {
        val probe = probe()
        if (!probe.supportsReflectionCapture()) {
            return null
        }
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        val snapshot = captureBridge.captureBitmapSnapshot(probe) ?: return null
        lastStrategy = snapshot.strategyName
        lastBitmapConfig = snapshot.bitmap.config?.name ?: "unknown"
        val normalizedBitmap = if (snapshot.bitmap.config == Bitmap.Config.HARDWARE) {
            snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            snapshot.bitmap
        }
        return CapturedFrame(
            providerName = "surface_control_bitmap",
            remotePath = null,
            format = "bitmap_argb_8888",
            bytes = normalizedBitmap.byteCount,
            frameSourceType = "surface_control_bitmap_snapshot",
            bitmap = normalizedBitmap,
        ).also {
            stats.recordCapture(
                durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
                regionBounds = null,
            )
        }
    }

    override fun captureFrameRegion(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame? {
        val probe = probe()
        if (!probe.supportsReflectionCapture()) {
            return null
        }
        val displayInfo = loadDisplayInfoSnapshot()
        val crop = normalizeCropRect(displayInfo.width, displayInfo.height, x, y, x2, y2)
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        val snapshot = captureBridge.captureBitmapSnapshot(probe, crop) ?: return null
        lastStrategy = snapshot.strategyName
        lastBitmapConfig = snapshot.bitmap.config?.name ?: "unknown"
        val normalizedBitmap = if (snapshot.bitmap.config == Bitmap.Config.HARDWARE) {
            snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            snapshot.bitmap
        }
        val croppedBitmap =
            if (normalizedBitmap.width == crop.width() && normalizedBitmap.height == crop.height()) {
                normalizedBitmap
            } else {
                Bitmap.createBitmap(normalizedBitmap, 0, 0, crop.width(), crop.height())
            }
        if (croppedBitmap !== normalizedBitmap && !normalizedBitmap.isRecycled) {
            normalizedBitmap.recycle()
        }
        return CapturedFrame(
            providerName = "surface_control_bitmap",
            remotePath = null,
            format = "bitmap_argb_8888",
            bytes = croppedBitmap.byteCount,
            frameSourceType = "surface_control_bitmap_snapshot_roi",
            originX = crop.left,
            originY = crop.top,
            bitmap = croppedBitmap,
        ).also {
            stats.recordCapture(
                durationMs = (android.os.SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
                regionBounds = crop,
            )
        }
    }

    private fun probe(): SurfaceControlProbe =
        probeSurfaceControlSupport(
            shell = shell,
            rootRuntime = rootRuntime,
            sdkIntProvider = sdkIntProvider,
            classExistsChecker = classExistsChecker,
            shellCommandChecker = shellCommandChecker,
        )

    private fun loadDisplayInfoSnapshot(): DisplayInfoSnapshot {
        val displayManagerGlobalClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
        val getInstance = displayManagerGlobalClass.getDeclaredMethod("getInstance").apply { isAccessible = true }
        val getDisplayInfo = displayManagerGlobalClass.getDeclaredMethod(
            "getDisplayInfo",
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        val global = getInstance.invoke(null)
        val displayInfo = getDisplayInfo.invoke(global, 0) ?: error("DisplayInfo unavailable")
        val infoClass = displayInfo.javaClass
        return DisplayInfoSnapshot(
            width = infoClass.getDeclaredField("logicalWidth").apply { isAccessible = true }.getInt(displayInfo),
            height = infoClass.getDeclaredField("logicalHeight").apply { isAccessible = true }.getInt(displayInfo),
            rotation = infoClass.getDeclaredField("rotation").apply { isAccessible = true }.getInt(displayInfo),
            layerStack = infoClass.getDeclaredField("layerStack").apply { isAccessible = true }.getInt(displayInfo),
        )
}

private class SurfaceControlBitmapSnapshotStats {
    @Volatile
    var captureCount: Long = 0L

    @Volatile
    var regionCaptureCount: Long = 0L

    @Volatile
    var lastCaptureDurationMs: Long = -1L

    @Volatile
    var totalCaptureDurationMs: Long = 0L

    @Volatile
    var lastRegionBounds: Rect? = null

    fun recordCapture(durationMs: Long, regionBounds: Rect?) {
        captureCount += 1L
        if (regionBounds != null) {
            regionCaptureCount += 1L
            lastRegionBounds = Rect(regionBounds)
        }
        lastCaptureDurationMs = durationMs
        totalCaptureDurationMs += durationMs
    }

    fun averageCaptureDurationMs(): Long =
        if (captureCount <= 0L) -1L else totalCaptureDurationMs / captureCount
}
}

data class SurfaceControlBitmapSnapshot(
    val bitmap: Bitmap,
    val strategyName: String,
    val isHardwareBitmap: Boolean,
)

private interface SurfaceControlBitmapCaptureStrategy {
    val strategyName: String
    fun capture(displayInfo: DisplayInfoSnapshot, sourceCrop: Rect? = null): Bitmap?
}

private fun surfaceControlBitmapStrategies(sdkInt: Int): List<SurfaceControlBitmapCaptureStrategy> = buildList {
    if (sdkInt >= 31) {
        add(ScreenCaptureApiBitmapStrategy)
    }
    if (sdkInt >= 28) {
        add(LegacySurfaceControlRectStrategy)
        add(LegacySurfaceControlRectSecureStrategy)
        add(LegacySurfaceControlSizeStrategy)
    }
}

private object ScreenCaptureApiBitmapStrategy : SurfaceControlBitmapCaptureStrategy {
    override val strategyName: String = "screen_capture_api"

    override fun capture(displayInfo: DisplayInfoSnapshot, sourceCrop: Rect?): Bitmap? = runCatching {
        val screenCaptureClass = Class.forName("android.window.ScreenCapture")
        val builderClass = Class.forName("android.window.ScreenCapture\$CaptureArgs\$Builder")
        val buildMethod = builderClass.getDeclaredMethod("build").apply { isAccessible = true }
        val setSizeMethod = builderClass.declaredMethods.firstOrNull { method ->
            method.name == "setSize" &&
                method.parameterTypes.contentEquals(
                    arrayOf(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                )
        }?.apply { isAccessible = true }
        val setSourceCropMethod = builderClass.declaredMethods.firstOrNull { method ->
            method.name == "setSourceCrop" &&
                method.parameterTypes.contentEquals(arrayOf(Rect::class.java))
        }?.apply { isAccessible = true }
        val builder = builderClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val targetWidth = sourceCrop?.width() ?: displayInfo.width
        val targetHeight = sourceCrop?.height() ?: displayInfo.height
        setSizeMethod?.invoke(builder, targetWidth, targetHeight)
        setSourceCropMethod?.invoke(builder, sourceCrop)
        val captureArgs = buildMethod.invoke(builder)
        val captureDisplayMethod = screenCaptureClass.declaredMethods.firstOrNull { method ->
            method.name == "captureDisplay" && method.parameterTypes.size == 1
        }?.apply { isAccessible = true } ?: return null
        val buffer = captureDisplayMethod.invoke(null, captureArgs) ?: return null
        val asBitmapMethod = buffer.javaClass.methods.firstOrNull { it.name == "asBitmap" } ?: return null
        val bitmap = asBitmapMethod.invoke(buffer) as? Bitmap ?: return null
        cropBitmapIfNeeded(bitmap, sourceCrop)
    }.getOrNull()
}

private object LegacySurfaceControlRectStrategy : SurfaceControlBitmapCaptureStrategy {
    override val strategyName: String = "surface_control_rect"

    override fun capture(displayInfo: DisplayInfoSnapshot, sourceCrop: Rect?): Bitmap? =
        captureLegacySurfaceControlBitmap(displayInfo, sourceCrop) { method, crop, width, height, rotation ->
            if (method.parameterTypes.toList() == listOf(
                    Rect::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
            ) {
                method.invoke(null, crop, width, height, rotation) as? Bitmap
            } else {
                null
            }
        }
}

private object LegacySurfaceControlRectSecureStrategy : SurfaceControlBitmapCaptureStrategy {
    override val strategyName: String = "surface_control_rect_secure"

    override fun capture(displayInfo: DisplayInfoSnapshot, sourceCrop: Rect?): Bitmap? =
        captureLegacySurfaceControlBitmap(displayInfo, sourceCrop) { method, crop, width, height, rotation ->
            if (method.parameterTypes.toList() == listOf(
                    Rect::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                )
            ) {
                method.invoke(null, crop, width, height, rotation, false) as? Bitmap
            } else {
                null
            }
        }
}

private object LegacySurfaceControlSizeStrategy : SurfaceControlBitmapCaptureStrategy {
    override val strategyName: String = "surface_control_size"

    override fun capture(displayInfo: DisplayInfoSnapshot, sourceCrop: Rect?): Bitmap? =
        captureLegacySurfaceControlBitmap(displayInfo, sourceCrop) { method, _, width, height, _ ->
            if (method.parameterTypes.toList() == listOf(
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
            ) {
                method.invoke(null, width, height) as? Bitmap
            } else {
                null
            }
        }
}

private fun captureLegacySurfaceControlBitmap(
    displayInfo: DisplayInfoSnapshot,
    sourceCrop: Rect?,
    invoker: (java.lang.reflect.Method, Rect, Int, Int, Int) -> Bitmap?,
): Bitmap? {
    val surfaceControlClass = Class.forName("android.view.SurfaceControl")
    val crop = sourceCrop ?: Rect(0, 0, displayInfo.width, displayInfo.height)
    val methods = surfaceControlClass.declaredMethods
        .filter { it.name == "screenshot" && Modifier.isStatic(it.modifiers) }
        .sortedBy { it.parameterTypes.size }
    for (method in methods) {
        method.isAccessible = true
        val bitmap = invoker(
            method,
            crop,
            crop.width(),
            crop.height(),
            displayInfo.rotation,
        )
        if (bitmap != null) {
            return bitmap
        }
    }
    return null
}

private fun normalizeCropRect(width: Int, height: Int, x: Int, y: Int, x2: Int, y2: Int): Rect {
    val bounds = normalizeBounds(width, height, x, y, x2, y2)
    return Rect(bounds.left, bounds.top, bounds.right + 1, bounds.bottom + 1)
}

private fun cropBitmapIfNeeded(bitmap: Bitmap, sourceCrop: Rect?): Bitmap {
    if (sourceCrop == null) {
        return bitmap
    }
    if (bitmap.width == sourceCrop.width() && bitmap.height == sourceCrop.height()) {
        return bitmap
    }
    val safeCrop = Rect(
        sourceCrop.left.coerceIn(0, bitmap.width - 1),
        sourceCrop.top.coerceIn(0, bitmap.height - 1),
        sourceCrop.right.coerceIn(1, bitmap.width),
        sourceCrop.bottom.coerceIn(1, bitmap.height),
    )
    return Bitmap.createBitmap(bitmap, safeCrop.left, safeCrop.top, safeCrop.width(), safeCrop.height())
}

private data class DisplayInfoSnapshot(
    val width: Int,
    val height: Int,
    val rotation: Int,
    val layerStack: Int,
)

private class SurfaceControlMirrorSession(
    private val imageReader: ImageReader,
    private val displayToken: Any,
    private val destroyDisplay: java.lang.reflect.Method,
    private val width: Int,
    private val height: Int,
) : AutoCloseable {
    fun acquireLatestPixelBuffer(): FramePixelBuffer? {
        repeat(MAX_IMAGE_POLL_COUNT) {
            val image = imageReader.acquireLatestImage()
            if (image != null) {
                return image.toFramePixelBuffer(width, height)
            }
            Thread.sleep(IMAGE_POLL_INTERVAL_MS)
        }
        return null
    }

    override fun close() {
        runCatching { destroyDisplay.invoke(null, displayToken) }
        imageReader.close()
    }

    private companion object {
        const val MAX_IMAGE_POLL_COUNT: Int = 3
        const val IMAGE_POLL_INTERVAL_MS: Long = 16
    }
}

private fun Image.toFramePixelBuffer(width: Int, height: Int): FramePixelBuffer {
    val plane = planes.firstOrNull() ?: error("Image has no planes")
    val source = plane.buffer
    val pixels = ByteArray(source.remaining())
    return try {
        source.get(pixels)
        FramePixelBuffer(
            width = width,
            height = height,
            pixelStride = plane.pixelStride,
            rowStride = plane.rowStride,
            pixels = pixels,
            layout = "rgba_8888",
        )
    } finally {
        close()
    }
}

private fun Bitmap.toFramePixelBuffer(): FramePixelBuffer {
    val normalized = if (config == Bitmap.Config.ARGB_8888) {
        this
    } else {
        copy(Bitmap.Config.ARGB_8888, false)
    }
    val width = normalized.width
    val height = normalized.height
    val argbPixels = IntArray(width * height)
    normalized.getPixels(argbPixels, 0, width, 0, 0, width, height)
    val rgbaPixels = ByteArray(width * height * 4)
    var offset = 0
    for (pixel in argbPixels) {
        rgbaPixels[offset] = ((pixel shr 16) and 0xFF).toByte()
        rgbaPixels[offset + 1] = ((pixel shr 8) and 0xFF).toByte()
        rgbaPixels[offset + 2] = (pixel and 0xFF).toByte()
        rgbaPixels[offset + 3] = ((pixel ushr 24) and 0xFF).toByte()
        offset += 4
    }
    if (normalized !== this && !normalized.isRecycled) {
        normalized.recycle()
    }
    return FramePixelBuffer(
        width = width,
        height = height,
        pixelStride = 4,
        rowStride = width * 4,
        pixels = rgbaPixels,
        layout = "rgba_8888",
    )
}

private fun Bitmap.normalizeForAnalysis(): Bitmap =
    if (config == Bitmap.Config.HARDWARE) {
        copy(Bitmap.Config.ARGB_8888, false)
    } else {
        this
    }

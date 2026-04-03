package com.dazecake.autodroidx.runtime.vision

import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.Image
import android.media.ImageReader
import android.os.SystemClock
import android.view.Surface
import com.dazecake.autodroidx.loader.JNI
import java.io.File
import java.io.FileWriter
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.locks.LockSupport
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

internal object RootVideoBridgeDefaults {
    const val PORT: Int = 27186
    const val FRAME_SOURCE_TYPE: String = "root_video_stream_bridge"
    const val PROVIDER_NAME: String = "root_video_stream"
    const val LOG_PATH: String = "/data/local/tmp/adx-root-video-bridge.log"
    const val BRIDGE_PROTOCOL_VERSION: Int = 4
}

/**
 * root 常驻视频桥。
 *
 * 它在单独的 root `app_process` 中维护持续镜像会话，并把最新原始 RGBA 帧通过本地 socket 提供给 agent。
 */
object RootVideoStreamBridge {
    @JvmStatic
    fun main(args: Array<String>) {
        val port = args.firstOrNull()?.toIntOrNull() ?: RootVideoBridgeDefaults.PORT
        runCatching {
            bridgeLog("boot port=$port")
            val bridge = RootVideoStreamBridgeServer(port)
            bridge.start()
        }.onFailure { error ->
            bridgeLog("fatal ${error::class.java.simpleName}:${error.message.orEmpty()}")
            throw error
        }
    }
}

private class RootVideoStreamBridgeServer(
    private val port: Int,
) {
    private val jni = JNI()
    private val running = AtomicBoolean(true)
    private val latestFrameRef = AtomicReference<RootVideoBridgeFrame?>()
    private val lastErrorRef = AtomicReference<String?>(null)
    private val stats = RootVideoBridgeStats()
    private val roiSessionController = BridgeAtomicRoiSessionController()

    fun start() {
        bridgeLog("start")
        allowHiddenApisForBridge()
        bridgeLog("hidden_api_ready")
        val mirrorSession = createBridgeMirrorSession()
        bridgeLog("mirror_session_ready")
        val captureWorker = thread(
            start = true,
            isDaemon = true,
            name = "adx-root-video-stream-capture",
        ) {
            var loggedFirstFrame = false
            while (running.get()) {
                runCatching {
                    val captureStartedAtMs = SystemClock.elapsedRealtime()
                    val acquiredFrame = mirrorSession.acquireNextPixelBuffer(timeoutMs = FRAME_WAIT_TIMEOUT_MS) ?: return@runCatching
                    val pixelBuffer = acquiredFrame.pixelBuffer
                    val captureDurationMs = (SystemClock.elapsedRealtime() - captureStartedAtMs).coerceAtLeast(0L)
                    latestFrameRef.set(
                        RootVideoBridgeFrame(
                            sequence = (latestFrameRef.get()?.sequence ?: 0L) + 1L,
                            capturedAtEpochMs = System.currentTimeMillis(),
                            pixelBuffer = pixelBuffer,
                        )
                    )
                    lastErrorRef.set(null)
                    stats.recordCapture(
                        durationMs = captureDurationMs,
                        copyDurationMs = BridgeCopyMetricsHolder.lastCopyDurationMs.coerceAtLeast(0L),
                    )
                    if (!loggedFirstFrame) {
                        bridgeLog("first_frame width=${pixelBuffer.width} height=${pixelBuffer.height} rowStride=${pixelBuffer.rowStride}")
                        loggedFirstFrame = true
                    }
                }.onFailure { error ->
                    lastErrorRef.set(error.message ?: error::class.java.simpleName)
                    bridgeLog("capture_error ${error::class.java.simpleName}:${error.message.orEmpty()}")
                }
            }
        }

        ServerSocket(port, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            bridgeLog("listening port=$port")
            while (running.get()) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use(::handleClient)
            }
        }

        running.set(false)
        captureWorker.interrupt()
        roiSessionController.close()
        mirrorSession.close()
        bridgeLog("stop")
    }

    private fun handleClient(socket: Socket) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
        when (val command = reader.readLine()?.trim().orEmpty()) {
            "PING" -> {
                val commandStartedAtMs = SystemClock.elapsedRealtime()
                writer.write("OK PONG")
                writer.newLine()
                writer.flush()
                stats.recordCommand("PING", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
            }

            "LATEST" -> {
                val commandStartedAtMs = SystemClock.elapsedRealtime()
                val frame = latestFrameRef.get() ?: run {
                    writer.write("ERR no_frame:${lastErrorRef.get().orEmpty()}")
                    writer.newLine()
                    writer.flush()
                    stats.recordCommand("LATEST_ERR", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
                    return
                }
                writer.write(
                    "OK ${frame.sequence} ${frame.capturedAtEpochMs} ${frame.pixelBuffer.width} ${frame.pixelBuffer.height} ${frame.pixelBuffer.pixelStride} ${frame.pixelBuffer.rowStride} ${frame.pixelBuffer.byteCount} ${RootVideoBridgeDefaults.FRAME_SOURCE_TYPE}"
                )
                writer.newLine()
                writer.flush()
                socket.getOutputStream().write(frame.pixelBuffer.copyToByteArray())
                socket.getOutputStream().flush()
                stats.recordCommand("LATEST", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
            }

            "STATE" -> {
                val commandStartedAtMs = SystemClock.elapsedRealtime()
                val frame = latestFrameRef.get()
                writer.write(
                    buildString {
                        append("OK ")
                        append(frame?.sequence ?: -1L)
                        append(' ')
                        append(frame?.capturedAtEpochMs ?: -1L)
                        append(' ')
                        append(lastErrorRef.get().orEmpty().replace(' ', '_'))
                        append(' ')
                        append("bridgeProtocol=").append(RootVideoBridgeDefaults.BRIDGE_PROTOCOL_VERSION)
                        append(' ')
                        append("captureCount=").append(stats.captureCount)
                        append(' ')
                        append("lastCaptureMs=").append(stats.lastCaptureDurationMs)
                        append(' ')
                        append("avgCaptureMs=").append(stats.averageCaptureDurationMs())
                        append(' ')
                        append("maxCaptureMs=").append(stats.maxCaptureDurationMs)
                        append(' ')
                        append("lastCopyMs=").append(stats.lastCopyDurationMs)
                        append(' ')
                        append("avgCopyMs=").append(stats.averageCopyDurationMs())
                        append(' ')
                        append("maxCopyMs=").append(stats.maxCopyDurationMs)
                        append(' ')
                        append("lastFrameIntervalMs=").append(stats.lastFrameIntervalMs)
                        append(' ')
                        append("avgFrameIntervalMs=").append(stats.averageFrameIntervalMs())
                        append(' ')
                        append("roiHitCount=").append(roiSessionController.hitCount())
                        append(' ')
                        append("roiLastWaitMs=").append(roiSessionController.lastWaitMs())
                        append(' ')
                        append("roiAvgWaitMs=").append(roiSessionController.averageWaitMs())
                        append(' ')
                        append("roiLastFrameIntervalMs=").append(roiSessionController.lastFrameIntervalMs())
                        append(' ')
                        append("roiAvgFrameIntervalMs=").append(roiSessionController.averageFrameIntervalMs())
                        append(' ')
                        append("roiLastCommand=").append(roiSessionController.lastCommandName())
                        append(' ')
                        append("roiLastSourceType=").append(roiSessionController.lastSourceType())
                        append(' ')
                        append("lastCommand=").append(stats.lastCommandName)
                        append(' ')
                        append("lastCommandMs=").append(stats.lastCommandDurationMs)
                    }
                )
                writer.newLine()
                writer.flush()
                stats.recordCommand("STATE", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
            }

            "SHUTDOWN" -> {
                val commandStartedAtMs = SystemClock.elapsedRealtime()
                writer.write("OK BYE")
                writer.newLine()
                writer.flush()
                running.set(false)
                stats.recordCommand("SHUTDOWN", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
            }

            else -> {
                val parts = command.split(' ').filter { it.isNotBlank() }
                when (parts.firstOrNull()) {
                    "PIXEL" -> handlePixelCommand(parts, writer)
                    "FIND" -> handleFindCommand(parts, writer)
                    "WAIT_PIXEL" -> handleWaitPixelCommand(parts, writer)
                    else -> {
                        bridgeLog("command UNKNOWN:$command")
                        writer.write("ERR unknown_command")
                        writer.newLine()
                        writer.flush()
                    }
                }
            }
        }
    }

    private fun handlePixelCommand(parts: List<String>, writer: BufferedWriter) {
        val commandStartedAtMs = SystemClock.elapsedRealtime()
        require(parts.size >= 3) { "PIXEL requires x y" }
        val requestedX = parts[1].toInt()
        val requestedY = parts[2].toInt()
        roiSessionController.acquirePointFrame(
            x = requestedX,
            y = requestedY,
            radiusPx = PIXEL_ROI_RADIUS_PX,
            timeoutMs = ROI_FRAME_WAIT_TIMEOUT_MS,
        )?.let { roiSample ->
            writer.write(
                "OK ${roiSample.sequence} ${roiSample.x} ${roiSample.y} ${roiSample.color.red} ${roiSample.color.green} ${roiSample.color.blue} " +
                    "${roiSample.width} ${roiSample.height} ${roiSample.bytes} ${roiSample.format} ${roiSample.frameSourceType}"
            )
            writer.newLine()
            writer.flush()
            val durationMs = (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L)
            stats.recordCommand("PIXEL_ROI", durationMs)
            bridgeLog(
                "command PIXEL_ROI seq=${roiSample.sequence} x=${roiSample.x} y=${roiSample.y} color=${roiSample.color.toHex()} durationMs=$durationMs"
            )
            return
        }
        val frame = latestFrameRef.get() ?: run {
            writer.write("ERR no_frame:${lastErrorRef.get().orEmpty()}")
            writer.newLine()
            writer.flush()
            stats.recordCommand("PIXEL_ERR", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
            return
        }
        val clampedX = requestedX.coerceIn(0, frame.pixelBuffer.width - 1)
        val clampedY = requestedY.coerceIn(0, frame.pixelBuffer.height - 1)
        val analysisStartedAtMs = SystemClock.elapsedRealtime()
        val color = frame.pixelBuffer.bridgeColorAt(clampedX, clampedY, jni)
        writer.write(
            "OK ${frame.sequence} $clampedX $clampedY ${color.red} ${color.green} ${color.blue} " +
                "${frame.pixelBuffer.width} ${frame.pixelBuffer.height} ${frame.pixelBuffer.byteCount} " +
                "${frame.pixelBuffer.layout} ${RootVideoBridgeDefaults.FRAME_SOURCE_TYPE}"
        )
        writer.newLine()
        writer.flush()
        val durationMs = (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L)
        val analysisMs = (SystemClock.elapsedRealtime() - analysisStartedAtMs).coerceAtLeast(0L)
        stats.recordCommand("PIXEL", durationMs)
        bridgeLog("command PIXEL seq=${frame.sequence} x=$clampedX y=$clampedY color=${color.toHex()} durationMs=$durationMs analysisMs=$analysisMs")
    }

    private fun handleFindCommand(parts: List<String>, writer: BufferedWriter) {
        val commandStartedAtMs = SystemClock.elapsedRealtime()
        require(parts.size >= 9) { "FIND requires r g b tolerance x y x2 y2" }
        val frame = latestFrameRef.get() ?: run {
            writer.write("ERR no_frame:${lastErrorRef.get().orEmpty()}")
            writer.newLine()
            writer.flush()
            stats.recordCommand("FIND_ERR", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
            return
        }
        val target = RgbColor(
            red = parts[1].toInt(),
            green = parts[2].toInt(),
            blue = parts[3].toInt(),
        )
        val tolerance = parts[4].toInt()
        val x = parts[5].toInt()
        val y = parts[6].toInt()
        val x2 = parts[7].toInt()
        val y2 = parts[8].toInt()
        val bounds = bridgeNormalizeBounds(
            width = frame.pixelBuffer.width,
            height = frame.pixelBuffer.height,
            x = if (x >= 0) x else 0,
            y = if (y >= 0) y else 0,
            x2 = if (x2 >= 0) x2 else frame.pixelBuffer.width - 1,
            y2 = if (y2 >= 0) y2 else frame.pixelBuffer.height - 1,
        )
        val analysisStartedAtMs = SystemClock.elapsedRealtime()
        val match = bridgeFindColor(frame.pixelBuffer, target, tolerance, bounds, jni)
        val analysisMs = (SystemClock.elapsedRealtime() - analysisStartedAtMs).coerceAtLeast(0L)
        writer.write(
            buildString {
                append("OK ")
                append(frame.sequence)
                append(' ')
                append(if (match != null) 1 else 0)
                append(' ')
                append(frame.pixelBuffer.width)
                append(' ')
                append(frame.pixelBuffer.height)
                append(' ')
                append(frame.pixelBuffer.byteCount)
                append(' ')
                append(frame.pixelBuffer.layout)
                append(' ')
                append(RootVideoBridgeDefaults.FRAME_SOURCE_TYPE)
                append(' ')
                append(0L)
                append(' ')
                append(analysisMs)
                if (match != null) {
                    append(' ')
                    append(match.first)
                    append(' ')
                    append(match.second)
                    append(' ')
                    append(match.third.red)
                    append(' ')
                    append(match.third.green)
                    append(' ')
                    append(match.third.blue)
                }
            }
        )
        writer.newLine()
        writer.flush()
        val durationMs = (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L)
        stats.recordCommand("FIND", durationMs)
        bridgeLog(
            "command FIND seq=${frame.sequence} matched=${match != null} bounds=${bounds.left},${bounds.top},${bounds.right},${bounds.bottom} durationMs=$durationMs analysisMs=$analysisMs"
        )
    }

    private fun handleWaitPixelCommand(parts: List<String>, writer: BufferedWriter) {
        val commandStartedAtMs = SystemClock.elapsedRealtime()
        require(parts.size >= 8) { "WAIT_PIXEL requires r g b tolerance x y timeoutMs [pollMs]" }
        val target = RgbColor(
            red = parts[1].toInt(),
            green = parts[2].toInt(),
            blue = parts[3].toInt(),
        )
        val tolerance = parts[4].toInt()
        val x = parts[5].toInt()
        val y = parts[6].toInt()
        val timeoutMs = parts[7].toLong()
        val pollMs = parts.getOrNull(8)?.toLongOrNull()?.coerceAtLeast(1L) ?: 4L
        val strategy = normalizeAtomicWaitStrategy(parts.getOrNull(9))
        if (strategy == ATOMIC_WAIT_STRATEGY_ROI) {
            roiSessionController.waitPointColor(
                x = x,
                y = y,
                target = target,
                tolerance = tolerance,
                timeoutMs = timeoutMs,
                radiusPx = WAIT_PIXEL_ROI_RADIUS_PX,
            )?.let { roiMatch ->
                writer.write(
                    "OK ${roiMatch.sequence} ${if (roiMatch.matched) 1 else 0} ${roiMatch.x ?: -1} ${roiMatch.y ?: -1} " +
                        "${roiMatch.color?.red ?: -1} ${roiMatch.color?.green ?: -1} ${roiMatch.color?.blue ?: -1} " +
                        "${roiMatch.width} ${roiMatch.height} ${roiMatch.bytes} ${roiMatch.format} ${roiMatch.frameSourceType} " +
                        "${roiMatch.frameAcquireWaitMs} ${roiMatch.frameAnalysisMs} ${roiMatch.matchedFrameElapsedMs} ${roiMatch.roiLastFrameIntervalMs} ${roiMatch.roiAverageFrameIntervalMs}"
                )
                writer.newLine()
                writer.flush()
                val durationMs = (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L)
                stats.recordCommand("WAIT_PIXEL_ROI", durationMs)
                bridgeLog(
                    "command WAIT_PIXEL_ROI seq=${roiMatch.sequence} matched=${roiMatch.matched} x=${roiMatch.x} y=${roiMatch.y} " +
                        "color=${roiMatch.color?.toHex()} durationMs=$durationMs frameAcquireWaitMs=${roiMatch.frameAcquireWaitMs} " +
                        "analysisMs=${roiMatch.frameAnalysisMs} matchedFrameElapsedMs=${roiMatch.matchedFrameElapsedMs} " +
                        "roiLastFrameIntervalMs=${roiMatch.roiLastFrameIntervalMs} roiAverageFrameIntervalMs=${roiMatch.roiAverageFrameIntervalMs}"
                )
                return
            }
            val durationMs = (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L)
            writer.write(
                "OK -1 0 -1 -1 -1 -1 -1 -1 -1 -1 rgba_8888 ${RootVideoBridgeDefaults.FRAME_SOURCE_TYPE}_roi " +
                    "$timeoutMs 0 -1 ${roiSessionController.lastFrameIntervalMs()} ${roiSessionController.averageFrameIntervalMs()}"
            )
            writer.newLine()
            writer.flush()
            stats.recordCommand("WAIT_PIXEL_ROI_TIMEOUT", durationMs)
            bridgeLog(
                "command WAIT_PIXEL_ROI seq=-1 matched=false durationMs=$durationMs frameAcquireWaitMs=$timeoutMs analysisMs=0 " +
                    "roiLastFrameIntervalMs=${roiSessionController.lastFrameIntervalMs()} roiAverageFrameIntervalMs=${roiSessionController.averageFrameIntervalMs()}"
            )
            return
        }
        val frameAtFallbackStart = latestFrameRef.get() ?: run {
            writer.write("ERR no_frame:${lastErrorRef.get().orEmpty()}")
            writer.newLine()
            writer.flush()
            stats.recordCommand("WAIT_PIXEL_ERR", (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L))
            return
        }
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var lastSequence = -1L
        var totalAnalysisMs = 0L
        while (SystemClock.elapsedRealtime() <= deadline) {
            val frame = latestFrameRef.get() ?: frameAtFallbackStart
            if (frame.sequence > lastSequence) {
                lastSequence = frame.sequence
                val clampedX = x.coerceIn(0, frame.pixelBuffer.width - 1)
                val clampedY = y.coerceIn(0, frame.pixelBuffer.height - 1)
                val analysisStartedAtMs = SystemClock.elapsedRealtime()
                val color = frame.pixelBuffer.bridgeColorAt(clampedX, clampedY, jni)
                val analysisMs = (SystemClock.elapsedRealtime() - analysisStartedAtMs).coerceAtLeast(0L)
                totalAnalysisMs += analysisMs
                if (colorCloseEnough(color, target, tolerance)) {
                    val durationMs = (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L)
                    val frameAcquireWaitMs = (durationMs - totalAnalysisMs).coerceAtLeast(0L)
                    writer.write(
                        "OK ${frame.sequence} 1 $clampedX $clampedY ${color.red} ${color.green} ${color.blue} " +
                            "${frame.pixelBuffer.width} ${frame.pixelBuffer.height} ${frame.pixelBuffer.byteCount} ${frame.pixelBuffer.layout} ${RootVideoBridgeDefaults.FRAME_SOURCE_TYPE}_full_frame $frameAcquireWaitMs $totalAnalysisMs"
                    )
                    writer.newLine()
                    writer.flush()
                    stats.recordCommand("WAIT_PIXEL", durationMs)
                    bridgeLog(
                        "command WAIT_PIXEL seq=${frame.sequence} matched=true x=$clampedX y=$clampedY color=${color.toHex()} durationMs=$durationMs frameAcquireWaitMs=$frameAcquireWaitMs analysisMs=$totalAnalysisMs"
                    )
                    return
                }
            }
            Thread.sleep(pollMs)
        }
        val frame = latestFrameRef.get()
        val durationMs = (SystemClock.elapsedRealtime() - commandStartedAtMs).coerceAtLeast(0L)
        val frameAcquireWaitMs = (durationMs - totalAnalysisMs).coerceAtLeast(0L)
        writer.write(
            "OK ${frame?.sequence ?: -1L} 0 -1 -1 -1 -1 -1 ${frame?.pixelBuffer?.width ?: -1} ${frame?.pixelBuffer?.height ?: -1} ${frame?.pixelBuffer?.byteCount ?: -1} ${frame?.pixelBuffer?.layout ?: "unknown"} ${RootVideoBridgeDefaults.FRAME_SOURCE_TYPE}_full_frame $frameAcquireWaitMs $totalAnalysisMs"
        )
        writer.newLine()
        writer.flush()
        stats.recordCommand("WAIT_PIXEL_TIMEOUT", durationMs)
        bridgeLog("command WAIT_PIXEL seq=${frame?.sequence ?: -1L} matched=false durationMs=$durationMs frameAcquireWaitMs=$frameAcquireWaitMs analysisMs=$totalAnalysisMs")
    }

    private companion object {
        const val FRAME_WAIT_TIMEOUT_MS: Long = 1_000L
        const val ROI_FRAME_WAIT_TIMEOUT_MS: Long = 500L
        const val PIXEL_ROI_RADIUS_PX: Int = 16
        const val WAIT_PIXEL_ROI_RADIUS_PX: Int = 16
    }
}

private class RootVideoBridgeStats {
    @Volatile
    var captureCount: Long = 0L

    @Volatile
    var lastCaptureDurationMs: Long = -1L

    @Volatile
    var maxCaptureDurationMs: Long = -1L

    @Volatile
    var totalCaptureDurationMs: Long = 0L

    @Volatile
    var lastCopyDurationMs: Long = -1L

    @Volatile
    var maxCopyDurationMs: Long = -1L

    @Volatile
    var totalCopyDurationMs: Long = 0L

    @Volatile
    var lastFrameIntervalMs: Long = -1L

    @Volatile
    var totalFrameIntervalMs: Long = 0L

    @Volatile
    var previousCaptureAtMs: Long = -1L

    @Volatile
    var lastCommandName: String = "none"

    @Volatile
    var lastCommandDurationMs: Long = -1L

    fun recordCapture(durationMs: Long, copyDurationMs: Long) {
        val now = SystemClock.elapsedRealtime()
        captureCount += 1L
        lastCaptureDurationMs = durationMs
        totalCaptureDurationMs += durationMs
        lastCopyDurationMs = copyDurationMs
        totalCopyDurationMs += copyDurationMs
        if (previousCaptureAtMs >= 0L) {
            lastFrameIntervalMs = (now - previousCaptureAtMs).coerceAtLeast(0L)
            totalFrameIntervalMs += lastFrameIntervalMs
        }
        previousCaptureAtMs = now
        if (durationMs > maxCaptureDurationMs) {
            maxCaptureDurationMs = durationMs
        }
        if (copyDurationMs > maxCopyDurationMs) {
            maxCopyDurationMs = copyDurationMs
        }
        if (captureCount <= 3L || captureCount % 60L == 0L) {
            bridgeLog(
                "capture_stats count=$captureCount lastCaptureMs=$lastCaptureDurationMs avgCaptureMs=${averageCaptureDurationMs()} maxCaptureMs=$maxCaptureDurationMs lastCopyMs=$lastCopyDurationMs avgCopyMs=${averageCopyDurationMs()} maxCopyMs=$maxCopyDurationMs lastFrameIntervalMs=$lastFrameIntervalMs avgFrameIntervalMs=${averageFrameIntervalMs()}"
            )
        }
    }

    fun recordCommand(name: String, durationMs: Long) {
        lastCommandName = name
        lastCommandDurationMs = durationMs
    }

    fun averageCaptureDurationMs(): Long =
        if (captureCount <= 0L) -1L else totalCaptureDurationMs / captureCount

    fun averageCopyDurationMs(): Long =
        if (captureCount <= 0L) -1L else totalCopyDurationMs / captureCount

    fun averageFrameIntervalMs(): Long =
        if (captureCount <= 1L) -1L else totalFrameIntervalMs / (captureCount - 1L)
}

internal data class RootVideoBridgeFrame(
    val sequence: Long,
    val capturedAtEpochMs: Long,
    val pixelBuffer: BridgeFramePixelBuffer,
)

internal data class RootVideoBridgeLatestFrame(
    val sequence: Long,
    val capturedAtEpochMs: Long,
    val pixelBuffer: FramePixelBuffer,
    val frameSourceType: String,
)

data class RootVideoBridgeStateSnapshot(
    val bridgeProtocol: Int,
    val captureCount: Long,
    val lastCaptureMs: Long,
    val averageCaptureMs: Long,
    val maxCaptureMs: Long,
    val lastCopyMs: Long,
    val averageCopyMs: Long,
    val maxCopyMs: Long,
    val lastFrameIntervalMs: Long,
    val averageFrameIntervalMs: Long,
    val roiHitCount: Long,
    val roiLastWaitMs: Long,
    val roiAverageWaitMs: Long,
    val roiLastFrameIntervalMs: Long,
    val roiAverageFrameIntervalMs: Long,
    val roiLastCommand: String,
    val roiLastSourceType: String,
    val lastCommand: String,
    val lastCommandMs: Long,
)

internal class RootVideoStreamBridgeClient(
    private val host: String = "127.0.0.1",
    private val port: Int = RootVideoBridgeDefaults.PORT,
    private val connectTimeoutMs: Int = 500,
    private val readTimeoutMs: Int = 5_000,
) {
    fun ping(): Boolean = runCatching {
        request("PING").startsWith("OK PONG")
    }.getOrDefault(false)

    fun latestFrame(): RootVideoBridgeLatestFrame {
        Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = readTimeoutMs
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
            writer.write("LATEST")
            writer.newLine()
            writer.flush()

            val input = socket.getInputStream()
            val header = input.readProtocolLine() ?: error("Empty root video bridge response")
            check(header.startsWith("OK ")) { "Root video bridge error: $header" }
            val parts = header.split(' ')
            require(parts.size >= 9) { "Invalid root video bridge header: $header" }
            val sequence = parts[1].toLong()
            val capturedAtEpochMs = parts[2].toLong()
            val width = parts[3].toInt()
            val height = parts[4].toInt()
            val pixelStride = parts[5].toInt()
            val rowStride = parts[6].toInt()
            val bytes = parts[7].toInt()
            val frameSourceType = parts[8]
            val pixels = ByteArray(bytes)
            var offset = 0
            while (offset < bytes) {
                val read = input.read(pixels, offset, bytes - offset)
                if (read < 0) {
                    error("Unexpected EOF while reading root video frame")
                }
                offset += read
            }
            return RootVideoBridgeLatestFrame(
                sequence = sequence,
                capturedAtEpochMs = capturedAtEpochMs,
                pixelBuffer = FramePixelBuffer(
                    width = width,
                    height = height,
                    pixelStride = pixelStride,
                    rowStride = rowStride,
                    pixels = pixels,
                ),
                frameSourceType = frameSourceType,
            )
        }
    }

    fun samplePixel(x: Int, y: Int): RootVideoBridgePixelSample {
        val header = request("PIXEL $x $y")
        check(header.startsWith("OK ")) { "Root video bridge error: $header" }
        val parts = header.split(' ')
        require(parts.size >= 12) { "Invalid root video bridge pixel header: $header" }
        return RootVideoBridgePixelSample(
            sequence = parts[1].toLong(),
            x = parts[2].toInt(),
            y = parts[3].toInt(),
            color = RgbColor(
                red = parts[4].toInt(),
                green = parts[5].toInt(),
                blue = parts[6].toInt(),
            ),
            width = parts[7].toInt(),
            height = parts[8].toInt(),
            bytes = parts[9].toInt(),
            format = parts[10],
            frameSourceType = parts[11],
        )
    }

    fun findColor(
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): RootVideoBridgeColorMatch {
        val header = request(
            "FIND ${target.red} ${target.green} ${target.blue} $tolerance ${x ?: -1} ${y ?: -1} ${x2 ?: -1} ${y2 ?: -1}"
        )
        check(header.startsWith("OK ")) { "Root video bridge error: $header" }
        val parts = header.split(' ')
        require(parts.size >= 10) { "Invalid root video bridge find header: $header" }
        val matched = parts[2] == "1"
        return RootVideoBridgeColorMatch(
            sequence = parts[1].toLong(),
            matched = matched,
            width = parts[3].toInt(),
            height = parts[4].toInt(),
            bytes = parts[5].toInt(),
            format = parts[6],
            frameSourceType = parts[7],
            frameAcquireWaitMs = parts[8].toLong(),
            frameAnalysisMs = parts[9].toLong(),
            x = if (matched) parts[10].toInt() else null,
            y = if (matched) parts[11].toInt() else null,
            color = if (matched) {
                RgbColor(
                    red = parts[12].toInt(),
                    green = parts[13].toInt(),
                    blue = parts[14].toInt(),
                )
            } else {
                null
            },
        )
    }

    fun waitPixel(
        target: RgbColor,
        tolerance: Int,
        x: Int,
        y: Int,
        timeoutMs: Long,
        pollMs: Long = 4L,
        strategy: String? = null,
    ): RootVideoBridgeWaitPixelResult {
        val normalizedStrategy = normalizeAtomicWaitStrategy(strategy)
        val header = request(
            "WAIT_PIXEL ${target.red} ${target.green} ${target.blue} $tolerance $x $y $timeoutMs $pollMs $normalizedStrategy"
        )
        check(header.startsWith("OK ")) { "Root video bridge error: $header" }
        val parts = header.split(' ')
        require(parts.size >= 15) { "Invalid root video bridge wait pixel header: $header" }
        val matched = parts[2] == "1"
        val hasMatchedFrameElapsedMs = parts.size >= 18
        return RootVideoBridgeWaitPixelResult(
            sequence = parts[1].toLong(),
            matched = matched,
            width = parts[8].toInt(),
            height = parts[9].toInt(),
            bytes = parts[10].toInt(),
            format = parts[11],
            frameSourceType = parts[12],
            frameAcquireWaitMs = parts[13].toLong(),
            frameAnalysisMs = parts[14].toLong(),
            matchedFrameElapsedMs = if (hasMatchedFrameElapsedMs) parts[15].toLong() else -1L,
            roiLastFrameIntervalMs = parts[if (hasMatchedFrameElapsedMs) 16 else 15].toLong(),
            roiAverageFrameIntervalMs = parts[if (hasMatchedFrameElapsedMs) 17 else 16].toLong(),
            x = if (matched) parts[3].toInt() else null,
            y = if (matched) parts[4].toInt() else null,
            color = if (matched) {
                RgbColor(
                    red = parts[5].toInt(),
                    green = parts[6].toInt(),
                    blue = parts[7].toInt(),
                )
            } else {
                null
            },
        )
    }

    fun state(): String = request("STATE")

    fun stateSnapshot(): RootVideoBridgeStateSnapshot? {
        val state = state()
        if (!state.startsWith("OK ")) {
            return null
        }
        val metrics = state.split(' ')
            .drop(4)
            .mapNotNull { token ->
                val parts = token.split('=', limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()
        return RootVideoBridgeStateSnapshot(
            bridgeProtocol = metrics["bridgeProtocol"]?.toIntOrNull() ?: -1,
            captureCount = metrics["captureCount"]?.toLongOrNull() ?: -1L,
            lastCaptureMs = metrics["lastCaptureMs"]?.toLongOrNull() ?: -1L,
            averageCaptureMs = metrics["avgCaptureMs"]?.toLongOrNull() ?: -1L,
            maxCaptureMs = metrics["maxCaptureMs"]?.toLongOrNull() ?: -1L,
            lastCopyMs = metrics["lastCopyMs"]?.toLongOrNull() ?: -1L,
            averageCopyMs = metrics["avgCopyMs"]?.toLongOrNull() ?: -1L,
            maxCopyMs = metrics["maxCopyMs"]?.toLongOrNull() ?: -1L,
            lastFrameIntervalMs = metrics["lastFrameIntervalMs"]?.toLongOrNull() ?: -1L,
            averageFrameIntervalMs = metrics["avgFrameIntervalMs"]?.toLongOrNull() ?: -1L,
            roiHitCount = metrics["roiHitCount"]?.toLongOrNull() ?: -1L,
            roiLastWaitMs = metrics["roiLastWaitMs"]?.toLongOrNull() ?: -1L,
            roiAverageWaitMs = metrics["roiAvgWaitMs"]?.toLongOrNull() ?: -1L,
            roiLastFrameIntervalMs = metrics["roiLastFrameIntervalMs"]?.toLongOrNull() ?: -1L,
            roiAverageFrameIntervalMs = metrics["roiAvgFrameIntervalMs"]?.toLongOrNull() ?: -1L,
            roiLastCommand = metrics["roiLastCommand"] ?: "unknown",
            roiLastSourceType = metrics["roiLastSourceType"] ?: "unknown",
            lastCommand = metrics["lastCommand"] ?: "unknown",
            lastCommandMs = metrics["lastCommandMs"]?.toLongOrNull() ?: -1L,
        )
    }

    fun shutdown() {
        runCatching { request("SHUTDOWN") }
    }

    private fun request(command: String): String =
        Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = readTimeoutMs
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
            writer.write(command)
            writer.newLine()
            writer.flush()
            socket.getInputStream().readProtocolLine() ?: error("Empty root video bridge response")
        }
}

internal data class RootVideoBridgePixelSample(
    val sequence: Long,
    val x: Int,
    val y: Int,
    val color: RgbColor,
    val width: Int,
    val height: Int,
    val bytes: Int,
    val format: String,
    val frameSourceType: String,
)

internal data class RootVideoBridgeColorMatch(
    val sequence: Long,
    val matched: Boolean,
    val width: Int,
    val height: Int,
    val bytes: Int,
    val format: String,
    val frameSourceType: String,
    val frameAcquireWaitMs: Long,
    val frameAnalysisMs: Long,
    val x: Int?,
    val y: Int?,
    val color: RgbColor?,
)

internal data class RootVideoBridgeWaitPixelResult(
    val sequence: Long,
    val matched: Boolean,
    val width: Int,
    val height: Int,
    val bytes: Int,
    val format: String,
    val frameSourceType: String,
    val frameAcquireWaitMs: Long,
    val frameAnalysisMs: Long,
    val matchedFrameElapsedMs: Long,
    val roiLastFrameIntervalMs: Long,
    val roiAverageFrameIntervalMs: Long,
    val x: Int?,
    val y: Int?,
    val color: RgbColor?,
)

private fun java.io.InputStream.readProtocolLine(): String? {
    val buffer = StringBuilder()
    while (true) {
        val next = read()
        if (next < 0) {
            return if (buffer.isEmpty()) null else buffer.toString()
        }
        if (next == '\n'.code) {
            return buffer.toString()
        }
        if (next != '\r'.code) {
            buffer.append(next.toChar())
        }
    }
}

private fun bridgeLog(message: String) {
    runCatching {
        FileWriter(File(RootVideoBridgeDefaults.LOG_PATH), true).use { writer ->
            writer.append(System.currentTimeMillis().toString())
            writer.append(' ')
            writer.append(message)
            writer.append('\n')
        }
    }
}

internal class RootVideoStreamFrameSourceRuntime(
    private val shell: com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor,
    private val rootRuntime: com.dazecake.autodroidx.runtime.root.RootRuntime,
    private val agentJarPath: String = "/data/local/tmp/autodroidx-agent.jar",
    private val bridgeEntryClass: String = "com.dazecake.autodroidx.runtime.vision.RootVideoStreamBridge",
    private val bridgeClient: RootVideoStreamBridgeClient = RootVideoStreamBridgeClient(),
) : FrameSourceRuntime, StreamCapableFrameSourceRuntime {
    @Volatile
    private var bridgeProcess: Process? = null

    override fun state(): FrameSourceState {
        val rootEnabled = rootRuntime.state().enabled
        val bridgeReady = if (rootEnabled) isBridgeReachable() else false
        val bridgeState = if (bridgeReady) bridgeStateOrNull() else null
        return FrameSourceState(
            enabled = rootEnabled,
            providerName = "root_video_stream_source",
            detail = when {
                !rootEnabled -> "root_unavailable"
                bridgeReady && bridgeState != null -> "bridge_ready:${bridgeState}"
                bridgeReady -> "bridge_ready:legacy_protocol"
                else -> "bridge_idle"
            },
        )
    }

    override fun onStreamSessionStart() {
        if (!rootRuntime.state().enabled) {
            return
        }
        if (isCompatibleBridgeReady()) {
            return
        }
        cleanupBridge()
        val process = ProcessBuilder(
            "/system/bin/sh",
            "-c",
            "su -c ${shell.quote("CLASSPATH=$agentJarPath app_process / $bridgeEntryClass ${RootVideoBridgeDefaults.PORT}")}",
        )
            .redirectErrorStream(true)
            .start()
        bridgeProcess = process
        repeat(20) {
            if (isCompatibleBridgeReady()) {
                return
            }
            Thread.sleep(100)
        }
        error("Timed out waiting for root video stream bridge")
    }

    override fun onStreamSessionStop() {
        runCatching { bridgeClient.shutdown() }
        bridgeProcess?.destroy()
        bridgeProcess = null
    }

    override fun captureFrame(): CapturedFrame? {
        if (!rootRuntime.state().enabled) {
            return null
        }
        val frame = bridgeClient.latestFrame()
        return CapturedFrame(
            providerName = RootVideoBridgeDefaults.PROVIDER_NAME,
            remotePath = null,
            format = frame.pixelBuffer.layout,
            bytes = frame.pixelBuffer.pixels.size,
            frameSourceType = frame.frameSourceType,
            pixelBuffer = frame.pixelBuffer,
        )
    }

    private fun isBridgeReachable(): Boolean =
        runCatching { bridgeClient.ping() }.getOrDefault(false)

    private fun bridgeStateOrNull(): String? =
        runCatching { bridgeClient.state() }
            .getOrNull()
            ?.takeIf { it.startsWith("OK ") }

    private fun isCompatibleBridgeReady(): Boolean =
        isBridgeReachable() && bridgeStateOrNull() != null

    private fun cleanupBridge() {
        runCatching { bridgeClient.shutdown() }
        runCatching { shell.run("su -c ${shell.quote("rm -f ${RootVideoBridgeDefaults.LOG_PATH}")}") }
        runCatching {
            shell.run(
                "su -c ${
                    shell.quote(
                        "for pid in \$(ps -A -o PID,ARGS | grep '[R]ootVideoStreamBridge' | awk '{print \$1}'); do kill -9 \$pid; done"
                    )
                }"
            )
        }
        repeat(10) {
            if (!isBridgeReachable()) {
                bridgeProcess = null
                return
            }
            Thread.sleep(100)
        }
        bridgeProcess = null
    }
}

private fun bridgeNormalizeBounds(width: Int, height: Int, x: Int, y: Int, x2: Int, y2: Int): RegionBounds =
    RegionBounds(
        left = minOf(x, x2).coerceIn(0, width - 1),
        top = minOf(y, y2).coerceIn(0, height - 1),
        right = maxOf(x, x2).coerceIn(0, width - 1),
        bottom = maxOf(y, y2).coerceIn(0, height - 1),
    )

private fun bridgeFindColor(
    buffer: BridgeFramePixelBuffer,
    target: RgbColor,
    tolerance: Int,
    bounds: RegionBounds,
    jni: JNI,
): Triple<Int, Int, RgbColor>? {
    val stepX = (bounds.width / 96).coerceAtLeast(1)
    val stepY = (bounds.height / 96).coerceAtLeast(1)
    if (jni.isLoaded()) {
        runCatching {
            jni.findColorRgbaDirect(
                buffer = buffer.directBuffer,
                width = buffer.width,
                height = buffer.height,
                rowStride = buffer.rowStride,
                pixelStride = buffer.pixelStride,
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom,
                targetRed = target.red,
                targetGreen = target.green,
                targetBlue = target.blue,
                tolerance = tolerance,
                stepX = stepX,
                stepY = stepY,
            )
        }.getOrNull()?.let { result ->
            if (result.size >= 3) {
                val packed = result[2].toInt()
                return Triple(
                    result[0].toInt(),
                    result[1].toInt(),
                    RgbColor(
                        red = (packed shr 16) and 0xFF,
                        green = (packed shr 8) and 0xFF,
                        blue = packed and 0xFF,
                    ),
                )
            }
        }
    }
    for (py in bounds.top..bounds.bottom step stepY) {
        for (px in bounds.left..bounds.right step stepX) {
            val color = buffer.bridgeColorAt(px, py, jni)
            if (colorCloseEnough(color, target, tolerance)) {
                return Triple(px, py, color)
            }
        }
    }
    return null
}

private fun BridgeFramePixelBuffer.bridgeColorAt(x: Int, y: Int, jni: JNI): RgbColor {
    val offset = y * rowStride + x * pixelStride
    require(offset >= 0 && offset + 2 < byteCount) {
        "Pixel offset out of bounds: x=$x y=$y offset=$offset size=$byteCount"
    }
    if (jni.isLoaded()) {
        runCatching {
            val packed = jni.samplePixelRgbaDirect(
                buffer = directBuffer,
                rowStride = rowStride,
                pixelStride = pixelStride,
                x = x,
                y = y,
            )
            if (packed >= 0) {
                return RgbColor(
                    red = (packed shr 16) and 0xFF,
                    green = (packed shr 8) and 0xFF,
                    blue = packed and 0xFF,
                )
            }
        }
    }
    val duplicate = directBuffer.duplicate()
    return when (layout) {
        "rgba_8888" -> RgbColor(
            red = duplicate.get(offset).toInt() and 0xFF,
            green = duplicate.get(offset + 1).toInt() and 0xFF,
            blue = duplicate.get(offset + 2).toInt() and 0xFF,
        )
        else -> error("Unsupported pixel buffer layout: $layout")
    }
}

private data class BridgeDisplayInfoSnapshot(
    val width: Int,
    val height: Int,
    val rotation: Int,
    val layerStack: Int,
)

private data class BridgePointFrameSample(
    val sequence: Long,
    val x: Int,
    val y: Int,
    val color: RgbColor,
    val width: Int,
    val height: Int,
    val bytes: Int,
    val format: String,
    val frameSourceType: String,
)

private data class BridgeWaitPointColorResult(
    val sequence: Long,
    val matched: Boolean,
    val x: Int?,
    val y: Int?,
    val color: RgbColor?,
    val width: Int,
    val height: Int,
    val bytes: Int,
    val format: String,
    val frameSourceType: String,
    val frameAcquireWaitMs: Long,
    val frameAnalysisMs: Long,
    val matchedFrameElapsedMs: Long,
    val roiLastFrameIntervalMs: Long,
    val roiAverageFrameIntervalMs: Long,
)

private data class BridgeRoiSessionConfig(
    val centerX: Int,
    val centerY: Int,
    val radiusPx: Int,
    val crop: Rect,
)

private class BridgeAtomicRoiSessionController {
    private var config: BridgeRoiSessionConfig? = null
    private var session: BridgeSurfaceControlMirrorSession? = null
    private var sequence: Long = 0L
    private var hitCount: Long = 0L
    private var totalWaitMs: Long = 0L
    private var lastWaitDurationMs: Long = -1L
    private var lastCommand: String = "none"
    private var lastSourceType: String = "none"
    private var previousFrameAtMs: Long = -1L
    private var lastFrameIntervalMs: Long = -1L
    private var totalFrameIntervalMs: Long = 0L
    private var frameIntervalCount: Long = 0L

    @Synchronized
    fun acquirePointFrame(
        x: Int,
        y: Int,
        radiusPx: Int,
        timeoutMs: Long,
    ): BridgePointFrameSample? {
        val configured = ensureSession(x, y, radiusPx) ?: return null
        val startedAtMs = SystemClock.elapsedRealtime()
        val acquiredFrame = session?.acquireNextPixelBuffer(timeoutMs) ?: return null
        recordFrameArrival(acquiredFrame.acquiredAtElapsedMs)
        sequence += 1L
        recordWait(
            command = "PIXEL_ROI",
            waitMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
            sourceType = "root_video_stream_bridge_roi",
        )
        val pixelBuffer = acquiredFrame.pixelBuffer
        val localX = (x - configured.crop.left).coerceIn(0, pixelBuffer.width - 1)
        val localY = (y - configured.crop.top).coerceIn(0, pixelBuffer.height - 1)
        val color = pixelBuffer.bridgeColorAt(localX, localY, JNI())
        return BridgePointFrameSample(
            sequence = sequence,
            x = localX + configured.crop.left,
            y = localY + configured.crop.top,
            color = color,
            width = pixelBuffer.width,
            height = pixelBuffer.height,
            bytes = pixelBuffer.byteCount,
            format = pixelBuffer.layout,
            frameSourceType = "root_video_stream_bridge_roi",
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
    ): BridgeWaitPointColorResult? {
        val configured = ensureSession(x, y, radiusPx) ?: return null
        val startedAtMs = SystemClock.elapsedRealtime()
        var totalAnalysisMs = 0L
        val jni = JNI()
        while (SystemClock.elapsedRealtime() - startedAtMs <= timeoutMs) {
            val remainingMs = (timeoutMs - (SystemClock.elapsedRealtime() - startedAtMs)).coerceAtLeast(1L)
            val acquiredFrame = session?.acquireNextPixelBuffer(remainingMs) ?: break
            recordFrameArrival(acquiredFrame.acquiredAtElapsedMs)
            sequence += 1L
            val pixelBuffer = acquiredFrame.pixelBuffer
            val localX = (x - configured.crop.left).coerceIn(0, pixelBuffer.width - 1)
            val localY = (y - configured.crop.top).coerceIn(0, pixelBuffer.height - 1)
            val analysisStartedAtMs = SystemClock.elapsedRealtime()
            val color = pixelBuffer.bridgeColorAt(localX, localY, jni)
            totalAnalysisMs += (SystemClock.elapsedRealtime() - analysisStartedAtMs).coerceAtLeast(0L)
            if (colorCloseEnough(color, target, tolerance)) {
                val totalDurationMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                val waitMs = (totalDurationMs - totalAnalysisMs).coerceAtLeast(0L)
                recordWait(
                    command = "WAIT_PIXEL_ROI",
                    waitMs = waitMs,
                    sourceType = "root_video_stream_bridge_roi",
                )
                return BridgeWaitPointColorResult(
                    sequence = sequence,
                    matched = true,
                    x = localX + configured.crop.left,
                    y = localY + configured.crop.top,
                    color = color,
                    width = pixelBuffer.width,
                    height = pixelBuffer.height,
                    bytes = pixelBuffer.byteCount,
                    format = pixelBuffer.layout,
                    frameSourceType = "root_video_stream_bridge_roi",
                    frameAcquireWaitMs = waitMs,
                    frameAnalysisMs = totalAnalysisMs,
                    matchedFrameElapsedMs = acquiredFrame.acquiredAtElapsedMs,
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
        previousFrameAtMs = -1L
        lastFrameIntervalMs = -1L
        totalFrameIntervalMs = 0L
        frameIntervalCount = 0L
    }

    @Synchronized
    fun hitCount(): Long = hitCount

    @Synchronized
    fun lastWaitMs(): Long = lastWaitDurationMs

    @Synchronized
    fun averageWaitMs(): Long = if (hitCount <= 0L) -1L else totalWaitMs / hitCount

    @Synchronized
    fun lastFrameIntervalMs(): Long = lastFrameIntervalMs

    @Synchronized
    fun averageFrameIntervalMs(): Long =
        if (frameIntervalCount <= 0L) -1L else totalFrameIntervalMs / frameIntervalCount

    @Synchronized
    fun lastCommandName(): String = lastCommand

    @Synchronized
    fun lastSourceType(): String = lastSourceType

    private fun ensureSession(x: Int, y: Int, radiusPx: Int): BridgeRoiSessionConfig? {
        val displayInfo = loadBridgeDisplayInfo()
        val crop = Rect(
            (x - radiusPx).coerceIn(0, displayInfo.width - 1),
            (y - radiusPx).coerceIn(0, displayInfo.height - 1),
            (x + radiusPx + 1).coerceIn(1, displayInfo.width),
            (y + radiusPx + 1).coerceIn(1, displayInfo.height),
        )
        val nextConfig = BridgeRoiSessionConfig(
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
            createBridgeMirrorSession(
                sessionName = "adx_root_video_stream_roi",
                sourceCrop = crop,
            )
        }.getOrNull()
        config = session?.let { nextConfig }
        return config
    }

    private fun recordWait(command: String, waitMs: Long, sourceType: String) {
        hitCount += 1L
        totalWaitMs += waitMs
        lastWaitDurationMs = waitMs
        lastCommand = command
        lastSourceType = sourceType
    }

    private fun recordFrameArrival(nowMs: Long = SystemClock.elapsedRealtime()) {
        if (previousFrameAtMs >= 0L) {
            lastFrameIntervalMs = (nowMs - previousFrameAtMs).coerceAtLeast(0L)
            totalFrameIntervalMs += lastFrameIntervalMs
            frameIntervalCount += 1L
        }
        previousFrameAtMs = nowMs
    }
}

private class BridgeSurfaceControlMirrorSession(
    private val imageReader: ImageReader,
    private val displayToken: Any,
    private val destroyDisplay: java.lang.reflect.Method,
    private val width: Int,
    private val height: Int,
    private val frameBufferPool: BridgeFrameDirectBufferPool,
) : AutoCloseable {
    fun acquireNextPixelBuffer(timeoutMs: Long): BridgeAcquiredFrame? {
        val waitDeadlineMs = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() <= waitDeadlineMs) {
            val image = imageReader.acquireLatestImage()
            if (image != null) {
                val acquiredAtElapsedMs = SystemClock.elapsedRealtime()
                return BridgeAcquiredFrame(
                    pixelBuffer = image.toBridgeFramePixelBuffer(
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

private data class BridgeAcquiredFrame(
    val pixelBuffer: BridgeFramePixelBuffer,
    val acquiredAtElapsedMs: Long,
)

internal data class BridgeFramePixelBuffer(
    val width: Int,
    val height: Int,
    val pixelStride: Int,
    val rowStride: Int,
    val byteCount: Int,
    val layout: String = "rgba_8888",
    val directBuffer: ByteBuffer,
) {
    fun copyToByteArray(): ByteArray {
        val duplicate = directBuffer.duplicate()
        duplicate.position(0)
        val bytes = ByteArray(byteCount)
        duplicate.get(bytes)
        return bytes
    }
}

private class BridgeFrameDirectBufferPool(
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

private fun createBridgeMirrorSession(
    sessionName: String = "adx_root_video_stream",
    sourceCrop: Rect? = null,
): BridgeSurfaceControlMirrorSession {
    val displayInfo = loadBridgeDisplayInfo()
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
    val displayToken = requireNotNull(createDisplay.invoke(null, sessionName, false)) {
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
    return BridgeSurfaceControlMirrorSession(
        imageReader = imageReader,
        displayToken = displayToken,
        destroyDisplay = destroyDisplay,
        width = outputWidth,
        height = outputHeight,
        frameBufferPool = BridgeFrameDirectBufferPool(slotCount = 8),
    )
}

private fun allowHiddenApisForBridge() {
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

private fun loadBridgeDisplayInfo(): BridgeDisplayInfoSnapshot {
    val displayManagerGlobalClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
    val getInstance = displayManagerGlobalClass.getDeclaredMethod("getInstance").apply { isAccessible = true }
    val getDisplayInfo = displayManagerGlobalClass.getDeclaredMethod(
        "getDisplayInfo",
        Int::class.javaPrimitiveType,
    ).apply { isAccessible = true }
    val global = getInstance.invoke(null)
    val displayInfo = getDisplayInfo.invoke(global, 0) ?: error("DisplayInfo unavailable")
    val infoClass = displayInfo.javaClass
    return BridgeDisplayInfoSnapshot(
        width = infoClass.getDeclaredField("logicalWidth").apply { isAccessible = true }.getInt(displayInfo),
        height = infoClass.getDeclaredField("logicalHeight").apply { isAccessible = true }.getInt(displayInfo),
        rotation = infoClass.getDeclaredField("rotation").apply { isAccessible = true }.getInt(displayInfo),
        layerStack = infoClass.getDeclaredField("layerStack").apply { isAccessible = true }.getInt(displayInfo),
    )
}

private fun Image.toBridgeFramePixelBuffer(
    width: Int,
    height: Int,
    bufferPool: BridgeFrameDirectBufferPool,
): BridgeFramePixelBuffer {
    val plane = planes.firstOrNull() ?: error("Image has no planes")
    val source = plane.buffer.duplicate()
    source.position(0)
    val copyStartedAtMs = SystemClock.elapsedRealtime()
    val directBuffer = bufferPool.acquire(source.remaining())
    return try {
        directBuffer.put(source)
        directBuffer.position(0)
        BridgeFramePixelBuffer(
            width = width,
            height = height,
            pixelStride = plane.pixelStride,
            rowStride = plane.rowStride,
            byteCount = directBuffer.limit(),
            layout = "rgba_8888",
            directBuffer = directBuffer,
        )
    } finally {
        val copyDurationMs = (SystemClock.elapsedRealtime() - copyStartedAtMs).coerceAtLeast(0L)
        BridgeCopyMetricsHolder.lastCopyDurationMs = copyDurationMs
        close()
    }
}

private object BridgeCopyMetricsHolder {
    @Volatile
    var lastCopyDurationMs: Long = -1L
}

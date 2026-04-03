package com.dazecake.autodroidx.runtime.vision.stream

import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import java.util.concurrent.atomic.AtomicBoolean

data class StreamSessionStatus(
    val running: Boolean,
    val intervalMs: Int,
    val capturedFrames: Long,
    val bufferedFrames: Int,
    val lastCaptureEpochMs: Long?,
    val lastFrameIntervalMs: Long?,
    val averageFrameIntervalMs: Long?,
    val averageCaptureDurationMs: Long?,
    val maxCaptureDurationMs: Long?,
    val latestProvider: String?,
    val latestFrameSourceType: String?,
    val lastError: String?,
)

data class StreamRecentFramesSnapshot(
    val running: Boolean,
    val requestedLimit: Int,
    val availableFrames: Int,
    val frames: List<StreamBufferedFrame>,
)

class StreamSessionRuntime(
    private val streamPipeline: StreamFrameSourcePipeline,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val elapsedRealtimeProvider: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) {
    private val running = AtomicBoolean(false)

    @Volatile
    private var workerThread: Thread? = null

    @Volatile
    private var intervalMs: Int = DEFAULT_INTERVAL_MS

    @Volatile
    private var capturedFrames: Long = 0

    @Volatile
    private var lastCaptureEpochMs: Long? = null

    @Volatile
    private var lastFrameIntervalMs: Long? = null

    @Volatile
    private var totalFrameIntervalMs: Long = 0L

    @Volatile
    private var totalCaptureDurationMs: Long = 0L

    @Volatile
    private var maxCaptureDurationMs: Long = 0L

    @Volatile
    private var latestFrame: CapturedFrame? = null

    @Volatile
    private var lastError: String? = null

    @Volatile
    private var nextSequence: Long = 1L

    fun start(requestedIntervalMs: Int?): StreamSessionStatus = synchronized(this) {
        val normalizedIntervalMs = normalizeIntervalMs(requestedIntervalMs)
        require(streamPipeline.hasAvailableSource()) { "No stream frame source available" }
        intervalMs = normalizedIntervalMs
        if (running.get()) {
            return snapshotStatus()
        }

        capturedFrames = 0
        nextSequence = 1L
        lastCaptureEpochMs = null
        lastFrameIntervalMs = null
        totalFrameIntervalMs = 0L
        totalCaptureDurationMs = 0L
        maxCaptureDurationMs = 0L
        latestFrame = null
        lastError = null
        streamPipeline.onSessionStart()
        running.set(true)
        val thread = Thread(
            {
                var nextTickUptimeMs = elapsedRealtimeProvider()
                while (running.get()) {
                    runCatching {
                        val captureStartedAtUptimeMs = elapsedRealtimeProvider()
                        val frame = streamPipeline.captureFrame()
                        val capturedAtEpochMs = nowProvider()
                        val captureCompletedAtUptimeMs = elapsedRealtimeProvider()
                        val captureDurationMs = (captureCompletedAtUptimeMs - captureStartedAtUptimeMs).coerceAtLeast(0L)
                        val sequence = nextSequence++
                        streamPipeline.publishLatest(frame, sequence, capturedAtEpochMs)
                        latestFrame = frame
                        val previousCaptureEpochMs = lastCaptureEpochMs
                        capturedFrames += 1
                        if (previousCaptureEpochMs != null) {
                            val frameIntervalMs = (capturedAtEpochMs - previousCaptureEpochMs).coerceAtLeast(0L)
                            lastFrameIntervalMs = frameIntervalMs
                            totalFrameIntervalMs += frameIntervalMs
                        }
                        lastCaptureEpochMs = capturedAtEpochMs
                        totalCaptureDurationMs += captureDurationMs
                        if (captureDurationMs > maxCaptureDurationMs) {
                            maxCaptureDurationMs = captureDurationMs
                        }
                        lastError = null
                    }.onFailure { error ->
                        lastError = error.message ?: error::class.java.simpleName
                    }

                    try {
                        nextTickUptimeMs += intervalMs.toLong()
                        val delayMs = nextTickUptimeMs - elapsedRealtimeProvider()
                        if (delayMs > 0L) {
                            Thread.sleep(delayMs)
                        } else {
                            nextTickUptimeMs = elapsedRealtimeProvider()
                        }
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            },
            "adx_stream_session",
        )
        thread.isDaemon = true
        workerThread = thread
        thread.start()
        snapshotStatus()
    }

    fun stop(): StreamSessionStatus = synchronized(this) {
        running.set(false)
        workerThread?.interrupt()
        workerThread?.join(STOP_JOIN_TIMEOUT_MS)
        workerThread = null
        streamPipeline.onSessionStop()
        streamPipeline.clearBuffer()
        snapshotStatus()
    }

    fun status(): StreamSessionStatus = snapshotStatus()

    fun recentFrames(limit: Int): StreamRecentFramesSnapshot {
        val normalizedLimit = limit.coerceIn(1, MAX_RECENT_FRAME_QUERY)
        val frames = streamPipeline.recentFrames(normalizedLimit)
        return StreamRecentFramesSnapshot(
            running = running.get(),
            requestedLimit = normalizedLimit,
            availableFrames = streamPipeline.bufferedFrameCount(),
            frames = frames,
        )
    }

    private fun snapshotStatus(): StreamSessionStatus {
        val frame = latestFrame
        return StreamSessionStatus(
            running = running.get(),
            intervalMs = intervalMs,
            capturedFrames = capturedFrames,
            bufferedFrames = streamPipeline.bufferedFrameCount(),
            lastCaptureEpochMs = lastCaptureEpochMs,
            lastFrameIntervalMs = lastFrameIntervalMs,
            averageFrameIntervalMs = averageFrameIntervalMs(),
            averageCaptureDurationMs = averageCaptureDurationMs(),
            maxCaptureDurationMs = maxCaptureDurationMs.takeIf { capturedFrames > 0 },
            latestProvider = frame?.providerName,
            latestFrameSourceType = frame?.frameSourceType,
            lastError = lastError,
        )
    }

    private fun averageFrameIntervalMs(): Long? =
        if (capturedFrames <= 1L) null else totalFrameIntervalMs / (capturedFrames - 1L)

    private fun averageCaptureDurationMs(): Long? =
        if (capturedFrames <= 0L) null else totalCaptureDurationMs / capturedFrames

    private fun normalizeIntervalMs(requestedIntervalMs: Int?): Int =
        (requestedIntervalMs ?: DEFAULT_INTERVAL_MS).coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)

    private companion object {
        const val DEFAULT_INTERVAL_MS: Int = 250
        const val MIN_INTERVAL_MS: Int = 16
        const val MAX_INTERVAL_MS: Int = 5_000
        const val STOP_JOIN_TIMEOUT_MS: Long = 1_000
        const val MAX_RECENT_FRAME_QUERY: Int = 32
    }
}

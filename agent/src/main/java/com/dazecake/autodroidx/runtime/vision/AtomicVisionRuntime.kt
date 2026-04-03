package com.dazecake.autodroidx.runtime.vision

import java.util.Locale

data class AtomicPixelSampleResult(
    val providerName: String,
    val frameSourceType: String,
    val format: String,
    val bytes: Int,
    val sequence: Long,
    val x: Int,
    val y: Int,
    val color: RgbColor,
)

data class AtomicColorMatchResult(
    val providerName: String,
    val frameSourceType: String,
    val format: String,
    val bytes: Int,
    val sequence: Long,
    val frameAcquireWaitMs: Long,
    val frameAnalysisMs: Long,
    val target: RgbColor,
    val tolerance: Int,
    val matched: Boolean,
    val x: Int?,
    val y: Int?,
    val color: RgbColor?,
)

data class AtomicWaitPixelResult(
    val providerName: String,
    val frameSourceType: String,
    val format: String,
    val bytes: Int,
    val sequence: Long,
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
    val matched: Boolean,
    val x: Int?,
    val y: Int?,
    val color: RgbColor?,
)

interface AtomicVisionRuntime {
    fun isAvailable(): Boolean
    fun samplePixel(x: Int, y: Int): AtomicPixelSampleResult?
    fun findColor(target: RgbColor, tolerance: Int, x: Int?, y: Int?, x2: Int?, y2: Int?): AtomicColorMatchResult?
    fun waitPixel(
        target: RgbColor,
        tolerance: Int,
        x: Int,
        y: Int,
        timeoutMs: Long,
        pollMs: Long = 4L,
        strategy: String? = null,
    ): AtomicWaitPixelResult?
    fun stateSnapshot(): RootVideoBridgeStateSnapshot? = null
    fun measureFullFrameAcquireMs(): Long? = null
}

internal const val ATOMIC_WAIT_STRATEGY_ROI: String = "roi"
internal const val ATOMIC_WAIT_STRATEGY_FULL_FRAME: String = "full_frame"

internal fun normalizeAtomicWaitStrategy(strategy: String?): String {
    val normalized = strategy
        ?.trim()
        ?.replace('-', '_')
        ?.lowercase(Locale.US)
        .orEmpty()
    return when (normalized) {
        "",
        "auto",
        ATOMIC_WAIT_STRATEGY_FULL_FRAME,
        -> ATOMIC_WAIT_STRATEGY_FULL_FRAME

        ATOMIC_WAIT_STRATEGY_ROI -> ATOMIC_WAIT_STRATEGY_ROI
        else -> ATOMIC_WAIT_STRATEGY_FULL_FRAME
    }
}

package com.dazecake.autodroidx.runtime.vision

import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamAnalysisFrame
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamRecentFramesSnapshot
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionStatus

class VisionFrameCoordinator(
    private val snapshotPipeline: SnapshotFrameSourcePipeline,
    private val streamPipeline: StreamFrameSourcePipeline,
    private val streamSessionRuntime: StreamSessionRuntime,
    private val atomicVisionRuntime: AtomicVisionRuntime? = null,
) {
    fun hasSnapshotSource(): Boolean = snapshotPipeline.hasAvailableSource()

    fun hasStreamSource(): Boolean = streamPipeline.hasAvailableSource()

    fun captureSnapshotFrame(): CapturedFrame = snapshotPipeline.captureFrame()

    fun captureSnapshotRegionFrame(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame =
        snapshotPipeline.captureFrameRegion(x, y, x2, y2)

    fun latestAnalysisFrame(): CapturedFrame =
        streamPipeline.latestFrameForAnalysisOrNull() ?: snapshotPipeline.captureFrame()

    fun latestStreamAnalysisFrameOrNull(): StreamAnalysisFrame? =
        streamPipeline.latestStreamAnalysisFrameOrNull()

    fun snapshotDescriptors(): List<FrameSourceDescriptor> = snapshotPipeline.descriptors()

    fun streamDescriptors(): List<FrameSourceDescriptor> = streamPipeline.descriptors()

    fun startStreamSession(intervalMs: Int?): StreamSessionStatus =
        streamSessionRuntime.start(intervalMs)

    fun streamSessionStatus(): StreamSessionStatus = streamSessionRuntime.status()

    fun stopStreamSession(): StreamSessionStatus = streamSessionRuntime.stop()

    fun recentStreamFrames(limit: Int): StreamRecentFramesSnapshot =
        streamSessionRuntime.recentFrames(limit)

    fun hasAtomicVisionProvider(): Boolean = atomicVisionRuntime?.isAvailable() == true

    fun samplePixelAtomicallyOrNull(x: Int, y: Int): AtomicPixelSampleResult? =
        atomicVisionRuntime?.samplePixel(x, y)

    fun findColorAtomicallyOrNull(
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): AtomicColorMatchResult? =
        atomicVisionRuntime?.findColor(target, tolerance, x, y, x2, y2)

    fun waitPixelAtomicallyOrNull(
        target: RgbColor,
        tolerance: Int,
        x: Int,
        y: Int,
        timeoutMs: Long,
        pollMs: Long = 4L,
        strategy: String? = null,
    ): AtomicWaitPixelResult? =
        atomicVisionRuntime?.waitPixel(target, tolerance, x, y, timeoutMs, pollMs, strategy)

    fun atomicStateSnapshotOrNull(): RootVideoBridgeStateSnapshot? =
        atomicVisionRuntime?.stateSnapshot()
}

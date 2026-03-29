package com.dazecake.autodroidx.runtime.vision.stream

import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import com.dazecake.autodroidx.runtime.vision.FrameSource
import com.dazecake.autodroidx.runtime.vision.FrameSourceDescriptor
import com.dazecake.autodroidx.runtime.vision.FrameSourcePipeline

data class StreamBufferedFrame(
    val sequence: Long,
    val capturedAtEpochMs: Long,
    val providerName: String,
    val frameSourceType: String,
    val format: String,
    val bytes: Int,
    val hasBitmap: Boolean,
    val remotePath: String?,
)

data class StreamAnalysisFrame(
    val sequence: Long,
    val capturedAtEpochMs: Long,
    val frame: CapturedFrame,
)

class StreamFrameBuffer {
    private val frames = ArrayDeque<StreamBufferedFrameEntry>()

    @Synchronized
    fun publish(frame: CapturedFrame, sequence: Long, capturedAtEpochMs: Long) {
        frames.addLast(
            StreamBufferedFrameEntry(
                frame = frame,
                metadata = StreamBufferedFrame(
                    sequence = sequence,
                    capturedAtEpochMs = capturedAtEpochMs,
                    providerName = frame.providerName,
                    frameSourceType = frame.frameSourceType,
                    format = frame.format,
                    bytes = frame.bytes,
                    hasBitmap = frame.hasBitmap,
                    remotePath = frame.remotePath,
                ),
            )
        )
        while (frames.size > MAX_BUFFERED_FRAMES) {
            frames.removeFirst().frame.release()
        }
    }

    @Synchronized
    fun latestFrameOrNull(): CapturedFrame? = frames.lastOrNull()?.frame

    @Synchronized
    fun latestAnalysisFrameOrNull(): StreamAnalysisFrame? {
        val latest = frames.lastOrNull() ?: return null
        return StreamAnalysisFrame(
            sequence = latest.metadata.sequence,
            capturedAtEpochMs = latest.metadata.capturedAtEpochMs,
            frame = latest.frame.cloneForAnalysis(),
        )
    }

    @Synchronized
    fun recentFrames(limit: Int): List<StreamBufferedFrame> =
        frames.takeLast(limit.coerceAtLeast(0)).map { it.metadata }

    @Synchronized
    fun bufferedFrameCount(): Int = frames.size

    @Synchronized
    fun clear() {
        while (frames.isNotEmpty()) {
            frames.removeFirst().frame.release()
        }
    }

    private companion object {
        const val MAX_BUFFERED_FRAMES: Int = 8
    }
}

private data class StreamBufferedFrameEntry(
    val frame: CapturedFrame,
    val metadata: StreamBufferedFrame,
)

class StreamFrameSourcePipeline(
    sources: List<FrameSource>,
    private val buffer: StreamFrameBuffer = StreamFrameBuffer(),
) {
    private val sources: List<FrameSource> = sources
    private val delegate = FrameSourcePipeline(sources)

    fun hasAvailableSource(): Boolean = delegate.hasAvailableSource()

    fun captureFrame(): CapturedFrame = delegate.captureFrame()

    fun descriptors(): List<FrameSourceDescriptor> = delegate.snapshotDescriptors()

    fun latestFrameOrNull(): CapturedFrame? = buffer.latestFrameOrNull()

    fun latestFrameForAnalysisOrNull(): CapturedFrame? =
        buffer.latestFrameOrNull()?.cloneForAnalysis()

    fun latestStreamAnalysisFrameOrNull(): StreamAnalysisFrame? =
        buffer.latestAnalysisFrameOrNull()

    fun recentFrames(limit: Int): List<StreamBufferedFrame> = buffer.recentFrames(limit)

    fun bufferedFrameCount(): Int = buffer.bufferedFrameCount()

    fun onSessionStart() {
        sources.forEach { it.onStreamSessionStart() }
    }

    fun onSessionStop() {
        sources.forEach { it.onStreamSessionStop() }
    }

    fun publishLatest(frame: CapturedFrame, sequence: Long, capturedAtEpochMs: Long) {
        buffer.publish(frame, sequence, capturedAtEpochMs)
    }

    fun clearBuffer() {
        buffer.clear()
    }
}

package com.dazecake.autodroidx.runtime.vision

import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import org.junit.Assert.assertEquals
import org.junit.Test

class VisionFrameCoordinatorTest {
    @Test
    fun `latest analysis frame falls back to snapshot when stream has no buffered frame`() {
        val coordinator = VisionFrameCoordinator(
            snapshotPipeline = SnapshotFrameSourcePipeline(
                sources = listOf(
                    BufferedFakeFrameSource(
                        descriptor = FrameSourceDescriptor(
                            providerName = "root_frame_source",
                            enabled = true,
                            priority = 200,
                        ),
                        frame = fakeFrame("root"),
                    ),
                )
            ),
            streamPipeline = StreamFrameSourcePipeline(
                sources = listOf(
                    BufferedFakeFrameSource(
                        descriptor = FrameSourceDescriptor(
                            providerName = "surface_control_frame_source",
                            enabled = true,
                            priority = 300,
                        ),
                        frame = fakeFrame("stream"),
                    ),
                )
            ),
            streamSessionRuntime = StreamSessionRuntime(StreamFrameSourcePipeline(emptyList())),
        )

        val frame = coordinator.latestAnalysisFrame()

        assertEquals("root", frame.providerName)
    }

    @Test
    fun `latest analysis frame prefers buffered stream frame`() {
        val streamPipeline = StreamFrameSourcePipeline(
            sources = listOf(
                BufferedFakeFrameSource(
                    descriptor = FrameSourceDescriptor(
                        providerName = "surface_control_frame_source",
                        enabled = true,
                        priority = 300,
                    ),
                    frame = fakeFrame("stream"),
                ),
            )
        )
        streamPipeline.publishLatest(
            frame = fakeFrame("stream_buffer"),
            sequence = 1L,
            capturedAtEpochMs = 1_000L,
        )
        val coordinator = VisionFrameCoordinator(
            snapshotPipeline = SnapshotFrameSourcePipeline(
                sources = listOf(
                    BufferedFakeFrameSource(
                        descriptor = FrameSourceDescriptor(
                            providerName = "root_frame_source",
                            enabled = true,
                            priority = 200,
                        ),
                        frame = fakeFrame("root"),
                    ),
                )
            ),
            streamPipeline = streamPipeline,
            streamSessionRuntime = StreamSessionRuntime(streamPipeline),
        )

        val frame = coordinator.latestAnalysisFrame()

        assertEquals("stream_buffer", frame.providerName)
    }

    private fun fakeFrame(provider: String): CapturedFrame = CapturedFrame(
        providerName = provider,
        remotePath = "/data/local/tmp/mock.png",
        format = "png",
        bytes = 1,
        frameSourceType = "${provider}_frame",
    )
}

private class BufferedFakeFrameSource(
    private val descriptor: FrameSourceDescriptor,
    private val frame: CapturedFrame? = null,
) : FrameSource {
    override fun descriptor(): FrameSourceDescriptor = descriptor

    override fun captureFrame(): CapturedFrame? = frame
}

package com.dazecake.autodroidx.runtime.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameSourcePipelineTest {
    @Test
    fun `pipeline prefers higher priority enabled source`() {
        val pipeline = FrameSourcePipeline(
            sources = listOf(
                FakeFrameSource(
                    descriptor = FrameSourceDescriptor(
                        providerName = "shell_frame_source",
                        enabled = true,
                        priority = 100,
                    ),
                    frame = fakeFrame(provider = "shell"),
                ),
                FakeFrameSource(
                    descriptor = FrameSourceDescriptor(
                        providerName = "root_frame_source",
                        enabled = true,
                        priority = 200,
                    ),
                    frame = fakeFrame(provider = "root"),
                ),
            )
        )

        val frame = pipeline.captureFrame()

        assertEquals("root", frame.providerName)
    }

    @Test
    fun `pipeline falls back when higher priority source fails`() {
        val pipeline = FrameSourcePipeline(
            sources = listOf(
                FakeFrameSource(
                    descriptor = FrameSourceDescriptor(
                        providerName = "root_frame_source",
                        enabled = true,
                        priority = 200,
                    ),
                    error = IllegalStateException("root capture failed"),
                ),
                FakeFrameSource(
                    descriptor = FrameSourceDescriptor(
                        providerName = "shell_frame_source",
                        enabled = true,
                        priority = 100,
                    ),
                    frame = fakeFrame(provider = "shell"),
                ),
            )
        )

        val frame = pipeline.captureFrame()

        assertEquals("shell", frame.providerName)
    }

    @Test
    fun `pipeline ignores disabled source even if priority is higher`() {
        val pipeline = FrameSourcePipeline(
            sources = listOf(
                FakeFrameSource(
                    descriptor = FrameSourceDescriptor(
                        providerName = "future_fast_source",
                        enabled = false,
                        priority = 300,
                    ),
                    frame = fakeFrame(provider = "fast"),
                ),
                FakeFrameSource(
                    descriptor = FrameSourceDescriptor(
                        providerName = "shell_frame_source",
                        enabled = true,
                        priority = 100,
                    ),
                    frame = fakeFrame(provider = "shell"),
                ),
            )
        )

        val frame = pipeline.captureFrame()

        assertEquals("shell", frame.providerName)
    }

    private fun fakeFrame(provider: String): CapturedFrame = CapturedFrame(
        providerName = provider,
        remotePath = "/data/local/tmp/mock.png",
        format = "png",
        bytes = 1,
        frameSourceType = "${provider}_screencap",
    )
}

private class FakeFrameSource(
    private val descriptor: FrameSourceDescriptor,
    private val frame: CapturedFrame? = null,
    private val error: Throwable? = null,
) : FrameSource {
    override fun descriptor(): FrameSourceDescriptor = descriptor

    override fun captureFrame(): CapturedFrame? {
        error?.let { throw it }
        return frame
    }
}

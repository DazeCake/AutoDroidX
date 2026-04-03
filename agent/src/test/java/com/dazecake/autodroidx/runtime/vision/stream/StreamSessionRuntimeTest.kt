package com.dazecake.autodroidx.runtime.vision.stream

import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import com.dazecake.autodroidx.runtime.vision.FrameSource
import com.dazecake.autodroidx.runtime.vision.FrameSourceDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSessionRuntimeTest {
    @Test
    fun `start publishes frames into stream buffer`() {
        val pipeline = StreamFrameSourcePipeline(
            sources = listOf(
                CountingFrameSource(),
            )
        )
        val runtime = StreamSessionRuntime(
            streamPipeline = pipeline,
            nowProvider = System::currentTimeMillis,
            elapsedRealtimeProvider = System::currentTimeMillis,
        )

        runtime.start(16)
        waitUntil(timeoutMs = 500) {
            runtime.status().capturedFrames > 0 && pipeline.latestFrameOrNull() != null
        }
        assertTrue(pipeline.latestFrameOrNull()?.providerName == "stream_test")
        val status = runtime.stop()

        assertFalse(status.running)
        assertTrue(status.capturedFrames > 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `start fails when no stream source is available`() {
        val runtime = StreamSessionRuntime(
            streamPipeline = StreamFrameSourcePipeline(emptyList()),
            nowProvider = System::currentTimeMillis,
            elapsedRealtimeProvider = System::currentTimeMillis,
        )

        runtime.start(16)
    }

    @Test
    fun `recent frames returns newest frames in order`() {
        val pipeline = StreamFrameSourcePipeline(
            sources = listOf(
                CountingFrameSource(),
            )
        )
        val runtime = StreamSessionRuntime(
            streamPipeline = pipeline,
            nowProvider = System::currentTimeMillis,
            elapsedRealtimeProvider = System::currentTimeMillis,
        )

        runtime.start(16)
        waitUntil(timeoutMs = 700) {
            runtime.status().capturedFrames >= 4
        }
        val snapshot = runtime.recentFrames(3)
        runtime.stop()

        assertEquals(3, snapshot.frames.size)
        assertTrue(snapshot.availableFrames >= 3)
        assertTrue(snapshot.frames[0].sequence < snapshot.frames[1].sequence)
        assertTrue(snapshot.frames[1].sequence < snapshot.frames[2].sequence)
        assertEquals("stream_test", snapshot.frames.last().providerName)
    }

    private fun waitUntil(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) {
                return
            }
            Thread.sleep(10)
        }
        error("Timed out waiting for stream session")
    }
}

private class CountingFrameSource : FrameSource {
    private var count: Int = 0

    override fun descriptor(): FrameSourceDescriptor = FrameSourceDescriptor(
        providerName = "counting_stream_source",
        enabled = true,
        detail = "test",
        priority = 100,
    )

    override fun captureFrame(): CapturedFrame {
        count += 1
        return CapturedFrame(
            providerName = "stream_test",
            remotePath = "/data/local/tmp/stream_$count.png",
            format = "png",
            bytes = count,
            frameSourceType = "stream_test_frame",
        )
    }
}

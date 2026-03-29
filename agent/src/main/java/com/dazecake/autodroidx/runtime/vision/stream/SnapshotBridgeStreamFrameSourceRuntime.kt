package com.dazecake.autodroidx.runtime.vision.stream

import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import com.dazecake.autodroidx.runtime.vision.FrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.FrameSourceState
import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline

class SnapshotBridgeStreamFrameSourceRuntime(
    private val snapshotPipeline: SnapshotFrameSourcePipeline,
) : FrameSourceRuntime {
    override fun state(): FrameSourceState = FrameSourceState(
        enabled = snapshotPipeline.hasAvailableSource(),
        providerName = "snapshot_bridge_stream_source",
        detail = "bridge_to_snapshot_mode",
    )

    override fun captureFrame(): CapturedFrame {
        val frame = snapshotPipeline.captureFrame()
        return frame.copy(
            providerName = "snapshot_bridge_stream",
            frameSourceType = "snapshot_bridge_stream:${frame.frameSourceType}",
        )
    }
}

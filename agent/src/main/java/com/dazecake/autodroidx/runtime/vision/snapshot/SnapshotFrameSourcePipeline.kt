package com.dazecake.autodroidx.runtime.vision.snapshot

import com.dazecake.autodroidx.runtime.vision.CapturedFrame
import com.dazecake.autodroidx.runtime.vision.FrameSource
import com.dazecake.autodroidx.runtime.vision.FrameSourceDescriptor
import com.dazecake.autodroidx.runtime.vision.FrameSourcePipeline

class SnapshotFrameSourcePipeline(
    sources: List<FrameSource>,
) {
    private val delegate = FrameSourcePipeline(sources)

    fun hasAvailableSource(): Boolean = delegate.hasAvailableSource()

    fun captureFrame(): CapturedFrame = delegate.captureFrame()

    fun captureFrameRegion(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame =
        delegate.captureFrameRegion(x, y, x2, y2)

    fun descriptors(): List<FrameSourceDescriptor> = delegate.snapshotDescriptors()
}

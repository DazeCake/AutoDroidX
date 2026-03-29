package com.dazecake.autodroidx.runtime.vision

data class FrameSourceDescriptor(
    val providerName: String,
    val enabled: Boolean,
    val detail: String? = null,
    val priority: Int = 0,
)

interface FrameSource {
    fun descriptor(): FrameSourceDescriptor
    fun captureFrame(): CapturedFrame?
    fun captureFrameRegion(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame? = null
    fun onStreamSessionStart() {}
    fun onStreamSessionStop() {}
}

class RuntimeFrameSource(
    private val runtime: FrameSourceRuntime,
    private val priority: Int,
) : FrameSource {
    override fun descriptor(): FrameSourceDescriptor {
        val state = runtime.state()
        return FrameSourceDescriptor(
            providerName = state.providerName,
            enabled = state.enabled,
            detail = state.detail,
            priority = priority,
        )
    }

    override fun captureFrame(): CapturedFrame? = runtime.captureFrame()

    override fun captureFrameRegion(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame? =
        if (runtime is RegionCapableFrameSourceRuntime) {
            runtime.captureFrameRegion(x, y, x2, y2)
        } else {
            null
        }

    override fun onStreamSessionStart() {
        if (runtime is StreamCapableFrameSourceRuntime) {
            runtime.onStreamSessionStart()
        }
    }

    override fun onStreamSessionStop() {
        if (runtime is StreamCapableFrameSourceRuntime) {
            runtime.onStreamSessionStop()
        }
    }
}

class FrameSourcePipeline(
    private val sources: List<FrameSource>,
) {
    fun hasAvailableSource(): Boolean = orderedSources().any { it.descriptor().enabled }

    fun captureFrame(): CapturedFrame {
        val candidates = orderedSources().filter { it.descriptor().enabled }
        require(candidates.isNotEmpty()) { "No frame source available for screenshot" }

        var lastError: Throwable? = null
        for (source in candidates) {
            val result = runCatching {
                source.captureFrame() ?: error("Empty frame from ${source.descriptor().providerName}")
            }
            if (result.isSuccess) {
                return result.getOrThrow()
            }
            lastError = result.exceptionOrNull()
        }

        throw (lastError ?: error("No frame source available for screenshot"))
    }

    fun captureFrameRegion(x: Int, y: Int, x2: Int, y2: Int): CapturedFrame {
        val candidates = orderedSources().filter { it.descriptor().enabled }
        require(candidates.isNotEmpty()) { "No frame source available for screenshot" }

        var lastError: Throwable? = null
        for (source in candidates) {
            val regionResult = runCatching {
                source.captureFrameRegion(x, y, x2, y2)
            }
            val regionFrame = regionResult.getOrNull()
            if (regionFrame != null) {
                return regionFrame
            }
            lastError = regionResult.exceptionOrNull() ?: lastError
        }
        return captureFrame()
    }

    fun snapshotDescriptors(): List<FrameSourceDescriptor> = orderedSources().map { it.descriptor() }

    private fun orderedSources(): List<FrameSource> =
        sources.sortedByDescending { it.descriptor().priority }
}

package com.dazecake.autodroidx.runtime.vision

class OrderedAtomicVisionRuntime(
    private val providers: List<AtomicVisionRuntime>,
) : AtomicVisionRuntime {
    constructor(preferred: AtomicVisionRuntime, fallback: AtomicVisionRuntime) : this(
        listOf(preferred, fallback)
    )

    override fun isAvailable(): Boolean =
        availableProviders().isNotEmpty()

    override fun samplePixel(x: Int, y: Int): AtomicPixelSampleResult? =
        availableProviders().firstNotNullOfOrNull { it.samplePixel(x, y) }

    override fun findColor(
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): AtomicColorMatchResult? {
        var firstResult: AtomicColorMatchResult? = null
        for (provider in availableProviders()) {
            val result = provider.findColor(target, tolerance, x, y, x2, y2) ?: continue
            if (firstResult == null) {
                firstResult = result
            }
            if (result.matched) {
                return result
            }
        }
        return firstResult
    }

    override fun waitPixel(
        target: RgbColor,
        tolerance: Int,
        x: Int,
        y: Int,
        timeoutMs: Long,
        pollMs: Long,
        strategy: String?,
    ): AtomicWaitPixelResult? {
        var firstResult: AtomicWaitPixelResult? = null
        for (provider in availableProviders()) {
            val result = provider.waitPixel(target, tolerance, x, y, timeoutMs, pollMs, strategy) ?: continue
            if (firstResult == null) {
                firstResult = result
            }
            if (result.matched) {
                return result
            }
        }
        return firstResult
    }

    override fun stateSnapshot(): RootVideoBridgeStateSnapshot? =
        availableProviders().firstNotNullOfOrNull { it.stateSnapshot() }

    override fun measureFullFrameAcquireMs(): Long? =
        availableProviders().firstNotNullOfOrNull { it.measureFullFrameAcquireMs() }

    private fun availableProviders(): List<AtomicVisionRuntime> =
        providers.filter { it.isAvailable() }
}

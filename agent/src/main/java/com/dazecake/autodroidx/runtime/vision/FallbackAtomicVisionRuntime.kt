package com.dazecake.autodroidx.runtime.vision

class FallbackAtomicVisionRuntime(
    private val preferred: AtomicVisionRuntime,
    private val fallback: AtomicVisionRuntime,
) : AtomicVisionRuntime {
    override fun isAvailable(): Boolean =
        preferred.isAvailable() || fallback.isAvailable()

    override fun samplePixel(x: Int, y: Int): AtomicPixelSampleResult? =
        preferred.takeIf { it.isAvailable() }?.samplePixel(x, y)
            ?: fallback.takeIf { it.isAvailable() }?.samplePixel(x, y)

    override fun findColor(
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): AtomicColorMatchResult? {
        val preferredResult = preferred.takeIf { it.isAvailable() }?.findColor(target, tolerance, x, y, x2, y2)
        return if (preferredResult?.matched == true) {
            preferredResult
        } else {
            fallback.takeIf { it.isAvailable() }?.findColor(target, tolerance, x, y, x2, y2) ?: preferredResult
        }
    }

    override fun waitPixel(
        target: RgbColor,
        tolerance: Int,
        x: Int,
        y: Int,
        timeoutMs: Long,
        pollMs: Long,
    ): AtomicWaitPixelResult? {
        val preferredResult = preferred.takeIf { it.isAvailable() }?.waitPixel(target, tolerance, x, y, timeoutMs, pollMs)
        return if (preferredResult?.matched == true) {
            preferredResult
        } else {
            fallback.takeIf { it.isAvailable() }?.waitPixel(target, tolerance, x, y, timeoutMs, pollMs) ?: preferredResult
        }
    }

    override fun stateSnapshot(): RootVideoBridgeStateSnapshot? =
        preferred.takeIf { it.isAvailable() }?.stateSnapshot()
            ?: fallback.takeIf { it.isAvailable() }?.stateSnapshot()
}

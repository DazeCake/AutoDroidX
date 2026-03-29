package com.dazecake.autodroidx.runtime.vision

import android.graphics.BitmapFactory
import kotlin.math.abs

data class RgbColor(
    val red: Int,
    val green: Int,
    val blue: Int,
) {
    fun toHex(): String = "#%02X%02X%02X".format(red, green, blue)
}

data class PixelSample(
    val x: Int,
    val y: Int,
    val color: RgbColor,
)

data class RegionBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left + 1
    val height: Int get() = bottom - top + 1
}

data class RegionSample(
    val bounds: RegionBounds,
    val sampleCount: Int,
    val averageColor: RgbColor,
)

data class ColorMatch(
    val target: RgbColor,
    val tolerance: Int,
    val matched: Boolean,
    val x: Int?,
    val y: Int?,
    val color: RgbColor?,
)

interface FrameAnalysisRuntime {
    fun samplePixel(frame: CapturedFrame, x: Int, y: Int): PixelSample
    fun sampleRegion(frame: CapturedFrame, x: Int, y: Int, x2: Int, y2: Int): RegionSample
    fun findColor(
        frame: CapturedFrame,
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): ColorMatch
}

class AndroidBitmapFrameAnalysisRuntime : FrameAnalysisRuntime {
    override fun samplePixel(frame: CapturedFrame, x: Int, y: Int): PixelSample =
        frame.pixelBuffer?.let { buffer ->
            val px = (x - frame.originX).coerceIn(0, buffer.width - 1)
            val py = (y - frame.originY).coerceIn(0, buffer.height - 1)
            PixelSample(
                x = px + frame.originX,
                y = py + frame.originY,
                color = buffer.colorAt(px, py),
            )
        } ?:
        decodeFrame(frame).use { bitmap ->
            val px = (x - frame.originX).coerceIn(0, bitmap.width - 1)
            val py = (y - frame.originY).coerceIn(0, bitmap.height - 1)
            PixelSample(
                x = px + frame.originX,
                y = py + frame.originY,
                color = colorAt(bitmap.getPixel(px, py)),
            )
        }

    override fun sampleRegion(frame: CapturedFrame, x: Int, y: Int, x2: Int, y2: Int): RegionSample =
        frame.pixelBuffer?.let { buffer ->
            val bounds = normalizeLocalBounds(frame, buffer.width, buffer.height, x, y, x2, y2)
            sampleRegionFromBuffer(buffer, bounds).withOrigin(frame.originX, frame.originY)
        } ?:
        decodeFrame(frame).use { bitmap ->
            val bounds = normalizeLocalBounds(frame, bitmap.width, bitmap.height, x, y, x2, y2)
            sampleRegionFromBitmap(bitmap.width, bitmap.height, bounds) { px, py ->
                colorAt(bitmap.getPixel(px, py))
            }.withOrigin(frame.originX, frame.originY)
        }

    override fun findColor(
        frame: CapturedFrame,
        target: RgbColor,
        tolerance: Int,
        x: Int?,
        y: Int?,
        x2: Int?,
        y2: Int?,
    ): ColorMatch =
        frame.pixelBuffer?.let { buffer ->
            findColorInBuffer(
                buffer = buffer,
                originX = frame.originX,
                originY = frame.originY,
                target = target,
                tolerance = tolerance,
                x = x,
                y = y,
                x2 = x2,
                y2 = y2,
            )
        } ?:
        decodeFrame(frame).use { bitmap ->
            findColorInBitmap(
                originX = frame.originX,
                originY = frame.originY,
                width = bitmap.width,
                height = bitmap.height,
                target = target,
                tolerance = tolerance,
                x = x,
                y = y,
                x2 = x2,
                y2 = y2,
            ) { px, py ->
                colorAt(bitmap.getPixel(px, py))
            }
        }

    private fun decodeFrame(frame: CapturedFrame): DecodedBitmap {
        val inMemoryBitmap = frame.bitmap
        val bitmap = inMemoryBitmap ?: BitmapFactory.decodeFile(frame.remotePath)
            ?: error("Failed to decode frame: ${frame.remotePath ?: "<in_memory>"}")
        return DecodedBitmap(bitmap, ownsBitmap = inMemoryBitmap == null)
    }
}

private fun sampleRegionFromBuffer(buffer: FramePixelBuffer, bounds: RegionBounds): RegionSample =
    sampleRegionFromBitmap(buffer.width, buffer.height, bounds) { px, py ->
        buffer.colorAt(px, py)
    }

private fun RegionSample.withOrigin(originX: Int, originY: Int): RegionSample =
    copy(
        bounds = RegionBounds(
            left = bounds.left + originX,
            top = bounds.top + originY,
            right = bounds.right + originX,
            bottom = bounds.bottom + originY,
        )
    )

private fun sampleRegionFromBitmap(
    width: Int,
    height: Int,
    bounds: RegionBounds,
    sampler: (Int, Int) -> RgbColor,
): RegionSample {
    val normalizedBounds = normalizeBounds(width, height, bounds.left, bounds.top, bounds.right, bounds.bottom)
    val stepX = (normalizedBounds.width / 96).coerceAtLeast(1)
    val stepY = (normalizedBounds.height / 96).coerceAtLeast(1)
    var count = 0
    var redTotal = 0L
    var greenTotal = 0L
    var blueTotal = 0L

    for (py in normalizedBounds.top..normalizedBounds.bottom step stepY) {
        for (px in normalizedBounds.left..normalizedBounds.right step stepX) {
            val color = sampler(px, py)
            redTotal += color.red
            greenTotal += color.green
            blueTotal += color.blue
            count += 1
        }
    }

    check(count > 0) { "No pixels sampled from frame region." }
    return RegionSample(
        bounds = normalizedBounds,
        sampleCount = count,
        averageColor = RgbColor(
            red = (redTotal / count).toInt(),
            green = (greenTotal / count).toInt(),
            blue = (blueTotal / count).toInt(),
        ),
    )
}

private fun findColorInBuffer(
    buffer: FramePixelBuffer,
    originX: Int,
    originY: Int,
    target: RgbColor,
    tolerance: Int,
    x: Int?,
    y: Int?,
    x2: Int?,
    y2: Int?,
): ColorMatch = findColorInBitmap(
    originX = originX,
    originY = originY,
    width = buffer.width,
    height = buffer.height,
    target = target,
    tolerance = tolerance,
    x = x,
    y = y,
    x2 = x2,
    y2 = y2,
) { px, py ->
    buffer.colorAt(px, py)
}

private fun findColorInBitmap(
    originX: Int,
    originY: Int,
    width: Int,
    height: Int,
    target: RgbColor,
    tolerance: Int,
    x: Int?,
    y: Int?,
    x2: Int?,
    y2: Int?,
    sampler: (Int, Int) -> RgbColor,
): ColorMatch {
    val bounds = normalizeBounds(
        width = width,
        height = height,
        x = (x ?: originX) - originX,
        y = (y ?: originY) - originY,
        x2 = (x2 ?: (originX + width - 1)) - originX,
        y2 = (y2 ?: (originY + height - 1)) - originY,
    )
    val stepX = (bounds.width / 96).coerceAtLeast(1)
    val stepY = (bounds.height / 96).coerceAtLeast(1)

    for (py in bounds.top..bounds.bottom step stepY) {
        for (px in bounds.left..bounds.right step stepX) {
            val color = sampler(px, py)
            if (colorCloseEnough(color, target, tolerance)) {
                return ColorMatch(
                    target = target,
                    tolerance = tolerance,
                    matched = true,
                    x = px + originX,
                    y = py + originY,
                    color = color,
                )
            }
        }
    }

    return ColorMatch(
        target = target,
        tolerance = tolerance,
        matched = false,
        x = null,
        y = null,
        color = null,
    )
}

private fun normalizeLocalBounds(
    frame: CapturedFrame,
    width: Int,
    height: Int,
    x: Int,
    y: Int,
    x2: Int,
    y2: Int,
): RegionBounds = normalizeBounds(
    width = width,
    height = height,
    x = x - frame.originX,
    y = y - frame.originY,
    x2 = x2 - frame.originX,
    y2 = y2 - frame.originY,
)

private class DecodedBitmap(
    private val bitmap: android.graphics.Bitmap,
    private val ownsBitmap: Boolean = true,
) : AutoCloseable {
    val width: Int get() = bitmap.width
    val height: Int get() = bitmap.height

    fun getPixel(x: Int, y: Int): Int = bitmap.getPixel(x, y)

    override fun close() {
        if (ownsBitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}

internal fun parseHexColor(value: String): RgbColor {
    val normalized = value.removePrefix("#").uppercase()
    require(normalized.length == 6 && normalized.all { it in "0123456789ABCDEF" }) {
        "Invalid hex color: $value"
    }
    return RgbColor(
        red = normalized.substring(0, 2).toInt(16),
        green = normalized.substring(2, 4).toInt(16),
        blue = normalized.substring(4, 6).toInt(16),
    )
}

internal fun colorCloseEnough(actual: RgbColor, expected: RgbColor, tolerance: Int): Boolean =
    abs(actual.red - expected.red) <= tolerance &&
        abs(actual.green - expected.green) <= tolerance &&
        abs(actual.blue - expected.blue) <= tolerance

internal fun normalizeBounds(width: Int, height: Int, x: Int, y: Int, x2: Int, y2: Int): RegionBounds {
    require(width > 0 && height > 0) { "Frame dimensions must be positive." }
    return RegionBounds(
        left = minOf(x, x2).coerceIn(0, width - 1),
        top = minOf(y, y2).coerceIn(0, height - 1),
        right = maxOf(x, x2).coerceIn(0, width - 1),
        bottom = maxOf(y, y2).coerceIn(0, height - 1),
    )
}

private fun colorAt(pixel: Int): RgbColor = RgbColor(
    red = pixel shr 16 and 0xFF,
    green = pixel shr 8 and 0xFF,
    blue = pixel and 0xFF,
)

private fun FramePixelBuffer.colorAt(x: Int, y: Int): RgbColor {
    val offset = y * rowStride + x * pixelStride
    require(offset >= 0 && offset + 2 < pixels.size) {
        "Pixel offset out of bounds: x=$x y=$y offset=$offset size=${pixels.size}"
    }
    return when (layout) {
        "rgba_8888" -> RgbColor(
            red = pixels[offset].toInt() and 0xFF,
            green = pixels[offset + 1].toInt() and 0xFF,
            blue = pixels[offset + 2].toInt() and 0xFF,
        )
        else -> error("Unsupported pixel buffer layout: $layout")
    }
}

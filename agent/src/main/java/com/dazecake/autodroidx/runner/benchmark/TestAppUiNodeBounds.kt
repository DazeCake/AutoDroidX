package com.dazecake.autodroidx.runner.benchmark

internal data class TestAppUiNodeBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val centerX: Int = (left + right) / 2
    val centerY: Int = (top + bottom) / 2
}

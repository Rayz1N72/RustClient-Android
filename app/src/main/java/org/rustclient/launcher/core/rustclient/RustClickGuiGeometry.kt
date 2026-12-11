package org.rustclient.launcher.core.rustclient

import kotlin.math.roundToInt

internal data class RustClickGuiPanelSize(val width: Int, val height: Int)

internal object RustClickGuiGeometry {
    /** Landscape follows the reference at 58% width; portrait keeps a usable 88% width. */
    fun fit(screenWidthPx: Int, screenHeightPx: Int, density: Float): RustClickGuiPanelSize {
        val width = screenWidthPx.coerceAtLeast(1)
        val height = screenHeightPx.coerceAtLeast(1)
        val scale = density.coerceAtLeast(0.1f)
        val maxWidth = (width - (24f * scale).roundToInt()).coerceAtLeast(1)
        val minWidth = (280f * scale).roundToInt().coerceAtMost(maxWidth)
        val widthRatio = if (width >= height) 0.58f else 0.88f
        val panelWidth = (width * widthRatio).roundToInt().coerceIn(minWidth, maxWidth)

        val maxHeight = (height - (16f * scale).roundToInt()).coerceAtLeast(1)
        val panelHeight = (height * 0.96f).roundToInt().coerceAtMost(maxHeight).coerceAtLeast(1)
        return RustClickGuiPanelSize(panelWidth, panelHeight)
    }
}

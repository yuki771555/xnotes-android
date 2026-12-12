package com.xnotes.canvas

import com.xnotes.core.model.Rgba
import com.xnotes.core.tools.ToolConfig

/**
 * How a pen's width lands on the surface it is written on, which shows the page at some number of
 * device px per content px: the view's zoom for ink drawn straight on the page, the box's own
 * magnification for ink drawn through the zoom window's box ([com.xnotes.canvas.ZoomWindow]).
 *
 * A *page-sized* pen (scale on) is left exactly as the toolbar has it on either surface, so the
 * box magnifies its ink with the page and a stroke written through the box leaves the same ink the
 * same pen leaves written straight on the page. A *screen-sized* pen (scale off) is divided by the
 * surface's scale, so it draws at a constant on-screen thickness wherever it is written — in the
 * box, the ink it leaves on the page is that much thinner.
 *
 * Pure Kotlin, so the rule is unit-tested on the JVM like the box's geometry.
 */
object PenSurface {

    /**
     * The style a stroke is drawn with: the ink [colour] — a pen with a colour override always
     * draws in its own, otherwise it follows the toolbar — and, for a screen-sized pen, the width
     * and dash runs divided down to [surfaceScale] and baked in as a page-sized stroke, so it is
     * ordinary ink afterwards.
     */
    fun configFor(cfg: ToolConfig, colour: Rgba, surfaceScale: Double): ToolConfig {
        if (cfg.scale) return cfg.copy(rgba = colour)
        val z = if (surfaceScale.isFinite() && surfaceScale > 0.0) surfaceScale else 1.0
        return cfg.copy(
            rgba = colour,
            baseWidth = cfg.baseWidth / z,
            dashLength = cfg.dashLength / z,
            dashGap = cfg.dashGap / z,
            scale = true,
        )
    }
}

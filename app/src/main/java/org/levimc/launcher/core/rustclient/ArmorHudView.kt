package org.levimc.launcher.core.rustclient

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import org.levimc.launcher.rust.RustCore
import kotlin.math.max
import kotlin.math.min

/**
 * High-fidelity Armor HUD renderer.
 *
 * Draws the equipped helmet, chestplate, leggings and boots with vector armor
 * icons, per-piece durability bars, durability percentages, item names, total
 * armor points and a clearly labelled preview badge when the sample loadout is
 * shown because the game build exposes no armor data.
 *
 * Every visual value comes from the Rust core (`ArmorSettings`), so the
 * ClickGUI preview and the in-game HUD always render identically.
 */
class ArmorHudView(context: Context) : View(context) {
    private val metrics = resources.displayMetrics
    private val density = metrics.density

    private var state: RustCore.ArmorState? = null
    private var elementScale = 1f
    private var hudStyle = "glass"
    private var cachedLayout: Layout? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    private val boldText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val iconStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun update(state: RustCore.ArmorState?, scale: Float, style: String) {
        val normalizedScale = scale.coerceIn(0.6f, 2.0f)
        if (this.state == state && elementScale == normalizedScale && hudStyle == style) return
        this.state = state
        elementScale = normalizedScale
        hudStyle = style
        cachedLayout = null
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val layout = buildLayout()
        cachedLayout = layout
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val width = if (widthMode == MeasureSpec.UNSPECIFIED) layout.width
        else min(layout.width, MeasureSpec.getSize(widthMeasureSpec))
        val height = if (heightMode == MeasureSpec.UNSPECIFIED) layout.height
        else min(layout.height, MeasureSpec.getSize(heightMeasureSpec))
        setMeasuredDimension(width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val layout = cachedLayout ?: buildLayout().also { cachedLayout = it }
        val snapshot = state ?: return
        drawPanel(canvas, layout)
        layout.header?.let { drawHeader(canvas, it, snapshot) }
        for (slot in layout.slots) drawSlot(canvas, slot)
    }

    // ------------------------------------------------------------------ layout

    private fun buildLayout(): Layout {
        val snapshot = state ?: return Layout(1, 1, emptyList(), RectF(), null)
        val settings = snapshot.settings
        val pad = dpf(9f)
        val iconSize = dpf(settings.iconSize.toFloat())
        val gap = dpf(max(settings.spacing, 1).toFloat())
        val barHeight = dpf(settings.barHeight.toFloat())
        val nameSize = spf(10.5f * settings.textScale / 100f)
        val percentSize = spf(10f * settings.textScale / 100f)
        val headerSize = spf(9.5f * settings.textScale / 100f)
        val lineGap = dpf(2.5f)

        val nameHeight = textHeight(nameSize)
        val percentHeight = textHeight(percentSize)
        val headerHeight = textHeight(headerSize)

        val slots = snapshot.slots
        val showNames = settings.showNames
        val showPercent = settings.showPercent
        val showBar = settings.showBar

        boldText.textSize = nameSize
        val nameWidths = slots.map { if (showNames) boldText.measureText(it.name.ifEmpty { it.label }) else 0f }
        val percentLabels = slots.map { if (it.present) "${it.percent}%" else "—" }
        text.textSize = percentSize
        val percentWidths = slots.map { if (showPercent) text.measureText(percentLabels[slots.indexOf(it)]) else 0f }

        val headerNeeded = settings.showPoints || snapshot.isPreview
        val headerSpace = if (headerNeeded) headerHeight + dpf(9f) else 0f

        var contentWidth = 0f
        var contentHeight = 0f
        val boxes = ArrayList<SlotLayout>(slots.size)

        when (settings.layout) {
            "horizontal" -> {
                var x = pad
                var rowHeight = iconSize
                if (showNames) rowHeight += lineGap + nameHeight
                if (showPercent) rowHeight += lineGap + percentHeight
                if (showBar) rowHeight += lineGap + barHeight
                slots.forEachIndexed { index, slot ->
                    val cellWidth = max(
                        iconSize,
                        max(percentWidths[index], min(nameWidths[index], iconSize * 2.4f))
                    )
                    boxes.add(
                        cell(
                            slot = slot,
                            percentLabel = percentLabels[index],
                            left = x,
                            top = pad + headerSpace,
                            cellWidth = cellWidth,
                            iconSize = iconSize,
                            rowHeight = rowHeight,
                            nameWidth = nameWidths[index],
                            nameHeight = nameHeight,
                            percentHeight = percentHeight,
                            barHeight = barHeight,
                            lineGap = lineGap,
                            nameSize = nameSize,
                            percentSize = percentSize,
                            showNames = showNames,
                            showPercent = showPercent,
                            showBar = showBar,
                            centered = true
                        )
                    )
                    x += cellWidth
                    if (index != slots.lastIndex) x += gap
                }
                contentWidth = x
                contentHeight = pad * 2 + headerSpace + rowHeight
            }

            "grid" -> {
                val columns = if (slots.size <= 1) 1 else 2
                val rows = (slots.size + columns - 1) / columns
                val cellWidth = max(
                    iconSize,
                    max(
                        if (showPercent) percentWidths.maxOrNull() ?: 0f else 0f,
                        if (showNames) min(nameWidths.maxOrNull() ?: 0f, iconSize * 2.2f) else 0f
                    )
                )
                var cellHeight = iconSize
                if (showNames) cellHeight += lineGap + nameHeight
                if (showPercent) cellHeight += lineGap + percentHeight
                if (showBar) cellHeight += lineGap + barHeight
                slots.forEachIndexed { index, slot ->
                    val column = index % columns
                    val row = index / columns
                    boxes.add(
                        cell(
                            slot = slot,
                            percentLabel = percentLabels[index],
                            left = pad + column * (cellWidth + gap),
                            top = pad + headerSpace + row * (cellHeight + gap),
                            cellWidth = cellWidth,
                            iconSize = iconSize,
                            rowHeight = cellHeight,
                            nameWidth = nameWidths[index],
                            nameHeight = nameHeight,
                            percentHeight = percentHeight,
                            barHeight = barHeight,
                            lineGap = lineGap,
                            nameSize = nameSize,
                            percentSize = percentSize,
                            showNames = showNames,
                            showPercent = showPercent,
                            showBar = showBar,
                            centered = true
                        )
                    )
                }
                contentWidth = pad * 2 + columns * cellWidth + (columns - 1) * gap
                contentHeight = pad * 2 + headerSpace + rows * cellHeight + (rows - 1) * gap
            }

            else -> {
                var y = pad + headerSpace
                var rowWidth = 0f
                slots.forEachIndexed { index, slot ->
                    val textWidth = if (showNames || showPercent || showBar) {
                        max(
                            if (showBar) iconSize * 2.9f else 0f,
                            (if (showNames) nameWidths[index] else 0f) +
                                (if (showPercent) gap * 0.7f + percentWidths[index] else 0f)
                        )
                    } else 0f
                    val cellWidth = iconSize + if (textWidth > 0f) gap + textWidth else 0f
                    val textHeight = max(
                        if (showNames || showPercent) max(nameHeight, percentHeight) else 0f,
                        if (showBar) barHeight + lineGap else 0f
                    )
                    val cellHeight = max(iconSize, textHeight)
                    val row = SlotLayout(
                        slot = slot,
                        percentLabel = percentLabels[index],
                        icon = RectF(
                            pad, y + (cellHeight - iconSize) / 2f,
                            pad + iconSize, y + (cellHeight + iconSize) / 2f
                        ),
                        cell = RectF(pad, y, pad + cellWidth, y + cellHeight),
                        nameWidth = nameWidths[index],
                        percentWidth = percentWidths[index],
                        showNames = showNames,
                        showPercent = showPercent,
                        showBar = showBar,
                        barHeight = barHeight,
                        nameSize = nameSize,
                        percentSize = percentSize,
                        nameBaseline = 0f,
                        percentBaseline = 0f,
                        bar = null,
                        centered = false
                    )
                    val row1Height = max(
                        if (showNames) nameHeight else 0f,
                        if (showPercent) percentHeight else 0f
                    )
                    val blockHeight = row1Height + if (showBar) lineGap + barHeight else 0f
                    val blockTop = y + (cellHeight - blockHeight) / 2f
                    val textLeft = pad + iconSize + gap
                    if (showNames) row.nameBaseline = blockTop + nameHeight * 0.78f
                    if (showPercent) row.percentBaseline = blockTop + percentHeight * 0.78f
                    if (showBar) {
                        row.bar = RectF(
                            textLeft, blockTop + row1Height + lineGap,
                            pad + cellWidth, blockTop + row1Height + lineGap + barHeight
                        )
                    }
                    row.textLeft = textLeft
                    boxes.add(row)
                    rowWidth = max(rowWidth, cellWidth)
                    y += cellHeight
                    if (index != slots.lastIndex) y += gap
                }
                contentWidth = pad * 2 + rowWidth
                contentHeight = y + pad
            }
        }

        val width = max(contentWidth, dp(64f))
        val height = max(contentHeight, dp(24f))
        val header = if (headerNeeded) {
            HeaderLayout(
                shield = RectF(pad, pad, pad + headerHeight * 1.05f, pad + headerHeight * 1.05f),
                baseline = pad + headerHeight * 0.78f,
                label = "${snapshot.points}",
                suffix = "ARMOR",
                badge = if (snapshot.isPreview) "DEMO" else null,
                badgeRect = RectF(0f, 0f, 0f, 0f),
                badgeBaseline = pad + headerHeight * 0.78f,
                size = headerHeight
            )
        } else null

        if (header?.badge != null) {
            text.textSize = headerSize * 0.85f
            val badgeWidth = text.measureText(header.badge) + dpf(9f)
            val badgeHeight = headerHeight
            header.badgeRect.set(
                width - pad - badgeWidth, pad + (headerHeight - badgeHeight) / 2f,
                width - pad, pad + (headerHeight + badgeHeight) / 2f
            )
            header.badgeBaseline = header.badgeRect.centerY() - (text.ascent() + text.descent()) / 2f
        }

        return Layout(width.toInt(), height.toInt(), boxes, RectF(0f, 0f, width, height), header)
    }

    private fun cell(
        slot: RustCore.ArmorSlotState,
        percentLabel: String,
        left: Float,
        top: Float,
        cellWidth: Float,
        iconSize: Float,
        rowHeight: Float,
        nameWidth: Float,
        nameHeight: Float,
        percentHeight: Float,
        barHeight: Float,
        lineGap: Float,
        nameSize: Float,
        percentSize: Float,
        showNames: Boolean,
        showPercent: Boolean,
        showBar: Boolean,
        centered: Boolean
    ): SlotLayout {
        val iconLeft = if (centered) left + (cellWidth - iconSize) / 2f else left
        var cursor = top + iconSize
        var nameBaseline = 0f
        var percentBaseline = 0f
        var bar: RectF? = null
        if (showNames) {
            nameBaseline = cursor + lineGap + nameHeight * 0.78f
            cursor += lineGap + nameHeight
        }
        if (showPercent) {
            percentBaseline = cursor + lineGap + percentHeight * 0.78f
            cursor += lineGap + percentHeight
        }
        if (showBar) {
            bar = RectF(left, cursor + lineGap, left + cellWidth, cursor + lineGap + barHeight)
            cursor += lineGap + barHeight
        }
        return SlotLayout(
            slot = slot,
            percentLabel = percentLabel,
            icon = RectF(iconLeft, top, iconLeft + iconSize, top + iconSize),
            cell = RectF(left, top, left + cellWidth, top + max(rowHeight, cursor - top)),
            nameWidth = nameWidth,
            percentWidth = 0f,
            showNames = showNames,
            showPercent = showPercent,
            showBar = showBar,
            barHeight = barHeight,
            nameSize = nameSize,
            percentSize = percentSize,
            nameBaseline = nameBaseline,
            percentBaseline = percentBaseline,
            bar = bar,
            centered = centered
        )
    }

    // ------------------------------------------------------------------- draw

    private fun drawPanel(canvas: Canvas, layout: Layout) {
        val settings = state?.settings ?: return
        if (!settings.showBackground && !settings.showBorder) return
        val radius = dpf(10f)
        val opacity = settings.opacity.coerceIn(0, 100) / 100f
        val minimal = hudStyle == "minimal"
        if (settings.showBackground && !minimal) {
            val base = 0x14121F
            val color = Color.argb(
                ((if (hudStyle == "outline") 45 else 205) * opacity).toInt().coerceIn(0, 255),
                Color.red(base), Color.green(base), Color.blue(base)
            )
            fill.color = color
            canvas.drawRoundRect(layout.panel, radius, radius, fill)
        }
        if (settings.showBorder) {
            stroke.color = if (hudStyle == "outline") {
                withAlpha(settings.accent, (200 * opacity).toInt())
            } else {
                withAlpha(0xFF8B5CF6.toInt(), (70 * opacity).toInt())
            }
            stroke.strokeWidth = dpf(1f)
            canvas.drawRoundRect(layout.panel, radius, radius, stroke)
        }
    }

    private fun drawHeader(canvas: Canvas, header: HeaderLayout, snapshot: RustCore.ArmorState) {
        val settings = snapshot.settings
        iconPaint.color = withAlpha(settings.accent, 235)
        canvas.drawPath(shieldPath(header.shield), iconPaint)

        boldText.textSize = header.size
        boldText.color = 0xFFF5F3FF.toInt()
        var x = header.shield.right + dpf(5f)
        canvas.drawText(header.label, x, header.baseline, boldText)
        x += boldText.measureText(header.label) + dpf(4f)
        text.textSize = header.size * 0.85f
        text.color = 0xFFA6A0B5.toInt()
        canvas.drawText(header.suffix, x, header.baseline, text)

        if (header.badge != null) {
            fill.color = withAlpha(settings.accent, 55)
            val rect = header.badgeRect
            canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, fill)
            text.textSize = header.size * 0.85f
            text.color = withAlpha(settings.accent, 235)
            canvas.drawText(header.badge, rect.left + dpf(4f), header.badgeBaseline, text)
        }
    }

    private fun drawSlot(canvas: Canvas, slot: SlotLayout) {
        val settings = state?.settings ?: return
        val piece = slot.slot
        val tint = if (piece.present) piece.tint else settings.empty
        val alpha = if (piece.present) 255 else 95
        val radius = dpf(3.5f)

        if (piece.present) {
            fill.color = withAlpha(tint, 40)
            canvas.drawRoundRect(slot.icon, radius * 2f, radius * 2f, fill)
        }
        val iconPath = armorPath(piece.slot, slot.icon)
        iconPaint.color = withAlpha(tint, alpha)
        canvas.drawPath(iconPath, iconPaint)
        if (piece.present) {
            iconStroke.color = withAlpha(0xFF000000.toInt(), 105)
            iconStroke.strokeWidth = dpf(0.8f)
            canvas.drawPath(iconPath, iconStroke)
        } else {
            stroke.color = withAlpha(settings.empty, 120)
            stroke.strokeWidth = dpf(1f)
            stroke.pathEffect = DashPathEffect(floatArrayOf(dp(3f), dp(2f)), 0f)
            canvas.drawRoundRect(
                RectF(
                    slot.icon.left - dpf(1.5f), slot.icon.top - dpf(1.5f),
                    slot.icon.right + dpf(1.5f), slot.icon.bottom + dpf(1.5f)
                ),
                radius * 2f, radius * 2f, stroke
            )
            stroke.pathEffect = null
        }

        val textLeft: Float
        val textRight: Float
        if (slot.centered) {
            text.textAlign = Paint.Align.CENTER
            boldText.textAlign = Paint.Align.CENTER
            textLeft = slot.cell.centerX()
            textRight = slot.cell.centerX()
        } else {
            text.textAlign = Paint.Align.LEFT
            boldText.textAlign = Paint.Align.LEFT
            textLeft = slot.textLeft
            textRight = slot.cell.right
        }

        if (slot.showNames) {
            boldText.textSize = slot.nameSize
            boldText.color = if (piece.present) 0xFFF5F3FF.toInt() else 0xFF8D8799.toInt()
            val available = if (slot.centered) slot.cell.width() - dpf(2f)
            else (slot.cell.right - slot.textLeft).coerceAtLeast(dp(10f))
            val label = piece.name.ifEmpty { piece.label }
            boldText.textAlign = if (slot.centered) Paint.Align.CENTER else Paint.Align.LEFT
            canvas.drawText(ellipsize(label, boldText, available), textLeft, slot.nameBaseline, boldText)
        }

        if (slot.showPercent) {
            text.textSize = slot.percentSize
            text.color = if (piece.present) durabilityColor(piece.percent, settings)
            else 0xFF6F6A7F.toInt()
            text.textAlign = if (slot.centered) Paint.Align.CENTER else Paint.Align.RIGHT
            canvas.drawText(
                slot.percentLabel,
                if (slot.centered) textRight else textRight,
                slot.percentBaseline,
                text
            )
        }
        text.textAlign = Paint.Align.LEFT
        boldText.textAlign = Paint.Align.LEFT

        val bar = slot.bar
        if (bar != null && piece.present) {
            fill.color = withAlpha(0xFF000000.toInt(), 110)
            canvas.drawRoundRect(bar, slot.barHeight / 2f, slot.barHeight / 2f, fill)
            val fillWidth = bar.width() * (piece.percent.coerceIn(0, 100) / 100f)
            if (fillWidth > 0f) {
                fill.color = durabilityColor(piece.percent, settings)
                canvas.drawRoundRect(
                    RectF(bar.left, bar.top, bar.left + fillWidth, bar.bottom),
                    slot.barHeight / 2f, slot.barHeight / 2f, fill
                )
            }
            stroke.color = withAlpha(0xFFFFFFFF.toInt(), 30)
            stroke.strokeWidth = dpf(0.6f)
            canvas.drawRoundRect(bar, slot.barHeight / 2f, slot.barHeight / 2f, stroke)
        }
    }

    // ------------------------------------------------------------------ icons

    private fun armorPath(slot: String, box: RectF): Path {
        val path = Path()
        val w = box.width()
        val h = box.height()
        val l = box.left
        val t = box.top
        fun x(v: Float) = l + v * w
        fun y(v: Float) = t + v * h

        when (slot) {
            "helmet" -> {
                val dome = Path().apply {
                    addRoundRect(
                        RectF(x(0.06f), y(0.04f), x(0.94f), y(0.97f)),
                        0.24f * w, 0.24f * w, Path.Direction.CW
                    )
                }
                val face = Path().apply {
                    addRoundRect(
                        RectF(x(0.30f), y(0.46f), x(0.70f), y(1.02f)),
                        0.10f * w, 0.10f * w, Path.Direction.CW
                    )
                }
                dome.op(face, Path.Op.DIFFERENCE)
                val nose = Path().apply {
                    addRoundRect(
                        RectF(x(0.455f), y(0.50f), x(0.545f), y(0.84f)),
                        0.03f * w, 0.03f * w, Path.Direction.CW
                    )
                }
                dome.op(nose, Path.Op.UNION)
                path.addPath(dome)
            }

            "chestplate" -> {
                val torso = Path().apply {
                    addRoundRect(
                        RectF(x(0.24f), y(0.06f), x(0.76f), y(0.97f)),
                        0.13f * w, 0.13f * w, Path.Direction.CW
                    )
                }
                val leftShoulder = Path().apply {
                    addRoundRect(
                        RectF(x(0.03f), y(0.05f), x(0.31f), y(0.36f)),
                        0.11f * w, 0.11f * w, Path.Direction.CW
                    )
                }
                val rightShoulder = Path().apply {
                    addRoundRect(
                        RectF(x(0.69f), y(0.05f), x(0.97f), y(0.36f)),
                        0.11f * w, 0.11f * w, Path.Direction.CW
                    )
                }
                val neck = Path().apply {
                    addRoundRect(
                        RectF(x(0.40f), y(-0.02f), x(0.60f), y(0.16f)),
                        0.05f * w, 0.05f * w, Path.Direction.CW
                    )
                }
                torso.op(leftShoulder, Path.Op.UNION)
                torso.op(rightShoulder, Path.Op.UNION)
                torso.op(neck, Path.Op.DIFFERENCE)
                path.addPath(torso)
            }

            "leggings" -> {
                val belt = Path().apply {
                    addRoundRect(
                        RectF(x(0.16f), y(0.03f), x(0.84f), y(0.20f)),
                        0.05f * w, 0.05f * w, Path.Direction.CW
                    )
                }
                val left = Path().apply {
                    addRoundRect(
                        RectF(x(0.18f), y(0.14f), x(0.46f), y(0.99f)),
                        0.09f * w, 0.09f * w, Path.Direction.CW
                    )
                }
                val right = Path().apply {
                    addRoundRect(
                        RectF(x(0.54f), y(0.14f), x(0.82f), y(0.99f)),
                        0.09f * w, 0.09f * w, Path.Direction.CW
                    )
                }
                belt.op(left, Path.Op.UNION)
                belt.op(right, Path.Op.UNION)
                path.addPath(belt)
            }

            else -> {
                fun boot(offset: Float): Path = Path().apply {
                    moveTo(x(offset + 0.04f), y(0.10f))
                    lineTo(x(offset + 0.32f), y(0.10f))
                    lineTo(x(offset + 0.32f), y(0.60f))
                    lineTo(x(offset + 0.46f), y(0.62f))
                    cubicTo(
                        x(offset + 0.52f), y(0.70f),
                        x(offset + 0.48f), y(0.92f),
                        x(offset + 0.36f), y(0.92f)
                    )
                    lineTo(x(offset + 0.04f), y(0.92f))
                    close()
                }
                path.addPath(boot(0.02f))
                path.addPath(boot(0.48f))
            }
        }
        return path
    }

    private fun shieldPath(box: RectF): Path {
        val w = box.width()
        val h = box.height()
        return Path().apply {
            moveTo(box.left + 0.50f * w, box.top + 0.02f * h)
            lineTo(box.left + 0.92f * w, box.top + 0.16f * h)
            lineTo(box.left + 0.92f * w, box.top + 0.52f * h)
            cubicTo(
                box.left + 0.92f * w, box.top + 0.82f * h,
                box.left + 0.66f * w, box.top + 0.94f * h,
                box.left + 0.50f * w, box.top + 0.99f * h
            )
            cubicTo(
                box.left + 0.34f * w, box.top + 0.94f * h,
                box.left + 0.08f * w, box.top + 0.82f * h,
                box.left + 0.08f * w, box.top + 0.52f * h
            )
            lineTo(box.left + 0.08f * w, box.top + 0.16f * h)
            close()
        }
    }

    // ------------------------------------------------------------------ utils

    private fun durabilityColor(percent: Int, settings: RustCore.ArmorSettings): Int =
        when {
            percent >= 60 -> settings.accent
            percent >= 30 -> settings.mid
            else -> settings.low
        }

    private fun ellipsize(value: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(value) <= maxWidth) return value
        val ellipsis = "…"
        var end = value.length
        while (end > 1 && paint.measureText(value.substring(0, end) + ellipsis) > maxWidth) end--
        return value.substring(0, end) + ellipsis
    }

    private fun textHeight(size: Float): Float {
        text.textSize = size
        return text.descent() - text.ascent()
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(
            alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color)
        )

    private fun dpf(value: Float): Float = value * density * elementScale

    private fun dp(value: Float): Float = value * density

    private fun spf(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value * elementScale, metrics)

    private class HeaderLayout(
        val shield: RectF,
        val baseline: Float,
        val label: String,
        val suffix: String,
        val badge: String?,
        val badgeRect: RectF,
        var badgeBaseline: Float,
        val size: Float
    )

    private class SlotLayout(
        val slot: RustCore.ArmorSlotState,
        val percentLabel: String,
        val icon: RectF,
        val cell: RectF,
        val nameWidth: Float,
        val percentWidth: Float,
        val showNames: Boolean,
        val showPercent: Boolean,
        val showBar: Boolean,
        val barHeight: Float,
        val nameSize: Float,
        val percentSize: Float,
        var nameBaseline: Float,
        var percentBaseline: Float,
        var bar: RectF?,
        val centered: Boolean
    ) {
        var textLeft: Float = 0f
    }

    private class Layout(
        val width: Int,
        val height: Int,
        val slots: List<SlotLayout>,
        val panel: RectF,
        val header: HeaderLayout?
    )
}
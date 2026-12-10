package org.levimc.launcher.core.rustclient

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import org.levimc.launcher.R
import org.levimc.launcher.rust.RustCore
import org.levimc.launcher.util.LanguageManager
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure Armor HUD helpers. No Android dependencies so the durability math,
 * item mapping and ordering rules are covered by JVM unit tests.
 */
internal object RustArmorHudLogic {
    const val SLOT_COUNT = 4

    // Material indices: leather, chain, iron, gold, diamond, netherite, turtle, elytra.
    fun materialOf(itemId: Int): Int = when (itemId) {
        298, 299, 300, 301 -> 0
        302, 303, 304, 305 -> 1
        306, 307, 308, 309 -> 2
        314, 315, 316, 317 -> 3
        310, 311, 312, 313 -> 4
        748, 749, 750, 751 -> 5
        469 -> 6
        444 -> 7
        else -> -1
    }

    fun slotOf(itemId: Int): Int = when (itemId) {
        298, 302, 306, 310, 314, 748, 469 -> 0
        299, 303, 307, 311, 315, 749, 444 -> 1
        300, 304, 308, 312, 316, 750 -> 2
        301, 305, 309, 313, 317, 751 -> 3
        else -> -1
    }

    private val POINTS = arrayOf(
        intArrayOf(1, 3, 2, 1),
        intArrayOf(2, 5, 4, 1),
        intArrayOf(2, 6, 5, 2),
        intArrayOf(2, 5, 3, 1),
        intArrayOf(3, 8, 6, 3),
        intArrayOf(3, 8, 6, 3),
        intArrayOf(2, 0, 0, 0),
        intArrayOf(0, 0, 0, 0)
    )

    fun armorPoints(itemId: Int): Int {
        val material = materialOf(itemId)
        val slot = slotOf(itemId)
        if (material < 0 || slot < 0) return 0
        return POINTS[material][slot]
    }

    fun remaining(damage: Int, maxDamage: Int): Int = max(0, maxDamage - damage)

    fun percent(damage: Int, maxDamage: Int): Int =
        if (maxDamage <= 0) 0 else (remaining(damage, maxDamage) * 100f / maxDamage).roundToInt()

    fun isLow(damage: Int, maxDamage: Int, thresholdPercent: Int): Boolean =
        maxDamage > 0 && percent(damage, maxDamage) <= thresholdPercent

    fun formatDurability(mode: String, damage: Int, maxDamage: Int): String {
        if (maxDamage <= 0) return ""
        val remaining = remaining(damage, maxDamage)
        val percent = percent(damage, maxDamage)
        return when (mode) {
            "number" -> "$remaining/$maxDamage"
            "percent" -> "$percent%"
            "both" -> "$remaining/$maxDamage · $percent%"
            else -> ""
        }
    }

    fun orderedSlots(
        slots: List<RustCore.ArmorSlotValue>,
        order: String,
        hideEmpty: Boolean
    ): List<RustCore.ArmorSlotValue> {
        val ordered =
            if (order == "boots_first") slots.sortedByDescending { it.slot }
            else slots.sortedBy { it.slot }
        return if (hideEmpty) ordered.filter { it.itemId > 0 } else ordered
    }

    fun totalPoints(slots: List<RustCore.ArmorSlotValue>): Int =
        slots.sumOf { armorPoints(it.itemId) }
}

/** Every user-tunable Armor HUD option, persisted by the Rust core. */
internal data class RustArmorHudSettings(
    val layout: String,
    val order: String,
    val scale: Int,
    val iconSize: Int,
    val showIcons: Boolean,
    val showNames: Boolean,
    val nameMode: String,
    val durabilityMode: String,
    val barThickness: Int,
    val warningThreshold: Int,
    val warningBlink: Boolean,
    val warningColor: Int,
    val color: Int,
    val background: String,
    val hideEmpty: Boolean,
    val showArmorPoints: Boolean,
    val opacity: Int,
    val textShadow: Boolean,
    val x: Int,
    val y: Int
) {
    companion object {
        const val MODULE_ID = "armor_hud"

        fun read(): RustArmorHudSettings {
            fun int(key: String, fallback: Int, min: Int, max: Int): Int =
                ((RustCore.moduleSetting(MODULE_ID, key, fallback) as? Number)?.toInt() ?: fallback)
                    .coerceIn(min, max)
            fun bool(key: String, fallback: Boolean): Boolean =
                RustCore.moduleSetting(MODULE_ID, key, fallback) as? Boolean ?: fallback
            fun text(key: String, fallback: String): String =
                RustCore.moduleSetting(MODULE_ID, key, fallback) as? String ?: fallback
            return RustArmorHudSettings(
                layout = text("layout", "vertical"),
                order = text("order", "helmet_first"),
                scale = int("scale", 100, 60, 200),
                iconSize = int("icon_size", 26, 16, 48),
                showIcons = bool("show_icons", true),
                showNames = bool("show_names", true),
                nameMode = text("name_mode", "full"),
                durabilityMode = text("durability_mode", "both"),
                barThickness = int("bar_thickness", 4, 2, 8),
                warningThreshold = int("warning_threshold", 20, 5, 50),
                warningBlink = bool("warning_blink", true),
                warningColor = int("warning_color", 0xFFFF6B6B.toInt(), Int.MIN_VALUE, Int.MAX_VALUE),
                color = int("color", 0xFFF5F3FF.toInt(), Int.MIN_VALUE, Int.MAX_VALUE),
                background = text("background", "glass"),
                hideEmpty = bool("hide_empty", false),
                showArmorPoints = bool("show_armor_points", true),
                opacity = int("opacity", 85, 20, 100),
                textShadow = bool("text_shadow", true),
                x = int("x", -1, -1, 10000),
                y = int("y", -1, -1, 10000)
            )
        }
    }
}

/**
 * Draws the equipped armor with real durability values reported by the Rust
 * core. When the running Minecraft build does not expose armor data the view
 * says so instead of inventing items, matching the ping/coords HUD policy.
 */
internal class RustArmorHudView(activity: Activity) : View(activity) {
    private val uiContext = LanguageManager.createLocalizedContext(activity)
    private val density = activity.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private var settings = RustArmorHudSettings.read()
    private var snapshot: RustCore.ArmorSnapshot? = null
    private var lastSignature = ""

    init {
        alpha = settings.opacity / 100f
    }

    fun configure(value: RustArmorHudSettings) {
        settings = value
        alpha = value.opacity / 100f
        refreshLayout()
    }

    fun update(value: RustCore.ArmorSnapshot?) {
        snapshot = value
        refreshLayout()
    }

    private fun refreshLayout() {
        val signature = settings.toString() + "|" + (snapshot?.status ?: "") + "|" +
            (snapshot?.slots?.joinToString(",") { "${it.itemId}:${it.damage}:${it.maxDamage}" } ?: "")
        if (signature != lastSignature) {
            lastSignature = signature
            requestLayout()
        }
        invalidate()
    }

    private fun s(): Float = settings.scale / 100f
    private fun dp(value: Float): Float = value * density
    private fun iconSize(): Float = dp(settings.iconSize.toFloat()) * s()
    private fun pad(): Float = dp(9f) * s()
    private fun gap(): Float = dp(6f) * s()
    private fun barHeight(): Float = dp(settings.barThickness.toFloat()) * s()
    private fun nameTextSize(): Float = dp(11f) * s()
    private fun durTextSize(): Float = dp(10f) * s()
    private fun showBar(): Boolean =
        settings.durabilityMode == "bar" || settings.durabilityMode == "both"

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = render(null)
        setMeasuredDimension(size[0].toInt().coerceAtLeast(1), size[1].toInt().coerceAtLeast(1))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        render(canvas)
    }

    private class Entry(
        val value: RustCore.ArmorSlotValue,
        val name: String,
        val durability: String,
        val textWidth: Float
    )

    private fun materialName(material: Int): String = uiContext.getString(
        when (material) {
            0 -> R.string.rust_armor_material_leather
            1 -> R.string.rust_armor_material_chain
            2 -> R.string.rust_armor_material_iron
            3 -> R.string.rust_armor_material_gold
            4 -> R.string.rust_armor_material_diamond
            5 -> R.string.rust_armor_material_netherite
            6 -> R.string.rust_armor_material_turtle
            7 -> R.string.rust_armor_material_elytra
            else -> R.string.rust_armor_material_unknown
        }
    )

    private fun slotName(slot: Int): String = uiContext.getString(
        when (slot) {
            0 -> R.string.rust_armor_slot_helmet
            1 -> R.string.rust_armor_slot_chestplate
            2 -> R.string.rust_armor_slot_leggings
            else -> R.string.rust_armor_slot_boots
        }
    )

    private fun entryName(value: RustCore.ArmorSlotValue): String {
        if (value.itemId <= 0) return slotName(value.slot)
        val material = RustArmorHudLogic.materialOf(value.itemId)
        if (settings.nameMode == "short") {
            val code = when (material) {
                0 -> "LEA"; 1 -> "CHN"; 2 -> "IRN"; 3 -> "GLD"
                4 -> "DIA"; 5 -> "NET"; 6 -> "TRT"; 7 -> "ELY"
                else -> "ARM"
            }
            if (material == 7) return code
            val slotCode = when (value.slot) { 0 -> "H"; 1 -> "C"; 2 -> "L"; else -> "B" }
            return "$code·$slotCode"
        }
        if (material == 7) return materialName(material)
        return materialName(material) + " " + slotName(value.slot)
    }

    private fun buildEntries(): List<Entry> {
        val snap = snapshot ?: return emptyList()
        if (snap.status != "live") return emptyList()
        textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        return RustArmorHudLogic.orderedSlots(snap.slots, settings.order, settings.hideEmpty).map { value ->
            val name = if (settings.showNames) entryName(value) else ""
            val durability = if (value.itemId > 0) {
                RustArmorHudLogic.formatDurability(settings.durabilityMode, value.damage, value.maxDamage)
            } else "–"
            textPaint.textSize = nameTextSize()
            var width = if (name.isNotEmpty()) textPaint.measureText(name) else 0f
            textPaint.textSize = durTextSize()
            if (durability.isNotEmpty()) width = max(width, textPaint.measureText(durability))
            Entry(value, name, durability, width)
        }
    }

    private fun applyShadow() {
        if (settings.textShadow) {
            textPaint.setShadowLayer(dp(2f) * s(), 0f, dp(1f) * s(), Color.BLACK)
        } else {
            textPaint.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
    }

    private fun drawBackground(canvas: Canvas?, width: Float, height: Float) {
        if (canvas == null) return
        val radius = dp(10f) * s()
        rect.set(0f, 0f, width, height)
        paint.style = Paint.Style.FILL
        when (settings.background) {
            "minimal" -> paint.color = Color.TRANSPARENT
            "outline" -> paint.color = Color.parseColor("#6609090F")
            else -> paint.color = Color.parseColor("#CC15141F")
        }
        canvas.drawRoundRect(rect, radius, radius, paint)
        if (settings.background != "minimal") {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f) * s()
            paint.color = if (settings.background == "outline") Color.parseColor("#8B5CF6")
            else Color.parseColor("#66302842")
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    private fun wrapNote(text: String, maxWidth: Float): List<String> {
        textPaint.textSize = dp(11f) * s()
        val words = text.split(" ")
        val lines = ArrayList<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (textPaint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                current = StringBuilder(candidate)
            } else {
                lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun render(canvas: Canvas?): FloatArray {
        val status = snapshot?.status ?: "unavailable"
        val entries = buildEntries()
        if (status != "live" || entries.isEmpty()) {
            val note = uiContext.getString(
                when {
                    status == "unsupported" -> R.string.rust_armor_unsupported
                    status != "live" -> R.string.rust_armor_waiting
                    else -> R.string.rust_armor_no_armor
                }
            )
            val lines = wrapNote(note, dp(220f) * s())
            val lineH = dp(14f) * s()
            var widest = 0f
            textPaint.textSize = dp(11f) * s()
            for (line in lines) widest = max(widest, textPaint.measureText(line))
            val width = pad() * 2 + widest
            val height = pad() * 2 + lineH * lines.size
            if (canvas != null) {
                drawBackground(canvas, width, height)
                textPaint.color = settings.color
                textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                textPaint.textAlign = Paint.Align.LEFT
                applyShadow()
                var y = pad() + lineH * 0.78f
                for (line in lines) {
                    canvas.drawText(line, pad(), y, textPaint)
                    y += lineH
                }
            }
            return floatArrayOf(width, height)
        }

        val icon = if (settings.showIcons) iconSize() else 0f
        val barH = if (showBar()) barHeight() else 0f
        val barGap = if (barH > 0) dp(2f) * s() else 0f
        val iconBlockH = if (icon > 0) icon + barGap + barH else 0f
        val nameH = if (settings.showNames) nameTextSize() * 1.3f else 0f
        val pointsH = if (settings.showArmorPoints) dp(15f) * s() else 0f
        val pointsGap = if (pointsH > 0) gap() else 0f

        if (settings.layout == "horizontal") {
            var x = pad()
            var tallest = 0f
            val columns = ArrayList<Pair<Float, Float>>()
            for (entry in entries) {
                val durH = if (entry.durability.isNotEmpty()) durTextSize() * 1.3f else 0f
                val columnW = max(icon, entry.textWidth)
                val columnH = iconBlockH + nameH + durH
                tallest = max(tallest, columnH)
                columns.add(Pair(x, columnW))
                x += columnW + gap()
            }
            var width = x - gap() + pad()
            var height = pad() * 2 + tallest
            if (pointsH > 0) {
                val pointsW = drawPoints(null, pad(), 0f)
                width = max(width, pointsW + pad() * 2)
                height += pointsGap + pointsH
            }
            if (canvas != null) {
                drawBackground(canvas, width, height)
                for (index in entries.indices) {
                    val (columnX, columnW) = columns[index]
                    drawEntry(canvas, entries[index], columnX, pad(), columnW, true)
                }
                if (pointsH > 0) drawPoints(canvas, pad(), pad() + tallest + pointsGap)
            }
            return floatArrayOf(width, height)
        }

        var y = pad()
        var widest = 0f
        val positions = ArrayList<Float>()
        for (entry in entries) {
            val durH = if (entry.durability.isNotEmpty()) durTextSize() * 1.3f else 0f
            val textBlockH = nameH + durH
            val rowH = max(iconBlockH, textBlockH)
            val rowW = (if (icon > 0) icon + dp(8f) * s() else 0f) + entry.textWidth
            widest = max(widest, rowW)
            positions.add(y)
            y += rowH + gap()
        }
        var width = pad() * 2 + widest
        var height = y - gap() + pad()
        if (pointsH > 0) {
            val pointsW = drawPoints(null, pad(), height - pad() + pointsGap)
            width = max(width, pointsW + pad() * 2)
            height += pointsGap + pointsH
        }
        if (canvas != null) {
            drawBackground(canvas, width, height)
            for (index in entries.indices) {
                drawEntry(canvas, entries[index], pad(), positions[index], widest, false)
            }
            if (pointsH > 0) drawPoints(canvas, pad(), y - gap() + pointsGap)
        }
        return floatArrayOf(width, height)
    }

    private fun drawEntry(canvas: Canvas, entry: Entry, x: Float, y: Float, span: Float, horizontal: Boolean) {
        val icon = if (settings.showIcons) iconSize() else 0f
        val barH = if (showBar()) barHeight() else 0f
        val low = entry.value.itemId > 0 &&
            RustArmorHudLogic.isLow(entry.value.damage, entry.value.maxDamage, settings.warningThreshold)
        val blinkDim = low && settings.warningBlink && (SystemClock.elapsedRealtime() / 350L) % 2L == 1L
        val iconX = if (horizontal) x + (span - icon) / 2f else x
        val iconY: Float
        val textX: Float
        val textY: Float
        if (horizontal) {
            iconY = y
            textX = x + span / 2f
            textY = y + (if (icon > 0) icon + (if (barH > 0) dp(2f) * s() + barH else 0f) else 0f)
            textPaint.textAlign = Paint.Align.CENTER
        } else {
            val durH = if (entry.durability.isNotEmpty()) durTextSize() * 1.3f else 0f
            val textBlockH = (if (settings.showNames) nameTextSize() * 1.3f else 0f) + durH
            val iconBlockH = if (icon > 0) icon + (if (barH > 0) dp(2f) * s() + barH else 0f) else 0f
            val rowH = max(iconBlockH, textBlockH)
            iconY = y + (rowH - iconBlockH) / 2f
            textX = x + (if (icon > 0) icon + dp(8f) * s() else 0f)
            textY = y + (rowH - textBlockH) / 2f
            textPaint.textAlign = Paint.Align.LEFT
        }
        if (icon > 0) {
            if (entry.value.itemId > 0) {
                drawItemIcon(canvas, iconX, iconY, icon, entry.value)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1f) * s()
                paint.color = Color.argb(90, 180, 170, 200)
                rect.set(iconX, iconY, iconX + icon, iconY + icon)
                canvas.drawRoundRect(rect, dp(4f) * s(), dp(4f) * s(), paint)
                canvas.drawLine(iconX + icon * 0.3f, iconY + icon * 0.5f, iconX + icon * 0.7f, iconY + icon * 0.5f, paint)
            }
            if (barH > 0 && entry.value.itemId > 0 && entry.value.maxDamage > 0) {
                val barY = iconY + icon + dp(2f) * s()
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(140, 30, 28, 42)
                rect.set(iconX, barY, iconX + icon, barY + barH)
                canvas.drawRoundRect(rect, barH / 2f, barH / 2f, paint)
                val fraction = RustArmorHudLogic.remaining(entry.value.damage, entry.value.maxDamage) /
                    entry.value.maxDamage.toFloat()
                paint.color = barColor(entry.value, low)
                paint.alpha = if (blinkDim) 90 else 255
                rect.set(iconX, barY, iconX + icon * fraction.coerceIn(0f, 1f), barY + barH)
                canvas.drawRoundRect(rect, barH / 2f, barH / 2f, paint)
                paint.alpha = 255
            }
        }
        applyShadow()
        var cursorY = textY
        if (entry.name.isNotEmpty()) {
            textPaint.textSize = nameTextSize()
            textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textPaint.color = settings.color
            canvas.drawText(entry.name, textX, cursorY + nameTextSize(), textPaint)
            cursorY += nameTextSize() * 1.3f
        }
        if (entry.durability.isNotEmpty()) {
            textPaint.textSize = durTextSize()
            textPaint.typeface = Typeface.create("monospace", Typeface.NORMAL)
            textPaint.color = if (low) settings.warningColor else Color.parseColor("#A6A0B5")
            textPaint.alpha = if (blinkDim) 110 else 255
            canvas.drawText(entry.durability, textX, cursorY + durTextSize(), textPaint)
            textPaint.alpha = 255
        }
    }

    private fun barColor(value: RustCore.ArmorSlotValue, low: Boolean): Int {
        if (low) return settings.warningColor
        val percent = RustArmorHudLogic.percent(value.damage, value.maxDamage)
        return when {
            percent > 60 -> Color.parseColor("#50E37A")
            percent > 30 -> Color.parseColor("#FFD166")
            else -> Color.parseColor("#FF9F43")
        }
    }

    private fun materialColor(material: Int): Int = when (material) {
        0 -> Color.parseColor("#A06540")
        1 -> Color.parseColor("#B8BEC9")
        2 -> Color.parseColor("#D8D8D8")
        3 -> Color.parseColor("#F0C93C")
        4 -> Color.parseColor("#4AEDD9")
        5 -> Color.parseColor("#6B5B66")
        6 -> Color.parseColor("#7CB342")
        7 -> Color.parseColor("#9A8FB8")
        else -> Color.parseColor("#8F8F9F")
    }

    private fun drawItemIcon(canvas: Canvas, x: Float, y: Float, size: Float, value: RustCore.ArmorSlotValue) {
        val material = RustArmorHudLogic.materialOf(value.itemId)
        val slot = if (material == 7) 1 else value.slot
        canvas.save()
        canvas.translate(x, y)
        val scale = size / 24f
        canvas.scale(scale, scale)
        path.reset()
        if (material == 7) {
            path.moveTo(12f, 3f)
            path.lineTo(4f, 6f)
            path.lineTo(4f, 18f)
            path.quadTo(8f, 14f, 11f, 19f)
            path.lineTo(12f, 21f)
            path.lineTo(13f, 19f)
            path.quadTo(16f, 14f, 20f, 18f)
            path.lineTo(20f, 6f)
            path.close()
        } else when (slot) {
            0 -> {
                path.moveTo(4f, 15f)
                path.lineTo(4f, 9f)
                path.quadTo(4f, 3f, 12f, 3f)
                path.quadTo(20f, 3f, 20f, 9f)
                path.lineTo(20f, 15f)
                path.lineTo(15f, 15f)
                path.lineTo(15f, 11f)
                path.lineTo(9f, 11f)
                path.lineTo(9f, 15f)
                path.close()
            }
            1 -> {
                path.moveTo(3f, 4f)
                path.lineTo(9f, 4f)
                path.lineTo(9f, 7f)
                path.quadTo(12f, 9f, 15f, 7f)
                path.lineTo(15f, 4f)
                path.lineTo(21f, 4f)
                path.lineTo(21f, 11f)
                path.lineTo(18f, 11f)
                path.lineTo(18f, 21f)
                path.lineTo(6f, 21f)
                path.lineTo(6f, 11f)
                path.lineTo(3f, 11f)
                path.close()
            }
            2 -> {
                path.moveTo(6f, 3f)
                path.lineTo(18f, 3f)
                path.lineTo(18f, 10f)
                path.lineTo(16f, 21f)
                path.lineTo(13f, 21f)
                path.lineTo(12f, 12f)
                path.lineTo(11f, 21f)
                path.lineTo(8f, 21f)
                path.lineTo(6f, 10f)
                path.close()
            }
            else -> {
                path.moveTo(4f, 8f)
                path.lineTo(9f, 8f)
                path.lineTo(9f, 15f)
                path.lineTo(11f, 17f)
                path.lineTo(11f, 20f)
                path.lineTo(4f, 20f)
                path.close()
                path.moveTo(15f, 8f)
                path.lineTo(20f, 8f)
                path.lineTo(20f, 20f)
                path.lineTo(13f, 20f)
                path.lineTo(13f, 17f)
                path.lineTo(15f, 15f)
                path.close()
            }
        }
        val fill = materialColor(material)
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f
        paint.color = Color.rgb(
            (Color.red(fill) * 0.55f).toInt(),
            (Color.green(fill) * 0.55f).toInt(),
            (Color.blue(fill) * 0.55f).toInt()
        )
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private fun drawPoints(canvas: Canvas?, x: Float, y: Float): Float {
        val total = RustArmorHudLogic.totalPoints(snapshot?.slots ?: emptyList())
        val size = dp(13f) * s()
        textPaint.textSize = durTextSize()
        textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textPaint.textAlign = Paint.Align.LEFT
        val text = "$total/20"
        val width = size + dp(5f) * s() + textPaint.measureText(text)
        if (canvas != null) {
            canvas.save()
            canvas.translate(x, y)
            val scale = size / 24f
            canvas.scale(scale, scale)
            path.reset()
            path.moveTo(12f, 2f)
            path.lineTo(20f, 5f)
            path.lineTo(20f, 11f)
            path.quadTo(20f, 18f, 12f, 22f)
            path.quadTo(4f, 18f, 4f, 11f)
            path.lineTo(4f, 5f)
            path.close()
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#8B5CF6")
            canvas.drawPath(path, paint)
            canvas.restore()
            applyShadow()
            textPaint.color = settings.color
            canvas.drawText(text, x + size + dp(5f) * s(), y + size * 0.82f, textPaint)
        }
        return width
    }
}

package org.levimc.launcher.core.rustclient

import android.app.Activity
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import org.levimc.launcher.core.mods.inbuilt.overlay.InbuiltOverlayManager
import org.levimc.launcher.rust.RustCore

/**
 * RUST CLIENT ClickGUI rendered inside the Minecraft activity window.
 * Module catalog, search, categories, HUD settings and profiles all come from
 * the Rust core; this class only renders and forwards user intent.
 */
class RustClickGuiOverlay(
    private val activity: Activity,
    private val overlayManager: InbuiltOverlayManager?,
    private val client: RustClientOverlay
) {
    private val windowManager = activity.getSystemService(Activity.WINDOW_SERVICE) as WindowManager
    private val density = activity.resources.displayMetrics.density

    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var content: FrameLayout? = null
    private var listContainer: LinearLayout? = null
    private var search: EditText? = null
    private var category = "hud"
    private var query = ""
    private val chips = HashMap<String, TextView>()

    private val categories = linkedMapOf(
        "hud" to "HUD",
        "movement" to "Movement",
        "visuals" to "Visuals",
        "performance" to "Performance",
        "client" to "Client"
    )

    private val purple = Color.parseColor("#8B5CF6")
    private val purpleLight = Color.parseColor("#A78BFA")
    private val textPrimary = Color.parseColor("#F5F3FF")
    private val textSecondary = Color.parseColor("#A6A0B5")
    private val cardColor = Color.parseColor("#15141F")
    private val secondary = Color.parseColor("#201B2D")
    private val border = Color.parseColor("#302842")

    fun isShowing(): Boolean = root != null

    fun show() {
        if (root != null) return
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#D909090F"))
            isClickable = true
        }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, dp(22f), border)
            setPadding(dp(16f), dp(16f), dp(16f), dp(12f))
            elevation = dp(12f).toFloat()
            isClickable = true
        }
        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
            marginStart = dp(16f)
            marginEnd = dp(16f)
        }
        overlay.addView(card, cardParams)

        card.addView(buildHeader())
        card.addView(buildSearch())
        card.addView(buildCategories())

        val body = FrameLayout(activity)
        card.addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(380f)
        ))

        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            scrollBarSize = 0
            addView(list)
        }
        body.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        listContainer = list
        content = body

        card.addView(buildFooter())

        val wmParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            token = activity.window.decorView.windowToken
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        try {
            windowManager.addView(overlay, wmParams)
        } catch (_: Exception) {
            return
        }
        root = overlay
        params = wmParams
        RustCore.setGui(true, category, query)
        renderModules()
    }

    fun hide() {
        val overlay = root ?: return
        RustCore.setGui(false, category, query)
        try {
            windowManager.removeView(overlay)
        } catch (_: Exception) {
        }
        root = null
        params = null
        content = null
        listContainer = null
        chips.clear()
    }

    private fun buildHeader(): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        titles.addView(label("RUST CLIENT", 18f, textPrimary, bold = true))
        titles.addView(label("ClickGUI", 11f, textSecondary))
        row.addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val close = label("✕", 16f, textSecondary, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(secondary, dp(18f), border)
            setOnClickListener { hide() }
        }
        row.addView(close, LinearLayout.LayoutParams(dp(36f), dp(36f)))
        return row
    }

    private fun buildSearch(): View {
        val field = EditText(activity).apply {
            hint = "Search modules…"
            setHintTextColor(textSecondary)
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            background = rounded(secondary, dp(12f), border)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    renderModules()
                }
            })
        }
        val wrapper = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12f), 0, 0)
        }
        wrapper.addView(field, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42f)
        ))
        search = field
        return wrapper
    }

    private fun buildCategories(): View {
        val scroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(10f), 0, dp(4f))
        }
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        categories.forEach { (id, title) ->
            val chip = label(title, 12f, textSecondary, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
                background = rounded(secondary, dp(20f), border)
                setOnClickListener {
                    category = id
                    renderModules()
                }
            }
            chips[id] = chip
            row.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34f)
            ).apply { marginEnd = dp(8f) })
        }
        scroll.addView(row)
        return scroll
    }

    private fun buildFooter(): View {
        val footer = label("Rust core · modules save instantly", 10f, textSecondary)
        footer.gravity = Gravity.CENTER
        footer.setPadding(0, dp(10f), 0, 0)
        return footer
    }

    private fun renderModules() {
        val list = listContainer ?: return
        list.removeAllViews()
        chips.forEach { (id, chip) ->
            val selected = id == category
            chip.setTextColor(if (selected) Color.WHITE else textSecondary)
            chip.background = if (selected) rounded(purple, dp(20f), purpleLight)
            else rounded(secondary, dp(20f), border)
        }

        val modules = RustCore.setGui(true, category, query)
        if (modules.isEmpty()) {
            list.addView(label("No module matches this search.", 12f, textSecondary).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(28f), 0, dp(28f))
            })
        }
        modules.forEach { module ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(10f), dp(10f), dp(10f))
                background = rounded(secondary, dp(14f), border)
            }
            val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(label(module.name, 14f, textPrimary, bold = true))
            val description = if (module.hudElement == "ping" || module.hudElement == "coords") {
                "${module.description} (no data source while offline)"
            } else module.description
            texts.addView(label(description, 10f, textSecondary))
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            if (module.hudElement != null) {
                val settings = label("⚙", 16f, purpleLight, bold = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
                    setOnClickListener { showSettings(module) }
                }
                row.addView(settings, LinearLayout.LayoutParams(dp(32f), dp(36f)))
            }

            val toggle = Switch(activity).apply {
                isChecked = RustCore.isModuleEnabled(module.id)
                thumbTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(purple, textSecondary)
                )
                trackTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Color.parseColor("#665B21B6"), secondary)
                )
                setOnCheckedChangeListener { _, checked ->
                    RustCore.setModuleEnabled(module.id, checked)
                    if (module.hudElement != null) client.onHudConfigChanged()
                    module.nativeMod?.let { overlayManager?.handleModToggle(it, checked) }
                }
            }
            row.addView(toggle, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            list.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) })
        }

        if (category == "client" && query.isBlank()) {
            renderProfiles(list)
        }
    }

    private fun renderProfiles(list: LinearLayout) {
        val header = label("PROFILES", 10f, textSecondary, bold = true)
        header.setPadding(0, dp(14f), 0, dp(8f))
        list.addView(header)

        RustCore.profiles().forEach { profile ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(10f), dp(10f), dp(10f))
                background = rounded(secondary, dp(14f), if (profile.active) purple else border)
            }
            row.addView(label(
                if (profile.active) "${profile.name}  ·  active" else profile.name,
                13f, if (profile.active) purpleLight else textPrimary, bold = true
            ), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            if (!profile.active) {
                row.addView(actionButton("Load") {
                    if (RustCore.activateProfile(profile.name)) {
                        client.onHudConfigChanged()
                        renderModules()
                    }
                })
                row.addView(actionButton("Delete") {
                    if (RustCore.deleteProfile(profile.name)) renderModules()
                })
            }
            list.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6f) })
        }

        val saveRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }
        val nameField = EditText(activity).apply {
            hint = "New profile name"
            setHintTextColor(textSecondary)
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            background = rounded(secondary, dp(12f), border)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            isSingleLine = true
        }
        saveRow.addView(nameField, LinearLayout.LayoutParams(0, dp(40f), 1f).apply {
            marginEnd = dp(8f)
        })
        saveRow.addView(actionButton("Save") {
            val name = nameField.text.toString()
            if (name.isNotBlank()) {
                RustCore.saveProfile(name)
                nameField.setText("")
                renderModules()
            }
        })
        list.addView(saveRow)
    }

    private fun showSettings(module: RustCore.ModuleDef) {
        val body = content ?: return
        val element = module.hudElement ?: return
        val snapshot = RustCore.hudSnapshot().firstOrNull { it.id == element }
        val scale = ((snapshot?.scale ?: 1f) * 100).toInt()
        val style = snapshot?.style ?: "glass"

        body.removeAllViews()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }

        val back = label("← Back to modules", 12f, purpleLight, bold = true).apply {
            setOnClickListener {
                body.removeAllViews()
                val list = listContainer!!
                (list.parent as? android.view.ViewGroup)?.removeView(list)
                val scroll = ScrollView(activity).apply {
                    isFillViewport = true
                    addView(list)
                }
                body.addView(scroll, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                ))
                renderModules()
            }
        }
        panel.addView(back)
        panel.addView(label(module.name, 18f, textPrimary, bold = true).apply {
            setPadding(0, dp(12f), 0, 0)
        })
        panel.addView(label(module.description, 11f, textSecondary))

        panel.addView(label("HUD SCALE · ${scale}%", 10f, textSecondary, bold = true).apply {
            setPadding(0, dp(18f), 0, 0)
        })
        val seek = SeekBar(activity).apply {
            max = 140
            progress = (scale - 60).coerceIn(0, 140)
            progressTintList = android.content.res.ColorStateList.valueOf(purple)
            thumbTintList = android.content.res.ColorStateList.valueOf(purpleLight)
        }
        val scaleLabel = panel.getChildAt(panel.childCount - 1) as TextView
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                scaleLabel.text = "HUD SCALE · ${value + 60}%"
            }

            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {
                val current = RustCore.hudSnapshot().firstOrNull { it.id == element }
                RustCore.setHudElement(
                    element, current?.x ?: 0, current?.y ?: 0,
                    (bar?.progress ?: 40) + 60, current?.style ?: style
                )
                client.onHudConfigChanged()
            }
        })
        panel.addView(seek, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44f)
        ))

        panel.addView(label("STYLE", 10f, textSecondary, bold = true).apply {
            setPadding(0, dp(12f), 0, dp(6f))
        })
        val styles = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("glass" to "Glass", "outline" to "Outline", "minimal" to "Minimal").forEach { (id, name) ->
            val chip = label(name, 12f, if (id == style) Color.WHITE else textSecondary, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
                background = if (id == style) rounded(purple, dp(20f), purpleLight)
                else rounded(secondary, dp(20f), border)
                setOnClickListener {
                    val current = RustCore.hudSnapshot().firstOrNull { it.id == element }
                    RustCore.setHudElement(
                        element, current?.x ?: 0, current?.y ?: 0,
                        ((current?.scale ?: 1f) * 100).toInt(), id
                    )
                    client.onHudConfigChanged()
                    showSettings(module)
                }
            }
            styles.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34f)
            ).apply { marginEnd = dp(8f) })
        }
        panel.addView(styles)

        if (element == "ping" || element == "coords") {
            panel.addView(label(
                "This element shows real data only when the game exposes it. " +
                    "No sample is available right now, so it renders as \"--\".",
                10f, textSecondary
            ).apply { setPadding(0, dp(16f), 0, 0) })
        }

        body.addView(panel, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun actionButton(text: String, onClick: () -> Unit): TextView {
        return label(text, 11f, purpleLight, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            background = rounded(secondary, dp(12f), purple)
            setOnClickListener { onClick() }
        }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun rounded(color: Int, radius: Int, stroke: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radius.toFloat()
            setStroke(dp(1f), stroke)
        }
    }

    private fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)
}

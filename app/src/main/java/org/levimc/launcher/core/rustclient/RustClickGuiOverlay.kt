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
import org.levimc.launcher.R
import org.levimc.launcher.core.mods.inbuilt.overlay.InbuiltOverlayManager
import org.levimc.launcher.rust.RustCore
import org.levimc.launcher.util.LanguageManager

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
    private val uiContext = LanguageManager.createLocalizedContext(activity)

    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var content: FrameLayout? = null
    private var listContainer: LinearLayout? = null
    private var search: EditText? = null
    private var category = "all"
    private var query = ""
    private val chips = HashMap<String, TextView>()

    private val categories = linkedMapOf(
        "all" to R.string.rust_gui_category_all,
        "hud" to R.string.rust_gui_category_hud,
        "movement" to R.string.rust_gui_category_movement,
        "visuals" to R.string.rust_gui_category_visuals,
        "performance" to R.string.rust_gui_category_performance,
        "client" to R.string.rust_gui_category_client
    )

    private val purple = Color.parseColor("#8068B8")
    private val purpleLight = Color.parseColor("#B6A2E3")
    private val textPrimary = Color.parseColor("#F5F3FF")
    private val textSecondary = Color.parseColor("#A6A0B5")
    private val cardColor = Color.parseColor("#15141F")
    private val secondary = Color.parseColor("#201B2D")
    private val border = Color.parseColor("#302842")
    private val selectedSurface = Color.parseColor("#292338")

    fun isShowing(): Boolean = root != null

    fun show() {
        if (root != null) return
        val overlay = FrameLayout(uiContext).apply {
            setBackgroundColor(Color.parseColor("#D909090F"))
            isClickable = true
        }

        val card = LinearLayout(uiContext).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, dp(22f), border)
            setPadding(dp(16f), dp(16f), dp(16f), dp(12f))
            elevation = dp(12f).toFloat()
            isClickable = true
        }
        val screen = activity.resources.displayMetrics
        val panelSize = RustClickGuiGeometry.fit(screen.widthPixels, screen.heightPixels, density)
        val cardParams = FrameLayout.LayoutParams(panelSize.width, panelSize.height).apply {
            gravity = Gravity.CENTER
        }
        overlay.addView(card, cardParams)

        card.addView(buildHeader())
        card.addView(buildSearch())
        card.addView(buildCategories())

        val body = FrameLayout(uiContext)
        card.addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val list = LinearLayout(uiContext).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(uiContext).apply {
            isFillViewport = true
            scrollBarSize = 0
            addView(list)
        }
        body.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        listContainer = list
        content = body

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
        val row = LinearLayout(uiContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(uiContext).apply {
            orientation = LinearLayout.VERTICAL
        }
        titles.addView(label("RUST CLIENT", 18f, textPrimary, bold = true))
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
        val field = EditText(uiContext).apply {
            hint = uiContext.getString(R.string.rust_gui_search)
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
        val wrapper = LinearLayout(uiContext).apply {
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
        val scroll = HorizontalScrollView(uiContext).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(10f), 0, dp(4f))
        }
        val row = LinearLayout(uiContext).apply { orientation = LinearLayout.HORIZONTAL }
        categories.forEach { (id, titleResource) ->
            val chip = label(uiContext.getString(titleResource), 12f, textSecondary, bold = true).apply {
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

    private fun renderModules() {
        val list = listContainer ?: return
        list.removeAllViews()
        chips.forEach { (id, chip) ->
            val selected = id == category
            chip.setTextColor(if (selected) purpleLight else textSecondary)
            chip.background = if (selected) rounded(selectedSurface, dp(20f), purple)
            else rounded(secondary, dp(20f), border)
        }

        // Keep the native GUI state in sync, but render from the complete catalog.
        // This prevents an old native category state from hiding newly cataloged modules.
        RustCore.setGui(true, category, query)
        val modules = RustCore.modules().filter { module ->
            category == "all" || module.category == category
        }.filter { module ->
            val name = RustClickGuiText.moduleName(uiContext, module.id, module.name)
            val description = RustClickGuiText.moduleDescription(uiContext, module.id, module.description)
            RustClickGuiText.matches(query, module.id, name, description, module.name, module.description)
        }
        if (modules.isEmpty()) {
            list.addView(label(uiContext.getString(R.string.rust_gui_no_match), 12f, textSecondary).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(28f), 0, dp(28f))
            })
        }
        modules.forEach { module ->
            val row = LinearLayout(uiContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(10f), dp(10f), dp(10f))
                background = rounded(secondary, dp(14f), border)
            }
            val texts = LinearLayout(uiContext).apply { orientation = LinearLayout.VERTICAL }
            val moduleName = RustClickGuiText.moduleName(uiContext, module.id, module.name)
            val description = RustClickGuiText.moduleDescription(uiContext, module.id, module.description)
            texts.addView(label(moduleName, 14f, textPrimary, bold = true))
            texts.addView(label(description, 10f, textSecondary))
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            if (module.hudElement != null || module.id == "crosshair" || module.id == "keystrokes") {
                val settings = label("⚙", 16f, purpleLight, bold = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
                    setOnClickListener { showSettings(module) }
                }
                row.addView(settings, LinearLayout.LayoutParams(dp(32f), dp(36f)))
            }

            val toggle = Switch(uiContext).apply {
                isChecked = RustCore.isModuleEnabled(module.id)
                thumbTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(purple, textSecondary)
                )
                trackTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Color.parseColor("#665C4C78"), secondary)
                )
                setOnCheckedChangeListener { _, checked ->
                    RustCore.setModuleEnabled(module.id, checked)
                    if (module.hudElement != null) client.onHudConfigChanged()
                    module.nativeMod?.let { overlayManager?.handleModToggle(it, checked) }
                    client.onModuleToggle(module.id, checked)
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
        val header = label(uiContext.getString(R.string.rust_gui_profiles), 10f, textSecondary, bold = true)
        header.setPadding(0, dp(14f), 0, dp(8f))
        list.addView(header)

        RustCore.profiles().forEach { profile ->
            val row = LinearLayout(uiContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(10f), dp(10f), dp(10f))
                background = rounded(if (profile.active) selectedSurface else secondary,
                    dp(14f), if (profile.active) purple else border)
            }
            row.addView(label(
                if (profile.active) uiContext.getString(R.string.rust_gui_profile_active, profile.name)
                else profile.name,
                13f, if (profile.active) purpleLight else textPrimary, bold = true
            ), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            if (!profile.active) {
                row.addView(actionButton(uiContext.getString(R.string.rust_gui_profile_load)) {
                    if (RustCore.activateProfile(profile.name)) {
                        client.onHudConfigChanged()
                        renderModules()
                    }
                })
                row.addView(actionButton(uiContext.getString(R.string.rust_gui_profile_delete)) {
                    if (RustCore.deleteProfile(profile.name)) renderModules()
                })
            }
            list.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6f) })
        }

        val saveRow = LinearLayout(uiContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }
        val nameField = EditText(uiContext).apply {
            hint = uiContext.getString(R.string.rust_gui_profile_new_name)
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
        saveRow.addView(actionButton(uiContext.getString(R.string.rust_gui_profile_save)) {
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
        if (module.id == "armor_hud") {
            showArmorSettings(module)
            return
        }
        if (module.id == "crosshair" || module.id == "keystrokes") {
            showOverlaySettings(module)
            return
        }
        val body = content ?: return
        val element = module.hudElement ?: return
        val snapshot = RustCore.hudSnapshot().firstOrNull { it.id == element }
        val scale = ((snapshot?.scale ?: 1f) * 100).toInt()
        val style = snapshot?.style ?: "glass"

        body.removeAllViews()
        val panel = LinearLayout(uiContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }

        val back = label(uiContext.getString(R.string.rust_gui_back_modules), 12f, purpleLight, bold = true).apply {
            setOnClickListener {
                body.removeAllViews()
                val list = listContainer!!
                (list.parent as? android.view.ViewGroup)?.removeView(list)
                val scroll = ScrollView(uiContext).apply {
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
        val moduleName = RustClickGuiText.moduleName(uiContext, module.id, module.name)
        val moduleDescription = RustClickGuiText.moduleDescription(uiContext, module.id, module.description)
        panel.addView(label(moduleName, 18f, textPrimary, bold = true).apply {
            setPadding(0, dp(12f), 0, 0)
        })
        panel.addView(label(moduleDescription, 11f, textSecondary))

        panel.addView(label(uiContext.getString(R.string.rust_gui_hud_scale, scale),
            10f, textSecondary, bold = true).apply {
            setPadding(0, dp(18f), 0, 0)
        })
        val seek = SeekBar(uiContext).apply {
            max = 140
            progress = (scale - 60).coerceIn(0, 140)
            progressTintList = android.content.res.ColorStateList.valueOf(purple)
            thumbTintList = android.content.res.ColorStateList.valueOf(purpleLight)
        }
        val scaleLabel = panel.getChildAt(panel.childCount - 1) as TextView
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                scaleLabel.text = uiContext.getString(R.string.rust_gui_hud_scale, value + 60)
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

        panel.addView(label(uiContext.getString(R.string.rust_gui_style), 10f, textSecondary, bold = true).apply {
            setPadding(0, dp(12f), 0, dp(6f))
        })
        val styles = LinearLayout(uiContext).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "glass" to R.string.rust_gui_style_glass,
            "outline" to R.string.rust_gui_style_outline,
            "minimal" to R.string.rust_gui_style_minimal
        ).forEach { (id, nameResource) ->
            val selected = id == style
            val chip = label(uiContext.getString(nameResource), 12f,
                if (selected) purpleLight else textSecondary, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
                background = if (selected) rounded(selectedSurface, dp(20f), purple)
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
                uiContext.getString(R.string.rust_gui_live_data_note),
                10f, textSecondary
            ).apply { setPadding(0, dp(16f), 0, 0) })
        }

        body.addView(panel, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun showOverlaySettings(module: RustCore.ModuleDef) {
        val body = content ?: return
        val panel = LinearLayout(uiContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }
        panel.addView(label(uiContext.getString(R.string.rust_gui_back_modules), 12f, purpleLight, bold = true).apply {
            setOnClickListener {
                body.removeAllViews()
                val list = listContainer ?: return@setOnClickListener
                (list.parent as? android.view.ViewGroup)?.removeView(list)
                val scroll = ScrollView(uiContext).apply {
                    isFillViewport = true
                    addView(list)
                }
                body.addView(scroll, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                ))
                renderModules()
            }
        })
        panel.addView(label(
            RustClickGuiText.moduleName(uiContext, module.id, module.name), 18f, textPrimary, bold = true
        ).apply { setPadding(0, dp(12f), 0, 0) })
        panel.addView(label(
            RustClickGuiText.moduleDescription(uiContext, module.id, module.description), 11f, textSecondary
        ))

        if (module.id == "crosshair") {
            val shape = RustCore.moduleSetting("crosshair", "shape", "plus") as? String ?: "plus"
            val shapes = LinearLayout(uiContext).apply { orientation = LinearLayout.HORIZONTAL }
            panel.addView(label(uiContext.getString(R.string.rust_gui_setting_shape), 10f, textSecondary, true)
                .apply { setPadding(0, dp(16f), 0, dp(6f)) })
            listOf(
                "plus" to R.string.rust_gui_shape_plus,
                "cross" to R.string.rust_gui_shape_cross,
                "dot" to R.string.rust_gui_shape_dot,
                "circle" to R.string.rust_gui_shape_circle
            ).forEach { (id, title) ->
                shapes.addView(label(uiContext.getString(title), 11f,
                    if (shape == id) purpleLight else textSecondary, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(9f), dp(7f), dp(9f), dp(7f))
                    background = rounded(if (shape == id) selectedSurface else secondary, dp(18f),
                        if (shape == id) purple else border)
                    setOnClickListener { saveSetting(module.id, "shape", id); showOverlaySettings(module) }
                }, LinearLayout.LayoutParams(0, dp(34f), 1f).apply { marginEnd = dp(5f) })
            }
            panel.addView(shapes)
            addColorOptions(panel, module.id, 0xFFFFFFFF.toInt())
            addSettingSlider(panel, module.id, "size", R.string.rust_gui_setting_size, 8, 120, 32)
            addSettingSlider(panel, module.id, "thickness", R.string.rust_gui_setting_thickness, 1, 12, 3)
            addSettingSlider(panel, module.id, "gap", R.string.rust_gui_setting_gap, 0, 30, 6)
            val outline = RustCore.moduleSetting("crosshair", "outline", true) as? Boolean ?: true
            panel.addView(Switch(uiContext).apply {
                text = uiContext.getString(R.string.rust_gui_setting_outline)
                setTextColor(textPrimary)
                isChecked = outline
                thumbTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(purple, textSecondary)
                )
                setOnCheckedChangeListener { _, checked -> saveSetting(module.id, "outline", checked) }
            })
        } else {
            addColorOptions(panel, module.id, 0xFFB6A2E3.toInt())
            addSettingSlider(panel, module.id, "size", R.string.rust_gui_setting_size, 18, 64, 32)
            val mouseButtons = RustCore.moduleSetting("keystrokes", "mouse_buttons", true) as? Boolean ?: true
            panel.addView(Switch(uiContext).apply {
                text = uiContext.getString(R.string.rust_gui_setting_mouse_buttons)
                setTextColor(textPrimary)
                isChecked = mouseButtons
                thumbTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(purple, textSecondary)
                )
                setOnCheckedChangeListener { _, checked -> saveSetting(module.id, "mouse_buttons", checked) }
            })
            panel.addView(label(uiContext.getString(R.string.rust_gui_keystrokes_note), 10f, textSecondary)
                .apply { setPadding(0, dp(8f), 0, 0) })
        }

        body.removeAllViews()
        val scroll = ScrollView(uiContext).apply {
            isFillViewport = true
            addView(panel)
        }
        body.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }


    private fun restoreModuleList(body: FrameLayout) {
        body.removeAllViews()
        val list = listContainer ?: return
        (list.parent as? android.view.ViewGroup)?.removeView(list)
        val scroll = ScrollView(uiContext).apply {
            isFillViewport = true
            addView(list)
        }
        body.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        renderModules()
    }

    private fun armorBoolean(key: String, fallback: Boolean): Boolean =
        RustCore.moduleSetting("armor_hud", key, fallback) as? Boolean ?: fallback

    private fun armorInt(key: String, fallback: Int): Int =
        (RustCore.moduleSetting("armor_hud", key, fallback) as? Number)?.toInt() ?: fallback

    private fun currentArmorSettings(): RustCore.ArmorSettings = RustCore.ArmorSettings(
        layout = RustCore.moduleSetting("armor_hud", "layout", "vertical") as? String ?: "vertical",
        showNames = armorBoolean("show_names", true),
        showBar = armorBoolean("show_bar", true),
        showPercent = armorBoolean("show_percent", true),
        showPoints = armorBoolean("show_points", true),
        showEmpty = armorBoolean("show_empty", true),
        showBackground = armorBoolean("show_background", true),
        showBorder = armorBoolean("show_border", true),
        reverse = armorBoolean("reverse", false),
        preview = armorBoolean("preview", true),
        spacing = armorInt("spacing", 6),
        iconSize = armorInt("icon_size", 22),
        barHeight = armorInt("bar_height", 4),
        textScale = armorInt("text_scale", 100),
        opacity = armorInt("opacity", 85),
        accent = armorInt("accent", ArmorHudPreview.DEFAULT_ACCENT),
        low = armorInt("low", ArmorHudPreview.DEFAULT_LOW),
        mid = armorInt("mid", ArmorHudPreview.DEFAULT_MID),
        empty = armorInt("empty", ArmorHudPreview.DEFAULT_EMPTY)
    )

    private fun currentArmorState(): RustCore.ArmorState {
        val settings = currentArmorSettings()
        val state = RustCore.hudSnapshot().firstOrNull { it.id == "armor" }?.armor
        return if (state != null && state.hasData) state else ArmorHudPreview.state(settings)
    }

    private fun showArmorSettings(module: RustCore.ModuleDef) {
        val body = content ?: return
        body.removeAllViews()
        val settings = currentArmorSettings()

        val panel = LinearLayout(uiContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6f), 0, dp(8f))
        }
        panel.addView(label(uiContext.getString(R.string.rust_gui_back_modules), 12f, purpleLight, true)
            .apply { setOnClickListener { restoreModuleList(body) } })
        panel.addView(label(
            RustClickGuiText.moduleName(uiContext, module.id, module.name), 18f, textPrimary, true
        ).apply { setPadding(0, dp(12f), 0, 0) })
        panel.addView(label(
            RustClickGuiText.moduleDescription(uiContext, module.id, module.description), 11f, textSecondary
        ))

        panel.addView(label(
            uiContext.getString(R.string.rust_gui_armor_preview_title), 10f, textSecondary, true
        ).apply { setPadding(0, dp(14f), 0, dp(6f)) })
        val previewFrame = FrameLayout(uiContext).apply {
            background = rounded(Color.parseColor("#CC15141F"), dp(14f), Color.parseColor("#66302842"))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        }
        val previewView = ArmorHudView(uiContext)
        previewView.isClickable = false
        previewFrame.addView(previewView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        panel.addView(previewFrame, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(180f)
        ).apply { bottomMargin = dp(4f) })
        val refreshPreview = {
            previewView.update(currentArmorState(), 1f, "glass")
        }
        refreshPreview()

        panel.addView(label(uiContext.getString(R.string.rust_gui_armor_layout), 10f, textSecondary, true)
            .apply { setPadding(0, dp(14f), 0, dp(6f)) })
        val layouts = LinearLayout(uiContext).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "vertical" to R.string.rust_gui_armor_layout_vertical,
            "horizontal" to R.string.rust_gui_armor_layout_horizontal,
            "grid" to R.string.rust_gui_armor_layout_grid
        ).forEach { (id, title) ->
            val selected = id == settings.layout
            layouts.addView(label(uiContext.getString(title), 11f,
                if (selected) purpleLight else textSecondary, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10f), dp(7f), dp(10f), dp(7f))
                background = rounded(if (selected) selectedSurface else secondary, dp(18f),
                    if (selected) purple else border)
                setOnClickListener {
                    saveSetting(module.id, "layout", id)
                    refreshPreview()
                    showArmorSettings(module)
                }
            }, LinearLayout.LayoutParams(0, dp(34f), 1f).apply { marginEnd = dp(5f) })
        }
        panel.addView(layouts)

        addArmorSwitch(panel, module.id, "show_names", R.string.rust_gui_armor_show_names,
            settings.showNames, refreshPreview)
        addArmorSwitch(panel, module.id, "show_bar", R.string.rust_gui_armor_show_bar,
            settings.showBar, refreshPreview)
        addArmorSwitch(panel, module.id, "show_percent", R.string.rust_gui_armor_show_percent,
            settings.showPercent, refreshPreview)
        addArmorSwitch(panel, module.id, "show_points", R.string.rust_gui_armor_show_points,
            settings.showPoints, refreshPreview)
        addArmorSwitch(panel, module.id, "show_empty", R.string.rust_gui_armor_show_empty,
            settings.showEmpty, refreshPreview)
        addArmorSwitch(panel, module.id, "show_background", R.string.rust_gui_armor_show_background,
            settings.showBackground, refreshPreview)
        addArmorSwitch(panel, module.id, "show_border", R.string.rust_gui_armor_show_border,
            settings.showBorder, refreshPreview)
        addArmorSwitch(panel, module.id, "reverse", R.string.rust_gui_armor_reverse,
            settings.reverse, refreshPreview)
        addArmorSwitch(panel, module.id, "preview", R.string.rust_gui_armor_preview,
            settings.preview, refreshPreview)

        addSettingSlider(panel, module.id, "icon_size", R.string.rust_gui_armor_icon_size,
            14, 48, 22, refreshPreview)
        addSettingSlider(panel, module.id, "bar_height", R.string.rust_gui_armor_bar_height,
            2, 10, 4, refreshPreview)
        addSettingSlider(panel, module.id, "spacing", R.string.rust_gui_armor_spacing,
            0, 24, 6, refreshPreview)
        addSettingSlider(panel, module.id, "text_scale", R.string.rust_gui_armor_text_scale,
            70, 150, 100, refreshPreview)
        addSettingSlider(panel, module.id, "opacity", R.string.rust_gui_armor_opacity,
            30, 100, 85, refreshPreview)

        addArmorColorRow(panel, module.id, "accent", R.string.rust_gui_armor_color_accent,
            ArmorHudPreview.DEFAULT_ACCENT, refreshPreview)
        addArmorColorRow(panel, module.id, "low", R.string.rust_gui_armor_color_low,
            ArmorHudPreview.DEFAULT_LOW, refreshPreview)
        addArmorColorRow(panel, module.id, "mid", R.string.rust_gui_armor_color_mid,
            ArmorHudPreview.DEFAULT_MID, refreshPreview)
        addArmorColorRow(panel, module.id, "empty", R.string.rust_gui_armor_color_empty,
            ArmorHudPreview.DEFAULT_EMPTY, refreshPreview)

        val actions = LinearLayout(uiContext).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16f), 0, 0)
        }
        actions.addView(actionButton(uiContext.getString(R.string.rust_gui_armor_reset_position)) {
            val snapshot = RustCore.hudSnapshot().firstOrNull { it.id == "armor" }
            RustCore.setHudElement(
                "armor", 32, 224,
                ((snapshot?.scale ?: 1f) * 100).toInt(), snapshot?.style ?: "glass"
            )
            client.onHudConfigChanged()
        }, LinearLayout.LayoutParams(0, dp(38f), 1f).apply { marginEnd = dp(8f) })
        actions.addView(actionButton(uiContext.getString(R.string.rust_gui_armor_reset_settings)) {
            resetArmorSettings()
            showArmorSettings(module)
        }, LinearLayout.LayoutParams(0, dp(38f), 1f))
        panel.addView(actions)

        panel.addView(label(uiContext.getString(R.string.rust_gui_armor_live_note), 10f, textSecondary)
            .apply { setPadding(0, dp(14f), 0, 0) })

        val scroll = ScrollView(uiContext).apply {
            isFillViewport = true
            addView(panel)
        }
        body.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun resetArmorSettings() {
        val defaults = mapOf(
            "layout" to "vertical",
            "show_names" to true,
            "show_bar" to true,
            "show_percent" to true,
            "show_points" to true,
            "show_empty" to true,
            "show_background" to true,
            "show_border" to true,
            "reverse" to false,
            "preview" to true,
            "icon_size" to 22,
            "bar_height" to 4,
            "spacing" to 6,
            "text_scale" to 100,
            "opacity" to 85,
            "accent" to ArmorHudPreview.DEFAULT_ACCENT,
            "low" to ArmorHudPreview.DEFAULT_LOW,
            "mid" to ArmorHudPreview.DEFAULT_MID,
            "empty" to ArmorHudPreview.DEFAULT_EMPTY
        )
        defaults.forEach { (key, value) -> RustCore.setModuleSetting("armor_hud", key, value) }
        client.onModuleSettingChanged("armor_hud")
    }

    private fun addArmorSwitch(
        panel: LinearLayout,
        moduleId: String,
        key: String,
        title: Int,
        fallback: Boolean,
        refresh: () -> Unit
    ) {
        val current = RustCore.moduleSetting(moduleId, key, fallback) as? Boolean ?: fallback
        val row = LinearLayout(uiContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }
        row.addView(label(uiContext.getString(title), 12f, textPrimary), LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        row.addView(Switch(uiContext).apply {
            isChecked = current
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(purple, textSecondary)
            )
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.parseColor("#665C4C78"), secondary)
            )
            setOnCheckedChangeListener { _, checked ->
                saveSetting(moduleId, key, checked)
                refresh()
            }
        })
        panel.addView(row)
    }

    private fun addArmorColorRow(
        panel: LinearLayout,
        moduleId: String,
        key: String,
        title: Int,
        fallback: Int,
        refresh: () -> Unit
    ) {
        val palette = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFFB6A2E3.toInt(), 0xFF8B5CF6.toInt(), 0xFF50E3C2.toInt(),
            0xFF6EE7E0.toInt(), 0xFF7BC86C.toInt(), 0xFFFFD166.toInt(), 0xFFFFC857.toInt(),
            0xFFFF9F43.toInt(), 0xFFFF6B6B.toInt(), 0xFFFF5A5A.toInt(), 0xFF8A6A9E.toInt(),
            0xFFB5764A.toInt(), 0xFF3A3350.toInt()
        )
        val selected = (RustCore.moduleSetting(moduleId, key, fallback) as? Number)?.toInt() ?: fallback
        panel.addView(label(uiContext.getString(title), 10f, textSecondary, true)
            .apply { setPadding(0, dp(14f), 0, dp(6f)) })
        val row = LinearLayout(uiContext).apply { orientation = LinearLayout.HORIZONTAL }
        palette.forEach { color ->
            row.addView(TextView(uiContext).apply {
                text = if (selected == color) "✓" else ""
                gravity = Gravity.CENTER
                setTextColor(if (color == Color.WHITE || color == 0xFFFFD166.toInt() ||
                    color == 0xFFFFC857.toInt()) Color.BLACK else Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(
                        dp(if (selected == color) 2.5f else 1f),
                        if (selected == color) Color.WHITE else border
                    )
                }
                setOnClickListener {
                    saveSetting(moduleId, key, color)
                    refresh()
                    showArmorSettings(RustCore.modules().firstOrNull { it.id == moduleId }!!)
                }
            }, LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginEnd = dp(7f) })
        }
        val scroll = HorizontalScrollView(uiContext).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        panel.addView(scroll)
    }

    private fun addSettingSlider(
        panel: LinearLayout, moduleId: String, key: String, title: Int,
        minimum: Int, maximum: Int, fallback: Int, onChanged: () -> Unit = {}
    ) {
        val current = (RustCore.moduleSetting(moduleId, key, fallback) as? Number)?.toInt()
            ?.coerceIn(minimum, maximum) ?: fallback
        val caption = label(uiContext.getString(title, current), 10f, textSecondary, true)
        caption.setPadding(0, dp(12f), 0, 0)
        panel.addView(caption)
        panel.addView(SeekBar(uiContext).apply {
            this.max = maximum - minimum
            progress = current - minimum
            progressTintList = android.content.res.ColorStateList.valueOf(purple)
            thumbTintList = android.content.res.ColorStateList.valueOf(purpleLight)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    caption.text = uiContext.getString(title, value + minimum)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    saveSetting(moduleId, key, (bar?.progress ?: 0) + minimum)
                    onChanged()
                }
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40f)))
    }

    private fun addColorOptions(panel: LinearLayout, moduleId: String, fallback: Int) {
        val colors = listOf(
            0xFFFFFFFF.toInt(), 0xFFB6A2E3.toInt(), 0xFF50E3C2.toInt(),
            0xFFFF6B6B.toInt(), 0xFFFFD166.toInt()
        )
        val selected = (RustCore.moduleSetting(moduleId, "color", fallback) as? Number)?.toInt() ?: fallback
        panel.addView(label(uiContext.getString(R.string.rust_gui_setting_color), 10f, textSecondary, true)
            .apply { setPadding(0, dp(14f), 0, dp(6f)) })
        val row = LinearLayout(uiContext).apply { orientation = LinearLayout.HORIZONTAL }
        colors.forEach { color ->
            row.addView(TextView(uiContext).apply {
                text = if (selected == color) "✓" else ""
                gravity = Gravity.CENTER
                setTextColor(if (color == Color.WHITE || color == 0xFFFFD166.toInt()) Color.BLACK else Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(if (selected == color) 2f else 1f), if (selected == color) Color.WHITE else border)
                }
                setOnClickListener { saveSetting(moduleId, "color", color); showOverlaySettingsFor(moduleId) }
            }, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(9f) })
        }
        panel.addView(row)
    }

    private fun showOverlaySettingsFor(moduleId: String) {
        val module = RustCore.modules().firstOrNull { it.id == moduleId } ?: return
        showOverlaySettings(module)
    }

    private fun saveSetting(moduleId: String, key: String, value: Any) {
        RustCore.setModuleSetting(moduleId, key, value)
        client.onModuleSettingChanged(moduleId)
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
        return TextView(uiContext).apply {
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

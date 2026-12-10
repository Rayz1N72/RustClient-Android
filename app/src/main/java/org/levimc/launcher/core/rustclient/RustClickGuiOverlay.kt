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

    fun showWithModuleSettings(moduleId: String) {
        show()
        val module = RustCore.modules().firstOrNull { it.id == moduleId } ?: return
        showSettings(module)
    }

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

            if (module.hudElement != null || module.id == "crosshair" || module.id == "keystrokes" ||
                module.id == "armor_hud"
            ) {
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
        if (module.id == "armor_hud") {
            showArmorSettings(module)
            return
        }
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

    private fun addSettingSlider(
        panel: LinearLayout, moduleId: String, key: String, title: Int,
        minimum: Int, maximum: Int, fallback: Int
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
                }
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40f)))
    }

    private fun addColorOptions(
        panel: LinearLayout,
        moduleId: String,
        fallback: Int,
        key: String = "color",
        titleResource: Int = R.string.rust_gui_setting_color
    ) {
        val colors = listOf(
            0xFFFFFFFF.toInt(), 0xFFB6A2E3.toInt(), 0xFF50E3C2.toInt(),
            0xFFFF6B6B.toInt(), 0xFFFFD166.toInt()
        )
        val selected = (RustCore.moduleSetting(moduleId, key, fallback) as? Number)?.toInt() ?: fallback
        panel.addView(label(uiContext.getString(titleResource), 10f, textSecondary, true)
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
                setOnClickListener { saveSetting(moduleId, key, color); showOverlaySettingsFor(moduleId) }
            }, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(9f) })
        }
        panel.addView(row)
    }

    private fun addSettingChips(
        panel: LinearLayout,
        moduleId: String,
        key: String,
        titleResource: Int,
        options: List<Pair<String, Int>>,
        fallback: String
    ) {
        val selected = RustCore.moduleSetting(moduleId, key, fallback) as? String ?: fallback
        panel.addView(label(uiContext.getString(titleResource), 10f, textSecondary, true)
            .apply { setPadding(0, dp(14f), 0, dp(6f)) })
        val row = LinearLayout(uiContext).apply { orientation = LinearLayout.HORIZONTAL }
        options.forEach { (id, title) ->
            row.addView(label(uiContext.getString(title), 11f,
                if (selected == id) purpleLight else textSecondary, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6f), dp(7f), dp(6f), dp(7f))
                background = rounded(if (selected == id) selectedSurface else secondary, dp(18f),
                    if (selected == id) purple else border)
                setOnClickListener { saveSetting(moduleId, key, id); showOverlaySettingsFor(moduleId) }
            }, LinearLayout.LayoutParams(0, dp(34f), 1f).apply { marginEnd = dp(5f) })
        }
        panel.addView(row)
    }

    private fun addSettingSwitch(
        panel: LinearLayout,
        moduleId: String,
        key: String,
        titleResource: Int,
        fallback: Boolean
    ) {
        val checked = RustCore.moduleSetting(moduleId, key, fallback) as? Boolean ?: fallback
        panel.addView(Switch(uiContext).apply {
            text = uiContext.getString(titleResource)
            setTextColor(textPrimary)
            isChecked = checked
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(purple, textSecondary)
            )
            setOnCheckedChangeListener { _, value -> saveSetting(moduleId, key, value) }
        })
    }

    private fun showArmorSettings(module: RustCore.ModuleDef) {
        val body = content ?: return
        val panel = LinearLayout(uiContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8f), 0, dp(12f))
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

        addSettingChips(panel, module.id, "layout", R.string.rust_gui_armor_layout, listOf(
            "vertical" to R.string.rust_gui_armor_layout_vertical,
            "horizontal" to R.string.rust_gui_armor_layout_horizontal
        ), "vertical")
        addSettingChips(panel, module.id, "order", R.string.rust_gui_armor_order, listOf(
            "helmet_first" to R.string.rust_gui_armor_order_helmet_first,
            "boots_first" to R.string.rust_gui_armor_order_boots_first
        ), "helmet_first")
        addSettingSlider(panel, module.id, "scale", R.string.rust_gui_armor_scale, 60, 200, 100)
        addSettingSlider(panel, module.id, "icon_size", R.string.rust_gui_armor_icon_size, 16, 48, 26)
        addSettingChips(panel, module.id, "background", R.string.rust_gui_armor_background, listOf(
            "glass" to R.string.rust_gui_style_glass,
            "outline" to R.string.rust_gui_style_outline,
            "minimal" to R.string.rust_gui_style_minimal
        ), "glass")
        addColorOptions(panel, module.id, 0xFFF5F3FF.toInt())
        addSettingChips(panel, module.id, "durability_mode", R.string.rust_gui_armor_durability, listOf(
            "bar" to R.string.rust_gui_armor_dur_bar,
            "number" to R.string.rust_gui_armor_dur_number,
            "percent" to R.string.rust_gui_armor_dur_percent,
            "both" to R.string.rust_gui_armor_dur_both,
            "none" to R.string.rust_gui_armor_dur_none
        ), "both")
        addSettingSlider(panel, module.id, "bar_thickness", R.string.rust_gui_armor_bar_thickness, 2, 8, 4)
        addSettingChips(panel, module.id, "name_mode", R.string.rust_gui_armor_name_mode, listOf(
            "full" to R.string.rust_gui_armor_name_full,
            "short" to R.string.rust_gui_armor_name_short
        ), "full")
        addSettingSwitch(panel, module.id, "show_icons", R.string.rust_gui_armor_show_icons, true)
        addSettingSwitch(panel, module.id, "show_names", R.string.rust_gui_armor_show_names, true)
        addSettingSlider(panel, module.id, "warning_threshold", R.string.rust_gui_armor_warning_threshold, 5, 50, 20)
        addColorOptions(panel, module.id, 0xFFFF6B6B.toInt(), "warning_color", R.string.rust_gui_armor_warning_color)
        addSettingSwitch(panel, module.id, "warning_blink", R.string.rust_gui_armor_warning_blink, true)
        addSettingSwitch(panel, module.id, "hide_empty", R.string.rust_gui_armor_hide_empty, false)
        addSettingSwitch(panel, module.id, "show_armor_points", R.string.rust_gui_armor_show_points, true)
        addSettingSwitch(panel, module.id, "text_shadow", R.string.rust_gui_armor_text_shadow, true)
        addSettingSlider(panel, module.id, "opacity", R.string.rust_gui_armor_opacity, 20, 100, 85)
        panel.addView(label(uiContext.getString(R.string.rust_gui_armor_note), 10f, textSecondary)
            .apply { setPadding(0, dp(14f), 0, 0) })

        body.removeAllViews()
        val scroll = ScrollView(uiContext).apply {
            isFillViewport = true
            addView(panel)
        }
        body.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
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

package com.dathaze.pocketpad.ui

import android.app.Activity
import android.graphics.Color
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import com.dathaze.pocketpad.R

class SettingsSheet(private val activity: Activity) {

    /** What the sheet needs to know, and what it does when a row is tapped. */
    interface Host {
        /** The connected device's name, or null when nothing is connected right now. */
        fun connectedDeviceName(): String?
        fun controllerStyleLabel(): String
        fun keyboardModeLabel(): String
        fun hostTypeLabel(): String

        fun onAppearanceChanged()
        fun onPhotoDim(level: Int)

        fun usbStatus(): Int?
        fun onUsbMode()
        fun onUseBluetooth()
        fun onConnectToPaired()
        fun onMakeDiscoverable()
        fun onPairWithHost()
        fun onChooseHostType()
        fun canCancelConnection(): Boolean
        fun onDisconnect()
        fun onOpenTuning()
        fun onChooseStyle()
        fun onMoveButtons()
        fun onChooseVibration()
        fun onChooseKeyboardMode()
        fun onBackgroundPicture()
        fun onCheckForUpdates()
        fun onBluetoothSettings()
        fun onHelp()
    }

    private enum class Page(val title: Int, val icon: Int) {
        CONNECT(R.string.sheet_group_connection, R.drawable.ic_pp_bluetooth),
        GAMEPAD(R.string.sheet_group_controller, R.drawable.ic_pp_gamepad),
        STYLE(R.string.sheet_group_appearance, R.drawable.ic_pp_style),
        HELP(R.string.sheet_group_system, R.drawable.ic_pp_help)
    }

    private var page = Page.CONNECT
    private var dialog: PanelDialog? = null
    private lateinit var host: Host
    private lateinit var root: View
    private lateinit var panel: SettingsColumns.Panel
    private lateinit var palette: PadPalette
    private lateinit var scroll: ScrollView
    private lateinit var tabs: SectionTabs
    private lateinit var list: SettingsListView
    private fun dp(size: Int) = activity.px(size)

    fun show(host: Host, connection: Boolean = false) {
        dismiss()
        this.host = host
        if (connection) page = Page.CONNECT
        val sheet = PanelDialog(activity)
        sheet.setOnDismissListener { if (dialog === sheet) dialog = null }
        dialog = sheet
        build(sheet)
        sheet.show()
    }

    fun currentPage(): String? = page.name.takeIf { dialog?.isShowing == true }

    fun restore(host: Host, name: String) {
        page = Page.entries.firstOrNull { it.name == name } ?: Page.CONNECT
        show(host)
    }

    private fun pickLanguage() {
        val tags = arrayOf("", "zh-CN", "en")
        val locales = AppCompatDelegate.getApplicationLocales()
        val language = if (locales.isEmpty) null else locales[0]?.language
        val selected = when (language) {
            "zh" -> 1
            "en" -> 2
            else -> 0
        }
        val labels = arrayOf(activity.getString(R.string.language_system), "简体中文", "English")
        PadDialogs.builder(activity)
            .setTitle(R.string.language_title)
            .setSingleChoiceItems(labels, selected) { picker, index ->
                picker.dismiss()
                if (index != selected) AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags(tags[index]))
            }
            .setNegativeButton(R.string.edit_cancel, null)
            .show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    fun onConfigurationChanged() {
        val sheet = dialog?.takeIf { it.isShowing } ?: return
        build(sheet, scroll.scrollY)
    }

    private fun build(sheet: PanelDialog, offset: Int = 0) {
        val res = activity.resources
        val config = res.configuration
        panel = SettingsColumns.panel(config.screenWidthDp, config.screenHeightDp,
            res.getInteger(R.integer.settings_list_columns), config.fontScale)
        palette = PadTheme.current(activity)
        root = LayoutInflater.from(activity).inflate(R.layout.sheet_settings, FrameLayout(activity), false)
        root.background = activity.roundFill(palette.surface, 28)
        root.findViewById<ImageView>(R.id.sheetBrand).apply {
            background = activity.roundFill(palette.highest, 16)
            setColorFilter(palette.primary)
            if (panel.width < 440 || !panel.wide && config.fontScale > 1.2f) visibility = View.GONE
        }
        root.findViewById<TextView>(R.id.sheetTitle).apply {
            padType(if (panel.wide) 23 else 21, 700, palette.text)
        }
        val name = host.connectedDeviceName()
        root.findViewById<TextView>(R.id.sheetStatusText).apply {
            val ink = if (name == null) palette.muted else palette.success
            padType(15, 550, ink)
            text = when {
                name == null -> activity.getString(R.string.sheet_status_disconnected)
                panel.wide -> activity.getString(R.string.sheet_status_connected, name)
                else -> activity.getString(R.string.sheet_status_connected_short)
            }
            val dot = activity.roundFill(if (name == null) palette.outline else ink, 6)
            dot.setBounds(0, 0, dp(9), dp(9))
            setCompoundDrawablesRelative(dot, null, null, null)
            if (panel.width < 330 || !panel.wide && config.fontScale > 1.3f) visibility = View.GONE
        }
        root.findViewById<TextView>(R.id.sheetLanguage).apply {
            val full = panel.width >= 380 * config.fontScale.coerceAtLeast(1f)
            val globe = AppCompatResources.getDrawable(activity, R.drawable.ic_pp_language)?.mutate()
            globe?.setTint(palette.primary)
            globe?.setBounds(0, 0, dp(23), dp(23))
            setCompoundDrawablesRelative(globe, null, null, null)
            val edge = dp(if (full) 14 else 12)
            setPadding(edge, 0, edge, 0)
            if (full) setText(R.string.language_short)
            padType(16, 650, palette.primary)
            tapFill(palette.raised, palette.primary, 26)
            silentAction { pickLanguage() }
        }
        root.findViewById<TextView>(R.id.sheetDone).apply {
            padType(17, 650, palette.onPrimary)
            tapFill(palette.primary, palette.onPrimary, 26)
            silentAction { dismiss() }
        }
        val body = root.findViewById<LinearLayout>(R.id.sheetBody)
        val rail = body.findViewById<ScrollView>(R.id.sheetRail)
        tabs = rail.findViewById(R.id.sheetTabs)
        scroll = body.findViewById(R.id.sheetScroll)
        list = scroll.findViewById(R.id.sheetList)
        if (panel.wide) {
            rail.layoutParams = LayoutParams(dp(panel.rail), MATCH_PARENT).apply { marginEnd = dp(16) }
            scroll.layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
        } else {
            body.orientation = LinearLayout.VERTICAL
            tabs.orientation = LinearLayout.HORIZONTAL
            tabs.isBaselineAligned = false
            rail.layoutParams = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(10) }
            scroll.layoutParams = LayoutParams(MATCH_PARENT, 0, 1f)
        }
        val height = if (panel.wide || config.fontScale > 1.1f) panel.height else minOf(panel.height, 540)
        sheet.display(root, dp(panel.width), dp(height), palette.background)
        createTabs()
        render(offset)
    }

    private fun createTabs() {
        for (item in Page.entries) {
            val tab = TextView(activity).apply {
                setText(item.title)
                padType(if (panel.wide) 19 else 17, 640, palette.muted)
                gravity = Gravity.CENTER
                minHeight = dp(if (panel.wide) 60 else 48)
                tapFill(Color.TRANSPARENT, palette.text, 26)
                if (panel.wide && paint.measureText(text.toString()) + dp(60) < dp(panel.rail)) {
                    val glyph = AppCompatResources.getDrawable(activity, item.icon)?.mutate()
                    glyph?.setBounds(0, 0, dp(25), dp(25))
                    compoundDrawablePadding = dp(12)
                    setCompoundDrawablesRelative(glyph, null, null, null)
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    val space = (dp(panel.rail) - paint.measureText(text.toString()).toInt() - dp(48)) / 2
                    setPaddingRelative(minOf(dp(36), space), 0, dp(4), 0)
                }
                silentAction {
                    if (page != item) {
                        val forward = item.ordinal > page.ordinal
                        page = item
                        render(animate = true)
                        list.enterPage(forward)
                    } else scroll.smoothScrollTo(0, 0)
                }
            }
            tabs.addView(tab, if (panel.wide) LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (tabs.childCount > 0) topMargin = dp(4)
            } else LayoutParams(0, WRAP_CONTENT, 1f))
        }
    }

    private fun render(offset: Int = 0, animate: Boolean = false) {
        tabs.select(page.ordinal, animate)
        list.removeAllViews()
        buildRows()
        val target = scroll
        target.post { target.scrollTo(0, offset) }
    }

    private fun pairedRow(): LinearLayout? {
        if (!panel.wide || panel.content < 540 || activity.resources.configuration.fontScale > 1.1f) return null
        return LinearLayout(activity).also {
            it.isBaselineAligned = false
            list.addView(it, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
        }
    }

    private fun buildRows() {
        when (page) {
            Page.CONNECT -> {
                val usb = host.usbStatus()
                if (usb != null) {
                    row(R.drawable.ic_pp_usb, usb, subtitle = when (usb) {
                        R.string.usb_monitor -> R.string.usb_test_hint
                        R.string.usb_ready -> R.string.usb_active_hint
                        else -> R.string.usb_hint
                    }, featured = true, action = host::onUsbMode)
                    row(R.drawable.ic_pp_bluetooth, R.string.usb_back, last = true, action = host::onUseBluetooth)
                    return
                }
                row(R.drawable.ic_pp_discoverable, R.string.action_discoverable,
                    subtitle = R.string.sheet_sub_discoverable, featured = true, action = host::onMakeDiscoverable)
                val shortcuts = pairedRow()
                row(R.drawable.ic_pp_connect, R.string.action_connect_paired, pair = shortcuts,
                    action = host::onConnectToPaired)
                row(R.drawable.ic_pp_usb, R.string.usb_title, pair = shortcuts, action = host::onUsbMode)
                row(R.drawable.ic_pp_pair, R.string.action_pair_host, action = host::onPairWithHost)
                val connected = host.connectedDeviceName() != null
                val canStop = connected || host.canCancelConnection()
                row(R.drawable.ic_pp_bluetooth, R.string.action_host_type, value = host.hostTypeLabel(),
                    last = !canStop, action = host::onChooseHostType)
                if (canStop) row(R.drawable.ic_pp_disconnect,
                    if (connected) R.string.action_disconnect else R.string.tuning_cancel_connection,
                    danger = true, last = true, action = host::onDisconnect)
            }
            Page.GAMEPAD -> {
                row(R.drawable.ic_pp_tuning, R.string.action_tuning, subtitle = R.string.sheet_sub_tuning,
                    featured = true, action = host::onOpenTuning)
                row(R.drawable.ic_pp_gamepad, R.string.action_skin, value = host.controllerStyleLabel(),
                    action = host::onChooseStyle)
                row(R.drawable.ic_pp_move, R.string.action_edit_layout, action = host::onMoveButtons)
                val pair = pairedRow()
                row(R.drawable.ic_pp_vibration, R.string.action_haptics,
                    pair = pair, last = pair != null, action = host::onChooseVibration)
                row(R.drawable.ic_pp_tvkeys, R.string.sheet_keyboard_mode,
                    value = host.keyboardModeLabel(), pair = pair, last = true, action = host::onChooseKeyboardMode)
            }
            Page.STYLE -> {
                val panelView = root
                val sheet = dialog
                AppearancePanel(list, panel.content, preview = { active ->
                    if (root === panelView) sheet?.preview(active)
                }, refresh = {
                    host.onAppearanceChanged()
                    onConfigurationChanged()
                }, onDim = host::onPhotoDim).show(R.string.action_background) {
                    dismiss()
                    host.onBackgroundPicture()
                }
            }
            Page.HELP -> {
                row(R.drawable.ic_pp_help, R.string.action_help, subtitle = R.string.sheet_sub_help,
                    featured = true, action = host::onHelp)
                row(R.drawable.ic_pp_bluetooth, R.string.action_bt_settings,
                    subtitle = R.string.sheet_sub_bluetooth, action = host::onBluetoothSettings)
                row(R.drawable.ic_pp_about, R.string.action_check_updates, value = com.dathaze.pocketpad.BuildConfig.VERSION_NAME, last = true,
                    action = host::onCheckForUpdates)
            }
        }
    }

    private fun row(icon: Int, label: Int, subtitle: Int? = null, value: String? = null,
                    featured: Boolean = false, danger: Boolean = false, last: Boolean = false,
                    pair: LinearLayout? = null,
                    action: () -> Unit) {
        val view = LayoutInflater.from(activity).inflate(R.layout.row_settings, list, false) as SettingsRowView
        val first = list.childCount == 0
        val color = when {
            danger -> palette.danger
            featured -> palette.primary
            else -> palette.text
        }
        view.tapFill(if (featured) palette.highest else palette.raised, color,
            if (first) 24 else 7, if (last) 24 else 7)
        if (!first) (view.layoutParams as LayoutParams).topMargin = dp(3)
        view.findViewById<ImageView>(R.id.rowIcon).apply {
            setImageResource(icon)
            if (featured) background = activity.roundFill(palette.primary, 13)
            setColorFilter(if (featured) palette.onPrimary else if (danger) palette.danger else palette.primary)
        }
        val valueView = view.findViewById<TextView>(R.id.rowValue)
        if (pair != null) {
            view.setPaddingRelative(dp(11), dp(9), dp(11), dp(9))
            valueView.maxWidth = dp(85)
        }
        val rowWidth = if (pair == null) panel.content else (panel.content - 4) / 2
        val titleView = view.findViewById<TextView>(R.id.rowLabel)
        titleView.padType(18, if (featured) 700 else 580, color)
        valueView.padType(16, 550, palette.muted)
        val needed = titleView.paint.measureText(activity.getString(label))
        val valueWidth = if (value == null) 0f else valueView.paint.measureText(value)
        val padding = dp(if (pair != null) 94 else 134)
        val compact = needed + valueWidth + padding > dp(rowWidth) || valueWidth > valueView.maxWidth
        titleView.apply {
            setText(label)
            if (compact) maxLines = 3
        }
        val underneath = if (compact) value else null
        if (subtitle != null || underneath != null) {
            view.findViewById<TextView>(R.id.rowSubtitle).apply {
                text = underneath ?: activity.getString(requireNotNull(subtitle))
                padType(15, 500, palette.muted)
                maxLines = 3
                visibility = View.VISIBLE
            }
        }
        if (value != null && !compact) valueView.apply {
            text = value
            visibility = View.VISIBLE
        }
        view.findViewById<TextView>(R.id.rowChevron).apply {
            padType(26, 500, palette.muted)
            if (danger || pair != null && value != null) visibility = View.GONE
        }
        view.silentAction {
            dismiss()
            action()
        }
        if (pair == null) list.addView(view)
        else pair.addView(view, LayoutParams(0, WRAP_CONTENT, 1f).apply {
            if (pair.childCount > 0) marginStart = dp(4)
        })
    }
}

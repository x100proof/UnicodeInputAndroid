package xyz.usr0.unicodeinput

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

/** Setup and settings: turn the service on, choose sets and the replace method, try it out. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var log: TextView
    private lateinit var intro: TextView
    private lateinit var tryIt: EditText
    private lateinit var shizukuView: TextView
    private lateinit var grantButton: Button
    private lateinit var updateView: TextView
    private val updateBg = Executors.newSingleThreadExecutor()
    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == Updater.SHIZUKU_PERMISSION_REQ) runOnUiThread { refreshShizuku() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diag.init(this)
        if (SymbolStore.table.size == 0) SymbolStore.reload(this)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(20)
            setPadding(pad, dp(8), pad, pad)
        }

        // The action bar already shows the app's name.
        intro = text("", 15f)
        column.addView(intro)

        status = text("", 15f, bold = true).also { it.setPadding(0, dp(16), 0, dp(8)) }
        column.addView(status)
        column.addView(button("Open accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        column.addView(text("If Android says the setting is restricted, open App info, " +
            "tap ⋮ and choose Allow restricted settings, then try again.", 13f))
        column.addView(button("Open app info") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })

        column.addView(heading("Try it"))
        tryIt = EditText(this).apply {
            id = R.id.try_it  // a fixed id, so the text survives the screen being rebuilt
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
        }
        column.addView(tryIt)

        column.addView(heading("Start key"))
        column.addView(radios(Leader.entries.map { it.name to it.label }, SymbolStore.leader(this).name) {
            SymbolStore.setLeader(this, Leader.valueOf(it))
            showLeader()
        })
        column.addView(text("The key you type before a command's name. Backslash matches " +
            "the Mac, but on Gboard it's on the second symbols page; two commas are on the " +
            "letter keys.", 13f))
        showLeader()

        val catalog = SymbolStore.catalog(this)
        val choices = SymbolStore.choices(this)
        for (c in catalog.classes) {
            column.addView(heading(c.name))
            val chosen = choices[c.id].takeIf { id -> id == Catalog.NONE || c.sets.any { it.id == id } } ?: c.default
            val options = c.sets.map { it.id to it.name } + (Catalog.NONE to "None")
            column.addView(radios(options, chosen) { SymbolStore.setChoice(this, c.id, it) })
        }

        column.addView(heading("Suggestions"))
        column.addView(Switch(this).apply {
            text = "Show matching commands while typing"
            isChecked = SymbolStore.suggestions(this@MainActivity)
            setOnCheckedChangeListener { _, on -> SymbolStore.setSuggestions(this@MainActivity, on) }
        })

        column.addView(heading("How to replace"))
        column.addView(radios(ReplaceMethod.entries.map { it.name to it.label }, SymbolStore.method(this).name) {
            SymbolStore.setMethod(this, ReplaceMethod.valueOf(it))
        })
        column.addView(text("Rewrite works in most apps. Paste may work where rewriting " +
            "doesn't, but it leaves the symbol on the clipboard.", 13f))

        // Updates only exist in builds that were given an update manifest URL.
        shizukuView = text("", 14f)
        grantButton = button("Allow updates in Shizuku") {
            runCatching { Shizuku.requestPermission(Updater.SHIZUKU_PERMISSION_REQ) }
                .onFailure { shizukuView.text = "Shizuku isn't reachable. Start it on the phone first." }
        }
        updateView = text("", 14f)
        if (Updater.enabled) {
            column.addView(heading("Updates"))
            column.addView(shizukuView)
            column.addView(grantButton)
            column.addView(button("Check for updates") { checkForUpdates(interactive = true) })
            column.addView(updateView)
        }

        column.addView(heading("Recent activity"))
        log = text("", 12f).apply { typeface = Typeface.MONOSPACE }
        column.addView(log)
        column.addView(text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_SHA})", 12f)
            .also { it.setPadding(0, dp(16), 0, 0) })

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })

        runCatching { Shizuku.addRequestPermissionResultListener(shizukuListener) }
        // Check once per launch, quietly: no browser if Shizuku can't install it.
        if (savedInstanceState == null && Updater.enabled) checkForUpdates(interactive = false)
    }

    override fun onDestroy() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuListener) }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        // The service logs when it connects or reloads, so this keeps the status current too.
        Diag.listener = { refresh() }
        refresh()
    }

    private fun refresh() {
        status.text = if (serviceEnabled()) "✓ On: ${SymbolStore.table.size} commands"
        else "✗ Off: turn on Unicode Input in accessibility settings"
        refreshShizuku()
        showLog()
    }

    override fun onPause() {
        super.onPause()
        Diag.listener = null
    }

    /** The intro and the test box's hint use the chosen start key. */
    private fun showLeader() {
        val k = SymbolStore.leader(this).chars
        intro.text = "Type ${k}to then Space in any app to get →. " +
            "Your normal keyboard stays in use; this works on the text it types."
        tryIt.hint = "${k}all x, ${k}ex y, x ${k}to y  ${k}:tada:"
    }

    private fun refreshShizuku() {
        val state = Updater.shizukuState()
        shizukuView.text = when (state) {
            ShizukuState.READY -> "✓ Shizuku: updates install without asking."
            ShizukuState.NO_PERMISSION -> "Shizuku is running, but Unicode Input isn't allowed to use it yet."
            ShizukuState.NOT_RUNNING -> "Shizuku isn't running. Start it to install updates without asking; " +
                "otherwise updates open in the browser."
        }
        grantButton.visibility = if (state == ShizukuState.NO_PERMISSION) View.VISIBLE else View.GONE
    }

    private fun checkForUpdates(interactive: Boolean) {
        updateBg.execute {
            Updater(this) { msg -> runOnUiThread { updateView.text = msg } }.checkAndUpdate(interactive)
        }
    }

    private fun showLog() {
        log.text = Diag.recent().joinToString("\n").ifEmpty { "Nothing yet." }
    }

    private fun serviceEnabled(): Boolean =
        getSystemService(AccessibilityManager::class.java)
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { it.resolveInfo.serviceInfo.packageName == packageName } == true

    // --- tiny view helpers -------------------------------------------------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, sp: Float, bold: Boolean = false) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun heading(s: String) = text(s, 18f, bold = true).apply { setPadding(0, dp(20), 0, dp(4)) }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun radios(options: List<Pair<String, String>>, checked: String, onPick: (String) -> Unit): View {
        val group = RadioGroup(this)
        for ((id, label) in options) {
            val rb = RadioButton(this).apply {
                text = label
                this.id = View.generateViewId()
                tag = id
            }
            group.addView(rb)
            if (id == checked) rb.isChecked = true
        }
        group.setOnCheckedChangeListener { g, checkedId -> onPick(g.findViewById<View>(checkedId).tag as String) }
        return group
    }
}

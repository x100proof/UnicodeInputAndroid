package xyz.usr0.unicodeinput

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The suggestion list, the Android version of the macOS `CandidatePanel`: every command
 * that starts with what has been typed, shortest first, with the row Space would insert
 * highlighted. Tapping a row inserts that symbol.
 *
 * It is an accessibility overlay window that never takes focus, so the keyboard stays up
 * and the field keeps the cursor. It sits just above the line being typed on, or below
 * it when there is no room above, and never over the keyboard: see [place].
 */
class SuggestionPanel(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private var root: LinearLayout? = null

    val isShowing: Boolean get() = root != null

    /**
     * Shows [candidates] for the command [typed], anchored to [anchor] (the screen
     * rectangle of the command's first character, or of the field if the app doesn't say
     * where its characters are). Commands are shown starting with [leader], the key that
     * starts them. [onPick] is called with the tapped candidate. [keyboardTop]: the top of
     * the keyboard on screen, if one is up.
     */
    fun show(
        leader: String,
        typed: String,
        candidates: List<Candidate>,
        anchor: Rect,
        keyboardTop: Int?,
        onPick: (Candidate) -> Unit,
    ) {
        val colors = Colors(service.resources.configuration)
        val screen = service.resources.displayMetrics
        val maxWidth = (screen.widthPixels * 0.9f).toInt()
        fun measured(rows: Int) = build(leader, typed, candidates, colors, rows, onPick).apply {
            measure(
                View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(screen.heightPixels, View.MeasureSpec.AT_MOST),
            )
        }
        val gap = dp(6)
        val top = statusBarHeight()
        val bottom = (keyboardTop ?: screen.heightPixels).coerceAtMost(screen.heightPixels) - gap
        var view = measured(VISIBLE_ROWS)
        val minRoom = dp(ROW_DP) * 2
        var (y, room) = place(anchor.top, anchor.bottom, view.measuredHeight, top, bottom, gap, minRoom)
        if (room < view.measuredHeight) {
            // No room for the whole list on either side: show fewer rows (it scrolls).
            val over = view.measuredHeight - room
            val rows = (VISIBLE_ROWS - (over + dp(ROW_DP) - 1) / dp(ROW_DP)).coerceAtLeast(1)
            view = measured(rows)
            y = place(anchor.top, anchor.bottom, view.measuredHeight, top, bottom, gap, minRoom).first
        }
        val w = view.measuredWidth
        val x = anchor.left.coerceIn(dp(4), (screen.widthPixels - w - dp(4)).coerceAtLeast(dp(4)))

        val params = WindowManager.LayoutParams(
            WRAP_CONTENT, WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
        hide()
        runCatching { wm.addView(view, params) }
            .onSuccess { root = view }
            .onFailure { Diag.log("panel_error", "what" to it.toString()) }
    }

    fun hide() {
        val view = root ?: return
        root = null
        runCatching { wm.removeView(view) }
    }

    private fun build(
        leader: String,
        typed: String,
        candidates: List<Candidate>,
        c: Colors,
        visibleRows: Int,
        onPick: (Candidate) -> Unit,
    ): LinearLayout {
        val panel = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(c.background)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), c.border)
            }
            elevation = dp(6).toFloat()
            val pad = dp(4)
            setPadding(pad, pad, pad, pad)
            minimumWidth = dp(200)
        }

        val exact = candidates.firstOrNull()?.command == typed
        if (candidates.isNotEmpty()) {
            val list = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
            candidates.take(MAX_ROWS).forEachIndexed { i, cand ->
                list.addView(row(leader, cand, highlighted = exact && i == 0, c) { onPick(cand) })
            }
            val rowsShown = minOf(candidates.size, MAX_ROWS)
            val visible = minOf(rowsShown, visibleRows)
            panel.addView(ScrollView(service).apply {
                isVerticalScrollBarEnabled = rowsShown > visible
                addView(list)
            }, LinearLayout.LayoutParams(MATCH_PARENT, visible * dp(ROW_DP)))
        }

        val footer = when {
            candidates.isEmpty() -> "No command starts with $leader$typed"
            exact -> "Space inserts ${candidates[0].symbol}  ·  ${count(candidates.size)}"
            else -> "Not a command yet: tap one  ·  ${count(candidates.size)}"
        }
        panel.addView(TextView(service).apply {
            text = footer
            setTextColor(c.secondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), dp(4), dp(8), dp(2))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        return panel
    }

    private fun row(leader: String, cand: Candidate, highlighted: Boolean, c: Colors, onTap: () -> Unit) =
        LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ROW_DP)
            setPadding(dp(6), 0, dp(10), 0)
            if (highlighted) background = GradientDrawable().apply {
                setColor(c.highlight)
                cornerRadius = dp(6).toFloat()
            }
            addView(TextView(service).apply {
                text = cand.symbol
                setTextColor(c.primary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                gravity = Gravity.CENTER
                minWidth = dp(44)
                maxLines = 1
            })
            addView(TextView(service).apply {
                text = leader + cand.command
                setTextColor(c.primary)
                typeface = Typeface.MONOSPACE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setPadding(dp(8), 0, 0, 0)
                maxLines = 1
            })
            setOnClickListener { onTap() }
        }

    private fun count(n: Int) = if (n == 1) "1 match" else "$n matches"

    private fun statusBarHeight(): Int {
        val id = service.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) service.resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun dp(v: Int) = (v * density).toInt()

    private class Colors(config: Configuration) {
        private val dark = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val background = if (dark) Color.rgb(0x2A, 0x2B, 0x31) else Color.WHITE
        val border = if (dark) Color.rgb(0x44, 0x46, 0x50) else Color.rgb(0xD6, 0xD8, 0xE0)
        val primary = if (dark) Color.rgb(0xEC, 0xEC, 0xF1) else Color.rgb(0x1C, 0x1C, 0x22)
        val secondary = if (dark) Color.rgb(0xA0, 0xA3, 0xAD) else Color.rgb(0x6A, 0x6D, 0x78)
        val highlight = if (dark) Color.argb(0x66, 0x5B, 0x6C, 0xFF) else Color.argb(0x33, 0x3D, 0x5A, 0xFE)
    }

    companion object {
        /** Rows built at most; past this the footer's count says there are more. */
        const val MAX_ROWS = 50

        /**
         * Where the list of [height] goes between [top] and [bottom] (the status bar and
         * the keyboard): above the anchor if it fits, else below, else on the roomier side.
         * Less room than [minRoom] on both sides means the anchor fills the space.
         * Returns its y and the height there is room for. An anchor that's under the
         * keyboard (the whole field, when the app doesn't say where characters are)
         * counts as sitting on the keyboard's edge.
         */
        fun place(
            anchorTop: Int,
            anchorBottom: Int,
            height: Int,
            top: Int,
            bottom: Int,
            gap: Int,
            minRoom: Int = 0,
        ): Pair<Int, Int> {
            val aTop = anchorTop.coerceIn(top, bottom)
            val aBottom = anchorBottom.coerceIn(aTop, bottom)
            val above = (aTop - gap - top).coerceAtLeast(0)
            val below = (bottom - aBottom - gap).coerceAtLeast(0)
            return when {
                height <= above -> Pair(aTop - gap - height, height)
                height <= below -> Pair(aBottom + gap, height)
                // The anchor fills the space (a tall field): over the field, just above
                // the keyboard, since covering some of the field can't be helped.
                above < minRoom && below < minRoom -> {
                    val h = minOf(height, bottom - top)
                    Pair(bottom - h, h)
                }
                above >= below -> Pair(top, above)
                else -> Pair(aBottom + gap, below)
            }
        }
        /** Rows visible before the list scrolls (the macOS panel shows 8). */
        const val VISIBLE_ROWS = 5
        const val ROW_DP = 44
    }
}

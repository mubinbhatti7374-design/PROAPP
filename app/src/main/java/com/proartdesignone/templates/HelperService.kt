package com.proartdesignone.templates

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Watches Facebook and Messenger. When a message box or comment box is focused it shows a small ✨ button.
 * Tapping it opens a panel with suggestions and your templates; picking one types it into the box.
 */
class HelperService : AccessibilityService() {

    companion object {
        val FB_PKGS = setOf("com.facebook.katana", "com.facebook.orca", "com.facebook.lite", "com.facebook.mlite")
        val MSG_PKGS = setOf("com.facebook.orca", "com.facebook.mlite")
        @Volatile var manualName: String = ""
        @Volatile var manualAt: Long = 0L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var fab: TextView? = null
    private var panel: LinearLayout? = null
    private var mode = "message"            // "message" (chat) or "comment"
    private val editRect = Rect()           // where the focused box was when the panel opened
    private var data: Data? = null
    private var strip: LinearLayout? = null   // /shortcut suggestions above the box
    private var picBar: LinearLayout? = null  // shown when a picture could not be attached automatically

    private var catFilter = "*"
    private var panelName = ""
    private var reactOn = false
    private var reaction: String? = null

    private val INK = Color.parseColor("#15171c")
    private val GOLD = Color.parseColor("#e0a526")
    private val GREY = Color.parseColor("#667085")
    private val checkRunnable = Runnable { check() }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /* ---------------- events ---------------- */
    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName?.toString() == packageName) return
        handler.removeCallbacks(checkRunnable)
        handler.postDelayed(checkRunnable, 250)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        hideAll()
        super.onDestroy()
    }

    private fun check() {
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()
        if (root == null || pkg == null) return   // keyboard or screen is changing; keep what we have
        if (!FB_PKGS.contains(pkg)) {
            hideAll()
            return
        }
        val edit = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (edit == null || !edit.isEditable) {
            if (panel == null) hideFab()
            hideStrip()
            return
        }
        mode = if (MSG_PKGS.contains(pkg)) "message" else {
            val label = "${edit.hintText ?: ""} ${edit.contentDescription ?: ""} ${edit.text ?: ""}"
            if (Regex("comment|reply", RegexOption.IGNORE_CASE).containsMatchIn(label)) "comment" else "message"
        }
        val r = Rect()
        edit.getBoundsInScreen(r)
        if (panel == null) editRect.set(r)
        showFab(r)
        // Typing "/" and a shortcut (for example /bday) shows matching templates above the box.
        val typed = if (edit.isShowingHintText) "" else (edit.text?.toString() ?: "").trim()
        if (panel == null && Regex("^/[A-Za-z0-9_-]*\$").matches(typed)) updateStrip(r, typed.substring(1)) else hideStrip()
    }

    /* ---------------- floating button ---------------- */
    private fun overlayParams(w: Int, h: Int): WindowManager.LayoutParams {
        val lp = WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        return lp
    }

    private fun showFab(r: Rect) {
        val size = dp(46)
        val lp = overlayParams(size, size)
        lp.x = (r.right - size - dp(6)).coerceAtLeast(0)
        lp.y = (r.top - size - dp(6)).coerceAtLeast(dp(30))
        val f = fab
        if (f == null) {
            val t = TextView(this)
            t.text = "✨"
            t.textSize = 20f
            t.gravity = Gravity.CENTER
            t.setTextColor(GOLD)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            g.setColor(INK)
            g.setStroke(dp(2), GOLD)
            t.background = g
            t.setOnClickListener { openPanel() }
            try {
                wm.addView(t, lp)
                fab = t
            } catch (e: Exception) {
                // overlay not allowed right now
            }
        } else {
            try {
                wm.updateViewLayout(f, lp)
            } catch (e: Exception) {
                fab = null
            }
        }
    }

    private fun hideFab() {
        fab?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        fab = null
    }

    private fun hidePanel() {
        panel?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        panel = null
    }

    private fun hideAll() {
        hidePanel()
        hideFab()
        hideStrip()
        hidePicBar()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /* ---------------- reading the screen ---------------- */
    private val BAD = Regex("^(chats?|messenger|messages?|notifications?|search|new message|facebook|inbox|stories|active now|online|call|video call|audio call|voice call|info|information|conversation information|back|navigate up|more options|menu|close|options|you|me)$", RegexOption.IGNORE_CASE)
    private val NOISE = Regex("^(\\d{1,2}[/.]\\d{1,2}[/.]\\d{2,4},?\\s*\\d{1,2}:\\d{2}(\\s?[AP]M)?|\\d{1,2}:\\d{2}(\\s?[AP]M)?|today|yesterday|seen|sent|delivered|typing…?|active now|send|like|reply|comment|share|more|see more|see translation)$", RegexOption.IGNORE_CASE)

    private fun walk(n: AccessibilityNodeInfo?, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Unit) {
        if (n == null || depth > 40) return
        visit(n)
        for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1, visit)
    }

    private fun detectName(root: AccessibilityNodeInfo, s: Settings): String {
        val h = resources.displayMetrics.heightPixels
        val own = s.myName.lowercase().replace(Regex("[^a-z0-9]"), "")
        var bestTop = Int.MAX_VALUE
        var best = ""
        walk(root) { n ->
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.top >= 0 && r.top < h * 0.22 && !n.isEditable) {
                // Buttons (back, call, info) carry their label in contentDescription; the name is plain text.
                val raw = (n.text ?: (if (n.isClickable) null else n.contentDescription))?.toString()?.trim() ?: ""
                val t = Smart.cleanName(raw)
                val key = t.lowercase().replace(Regex("[^a-z0-9]"), "")
                if (t.length in 2..40 && !BAD.matches(t) && key != own && !t.contains("\n")) {
                    val heading = android.os.Build.VERSION.SDK_INT >= 28 && n.isHeading
                    val score = if (heading) r.top - 10000 else r.top
                    if (score < bestTop) { bestTop = score; best = t }
                }
            }
        }
        return best
    }

    /** The visible chat, oldest first. Bubbles on the right are mine, on the left are theirs. */
    private fun readChat(root: AccessibilityNodeInfo): List<Smart.Msg> {
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels
        val found = ArrayList<Triple<Int, Boolean, String>>()
        walk(root) { n ->
            val t = n.text?.toString()?.trim() ?: ""
            if (t.isNotEmpty() && t.length <= 600 && !n.isEditable && !NOISE.matches(t)) {
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.width() > 0 && r.top > h * 0.12 && r.bottom <= editRect.top + dp(8)) {
                    found.add(Triple(r.top, (w - r.right) < r.left, t))
                }
            }
        }
        found.sortBy { it.first }
        val out = ArrayList<Smart.Msg>()
        for (f in found) {
            val last = out.lastOrNull()
            if (last != null && last.text == f.third && last.fromMe == f.second) continue
            out.add(Smart.Msg(f.second, f.third))
        }
        return out.takeLast(20)
    }

    private class Screen(val caption: String, val alts: List<String>, val others: List<String>)

    /** For comments: the post text, Facebook's photo descriptions and the other comments on screen. */
    private fun readScreen(root: AccessibilityNodeInfo): Screen {
        val texts = ArrayList<String>()
        val alts = ArrayList<String>()
        val altRe = Regex("^may be (an? )?(image|photo|picture)( of)?\\s*", RegexOption.IGNORE_CASE)
        walk(root) { n ->
            if (!n.isEditable) {
                val t = n.text?.toString()?.trim() ?: ""
                if (t.length >= 4 && t.length <= 2000 && !NOISE.matches(t) && !texts.contains(t)) texts.add(t)
                val cd = n.contentDescription?.toString()?.trim() ?: ""
                if (altRe.containsMatchIn(cd)) alts.add(cd.replace(altRe, ""))
            }
        }
        var caption = ""
        for (t in texts) if (t.length >= 40 && t.length > caption.length) caption = t
        val others = texts.filter { it != caption && it.length <= 250 }.take(10)
        return Screen(caption, alts.take(6), others)
    }

    /* ---------------- panel ---------------- */
    private fun currentName(detected: String): String =
        if (manualName.isNotEmpty() && System.currentTimeMillis() - manualAt < 30 * 60 * 1000L) manualName else detected

    private fun label(s: String, sp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        return t
    }

    private fun rounded(fill: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) g.setStroke(dp(1), stroke)
        return g
    }

    private fun smallBtn(text: String, primary: Boolean, onClick: () -> Unit): TextView {
        val t = label(text, 13f, INK, primary)
        t.setPadding(dp(12), dp(8), dp(12), dp(8))
        t.background = if (primary) rounded(GOLD, 8) else rounded(Color.WHITE, 8, Color.parseColor("#c9d0d9"))
        t.setOnClickListener { onClick() }
        return t
    }

    private fun openPanel() {
        hidePanel()
        hideStrip()
        hidePicBar()
        val root = rootInActiveWindow ?: return
        val d = Store.load(this)
        data = d
        val detected = if (mode == "message") detectName(root, d.settings) else ""
        panelName = currentName(detected)
        catFilter = "*"
        reactOn = mode == "comment" && d.settings.reactToo
        reaction = null
        buildPanel(root, d)
    }

    private fun buildPanel(root: AccessibilityNodeInfo, d: Data) {
        val s = d.settings
        val screenH = resources.displayMetrics.heightPixels
        val screenW = resources.displayMetrics.widthPixels

        // suggestions from the free built-in engine
        var suggestions: List<String> = emptyList()
        var note = ""
        if (s.autoSuggest) {
            if (mode == "message") {
                val msgs = readChat(root)
                if (msgs.isEmpty()) note = "Could not read the messages here, so these are general."
                suggestions = Smart.replies(panelName, msgs, d.templates, s).items
            } else {
                val sc = readScreen(root)
                val r = Smart.comments(panelName, sc.caption, sc.alts, sc.others, d.templates, s)
                suggestions = r.items
                reaction = r.reaction
            }
        }

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.background = rounded(Color.WHITE, 16, Color.parseColor("#c9d0d9"))
        box.setPadding(dp(12), dp(10), dp(12), dp(10))

        // header: title, name chip, close
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val title = label(if (mode == "message") "Message templates" else "Comment helper", 15f, INK, true)
        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val nameChip = smallBtn("Name: ${if (panelName.isEmpty()) "none" else panelName} ✎", false) {
            hidePanel()
            val i = Intent(this, NameActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        }
        nameChip.maxLines = 1
        nameChip.ellipsize = TextUtils.TruncateAt.END
        head.addView(nameChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val close = smallBtn("✕", false) { hidePanel() }
        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        clp.leftMargin = dp(6)
        head.addView(close, clp)
        box.addView(head)

        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(this)
        scroll.addView(content)
        box.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        if (mode == "comment") {
            val toggle = label("", 13f, INK)
            toggle.setPadding(0, dp(8), 0, dp(4))
            fun paint() { toggle.text = (if (reactOn) "☑" else "☐") + " React too" + (if (reaction != null && reactOn) " (${reaction})" else "") + "  (experimental)" }
            paint()
            toggle.setOnClickListener { reactOn = !reactOn; paint() }
            content.addView(toggle)
        }

        content.addView(label("✨ Suggestions", 13f, GREY, true).also { it.setPadding(0, dp(8), 0, dp(4)) })
        if (note.isNotEmpty()) content.addView(label(note, 12f, GREY))
        if (suggestions.isEmpty()) content.addView(label(if (s.autoSuggest) "No suggestion this time." else "Suggestions are turned off in Settings.", 13f, GREY))
        suggestions.forEach { content.addView(itemRow(null, it) { send -> use(it, send) }) }

        // templates
        content.addView(label("Your templates", 13f, GREY, true).also { it.setPadding(0, dp(12), 0, dp(4)) })
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(chips)
        content.addView(hs)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        content.addView(list)

        fun drawList() {
            chips.removeAllViews()
            fun chip(key: String, text: String) {
                val on = catFilter == key
                val t = label(text, 12f, if (on) Color.WHITE else INK)
                t.setPadding(dp(10), dp(5), dp(10), dp(5))
                t.background = rounded(if (on) INK else Color.WHITE, 14, Color.parseColor("#c9d0d9"))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, dp(2), dp(6), dp(6))
                t.layoutParams = lp
                t.setOnClickListener { catFilter = key; drawList() }
                chips.addView(t)
            }
            chip("*", "All")
            chip("★", "★")
            d.categories.forEach { chip(it.name, it.name) }

            list.removeAllViews()
            val kind = mode
            val items = d.templates.filter { (it.use == "both" || it.use == kind) && (catFilter == "*" || (if (catFilter == "★") it.favorite else it.category == catFilter)) }
                .sortedWith(compareByDescending<Template> { it.favorite }.thenByDescending { it.uses }.thenBy { it.title.lowercase() })
            if (items.isEmpty()) list.addView(label("No templates here. Add some in the ProArt Templates app.", 13f, GREY))
            items.forEach { t ->
                val filled = Smart.fillTemplate(t.body, panelName, s)
                list.addView(itemRow(titleOf(t), if (filled.isEmpty()) "(picture only)" else filled) { send -> use(filled, send, t.images); bump(t.id) })
            }
        }
        drawList()

        val lp = overlayParams((screenW * 0.94f).toInt(), (screenH * 0.58f).toInt())
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.y = (screenH * 0.07f).toInt()
        try {
            wm.addView(box, lp)
            panel = box
        } catch (e: Exception) {
            toast("Could not open the panel.")
        }
    }

    private fun itemRow(title: String?, body: String, onUse: (Boolean) -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(6), 0, dp(6))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        if (title != null) col.addView(label(title, 14f, INK, true))
        val b = label(body, 13f, if (title == null) INK else GREY)
        b.maxLines = 4
        b.ellipsize = TextUtils.TruncateAt.END
        col.addView(b)
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val send = smallBtn(if (mode == "comment") "Post" else "Send", false) { onUse(true) }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = dp(8)
        row.addView(send, lp)
        row.setOnClickListener { onUse(false) }
        row.background = rounded(Color.parseColor("#f6f7f9"), 8)
        val rlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        rlp.bottomMargin = dp(6)
        row.layoutParams = rlp
        row.setPadding(dp(10), dp(8), dp(10), dp(8))
        return row
    }

    private fun bump(id: String) {
        val d = data ?: return
        d.templates.firstOrNull { it.id == id }?.let { it.uses++ }
        Store.save(this, d)
    }

    /* ---------------- doing the work ---------------- */
    private fun use(text: String, send: Boolean, pics: List<Pic> = emptyList(), replace: Boolean = false) {
        val wantReact = reactOn && mode == "comment"
        val kind = reaction ?: "like"
        val autoSend = data?.settings?.autoSend ?: false
        val sendNow = send || autoSend
        hidePanel()
        hideStrip()
        hidePicBar()
        handler.postDelayed({
            if (text.isNotEmpty() && !insertText(text, replace)) {
                toast("Could not type into the box. Tap the box and try again.")
                return@postDelayed
            }
            var wait = 300L
            if (wantReact) {
                handler.postDelayed({ react(kind) }, wait)
                wait += 900L
            }
            if (pics.isEmpty()) {
                if (sendNow) handler.postDelayed({ clickSend() }, wait + 300L)
            } else {
                handler.postDelayed({
                    attachPictures(pics, 0) { ok ->
                        if (ok) {
                            if (sendNow) handler.postDelayed({ clickSend() }, 1800L)
                            else toast("Picture added. Check it, then tap Send.")
                        } else {
                            toast("Could not attach the picture automatically. Use Share.")
                            showPicBar(pics, text)
                        }
                    }
                }, wait)
            }
        }, 200L)
    }

    private fun insertText(text: String, replace: Boolean = false): Boolean {
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val existing = if (node.isShowingHintText) "" else (node.text?.toString() ?: "")
        val full = if (replace || existing.isEmpty()) text else existing + "\n" + text
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, full)
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return true
        // Fallback: paste from the clipboard.
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("template", text))
        return node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun clickNode(n: AccessibilityNodeInfo?): Boolean {
        var t = n
        var hops = 0
        while (t != null && !t.isClickable && hops < 5) { t = t.parent; hops++ }
        return t?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun clickSend() {
        val root = rootInActiveWindow ?: return
        val sendRe = Regex("^(send|post|comment|reply|send comment|post comment|press enter to send)$", RegexOption.IGNORE_CASE)
        var best: AccessibilityNodeInfo? = null
        var bestD = Int.MAX_VALUE
        walk(root) { n ->
            val l = (n.contentDescription ?: n.text)?.toString()?.trim() ?: ""
            if (l.isNotEmpty() && sendRe.matches(l) && !n.isEditable) {
                val r = Rect()
                n.getBoundsInScreen(r)
                val dist = Math.abs(r.centerY() - editRect.centerY())
                if (dist < dp(170) && dist < bestD) { best = n; bestD = dist }
            }
        }
        if (!clickNode(best)) toast("Could not find the send button. Tap it yourself.")
    }

    /* ---------------- template titles, /shortcut strip ---------------- */
    private fun titleOf(t: Template): String =
        t.title + (if (t.images.isNotEmpty()) "  📎" + t.images.size else "") + (if (t.shortcut.isNotEmpty()) "  /" + t.shortcut else "")

    private fun hideStrip() {
        strip?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        strip = null
    }

    private fun updateStrip(r: Rect, q: String) {
        val d = Store.load(this)
        val kind = mode
        val key = q.lowercase()
        val items = d.templates
            .filter { (it.use == "both" || it.use == kind) && it.shortcut.isNotEmpty() && it.shortcut.startsWith(key) }
            .sortedBy { it.shortcut }
            .take(6)
        if (items.isEmpty()) {
            hideStrip()
            return
        }
        val lp = overlayParams(resources.displayMetrics.widthPixels - dp(16), WindowManager.LayoutParams.WRAP_CONTENT)
        lp.x = dp(8)
        lp.y = (r.top - dp(46) - dp(58)).coerceAtLeast(dp(30))
        val existing = strip
        val view: LinearLayout
        if (existing == null) {
            view = LinearLayout(this)
            view.orientation = LinearLayout.HORIZONTAL
            view.background = rounded(Color.WHITE, 22, Color.parseColor("#c9d0d9"))
            view.setPadding(dp(8), dp(6), dp(8), dp(6))
            try {
                wm.addView(view, lp)
            } catch (e: Exception) {
                return
            }
            strip = view
        } else {
            view = existing
            try {
                wm.updateViewLayout(view, lp)
            } catch (e: Exception) {
                strip = null
                return
            }
        }
        view.removeAllViews()
        for (t in items) {
            val chip = label("/" + t.shortcut, 13f, INK, true)
            chip.setPadding(dp(12), dp(8), dp(12), dp(8))
            chip.background = rounded(Color.parseColor("#fbf1d6"), 16)
            val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            clp.rightMargin = dp(6)
            chip.layoutParams = clp
            chip.setOnClickListener { useShortcut(t) }
            view.addView(chip)
        }
    }

    private fun useShortcut(t: Template) {
        val root = rootInActiveWindow
        val d = Store.load(this)
        data = d
        val name = if (mode == "message" && root != null) currentName(detectName(root, d.settings)) else ""
        val filled = Smart.fillTemplate(t.body, name, d.settings)
        hideStrip()
        use(filled, false, t.images, true)
        bump(t.id)
    }

    /* ---------------- pictures ---------------- */
    private val SIGNAL = Regex("remove|attachment|attached|photo|picture|image", RegexOption.IGNORE_CASE)

    /** Counts image-like things around the message box. A new picture preview makes the number grow. */
    private fun attachSignal(root: AccessibilityNodeInfo): Int {
        val h = resources.displayMetrics.heightPixels
        val f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val er = Rect()
        if (f != null) f.getBoundsInScreen(er) else er.set(editRect)
        val top = er.top - dp(300)
        val bottom = Math.min(h, er.bottom + dp(120))
        var n = 0
        walk(root) { node ->
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.bottom > top && r.top < bottom && r.width() > 0) {
                val cn = node.className?.toString() ?: ""
                val cd = node.contentDescription?.toString() ?: ""
                if (cn.endsWith("ImageView") || SIGNAL.containsMatchIn(cd)) n++
            }
        }
        return n
    }

    /**
     * Puts each picture on the clipboard and pastes it into the box. Facebook and Messenger treat a pasted
     * picture as an attachment. If the number of previews does not grow, it reports failure.
     */
    private fun attachPictures(pics: List<Pic>, i: Int, done: (Boolean) -> Unit) {
        if (i >= pics.size) {
            done(true)
            return
        }
        val root = rootInActiveWindow
        val node = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (root == null || node == null) {
            done(false)
            return
        }
        val before = attachSignal(root)
        val textBefore = if (node.isShowingHintText) "" else (node.text?.toString() ?: "")
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newUri(contentResolver, "picture", PicProvider.uriFor(this, pics[i])))
        } catch (e: Exception) {
            done(false)
            return
        }
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        handler.postDelayed({
            val r2 = rootInActiveWindow
            val n2 = r2?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (n2 != null) {
                val now = if (n2.isShowingHintText) "" else (n2.text?.toString() ?: "")
                if (now.contains(".pics/")) {
                    // The app pasted the picture's address as text instead of attaching it: put the message back.
                    val a = Bundle()
                    a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textBefore)
                    n2.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a)
                    done(false)
                    return@postDelayed
                }
            }
            if (r2 != null && attachSignal(r2) > before) attachPictures(pics, i + 1, done) else done(false)
        }, 1500L)
    }

    private fun hidePicBar() {
        picBar?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        picBar = null
    }

    /** Fallback: a small bar with a Share button that sends the picture(s) through Android's share menu. */
    private fun showPicBar(pics: List<Pic>, text: String) {
        hidePicBar()
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.background = rounded(INK, 22)
        bar.setPadding(dp(14), dp(6), dp(8), dp(6))
        val msg = label("📎 " + pics.size + (if (pics.size == 1) " picture" else " pictures") + " not attached", 13f, Color.WHITE)
        bar.addView(msg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(smallBtn("Share…", true) { hidePicBar(); sharePictures(pics, text) })
        val close = smallBtn("✕", false) { hidePicBar() }
        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        clp.leftMargin = dp(6)
        bar.addView(close, clp)
        val lp = overlayParams((resources.displayMetrics.widthPixels * 0.94f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.y = (editRect.top - dp(110)).coerceAtLeast(dp(30))
        try {
            wm.addView(bar, lp)
            picBar = bar
        } catch (e: Exception) {
            return
        }
        handler.postDelayed({ if (picBar === bar) hidePicBar() }, 25000L)
    }

    private fun sharePictures(pics: List<Pic>, text: String) {
        try {
            val uris = ArrayList<Uri>()
            for (p in pics) uris.add(PicProvider.uriFor(this, p))
            val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE)
            if (uris.size == 1) {
                send.type = pics[0].type
                send.putExtra(Intent.EXTRA_STREAM, uris[0])
            } else {
                send.type = "image/*"
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            if (text.isNotEmpty()) send.putExtra(Intent.EXTRA_TEXT, text)
            val clip = ClipData.newUri(contentResolver, "picture", uris[0])
            for (k in 1 until uris.size) clip.addItem(ClipData.Item(uris[k]))
            send.clipData = clip
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(send, "Send picture and message")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(chooser)
        } catch (e: Exception) {
            toast("Could not open the share menu.")
        }
    }

    /** Experimental: taps the post's Like button, or long-presses it to pick another reaction. */
    private fun react(kind: String) {
        val root = rootInActiveWindow ?: return
        var like: AccessibilityNodeInfo? = null
        walk(root) { n ->
            if (like == null) {
                val l = n.contentDescription?.toString() ?: ""
                if (Regex("^like button|to react", RegexOption.IGNORE_CASE).containsMatchIn(l) && !l.startsWith("Liked", true)) like = n
            }
        }
        val target = like ?: return
        if (kind == "like") { clickNode(target); return }
        var t: AccessibilityNodeInfo? = target
        var hops = 0
        while (t != null && !t.isLongClickable && hops < 5) { t = t.parent; hops++ }
        if (t == null || !t.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) { clickNode(target); return }
        handler.postDelayed({
            val r2 = rootInActiveWindow ?: return@postDelayed
            var pick: AccessibilityNodeInfo? = null
            walk(r2) { n ->
                if (pick == null && (n.contentDescription?.toString() ?: "").equals(kind, ignoreCase = true)) pick = n
            }
            if (!clickNode(pick) && kind != "sad") clickNode(target)
        }, 800L)
    }
}

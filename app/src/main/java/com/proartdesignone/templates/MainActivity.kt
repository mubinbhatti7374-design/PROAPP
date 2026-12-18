package com.proartdesignone.templates

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var d: Data
    private var filter = "*"   // "*" = all, "★" = favorites, otherwise a category name
    private lateinit var statusText: TextView
    private lateinit var chipsBox: LinearLayout
    private lateinit var listBox: LinearLayout
    private var picCallback: ((List<Uri>) -> Unit)? = null
    private var keepData = false   // true while the picture picker is open, so the template being edited stays valid

    private val INK = Color.parseColor("#15171c")
    private val GOLD = Color.parseColor("#e0a526")
    private val GREY = Color.parseColor("#667085")

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun bg(fill: String, radiusDp: Int, stroke: String? = null): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(Color.parseColor(fill))
        g.cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) g.setStroke(dp(1), Color.parseColor(stroke))
        return g
    }

    private fun text(s: String, sp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        return t
    }

    private fun pill(label: String, primary: Boolean = false, onClick: () -> Unit): TextView {
        val t = text(label, 14f, if (primary) INK else Color.parseColor("#15171c"), primary)
        t.setPadding(dp(14), dp(9), dp(14), dp(9))
        t.background = if (primary) bg("#e0a526", 10) else bg("#ffffff", 10, "#dbe0e6")
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, dp(8), dp(8))
        t.layoutParams = lp
        t.setOnClickListener { onClick() }
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        d = Store.load(this)
        build()
    }

    override fun onResume() {
        super.onResume()
        if (keepData) keepData = false else d = Store.load(this)
        refresh()
    }

    /* ---------------- screen ---------------- */
    private fun build() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.parseColor("#eef1f4"))
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(28), dp(16), dp(32))
        scroll.addView(root)

        root.addView(text("ProArt Templates", 26f, INK, true))
        val sub = text("Message and comment templates for Facebook and Messenger", 14f, GREY)
        sub.setPadding(0, 0, 0, dp(14))
        root.addView(sub)

        // helper status
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(14), dp(12), dp(14), dp(6))
        card.background = bg("#fbf1d6", 12, "#e0a526")
        statusText = text("", 14f, INK)
        statusText.setPadding(0, 0, 0, dp(10))
        card.addView(statusText)
        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.addView(pill("Turn on helper", true) { startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)) })
        btnRow.addView(pill("Allow restricted settings") {
            startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        card.addView(btnRow)
        val cardLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        cardLp.setMargins(0, 0, 0, dp(14))
        card.layoutParams = cardLp
        root.addView(card)

        // actions
        val row1 = LinearLayout(this)
        row1.orientation = LinearLayout.HORIZONTAL
        row1.addView(pill("+ New template", true) { editTemplate(null) })
        row1.addView(pill("+ Category") { askText("New category name", "") { n -> addCategory(n) } })
        root.addView(row1)
        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        row2.addView(pill("Settings") { showSettings() })
        row2.addView(pill("Import") { pickBackup() })
        row2.addView(pill("Export") { exportBackup() })
        row2.addView(pill("Reset") {
            confirm("Replace all templates and categories with the default set? Export a backup first if you want to keep yours.") {
                d = Store.resetDefaults(this)
                filter = "*"
                refresh()
                toast("Default templates restored.")
            }
        })
        root.addView(row2)

        // category chips
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        chipsBox = LinearLayout(this)
        chipsBox.orientation = LinearLayout.HORIZONTAL
        hs.addView(chipsBox)
        root.addView(hs)

        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        root.addView(listBox)

        setContentView(scroll)
    }

    private fun helperOn(): Boolean {
        val enabled = AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        return enabled.contains(packageName) && enabled.contains("HelperService")
    }

    private fun refresh() {
        statusText.text = if (helperOn())
            "Helper is ON. Open Facebook or Messenger, tap a message box or comment box, then tap the ✨ button."
        else
            "Helper is OFF. Tap “Turn on helper”, choose ProArt Templates helper and switch it on. If Android says the setting is restricted, tap “Allow restricted settings”, open the ⋮ menu and choose Allow restricted settings, then try again."

        chipsBox.removeAllViews()
        fun chip(key: String, label: String, color: String?) {
            val on = filter == key
            val t = text(label, 13f, if (on) Color.WHITE else INK)
            t.setPadding(dp(12), dp(6), dp(12), dp(6))
            t.background = if (on) bg("#15171c", 16) else bg("#ffffff", 16, if (color != null) color else "#dbe0e6")
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, dp(4), dp(8), dp(10))
            t.layoutParams = lp
            t.setOnClickListener { filter = key; refresh() }
            if (key != "*" && key != "★") t.setOnLongClickListener { categoryMenu(key); true }
            chipsBox.addView(t)
        }
        chip("*", "All", null)
        chip("★", "★ Favorites", null)
        d.categories.forEach { chip(it.name, it.name, it.color) }

        listBox.removeAllViews()
        val items = d.templates.filter { filter == "*" || (if (filter == "★") it.favorite else it.category == filter) }
            .sortedWith(compareByDescending<Template> { it.favorite }.thenBy { it.title.lowercase() })
        if (items.isEmpty()) listBox.addView(text("No templates here yet. Tap “+ New template”.", 14f, GREY))
        items.forEach { listBox.addView(row(it)) }
    }

    private fun row(t: Template): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.background = bg("#ffffff", 10, "#dbe0e6")
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, dp(8))
        r.layoutParams = lp

        val bar = View(this)
        bar.setBackgroundColor(Color.parseColor(d.colorOf(t.category)))
        r.addView(bar, LinearLayout.LayoutParams(dp(6), LinearLayout.LayoutParams.MATCH_PARENT))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), dp(10), dp(12), dp(10))
        val tag = when (t.use) { "comment" -> "  · comment"; "both" -> "  · chat + comment"; else -> "" }
        col.addView(text((if (t.favorite) "★ " else "") + t.title + tag, 15f, INK, true))
        val prev = text(if (t.body.isEmpty()) "(picture only)" else t.body, 13f, GREY)
        prev.maxLines = 2
        prev.ellipsize = TextUtils.TruncateAt.END
        col.addView(prev)
        val info = t.category + (if (t.shortcut.isNotEmpty()) " · /" + t.shortcut else "") +
            (if (t.images.isNotEmpty()) " · 📎 " + t.images.size else "") + (if (t.uses > 0) " · used " + t.uses + "×" else "")
        col.addView(text(info, 12f, GREY))
        r.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        r.setOnClickListener { editTemplate(t) }
        r.setOnLongClickListener {
            AlertDialog.Builder(this).setItems(arrayOf("Duplicate", "Delete")) { _, which ->
                if (which == 0) {
                    val copy = Template(Store.newId(), t.title + " (copy)", t.category, t.use, t.body, false, 0)
                    for (p in t.images) {
                        val np = Store.copyPic(this, p)
                        if (np != null) copy.images.add(np)
                    }
                    d.templates.add(copy)
                } else {
                    confirm("Delete “${t.title}”?") {
                        for (p in t.images) Store.deletePic(this, p)
                        d.templates.remove(t)
                        persist()
                    }
                    return@setItems
                }
                persist()
            }.show()
            true
        }
        return r
    }

    /* ---------------- dialogs ---------------- */
    private fun persist() {
        Store.save(this, d)
        refresh()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun confirm(msg: String, yes: () -> Unit) {
        AlertDialog.Builder(this).setMessage(msg)
            .setPositiveButton("Yes") { _, _ -> yes() }.setNegativeButton("Cancel", null).show()
    }

    private fun askText(title: String, value: String, done: (String) -> Unit) {
        val input = EditText(this)
        input.setText(value)
        input.setSelection(input.text.length)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        val box = LinearLayout(this)
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("Save") { _, _ -> val s = input.text.toString().trim(); if (s.isNotEmpty()) done(s) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun addCategory(name: String) {
        d.ensureCategory(name)
        persist()
    }

    private fun categoryMenu(name: String) {
        AlertDialog.Builder(this).setTitle(name).setItems(arrayOf("Rename", "Delete")) { _, which ->
            if (which == 0) {
                askText("Rename category", name) { n ->
                    d.categories.firstOrNull { it.name == name }?.name = n
                    d.templates.forEach { if (it.category == name) it.category = n }
                    if (filter == name) filter = n
                    persist()
                }
            } else {
                confirm("Delete the category “$name”? Its templates move to another category.") {
                    d.categories.removeAll { it.name == name }
                    if (d.categories.isEmpty()) d.ensureCategory("General")
                    val fallback = d.categories.last().name
                    d.templates.forEach { if (it.category == name) it.category = fallback }
                    if (filter == name) filter = "*"
                    persist()
                }
            }
        }.show()
    }

    private fun editTemplate(t: Template?) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)

        val title = EditText(this)
        title.hint = "Title (e.g. Birthday wishes)"
        title.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        title.setText(t?.title ?: "")
        box.addView(title)

        val sc = EditText(this)
        sc.hint = "Shortcut (optional), e.g. bday. Then type /bday in a chat box."
        sc.inputType = InputType.TYPE_CLASS_TEXT
        sc.setText(t?.shortcut ?: "")
        box.addView(sc)

        val cats = d.categories.map { it.name }
        val catSp = Spinner(this)
        catSp.adapter = ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, cats)
        val wanted = t?.category ?: (if (filter != "*" && filter != "★") filter else cats.first())
        catSp.setSelection(cats.indexOf(wanted).coerceAtLeast(0))
        box.addView(text("Category", 12f, GREY))
        box.addView(catSp)

        val useKeys = listOf("message", "comment", "both")
        val useSp = Spinner(this)
        useSp.adapter = ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, listOf("Messages (chat)", "Comments", "Both"))
        useSp.setSelection(useKeys.indexOf(t?.use ?: (if (filter == "Comments") "comment" else "message")).coerceAtLeast(0))
        box.addView(text("Use for", 12f, GREY))
        box.addView(useSp)

        val body = EditText(this)
        body.hint = "Message. Use {Name} where the person's name goes."
        body.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        body.minLines = 5
        body.gravity = Gravity.TOP or Gravity.START
        body.setText(t?.body ?: "")
        box.addView(body)
        box.addView(text("Variables: {Name} {FirstName} {LastName} {FullName} {MyName} {Date}", 12f, GREY))

        // pictures that are sent together with the message
        val pics = ArrayList<Pic>()
        if (t != null) pics.addAll(t.images)
        val added = ArrayList<Pic>()
        val removed = ArrayList<Pic>()
        var saved = false
        val picRow = LinearLayout(this)
        picRow.orientation = LinearLayout.HORIZONTAL
        val picScroll = HorizontalScrollView(this)
        picScroll.addView(picRow)
        fun drawPics() {
            picRow.removeAllViews()
            for (p in pics) {
                val cell = LinearLayout(this)
                cell.orientation = LinearLayout.VERTICAL
                val iv = ImageView(this)
                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                try {
                    val o = BitmapFactory.Options()
                    o.inSampleSize = 8
                    iv.setImageBitmap(BitmapFactory.decodeFile(Store.picFile(this, p).absolutePath, o))
                } catch (e: Exception) {
                }
                cell.addView(iv, LinearLayout.LayoutParams(dp(72), dp(72)))
                val rm = text("✕ Remove", 11f, GREY)
                rm.setOnClickListener {
                    pics.remove(p)
                    if (!added.contains(p)) removed.add(p)
                    drawPics()
                }
                cell.addView(rm)
                val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                clp.rightMargin = dp(8)
                picRow.addView(cell, clp)
            }
        }
        drawPics()
        box.addView(text("Pictures (sent with the message, up to " + Store.MAX_PICS + ")", 12f, GREY).also { it.setPadding(0, dp(10), 0, dp(4)) })
        box.addView(picScroll)
        box.addView(pill("+ Add picture") {
            if (pics.size >= Store.MAX_PICS) {
                toast("You can add up to " + Store.MAX_PICS + " pictures.")
            } else {
                pickPictures { uris ->
                    for (u in uris) {
                        if (pics.size >= Store.MAX_PICS) break
                        val np = Store.addPicFromUri(this, u)
                        if (np != null) {
                            pics.add(np)
                            added.add(np)
                        } else {
                            toast("Could not use that picture.")
                        }
                    }
                    drawPics()
                }
            }
        })

        val fav = CheckBox(this)
        fav.text = "Favorite"
        fav.isChecked = t?.favorite ?: false
        box.addView(fav)

        val scroll = ScrollView(this)
        scroll.addView(box)
        val b = AlertDialog.Builder(this).setTitle(if (t == null) "New template" else "Edit template").setView(scroll)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null)
        if (t != null) b.setNeutralButton("Delete") { _, _ ->
            confirm("Delete “${t.title}”?") {
                for (p in t.images) Store.deletePic(this, p)
                d.templates.remove(t)
                persist()
            }
        }
        val dlg = b.create()
        dlg.show()
        dlg.setOnDismissListener {
            // Pictures picked but never saved are not kept.
            if (!saved) for (p in added) Store.deletePic(this, p)
        }
        // Save is wired here so an empty form keeps the dialog open.
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val ti = title.text.toString().trim()
            val bo = body.text.toString().trim()
            if (ti.isEmpty() || (bo.isEmpty() && pics.isEmpty())) { toast("Add a title and a message (or a picture)."); return@setOnClickListener }
            val shortcut = Store.normShortcut(sc.text.toString())
            if (shortcut.isNotEmpty() && d.templates.any { it.shortcut == shortcut && it !== t }) {
                toast("The shortcut /" + shortcut + " is used by another template.")
                return@setOnClickListener
            }
            val cat = cats.getOrElse(catSp.selectedItemPosition) { "General" }
            val use = useKeys[useSp.selectedItemPosition]
            if (t == null) {
                d.templates.add(Template(Store.newId(), ti, cat, use, bo, fav.isChecked, 0, shortcut, ArrayList<Pic>(pics)))
            } else {
                t.title = ti
                t.body = bo
                t.category = cat
                t.use = use
                t.favorite = fav.isChecked
                t.shortcut = shortcut
                t.images = ArrayList<Pic>(pics)
            }
            for (p in removed) Store.deletePic(this, p)
            for (p in added) if (!pics.contains(p)) Store.deletePic(this, p)
            saved = true
            dlg.dismiss()
            persist()
            toast("Saved.")
        }
    }

    private fun showSettings() {
        val s = d.settings
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)

        box.addView(text("Your Facebook name (it is skipped when finding the other person)", 12f, GREY))
        val my = EditText(this)
        my.setText(s.myName)
        my.inputType = InputType.TYPE_CLASS_TEXT
        box.addView(my)

        box.addView(text("What {Name} becomes", 12f, GREY))
        val nf = Spinner(this)
        nf.adapter = ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, listOf("First name only (Hey Latoya)", "Full name (Hey Latoya Edwards)"))
        nf.setSelection(if (s.nameFormat == "full") 1 else 0)
        box.addView(nf)

        val sug = CheckBox(this)
        sug.text = "Suggest automatically when I open the panel"
        sug.isChecked = s.autoSuggest
        box.addView(sug)
        val send = CheckBox(this)
        send.text = "Send the message right after inserting it"
        send.isChecked = s.autoSend
        box.addView(send)
        val react = CheckBox(this)
        react.text = "React (Like) together with a comment (experimental)"
        react.isChecked = s.reactToo
        box.addView(react)

        val scroll = ScrollView(this)
        scroll.addView(box)
        AlertDialog.Builder(this).setTitle("Settings").setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                s.myName = my.text.toString().trim()
                s.nameFormat = if (nf.selectedItemPosition == 1) "full" else "first"
                s.autoSuggest = sug.isChecked
                s.autoSend = send.isChecked
                s.reactToo = react.isChecked
                persist()
                toast("Settings saved.")
            }.setNegativeButton("Cancel", null).show()
    }

    /* ---------------- backup and pictures ---------------- */
    private fun pickBackup() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        startActivityForResult(i, 7)
    }

    private fun pickPictures(cb: (List<Uri>) -> Unit) {
        picCallback = cb
        keepData = true
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "image/*"
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        startActivityForResult(i, 8)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == 8) {
            val uris = ArrayList<Uri>()
            val clip = data.clipData
            if (clip != null) {
                for (k in 0 until clip.itemCount) {
                    val u = clip.getItemAt(k).uri
                    if (u != null) uris.add(u)
                }
            } else {
                val u = data.data
                if (u != null) uris.add(u)
            }
            picCallback?.invoke(uris)
            picCallback = null
            return
        }
        val uri = data.data ?: return
        if (requestCode == 7) {
            try {
                val json = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                val n = Store.merge(this, d, json)
                persist()
                toast("Imported $n templates.")
            } catch (e: Exception) {
                toast("That file is not a valid backup.")
            }
        } else if (requestCode == 9) {
            try {
                val bytes = Store.export(this, d).toByteArray(Charsets.UTF_8)
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                toast("Backup saved.")
            } catch (e: Exception) {
                toast("Could not save the backup.")
            }
        }
    }

    private fun exportBackup() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "application/json"
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        i.putExtra(Intent.EXTRA_TITLE, "proart-message-templates-" + day + ".json")
        startActivityForResult(i, 9)
    }
}

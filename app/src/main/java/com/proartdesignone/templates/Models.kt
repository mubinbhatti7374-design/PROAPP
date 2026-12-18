package com.proartdesignone.templates

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** A picture saved inside a template. The file itself lives in the app's private "pics" folder. */
class Pic(var id: String, var name: String, var type: String)

class Template(
    var id: String,
    var title: String,
    var category: String,
    var use: String,          // "message", "comment" or "both"
    var body: String,
    var favorite: Boolean,
    var uses: Int,
    var shortcut: String = "",
    var images: MutableList<Pic> = mutableListOf()
)

class Category(var name: String, var color: String)

class Settings(
    var myName: String = "Pro Art design One",
    var nameFormat: String = "first",   // "first" or "full"
    var autoSend: Boolean = false,
    var autoSuggest: Boolean = true,
    var reactToo: Boolean = false
)

class Data(
    var templates: MutableList<Template>,
    var categories: MutableList<Category>,
    var settings: Settings
) {
    fun colorOf(category: String): String =
        categories.firstOrNull { it.name == category }?.color ?: "#64748b"

    fun ensureCategory(name: String) {
        if (name.isNotBlank() && categories.none { it.name.equals(name, ignoreCase = true) }) {
            categories.add(Category(name, Store.COLORS[categories.size % Store.COLORS.size]))
        }
    }
}

object Store {
    val COLORS = listOf("#e2574c", "#1f9d8b", "#7a5af8", "#e0a526", "#2d8cf0", "#d6478b", "#4c9a2a", "#64748b")
    private const val PREFS = "proart"
    const val MAX_PICS = 5

    fun newId(): String = "t" + UUID.randomUUID().toString().take(8)

    fun normShortcut(s: String): String =
        s.trim().trimStart('/').lowercase().replace(Regex("[^a-z0-9_-]"), "")

    /* ---------------- pictures ---------------- */
    fun picsDir(ctx: Context): File {
        val d = File(ctx.filesDir, "pics")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun extFor(type: String): String = when (type) {
        "image/png" -> ".png"
        "image/gif" -> ".gif"
        "image/webp" -> ".webp"
        else -> ".jpg"
    }

    fun picFile(ctx: Context, p: Pic): File = File(picsDir(ctx), p.id + extFor(p.type))

    fun deletePic(ctx: Context, p: Pic) {
        try {
            picFile(ctx, p).delete()
        } catch (e: Exception) {
        }
    }

    fun copyPic(ctx: Context, p: Pic): Pic? {
        try {
            val src = picFile(ctx, p)
            if (!src.exists()) return null
            val n = Pic(newId(), p.name, p.type)
            src.copyTo(picFile(ctx, n), true)
            return n
        } catch (e: Exception) {
            return null
        }
    }

    private fun decodeScaled(bytes: ByteArray, max: Int): Bitmap? {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (o.outWidth / sample > max * 2 || o.outHeight / sample > max * 2) sample *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = sample
        var bmp: Bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2) ?: return null
        val k = Math.min(1f, max.toFloat() / Math.max(bmp.width, bmp.height).toFloat())
        if (k < 1f) {
            val w = Math.max(1, Math.round(bmp.width * k))
            val h = Math.max(1, Math.round(bmp.height * k))
            bmp = Bitmap.createScaledBitmap(bmp, w, h, true)
        }
        return bmp
    }

    /** Copies a picked picture into the app. Big photos are shrunk so they stay quick to attach. */
    fun addPicFromUri(ctx: Context, uri: Uri): Pic? {
        try {
            val cr = ctx.contentResolver
            var name = "picture"
            val c = cr.query(uri, null, null, null, null)
            if (c != null) {
                try {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0 && c.moveToFirst()) name = c.getString(i) ?: name
                } finally {
                    c.close()
                }
            }
            val mime = cr.getType(uri) ?: ""
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val id = newId()
            if (mime == "image/gif") {
                if (bytes.size > 4 * 1024 * 1024) return null
                val g = Pic(id, name, "image/gif")
                picFile(ctx, g).writeBytes(bytes)
                return g
            }
            val bmp = decodeScaled(bytes, 1600) ?: return null
            val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val cv = Canvas(flat)
            cv.drawColor(Color.WHITE)
            cv.drawBitmap(bmp, 0f, 0f, null)
            val out = ByteArrayOutputStream()
            flat.compress(Bitmap.CompressFormat.JPEG, 88, out)
            val base = name.substringBeforeLast('.', name)
            val p = Pic(id, base + ".jpg", "image/jpeg")
            picFile(ctx, p).writeBytes(out.toByteArray())
            return p
        } catch (e: Exception) {
            return null
        }
    }

    private fun dataUrl(ctx: Context, p: Pic): String? {
        val f = picFile(ctx, p)
        if (!f.exists()) return null
        return "data:" + p.type + ";base64," + Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
    }

    private fun saveFromDataUrl(ctx: Context, p: Pic, url: String): Boolean {
        try {
            val i = url.indexOf("base64,")
            if (!url.startsWith("data:image/") || i < 0) return false
            picFile(ctx, p).writeBytes(Base64.decode(url.substring(i + 7), Base64.DEFAULT))
            return true
        } catch (e: Exception) {
            return false
        }
    }

    /* ---------------- load / save ---------------- */
    fun load(ctx: Context): Data {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("data", null)
        if (raw != null) {
            try {
                return parse(JSONObject(raw), ctx)
            } catch (e: Exception) {
                // fall through to the defaults
            }
        }
        val d = seed()
        save(ctx, d)
        return d
    }

    fun save(ctx: Context, d: Data) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("data", toJson(d, ctx, false).toString()).apply()
    }

    /** Replaces everything with the default templates and categories. */
    fun resetDefaults(ctx: Context): Data {
        try {
            load(ctx).templates.forEach { t -> t.images.forEach { p -> deletePic(ctx, p) } }
        } catch (e: Exception) {
        }
        val d = seed()
        save(ctx, d)
        return d
    }

    private fun parse(o: JSONObject, ctx: Context?): Data {
        val cats = mutableListOf<Category>()
        val ca = o.optJSONArray("categories") ?: JSONArray()
        for (i in 0 until ca.length()) {
            val c = ca.opt(i)
            if (c is JSONObject) cats.add(Category(c.optString("name"), c.optString("color", "#64748b")))
            else if (c is String) cats.add(Category(c, COLORS[cats.size % COLORS.size]))
        }
        val tpls = mutableListOf<Template>()
        val ta = o.optJSONArray("templates") ?: JSONArray()
        for (i in 0 until ta.length()) {
            val t = ta.optJSONObject(i) ?: continue
            val title = t.optString("title")
            val body = t.optString("body")
            val imgs = mutableListOf<Pic>()
            val ia = t.optJSONArray("images")
            if (ia != null) {
                for (k in 0 until Math.min(ia.length(), MAX_PICS)) {
                    val im = ia.optJSONObject(k) ?: continue
                    val safeId = im.optString("id").replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { newId() }
                    val rawType = im.optString("type", "image/jpeg")
                    val type = if (rawType.startsWith("image/")) rawType else "image/jpeg"
                    val pic = Pic(safeId, im.optString("name", "picture"), type)
                    val data = im.optString("data", "")
                    if (data.isNotEmpty()) {
                        if (ctx == null || !saveFromDataUrl(ctx, pic, data)) continue
                    } else if (ctx != null && !picFile(ctx, pic).exists()) {
                        continue
                    }
                    imgs.add(pic)
                }
            }
            if (title.isBlank() || (body.isBlank() && imgs.isEmpty())) continue
            val use = t.optString("use", "message")
            tpls.add(
                Template(
                    t.optString("id").ifBlank { newId() }, title, t.optString("category", "General"),
                    if (use == "comment" || use == "both") use else "message",
                    body, t.optBoolean("favorite", false), t.optInt("uses", 0),
                    normShortcut(t.optString("shortcut", "")), imgs
                )
            )
        }
        val so = o.optJSONObject("settings")
        val s = Settings()
        if (so != null) {
            s.myName = so.optString("myName", s.myName)
            s.nameFormat = so.optString("nameFormat", s.nameFormat)
            s.autoSend = so.optBoolean("autoSend", s.autoSend)
            s.autoSuggest = so.optBoolean("autoSuggest", s.autoSuggest)
            s.reactToo = so.optBoolean("reactToo", s.reactToo)
        }
        val d = Data(tpls, cats, s)
        tpls.forEach { d.ensureCategory(it.category) }
        return d
    }

    private fun toJson(d: Data, ctx: Context?, withData: Boolean): JSONObject {
        val o = JSONObject()
        val ca = JSONArray()
        d.categories.forEach { ca.put(JSONObject().put("name", it.name).put("color", it.color)) }
        val ta = JSONArray()
        d.templates.forEach { t ->
            val ia = JSONArray()
            t.images.forEach { p ->
                val po = JSONObject().put("id", p.id).put("name", p.name).put("type", p.type)
                if (withData && ctx != null) {
                    val u = dataUrl(ctx, p)
                    if (u != null) po.put("data", u)
                }
                ia.put(po)
            }
            val to = JSONObject().put("id", t.id).put("title", t.title).put("category", t.category).put("use", t.use)
                .put("body", t.body).put("favorite", t.favorite).put("uses", t.uses)
                .put("shortcut", t.shortcut).put("images", ia)
            ta.put(to)
        }
        val s = d.settings
        val so = JSONObject().put("myName", s.myName).put("nameFormat", s.nameFormat).put("autoSend", s.autoSend)
            .put("autoSuggest", s.autoSuggest).put("reactToo", s.reactToo)
        o.put("categories", ca).put("templates", ta).put("settings", so)
        return o
    }

    /** The backup file. It includes the pictures and can also be imported by the Chrome extension. */
    fun export(ctx: Context, d: Data): String = toJson(d, ctx, true).toString(2)

    /** Adds templates from a backup (from this app or from the Chrome extension). Same ID replaces. */
    fun merge(ctx: Context, d: Data, json: String): Int {
        val inc = parse(JSONObject(json), ctx)
        var n = 0
        inc.categories.forEach { d.ensureCategory(it.name) }
        inc.templates.forEach { t ->
            val i = d.templates.indexOfFirst { it.id == t.id }
            if (i >= 0) d.templates[i] = t else d.templates.add(t)
            d.ensureCategory(t.category)
            n++
        }
        return n
    }

    /** The default templates: the same set the Chrome extension starts with. */
    private fun seed(): Data {
        val cats = mutableListOf<Category>()
        val defaults = listOf(
            "Follow-up" to "#e2574c",
            "Birthday" to "#1f9d8b",
            "Payment Reminder" to "#7a5af8",
            "New Offer" to "#e0a526",
            "Greeting" to "#2d8cf0",
            "Thank You" to "#d6478b",
            "General" to "#4c9a2a",
            "Comments" to "#64748b",
            "Re Design" to "#e2574c"
        )
        defaults.forEach { p -> cats.add(Category(p.first, p.second)) }
        fun m(title: String, cat: String, sc: String, body: String, fav: Boolean = false): Template =
            Template(newId(), title, cat, "message", body, fav, 0, sc)
        fun c(title: String, sc: String, body: String): Template =
            Template(newId(), title, "Comments", "comment", body, false, 0, sc)
        val t = mutableListOf(
            m("Follow-up on my message", "Follow-up", "followup",
                "Hi {Name}, just following up on my previous message. Did you get a chance to look at it? Happy to answer any questions or make changes. Let me know!"),
            m("Birthday wishes", "Birthday", "bday",
                "Happy Birthday, {Name}! 🎉\n\nWishing you a wonderful day filled with joy, love and great memories. Have an amazing year ahead!"),
            m("New offer", "New Offer", "offer",
                "Hey {FirstName}, I've expanded my services at Pro Art Design One. In addition to graphic design, I'm now offering professional promotional videos, social media content, reels, and complete branding solutions.\n\nI'm also putting together monthly content packages to help businesses maintain a consistent and professional online presence.\n\nWhenever you need fresh content or have an upcoming event, I'd love to help you again. I can also work around your needs and budget."),
            m("Thank you (after a project)", "Thank You", "thankyou",
                "Thank you so much, {Name}! I really appreciate your support and trust. It was a pleasure working with you. 🙏"),
            m("Check-in", "Follow-up", "checkin",
                "Hey {Name}, I hope you’re doing well.\n\nIt’s been a while, so I just wanted to check in and see how you’ve been doing. Hope everything is going great with you.\n\nIf you ever need any design work, just let me know. 🙂", true),
            m("Re Connect", "Follow-up", "rec",
                "Hey {FullName},\n\nIt's been a while since we worked together on graphic projects. I'd love to reconnect and collaborate with you again under Pro Art Design One. Let's discuss your current design needs and create impactful visuals together.\n\nLooking forward to reconnecting,\n\n\nPro Art Design One"),
            m("Birthday Advance", "Birthday", "bi",
                "Happy Birthday, {Name}! 🎉🥳\n\nJust wanted to wish you an early Happy Birthday! 🥳 May your special day bring you lots of happiness, success, and blessings!\n\nAnd since your birthday is just around the corner, I have a little gift for you 🎁\n\n✨ Your next design is 50% FREE!\n\nI’m currently offering Graphic Design & Video Editing services — Flyers, Logos, Social Media Designs, Reels, Shorts, Promotional Videos, Ads, Channels Subscriptions & more.\n\nIf you have a birthday, business, or social media project coming up, you can take advantage of this special offer and let me create something for you!\n\nBest wishes in advance! ❤️\nPro Art Design One"),
            m("Payment reminder", "Payment Reminder", "payment",
                "Hi {Name}, I hope you’re doing well.\n\nThis is a friendly reminder that the payment for our recent project is still pending. Could you please let me know when I can expect it?\n\nThank you so much for your support! 🙏"),
            m("New Offer (video and channel)", "New Offer", "no",
                "Hi {Name}! hope you’ve been doing well!\nI just wanted to check in and see how everything’s going.\n \nYou were one of the close friends who encouraged me to start Video Editing & Channels, so I wanted to let you know that I’ve officially launched this service.\n \n* Logo Intros & Outros\n* Reels & Shorts\n* YouTube Videos\n* Business & Promo Videos\n* Video Ads & Event Promotions\n \nReally appreciate your support🙏 , and I’d love to work with you again!🥰"),
            m("Thank you (new friend)", "Thank You", "thanks",
                "Hey {Name}! \n\nThank you for adding me to your friends list.\n\nIt’s great to connect with you. I work with businesses and professionals in areas such as:\n• Graphic Design\n• Branding\n• Marketing Materials\n• Website Solutions\n• Channel Subscriptions\n\nto help build a strong and professional brand presence.\n\nIf I can ever be of assistance, please feel free to reach out.\n\nHave a great day!"),
            m("Birthay", "Birthday", "b",
                "Happy Birthday, {Name}! 🎉🥳\n\nWishing you lots of happiness, success, and blessings in the year ahead!\n\nAs a special birthday gift 🎁, your next design is 50% FREE!\n\nI’m also offering Graphic Design & Video Editing services: Flyers, Logos, Social Media Designs, Reels, Shorts, Promotional Videos, Ads, Channels Subscriptions & more.\nWhenever you have a project in mind, feel free to message me. I’d be happy to create something special for you!\n\nBest wishes,\nPro Art Design One"),
            m("Conecect no work", "Follow-up", "con",
                "Hey {Name}, \n\nHope you are doing well,\nIt's been a while since we connected, but I noticed we haven't had the chance to work together yet. At Pro Art Design One,\nI offer graphic and web design, along with digital marketing & Channels Subscriptions. \n\nFeel free to reach out anytime!\n\nPro Art Design One"),
            m("Redesign", "Re Design", "re",
                "I would be glad to redesign your flyer professionally within your budget. Please let me know if you'd like to proceed"),
            c("Congratulations", "congrats", "Congratulations, {Name}! 🎉 Wishing you all the best."),
            c("Love this", "love", "This looks amazing, {Name}! Love it. 👏"),
            c("Great work", "great", "Great work, {Name}! Really well done. 👏"),
            c("Condolences", "rip", "So sorry for your loss, {Name}. Sending you and your family prayers and strength. 🙏"),
            c("Happy birthday (comment)", "hbd", "Happy Birthday, {Name}! 🎂 Have a wonderful day.")
        )
        return Data(t, cats, Settings())
    }
}

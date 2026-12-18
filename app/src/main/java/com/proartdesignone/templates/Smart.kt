package com.proartdesignone.templates

import java.text.DateFormat
import java.util.Date

/** Free, built-in suggestion engine. Works offline; nothing leaves the phone. */
object Smart {
    private val I = RegexOption.IGNORE_CASE

    class Msg(val fromMe: Boolean, val text: String)
    class Name(val full: String, val first: String, val last: String)
    class Result(val items: List<String>, val reaction: String?)

    /* ---------------- names and filling ---------------- */
    fun cleanName(n: String): String = n
        .replace(Regex("\\s+"), " ")
        .replace(Regex("^\\(\\d+\\)\\s*"), "")
        .replace(Regex("\\s*[|·•–—-]\\s*(Messenger|Facebook).*$", I), "")
        .replace(Regex("\\s+Active (now|\\d+\\s?[smhdw] ago|yesterday|today).*$", I), "")
        .trim()

    fun parseName(raw: String): Name {
        val full = cleanName(raw)
        val parts = full.split(" ").filter { it.isNotEmpty() }
        return Name(full, parts.firstOrNull() ?: "", parts.drop(1).joinToString(" "))
    }

    private fun nameOf(raw: String, s: Settings): String {
        val n = parseName(raw)
        return if (s.nameFormat == "full") n.full else n.first
    }

    /** Replaces {Name}, {FirstName} and so on in one of the user's own templates. */
    fun fill(body: String, nm: Name, s: Settings): String {
        val first = if (nm.first.isEmpty()) "there" else nm.first
        val full = if (nm.full.isEmpty()) "there" else nm.full
        val date = DateFormat.getDateInstance(DateFormat.LONG).format(Date())
        val map = mapOf(
            "name" to (if (s.nameFormat == "full") full else first),
            "firstname" to first,
            "lastname" to nm.last,
            "fullname" to full,
            "myname" to s.myName,
            "date" to date
        )
        return Regex("\\{\\s*(name|firstname|lastname|fullname|myname|date)\\s*\\}", I)
            .replace(body) { m -> map[m.groupValues[1].lowercase()] ?: "" }
    }

    // "{n}" marks where the name goes; without a name the sentence is tidied so it still reads well.
    private fun withName(text: String, name: String): String =
        if (name.isNotEmpty()) text.replace("{n}", name)
        else text.replace(Regex("\\s*\\{n\\}"), "")
            .replace(Regex(",\\s*([!.?])"), "$1")
            .replace(Regex("\\s+([!.?,])"), "$1")

    /** Fills a user template; {Name} gets the same tidy-up when no name is known. */
    fun fillTemplate(body: String, raw: String, s: Settings): String =
        withName(fill(body.replace(Regex("\\{\\s*name\\s*\\}", I), "{n}"), parseName(raw), s), nameOf(raw, s))

    /* ---------------- chat replies ---------------- */
    private val RU = Regex("\\b(aap|ap|kya|kaise|kese|kia|hai|hain|nahi|nhi|ji|acha|achha|theek|thik|shukriya|shukria|bhai|karo|kro|krna|chahiye|chahye|mujhe|mje|kab|kitna|kitne|bohot|bahut|salam|assalam|janab|behan|dost)\\b", I)
    private fun isRU(t: String) = RU.findAll(t).count() >= 2

    private class Intent(val id: String, val cat: String?, val re: Regex, val en: List<String>, val ru: List<String>)

    private val CHAT = listOf(
        Intent("condolence", null, Regex("passed away|\\brip\\b|funeral|condolence|\\bdied\\b|\\bdeath\\b|inna lillah|expired", I),
            listOf("I'm so sorry for your loss, {n}. Sending you and your family my prayers. 🙏", "My deepest condolences, {n}. I'm here if you need anything.", "So sorry to hear this, {n}. Thinking of you and your family."),
            listOf("Bohot afsos hua sun kar {n}. Allah marhoom ko jannat naseeb kare. 🙏", "Inna lillahi wa inna ilaihi raji'un. Main aap ke saath hon {n}.")),
        Intent("sick", null, Regex("hospital|surgery|unwell|not feeling well|\\bsick\\b|\\bill\\b|bemar|tabiyat", I),
            listOf("Oh no, I'm sorry to hear that, {n}. I hope you feel better soon. 🙏", "Take care of yourself, {n}. Wishing you a speedy recovery.", "Praying for your recovery, {n}. Let me know if I can help in any way."),
            listOf("Allah aap ko jald sehat de {n}. Apna khayal rakhein. 🙏", "Bohot dukh hua {n}. Aap aaram karein, kaam ki fikr na karein.")),
        Intent("price", null, Regex("price|pricing|\\bcost\\b|how much|\\brates?\\b|charges?|quote|budget|\\bfees?\\b|kitne|kitna|qeemat|kimat|paise|paisay", I),
            listOf("Thanks for asking, {n}! The price depends on the design and the number of revisions. Could you tell me what you need (size, details, deadline) so I can send you a quote?", "Hi {n}, I'd be happy to quote you. What type of design do you need, and when do you need it?", "Sure {n}! Send me the details of what you need and I'll get back to you with the price shortly."),
            listOf("Ji {n}, price kaam ki detail par depend karta hai. Aap bata dein kya design chahiye (size, deadline), main quote bhej deta hon.", "Zaroor {n}! Details bhej dein, main aap ko price bata deta hon.")),
        Intent("request", null, Regex("flyer|logo|banner|poster|brochure|branding|business card|invitation|graphic|design|thumbnail|\\bcover\\b|social media|\\bedit\\b|\\bbana(o|na|ana|dein|do)\\b|\\bbanwa", I),
            listOf("Yes, I can definitely help with that, {n}! Could you send me the details (text, photos, size and colours) so I can get started?", "Sure {n}! Please share any text, images or reference designs you have, and your deadline, and I'll get started.", "Happy to help, {n}. What is the design for, and when do you need it?"),
            listOf("Ji zaroor {n}! Details bhej dein (text, photos, size, colours), main start kar deta hon.", "Bilkul {n}, bata dein kis cheez ke liye chahiye aur kab tak chahiye.")),
        Intent("timeline", null, Regex("\\bwhen\\b|how long|deadline|\\bready\\b|status|\\bupdate\\b|\\bdone\\b|finished|\\bkab\\b|kitni der|abhi tak", I),
            listOf("Thanks for checking in, {n}. I'm working on it and will send you an update shortly.", "Hi {n}, I'll have it ready for you soon. I'll message you as soon as it's done.", "Almost there, {n}! I'll share it with you shortly."),
            listOf("Ji {n}, kaam chal raha hai, main jald update deta hon.", "Bas thori der {n}, tayyar hote hi aap ko bhej deta hon.")),
        Intent("payment", null, Regex("\\bpaid\\b|payment (sent|done)|sent (the )?(money|payment)|transferred|receipt|screenshot|invoice|\\bbank\\b|zelle|paypal|cash ?app|easypaisa|jazzcash", I),
            listOf("Thank you, {n}! I'll confirm the payment and get back to you shortly.", "Got it, {n}. Let me check my account and confirm.", "Thanks for the payment, {n}! I really appreciate it. 🙏"),
            listOf("Shukriya {n}! Main payment check karke confirm karta hon.", "Theek hai {n}, main account dekh leta hon aur bata deta hon.")),
        Intent("call", null, Regex("\\bcall\\b|\\bmeet\\b|zoom|whatsapp|voice note|video chat|phone number", I),
            listOf("Sure, {n}! What time works best for you?", "Happy to chat, {n}. When are you free?", "Of course {n}. Let me know a time that suits you."),
            listOf("Ji zaroor {n}, aap ko kis time theek rahega?", "Theek hai {n}, aap time bata dein.")),
        Intent("thanks", null, Regex("thank|thanks|\\bthx\\b|appreciate|shukriya|shukria|jazak|well done|great job|love it|looks great|perfect|congrat|mubarak|happy birthday", I),
            listOf("You're very welcome, {n}! Happy to help. 🙂", "My pleasure, {n}! Let me know if you need anything else.", "Thank you so much, {n}! I really appreciate it. 🙏"),
            listOf("Koi baat nahi {n}, mujhe khushi hui! 🙂", "Shukriya {n}! Aur kuch chahiye to zaroor bataiyega.")),
        Intent("available", null, Regex("\\bavailable\\b|are you there|are you busy|\\bonline\\b|\\bfree now\\b", I),
            listOf("Yes {n}, I'm here! How can I help?", "Hi {n}, I'm available. Tell me what you need.", "I'm around, {n}. What's up?"),
            listOf("Ji {n}, main yahin hon. Bataiye?", "Ji {n}, available hon, aap bata dein.")),
        Intent("greet", "Greeting", Regex("^\\s*(hi+|hello+|hey+|heya|yo|salam|assalam\\S*|aoa|good (morning|afternoon|evening))\\b|how are you|how r u|kaise ho|kese ho|kia haal|kya haal", I),
            listOf("Hi {n}! Good to hear from you. How can I help?", "Hello {n}, I hope you're doing well. What can I do for you?", "Hey {n}! How have you been?"),
            listOf("Walaikum Assalam {n}! Kaise hain aap?", "Hello {n}, kaise hain? Bataiye main kya madad kar sakta hon?")),
        Intent("ack", null, Regex("^\\s*(ok+|okay|k|sure|alright|yes|yeah|yep|noted|got it|fine|cool|sounds good|theek hai|ok ji|acha|achha)\\b", I),
            listOf("Great, {n}! Let me know if you need anything else.", "Perfect, thank you {n}!", "Sounds good, {n}. 👍"),
            listOf("Theek hai {n}, shukriya! 👍", "Ji {n}, koi aur cheez chahiye to bata dein."))
    )
    private val QUESTION = Intent("question", null, Regex("a^"),
        listOf("Good question, {n}! Let me check and get back to you shortly.", "Thanks for asking, {n}. Could you share a bit more detail so I can help properly?"),
        listOf("Ji {n}, main check karke bata deta hon.", "Thori detail aur bata dein {n}, phir main aap ki madad karta hon."))
    private val GEN_EN = listOf("Thanks for your message, {n}! Let me get back to you shortly.", "Hi {n}, thanks for reaching out. How can I help?", "I appreciate you messaging me, {n}. Could you tell me a bit more?")
    private val GEN_RU = listOf("Shukriya {n}, main jald reply karta hon.", "Ji {n}, bataiye main aap ki kya madad kar sakta hon?", "Aap thori detail bata dein {n}, main dekh leta hon.")
    private val FOLLOW_EN = listOf("Hi {n}, just following up on my last message. Did you get a chance to see it?", "Hey {n}, I hope you're doing well! Just checking in. Let me know if you need anything.", "Hi {n}, a quick reminder about my previous message. Happy to help with anything you need.")
    private val FOLLOW_RU = listOf("Assalam o Alaikum {n}, meri pichli message dekhi? Koi sawal ho to bata dein.", "Hello {n}, bas check kar raha tha, aap ko kisi cheez ki zaroorat to nahi?")

    fun replies(name: String, messages: List<Msg>, templates: List<Template>, s: Settings): Result {
        val nm = nameOf(name, s)
        val them = messages.filter { !it.fromMe }
        val last = messages.lastOrNull()
        val ru = isRU(them.takeLast(4).joinToString(" ") { it.text })
        val follow = last == null || last.fromMe || them.isEmpty()

        var intent: Intent? = null
        if (!follow && last != null) {
            intent = CHAT.firstOrNull { it.re.containsMatchIn(last.text) }
            if (intent == null) {
                val t3 = them.takeLast(3).joinToString(" . ") { it.text }
                intent = CHAT.firstOrNull { it.re.containsMatchIn(t3) }
            }
            if (intent == null && last.text.trim().endsWith("?")) intent = QUESTION
        }

        val out = ArrayList<String>()
        fun add(raw: String) {
            val t = withName(raw, nm).trim()
            if (t.isNotEmpty() && !out.contains(t)) out.add(t)
        }
        // Your own saved wording comes first when a template fits.
        val cat: String? = if (follow) "Follow-up" else intent?.cat
        if (cat != null) {
            val mine = templates.filter { it.use != "comment" && it.category == cat }.shuffled().firstOrNull()
            if (mine != null) add(fillTemplate(mine.body, name, s))
        }
        val found: Intent? = intent
        val lines: List<String> = when {
            follow -> if (ru) FOLLOW_RU else FOLLOW_EN
            found != null -> if (ru) found.ru else found.en
            else -> if (ru) GEN_RU else GEN_EN
        }
        lines.shuffled().forEach { add(it) }
        (if (ru) GEN_RU else GEN_EN).shuffled().forEach { add(it) }
        return Result(out.take(3), null)
    }

    /* ---------------- post comments ---------------- */
    private class Theme(val id: String, val react: String, val hint: List<String>, val re: Regex?, val c: List<String>)

    // Order matters: earlier topics win ties.
    private val THEMES = listOf(
        Theme("condolence", "care", listOf("rip", "condol", "sorry", "loss"),
            Regex("\\brip\\b|rest in (peace|power)|passed away|\\bdied\\b|\\bdeath\\b|funeral|condolence|gone too soon|in loving memory|memorial|obituary|burial|sad news|inna lillah|heaven gained|lost (my|our)", I),
            listOf("So sorry for your loss, {n}. Sending you and your family prayers and strength. 🙏", "Rest in peace. Thinking of you and your loved ones during this time. 🕊️", "My deepest condolences, {n}. May you find comfort in the love around you.")),
        Theme("sick", "care", listOf("well", "recover", "heal"),
            Regex("hospital|surgery|recover|get well|healing|cancer|\\bill\\b|illness|\\bsick\\b|prayers? (needed|please)|diagnos|chemo|\\bicu\\b", I),
            listOf("Praying for a quick recovery, {n}. Stay strong! 🙏", "Sending you healing thoughts and prayers, {n}. Get well soon.", "Wishing you strength and a speedy recovery. We're here for you. 💛")),
        Theme("birthday", "love", listOf("hbd", "birthday", "bday"),
            Regex("birthday|b-?day|\\bhbd\\b|turning \\d+|another year|born on", I),
            listOf("Happy Birthday, {n}! 🎉 Wishing you a wonderful day and a great year ahead.", "Happy Birthday! May this year bring you joy, health and blessings. 🎂", "Many happy returns, {n}! Enjoy your special day. 🥳")),
        Theme("wedding", "love", listOf("congrat"),
            Regex("wedding|married|\\bbride\\b|\\bgroom\\b|engaged|engagement|anniversary|\\bwife\\b|\\bhusband\\b|just said yes|mr\\.? (and|&) mrs", I),
            listOf("Congratulations, {n}! Wishing you a lifetime of love and happiness. 💍", "So happy for you both! God bless your marriage. ❤️", "Beautiful! Congratulations to you both, {n}. 🎉")),
        Theme("baby", "love", listOf("congrat"),
            Regex("newborn|new baby|baby (girl|boy)|pregnan|expecting|it'?s a (girl|boy)|welcome(d)? (our|my) (baby|son|daughter)|\\bbaby\\b", I),
            listOf("Congratulations, {n}! What a precious blessing. 👶❤️", "So happy for your family, {n}! God bless the little one.", "Welcome to the world, little one! Congratulations. 🥰")),
        Theme("achievement", "love", listOf("congrat"),
            Regex("graduat|congrat|promotion|promoted|award|winner|\\bwon\\b|\\bpassed\\b|certif|achievement|milestone|accomplish|new job|got the job|proud of|\\bdegree\\b|first place|champion", I),
            listOf("Congratulations, {n}! Well deserved. 🎉", "So proud of you, {n}! Keep shining. 👏", "Amazing achievement, {n}. Congratulations and best wishes! 🙌")),
        Theme("design", "love", listOf("great", "nice", "love", "beaut"),
            Regex("\\blogo\\b|flyer|poster|branding|graphic|illustration|artwork|\\bart\\b|painting|portrait|drawing|design|typography|mockup", I),
            listOf("Beautiful work, {n}! Love the creativity and the details. 👏", "Great design, {n}! Clean and eye-catching. 🔥", "Love the colours and the layout here. Really well done!")),
        Theme("food", "love", listOf("love", "nice", "great"),
            Regex("food|catering|dinner|lunch|breakfast|recipe|\\bcake\\b|delicious|cooking|\\bchef\\b|restaurant|\\bmeals?\\b|buffet|\\bdish(es)?\\b|pizza|\\brice\\b|\\bbbq\\b|dessert|bakery|tasty|yummy|\\bmenu\\b|kitchen|chafing|spread", I),
            listOf("That looks delicious, {n}! 😋", "The food looks amazing, great presentation! 👏", "Yum! Love the spread. Wishing you the best with this.")),
        Theme("faith", "love", listOf("amen", "bless", "pray"),
            Regex("\\bgod\\b|jesus|church|\\bpray|prayer|blessed|\\bamen\\b|faith|\\blord\\b|bible|scripture|sermon|worship|revival|ministry|praise|gospel|christ|hallelujah|psalm|testimony|testify|alhamdulillah|mashallah|subhanallah|ramadan|jummah|\\bdua\\b", I),
            listOf("Amen! God bless you, {n}. 🙏", "Blessings to you and everyone reading this. 🙌", "Thank you for sharing, {n}. Such a powerful reminder. 🙏")),
        Theme("business", "like", listOf("great", "nice", "love", "beaut"),
            Regex("grand opening|now open|new (business|product|collection|service|store|shop)|launch|\\bsale\\b|discount|% off|order now|dm (me )?for|promo|limited offer|book (now|today)|available now|\\bbrand\\b|our services|shop now|open for business", I),
            listOf("Looks great, {n}! Wishing you lots of success with this. 👏", "Congratulations on this, {n}! All the best with the business. 🙌", "Love what you're doing, {n}. Wishing you great success!")),
        Theme("event", "like", listOf("great", "nice", "love", "beaut"),
            Regex("register|registration|retreat|conference|summit|workshop|webinar|seminar|join us|\\blive\\b|tickets?|rsvp|save the date|\\bexpo\\b|concert|festival|\\bevent\\b|speaker", I),
            listOf("Sounds like a wonderful event, {n}! Wishing you a great turnout. 🙌", "Looks like a great one! All the best with the event, {n}.", "Thank you for sharing this, {n}. Praying for a blessed and successful event.")),
        Theme("travel", "wow", listOf("great", "nice", "love", "beaut"),
            Regex("travel|vacation|holiday|beach|\\btrip\\b|sunset|sunrise|mountain|\\bview\\b|resort|island|nature|flight|\\btour\\b|hiking|waterfall|\\blake\\b", I),
            listOf("What a beautiful place, {n}! 😍", "Stunning view! Enjoy every moment. 🌅", "Looks amazing, {n}! Thanks for sharing.")),
        Theme("family", "love", listOf("love", "beaut", "nice"),
            Regex("family|mother|\\bmom\\b|\\bmum\\b|father|\\bdad\\b|\\bson\\b|daughter|sister|brother|grandma|grandpa|\\bkids\\b|children|friends|besties|together", I),
            listOf("Beautiful family, {n}! God bless you all. ❤️", "Such a lovely photo, {n}! Love this. 😍", "Precious moments. Thanks for sharing, {n}! ❤️")),
        Theme("motivation", "like", listOf("great", "nice", "love", "beaut"),
            Regex("motivat|success|\\bquote\\b|mindset|hustle|inspir|never give up|believe in|dream|goals|grateful|gratitude|positive|keep going|hard work", I),
            listOf("So true, {n}. Thanks for the reminder! 💯", "Needed this today. Thank you for sharing! 🙏", "Powerful words, {n}. Keep inspiring us! 🙌")),
        Theme("funny", "haha", listOf("great", "nice", "love"),
            Regex("\\blol\\b|haha|funny|\\bjoke\\b|\\bmeme\\b|😂|🤣|hilarious|\\blmao\\b", I),
            listOf("😂😂 This made my day, {n}!", "Haha, too funny! 😄", "I can't stop laughing, {n}! 🤣")),
        Theme("pet", "love", listOf("love", "nice", "great"),
            Regex("\\bdog\\b|puppy|\\bcat\\b|kitten|\\bpet\\b", I),
            listOf("Aww, so cute! 😍", "What a sweetheart, {n}! ❤️", "Adorable! Thanks for sharing. 🐾"))
    )
    private val GENERIC = Theme("generic", "like", listOf("great", "nice", "love", "beaut"), null,
        listOf("Beautiful post, {n}! Thanks for sharing. 👏", "Love this, {n}! Wishing you all the best. 🙌", "Great post, {n}. Keep it up!"))

    /**
     * caption: the main post text; alts: Facebook's own photo descriptions; others: other people's comments
     * (each one is a vote for the mood of the majority).
     */
    fun comments(author: String, caption: String, alts: List<String>, others: List<String>, templates: List<Template>, s: Settings): Result {
        val altText = alts.joinToString(" . ")
        var theme: Theme = GENERIC
        var best = 1
        val scores = HashMap<String, Int>()
        for (th in THEMES) {
            val re = th.re ?: continue
            val sc = re.findAll(caption).count() * 3 + re.findAll(altText).count() * 2 + others.count { re.containsMatchIn(it) } * 2
            scores[th.id] = sc
            if (sc > best) { best = sc; theme = th }
        }
        if ((scores["condolence"] ?: 0) >= 3) theme = THEMES[0] // never send a cheerful comment under sad news

        val nm = nameOf(author, s)
        val out = ArrayList<String>()
        fun add(raw: String) {
            val t = withName(raw, nm).trim()
            if (t.isNotEmpty() && !out.contains(t)) out.add(t)
        }
        val mine = templates.filter { t ->
            t.use != "message" && theme.hint.any { h -> t.title.lowercase().contains(h) || t.shortcut.contains(h) }
        }.shuffled().firstOrNull()
        if (mine != null) add(fillTemplate(mine.body, author, s))
        theme.c.shuffled().forEach { add(it) }
        GENERIC.c.shuffled().forEach { add(it) }
        return Result(out.take(3), theme.react)
    }
}

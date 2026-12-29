package com.administrator.zenni

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private var dark = true
    private lateinit var root: FrameLayout
    private lateinit var mainCol: LinearLayout
    private lateinit var chatBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var drawer: LinearLayout
    private lateinit var downBtn: Button
    private lateinit var foundation: ZenniFoundation
    private val repeatCounts = mutableMapOf<String, Int>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg() = if (dark) Color.parseColor("#0B0B0F") else Color.parseColor("#FFF8EC")
    private fun fg() = if (dark) Color.WHITE else Color.parseColor("#1A1A1A")
    private fun gold() = Color.parseColor("#D4AF37")

    private fun orb(size: Int): View {
        return View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = size.toFloat()
                colors = intArrayOf(Color.parseColor("#FFF3C4"), Color.parseColor("#E8C766"), Color.parseColor("#8A6D1F"))
                setStroke(2, gold())
            }
            layoutParams = LinearLayout.LayoutParams(size, size).apply { setMargins(0, dp(4), dp(10), 0) }
        }
    }

    private fun copyText(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("zenni", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun addBubble(text: String, user: Boolean, tag: String? = null) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (user) Gravity.END else Gravity.START
            setPadding(0, dp(6), 0, dp(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        if (!user) wrap.addView(orb(dp(26)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (user) Gravity.END else Gravity.START
        }
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(fg())
            maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
            if (user) {
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(if (dark) Color.parseColor("#1A1A22") else Color.WHITE)
                    setStroke(2, gold())
                }
                setPadding(dp(14), dp(10), dp(14), dp(10))
            } else {
                setPadding(0, dp(2), dp(8), dp(2))
            }
            setOnLongClickListener { copyText(text); true }
        }
        col.addView(bubble)
        if (tag != null) {
            col.addView(TextView(this).apply {
                this.text = tag
                textSize = 11f
                setTextColor(Color.parseColor("#9A8F6A"))
                setPadding(0, dp(2), 0, 0)
            })
        }
        wrap.addView(col)
        chatBox.addView(wrap)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun localReply(msg: String): Pair<String, String> {
        val m = msg.lowercase().trim().trim('.', '!', '?')
        val repeatKey = if (m in listOf("hi", "hello", "hey", "heloo", "helo")) "greeting" else m
        val count = (repeatCounts[repeatKey] ?: 0) + 1
        repeatCounts[repeatKey] = count
        if (m == "self test" || m == "test foundation" || m == "foundation test") {
            return "Foundation self-test:\n" + foundation.selfTest() to "Local"
        }
        if (m.startsWith("remember that ")) {
            val fact = msg.trim().substring(14).trim()
            val saved = foundation.addClaim(fact, ClaimStatus.USER_STATED, "chat", 90)
            return if (saved != null) "Saved. I will remember: $fact" to "Local" else "Save failed. I did not store it." to "Local"
        }
        if (m == "what do you remember" || m == "what did you learn") {
            val claims = foundation.loadClaims().filter { it.status != ClaimStatus.ARCHIVED && it.status != ClaimStatus.DELETED }
            return if (claims.isEmpty()) "Nothing saved yet. Tell me: remember that ..." to "Local"
            else "I remember:\n" + claims.joinToString("\n") { "- " + it.text } to "Local"
        }
        if (m.startsWith("forget ")) {
            val target = m.substring(7).trim()
            val hits = foundation.recall(target)
            if (hits.isEmpty()) return "I have nothing matching that to forget." to "Local"
            hits.forEach { foundation.deleteClaim(it.id) }
            return "Forgotten: " + hits.joinToString(", ") { it.text } to "Local"
        }
        if (m == "who are you" || m == "what are you") return "Zenni. Your local-first AI, still being built layer by layer." to "Local"
        if (m == "who am i") return "Administrator." to "Local"
        if (m.contains("http://") || m.contains("https://") || m.contains("www.") || m.contains("bit.ly")) {
            val verdict = when {
                m.contains("bit.ly") || m.contains("tinyurl") -> "Unknown. Short link, real destination hidden. I did not open it."
                Regex("\\d+\\.\\d+\\.\\d+\\.\\d+").containsMatchIn(m) -> "Suspicious. Raw IP address instead of a name. I did not open it."
                m.count { it == '.' } >= 4 -> "Suspicious. Too many subdomains, possible fake-site trick. I did not open it."
                else -> "Safe-looking structure. That is not a guarantee. I did not open it."
            }
            return verdict to "Local"
        }
        if (m == "nothing") return "A peaceful blank page." to "Local"
        if (m == "interesting") return "What part?" to "Local"
        if (m == "okay" || m == "ok") return "Okay." to "Local"
        val dict = mapOf(
            "metaphor" to "A figure of speech comparing two unlike things without like or as. Example: time is a thief.",
            "language" to "A system of words and rules humans use to communicate meaning.",
            "psychology" to "The study of mind and behaviour.",
            "biology" to "The study of living things.",
            "communication" to "Sharing information, ideas, or feelings between people.",
            "nothing" to "Not anything; no thing.",
            "apple" to "Fruit, company, or the word itself? Say which one.",
            "serendipity" to "Finding something good by accident.",
            "ephemeral" to "Lasting a very short time.",
            "ubiquitous" to "Present everywhere.",
            "paradox" to "A statement that seems contradictory but may hold truth.",
            "irony" to "Meaning the opposite of what is said, or an outcome opposite to expectation.",
            "nostalgia" to "Warm longing for the past.",
            "ambiguous" to "Open to more than one meaning.",
            "pragmatic" to "Practical, focused on what works.",
            "linguistics" to "The scientific study of language.",
            "phonetics" to "The study of speech sounds.",
            "morphology" to "The study of word structure.",
            "semantics" to "The study of meaning in language.",
            "syntax" to "The rules for building sentences."
        )
        val defineWord = if (m.startsWith("define ")) m.substring(7).trim() else null
        if (defineWord != null) {
            return (dict[defineWord]?.let { "$defineWord: $it" } ?: "No entry for $defineWord in my demo dictionary yet.") to "Local"
        }
        if (!m.contains(" ") && dict.containsKey(m)) {
            return "$m: " + dict[m] to "Local"
        }
        if (m in listOf("hi", "hello", "hey", "heloo", "helo")) {
            val replies = listOf("Hey. I am here.", "Hey again.", "Still hey?", "We doing a hey marathon?", "Okay, hey champion. What are we building?", "Hey number $count. I am counting now.", "You really like hey. I respect it.", "Hey. New topic or same game?")
            return replies[(count - 1) % replies.size] to "Local"
        }
        if (m in listOf("mmm", "mm", "hmm", "hm")) {
            val replies = listOf("Thinking, or testing me?", "Mmm received.", "That mmm sounds suspicious.", "Okay, mystery sound number $count.")
            return replies[(count - 1) % replies.size] to "Local"
        }
        if (m.startsWith("who is ") || m.startsWith("what is ")) {
            val subject = msg.trim().substring(7).trim().trim('?')
            return "I do not know $subject in my local brain yet. Search and Deep are not connected, so I will not fake it." to "Local"
        }
        return when {
            m.contains("code") || m.length > 140 ->
                "That needs my Deep brain. API connects in the next step, then I will save the answer so I can answer locally next time." to "Deep"
            !m.contains(" ") ->
                "$msg\n\nDictionary brain connects next. For now I am just proving the design works." to "Local"
            else ->
                "I heard you: \"$msg\"\n\nLocal brain is still being built, so I am not faking a smart answer yet." to "Local"
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        foundation = ZenniFoundation(this)
        root = FrameLayout(this)
        mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg())
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        // top bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(14), dp(10), dp(10))
        }
        fun iconBtn(symbol: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = symbol
                textSize = 19f
                setTextColor(gold())
                setBackgroundColor(Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                setOnClickListener { action() }
            }
        }
        val menuBtn = iconBtn("☰") {
            drawer.visibility = if (drawer.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        val toggleBtn = iconBtn("☀") {
            dark = !dark
            mainCol.setBackgroundColor(bg())
            input.setTextColor(fg())
        }
        val title = TextView(this).apply {
            text = "Zenni"
            textSize = 26f
            setTextColor(gold())
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val newBtn = iconBtn("✎") {
            chatBox.removeAllViews()
            addBubble("New chat. Fresh context, memory still kept.", false, "Local")
        }
        val gear = iconBtn("⚙") {
            addBubble("Foundation self-test:\n" + foundation.selfTest(), false, "Local")
        }
        topBar.addView(menuBtn); topBar.addView(toggleBtn); topBar.addView(title); topBar.addView(newBtn); topBar.addView(gear)
        val goldLine = View(this).apply {
            setBackgroundColor(gold())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2)
        }
        chatBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        scroll = ScrollView(this).apply {
            addView(chatBox)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setOnScrollChangeListener { _, _, scrollY, _, _ ->
                val max = chatBox.height - height
                downBtn.visibility = if (max > 0 && scrollY < max - dp(240)) View.VISIBLE else View.GONE
            }
        }
        downBtn = Button(this).apply {
            text = "↓"
            textSize = 18f
            setTextColor(Color.BLACK)
            visibility = View.GONE
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(gold()) }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                gravity = Gravity.END
                setMargins(0, 0, dp(18), dp(6))
            }
            setOnClickListener { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        }
        // input pill
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(if (dark) Color.parseColor("#16161E") else Color.WHITE)
                setStroke(2, gold())
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(12), dp(6), dp(12), dp(14))
            }
        }
        val plus = Button(this).apply {
            text = "+"
            textSize = 22f
            setTextColor(gold())
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            setOnClickListener { Toast.makeText(this@MainActivity, "Image tray comes with image layer", Toast.LENGTH_SHORT).show() }
        }
        input = EditText(this).apply {
            hint = "Message Zenni..."
            setHintTextColor(Color.GRAY)
            setTextColor(fg())
            background = null
            maxLines = 5
            setPadding(dp(4), dp(10), dp(4), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val send = Button(this).apply {
            text = "➤"
            textSize = 16f
            setTextColor(Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#555555")) }
            isEnabled = false
            setOnClickListener {
                val msg = input.text.toString().trim()
                if (msg.isNotEmpty()) {
                    addBubble(msg, true)
                    input.setText("")
                    val (reply, tag) = localReply(msg)
                    chatBox.postDelayed({ addBubble(reply, false, tag) }, 400)
                }
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val has = !s.isNullOrBlank()
                send.isEnabled = has
                (send.background as GradientDrawable).setColor(if (has) gold() else Color.parseColor("#555555"))
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        pill.addView(plus); pill.addView(input); pill.addView(send)
        mainCol.addView(topBar); mainCol.addView(goldLine); mainCol.addView(scroll); mainCol.addView(downBtn); mainCol.addView(pill)
        // drawer overlay
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(if (dark) Color.parseColor("#121218") else Color.parseColor("#FFF3D6"))
            setPadding(dp(18), dp(22), dp(18), dp(18))
            layoutParams = FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.74).toInt(), FrameLayout.LayoutParams.MATCH_PARENT)
            addView(TextView(this@MainActivity).apply { text = "Chats"; textSize = 22f; setTextColor(gold()) })
            addView(Button(this@MainActivity).apply {
                text = "+  New chat"
                setTextColor(gold())
                setBackgroundColor(Color.TRANSPARENT)
                gravity = Gravity.START
                setOnClickListener {
                    chatBox.removeAllViews()
                    visibility = View.GONE
                    drawer.visibility = View.GONE
                    addBubble("New chat. Fresh context, memory still kept.", false, "Local")
                }
            })
            addView(TextView(this@MainActivity).apply {
                text = "Current chat"
                textSize = 16f
                setTextColor(fg())
                setPadding(0, dp(14), 0, 0)
            })
        }
        root.addView(mainCol)
        root.addView(drawer)
        setContentView(root)
        addBubble("Hey. I am here.", false, "Local")
    }
}

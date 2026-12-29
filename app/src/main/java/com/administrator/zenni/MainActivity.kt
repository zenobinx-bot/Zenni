package com.administrator.zenni

import android.app.Activity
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
    private lateinit var root: LinearLayout
    private lateinit var chatBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var emptyText: TextView
    private lateinit var title: TextView
    private lateinit var input: EditText
    private lateinit var tray: LinearLayout
    private lateinit var foundation: ZenniFoundation
    private lateinit var pill: LinearLayout
    private val repeatCounts = mutableMapOf<String, Int>()

    private fun bg() = if (dark) Color.parseColor("#0B0B0F") else Color.parseColor("#FFF8EC")
    private fun fg() = if (dark) Color.WHITE else Color.parseColor("#1A1A1A")
    private fun gold() = Color.parseColor("#D4AF37")

    private fun bubbleBg(user: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = 36f
            if (user) {
                setColor(if (dark) Color.parseColor("#1A1A22") else Color.WHITE)
                setStroke(2, gold())
            } else {
                setColor(if (dark) Color.parseColor("#22222B") else Color.parseColor("#F1E7D0"))
            }
        }
    }

    private fun addBubble(text: String, user: Boolean, tag: String? = null) {
        emptyText.visibility = View.GONE
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (user) Gravity.END else Gravity.START
            setPadding(0, 10, 0, 10)
        }
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 17f
            setTextColor(fg())
            if (user) background = bubbleBg(true)
            setPadding(if (user) 36 else 8, 26, 36, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (user) gravity = Gravity.END }
        }
        wrap.addView(bubble)
        if (tag != null) {
            wrap.addView(TextView(this).apply {
                this.text = " $tag"
                textSize = 12f
                setTextColor(Color.GRAY)
                setPadding(16, 6, 16, 0)
            })
        }
        chatBox.addView(wrap)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun localReply(msg: String): Pair<String, String> {
        val m = msg.lowercase().trim().trim('.', '!', '?')
        val count = (repeatCounts[m] ?: 0) + 1
        repeatCounts[m] = count
        if (m == "self test" || m == "test foundation" || m == "foundation test") {
            return "Foundation self-test:\n" + foundation.selfTest() to "Local"
        }
        // memory commands using foundation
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
        // link check, local only, never opens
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
        // dictionary: single content word or define X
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
            val replies = listOf(
                "Hey. I am here.",
                "Hey again.",
                "Still hey?",
                "We doing a hey marathon?",
                "Okay, hey champion. What are we building?",
                "Hey number $count. I am counting now.",
                "You really like hey. I respect it.",
                "Hey. New topic or same game?"
            )
            return replies[(count - 1) % replies.size] to "Local"
        }
        if (m in listOf("mmm", "mm", "hmm", "hm")) {
            val replies = listOf("Thinking, or testing me?", "Mmm received.", "That mmm sounds suspicious.", "Okay, mystery sound number $count.")
            return replies[(count - 1) % replies.size] to "Local"
        }
        if (m == "nothing") return "A peaceful blank page." to "Local"
        if (m == "interesting") return "What part?" to "Local"
        if (m == "okay" || m == "ok") return "Okay." to "Local"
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
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg())
        }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 36, 24, 20)
        }
        val toggleBtn = Button(this).apply {
            text = "☀"
            setTextColor(gold())
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 22f
            setOnClickListener {
                dark = !dark
                text = if (dark) "☀" else "☾"
                root.setBackgroundColor(bg())
                input.setTextColor(fg())
            }
        }
        title = TextView(this).apply {
            text = "Zenni"
            textSize = 28f
            setTextColor(gold())
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val gear = Button(this).apply {
            text = "⚙"
            setTextColor(gold())
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 22f
            setOnClickListener {
                addBubble("Foundation self-test:\n" + foundation.selfTest(), false, "Local")
            }
        }
        topBar.addView(toggleBtn); topBar.addView(title); topBar.addView(gear)
        val goldLine = View(this).apply {
            setBackgroundColor(gold())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 3)
        }
        chatBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
        }
        emptyText = TextView(this).apply {
            text = "\n\n\nZenni"
            textSize = 42f
            setTextColor(gold())
            gravity = Gravity.CENTER
        }
        chatBox.addView(emptyText)
        scroll = ScrollView(this).apply {
            addView(chatBox)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        tray = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(32, 12, 32, 12)
        }
        pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(12, 8, 12, 8)
            background = GradientDrawable().apply {
                cornerRadius = 72f
                setColor(if (dark) Color.parseColor("#16161E") else Color.WHITE)
                setStroke(2, gold())
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(24, 12, 24, 28)
            }
        }
        val bottom = pill
        val plus = Button(this).apply {
            text = "+"
            textSize = 24f
            setTextColor(gold())
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(92, 92)
            setOnClickListener {
                tray.visibility = if (tray.visibility == View.GONE) View.VISIBLE else View.GONE
            }
        }
        input = EditText(this).apply {
            hint = "Message Zenni..."
            setHintTextColor(Color.GRAY)
            setTextColor(fg())
            background = null
            isSingleLine = false
            maxLines = 5
            setPadding(8, 24, 8, 24)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val send = Button(this).apply {
            text = "➤"
            setTextColor(Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(92, 92)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#555555"))
            }
            isEnabled = false
            setOnClickListener {
                val msg = input.text.toString().trim()
                if (msg.isNotEmpty()) {
                    addBubble(msg, true)
                    input.setText("")
                    val (reply, tag) = localReply(msg)
                    chatBox.postDelayed({ addBubble(reply, false, tag) }, 500)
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
        bottom.addView(plus); bottom.addView(input); bottom.addView(send)
        root.addView(topBar); root.addView(goldLine)
        root.addView(scroll); root.addView(tray); root.addView(bottom)
        setContentView(root)
    }
}

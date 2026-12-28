package com.administrator.【entity-zenni¦canonical_name=Zenni】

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
    private lateinit var toggleBtn: Button
    private lateinit var input: EditText
    private lateinit var tray: LinearLayout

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
            background = bubbleBg(user)
            setPadding(36, 26, 36, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (user) gravity = Gravity.END }
        }
        wrap.addView(bubble)
        if (tag != null) {
            wrap.addView(TextView(this).apply {
                this.text = "【entity-Zenni¦canonical_name=Zenni】 • $tag"
                textSize = 12f
                setTextColor(Color.GRAY)
                setPadding(16, 6, 16, 0)
            })
        }
        chatBox.addView(wrap)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun localReply(msg: String): Pair<String, String> {
        val m = msg.lowercase().trim()
        return when {
            m in listOf("hi", "hello", "hey", "heloo", "helo") ->
                "Hey. I'm here. Ask me something, or give me one word for its meaning." to "Local"
            m.contains("code") || m.length > 140 ->
                "That needs my Deep brain. API connects in the next step, then I'll save the answer so I can answer locally next time." to "Deep"
            !m.contains(" ") ->
                "$msg\n\nDictionary brain connects next. For now I'm just proving the design works." to "Local"
            else ->
                "I heard you: \"$msg\"\n\nLocal brain is still being built, so I'm not faking a smart answer yet." to "Local"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg())
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 36, 24, 20)
        }
        toggleBtn = Button(this).apply {
            text = "☀"
            setTextColor(gold())
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 22f
            setOnClickListener {
                dark = !dark
                text = if (dark) "☀" else "☾"
                root.setBackgroundColor(bg())
                title.setTextColor(gold())
                emptyText.setTextColor(gold())
                input.setTextColor(fg())
                Toast.makeText(this@MainActivity,
                    if (dark) "Dark mode" else "Light mode", Toast.LENGTH_SHORT).show()
            }
        }
        title = TextView(this).apply {
            text = "Zenni"
            textSize = 28f
            setTextColor(gold())
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val gear = Button(this).apply {
            text = "⚙"
            setTextColor(gold())
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 22f
            setOnClickListener {
                Toast.makeText(this@MainActivity,
                    "Settings: API key + usage comes with Deep brain",
                    Toast.LENGTH_LONG).show()
            }
        }
        topBar.addView(toggleBtn); topBar.addView(title); topBar.addView(gear)

        val goldLine = View(this).apply {
            setBackgroundColor(gold())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 3)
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
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        tray = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(32, 24, 32, 24)
            addView(TextView(this@MainActivity).apply {
                text = "Image tray\nReal gallery picker connects in the image step. Max 9 images."
                setTextColor(Color.GRAY)
                textSize = 15f
            })
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 16, 20, 28)
        }
        val plus = Button(this).apply {
            text = "+"
            textSize = 24f
            setTextColor(gold())
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                tray.visibility =
                    if (tray.visibility == View.GONE) View.VISIBLE else View.GONE
            }
        }
        input = EditText(this).apply {
            hint = "Message 【entity-Zenni¦canonical_name=Zenni】..."
            setHintTextColor(Color.GRAY)
            setTextColor(fg())
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val send = Button(this).apply {
            text = "➤"
            setTextColor(Color.BLACK)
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
                (send.background as GradientDrawable).setColor(
                    if (has) gold() else Color.parseColor("#555555"))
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

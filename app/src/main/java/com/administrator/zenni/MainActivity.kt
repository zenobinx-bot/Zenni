package com.administrator.zenni

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            setPadding(40, 60, 40, 40)
        }

        val title = TextView(this).apply {
            text = "Zenni"
            textSize = 32f
            setTextColor(Color.parseColor("#D4AF37"))
            gravity = Gravity.CENTER
        }

        val chat = TextView(this).apply {
            text = "\nZenni is alive.\n\nStep 1 test build working."
            textSize = 18f
            setTextColor(Color.WHITE)
        }

        val scroll = ScrollView(this).apply {
            addView(chat)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val input = EditText(this).apply {
            hint = "Message Zenni..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }

        val send = Button(this).apply {
            text = "Send"
            setOnClickListener {
                val msg = input.text.toString().trim()
                if (msg.isNotEmpty()) {
                    chat.append("\n\nYou: $msg\n\nZenni: I heard you. Brain connects in Step 2.")
                    input.setText("")
                    scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
                }
            }
        }

        inputRow.addView(input)
        inputRow.addView(send)
        root.addView(title)
        root.addView(scroll)
        root.addView(inputRow)
        setContentView(root)
    }
}

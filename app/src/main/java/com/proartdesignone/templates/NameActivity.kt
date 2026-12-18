package com.proartdesignone.templates

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** A tiny dialog to type the name of the person you are chatting with (used when it cannot be detected). */
class NameActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(pad, pad, pad, pad)

        val title = TextView(this)
        title.text = "Name to use in the message"
        title.textSize = 17f
        title.setTextColor(Color.parseColor("#15171c"))
        box.addView(title)

        val hint = TextView(this)
        hint.text = "Used for {Name} in your templates. Leave empty to remove the name."
        hint.textSize = 13f
        hint.setTextColor(Color.parseColor("#667085"))
        hint.setPadding(0, pad / 3, 0, pad / 2)
        box.addView(hint)

        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        input.setText(HelperService.manualName)
        input.setSelection(input.text.length)
        input.hint = "e.g. Latoya Edwards"
        box.addView(input)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.END
        row.setPadding(0, pad / 2, 0, 0)

        val cancel = TextView(this)
        cancel.text = "Cancel"
        cancel.textSize = 15f
        cancel.setPadding(pad, pad / 2, pad, pad / 2)
        cancel.setOnClickListener { finish() }
        row.addView(cancel)

        val ok = TextView(this)
        ok.text = "Use this name"
        ok.textSize = 15f
        ok.setTextColor(Color.parseColor("#b9840d"))
        ok.setPadding(pad, pad / 2, pad, pad / 2)
        ok.setOnClickListener {
            HelperService.manualName = input.text.toString().trim()
            HelperService.manualAt = System.currentTimeMillis()
            finish()
        }
        row.addView(ok)
        box.addView(row)
        setContentView(box)
    }
}

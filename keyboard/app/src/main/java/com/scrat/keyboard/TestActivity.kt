package com.scrat.keyboard

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout

/** Bare text field for the CI emulator test; logs every change as "TLTEST text=[...]". */
class TestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            privateImeOptions = "tapline.selftest"
            hint = "Type here"
            textSize = 20f
            gravity = Gravity.TOP
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { Log.i("TLTEST", "text=[$s]") }
            })
        }
        setContentView(LinearLayout(this).apply {
            setPadding(40, 160, 40, 40)
            addView(et, LinearLayout.LayoutParams(-1, 400))
        })
        et.requestFocus()
        editText = et
    }

    private var editText: EditText? = null

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        val et = editText ?: return
        if (hasFocus) et.post {
            et.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            Log.i("TLTEST", "asked for keyboard")
        }
    }
}

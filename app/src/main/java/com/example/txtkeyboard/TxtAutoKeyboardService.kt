package com.example.txtkeyboard

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class TxtAutoKeyboardService : InputMethodService() {

    private var tvStatus: TextView? = null
    private var btnShift: Button? = null
    private var btnNumToggle: Button? = null

    private var isShifted = false
    private var isNumberMode = false
    private val letterButtons = mutableListOf<Button>()

    private val row1Letters = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P")
    private val row2Letters = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")
    private val row3Letters = listOf("Z", "X", "C", "V", "B", "N", "M")

    private val row1Numbers = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    private val row2Numbers = listOf("@", "#", "$", "_", "&", "-", "+", "(", ")")
    private val row3Numbers = listOf("*", "\"", "'", ":", ";", "!", "?")

    companion object {
        private val messageQueue = ArrayDeque<String>()
        private var activeService: TxtAutoKeyboardService? = null

        fun replaceQueue(lines: List<String>) {
            messageQueue.clear()
            messageQueue.addAll(lines)
            activeService?.updateStatusText()
        }

        fun clearQueue() {
            messageQueue.clear()
            activeService?.updateStatusText()
        }
    }

    override fun onCreateInputView(): View {
        activeService = this
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)

        tvStatus = view.findViewById(R.id.tv_status)
        btnShift = view.findViewById(R.id.btn_shift)
        btnNumToggle = view.findViewById(R.id.btn_num_toggle)

        val btnUploadTxt: Button = view.findViewById(R.id.btn_upload_txt)
        val btnClearTxt: Button = view.findViewById(R.id.btn_clear_txt)
        val btnBackspace: Button = view.findViewById(R.id.btn_backspace)
        val btnSpace: Button = view.findViewById(R.id.btn_space)
        val btnEnter: Button = view.findViewById(R.id.btn_enter)

        val row1: LinearLayout = view.findViewById(R.id.row_qwerty_1)
        val row2: LinearLayout = view.findViewById(R.id.row_qwerty_2)
        val row3: LinearLayout = view.findViewById(R.id.row_z_to_m)

        populateRow(row1, row1Letters)
        populateRow(row2, row2Letters)
        populateRow(row3, row3Letters)
        refreshKeyLabels()

        btnUploadTxt.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }

        btnClearTxt.setOnClickListener {
            clearQueue()
        }

        btnShift?.setOnClickListener {
            if (!isNumberMode) {
                isShifted = !isShifted
                refreshKeyLabels()
            }
        }

        btnNumToggle?.setOnClickListener {
            isNumberMode = !isNumberMode
            isShifted = false
            btnNumToggle?.text = if (isNumberMode) "ABC" else "123"
            refreshKeyLabels()
        }

        btnBackspace.setOnClickListener {
            val ic = currentInputConnection ?: return@setOnClickListener
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        }

        btnSpace.setOnClickListener {
            handleSpacePress()
        }

        btnEnter.setOnClickListener {
            sendEnterOrAction()
        }

        updateStatusText()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        activeService = this
        updateStatusText()
    }

    override fun onDestroy() {
        if (activeService === this) {
            activeService = null
        }
        super.onDestroy()
    }

    private fun populateRow(container: LinearLayout, labels: List<String>) {
        container.removeAllViews()
        for (label in labels) {
            val btn = Button(this).apply {
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#27272A"))
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    dpToPx(44),
                    1f
                ).apply {
                    setMargins(dpToPx(2), 0, dpToPx(2), 0)
                }
                setOnClickListener {
                    val outChar = currentTextForKey(label)
                    currentInputConnection?.commitText(outChar, 1)
                    if (!isNumberMode && isShifted) {
                        isShifted = false
                        refreshKeyLabels()
                    }
                }
            }
            letterButtons.add(btn)
            container.addView(btn)
        }
    }

    private fun refreshKeyLabels() {
        val allRows = listOf(
            if (isNumberMode) row1Numbers else row1Letters,
            if (isNumberMode) row2Numbers else row2Letters,
            if (isNumberMode) row3Numbers else row3Letters
        )
        val flat = allRows.flatten()
        for (i in 0 until minOf(letterButtons.size, flat.size)) {
            letterButtons[i].text = currentTextForKey(flat[i])
        }
        btnShift?.setBackgroundColor(
            Color.parseColor(if (isShifted) "#2563EB" else "#27272A")
        )
    }

    private fun currentTextForKey(base: String): String {
        if (isNumberMode) return base
        return if (isShifted) base.uppercase() else base.lowercase()
    }

    private fun handleSpacePress() {
        val ic = currentInputConnection ?: return
        if (messageQueue.isNotEmpty()) {
            val nextMsg = messageQueue.removeFirst()
            ic.commitText(nextMsg, 1)
            sendEnterOrAction()
            updateStatusText()
        } else {
            ic.commitText(" ", 1)
        }
    }

    private fun sendEnterOrAction() {
        val ic = currentInputConnection ?: return
        val editorInfo = currentInputEditorInfo
        val actionId = editorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: 0
        if (actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(actionId)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    private fun updateStatusText() {
        val count = messageQueue.size
        tvStatus?.text = if (count > 0) {
            "TXT: $count bache (Space = Next+Send)"
        } else {
            "TXT: 0 msgs (Normal Space)"
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }
}

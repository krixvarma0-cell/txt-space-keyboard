package com.example.txtkeyboard

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {

    private lateinit var statusTv: TextView
    private val REQ_TXT = 101
    private val REQ_BG = 102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F172A"))
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 64)
        }

        // Header
        val title = TextView(this).apply {
            text = "TXT SPACE KEYBOARD V3"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00F5D4"))
            gravity = Gravity.CENTER
        }
        val sub = TextView(this).apply {
            text = "Zero-Lag • Anti-Ban • Custom BG Studio"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 20)
        }
        layout.addView(title)
        layout.addView(sub)

        statusTv = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(20, 16, 20, 16)
            gravity = Gravity.CENTER
        }
        layout.addView(statusTv)

        fun sectionHeader(text: String) {
            layout.addView(TextView(this).apply {
                this.text = text
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#38BDF8"))
                setPadding(0, 28, 0, 10)
            })
        }

        fun addButton(
            text: String,
            bgColor: Int = 0xFF1E293B.toInt(),
            textColor: Int = Color.WHITE,
            onClick: () -> Unit
        ) {
            val b = Button(this).apply {
                this.text = text
                textSize = 14f
                isAllCaps = false
                setTextColor(textColor)
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = 12f
                    setStroke(2, 0xFF334155.toInt())
                }
                setOnClickListener { onClick() }
            }
            layout.addView(b, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 102
            ).apply { setMargins(0, 6, 0, 6) })
        }

        // 1. Keyboard Setup
        sectionHeader("1. Keyboard Setup")
        addButton("⌨️ Keyboard Enable करें") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        addButton("🔄 Keyboard Select करें") {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        // 2. TXT Queue Manager
        sectionHeader("2. TXT Queue Manager")
        addButton("📂 TXT File चुनें", 0xFF0EA5E9.toInt(), Color.WHITE) {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "text/plain"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            startActivityForResult(Intent.createChooser(intent, "TXT File चुनें"), REQ_TXT)
        }

        addButton("📋 Clipboard से TXT Load करें", 0xFF10B981.toInt(), Color.WHITE) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            val lines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) {
                Toast.makeText(this, "Clipboard खाली है!", Toast.LENGTH_SHORT).show()
            } else {
                TxtAutoKeyboardService.replaceQueue(lines)
                File(filesDir, "queue.txt").writeText(lines.joinToString("\n"))
                updateStatus()
                Toast.makeText(this, "📋 ${lines.size} lines loaded!", Toast.LENGTH_SHORT).show()
            }
        }

        addButton("🔀 Queue Shuffle करें") {
            val cur = TxtAutoKeyboardService.getQueue().toMutableList()
            if (cur.isEmpty()) {
                val f = File(filesDir, "queue.txt")
                if (f.exists()) {
                    cur.addAll(f.readLines().map { it.trim() }.filter { it.isNotEmpty() })
                }
            }
            if (cur.isNotEmpty()) {
                cur.shuffle()
                TxtAutoKeyboardService.replaceQueue(cur)
                File(filesDir, "queue.txt").writeText(cur.joinToString("\n"))
                updateStatus()
                Toast.makeText(this, "🔀 Shuffled ${cur.size} lines!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Queue खाली है!", Toast.LENGTH_SHORT).show()
            }
        }

        addButton("🧹 Queue Clear करें", 0xFF991B1B.toInt(), Color.WHITE) {
            TxtAutoKeyboardService.replaceQueue(emptyList())
            val f = File(filesDir, "queue.txt")
            if (f.exists()) f.delete()
            updateStatus()
            Toast.makeText(this, "Queue Cleared!", Toast.LENGTH_SHORT).show()
        }

        // 3. Stealth & Anti-Ban
        sectionHeader("3. Stealth & Anti-Ban Toggles")
        addButton("🛡️ Anti-Ban Ghost: ${if (prefs.getBoolean("antiban", true)) "ON ✅" else "OFF ❌"}") {
            val cur = prefs.getBoolean("antiban", true)
            prefs.edit().putBoolean("antiban", !cur).apply()
            recreate()
        }
        addButton("🔁 Loop Mode: ${if (prefs.getBoolean("loop_mode", false)) "ON ✅" else "OFF ❌"}") {
            val cur = prefs.getBoolean("loop_mode", false)
            prefs.edit().putBoolean("loop_mode", !cur).apply()
            recreate()
        }
        addButton("👻 Human Ghost Jitter: ${if (prefs.getBoolean("jitter", true)) "ON ✅" else "OFF ❌"}") {
            val cur = prefs.getBoolean("jitter", true)
            prefs.edit().putBoolean("jitter", !cur).apply()
            recreate()
        }
        addButton("🔥 Burst Instant Mode: ${if (prefs.getBoolean("burst_mode", false)) "ON ✅" else "OFF ❌"}") {
            val cur = prefs.getBoolean("burst_mode", false)
            prefs.edit().putBoolean("burst_mode", !cur).apply()
            recreate()
        }
        addButton("🧼 Auto-Clear Input Box: ${if (prefs.getBoolean("clear_before_type", true)) "ON ✅" else "OFF ❌"}") {
            val cur = prefs.getBoolean("clear_before_type", true)
            prefs.edit().putBoolean("clear_before_type", !cur).apply()
            recreate()
        }
        addButton("🔢 Permanent 1-0 Row: ${if (prefs.getBoolean("permanent_num_row", true)) "ON ✅" else "OFF ❌"}") {
            val cur = prefs.getBoolean("permanent_num_row", true)
            prefs.edit().putBoolean("permanent_num_row", !cur).apply()
            recreate()
        }
        addButton("📳 Haptic Vibration: ${if (prefs.getBoolean("haptic", true)) "ON ✅" else "OFF ❌"}") {
            val cur = prefs.getBoolean("haptic", true)
            prefs.edit().putBoolean("haptic", !cur).apply()
            recreate()
        }
        addButton("⚡ TURBO SPEED (6ms + Burst OFF)", 0xFFE11D48.toInt(), Color.WHITE) {
            prefs.edit()
                .putInt("speed_ms", 6)
                .putInt("send_delay_ms", 180)
                .putBoolean("jitter", true)
                .putBoolean("burst_mode", false)
                .apply()
            Toast.makeText(this, "⚡ Turbo 6ms Set!", Toast.LENGTH_SHORT).show()
        }

        // 4. Custom BG
        sectionHeader("4. Custom Keyboard Wallpaper")
        addButton("🖼️ Gallery से Background Image चुनें", 0xFF7C3AED.toInt(), Color.WHITE) {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            startActivityForResult(Intent.createChooser(intent, "Background Image चुनें"), REQ_BG)
        }
        addButton("❌ Custom Background हटाएं", 0xFF475569.toInt(), Color.WHITE) {
            val f = File(filesDir, "keyboard_bg.img")
            if (f.exists()) f.delete()
            Toast.makeText(this, "Custom BG Removed!", Toast.LENGTH_SHORT).show()
        }

        // 5. Themes
        sectionHeader("5. Akaza Theme Studio")
        val themeNames = listOf(
            "Clean White", "Akaza Crimson", "Slate Emerald",
            "Brushed Titanium", "Classic Blue", "Glass Mesh", "Cyber Neon"
        )
        for (i in themeNames.indices) {
            addButton("🎨 ${themeNames[i]}") {
                prefs.edit().putInt("theme_index", i).apply()
                Toast.makeText(this, "${themeNames[i]} Selected", Toast.LENGTH_SHORT).show()
            }
        }

        // 6. Lighting & Border
        sectionHeader("6. Lighting, Border & Opacity Sliders")
        val lights = listOf("None", "Soft Glow", "Neon Edge")
        for (i in lights.indices) {
            addButton("✨ Lighting: ${lights[i]}") {
                prefs.edit().putInt("lighting_effect", i).apply()
                Toast.makeText(this, "Lighting: ${lights[i]}", Toast.LENGTH_SHORT).show()
            }
        }
        val borders = listOf("No Border", "Minimal", "Soft", "Custom")
        for (i in borders.indices) {
            addButton("📏 Border: ${borders[i]}") {
                prefs.edit().putInt("border_style", i).apply()
                Toast.makeText(this, "Border: ${borders[i]}", Toast.LENGTH_SHORT).show()
            }
        }

        fun addSlider(label: String, max: Int, default: Int, onChange: (Int) -> Unit) {
            val tv = TextView(this).apply {
                text = "$label: $default"
                setTextColor(Color.WHITE)
                setPadding(0, 16, 0, 4)
            }
            val sb = SeekBar(this).apply {
                this.max = max
                progress = default
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        tv.text = "$label: $progress"
                        onChange(progress)
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }
            layout.addView(tv)
            layout.addView(sb)
        }

        addSlider("Key Cap Opacity (%)", 100, prefs.getInt("key_opacity", 92)) {
            prefs.edit().putInt("key_opacity", it).apply()
        }
        addSlider("Keyboard BG Opacity (%)", 100, prefs.getInt("bg_opacity", 95)) {
            prefs.edit().putInt("bg_opacity", it).apply()
        }
        addSlider("Key Corner Radius (dp)", 22, prefs.getFloat("corner_radius", 10f).toInt()) {
            prefs.edit().putFloat("corner_radius", it.toFloat()).apply()
        }
        addSlider("Typing Speed ms (कम = तेज़)", 120, prefs.getInt("speed_ms", 28)) {
            prefs.edit().putInt("speed_ms", it.coerceAtLeast(4)).apply()
        }
        addSlider("Auto Send Gap ms", 2000, prefs.getInt("send_delay_ms", 300)) {
            prefs.edit().putInt("send_delay_ms", it).apply()
        }

        // 7. Approval Reset
        sectionHeader("7. Approval & Security")
        addButton("🔄 Approval Reset (Lock Test)", 0xFF7C2D12.toInt(), Color.WHITE) {
            prefs.edit().putBoolean("approved", false).apply()
            Toast.makeText(this, "🔒 Keyboard Locked again!", Toast.LENGTH_SHORT).show()
        }

        scroll.addView(layout)
        setContentView(scroll)
        updateStatus()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return

        if (requestCode == REQ_TXT) {
            try {
                val lines = contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.useLines { seq ->
                        seq.map { it.trim() }.filter { it.isNotEmpty() }.toList()
                    } ?: emptyList()

                TxtAutoKeyboardService.replaceQueue(lines)
                File(filesDir, "queue.txt").writeText(lines.joinToString("\n"))
                getSharedPreferences("krix", MODE_PRIVATE)
                    .edit().putString("path", uri.toString()).apply()

                updateStatus()
                Toast.makeText(this, "✅ ${lines.size} lines loaded!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "File read error", Toast.LENGTH_SHORT).show()
            }
        } else if (requestCode == REQ_BG) {
            try {
                val outFile = File(filesDir, "keyboard_bg.img")
                contentResolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                Toast.makeText(this, "🖼️ Custom Background Set!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Background load error!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateStatus() {
        val queueSize = TxtAutoKeyboardService.getQueue().size
        val fileLines = File(filesDir, "queue.txt").let { f ->
            if (f.exists()) f.readLines().count { it.trim().isNotEmpty() } else 0
        }
        val count = if (queueSize > 0) queueSize else fileLines
        statusTv.text = "📦 Queue: $count msgs\n💡 SPACE दबाएं = Auto Type & Send\n⚡ Hold = Stealth Panel | 🔒 Lock: Panel → Lock"
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }
}

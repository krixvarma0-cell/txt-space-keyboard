package com.example.txtkeyboard

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : AppCompatActivity() {

    private lateinit var tvInfo: TextView
    private lateinit var tvSpeed: TextView

    private val pickTxtLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            loadMessagesFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvInfo = findViewById(R.id.tv_info)
        tvSpeed = findViewById(R.id.tv_speed_value)
        val btnPickFile: Button = findViewById(R.id.btn_pick_file)
        val btnOpenIme: Button = findViewById(R.id.btn_open_ime)
        val seekSpeed: SeekBar = findViewById(R.id.seekBar_speed)

        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val savedSpeed = prefs.getInt("speed_ms", 80)
        seekSpeed.progress = 200 - savedSpeed
        updateSpeedText(savedSpeed)

        seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val delayMs = (200 - progress).coerceIn(20, 200)
                if (fromUser) {
                    prefs.edit().putInt("speed_ms", delayMs).apply()
                }
                updateSpeedText(delayMs)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnPickFile.setOnClickListener {
            pickTxtLauncher.launch(arrayOf("text/plain"))
        }

        btnOpenIme.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
    }

    private fun updateSpeedText(delayMs: Int) {
        val label = when {
            delayMs <= 40 -> "Fast"
            delayMs <= 90 -> "Normal"
            else -> "Slow"
        }
        tvSpeed.text = "Speed: $label (${delayMs}ms)"
    }

    private fun loadMessagesFromUri(uri: Uri) {
        val lines = mutableListOf<String>()
        contentResolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream)).use { reader ->
                reader.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { lines.add(it) }
            }
        }
        TxtAutoKeyboardService.replaceQueue(lines)
        tvInfo.text = "${lines.size} messages load ho gaye!"
    }
}

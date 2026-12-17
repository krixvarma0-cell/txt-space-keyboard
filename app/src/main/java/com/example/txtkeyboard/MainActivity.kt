package com.example.txtkeyboard

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : AppCompatActivity() {

    private lateinit var tvInfo: TextView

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
        val btnPickFile: Button = findViewById(R.id.btn_pick_file)
        val btnOpenIme: Button = findViewById(R.id.btn_open_ime)

        btnPickFile.setOnClickListener {
            pickTxtLauncher.launch(arrayOf("text/plain"))
        }

        btnOpenIme.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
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

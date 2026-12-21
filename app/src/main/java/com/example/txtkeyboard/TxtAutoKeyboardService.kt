package com.example.txtkeyboard;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;

public class TxtKeyboardService extends InputMethodService {

    private ArrayList<String> lines = new ArrayList<>();
    private int currentIndex = 0;
    private boolean autoSending = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable sendRunnable;
    private TextView tvStatus;
    private Button btnTxt, btnSpace, btnClear;

    @Override
    public View onCreateInputView() {
        View root = getLayoutInflater().inflate(R.layout.keyboard_view, null);

        btnTxt = root.findViewById(R.id.btn_upload_txt);
        btnSpace = root.findViewById(R.id.btn_space);
        btnClear = root.findViewById(R.id.btn_clear_txt);
        tvStatus = root.findViewById(R.id.tv_status);

        // TXT फाइल लोड / रीलोड करने के लिए
        btnTxt.setOnClickListener(v -> loadTxtFile());

        // Clear बटन
        btnClear.setOnClickListener(v -> {
            lines.clear();
            currentIndex = 0;
            autoSending = false;
            if (handler != null) handler.removeCallbacksAndMessages(null);
            updateStatus("TXT: 0 msgs");
            Toast.makeText(this, "TXT Clear ho gaya!", Toast.LENGTH_SHORT).show();
        });

        // Space Long Press = Start / Stop Auto-Send
        btnSpace.setOnLongClickListener(v -> {
            if (lines.isEmpty()) {
                Toast.makeText(this, "Pehle TXT file load karo!", Toast.LENGTH_SHORT).show();
                return true;
            }

            if (!autoSending) {
                autoSending = true;
                if (currentIndex >= lines.size()) currentIndex = 0;
                Toast.makeText(this, "Auto-Send START!", Toast.LENGTH_SHORT).show();
                startAutoSend();
            } else {
                autoSending = false;
                if (handler != null) handler.removeCallbacksAndMessages(null);
                updateStatus("TXT: " + (lines.size() - currentIndex) + " bache (STOPPED)");
                Toast.makeText(this, "Auto-Send STOP!", Toast.LENGTH_SHORT).show();
            }
            return true;
        });

        // छोटा टैप = normal space
        btnSpace.setOnClickListener(v -> {
            if (!autoSending) {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) ic.commitText(" ", 1);
            }
        });

        return root;
    }

    private void startAutoSend() {
        if (sendRunnable != null) handler.removeCallbacks(sendRunnable);

        sendRunnable = new Runnable() {
            @Override
            public void run() {
                if (!autoSending) return;

                if (currentIndex >= lines.size()) {
                    autoSending = false;
                    updateStatus("TXT: 0 bache (DONE)");
                    Toast.makeText(TxtKeyboardService.this, "Saare messages bhej diye!", Toast.LENGTH_SHORT).show();
                    return;
                }

                String msg = lines.get(currentIndex);
                currentIndex++;
                updateStatus("TXT: " + (lines.size() - currentIndex) + " bache...");

                InputConnection ic = getCurrentInputConnection();
                if (ic != null) {
                    // पुराना टेक्स्ट हटाकर नया मैसेज टाइप करो
                    ic.deleteSurroundingText(1000, 1000);
                    ic.commitText(msg, 1);

                    // 200ms बाद Send ट्रिगर करो
                    handler.postDelayed(() -> {
                        if (autoSending) {
                            ic.performEditorAction(EditorInfo.IME_ACTION_SEND);
                        }
                    }, 200);
                }

                // अगली लाइन के लिए 1.5 सेकंड का इंतज़ार
                handler.postDelayed(this, 1500);
            }
        };

        handler.post(sendRunnable);
    }

    private void updateStatus(String text) {
        if (tvStatus != null) tvStatus.setText(text);
    }

    private void loadTxtFile() {
        lines.clear();
        currentIndex = 0;
        autoSending = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);

        String path = getSharedPreferences("krix", MODE_PRIVATE)
                .getString("path", "/storage/emulated/0/MIUI/untitled.txt");

        try {
            File file = new File(path);
            if (!file.exists()) {
                Toast.makeText(this, "File nahi mili: " + path, Toast.LENGTH_SHORT).show();
                updateStatus("TXT: File missing");
                return;
            }
            BufferedReader br = new BufferedReader(new FileReader(file));
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.trim().isEmpty()) lines.add(line);
            }
            br.close();
            updateStatus("TXT: " + lines.size() + " msgs loaded");
            Toast.makeText(this, lines.size() + " messages loaded!", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "File read error", Toast.LENGTH_SHORT).show();
            updateStatus("TXT: Error");
        }
    }
}

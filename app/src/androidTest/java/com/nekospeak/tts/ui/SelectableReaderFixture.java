package com.nekospeak.tts.ui;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Standalone test APK: native selection toolbar, synthetic text only. No test runner needed. */
public final class SelectableReaderFixture extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        TextView text = new TextView(this);
        text.setPadding(48, 240, 48, 24);
        text.setTextSize(24);
        text.setTextIsSelectable(true);
        text.setText("hi".equals(getIntent().getStringExtra("lang"))
                ? "आज सुबह बच्चे स्कूल गए।" : "இன்று வானம் தெளிவாக இருக்கிறது.");
        setContentView(text);
    }
}

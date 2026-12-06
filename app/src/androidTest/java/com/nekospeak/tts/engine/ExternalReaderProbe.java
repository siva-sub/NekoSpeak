package com.nekospeak.tts.engine;

import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeNotNull;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Pass -e readerEngine PACKAGE for the cross-UID test (e.g. debug runner vs. handset QA engine). */
public final class ExternalReaderProbe {
    private final Context reader = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private ResolveInfo resolve(String engine) {
        Intent service = new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE).setPackage(engine);
        return reader.getPackageManager().resolveService(service, 0);
    }

    @Test public void engineIsExportedWithoutPrivilegedPermission() {
        ResolveInfo info = resolve(reader.getPackageName());
        assertNotNull(info);
        assertTrue(info.serviceInfo.exported);
        assertNull(info.serviceInfo.permission);
    }

    @Test public void independentReaderBindsAndSynthesizes() throws Exception {
        String engine = InstrumentationRegistry.getArguments().getString("readerEngine");
        assumeNotNull(engine);
        CountDownLatch bound = new CountDownLatch(1);
        ServiceConnection connection = new ServiceConnection() {
            public void onServiceConnected(ComponentName name, IBinder service) { bound.countDown(); }
            public void onServiceDisconnected(ComponentName name) {}
        };
        boolean binding = false;
        TextToSpeech tts = null;
        File wav = null;
        try {
            Intent service = new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE).setPackage(engine);
            ResolveInfo info = resolve(engine);
            check(info != null && info.serviceInfo.applicationInfo.uid != Process.myUid(), "Engine must be discoverable under a different UID");
            binding = reader.bindService(service, connection, Context.BIND_AUTO_CREATE);
            check(binding && bound.await(15, TimeUnit.SECONDS), "Reader could not bind");
            CountDownLatch initialized = new CountDownLatch(1);
            AtomicInteger status = new AtomicInteger(-1);
            tts = new TextToSpeech(reader, s -> { status.set(s); initialized.countDown(); }, engine);
            check(initialized.await(30, TimeUnit.SECONDS) && status.get() == TextToSpeech.SUCCESS, "Reader setup failed");
            check(tts.setLanguage(Locale.US) >= 0 && tts.getVoice() != null, "No usable English voice");
            // Test on a fresh install: reject Android silently falling back to a different engine.
            assertEquals(InstrumentationRegistry.getArguments().getString("expectedVoice", "af_heart"), tts.getVoice().getName());
            CountDownLatch finished = new CountDownLatch(1);
            AtomicInteger terminal = new AtomicInteger(-1);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                public void onStart(String id) {}
                public void onDone(String id) { terminal.set(0); finished.countDown(); }
                public void onError(String id) { finished.countDown(); }
            });
            wav = File.createTempFile("external-reader-", ".wav", reader.getCacheDir());
            check(tts.synthesizeToFile("A red kite.", new Bundle(), wav, "probe") == TextToSpeech.SUCCESS &&
                finished.await(90, TimeUnit.SECONDS) && terminal.get() == 0 && wav.length() > 44, "Reader synthesis failed");
            // Android FileSynthesisCallback writes a 44-byte PCM RIFF header. Do not
            // mistake silence or a header alone for usable synthesis on a fresh install.
            byte[] pcm = java.nio.file.Files.readAllBytes(wav.toPath());
            java.nio.ByteBuffer samples = java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            assertEquals("Expected 16-bit PCM", 16, samples.getShort(34));
            assertEquals("Expected PCM data chunk", 0x61746164, samples.getInt(36));
            int peak = 0;
            for (int i = 44; i + 1 < pcm.length; i += 2) peak = Math.max(peak, Math.abs((int) samples.getShort(i)));
            check(peak > 0, "Reader returned silent PCM");
            android.util.Log.i("ExternalReaderProbe", "Named reader synthesis: " + pcm.length + " bytes, PCM peak=" + peak + ", voice=" + tts.getVoice().getName());
        } finally {
            if (tts != null) tts.shutdown();
            if (binding) reader.unbindService(connection);
            if (wav != null) wav.delete();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

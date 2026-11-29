package com.nekospeak.tts.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.R
import org.junit.Assert.*
import org.junit.Test

class LauncherIconDeviceTest {
    @Test fun launcherResolvesBothMasksAndThemedWaveform() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(R.mipmap.ic_launcher, app.applicationInfo.icon)
        for (res in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)) {
            val icon = app.getDrawable(res) as AdaptiveIconDrawable
            assertNotNull(icon.background); assertNotNull(icon.foreground)
            if (Build.VERSION.SDK_INT >= 33) {
                val mono = requireNotNull(icon.monochrome)
                val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
                mono.setBounds(0, 0, 108, 108); mono.draw(Canvas(bitmap))
                assertEquals("solid silhouette", 255, Color.alpha(bitmap.getPixel(54, 41)))
                assertEquals("cut-out sound bar", 0, Color.alpha(bitmap.getPixel(58, 54)))
            }
        }
    }
}

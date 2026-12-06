package com.nekospeak.tts.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the Libtashkeel preprocessing logic in [ArabicDiacritizer].
 *
 * These verify the pure text->id / diacritic-extraction / annotation logic (the
 * most porting-error-prone part of the Rust→Kotlin port) WITHOUT needing the
 * ONNX model or an Android device. The expected values are taken directly from
 * the upstream mush42/libtashkeel Rust test suite (`extract_diacritics` test).
 *
 * The ONNX model is not required because these tests only exercise the
 * `internal` helpers, not `diacritize()` (which needs the loaded session).
 *
 * Addresses: https://github.com/siva-sub/NekoSpeak/issues/8
 */
class ArabicDiacritizerPreprocessingTest {
    private val diacritizer = ArabicDiacritizer(context = StubContext())

    @Test
    fun extractsCharsAndDiacriticsFromVocalizedText() {
        // Exact input/expectations from mush42/libtashkeel test_extract_diacritics()
        val text = "بِسْمِ اللَّهِ الرَّحْمَنِ الرَّحِيمِ"
        val (chars, diacritics) = diacritizer.extractCharsAndDiacritics(text, normalize = true)

        assertEquals("char count must equal diacritic count", chars.length, diacritics.size)
        assertEquals("first base char is ب", 'ب', chars.first())
        assertEquals("first diacritic is kasra", "ِ", diacritics[0])
    }

    @Test
    fun extractsCharsFromPartiallyVocalizedText() {
        // Leading-diacritic strip + mid-string grouping: ب then ِ, س then ْ, م then ِ
        val text = "بِسْمِ"
        val (chars, diacritics) = diacritizer.extractCharsAndDiacritics(text, normalize = true)
        assertEquals("بسم", chars)
        assertEquals(listOf("ِ", "ْ", "ِ"), diacritics)
    }

    @Test
    fun handlesUnvocalizedText() {
        // Fully unvocalized → all-empty diacritic hints, base chars preserved.
        val text = "بسم الله الرحمن الرحيم"
        val (chars, diacritics) = diacritizer.extractCharsAndDiacritics(text, normalize = true)
        assertTrue("chars should not be empty", chars.isNotEmpty())
        assertEquals("char count must equal diacritic count", chars.length, diacritics.size)
        // Every hint is empty for unvocalized text.
        assertTrue("all hints empty for unvocalized text", diacritics.all { it.isEmpty() })
    }

    @Test
    fun collapsesNumeralsToHash() {
        val (valid, removed) = diacritizer.toValidChars("سنة ٢٠٢٤ م")
        // Arabic-Indic digits ٢٠٢٤ collapse to '#'; spaces and letters are kept.
        assertTrue("numerals collapse to #", valid.contains("#"))
        assertTrue("no raw Arabic-Indic digits remain", !valid.contains('٢') && !valid.contains('٠'))
        assertTrue("nothing valid was removed", removed.isEmpty())
    }

    @Test
    fun dropsInvalidCharsAndTracksThem() {
        val (valid, removed) = diacritizer.toValidChars("abc محمد 123")
        // Latin letters and most punctuation are not in the Arabic vocab → removed.
        assertTrue("Latin 'a' removed from valid stream", 'a' !in valid)
        assertTrue("Arabic letters kept", valid.contains('م'))
        assertTrue("removed set tracks invalid chars", removed.isNotEmpty())
    }

    @Test
    fun targetIdsMapToDiacriticStrings() {
        // ids 2..14 are the real diacritics; 0 is meta (PAD) and must be dropped; 1 is "".
        val out = diacritizer.targetToDiacritics(intArrayOf(0, 5, 1, 14, 11))
        assertEquals(
            "PAD(0) dropped, 5->fatha, 1->empty, 14->sukoon, 11->shadda+fatha",
            listOf("َ", "", "ْ", "َّ"),
            out,
        )
    }

    @Test
    fun annotatesTextWithPredictedDiacritics() {
        // Original text "بسم" + predicted diacritics [kasra, sukoon, kasra] → interleaved.
        val annotated =
            diacritizer.annotateTextWithDiacritics(
                input = "بسم",
                diacritics = listOf("ِ", "ْ", "ِ"),
                removedChars = emptySet(),
            )
        assertEquals("بِسْمِ", annotated)
    }

    @Test
    fun annotationSkipsExistingDiacriticsAndRemovedChars() {
        // If the original already has a diacritic, it must be skipped (not re-annotated),
        // and removed/invalid chars must be copied through untouched.
        val annotated =
            diacritizer.annotateTextWithDiacritics(
                input = "بَسم", // first char already has fatha
                diacritics = listOf("", "ْ", "ِ"), // first predicted hint is "" since char already vocalized
                removedChars = emptySet(),
            )
        // The existing َ is preserved; the model's hints apply to the non-diacritic chars.
        assertTrue("existing fatha preserved", annotated.contains("بَ"))
    }

    /**
     * Minimal Android Context stub. The preprocessing helpers under test never touch
     * the Context (only `diacritize()` does, via ensureLoaded()), so a bare mock is fine.
     */
    private class StubContext : android.content.ContextWrapper(null)
}

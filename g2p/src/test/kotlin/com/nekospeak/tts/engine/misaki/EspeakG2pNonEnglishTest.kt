package com.nekospeak.tts.engine.misaki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Byte-exact parity for the **non-English** eSpeak frontend, i.e. `misaki.espeak.EspeakG2P`.
 *
 * Kokoro routes its espeak-ng voice languages through this class: lang codes
 * `e`/`f`/`h`/`i`/`p` == es, fr-fr, hi, it, pt-br (`kokoro/pipeline.py` LANG_CODES), which
 * is 13 of the 67 shipped v1.0 voices.
 *
 * Everything below is generated from the live upstream oracle
 * (`scripts/g2p/oracle_env.sh` + `scripts/g2p/gen_espeak_fixtures.py`), which executes
 * `hexgrad/misaki @ fba12365` against the real `phonemizer` + `espeak-ng`. The `raw`
 * column is the un-mapped backend output — the same `tie='^'` IPA our JNI produces — and
 * `expected` is what upstream `EspeakG2P.__call__` returns for it.
 *
 * Before this port the app applied only `EspeakFallback`'s English rules to these
 * languages, so:
 *   - `t^ʃ` / `t^s` / `d^ʒ` were never folded into ʧ / ʦ / ʤ (and `^` is not even in the
 *     v1.0 vocab, so it was silently dropped, splitting the affricate into two phonemes);
 *   - `e^ɪ` was never mapped to `A`, so es "veinte" / pt "tem" got the wrong vowel;
 *   - `ɾ` was being replaced by `T` (the American-English flap), flattening the Spanish
 *     trill in "señor";
 *   - the stray `-` eSpeak emits was left in the stream.
 *
 * 15 of 28 fixtures below are cases where the mapping genuinely changes the
 * output, so a no-op regression cannot pass.
 */
class EspeakG2pNonEnglishTest {
    private data class Fixture(
        val lang: String,
        val text: String,
        val raw: String,
        val expected: String,
    )

    private val oracle: List<Fixture> =
        listOf(
            Fixture("es", "veinte a\u00F1os", "b\u02C8e^\u026Ante \u02C8a\u0272os", "b\u02C8Ante \u02C8a\u0272os"),
            Fixture(
                "es",
                "el ni\u00F1o tiene veinte",
                "el n\u02C8i\u0272o tj\u02C8ene \u03B2\u02C8e^\u026Ante",
                "el n\u02C8i\u0272o tj\u02C8ene \u03B2\u02C8Ante",
            ),
            Fixture("es", "acci\u00F3n", "ak\u03B8j\u02C8on", "ak\u03B8j\u02C8on"),
            Fixture("es", "lecci\u00F3n", "lek\u03B8j\u02C8on", "lek\u03B8j\u02C8on"),
            Fixture("es", "se\u00F1or", "se\u0272\u02C8o\u027E", "se\u0272\u02C8o\u027E"),
            Fixture(
                "es",
                "Buenos d\u00EDas, se\u00F1or.",
                "bw\u02C8enos \u00F0\u02C8ias, se\u0272\u02C8o\u027E.",
                "bw\u02C8enos \u00F0\u02C8ias, se\u0272\u02C8o\u027E.",
            ),
            Fixture(
                "es",
                "Hola, \u00BFc\u00F3mo est\u00E1s? El ni\u00F1o tiene veinte a\u00F1os.",
                "\u02C8ola, \u00BFk\u02C8omo est\u02C8as? el n\u02C8i\u0272o tj\u02C8ene \u03B2\u02C8e^\u026Ante \u02C8a\u0272os.",
                "\u02C8ola, \u00BFk\u02C8omo est\u02C8as? el n\u02C8i\u0272o tj\u02C8ene \u03B2\u02C8Ante \u02C8a\u0272os.",
            ),
            Fixture("fr-fr", "vingt ans", "v\u02C8\u025B\u0303t \u02C8\u0251\u0303", "v\u02C8\u025B\u0303t \u02C8\u0251\u0303"),
            Fixture(
                "fr-fr",
                "un vin blanc",
                "\u0153\u0303 v\u02C8\u025B\u0303 bl\u02C8\u0251\u0303",
                "\u0153\u0303 v\u02C8\u025B\u0303 bl\u02C8\u0251\u0303",
            ),
            Fixture("fr-fr", "gar\u00E7on", "\u0261a\u0281s\u02C8\u0254\u0303", "\u0261a\u0281s\u02C8\u0254\u0303"),
            Fixture(
                "fr-fr",
                "Bonjour, comment allez-vous? Le gar\u00E7on a vingt ans.",
                "b\u0254\u0303\u0292\u02C8u\u0281, k\u0254m\u02CC\u0251\u0303 al\u02C8ev\u02C8u? l\u0259- \u0261a\u0281s\u02C8\u0254\u0303 a v\u02C8\u025B\u0303t \u02C8\u0251\u0303.",
                "b\u0254\u0303\u0292\u02C8u\u0281, k\u0254m\u02CC\u0251\u0303 al\u02C8ev\u02C8u? l\u0259 \u0261a\u0281s\u02C8\u0254\u0303 a v\u02C8\u025B\u0303t \u02C8\u0251\u0303.",
            ),
            Fixture("fr-fr", "huit", "y\u02C8it", "y\u02C8it"),
            Fixture("fr-fr", "oui", "w\u02C8i", "w\u02C8i"),
            Fixture("it", "Ciao, come stai?", "t^\u0283\u02C8ao, k\u02CCome st\u02C8aj?", "\u02A7\u02C8ao, k\u02CCome st\u02C8aj?"),
            Fixture("it", "grazie mille", "\u0261r\u02C8at^sje m\u02C8ille", "\u0261r\u02C8a\u02A6je m\u02C8ille"),
            Fixture("it", "pizza", "p\u02C8it^s\u02D0a", "p\u02C8i\u02A6\u02D0a"),
            Fixture("it", "azione", "at^si\u02C8one", "a\u02A6i\u02C8one"),
            Fixture(
                "it",
                "Il ragazzo ha vent'anni.",
                "il ra\u0261\u02C8at^s\u02D0o a vent\u02C8ann\u026A.",
                "il ra\u0261\u02C8a\u02A6\u02D0o a vent\u02C8ann\u026A.",
            ),
            Fixture(
                "it",
                "Buongiorno signore.",
                "b\u028Aond^\u0292\u02C8\u0254rno si\u0272\u02C8ore.",
                "b\u028Aon\u02A4\u02C8\u0254rno si\u0272\u02C8ore.",
            ),
            Fixture(
                "pt-br",
                "vinte anos",
                "v\u02C8i\u014Bt^\u0283j \u02C8\u0250\u0303n\u028As",
                "v\u02C8i\u014B\u02A7j \u02C8\u0250\u0303n\u028As",
            ),
            Fixture(
                "pt-br",
                "Bom dia, senhor.",
                "b\u02C8o\u014B d^\u0292\u02C8i\u00E6, se\u0272\u02C8or.",
                "b\u02C8o\u014B \u02A4\u02C8i\u00E6, se\u0272\u02C8or.",
            ),
            Fixture("pt-br", "tem vinte", "te^\u026A\u014B v\u02C8i\u014Bt^\u0283y", "tA\u014B v\u02C8i\u014B\u02A7y"),
            Fixture(
                "pt-br",
                "Ol\u00E1, como voc\u00EA est\u00E1?",
                "ol\u02C8a, k\u02CCom\u028A vos\u02CCe est\u02CCa?",
                "ol\u02C8a, k\u02CCom\u028A vos\u02CCe est\u02CCa?",
            ),
            Fixture("pt-br", "dia", "d^\u0292\u02C8i\u00E6", "\u02A4\u02C8i\u00E6"),
            Fixture("pt-br", "cidade", "s\u02CCid\u02C8ad^\u0292y", "s\u02CCid\u02C8a\u02A4y"),
            Fixture(
                "hi",
                "\u0928\u092E\u0938\u094D\u0924\u0947, \u0906\u092A \u0915\u0948\u0938\u0947 \u0939\u0948\u0902?",
                "n\u0259m\u02C8\u028Cste\u02D0, \u02CCa\u02D0p k\u02C8\u025B\u02D0se\u02D0 h\u025B\u0303?",
                "n\u0259m\u02C8\u028Cste\u02D0, \u02CCa\u02D0p k\u02C8\u025B\u02D0se\u02D0 h\u025B\u0303?",
            ),
            Fixture(
                "hi",
                "\u092F\u0939 \u090F\u0915 \u0915\u093F\u0924\u093E\u092C \u0939\u0948\u0964",
                "j\u02CC\u0259h \u02C8e\u02D0k k\u026At\u02C8a\u02D0b h\u025B\u02D0",
                "j\u02CC\u0259h \u02C8e\u02D0k k\u026At\u02C8a\u02D0b h\u025B\u02D0",
            ),
            Fixture("hi", "\u092C\u0940\u0938 \u0938\u093E\u0932", "b\u02C8i\u02D0s s\u02C8a\u02D0l", "b\u02C8i\u02D0s s\u02C8a\u02D0l"),
        )

    @Test
    fun genericMatchesUpstreamEspeakG2pForEveryKokoroEspeakLanguage() {
        oracle.forEach { f ->
            assertEquals(
                "EspeakG2pMapping.generic mismatch for lang=${f.lang} text='${f.text}'",
                f.expected,
                EspeakG2pMapping.generic(f.raw),
            )
        }
    }

    @Test
    fun mappingIsNotANoOp() {
        // If someone "simplifies" generic() back to a pass-through, this fails.
        val mapped = oracle.filter { it.raw != it.expected }
        assertTrue("expected mapped fixtures, found ${mapped.size}", mapped.size >= 8)
        mapped.forEach { f ->
            assertNotEquals("mapping must change lang=${f.lang} '${f.text}'", f.raw, EspeakG2pMapping.generic(f.raw))
        }
    }

    @Test
    fun tieCharactersNeverSurviveMapping() {
        oracle.forEach { f ->
            val out = EspeakG2pMapping.generic(f.raw)
            assertFalse("'^' must be stripped for lang=${f.lang}", out.contains('^'))
            assertFalse("U+0361 must never appear", out.contains('\u0361'))
        }
    }

    @Test
    fun mismatchedGenericVersionsAreDetected() {
        // v2.0 keeps hyphens and applies the nasal table; Kokoro uses version=None.
        assertEquals("ab", EspeakG2pMapping.generic("a-b"))
        assertEquals("a-b", EspeakG2pMapping.generic("a-b", version2 = true))
    }
}

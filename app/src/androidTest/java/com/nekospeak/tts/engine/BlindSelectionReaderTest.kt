package com.nekospeak.tts.engine

import android.os.Bundle
import android.speech.tts.*
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.IndicSamples
import java.io.File
import java.util.Locale
import java.util.concurrent.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * External reader: explicitly ENGLISH handshake throughout; never send target language, voice or
 * model extras.
 */
class BlindSelectionReaderTest {
    @Test
    fun englishReaderReadsTheSelectedPassage() {
        val args = InstrumentationRegistry.getArguments()
        val expected = args.getString("blindEngine")
        assumeTrue(expected != null)
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val bank = args.getString("qaSelectedModel")
        val prefs = com.nekospeak.tts.data.PrefsManager.forApp(ctx)
        val previous = prefs.currentModel to prefs.currentVoice
        if (bank != null) {
            require(ctx.packageName.endsWith(".handsetqa") && expected == ctx.packageName)
            prefs.selectModel(bank)
        }
        val override = args.getString("qaReaderVoice")
        val rp = com.nekospeak.tts.data.ReaderPreferences(ctx)
        val overrideLang =
            override?.substringAfter('|')?.let {
                com.nekospeak.tts.data.ReaderVoices.voiceIdToLocale(it).language
            }
        val prior = overrideLang?.let(rp::preferred)
        val enabled = overrideLang?.let(rp::enabled) == true
        val pausedForTest = if (bank != null) rp.languages().filter(rp::enabled) else emptyList()
        pausedForTest.forEach { rp.setEnabled(it, false) }
        if (override != null) {
            require(bank != null && override.contains('|'))
            rp.remember(override.substringBefore('|'), override.substringAfter('|'))
        }
        val init = CountDownLatch(1)
        var status = -1
        val listener = TextToSpeech.OnInitListener {
            status = it
            init.countDown()
        }
        val tts =
            if (bank == null) TextToSpeech(ctx, listener)
            else TextToSpeech(ctx, listener, ctx.packageName)
        try {
            assertTrue(init.await(40, TimeUnit.SECONDS))
            assertEquals(0, status)
            if (bank == null) assertEquals(expected, tts.defaultEngine)
            assertTrue(tts.setLanguage(Locale.forLanguageTag("en-SG")) >= 0)
            assertEquals("en", tts.voice.locale.language)
            val all =
                mapOf(
                    "en" to "The children read a book together after school.",
                    "de" to "Die Kinder lesen nach der Schule gemeinsam ein Buch.",
                    "fr" to "Les enfants lisent un livre ensemble après leur retour de l’école.",
                    "es" to "Esta mañana los niños fueron a la escuela y escucharon una historia.",
                    "it" to "Questa mattina i bambini sono andati a scuola per leggere insieme.",
                    "pt" to "As crianças foram à escola de manhã e depois leram um livro juntas.",
                    "pl" to "Dzisiaj rano dzieci poszły do szkoły i przeczytały ciekawą książkę.",
                    "nl" to "De kinderen lezen na schooltijd samen een spannend boek.",
                    "sv" to "Barnen gick till skolan på morgonen och läste en bok tillsammans.",
                    "da" to "Børnene gik i skole i morges og læste en spændende bog sammen.",
                    "fi" to
                        "Lapset menivät aamulla kouluun ja lukivat yhdessä mielenkiintoisen kirjan.",
                    "cs" to "Děti šly dnes ráno do školy a společně si přečetly zajímavou knihu.",
                    "hu" to
                        "A gyerekek reggel iskolába mentek és együtt elolvastak egy érdekes könyvet.",
                    "ro" to "Copiii au mers la școală de dimineață și au citit o carte împreună.",
                    "sk" to "Deti išli ráno do školy a spoločne si prečítali zaujímavú knihu.",
                    "sl" to "Otroci so zjutraj odšli v šolo in skupaj prebrali zanimivo knjigo.",
                    "hr" to "Djeca su jutros išla u školu i zajedno pročitala zanimljivu knjigu.",
                    "lt" to "Šį rytą vaikai nuėjo į mokyklą ir kartu perskaitė įdomią knygą.",
                    "lv" to "Šorīt bērni devās uz skolu un kopā izlasīja interesantu grāmatu.",
                    "et" to "Lapsed läksid hommikul kooli ja lugesid koos huvitavat raamatut.",
                    "tr" to "Çocuklar sabah okula gittiler ve birlikte güzel bir kitap okudular.",
                    "vi" to "Sáng nay các em đến trường và cùng nhau đọc một cuốn sách rất hay.",
                    "id" to
                        "Anak-anak berangkat ke sekolah pagi ini dan membaca sebuah buku bersama.",
                    "bg" to "Тази сутрин децата отидоха на училище и прочетоха интересна книга.",
                    "ru" to "Сегодня утром дети пошли в школу и вместе прочитали интересную книгу.",
                    "uk" to "Сьогодні вранці діти пішли до школи і разом прочитали цікаву книжку.",
                    "el" to
                        "Σήμερα το πρωί τα παιδιά πήγαν στο σχολείο και διάβασαν ένα βιβλίο μαζί.",
                    "ja" to "子供たちは今朝学校に行って、一緒に面白い本を読みました。",
                    "zh" to "今天早上孩子们去了学校，一起读了一本有趣的书。",
                    "ko" to "오늘 아침에 아이들은 학교에 가서 재미있는 책을 함께 읽었습니다.",
                    "ar" to "ذهب الأطفال إلى المدرسة هذا الصباح وقرأوا كتابا جميلا معا.",
                    "fa" to "امروز صبح بچه‌ها به مدرسه رفتند و با هم یک کتاب جالب خواندند.",
                ) + IndicSamples.byLanguage.filterKeys { it != "en" }
            val langs = args.getString("blindLanguages")?.split(',') ?: all.keys.toList()
            val folder = File(ctx.filesDir, "blind-reader").also { it.mkdirs() }
            val failures = mutableListOf<String>()
            for (lang in langs) {
                val text =
                    if (bank == "reverb_q8" && lang == "es") "Los niños juegan en el jardín."
                    else if (lang == "mixed") "Upcoming Events (நாட்காட்டி)"
                    else if (lang == "ar-en-es")
                        "أهلاً بكم في المكتبة. Welcome to the library. Bienvenidos a la biblioteca."
                    else if (lang == "ar-en-es-inline")
                        "مرحبا بكم Welcome to the library Bienvenidos a la biblioteca"
                    else if(lang=="zh-long-en") "今天早上孩子们去学校上课。 Welcome to the library."
                    else if (lang == "en-zh") "Upcoming Events (活动日历)"
                    else if (lang == "zh-en") "活動日曆 (Upcoming Events)"
                    else if (lang == "heading-en") "Upcoming Events "
                    else if (lang == "heading-ta") "(நாட்காட்டி)" else all.getValue(lang)
                val done = CountDownLatch(1)
                var success = false
                tts.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(id: String) {}

                        override fun onDone(id: String) {
                            success = true
                            done.countDown()
                        }

                        @Deprecated("platform")
                        override fun onError(id: String) {
                            done.countDown()
                        }
                    },
                )
                val file = File(folder, "$lang.wav")
                assertEquals(0, tts.synthesizeToFile(text, Bundle(), file, "blind-$lang"))
                val terminal = done.await(if (bank == "reverb_q8") 200 else 100, TimeUnit.SECONDS)
                val nonSilent =
                    file.isFile &&
                        file.inputStream().buffered().use { stream ->
                            stream.skip(44)
                            generateSequence { stream.read().takeIf { it >= 0 } }.any { it != 0 }
                        }
                if (!terminal || !success || !nonSilent) failures += lang
                inst.sendStatus(
                    0,
                    Bundle().apply {
                        putString(
                            "stream",
                            "\nblind=$lang chars=${text.length} done=$terminal success=$success pcm=$nonSilent\n",
                        )
                    },
                )
                assertEquals("Voice changed in client", "en", tts.voice.locale.language)
            }
            assertTrue("Failed selections: $failures", failures.isEmpty())
        } finally {
            tts.shutdown()
            if (overrideLang != null) {
                rp.forget(overrideLang)
                if (prior != null) {
                    rp.remember(prior.model, prior.voice)
                    rp.setEnabled(overrideLang, enabled)
                }
            }
            pausedForTest.forEach { rp.setEnabled(it, true) }
            if (bank != null) prefs.selectModel(previous.first, previous.second)
        }
    }
}

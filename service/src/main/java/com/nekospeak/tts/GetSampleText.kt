package com.nekospeak.tts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Activity to provide sample text for TTS testing.
 * Called by Android Settings and third-party apps when previewing a TTS voice.
 *
 * Returns localized sample text matching the requested language so users hear
 * a natural preview in their language, not English-only.
 */
class GetSampleText : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = com.nekospeak.tts.data.PrefsManager.forApp(this)
        val selectedLanguage = prefs.currentVoice.takeIf { it.startsWith("indic:") || it.startsWith("mithi:") || it.startsWith("reverb:") || (it.startsWith("supertonic_") && '@' in it) }?.let { com.nekospeak.tts.data.ReaderVoices.voiceIdToLocale(it).language }
        val defaultLanguage = if (com.nekospeak.tts.data.DistributionModels.offlineOnly)
            com.nekospeak.tts.data.ReaderVoices.voiceIdToLocale(prefs.currentVoice).language
        else selectedLanguage ?: resources.configuration.locales[0].language
        val requested = intent?.getStringExtra("language")?.takeIf { it.isNotBlank() } ?: defaultLanguage
        val code = requested.lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        val languageTag = if (code.length == 3) (SAMPLE_TEXTS.keys + com.nekospeak.tts.data.IndicSamples.byLanguage.keys).firstOrNull {
            runCatching { Locale.forLanguageTag(it).isO3Language == code }.getOrDefault(false)
        } ?: code else code

        if (com.nekospeak.tts.data.DistributionModels.offlineOnly && languageTag !in com.nekospeak.tts.data.SetupLanguages.codes) {
            setResult(TextToSpeech.LANG_NOT_SUPPORTED)
            finish()
            return
        }

        val sampleText =
            com.nekospeak.tts.data.IndicSamples.byLanguage[languageTag] ?: SAMPLE_TEXTS[languageTag]
                ?: SAMPLE_TEXTS[languageTag.substringBefore('-')]
                ?: SAMPLE_TEXTS["en"]
                ?: "Hello! This is NekoSpeak."

        val result = Intent()
        result.putExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT, sampleText)
        setResult(TextToSpeech.LANG_AVAILABLE, result)
        finish()
    }

    companion object {
        // Localized sample text for the most common languages.
        // Ebook reader preview dialogs show this text in the TTS settings page.
        fun sampleFor(language:String):String?=com.nekospeak.tts.data.IndicSamples.byLanguage[language] ?: SAMPLE_TEXTS[language]

        private val SAMPLE_TEXTS =
            mapOf(
                "en" to "Hello! This is NekoSpeak, your AI-powered text to speech engine. I can read any text for you.",
                "de" to "Hallo! Das ist NekoSpeak, deine KI-gestützte Text-zu-Sprache-Engine. Ich kann dir jeden Text vorlesen.",
                "fr" to
                    "Bonjour! Ceci est NekoSpeak, votre moteur de synthèse vocale alimenté par l'IA. Je peux vous lire n'importe quel texte.",
                "es" to "¡Hola! Esto es NekoSpeak, tu motor de texto a voz con IA. Puedo leerte cualquier texto.",
                "it" to "Ciao! Questo è NekoSpeak, il tuo motore di sintesi vocale basato sull'intelligenza artificiale.",
                "pt" to "Olá! Este é o NekoSpeak, seu motor de texto para voz com IA. Posso ler qualquer texto para você.",
                "ru" to "Здравствуйте! Это NekoSpeak — ваш ИИ-движок преобразования текста в речь. Я могу прочитать вам любой текст.",
                "nl" to "Hallo! Dit is NekoSpeak, je AI-aangedreven tekst-naar-spraak-engine. Ik kan elke tekst voor je voorlezen.",
                "pl" to "Cześć! To jest NekoSpeak, Twój silnik syntezy mowy oparty na sztucznej inteligencji.",
                "sv" to "Hej! Det här är NekoSpeak, din AI-drivna text-till-tal-motor. Jag kan läsa upp vilken text som helst åt dig.",
                "cs" to "Ahoj! Toto je NekoSpeak, váš AI poháněný engine převodu textu na řeč. Mohu vám přečíst jakýkoli text.",
                "ja" to "こんにちは！これはAI搭載のテキスト読み上げエンジン、NekoSpeakです。どんなテキストでもお読みします。",
                "ko" to "안녕하세요! 이것은 AI 기반 텍스트 음성 변환 엔진 NekoSpeak입니다. 어떤 텍스트든 읽어드릴 수 있습니다.",
                "zh" to "你好！这是NekoSpeak，你的人工智能文本转语音引擎。我可以为你阅读任何文本。",
                "vi" to "Xin chào! Đây là NekoSpeak, công cụ chuyển văn bản thành giọng nói bằng AI của bạn.",
                "ar" to "مرحبا! هذا هو NekoSpeak، محرك تحويل النص إلى كلام بالذكاء الاصطناعي.",
                "hi" to "नमस्ते! यह NekoSpeak है, आपका एआई-संचालित टेक्स्ट-टू-स्पीच इंजन। मैं आपके लिए कोई भी टेक्स्ट पढ़ सकता हूं।",
                "tr" to "Merhaba! Bu, yapay zeka destekli metin-okuma motorunuz NekoSpeak. Size herhangi bir metni okuyabilirim.",
                "uk" to "Привіт! Це NekoSpeak — ваш ШІ-рушій перетворення тексту в мовлення. Я можу прочитати вам будь-який текст.",
                "hu" to
                    "Helló! Ez a NekoSpeak, a mesterséges intelligencia alapú szövegfelolvasó motorod. Bármilyen szöveget fel tudok olvasni.",
                "el" to "Γεια σας! Αυτό είναι το NekoSpeak, η μηχανή μετατροπής κειμένου σε ομιλία με τεχνητή νοημοσύνη.",
                "fi" to "Hei! Tämä on NekoSpeak, tekoälypohjainen tekstistä puheeksi -moottori. Voin lukea sinulle mitä tahansa tekstiä.",
                "da" to "Hej! Dette er NekoSpeak, din AI-drevne tekst-til-tale-motor. Jeg kan læse enhver tekst for dig.",
                "bg" to "Здравейте! Това е NekoSpeak, вашият ИИ движещ двигател за преобразуване на текст в говор.",
                "ro" to "Salut! Acesta este NekoSpeak, motorul tău de sinteză a vorbirii bazat pe inteligență artificială.",
                "sk" to "Ahoj! Toto je NekoSpeak, váš AI engine na prevod textu na reč. Môžem vám prečítať akýkoľvek text.",
                "hr" to "Bok! Ovo je NekoSpeak, vaš AI pogon za pretvorbu teksta u govor. Mogu vam pročitati bilo koji tekst.",
                "lt" to "Sveiki! Tai yra NekoSpeak, jūsų dirbtinio intelekto pagrįstas teksto į kalbą variklis.",
                "lv" to "Sveiki! Šis ir NekoSpeak, jūsu mākslīgā intelekta vadīta teksta-runāšanas dzinēja.",
                "et" to "Tere! See on NekoSpeak, teie tehisintellekti põhine kõnesünteesimootor.",
                "id" to "Halo! Ini adalah NekoSpeak, mesin teks-ke-suara berbasis AI Anda. Saya dapat membacakan teks apa saja untuk Anda.",
                "sl" to "Živjo! To je NekoSpeak, vaš AI pogon za pretvorbo besedila v govor. Lahko vam preberem poljubno besedilo.",
                "fa" to "سلام! این NekoSpeak است، موتور تبدیل متن به گفتار مبتنی بر هوش مصنوعی شما.",
            )
    }
}

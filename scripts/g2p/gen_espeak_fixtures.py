import sys, json
sys.path.insert(0, '/tmp/upstream-misaki')
from misaki.espeak import EspeakG2P
import phonemizer

# Corpus chosen to exercise EVERY key of EspeakG2P.e2m, per espeak-ng Kokoro language.
CORPUS = {
 'es': ["veinte años", "el niño tiene veinte", "acción", "lección", "señor", "Buenos días, señor.",
        "Hola, ¿cómo estás? El niño tiene veinte años."],
 'fr-fr': ["vingt ans", "un vin blanc", "garçon", "Bonjour, comment allez-vous? Le garçon a vingt ans.",
           "huit", "oui"],
 'it': ["Ciao, come stai?", "grazie mille", "pizza", "azione", "Il ragazzo ha vent'anni.", "Buongiorno signore."],
 'pt-br': ["vinte anos", "Bom dia, senhor.", "tem vinte", "Olá, como você está?", "dia", "cidade"],
 'hi': ["नमस्ते, आप कैसे हैं?", "यह एक किताब है।", "बीस साल"],
}

rows = []
for lang, texts in CORPUS.items():
    g = EspeakG2P(language=lang)
    b = phonemizer.backend.EspeakBackend(language=lang, preserve_punctuation=True,
                                         with_stress=True, tie='^', language_switch='remove-flags')
    for t in texts:
        # No parentheses/guillemets in this corpus, so protectPunctuation is a no-op and
        # the raw backend output for the same text is a valid stand-in for our JNI output.
        r = b.phonemize([t])
        raw = r[0].strip() if r else ''
        up = g(t)[0]
        rows.append({'lang': lang, 'text': t, 'raw': raw, 'expected': up, 'changed': raw != up})

json.dump(rows, open('/tmp/espeak_fixtures.json','w'), ensure_ascii=False, indent=1)
print(f"{len(rows)} fixtures, {sum(1 for r in rows if r['changed'])} differ from raw (mapping actually fires)")
for r in rows:
    flag = 'MAPPED' if r['changed'] else 'same  '
    print(f"  [{r['lang']:6s}] {flag}  {r['raw'][:52]!r}")
    if r['changed']:
        print(f"            -> {r['expected'][:52]!r}")

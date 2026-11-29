#!/usr/bin/env python3
"""Dump upstream misaki ground truth for EVERY language into app/src/test/resources/g2p/.

    /tmp/oracle312/bin/python scripts/g2p/gen_all_fixtures.py

Requires the Python 3.12 oracle (scripts/g2p/oracle_env.sh) - 3.14 cannot install the ja/ko
dependencies. Each language section is independent; a failure in one is recorded rather than
aborting the run, so partial coverage is still usable.

Sections written:
  en_fixtures.json  misaki.en       spaCy en_core_web_sm (tok2vec+tagger) + Lexicon
  espeak_*.json     misaki.espeak   EspeakG2P for e/f/h/i/p voice languages
  zh_fixtures.json  misaki.zh       pypinyin + jieba + cn2an (legacy_call path)
  ja_fixtures.json  misaki.ja       Cutlet (upstream DEFAULT for Kokoro's lang_code 'j')
  ko_fixtures.json  misaki.ko       bundled g2pkc/
  vi_fixtures.json  misaki.vi       vi_cleaner/ + underthesea + vietnam_number
  he_fixtures.json  misaki.he       mishkal
"""

import io
import json
import os
import sys

REPO = os.environ.get("NEKOSPEAK_REPO", os.path.abspath(os.path.join(os.path.dirname(__file__), "../..")))
OUT_DIR = os.path.join(REPO, "app/src/test/resources/g2p")

CORPUS = {
    "en": ["I read the book yesterday.", "He will read it again.",
           "Please record the record.", "A minute detail in a minute."],
    "espeak": {"es": ["veinte a\u00f1os", "Hola, \u00bfc\u00f3mo est\u00e1s?"],
               "fr-fr": ["Bonjour, comment allez-vous?", "un vin blanc"],
               "hi": ["\u0928\u092e\u0938\u094d\u0924\u0947, \u0906\u092a \u0915\u0948\u0938\u0947 \u0939\u0948\u0902?"],
               "it": ["Ciao, come stai?", "grazie mille"],
               "pt-br": ["Ol\u00e1, como voc\u00ea est\u00e1?", "tem vinte anos"]},
    "ja": ["\u3053\u3093\u306b\u3061\u306f\u4e16\u754c\u3002", "\u6771\u4eac\u306b\u884c\u304d\u307e\u3059\u3002",
           "\u4eca\u65e5\u306f\u3044\u3044\u5929\u6c17\u3067\u3059\u306d\u3002"],
    "ko": ["\uc548\ub155\ud558\uc138\uc694.", "\ud55c\uad6d\uc5b4\ub97c \uacf5\ubd80\ud569\ub2c8\ub2e4."],
    "vi": ["Xin ch\u00e0o th\u1ebf gi\u1edbi.", "T\u00f4i y\u00eau Vi\u1ec7t Nam."],
    "he": ["\u05e9\u05dc\u05d5\u05dd \u05e2\u05d5\u05dc\u05dd"],
}


def write(name, payload):
    os.makedirs(OUT_DIR, exist_ok=True)
    path = os.path.join(OUT_DIR, name)
    with io.open(path, "w", encoding="utf-8") as fh:
        json.dump(payload, fh, ensure_ascii=False, indent=1)
    print(f"  wrote {name}  ({len(payload) if hasattr(payload, '__len__') else '?'} entries)")


def section(label, fn):
    try:
        fn()
    except Exception as exc:  # noqa: BLE001
        print(f"  SKIP {label}: {type(exc).__name__}: {str(exc)[:110]}")


def main() -> int:
    sys.path.insert(0, os.environ.get("UPSTREAM_MISAKI", "/tmp/upstream-misaki"))
    print(f"writing to {os.path.relpath(OUT_DIR, REPO)}")

    def do_espeak():
        from misaki.espeak import EspeakG2P
        out = {}
        for lang, texts in CORPUS["espeak"].items():
            g = EspeakG2P(language=lang)
            out[lang] = [{"text": t, "phonemes": g(t)[0]} for t in texts]
        write("espeak_fixtures.json", out)

    def do_zh():
        from misaki.zh import ZHG2P
        g = ZHG2P(version=None, en_callable=lambda s: s)
        write("zh_fixtures.json", [{"text": t, "phonemes": g(t)[0]} for t in
              ["\u94f6\u884c", "\u884c\u5217", "\u884c\u957f", "\u6211\u53bb\u94f6\u884c\u53d6\u94b1\u3002",
               "\u4ed6\u662f\u4e00\u4e5d\u516b\u96f6\u5e74\u51fa\u751f\u7684\u3002",
               "\u4eca\u5929\u5929\u6c14\u5f88\u597d\u3002"]])

    def do_ja():
        from misaki.ja import JAG2P
        g = JAG2P()  # upstream default is version='cutlet' - what Kokoro's lang_code 'j' uses
        write("ja_fixtures.json", [{"text": t, "phonemes": g(t)[0]} for t in CORPUS["ja"]])

    def do_ko():
        from misaki.ko import KOG2P
        g = KOG2P()
        write("ko_fixtures.json", [{"text": t, "phonemes": g(t)[0]} for t in CORPUS["ko"]])

    def do_vi():
        from misaki.vi import ViG2P
        g = ViG2P()
        write("vi_fixtures.json", [{"text": t, "phonemes": g(t)[0]} for t in CORPUS["vi"]])

    def do_he():
        from misaki.he import HEG2P
        g = HEG2P()
        write("he_fixtures.json", [{"text": t, "phonemes": g(t)} for t in CORPUS["he"]])

    for label, fn in (("espeak e/f/h/i/p", do_espeak), ("zh", do_zh), ("ja (cutlet)", do_ja),
                      ("ko (g2pkc)", do_ko), ("vi", do_vi), ("he (mishkal)", do_he)):
        section(label, fn)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

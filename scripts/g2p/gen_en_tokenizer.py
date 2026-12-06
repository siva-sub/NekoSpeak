#!/usr/bin/env python3
"""Generate the byte-exact spaCy English TOKENIZER tables + a parity corpus.

    /tmp/oracle312/bin/python scripts/g2p/gen_en_tokenizer.py

Provenance (executed, not transcribed):
  * spaCy 3.8.16, model en_core_web_sm 3.8.0
  * the composed affix regexes come from `spacy.util.compile_{prefix,suffix,infix}_regex`
    over `EnglishDefaults` (== `BaseDefaults` for prefixes/suffixes, `en/punctuation.py`
    for infixes), read back off the loaded `nlp.tokenizer`.
  * the tokenizer exceptions are `nlp.Defaults.tokenizer_exceptions` (1347 rules).
  * `url_match` is the URL_MATCH regex the tokenizer actually uses (covers e-mails too).
  * phonemes are the real upstream `misaki.en.G2P` output (pinned fba1236), with a
    null fallback so the spaCy tagger + Lexicon path is what is measured.

Outputs:
  app/src/main/java/com/nekospeak/tts/engine/misaki/SpacyTokenizerData.kt
  app/src/test/resources/g2p/en_tokenizer_fixtures.json

Two things are encoded compactly rather than verbatim, because they are reconstructible:
  * special cases are stored as `key -> cumulative ORTH split offsets`; the ORTH strings
    concatenate to the key (`_validate_special_case` enforces it), so slicing recovers them.
  * only ORTH is kept: upstream misaki consumes `token.text`, `token.tag_`, `token.whitespace_`
    only, and NORM/PREFIX/SUFFIX/SPECIAL never reach them (verified: the loaded English
    exceptions set has no attribute other than ORTH/NORM, and NORM is unused by misaki).
"""

import io
import json
import os
import re
import sys

sys.path.insert(0, "/tmp")
import misaki_stub  # noqa: E402  (stubs `transformers`; real torch is installed)

sys.path.insert(0, "/tmp/upstream-misaki")

import spacy  # noqa: E402
from spacy.symbols import NORM, ORTH  # noqa: E402
from spacy.tokenizer import Tokenizer  # noqa: E402
from misaki.en import G2P  # noqa: E402

REPO = os.environ.get("NEKOSPEAK_REPO", os.getcwd())
KOTLIN_OUT = os.path.join(
    REPO, "app/src/main/java/com/nekospeak/tts/engine/misaki/SpacyTokenizerData.kt"
)
FIXTURE_OUT = os.path.join(REPO, "app/src/test/resources/g2p/en_tokenizer_fixtures.json")

# ---------------------------------------------------------------------------------------
# Corpus: the inputs the old `simpleTokenize` (whitespace + leading/trailing punctuation
# only) could not reproduce. Every category the task names is present, plus sentences that
# combine them so the tagger sees realistic context.
# ---------------------------------------------------------------------------------------
CORPUS = [
    # contractions / clitics
    "don't",
    "can't",
    "I'm",
    "we've",
    "they'll",
    "won't",
    "gonna",
    "wanna",
    "gimme",
    "o'clock",
    "'tis",
    "cannot",
    "ain't",
    "y'all",
    "shouldn't've",
    "rock'n'roll",
    "I don't think we've seen them, they'll be back.",
    "Don't worry, can't stop, won't stop.",
    "I'm sure we've all gotta go.",
    "Gonna gimme a hand?",
    # possessive / genitive clitics and trailing apostrophes
    "the dog's bone",
    "the dogs' bones",
    "James' book",
    "James's book",
    "it's the cat's pajamas.",
    # hyphenated compounds
    "well-known",
    "state-of-the-art",
    "mother-in-law",
    "re-enter",
    "co-operate",
    "a-b-c",
    "twenty-one",
    "up-to-date well-known state-of-the-art",
    "The well-known state-of-the-art system works.",
    "e-mail",
    "X-ray",
    # URLs / e-mails
    "https://example.com/a-b?q=1",
    "http://example.com",
    "www.example.com",
    "example.com",
    "https://example.com/a-b?q=1 and www.example.com",
    "a.b@example.co.uk",
    "test@gmail.com",
    "first.last+tag@sub.example.org",
    "Write to a.b@example.co.uk or https://example.com/a-b?q=1 now.",
    # numbers
    "1,000",
    "3.5",
    "3.5%",
    "$5.50",
    "2nd",
    "1990s",
    "1st",
    "22nd",
    "103rd",
    "4th",
    "1,234,567",
    "3.14159",
    "$1",
    "$1,000",
    "£10",
    "€5",
    "50%",
    "100.5%",
    "+5",
    "-5",
    ".5",
    "5.",
    "2.5",
    "1/2",
    "3+4",
    "5-6",
    "10:30",
    "12/25/2020",
    "It cost $5.50 and rose 3.5% by the 2nd of 1990s.",
    "There were 1,000 people in 1990s.",
    # quotes / brackets / dashes / ellipses
    '"quoted"',
    "\u201cquoted\u201d",
    "(parenthesized)",
    "[bracketed]",
    "{braced}",
    "...",
    "Wait... what?",
    "\u2026",
    "em\u2014dash",
    "en\u2013dash",
    "a\u2014b",
    "a\u2013b",
    "--",
    "---",
    "`backtick`",
    "\u2018single quoted\u2019",
    # mixed punctuation runs
    "Hello,world",
    "a,b",
    "end.",
    "...end",
    "mid...dle",
    "What?!",
    "Really?!?",
    "No!!!",
    "Wait,,, what",
    "a.b.c",
    "Mr. Smith went to Washington.",
    "e.g. this",
    "This is e.g. fine.",
    "i.e. that",
    "etc.",
    "Ph.D.",
    "a.k.a.",
    "U.S.",
    "U.S.A.",
    "vs. them",
    "3; 4: 5!",
    "a/b/c",
    "A/B",
    "C++",
    "C#",
    "AT&T",
    "R&D",
    "#hashtag",
    "@user",
    "foo_bar",
    "foo-bar",
    "foo.bar",
    "iPhone",
    "eBay",
    "McDonald's",
    "O'Brien",
    "x2",
    "2x",
    # whitespace edge cases (spaCy emits `_SP` tokens for runs of whitespace)
    "hello   world",
    "a  b",
    "a\tb",
    "a\nb",
    "trailing  ",
    "a \n b",
    "a  ",
    # plain sentences so the retokenize/compound paths are exercised on clean input
    "I read the book yesterday.",
    "He will read it again.",
    "The wind will wind the clock.",
    # --- expanded corpus -------------------------------------------------------------------
    # unicode apostrophes (the exception table carries \u2019 variants of every contraction)
    "don\u2019t",
    "can\u2019t",
    "I\u2019m",
    "we\u2019ve",
    "they\u2019ll",
    "won\u2019t",
    "shouldn\u2019t\u2019ve",
    "O\u2019clock",
    # more clitics / exception rules
    "'em",
    "'cause",
    "ol'",
    "ma'am",
    "c'mon",
    "i'ma",
    "gotta",
    "lemme",
    "dunno",
    "n't",
    "'s",
    "'ll",
    "'ve",
    "'d",
    "w/o",
    "Doin' nothin'",
    "I'ma gonna gotta",
    # abbreviation exceptions with a NORM override
    "p.m.",
    "a.m.",
    "Mr.",
    "Dr.",
    "St.",
    "No.",
    "Co.",
    "Inc.",
    "Jr.",
    "N.Y.",
    "N.C.",
    "D.C.",
    "10a.m. 11p.m.",
    "vs.",
    "v.s.",
    "and/or",
    # emoticons (exception rules that the affix pass splits on its own)
    ":-)",
    "<3",
    ":(",
    ";)",
    "(:",
    "Doin' fine :-)",
    # hyphenated compounds with digits / prefixes
    "24-hour",
    "T-shirt",
    "self-esteem",
    "co-founder",
    "X-ray",
    "3D-printed",
    "one-off",
    "short-term",
    "high-level state-of-the-art well-known",
    # more URLs and e-mails
    "https://www.example.com/path?x=1&y=2",
    "http://localhost:8080/a",
    "sub.domain.example.com",
    "example.co.uk",
    "ftp://files.example.org",
    "user+tag@sub.example.org",
    "x@y.z",
    "See https://www.example.com/path?x=1&y=2 for details.",
    "Mail user+tag@sub.example.org now.",
    # more numbers / dates / times
    "1,000,000",
    "3.14159",
    "0.5",
    "1/2",
    "3/4",
    "2+2",
    "10-20",
    "23:59",
    "2020-12-25",
    "1990's",
    "21st",
    "100th",
    "\u20ac1,000",
    "R2D2",
    "C3PO",
    "The 2020-12-25 deadline is at 23:59, not 10:30.",
    "She was born in 1900 and died in 2005.",
    "Prices rose from $5.50 to \u20ac1,000 on the 21st.",
    # punctuation runs and brackets
    "Hello, world!",
    "(a) [b] {c} <d>",
    "a\\b",
    "#tag @handle",
    "'quoted' and \u201cquoted\u201d",
    "A \u2014 B \u2013 C ... D",
    "One, two; three: four?!",
    # whitespace runs (spaCy emits `_SP` tokens for every run)
    "hello   world  again",
    "   a",
    "a ",
    "a\n\nb",
    "tab\tseparated\ttokens",
    # long mixed sentence
    "It's state-of-the-art, isn't it? See https://example.com/a-b?q=1 or e-mail "
    "a.b@example.co.uk by 5:30 p.m. on 12/25/2020.",
]


class _NullFallback:
    """Upstream `G2P.__init__` builds FallbackNetwork whenever `fallback` is falsy.
    A no-op keeps only the spaCy tagger + Lexicon path (the BART fallback is ported
    separately as misaki/BartFallback.kt)."""

    def __call__(self, token):
        return None, None


# ---------------------------------------------------------------------------------------
# Regexes: read back off the loaded tokenizer, then translated to java.util.regex syntax.
# java.util.regex has no `\UXXXXXXXX` code point escape and no `(?u)` inline flag.
# ---------------------------------------------------------------------------------------

_ASTRAL_ESC = re.compile(r"\\U([0-9A-Fa-f]{8})")


def to_java(pattern: str, unicode_class: bool = False) -> str:
    def repl(m):
        return "\\x{%X}" % int(m.group(1), 16)

    out = _ASTRAL_ESC.sub(repl, pattern)
    out = out.replace("(?u)", "")
    if unicode_class:
        # Python's `\w`/`\d`/`\s` are unicode-aware; `(?U)` restores that in Java.
        out = "(?U)" + out
    assert all(ord(c) <= 0xFFFF for c in out), "java.util.regex literal must be BMP"
    return out


def kotlin_str(s: str) -> str:
    """Escape a python string into a kotlin regular string literal that evaluates to it."""
    out = []
    for ch in s:
        if ch == "\\":
            out.append("\\\\")
        elif ch == '"':
            out.append('\\"')
        elif ch == "$":
            out.append("\\$")
        elif ch == "\n":
            out.append("\\n")
        elif ch == "\r":
            out.append("\\r")
        elif ch == "\t":
            out.append("\\t")
        elif 0x20 <= ord(ch) < 0x7F:
            out.append(ch)
        else:
            out.append("\\u%04X" % ord(ch))
    return '"' + "".join(out) + '"'


def split_offsets(key: str, tokens) -> list:
    """Cumulative offsets of every token but the last (the key is their concatenation)."""
    joined = "".join(tokens)
    assert joined == key, (key, tokens)
    out = []
    pos = 0
    for t in tokens[:-1]:
        pos += len(t)
        out.append(pos)
    return out


def main() -> int:
    nlp = spacy.load("en_core_web_sm")
    tok = nlp.tokenizer
    prefix = to_java(tok.prefix_search.__self__.pattern)
    suffix = to_java(tok.suffix_search.__self__.pattern)
    infix = to_java(tok.infix_finditer.__self__.pattern)
    url = to_java(tok.url_match.__self__.pattern, unicode_class=True)

    rules = nlp.Defaults.tokenizer_exceptions
    specials = {k: split_offsets(k, [d[ORTH] for d in subs]) for k, subs in rules.items()}
    # Token-level NORM overrides. `vocab.make_fused_token` stores these on the Token, and
    # `Token.norm_` prefers them over the lexeme norm; the tagger hashes NORM, so dropping
    # them (e.g. `gonna` -> gon/na with norms `going`/`to`) changes the POS tag.
    special_norms = {}
    for key, subs in rules.items():
        overrides = {
            str(i): sub[NORM]
            for i, sub in enumerate(subs)
            if NORM in sub and sub[NORM] != sub[ORTH]
        }
        if overrides:
            special_norms[key] = overrides

    # spaCy only registers a key with the special-case PhraseMatcher when
    # `faster_heuristics` is off or the key has an affix match / contains a space
    # (Tokenizer.add_special_case). Only those can be re-joined after an affix split.
    affix_only = Tokenizer(
        nlp.vocab,
        rules={},
        prefix_search=tok.prefix_search,
        suffix_search=tok.suffix_search,
        infix_finditer=tok.infix_finditer,
        token_match=tok.token_match,
        url_match=tok.url_match,
    )
    phrases = {}
    for key in rules:
        registered = bool(
            tok.find_prefix(key)
            or tok.find_infix(key)
            or tok.find_suffix(key)
            or " " in key
        )
        if registered:
            phrases[key] = split_offsets(key, [t.text for t in affix_only(key)])

    os.makedirs(os.path.dirname(KOTLIN_OUT), exist_ok=True)
    with io.open(KOTLIN_OUT, "w", encoding="utf-8") as fh:
        fh.write(
            "// GENERATED FILE - do not edit by hand.\n"
            "// scripts/g2p/gen_en_tokenizer.py, from executed spaCy %s / en_core_web_sm %s.\n"
            "// These are the tables spaCy's English Tokenizer is constructed with; see\n"
            "// SpacyTokenizer.kt for the algorithm that consumes them.\n"
            "package com.nekospeak.tts.engine.misaki\n"
            "\n"
            "internal object SpacyTokenizerData {\n"
            "    /** `spacy.util.compile_prefix_regex(EnglishDefaults.prefixes).pattern` */\n"
            "    const val PREFIX_PATTERN =\n        %s\n"
            "\n"
            "    /** `spacy.util.compile_suffix_regex(EnglishDefaults.suffixes).pattern` */\n"
            "    const val SUFFIX_PATTERN =\n        %s\n"
            "\n"
            "    /** `spacy.util.compile_infix_regex(EnglishDefaults.infixes).pattern` */\n"
            "    const val INFIX_PATTERN =\n        %s\n"
            "\n"
            "    /** `EnglishDefaults.url_match.pattern` (matches URLs and e-mail addresses) */\n"
            "    const val URL_PATTERN =\n        %s\n"
            "\n"
            "    /**\n"
            "     * `EnglishDefaults.tokenizer_exceptions`, key -> cumulative offsets of the rule's\n"
            "     * ORTH tokens. The tokens concatenate to the key, so slicing at these offsets\n"
            "     * recovers them. No key has a supplementary-plane character, so UTF-16 offsets\n"
            "     * are the same as the code point offsets spaCy produced.\n"
            "     */\n"
            "    val SPECIAL_SLICES: Map<String, IntArray> =\n"
            "        parseSlices(\n"
            "            %s,\n"
            "        )\n"
            "\n"
            "    /**\n"
            "     * The token-level NORM overrides spaCy's `Vocab.make_fused_token` stores on the\n"
            "     * exception's tokens: key -> token index -> `token.norm_`. Only indices whose NORM\n"
            "     * differs from ORTH are listed; anything else falls back to the lexeme norm.\n"
            "     */\n"
            "    val SPECIAL_NORMS: Map<String, Map<String, String>> =\n"
            "        parseNorms(\n"
            "            %s,\n"
            "        )\n"
            "\n"
            "    /**\n"
            "     * The keys spaCy registers with its special-case PhraseMatcher (affix match or a\n"
            "     * space). Same encoding as [SPECIAL_SLICES]; the tokens are the key tokenized\n"
            "     * with special cases DISABLED, i.e. the pattern spaCy searches the document for.\n"
            "     */\n"
            "    val SPECIAL_PHRASES: Map<String, IntArray> =\n"
            "        parseSlices(\n"
            "            %s,\n"
            "        )\n"
            "\n"
            "    private fun parseSlices(json: String): Map<String, IntArray> {\n"
            "        val type = object : com.google.gson.reflect.TypeToken<Map<String, List<Int>>>() {}.type\n"
            "        val parsed: Map<String, List<Int>> =\n"
            "            com.google.gson\n"
            "                .Gson()\n"
            "                .fromJson(json, type)\n"
            "        return parsed.mapValues { (_, v) -> v.toIntArray() }\n"
            "    }\n"
            "\n"
            "    private fun parseNorms(json: String): Map<String, Map<String, String>> {\n"
            "        val type =\n"
            "            object : com.google.gson.reflect.TypeToken<Map<String, Map<String, String>>>() {}.type\n"
            "        return com.google.gson\n"
            "            .Gson()\n"
            "            .fromJson(json, type)\n"
            "    }\n"
            "}\n"
            % (
                spacy.__version__,
                nlp.meta.get("version"),
                kotlin_str(prefix),
                kotlin_str(suffix),
                kotlin_str(infix),
                kotlin_str(url),
                kotlin_str(
                    json.dumps(specials, ensure_ascii=True, separators=(",", ":"), sort_keys=True)
                ),
                kotlin_str(
                    json.dumps(special_norms, ensure_ascii=True, separators=(",", ":"), sort_keys=True)
                ),
                kotlin_str(
                    json.dumps(phrases, ensure_ascii=True, separators=(",", ":"), sort_keys=True)
                ),
            )
        )
    print("wrote %s" % os.path.relpath(KOTLIN_OUT, REPO))

    # --- corpus fixtures -----------------------------------------------------------------
    g = G2P(british=False, fallback=_NullFallback(), unk="")
    fixtures = []
    for text in CORPUS:
        doc = nlp(text)
        tags = [[t.text, t.whitespace_, t.tag_] for t in doc]
        phonemes, _ = g(text)
        fixtures.append({"text": text, "tags": tags, "phonemes": phonemes})

    os.makedirs(os.path.dirname(FIXTURE_OUT), exist_ok=True)
    with io.open(FIXTURE_OUT, "w", encoding="utf-8") as fh:
        json.dump(fixtures, fh, ensure_ascii=False, indent=1)
        fh.write("\n")
    print("wrote %s (%d fixtures)" % (os.path.relpath(FIXTURE_OUT, REPO), len(fixtures)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

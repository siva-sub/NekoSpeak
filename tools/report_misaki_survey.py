"""Check a device JSONL against the pinned test vocabulary, then report exact phones and model loss."""
import argparse
import collections
import json
import re
from pathlib import Path


def load(path):
    return [json.loads(line) for line in path.read_text().splitlines()]


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("survey", type=Path)
    cli.add_argument("--before", type=Path)
    args = cli.parse_args()
    root = Path(__file__).resolve().parents[1]
    ref = root / "engines/src/test/java/com/nekospeak/tts/engine/kokoro/KokoroVocabTest.kt"
    src = ref.read_text().split("private val upstreamV1Vocab:", 1)[1].split("\n        )", 1)[0]
    vocab = {json.loads(k): int(v) for k, v in re.findall(r'("(?:\\.|[^"\\])*") to (\d+)', src)}
    assert len(vocab) == 114
    data = load(args.survey)
    base = load(args.before) if args.before else data
    assert len(data) == len(base) == 3173
    print("suite rows baseline_exact now_exact improved regressed affected_by_loss dropped/total zero_ID")
    stats = collections.defaultdict(collections.Counter)
    missing = collections.defaultdict(collections.Counter)
    for (idx,s,text,expected,actual,ids), old in zip(data,base):
        assert [idx,s,text,expected] == old[:4]
        supported = [vocab[c] for c in actual[:510] if c in vocab]
        if ids != supported:
            raise ValueError(f"{s} row {idx}: model IDs differ from reference vocabulary")
        lost = [c for c in actual[:510] if c not in vocab]
        exact, prev = expected == actual, expected == old[4]
        stats[s].update(rows=1, prev=int(prev), exact=int(exact), better=int(exact and not prev),
                        worse=int(prev and not exact), affected=int(bool(lost)), dropped=len(lost),
                        total=len(actual[:510]), empty=int(not ids))
        missing[s].update(lost)
    for s,c in stats.items():
        print(s, *(c[k] for k in ("rows","prev","exact","better","worse","affected")),
              f"{c['dropped']}/{c['total']}", c["empty"])
        if missing[s]: print("  dropped:", missing[s].most_common(12))


if __name__ == "__main__":
    main()

"""Verify the actual service language, model (optional) and PCM, not just a successful TTS callback.
Feed a single test run’s instrumentation output and its time/PID-bounded NekoTtsService log.
"""
import argparse
import re
from pathlib import Path

def verify(report, events, expected_model=None):
    rows = re.findall(r"^blind=([\w-]+) chars=(\d+) done=(\w+) success=(\w+) pcm=(\w+)", report, re.M)
    routes = re.findall(r"Reader route: requested=(\w+), language=([\w-]+), model=([^,]+), voice=([^,]+), chars=(\d+)", events)
    # A mixed heading is one framework request with two nonempty ordered spans.
    if rows and rows[0][0] in ("mixed","en-zh","zh-en") and len(rows) == 1:
        spans = re.findall(r"\[(\d+)\] Reader route: requested=eng, language=(\w+), model=[^,]+, voice=[^,]+, chars=\d+, range=(\d+):(\d+), frames=(\d+)", events)
        wanted={"mixed":[("en","0","16"),("ta","16","28")],"en-zh":[("en","0","16"),("zh","16","22")],"zh-en":[("zh","0","5"),("en","5","22")]}[rows[0][0]]
        good = (len(spans)==2 and spans[0][0]==spans[1][0] and [(s[1],s[2],s[3]) for s in spans]==wanted and all(int(s[-1])>0 for s in spans) and rows[0][2:]==("true",)*3 and "OK (1 test)" in report)
        return [] if good else [f"Mixed heading did not produce both ordered spans: {spans}"]
    if rows and all(row[0] in ("ar-en-es","ar-en-es-inline") for row in rows):
        groups = {}
        for rid,lang,model,voice,start,end,n in re.findall(r"\[(\d+)\] Reader route: requested=eng, language=(\w+), model=([^,]+), voice=([^,]+), chars=\d+, range=(\d+):(\d+), frames=(\d+)",events):
            groups.setdefault(rid,[]).append((lang,model,voice,int(start),int(end),int(n)))
        if len(groups)!=len(rows) or "OK (1 test)" not in report: return ["Incomplete trilingual capture"]
        for row,g in zip(rows,groups.values()):
            if [s[0] for s in g]!=["ar","en","es"] or g[0][3]!=0 or g[-1][4]!=int(row[1]) or any(a[4]!=b[3] for a,b in zip(g,g[1:])) or any(s[5]<=0 or (expected_model and s[1]!=expected_model) for s in g) or row[2:]!=("true",)*3: return [f"Incomplete/misrouted trilingual selection: {row[0]} {g}"]
        return []
    if not rows or len(rows) != len(routes) or "OK (1 test)" not in report:
        return [f"Incomplete run: {len(rows)} results, {len(routes)} service routes"]
    issues = []
    for (want, length, done, ok, pcm), (requested, got, model, voice, chars) in zip(rows, routes):
        if requested not in ("eng", "en") or got != want or chars != length or (done, ok, pcm) != ("true",) * 3 or (expected_model and model != expected_model):
            issues.append(f"{want}: requested={requested}, rendered={got}/{model}/{voice}, chars={chars}/{length}, done={done}, success={ok}, pcm={pcm}")
    return issues

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__); parser.add_argument("report",type=Path);parser.add_argument("events",type=Path);parser.add_argument("--model")
    args = parser.parse_args(); failures = verify(args.report.read_text(), args.events.read_text(), args.model)
    if failures: raise SystemExit("\n".join(failures))
    print("Every selection matched language, length, completion and non-silent PCM.")

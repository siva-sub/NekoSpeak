"""Summarize opt-in CatalogBenchmarkTest logs; reject missing passes, voices or samples."""
import argparse, csv, json, re, statistics as st
from collections import defaultdict
from pathlib import Path

MODELS = ("paradee_v1.3_en piper_en_US-amy-low phonon_40m_en kitten2_nano_en kitten2_mini_en pocket_v1 supertonic reverb_q8 mithi_tiny mithi_edge mithi_flash " + " ".join("indic_tiny_"+s for s in "en ta hi bn te ml gu pa kn mr as or".split()) + " kokoro_v1.0").split()
def summarize(raw, out):
    out.mkdir(parents=True,exist_ok=True); rows=[]; groups=defaultdict(list)
    for bank in MODELS:
        for order in range(2):
            basename=f"measure-{order}-{bank}"; source=raw/(basename+".txt"); text=source.read_text();assert "OK (1 test)" in text,source
            thermal=re.search(r"Thermal Status: (\d+)",(raw/(basename+"-thermal.txt")).read_text()).group(1)
            battery=re.search(r"temperature: (\d+)",(raw/(basename+"-battery.txt")).read_text()).group(1)
            for line in text.splitlines():
                if line.startswith("CATALOG {"):
                    row=json.loads(line[8:]);assert row["model"]==bank and row["frames"]>0 and row["firstMs"]>=0
                    row.update(order=order,thermal=int(thermal),batteryC=int(battery)/10,series="baseline");rows.append(row);groups[bank,row["lang"]].append(row)
    for k,g in groups.items(): assert sorted((r["order"],r["i"]) for r in g)==[(a,i) for a in (0,1) for i in (0,1,2)],k
    assert len(set(k[0] for k in groups))==len(MODELS) and len([k for k in groups if k[0]=="kokoro_v1.0"])==8
    with (out/"requests.csv").open("w") as f:
        w=csv.DictWriter(f,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
    report=["# Speech bank benchmark — OnePlus CPH2663, Android 16", "", "24 banks, 31 bank/language combinations, two runs in reverse order, three requests per combination per run (186 requests). Isolated QA package on physical ARM64 hardware. All cases required finite, non-silent PCM directly from the registered engine; there was no automatic fallback. Codec, text and voice affect results. This is not a battery or fleet-wide ranking.","", "**Method.** Engine initialized once per bank/pass. Warm values exclude the first request for each language; intervals are min–max over the four remaining requests. TTFA is time to the first non-silent model buffer, not Android speaker latency. RTF = synthesis wall time / generated audio duration; lower is faster. Initialization is separate and may reuse OS file caches. English uses the same sentence; other languages use native-language fixtures. USB power connected; thermal and battery readings before each bank are in the CSV. No cooling or CPU pinning was imposed.", "", "| Model | Language | Voice | Init median (ms) | Warm TTFA median (ms) | Warm RTF median [min–max] |", "|---|---|---|---:|---:|---:|"]
    for (bank,lang),g in groups.items():
        warm=[r for r in g if r["i"]];rtf=[r["rtf"] for r in warm];ttfa=st.median(r["firstMs"] for r in warm);init=st.median(r["initMs"] for r in g);report.append(f"| `{bank}` | {lang} | `{g[0]['voice']}` | {init:.0f} | {ttfa:.0f} | {st.median(rtf):.2f} [{min(rtf):.2f}–{max(rtf):.2f}] |")
    report += ["", "**Pocket caveat:** the baseline Pocket measurements above were from a build missing the voice-start embedding, and the spoken words were wrong. Do not use that row for engine selection. The corrected Pocket retest is recorded separately below. All other rows are timing observations, not automatic pronunciation ratings.","", "[Individual requests, including first-request times](requests.csv) · [Device and benchmark APK identities](conditions.txt)"]
    if (raw/"bos-1-pocket_v1.txt").exists():
        fixed=[json.loads(l[8:]) for i in (0,1) for l in (raw/f"bos-{i}-pocket_v1.txt").read_text().splitlines() if l.startswith("CATALOG {")];assert len(fixed)==6
        (out/"pocket-corrected.json").write_text(json.dumps(fixed,indent=2)+"\n");w=[r for r in fixed if r["i"]];report += ["",f"**Corrected Pocket (Alba):** six additional requests; warm median first audio {st.median(r['firstMs'] for r in w):.0f} ms; warm RTF {st.median(r['rtf'] for r in w):.2f}. Independent recognition recovered the input sentence after restoring the pinned BOS conditioning token. [Retest data](pocket-corrected.json)."]
    (out/"README.md").write_text("\n".join(report)+"\n")
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("raw",type=Path);p.add_argument("out",type=Path);a=p.parse_args();summarize(a.raw,a.out)

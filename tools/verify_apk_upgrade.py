#!/usr/bin/env python3
"""Conservative single-signer Android release update gate; requires Android build-tools on PATH."""
import argparse, os, re, subprocess, sys

def metadata(path):
    def run(tool,*args):
        return subprocess.run([os.environ.get(tool.upper(),tool),*args,path],check=True,text=True,capture_output=True).stdout
    fields=re.search(r"^package: name='([^']+)' versionCode='(\d+)'",run("aapt","dump","badging"),re.M)
    certs=re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})$",run("apksigner","verify","--print-certs"),re.M)
    if not fields or len(certs)!=1: raise ValueError("cannot verify single-signer package: "+path)
    return fields[1],int(fields[2]),certs[0].lower()

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("published_apk");p.add_argument("candidate_apk");a=p.parse_args()
    old,new=metadata(a.published_apk),metadata(a.candidate_apk)
    if old[0]!=new[0] or new[1]<=old[1] or old[2]!=new[2]:
        print(f"NOT a standard in-place upgrade: {old} -> {new}",file=sys.stderr);return 1
    print(f"Same package and signer, increasing version code: {old[0]} {old[1]} -> {new[1]}. Still test on Android.");return 0
if __name__=="__main__": sys.exit(main())

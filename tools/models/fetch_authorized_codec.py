#!/usr/bin/env python3
"""Download only a user-authorized upstream codec to the private HF cache. No token arguments."""
import hashlib
from pathlib import Path
from huggingface_hub import get_token, hf_hub_download
from huggingface_hub.errors import HfHubHTTPError

REPO = "eustlb/pocket-tts-mimi"
REVISION = "a1328015d7e62fe9fcbed4d96d760b744b46cbb1"
SHA256 = "2f37e54530de84f76e3583e764bebe90c8e9973cb34f5348134e04ff1588a18a"

def main():
    if not get_token():
        raise SystemExit("First accept access at https://huggingface.co/" + REPO + " and run hf auth login locally with a read token.")
    try:
        for name in ("config.json", "preprocessor_config.json", "model.safetensors"):
            path = Path(hf_hub_download(REPO, name, revision=REVISION, token=True))
    except HfHubHTTPError as exc:
        code = getattr(exc.response, "status_code", None)
        if code in (401, 403):
            raise SystemExit("This account or token is not authorized. Request access from the publisher; no mirror fallback is used.") from None
        raise SystemExit(f"Hugging Face download failed (HTTP {code}). Retry when connected.") from None
    with path.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    if digest != SHA256:
        raise SystemExit("Digest mismatch. Do not use this file.")
    print("Verified Pocket audio tokenizer in your local Hugging Face cache. It is not a Phonon speaker encoder.")

if __name__ == "__main__":
    main()

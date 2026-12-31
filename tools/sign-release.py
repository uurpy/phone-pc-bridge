#!/usr/bin/env python3
"""Sign updates.json for a Phone PC Bridge release (Linux/server counterpart of sign-release.ps1)."""
import argparse
import base64
import hashlib
import json
import os
import subprocess
import tempfile
from pathlib import Path

DEFAULT_KEY = Path.home() / ".local/share/phone-pc-bridge-keys/update-key.pem"
VERSION_RE = None
import re
VERSION_RE = re.compile(r"^[0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5}$")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--directory", required=True, help="folder with phone-pc-bridge.apk and phone-pc-bridge.exe")
    ap.add_argument("--tag", required=True)
    ap.add_argument("--android", required=True)
    ap.add_argument("--windows", required=True)
    ap.add_argument("--key", default=os.environ.get("BRIDGE_UPDATE_KEY", str(DEFAULT_KEY)))
    args = ap.parse_args()

    root = Path(__file__).resolve().parent.parent
    public = root / "android/app/src/main/res/raw/update_key.der"
    key = Path(args.key)
    if not key.is_file():
        raise SystemExit(f"Private key not found: {key}")

    for v in (args.tag, args.android, args.windows):
        if not VERSION_RE.match(v):
            raise SystemExit(f"Expected major.minor.patch: {v}")

    with tempfile.TemporaryDirectory() as td:
        pub_pem = Path(td) / "pub.pem"
        subprocess.run(
            ["openssl", "pkey", "-in", str(key), "-pubout", "-out", str(pub_pem)],
            check=True, capture_output=True,
        )
        if subprocess.run(
            ["openssl", "pkey", "-pubin", "-inform", "PEM", "-in", str(pub_pem),
             "-pubout", "-outform", "DER"],
            check=True, capture_output=True,
        ).stdout != public.read_bytes():
            raise SystemExit("Incorrect signing key: public key does not match update_key.der")

        directory = Path(args.directory)
        manifest = {"tag": args.tag}
        for ext, ver in (("apk", args.android), ("exe", args.windows)):
            asset = directory / f"phone-pc-bridge.{ext}"
            digest = hashlib.sha256(asset.read_bytes()).hexdigest()
            manifest[ext] = {"version": ver, "sha256": digest}

        payload = json.dumps(manifest, separators=(",", ":")).encode("utf-8")
        payload_file = Path(td) / "payload.bin"
        sig_file = Path(td) / "sig.bin"
        payload_file.write_bytes(payload)
        subprocess.run(
            ["openssl", "dgst", "-sha256", "-sign", str(key),
             "-out", str(sig_file), str(payload_file)],
            check=True, capture_output=True,
        )
        out = {
            "payload": base64.b64encode(payload).decode("ascii"),
            "signature": base64.b64encode(sig_file.read_bytes()).decode("ascii"),
        }
        target = directory / "updates.json"
        target.write_text(json.dumps(out, separators=(",", ":")), encoding="utf-8")
        print(f"Signed {target} (tag {args.tag}, apk {args.android}, exe {args.windows})")
        print(f"  apk sha256: {manifest['apk']['sha256']}")
        print(f"  exe sha256: {manifest['exe']['sha256']}")


if __name__ == "__main__":
    main()

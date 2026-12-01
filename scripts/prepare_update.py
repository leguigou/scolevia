"""Prepare a static HTTPS update directory from a signed Scolévia APK."""

import argparse
import hashlib
import html
import json
import os
import re
import shutil
import subprocess
from pathlib import Path
from urllib.parse import urlsplit


PACKAGE = "com.scolevia.app"
DEFAULT_BASE = "https://scolevia.deloffre.fr/apk/"
MAX_APK_BYTES = 200 * 1024 * 1024


def command(*args):
    return subprocess.check_output(args, text=True, encoding="utf-8", errors="replace")


def sha256(file):
    with file.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def certificate(java, apksigner, apk):
    text = command(java, "-jar", apksigner, "verify", "--print-certs", apk)
    digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", text, flags=re.MULTILINE)
    if not digests:
        raise ValueError(f"No valid signer for {apk.name}.")
    return frozenset(digests)


def prepare(apk, output, build_tools, java, base_url, reference=None):
    base = urlsplit(base_url)
    if base.scheme != "https" or not base.hostname or base.username or base.password or base.query or base.fragment:
        raise ValueError("The base URL must be an HTTPS directory.")
    if not 0 < apk.stat().st_size <= MAX_APK_BYTES:
        raise ValueError("APK must be between 1 byte and 200 MiB.")

    aapt = build_tools / ("aapt.exe" if os.name == "nt" else "aapt")
    apksigner = build_tools / "lib" / "apksigner.jar"
    info = command(aapt, "dump", "badging", apk)
    match = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", info, re.MULTILINE)
    if not match or match[1] != PACKAGE or int(match[2]) < 1:
        raise ValueError(f"Expected a signed APK for {PACKAGE}.")
    code = int(match[2])
    version = match[3]
    if not re.fullmatch(r"[0-9][0-9A-Za-z._-]{0,59}", version):
        raise ValueError("Invalid version name for an APK filename.")
    signing = certificate(java, apksigner, apk)
    if reference and signing != certificate(java, apksigner, reference):
        raise ValueError("The signing certificate differs from the previous APK.")

    filename = f"Scolevia-{version}.apk"
    digest = sha256(apk)
    public = {
        "versionCode": code,
        "versionName": version,
        "apkUrl": base_url.rstrip("/") + "/" + filename,
        "sha256": digest,
        "sizeBytes": apk.stat().st_size,
    }

    output.mkdir(parents=True, exist_ok=True)
    manifest = output / "latest.json"
    if manifest.is_file():
        existing = json.loads(manifest.read_text(encoding="utf-8"))
        if existing["versionCode"] > code or (existing["versionCode"] == code and existing["sha256"] != digest):
            raise ValueError("Publish a higher version code instead of replacing an existing build.")
    target = output / filename
    if target.is_file() and sha256(target) != digest:
        raise ValueError("The versioned APK filename is already in use.")
    if not target.is_file():
        staged = output / (filename + ".part")
        shutil.copyfile(apk, staged)
        staged.replace(target)
    staged_manifest = output / "latest.json.part"
    staged_manifest.write_text(json.dumps(public, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    staged_manifest.replace(manifest)
    links = []
    for archived in sorted(output.glob("Scolevia-*.apk"), key=lambda file: (file.name != filename, file.name)):
        name = html.escape(archived.name)
        links.append(f'<li><a href="{name}">{name}</a></li>')
    (output / "index.html").write_text(
        """<!doctype html>
<html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Scolévia pour Android</title></head>
<body><main><h1>Scolévia pour Android</h1>
<p>APK de test à installer sur Android 8 ou plus récent.</p>
<ul>""" + "".join(links) + """</ul>
<p><a href="latest.json">Manifeste de mise à jour</a></p>
</main></body></html>
""",
        encoding="utf-8",
    )
    return public


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--out", type=Path, default=Path("build/update-channel/apk"))
    parser.add_argument("--build-tools", type=Path, required=True, help="Android SDK build-tools directory, for example build-tools/35.0.0.")
    parser.add_argument("--base-url", default=DEFAULT_BASE)
    parser.add_argument("--reference", type=Path, help="APK currently distributed, for a signing certificate check.")
    jdk = os.environ.get("JAVA_HOME")
    java = str(Path(jdk) / "bin" / ("java.exe" if os.name == "nt" else "java")) if jdk else "java"
    args = parser.parse_args()
    result = prepare(args.apk, args.out, args.build_tools, java, args.base_url, args.reference)
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Check official BlissOS x86_64 RSS and update android.lock.json without overwriting arm64 config."""
import datetime
import json
import re
import urllib.request
from pathlib import Path

RSS_STABLE = "https://sourceforge.net/projects/blissos-x86/rss?path=/Official/BlissOS16/FOSS/Generic"
LOCK_FILE = Path(__file__).resolve().parent.parent / "android.lock.json"


def fetch(url: str) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": "TelosAndroidVm-UpdateCheck/2.0"})
    with urllib.request.urlopen(req, timeout=25) as resp:
        return resp.read().decode("utf-8", errors="replace")


def parse_latest_iso(xml_text: str):
    titles = re.findall(r"<title><!\[CDATA\[([^\]]*Bliss[^\]]*x86_64[^\]]*\.iso)\]\]></title>", xml_text, re.I)
    links = re.findall(r"<link>(https://sourceforge\.net/projects/[^<]*x86_64[^<]*\.iso/download)</link>", xml_text, re.I)
    if not titles or not links:
        return None
    filename = titles[0].strip().split("/")[-1]
    iso_id = filename[:-4] if filename.lower().endswith(".iso") else filename
    ver_m = re.search(r"v?(\d+\.\d+(?:\.\d+)?)", filename)
    version = ver_m.group(1) if ver_m else "latest"
    return {"id": iso_id, "version": version, "url": links[0].strip()}


def try_fetch_sha256(iso_url: str):
    sha_url = iso_url.replace(".iso/download", ".iso.sha256/download")
    try:
        body = fetch(sha_url).strip()
        m = re.search(r"\b([a-fA-F0-9]{64})\b", body)
        return m.group(1).lower() if m else None
    except Exception:
        return None


def main() -> int:
    data = json.loads(LOCK_FILE.read_text(encoding="utf-8"))
    x86_channels = data.setdefault("channels", {}).setdefault("x86_64", {})
    current = x86_channels.get("stable", {})
    current_id = current.get("id", "")

    xml_text = fetch(RSS_STABLE)
    latest = parse_latest_iso(xml_text)
    if not latest:
        print("No matching official BlissOS x86_64 ISO entry found.")
        return 0

    if latest["id"] == current_id:
        print(f"x86_64 stable already up to date: {current_id}")
        return 0

    sha = try_fetch_sha256(latest["url"])
    x86_channels["stable"] = {
        "id": latest["id"],
        "version": latest["version"],
        "format": "iso",
        "url": latest["url"],
        "sha256": sha or "",
        "channelLabel": f"BlissOS {latest['version']} FOSS x86_64 (Stable)",
    }
    data["checkedAt"] = datetime.datetime.now(datetime.timezone.utc).isoformat()
    LOCK_FILE.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    print(f"Updated x86_64 stable: {current_id} -> {latest['id']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

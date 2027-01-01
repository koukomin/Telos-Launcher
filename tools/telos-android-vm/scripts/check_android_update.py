#!/usr/bin/env python3
"""Audit the archived official BlissOS ISO listing; never silently replace a reviewed pin."""
import json
import re
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.parse import unquote, urlsplit

RSS_STABLE = "https://sourceforge.net/projects/blissos-x86/rss?path=/Official/BlissOS16/FOSS/Generic"
LOCK_FILE = Path(__file__).resolve().parent.parent / "android.lock.json"
PREFIX = "/projects/blissos-x86/files/Official/BlissOS16/FOSS/Generic/"
DOWNLOAD = "https://downloads.sourceforge.net/project/blissos-x86/Official/BlissOS16/FOSS/Generic/"
NAME = re.compile(r"Bliss-v(?P<version>\d+(?:\.\d+)+)-x86_64-OFFICIAL-foss-(?P<date>\d{8})\.iso")
CHECKSUM = re.compile(r"([0-9a-fA-F]{64})[ \t]+\*?([^\r\n]+)")


class HttpsOnly(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        parsed = urlsplit(newurl)
        if parsed.scheme != "https" or parsed.username or parsed.password:
            raise ValueError("Non-HTTPS or credential-bearing redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def fetch(url, limit):
    req = urllib.request.Request(url, headers={"User-Agent": "TelosAndroidVm-UpdateCheck/3.0"})
    with urllib.request.build_opener(HttpsOnly()).open(req, timeout=25) as resp:
        body = resp.read(limit + 1)
        if len(body) > limit:
            raise ValueError("Response exceeds size limit")
        return body.decode("utf-8", errors="strict")


def parse_latest_iso(xml_text):
    if "<!DOCTYPE" in xml_text.upper() or "<!ENTITY" in xml_text.upper():
        raise ValueError("XML declarations are not allowed")
    candidates = []
    for item in ET.fromstring(xml_text).findall("./channel/item"):
        title = (item.findtext("title") or "").strip().split("/")[-1]
        link = (item.findtext("link") or "").strip()
        match = NAME.fullmatch(title)
        uri = urlsplit(link)
        if (match and uri.scheme == "https" and uri.netloc == "sourceforge.net"
                and not uri.query and not uri.fragment
                and unquote(uri.path) == PREFIX + title + "/download"):
            candidates.append((match["date"], tuple(map(int, match["version"].split("."))),
                               {"id": title[:-4], "version": match["version"], "url": link}))
    return max(candidates, key=lambda x: (x[0], x[1]))[2] if candidates else None


def parse_checksum(body, filename):
    # The entire sidecar must bind a single SHA-256 to exactly the selected filename.
    match = CHECKSUM.fullmatch(body.strip())
    if not match or match[2] != filename:
        raise ValueError("Missing or nonmatching SHA-256 sidecar")
    return match[1].lower()


def main():
    channels = json.loads(LOCK_FILE.read_text(encoding="utf-8"))["channels"]
    current = channels.get("x86_64", channels)["stable"]
    try:
        candidate = parse_latest_iso(fetch(RSS_STABLE, 1024 * 1024))
        if not candidate:
            raise ValueError("No matching official BlissOS archive entry")
        filename = candidate["id"] + ".iso"
        sha = parse_checksum(fetch(DOWNLOAD + filename + ".sha256", 4096), filename)
    except (OSError, ValueError, ET.ParseError) as error:
        print(f"Archive check unavailable: {error}. Kept the reviewed lock unchanged.")
        return 1
    if candidate["id"] == current["id"] and sha == current["sha256"].lower():
        print(f"Reviewed archived image checksum confirmed: {current['id']}. No updates/support implied.")
    else:
        print(f"Candidate {candidate['id']} SHA-256 {sha}: manual source/code/lock review required. Lock unchanged.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

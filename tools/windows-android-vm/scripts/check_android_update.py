#!/usr/bin/env python3
"""Audit the archived official BlissOS ISO listing; never silently replace a reviewed pin."""
import datetime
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


def is_official_https(url):
    try:
        uri = urlsplit(url)
        host = uri.hostname or ""
        return (uri.scheme == "https" and not uri.username and not uri.password
                and uri.port in (None, 443) and
                (host in ("sourceforge.net", "downloads.sourceforge.net", "www.sourceforge.net")
                 or host.endswith(".dl.sourceforge.net")))
    except ValueError:
        return False


class HttpsOnly(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not is_official_https(newurl):
            raise ValueError("Nonofficial, non-HTTPS or credential-bearing redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def fetch(url, limit):
    if not is_official_https(url):
        raise ValueError("Only official SourceForge HTTPS metadata endpoints are permitted")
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
            try:
                date = datetime.datetime.strptime(match["date"], "%Y%m%d")
            except ValueError:
                continue
            candidates.append((date, tuple(map(int, match["version"].split("."))),
                               {"id": title[:-4], "version": match["version"], "url": link}))
    return max(candidates, key=lambda x: (x[0], x[1]))[2] if candidates else None


def parse_checksum(body, filename):
    # The entire sidecar must bind a single SHA-256 to exactly the selected filename.
    match = CHECKSUM.fullmatch(body.strip())
    if not match or match[2] != filename:
        raise ValueError("Missing or nonmatching SHA-256 sidecar")
    return match[1].lower()


def main():
    try:
        if LOCK_FILE.stat().st_size > 128 * 1024:
            raise ValueError("Reviewed lock exceeds size limit")
        channels = json.loads(LOCK_FILE.read_text(encoding="utf-8"))["channels"]
        current = channels.get("x86_64", channels)["stable"]
        candidate = parse_latest_iso(fetch(RSS_STABLE, 1024 * 1024))
        if not candidate:
            raise ValueError("No matching official BlissOS archive entry")
        filename = candidate["id"] + ".iso"
        sha = parse_checksum(fetch(DOWNLOAD + filename + ".sha256", 4096), filename)
    except (OSError, ValueError, ET.ParseError, KeyError, TypeError) as error:
        print(f"Archive check unavailable: {error}. Kept the reviewed lock unchanged.")
        return 1
    if (candidate["id"] == current.get("id") and candidate["version"] == current.get("version")
            and sha == str(current.get("sha256", "")).lower()
            and current.get("url") in (candidate["url"], DOWNLOAD + filename)):
        print(f"Reviewed archive sidecar matches the lock: {current['id']}. Image bytes not downloaded; no updates/support implied.")
    else:
        print(f"Candidate {candidate['id']} SHA-256 {sha}: manual source/code/lock review required. Lock unchanged.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

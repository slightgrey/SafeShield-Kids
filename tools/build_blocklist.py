#!/usr/bin/env python3
"""Build KidShield's bundled blocklist (TASK 3.1).

Downloads the StevenBlack porn-only hosts file and the OISD NSFW wildcard list,
normalises them, removes duplicates and entries already covered by a parent
domain (the app matches parent domains), and writes one domain per line,
sorted by byte order, to app/src/main/assets/blocklist.txt.

The app relies on the sort order (binary search), and the same format is used
for the online update file (FR-8), so upload the output as-is.

Also refreshes app/src/main/assets/google_domains.txt (SafeSearch, FR-2).

Usage:  python tools/build_blocklist.py
"""
import re
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"

SOURCES = [
    ("StevenBlack porn-only (MIT)",
     "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn-only/hosts"),
    ("OISD NSFW (GPL-3.0)", "https://nsfw.oisd.nl/domainswild2"),
]
GOOGLE_DOMAINS_URL = "https://www.google.com/supported_domains"

# Always present: used by the in-app self-test (FR-23).
EXTRA = ["blocked.kidshield.test"]

DOMAIN_RE = re.compile(r"^(?=.{1,253}$)([a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?\.)+[a-z0-9-]{2,63}$")
HOST_PREFIXES = ("0.0.0.0", "127.0.0.1", "::", "::1")
SKIP = {"localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0"}

# Domains that must never be blocked, even if a source lists them.
NEVER_BLOCK = {"kidshield.test", "android.vincelayte.me", "vincelayte.me"}


def fetch(url: str) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": "kidshield-blocklist-builder"})
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read().decode("utf-8", "replace")


def normalise(line: str):
    line = line.split("#", 1)[0].strip().lower()
    if not line:
        return None
    parts = line.split()
    if len(parts) >= 2 and parts[0] in HOST_PREFIXES:
        line = parts[1]
    elif len(parts) != 1:
        return None
    line = line.rstrip(".")
    if line.startswith("*."):
        line = line[2:]
    if line in SKIP:
        return None
    try:
        line = line.encode("idna").decode("ascii") if not line.isascii() else line
    except UnicodeError:
        return None
    return line if DOMAIN_RE.match(line) else None


def drop_covered(domains: set) -> list:
    """Remove entries whose parent domain is also listed (parent match covers them)."""
    out = []
    for d in domains:
        labels = d.split(".")
        if any(".".join(labels[i:]) in domains for i in range(1, len(labels) - 1)):
            continue
        out.append(d)
    return out


def main() -> int:
    domains = set(EXTRA)
    for name, url in SOURCES:
        text = fetch(url)
        count = 0
        for raw in text.splitlines():
            d = normalise(raw)
            if d:
                domains.add(d)
                count += 1
        print(f"{name}: {count} entries")
        if count < 1000:
            print(f"ERROR: {name} returned too few entries; aborting", file=sys.stderr)
            return 1
    domains -= NEVER_BLOCK
    final = sorted(drop_covered(domains), key=lambda s: s.encode("ascii"))
    ASSETS.mkdir(parents=True, exist_ok=True)
    out = ASSETS / "blocklist.txt"
    out.write_bytes(("\n".join(final) + "\n").encode("ascii"))
    print(f"wrote {len(final)} domains, {out.stat().st_size // 1024} KB -> {out.relative_to(ROOT)}")

    gtext = fetch(GOOGLE_DOMAINS_URL)
    gdomains = sorted({l.strip().lstrip(".").lower() for l in gtext.splitlines() if l.strip().startswith(".google.")})
    if len(gdomains) < 100:
        print("ERROR: Google supported_domains looks wrong; keeping old file", file=sys.stderr)
        return 1
    (ASSETS / "google_domains.txt").write_text("\n".join(gdomains) + "\n", encoding="ascii")
    print(f"wrote {len(gdomains)} Google domains -> google_domains.txt")
    return 0


if __name__ == "__main__":
    sys.exit(main())

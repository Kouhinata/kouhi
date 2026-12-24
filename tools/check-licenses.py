#!/usr/bin/env python3
"""Fails when a runtime dependency is GPL, LGPL, AGPL or has a licence this list does not know.

Usage: python3 -I tools/check-licenses.py <gradle dependencies output> <gradle files-2.1 cache>
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ALLOWED = ("apache", "mit license", "the mit", "bsd", "bouncy castle")
COORDINATE = re.compile(r"[+\\]--- ([\w.\-]+):([\w.\-]+)(?::([\w.\-+]+))?(?: -> (\S+))?")


def coordinates(report: str):
    found = set()
    for match in COORDINATE.finditer(report):
        group, name, asked, chosen = match.groups()
        if chosen and chosen.count(":") == 2:
            group, name, version = chosen.split(":")
        else:
            version = chosen or asked
        if version:
            found.add((group, name, version))
    return sorted(found)


def licences(cache: Path, group: str, name: str, version: str, depth: int = 0):
    poms = list(cache.glob(f"{group}/{name}/{version}/*/{name}-{version}.pom"))
    if not poms or depth > 5:
        return []
    root = ET.parse(poms[0]).getroot()
    for element in root.iter():
        element.tag = element.tag.split("}")[-1]
    names = [(n.text or "").strip() for n in root.findall("licenses/license/name")]
    parent = root.find("parent")
    if names or parent is None:
        return names
    return licences(cache, *(parent.findtext(k).strip() for k in ("groupId", "artifactId", "version")), depth + 1)


def permitted(names) -> bool:
    """A dual-licensed library is fine when one of its choices is permissive."""
    return any(any(word in name.lower() for word in ALLOWED) for name in names)


def main(report_path: str, cache_path: str) -> int:
    found = coordinates(Path(report_path).read_text())
    if not found:
        print("FAIL no dependencies found in the report")
        return 1
    bad = []
    for group, name, version in found:
        names = licences(Path(cache_path), group, name, version)
        # A BOM only pins versions and puts no code in the app.
        if name.endswith("-bom") or name == "bom":
            continue
        if not permitted(names):
            bad.append(f"{group}:{name}:{version}: {', '.join(names) or 'no licence found'}")
    if bad:
        print("FAIL licences\n" + "\n".join(bad))
        return 1
    print(f"PASS licence check ({len(found)} dependencies)")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    sys.exit(main(*sys.argv[1:]))

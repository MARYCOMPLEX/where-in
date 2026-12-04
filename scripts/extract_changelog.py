#!/usr/bin/env python3
"""
Validates CHANGELOG.md (Keep a Changelog 1.1.0) and extracts the Markdown body
for a specific SemVer release tag (e.g., v1.3.0 -> section `## [1.3.0]`).

Usage:
  python scripts/extract_changelog.py --validate
  python scripts/extract_changelog.py --version v1.3.0 --out release_notes.md
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

SECTION_RE = re.compile(r"^##\s+\[([^\]]+)\](?:\s*-\s*(\d{4}-\d{2}-\d{2}))?\s*$")
SEMVER_RE = re.compile(r"^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$")


def parse_sections(text: str) -> dict[str, tuple[str | None, str]]:
    sections: dict[str, tuple[str | None, list[str]]] = {}
    current_key: str | None = None
    for raw_line in text.replace("\r\n", "\n").split("\n"):
        m = SECTION_RE.match(raw_line.strip())
        if m:
            key = m.group(1).strip()
            date = m.group(2)
            current_key = key
            sections[key] = (date, [])
            continue
        if current_key is not None:
            # Stop before reference-link footer `[1.3.0]: https://...`
            if re.match(r"^\[[^\]]+\]:\s+https?://", raw_line.strip()):
                current_key = None
                continue
            sections[current_key][1].append(raw_line)
    return {k: (d, "\n".join(lines).strip()) for k, (d, lines) in sections.items()}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--changelog", default="CHANGELOG.md")
    parser.add_argument("--version", default="", help="SemVer tag or version, e.g. v1.3.0 or 1.3.0")
    parser.add_argument("--out", default="", help="Optional output markdown file path")
    parser.add_argument("--validate", action="store_true", help="Validate CHANGELOG.md structure")
    args = parser.parse_args()

    path = Path(args.changelog)
    if not path.exists():
        print(f"ERROR: {path} not found", file=sys.stderr)
        return 1

    text = path.read_text(encoding="utf-8")
    sections = parse_sections(text)

    if args.validate:
        if "Unreleased" not in sections:
            print("ERROR: CHANGELOG.md must contain an `## [Unreleased]` heading.", file=sys.stderr)
            return 1
        version_keys = [k for k in sections if k != "Unreleased"]
        if not version_keys:
            print("ERROR: CHANGELOG.md contains no versioned release sections.", file=sys.stderr)
            return 1
        for key in version_keys:
            if not SEMVER_RE.match(key):
                print(f"ERROR: Invalid SemVer heading `## [{key}]`.", file=sys.stderr)
                return 1
            date, body = sections[key]
            if not date:
                print(f"ERROR: Missing release date (YYYY-MM-DD) for `## [{key}]`.", file=sys.stderr)
                return 1
            if not body.strip():
                print(f"ERROR: Empty release notes for `## [{key}]`.", file=sys.stderr)
                return 1
        print(f"OK: CHANGELOG.md validated ({len(version_keys)} releases: {', '.join(version_keys)})")

    if args.version:
        clean_ver = args.version.strip().lstrip("vV")
        if clean_ver not in sections:
            print(f"ERROR: Section `## [{clean_ver}]` not found in {path}.", file=sys.stderr)
            return 1
        date, body = sections[clean_ver]
        if not body.strip():
            print(f"ERROR: Section `## [{clean_ver}]` has empty body.", file=sys.stderr)
            return 1
        header = f"## Where-In v{clean_ver}" + (f" ({date})" if date else "")
        output = f"{header}\n\n{body}\n"
        if args.out:
            Path(args.out).write_text(output, encoding="utf-8")
            print(f"Wrote release notes for v{clean_ver} -> {args.out}")
        else:
            print(output)

    return 0


if __name__ == "__main__":
    raise SystemExit(main())

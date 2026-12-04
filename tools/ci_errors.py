#!/usr/bin/env python3
"""Turn a Gradle log into GitHub Actions step annotations.

Why this exists: when a build breaks in CI, the only thing you can read from a
restricted environment is the annotation list (`gh run view`), not the raw log
download. So we surface the actual compiler/test errors as annotations, which
are small, ordered and always available on the run summary.

Usage: python3 tools/ci_errors.py /tmp/build.log [max_annotations]
"""
from __future__ import annotations

import os
import re
import sys

# Kotlin emits `e: file:///path/File.kt:12:5 message`, javac emits `File.java:12: error:`,
# Gradle emits `> Task :x FAILED` and `* What went wrong:` blocks.
PATTERNS = [
    re.compile(r"^e: (?:file://)?(?P<loc>\S+?)(?::(?P<line>\d+):(?:\d+:)?)? (?P<msg>.+)$"),
    re.compile(r"^(?P<loc>\S+\.java:\d+): error: (?P<msg>.+)$"),
    re.compile(r"^\s*(?P<msg>FAILURE: Build failed with an exception.*)$"),
    re.compile(r"^\s*(?P<msg>\* What went wrong:.*)$"),
    re.compile(r"^\s*(?P<msg>Cause: .*)$"),
    re.compile(r"^(?P<loc>\S+?\.[a-zA-Z]+:\d+).*?(?P<msg>[Aa]ssertionError.*)$"),
    re.compile(r"^\s*(?P<msg>Execution failed for task '[^']+'\.?)$"),
    # Gradle prefixes the actual cause of a task failure with "> ". Without this
    # the annotation list shows the stack tail and never the reason.
    re.compile(r"^\s*>\s+(?P<msg>.+)$"),
    # aapt2 / AGP resource failures
    re.compile(r"^(?P<msg>.*(?:Android resource .*|resource .* not found|"
               r"Duplicate resources|Duplicate value for resource).*)$"),
    re.compile(r"^(?P<loc>\S+\.xml:\d+).*?(?P<msg>.*(?:error|Error).*)$"),
    re.compile(r"^(?P<msg>.*\bFAILED\b.*)$"),
    # JUnit/Gradle test failure detail lines
    re.compile(r"^\s*(?P<msg>java\.lang\.AssertionError.*)$"),
    re.compile(r"^\s*(?P<msg>org\.junit\.comparison\.ComparisonFailure.*)$"),
    re.compile(r"^\s*(?P<msg>expected:.*but was:.*)$"),
    re.compile(r"^\s*(?P<msg>.*Test > .*FAILED.*)$"),
]

# Lines that are noise even when they mention a failure.
NOISE = re.compile(
    r"(Downloading|Download |Cache |deprecat|warning:|w: |Node\.js|setup-java|"
    r"^\s*at |^\s*\.\.\. \d+ more|^\s*$)",
    re.IGNORECASE,
)

MAX_MSG = 320


def clean(text: str) -> str:
    text = " ".join(text.split())
    return text[:MAX_MSG]


def extract(log: str) -> list[str]:
    found: list[str] = []
    seen: set[str] = set()
    for raw in log.splitlines():
        line = raw.rstrip()
        if not line.strip() or NOISE.search(line):
            continue
        for pat in PATTERNS:
            m = pat.match(line)
            if not m:
                continue
            loc = (m.groupdict().get("loc") or "").strip()
            msg = (m.groupdict().get("msg") or "").strip()
            if not msg:
                continue
            # Keep only the tail of absolute paths: the file name is what matters.
            if loc:
                loc = loc.split("/src/")[-1] if "/src/" in loc else loc.rsplit("/", 1)[-1]
                entry = f"{loc} {msg}"
            else:
                entry = msg
            entry = clean(entry)
            key = re.sub(r"\d+", "#", entry)
            if key in seen:
                continue
            seen.add(key)
            found.append(entry)
            break
    return found


def from_junit_xml(paths) -> list[str]:
    """Read JUnit XML and return one line per failure, with the assertion text."""
    import glob as _glob
    import xml.etree.ElementTree as ET

    out: list[str] = []
    files = []
    for pattern in paths:
        files.extend(_glob.glob(pattern, recursive=True))
    for xml_path in sorted(set(files)):
        try:
            tree = ET.parse(xml_path)
        except Exception:
            continue
        for case in tree.iter("testcase"):
            for bad in list(case.findall("failure")) + list(case.findall("error")):
                text = (bad.text or "") + "\n" + (bad.get("message") or "")
                # Assertion frameworks print expected/actual on their own lines,
                # so a single line is not enough — fold the head of the trace.
                lines = [l.strip() for l in text.splitlines() if l.strip()]
                detail = " | ".join(lines[:5])[:520]
                out.append(
                    f"{case.get('classname', '')}.{case.get('name', '')} :: {detail}"
                )
    return out


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: ci_errors.py <logfile> [max]", file=sys.stderr)
        return 2
    path = sys.argv[1]
    limit = int(sys.argv[2]) if len(sys.argv) > 2 else 20
    try:
        log = open(path, encoding="utf-8", errors="replace").read()
    except OSError as exc:
        print(f"::error::could not read build log: {exc}")
        return 1

    # JUnit XML is far more precise than the log for test failures.
    xml_errors = from_junit_xml([
        "**/build/test-results/**/*.xml",
        "**/build/outputs/androidTest-results/**/*.xml",
    ])
    errors = xml_errors + extract(log)
    if not errors:
        # Nothing matched: still emit something useful rather than a silent pass.
        tail = [l for l in log.splitlines() if l.strip()][-8:]
        for line in tail:
            print(f"::error::{clean(line)}")
        return 1

    # GitHub caps a step at 10 annotations total, so the ordering here decides
    # whether the real cause is visible at all: causes first, headers last.
    def priority(entry: str) -> int:
        if re.search(r"(Caused by|Could not|Failed to|not found|No such|"
                     r"Unresolved|error:|error\(|Invalid|Cannot)", entry):
            return 0
        if entry.startswith(">"):
            return 1
        return 2

    ordered = sorted(errors, key=priority)
    # Reserve two slots for the log tail: AGP sometimes prints the only useful
    # line after everything else, but it must not crowd the errors out.
    budget = max(1, limit - 2)
    for entry in ordered[:budget]:
        # `::error::` makes the line an annotation on the run summary.
        print(f"::error::{entry}")
    print(f"({len(errors)} distinct problem line(s); showing {min(budget, len(errors))})")

    tail = [l.strip() for l in log.splitlines() if l.strip()][-2:]
    for line in tail:
        print(f"::error::TAIL {clean(line)}")

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write("### Build problems\n\n")
            for entry in errors[:60]:
                fh.write(f"- `{entry}`\n")
            # The raw tail is the safety net: if the patterns above miss the real
            # cause, at least the final lines (which AGP always prints) are visible.
            fh.write("\n### Last 40 log lines\n\n```\n")
            for line in log.splitlines()[-40:]:
                fh.write(line.rstrip()[:400] + "\n")
            fh.write("```\n")
    return 1


if __name__ == "__main__":
    sys.exit(main())

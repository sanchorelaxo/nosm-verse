#!/usr/bin/env python3
"""Validate the Gherkin feature files in this spec directory.

Usage:
    python3 -m venv /tmp/gv && /tmp/gv/bin/pip install gherkin-official
    /tmp/gv/bin/python scripts/validate-features.py

Checks, per scenario:
  - the file parses with the official Gherkin parser
  - every scenario has at least one Given/When step and exactly one Then block
  - scenario names are unique inside a feature
  - option numbers referenced in a scenario stay within 1..9
  - retired vocabulary is not used (slot, viewer)
Exits non zero when a check fails, so it can run in CI.

The option cap comes from the runtime contract: ariadne.max-options defaults
to 9, so a scenario that talks about number 10 or higher is stale.
"""
from __future__ import annotations

import glob
import os
import re
import sys

# pyright: reportMissingImports=false
try:  # pragma: no cover - dependency guard
    from gherkin.parser import Parser
    from gherkin.token_scanner import TokenScanner
except ImportError:
    sys.stderr.write(
        "gherkin-official is required:\n"
        "  python3 -m venv /tmp/gv && /tmp/gv/bin/pip install gherkin-official\n"
        "  /tmp/gv/bin/python scripts/validate-features.py\n"
    )
    raise SystemExit(2)

OPTION_RANGE = range(1, 10)
RETIRED_TERMS = {
    "slot": "use display number, identity is the link id",
    "viewer": "the read-only role is named reader",
}


def main(base: str) -> int:
    problems: list[str] = []
    scenarios = 0
    steps = 0
    files = sorted(glob.glob(os.path.join(base, "features", "*.feature")))
    if not files:
        print(f"no feature files under {base}/features")
        return 1

    for path in files:
        try:
            with open(path, encoding="utf-8") as handle:
                doc = Parser().parse(TokenScanner(handle.read()))
        except Exception as exc:  # noqa: BLE001 - report parser text verbatim
            problems.append(f"{path}: parse error: {exc}")
            continue

        name = os.path.basename(path)
        seen: set[str] = set()
        fsc = 0
        for child in doc["feature"]["children"]:
            if "scenario" not in child:
                continue
            scenario = child["scenario"]
            fsc += 1
            scenarios += 1
            sname = scenario["name"].strip()
            steps += len(scenario["steps"])

            if sname in seen:
                problems.append(f"{name}: duplicate scenario name {sname!r}")
            seen.add(sname)

            kinds = [s["keywordType"] for s in scenario["steps"]]
            if "Outcome" not in kinds:
                problems.append(f"{name}: {sname!r} has no Then block")
            if kinds.count("Outcome") > 1:
                problems.append(f"{name}: {sname!r} has more than one Then block")
            if not kinds or kinds[0] not in ("Context", "Action"):
                problems.append(f"{name}: {sname!r} does not start with Given or When")

            text = " ".join(s["text"] for s in scenario["steps"])
            lowered = text.lower()
            for term, advice in RETIRED_TERMS.items():
                if re.search(rf"\b{term}s?\b", lowered):
                    problems.append(f"{name}: {sname!r} uses retired term {term!r}: {advice}")

            for match in re.finditer(r"\bnumbers?\s+(\d+(?:(?:,| and| to)\s*\d+)*)", text):
                for num in re.findall(r"\d+", match.group(1)):
                    if int(num) not in OPTION_RANGE:
                        problems.append(
                            f"{name}: {sname!r} uses option number {num} outside 1..9"
                        )

        print(f"{name:52s} scenarios={fsc:2d}")

    print(f"\nfiles={len(files)} scenarios={scenarios} steps={steps} problems={len(problems)}")
    for problem in problems:
        print("  FAIL", problem)
    return 0 if not problems else 1


if __name__ == "__main__":
    sys.exit(main(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))

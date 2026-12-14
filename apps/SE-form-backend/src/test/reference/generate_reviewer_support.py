"""Regenerate full-precision test oracles by executing the user's unchanged reference.

No third-party packages; never imports this script from the production application.
Pass --reference explicitly. The reference CLI's eight-decimal CSV is deliberately
not used because the Java parity tolerance is 1e-12.
"""
from __future__ import annotations

import argparse
import hashlib
import importlib.util
import itertools
import json
import platform
import random
import sys
from pathlib import Path

sys.dont_write_bytecode = True  # Do not create __pycache__ beside the external file.


def generate(reference: Path) -> dict:
    before = reference.read_bytes()
    spec = importlib.util.spec_from_file_location("reviewer_support_reference", reference)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    cases = []

    def add(name: str, presenters: list[str], choices: list[tuple[str, str]], t: float = 0.25):
        ballots = [dict(reviewerId=f"R{i:03d}", bestPresenterId=best, worstPresenterId=worst)
                   for i, (best, worst) in enumerate(choices)]
        ratings = {row["reviewerId"]: {
            p: "A" if p == row["bestPresenterId"] else "C" if p == row["worstPresenterId"] else "B"
            for p in presenters} for row in ballots}
        scored = module.score_record(ratings, presenters, t)
        expected = [dict(reviewerId=row["reviewer_id"], supportA=row["S_A"], supportC=row["S_C"],
                         grade=60.0 if row["L"] <= 0.3815 else 100.0) for row in scored]
        cases.append(dict(name=name, t=t, presenters=presenters, ballots=ballots, expected=expected))

    for count in (2, 3, 4):
        presenters = [f"P{i:02d}" for i in range(count)]
        pairs = list(itertools.permutations(presenters, 2))
        forward = (presenters[0], presenters[1])
        reverse = (presenters[1], presenters[0])
        add(f"{count}-unanimous", presenters, [forward] * 61)
        add(f"{count}-four-reversed", presenters, [forward] * 57 + [reverse] * 4)
        add(f"{count}-uniform-pairs", presenters, [pairs[i % len(pairs)] for i in range(72)])
        rng = random.Random(701 + count)
        mixed = [forward] * 23 + [reverse] * 5 + [rng.choice(pairs) for _ in range(33)]
        add(f"{count}-mixed", presenters, mixed)
        add(f"{count}-mixed-t0", presenters, mixed, 0.0)
        add(f"{count}-mixed-t1", presenters, mixed, 1.0)
        if count > 2:
            add(f"{count}-all-B-peer-fallback", presenters,
                [(presenters[-1], presenters[1])] + [forward] * 60)

    if reference.read_bytes() != before:
        raise RuntimeError("External reference changed during fixture generation")
    return dict(referenceFile=reference.name, referenceSha256=hashlib.sha256(before).hexdigest(),
                pythonVersion=platform.python_version(), absoluteTolerance=1e-12, cases=cases)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--output", type=Path,
                        default=Path(__file__).resolve().parents[1] / "resources" / "grading" / "reviewer-support-reference.json")
    args = parser.parse_args()
    result = generate(args.reference.resolve(strict=True))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False) + "\n", encoding="utf-8")
    print(f"Wrote {len(result['cases'])} cohorts / {sum(len(c['ballots']) for c in result['cases'])} reviewer results to {args.output}")


if __name__ == "__main__":
    main()

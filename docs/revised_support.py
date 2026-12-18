#!/usr/bin/env python3
"""Compute leave-one-reviewer-out dynamic support scores for A/C choices.

For each presenter, peer ratings define P_A, P_B, P_C and normalized entropy
H = -sum(P_x ln P_x) / ln(3). The proposed weights are applied to each vote
category x in {-1 (C), 0 (B), 1 (A)}:

    w_A(x) = max(0, 1 + (1-H^2)(x-1)(1-t))
    w_C(x) = max(0, 1 + (1-H^2)(-x-1)(1-t))
    v_A(x) = max(0, 1 + (1-H)(x-1)P_C/(P_A+P_C))
    v_C(x) = max(0, 1 - (1-H)(x+1)P_A/(P_A+P_C))
    W_A(x) = w_A(x) v_A(x); W_C(x) = w_C(x) v_C(x)

Then S_A and S_C are the peer proportions weighted by W_A/W_C for the
presenter's ratings, and L = (S_A + S_C) / 2. The default t is 0.25.
When P_A + P_C is zero, the directional split is set to 0.5/0.5.
"""

from __future__ import annotations

import argparse
import csv
import math
import statistics
from collections import Counter
from pathlib import Path
from typing import Dict, List, Tuple

DEFAULT_INPUT_DIR = Path(r"C:\Users\Mars\Desktop\軟工助教\outlier detection\votings")
DEFAULT_OUTPUT_DIR = Path(r"C:\Users\Mars\Desktop\軟工助教\outlier detection\revised_result")
LABEL_TO_X = {"C": -1, "B": 0, "A": 1}
LABELS = ("A", "B", "C")


def read_record(path: Path) -> Tuple[List[str], Dict[str, Dict[str, str]]]:
    """Read a CSV while tolerating whitespace around its column headings."""
    with path.open("r", newline="", encoding="utf-8-sig") as handle:
        reader = csv.DictReader(handle)
        if not reader.fieldnames:
            raise ValueError("Missing CSV header in {}".format(path))
        normalized = [name.strip() for name in reader.fieldnames]
        if len(set(normalized)) != len(normalized):
            raise ValueError("Duplicate column names after trimming in {}".format(path))
        required = {"reviewerId", "presenterId", "score"}
        missing = required.difference(normalized)
        if missing:
            raise ValueError(
                "{} is missing required columns: {}".format(path, ", ".join(sorted(missing)))
            )

        original_for = dict(zip(normalized, reader.fieldnames))
        ratings: Dict[str, Dict[str, str]] = {}
        for line_number, raw in enumerate(reader, start=2):
            row = {
                name: (raw.get(original_for[name]) or "").strip()
                for name in normalized
            }
            reviewer_id = row["reviewerId"]
            presenter_id = row["presenterId"]
            score = row["score"].upper()
            if not reviewer_id or not presenter_id:
                raise ValueError("{}:{} has a blank reviewer or presenter ID".format(path, line_number))
            if score not in LABEL_TO_X:
                raise ValueError(
                    "{}:{} has invalid score {!r}; expected A, B, or C".format(path, line_number, score)
                )
            reviewer_ratings = ratings.setdefault(reviewer_id, {})
            if presenter_id in reviewer_ratings:
                raise ValueError(
                    "{}:{} duplicates reviewer/presenter pair ({}, {})".format(
                        path, line_number, reviewer_id, presenter_id
                    )
                )
            reviewer_ratings[presenter_id] = score

    if len(ratings) < 2:
        raise ValueError("{} needs at least two reviewers for leave-one-out scoring".format(path))

    presenters = list(next(iter(ratings.values())).keys())
    presenter_set = set(presenters)
    for reviewer_id, votes in ratings.items():
        if set(votes) != presenter_set:
            raise ValueError(
                "{}: reviewer {} does not rate the same presenter set as other reviewers".format(
                    path, reviewer_id
                )
            )
        if sum(score == "A" for score in votes.values()) != 1:
            raise ValueError("{}: reviewer {} must assign exactly one A".format(path, reviewer_id))
        if sum(score == "C" for score in votes.values()) != 1:
            raise ValueError("{}: reviewer {} must assign exactly one C".format(path, reviewer_id))

    return presenters, ratings


def support_weights(peer_counts: Counter, t: float) -> Tuple[Dict[str, float], Dict[str, float]]:
    """Return W_A(category), W_C(category) for one presenter's peer distribution."""
    total = sum(peer_counts.values())
    if total <= 0:
        raise ValueError("No peer ratings remain for this presenter")

    probabilities = {label: peer_counts[label] / total for label in LABELS}
    pa, pb, pc = probabilities["A"], probabilities["B"], probabilities["C"]
    entropy = -sum(p * math.log(p) for p in probabilities.values() if p > 0)
    normalized_entropy = entropy / math.log(3)

    ac_total = pa + pc
    if ac_total > 0:
        p_c_given_ac = pc / ac_total
        p_a_given_ac = pa / ac_total
    else:
        # With no peer A/C votes, there is no directional evidence.
        p_c_given_ac = 0.5
        p_a_given_ac = 0.5

    weight_a: Dict[str, float] = {}
    weight_c: Dict[str, float] = {}
    for label in LABELS:
        x = LABEL_TO_X[label]
        base_a = max(
            0.0,
            1.0 + (1.0 - normalized_entropy**2) * (x - 1.0) * (1.0 - t),
        )
        base_c = max(
            0.0,
            1.0 + (1.0 - normalized_entropy**2) * (-x - 1.0) * (1.0 - t),
        )
        direction_a = max(
            0.0,
            1.0 + (1.0 - normalized_entropy) * (x - 1.0) * p_c_given_ac,
        )
        direction_c = max(
            0.0,
            1.0 - (1.0 - normalized_entropy) * (x + 1.0) * p_a_given_ac,
        )
        weight_a[label] = base_a * direction_a
        weight_c[label] = base_c * direction_c

    return weight_a, weight_c


def score_record(ratings: Dict[str, Dict[str, str]], presenters: List[str], t: float) -> List[dict]:
    """Score each reviewer using peer distributions that exclude that reviewer."""
    total_reviewers = len(ratings)
    peer_total = total_reviewers - 1
    total_counts = {
        presenter: Counter(
            {label: sum(votes[presenter] == label for votes in ratings.values()) for label in LABELS}
        )
        for presenter in presenters
    }

    output = []
    for reviewer_id, own_votes in ratings.items():
        per_presenter_support = {}
        for presenter in presenters:
            peer_counts = total_counts[presenter].copy()
            peer_counts[own_votes[presenter]] -= 1
            weight_a, weight_c = support_weights(peer_counts, t)
            peer_probabilities = {
                label: peer_counts[label] / peer_total for label in LABELS
            }
            per_presenter_support[presenter] = (
                sum(peer_probabilities[label] * weight_a[label] for label in LABELS),
                sum(peer_probabilities[label] * weight_c[label] for label in LABELS),
            )

        a_presenter = next(p for p in presenters if own_votes[p] == "A")
        c_presenter = next(p for p in presenters if own_votes[p] == "C")
        s_a = per_presenter_support[a_presenter][0]
        s_c = per_presenter_support[c_presenter][1]
        output.append(
            {
                "reviewer_id": reviewer_id,
                "S_A": s_a,
                "S_C": s_c,
                "L": (s_a + s_c) / 2.0,
            }
        )
    return output


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Compute dynamic leave-one-out S_A, S_C, and L scores for voting CSV records."
    )
    parser.add_argument("--input-dir", type=Path, default=DEFAULT_INPUT_DIR)
    parser.add_argument("--output-dir", type=Path, default=DEFAULT_OUTPUT_DIR)
    parser.add_argument("--t", type=float, default=0.25, help="base B support parameter (default: 0.25)")
    args = parser.parse_args()

    if not 0.0 <= args.t <= 1.0:
        parser.error("--t must be between 0 and 1")
    if not args.input_dir.is_dir():
        parser.error("input directory does not exist: {}".format(args.input_dir))

    input_files = sorted(args.input_dir.glob("*.csv"), key=lambda path: path.name.lower())
    if not input_files:
        parser.error("no CSV files found in {}".format(args.input_dir))

    args.output_dir.mkdir(parents=True, exist_ok=True)
    for source in input_files:
        presenters, ratings = read_record(source)
        scored = score_record(ratings, presenters, args.t)
        destination = args.output_dir / source.name
        with destination.open("w", newline="", encoding="utf-8-sig") as handle:
            writer = csv.DictWriter(handle, fieldnames=["reviewer_id", "S_A", "S_C", "L"])
            writer.writeheader()
            for row in scored:
                writer.writerow(
                    {
                        "reviewer_id": row["reviewer_id"],
                        "S_A": "{:.8f}".format(row["S_A"]),
                        "S_C": "{:.8f}".format(row["S_C"]),
                        "L": "{:.8f}".format(row["L"]),
                    }
                )

        lowest = min(scored, key=lambda row: row["L"])
        highest = max(scored, key=lambda row: row["L"])
        mean_l = statistics.mean(row["L"] for row in scored)
        print(
            "{}: {} reviewers, {} presenters; L min {:.6f} ({}) / mean {:.6f} / max {:.6f} ({})"
            .format(
                source.name,
                len(scored),
                len(presenters),
                lowest["L"],
                lowest["reviewer_id"],
                mean_l,
                highest["L"],
                highest["reviewer_id"],
            )
        )
        print("  wrote {}".format(destination))


if __name__ == "__main__":
    main()

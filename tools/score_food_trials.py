"""Summarize paired food-photo trials recorded from Fitness AI and another app."""

import argparse
import csv
import json
import math
from collections import defaultdict
from pathlib import Path
from statistics import median


def key(value):
    return " ".join(value.casefold().split())


def number(value):
    if not value.strip():
        return None
    result = float(value)
    if result < 0 or not math.isfinite(result):
        raise ValueError("Trial measurements must be finite and nonnegative")
    return result


def analyze(source):
    rows = defaultdict(dict)
    with source.open(encoding="utf-8-sig", newline="") as file:
        reader = csv.DictReader(file)
        for row in reader:
            app, case = row["app"].strip(), row["case_id"].strip()
            expected = key(row["expected_food"])
            if not (app and case and expected) or case in rows[app]:
                raise ValueError("Each app needs one named food and one row per case")
            candidates = {key(row[f"candidate_{i}"]) for i in range(1, 4)}
            reference, estimate, elapsed = map(number, (row["reference_kcal"], row["estimated_kcal"], row["elapsed_ms"]))
            rows[app][case] = (expected, expected in candidates, reference, estimate, elapsed)
    if len(rows) < 2:
        raise ValueError("Provide trials from at least two apps")
    shared = set.intersection(*(set(trials) for trials in rows.values()))
    if not shared:
        raise ValueError("Apps need at least one shared case_id")

    report = {}
    for app, trials in rows.items():
        matched = [trials[case] for case in sorted(shared)]
        errors = [abs(reference - estimate) for _, _, reference, estimate, _ in matched
                  if reference is not None and estimate is not None]
        durations = [elapsed for _, _, _, _, elapsed in matched if elapsed is not None]
        report[app] = {
            "paired_trials": len(matched),
            "top_3_correct": sum(correct for _, correct, _, _, _ in matched),
            "calorie_estimates": len(errors),
            "mean_absolute_calorie_error": round(sum(errors) / len(errors), 2) if errors else None,
            "timed_trials": len(durations),
            "median_time_to_log_ms": median(durations) if durations else None,
        }
    for case in shared:
        labels = {(trials[case][0], trials[case][2]) for trials in rows.values()}
        if len(labels) != 1:
            raise ValueError(f"Use the same reference food and calories for case {case}")
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trials", type=Path)
    args = parser.parse_args()
    print(json.dumps(analyze(args.trials), indent=2))

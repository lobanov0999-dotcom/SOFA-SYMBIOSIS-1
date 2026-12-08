#!/usr/bin/env python3
"""Isolated 3-6-9 phase scheduling experiment.

Experimental meaning only (not asserted as the user's intended design):
3 = consume newly changed/event items
6 = revalidate stale priority items
9 = full consistency scan

Compares strict repeating 3-6-9, the exact ten-state phase mapping in
engineering/android/CoreEngine.kt, and a binary event-driven baseline.
All are abstract inspection-count simulations, not device benchmarks.
"""
from __future__ import annotations
import argparse
import json
import random
from dataclasses import asdict, dataclass

@dataclass(frozen=True)
class Result:
    engine: str
    items: int
    ticks: int
    change_probability: float
    inspections: int
    event_inspections: int
    priority_inspections: int
    full_scan_inspections: int
    mean_stale_age_ticks: float
    max_stale_age_ticks: int
    final_consistent: bool
    phase_counts: dict[str, int]

def phase_for(engine: str, tick: int) -> str:
    if engine == "phase369":
        return str(((tick - 1) % 3) * 3 + 3)
    if engine == "core10_actual":
        # CoreEngine starts at state 0, increments before deriving phase.
        next_state = tick % 10
        return {0: "3", 1: "6", 2: "9"}[next_state % 3]
    raise ValueError(engine)

def simulate(engine: str, items: int, ticks: int, change_probability: float,
             priority_fraction: float = 0.10, seed: int = 20261208) -> Result:
    if engine not in ("phase369", "core10_actual", "binary"):
        raise ValueError("unknown engine")
    if items < 1 or ticks < 3 or not 0 <= change_probability <= 1:
        raise ValueError("invalid workload dimensions")
    rng = random.Random(seed)
    priority_count = int(items * priority_fraction)
    priority = set(rng.sample(range(items), priority_count))
    truth = [0] * items
    seen = [0] * items
    dirty_since: list[int | None] = [None] * items
    ages: list[int] = []
    event_checks = priority_checks = full_checks = 0
    phase_counts = {"3": 0, "6": 0, "9": 0}

    for tick in range(1, ticks + 1):
        changed = []
        for item in range(items):
            if rng.random() < change_probability:
                truth[item] += 1
                changed.append(item)
                if dirty_since[item] is None:
                    dirty_since[item] = tick

        if engine in ("phase369", "core10_actual"):
            phase = phase_for(engine, tick)
            phase_counts[phase] += 1
            if phase == "3":
                targets = changed
                event_checks += len(targets)
            elif phase == "6":
                targets = [i for i in priority if seen[i] != truth[i]]
                priority_checks += len(targets)
            else:
                targets = range(items)
                full_checks += items
        elif tick % 3 == 0:
            # Full scan replaces event drain on this tick; no double counting.
            targets = range(items)
            full_checks += items
        else:
            targets = [i for i in range(items) if seen[i] != truth[i]]
            event_checks += len(targets)

        for item in targets:
            if seen[item] != truth[item] and dirty_since[item] is not None:
                ages.append(tick - dirty_since[item])
            seen[item] = truth[item]
            dirty_since[item] = None

    return Result(
        engine=engine, items=items, ticks=ticks,
        change_probability=change_probability,
        inspections=event_checks + priority_checks + full_checks,
        event_inspections=event_checks,
        priority_inspections=priority_checks,
        full_scan_inspections=full_checks,
        mean_stale_age_ticks=sum(ages) / len(ages) if ages else 0.0,
        max_stale_age_ticks=max(ages, default=0),
        final_consistent=(seen == truth),
        phase_counts=phase_counts,
    )

def build_report(ticks: int = 3000) -> dict:
    rows = []
    for items in (100, 1000, 10000):
        for rate in (0.005, 0.02, 0.10):
            strict = simulate("phase369", items, ticks, rate)
            actual = simulate("core10_actual", items, ticks, rate)
            binary = simulate("binary", items, ticks, rate)
            rows.append({
                "items": items,
                "change_probability": rate,
                "strict_369": asdict(strict),
                "core10_actual_mapping": asdict(actual),
                "binary": asdict(binary),
                "actual_vs_strict_inspection_delta_percent": (
                    100 * (actual.inspections / strict.inspections - 1)
                    if strict.inspections else 0.0
                ),
                "actual_vs_binary_inspection_savings_percent": (
                    100 * (1 - actual.inspections / binary.inspections)
                    if binary.inspections else 0.0
                ),
                "all_finish_consistent": (
                    strict.final_consistent and actual.final_consistent
                    and binary.final_consistent
                ),
            })
    return {
        "actual_core10_mapping": (
            "nextState=(state+1)%10; phase={0:3,1:6,2:9}[nextState%3]"
        ),
        "assumed_phase_work": {
            "3": "process changed items arriving on this tick",
            "6": "revalidate stale priority items",
            "9": "full consistency scan",
        },
        "baseline": (
            "binary: drain all stale events except every third tick, "
            "when a full scan replaces the event drain"
        ),
        "limitations": [
            "Inspection counts are a model, not measured CPU, battery, memory, or Android I/O.",
            "Phase meanings are an experimental interpretation, not a specification from the user.",
            "Lower inspection count must be evaluated together with stale age and correctness.",
            "Production Android CORE and app files are not modified."
        ],
        "results": rows,
    }

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--ticks", type=int, default=3000)
    p.add_argument("--output")
    a = p.parse_args()
    report = build_report(a.ticks)
    output = json.dumps(report, indent=2)
    if a.output:
        with open(a.output, "w", encoding="utf-8") as f:
            f.write(output + "\n")
    else:
        print(output)

if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Isolated phase-scheduler experiment; does not import or modify Android CORE.

Experimental interpretation (explicit assumption):
  phase 3: consume newly changed/event items;
  phase 6: revalidate stale priority items;
  phase 9: full consistency scan.

The binary baseline consumes all stale events every tick and performs the same
full scan every third tick. This deliberately compares a latency/inspection
trade-off, not two identical policies. Counts are modeled inspections, not
measured Android I/O or CPU time.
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

def simulate(engine: str, items: int, ticks: int, change_probability: float,
             priority_fraction: float = 0.10, seed: int = 20261208) -> Result:
    if engine not in ("phase369", "core10_actual", "binary"):
        raise ValueError("engine must be phase369 or binary")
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

        if engine == "phase369":
            phase = str(((tick - 1) % 3) * 3 + 3)
            phase_counts[phase] += 1
            if phase == "3":
                # Event/change queue: process only changes arriving this tick.
                event_checks += len(changed)
                targets = changed
            elif phase == "6":
                # Priority lane: revalidate only stale priority items.
                targets = [i for i in priority if seen[i] != truth[i]]
                priority_checks += len(targets)
            else:
                # Full consistency pass; every item is inspected.
                full_checks += items
                targets = range(items)
        else:
            # Binary event-driven baseline: drain all currently stale work now.
            targets = [i for i in range(items) if seen[i] != truth[i]]
            event_checks += len(targets)
            if tick % 3 == 0:
                full_checks += items
                targets = range(items)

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
            core = simulate("phase369", items, ticks, rate)
            binary = simulate("binary", items, ticks, rate)
            rows.append({
                "items": items, "change_probability": rate,
                "phase369": asdict(core), "core10_actual": asdict(actual), "binary": asdict(binary),
                "inspection_savings_percent": (
                    100 * (1 - core.inspections / binary.inspections)
                    if binary.inspections else 0.0
                ),
                "correctness_equal": core.final_consistent and actual.final_consistent and binary.final_consistent,\n                "actual_vs_strict_inspection_delta_percent": (100 * (actual.inspections / core.inspections - 1)) if core.inspections else 0.0,
            })
    return {
        "assumption": {
            "phase_3": "newly changed/event items",
            "phase_6": "stale priority items",
            "phase_9": "full consistency scan",
            "binary_baseline": "drain all stale events each tick + full scan every third tick",
        },
        "method": "same generated changes, item count, tick count, priority fraction, and full-scan cadence",
        "limitations": [
            "This is an abstract inspection-count simulation, not Android CPU, battery, memory, or I/O measurement.",
            "The phase meanings are an experimental interpretation, not a claim about the user's intended design.",
            "The baseline has lower event latency by design; inspection savings must be read alongside stale age.",
            "No production CORE or Android app files are imported or modified."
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

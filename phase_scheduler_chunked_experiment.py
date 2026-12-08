#!/usr/bin/env python3
"""Bounded-workload experiment for CORE-10 phase scheduling.

This is a deterministic abstract model, not an Android/device benchmark.
The chunked variant shares a per-tick inspection budget between event work,
priority revalidation, and an incremental full scan.
"""
from __future__ import annotations
import argparse
import json
import math
import random
from dataclasses import asdict, dataclass

@dataclass(frozen=True)
class Result:
    engine: str
    items: int
    workload_ticks: int
    total_ticks: int
    change_probability: float
    inspections: int
    peak_inspections_per_tick: int
    mean_inspections_per_tick: float
    event_inspections: int
    priority_inspections: int
    full_scan_inspections: int
    mean_stale_age_ticks: float
    max_stale_age_ticks: int
    max_pending_items: int
    scan_restarts_while_active: int
    final_consistent: bool
    phase_counts: dict[str, int]

def phase_for(engine: str, tick: int) -> str:
    if engine == "strict_369":
        return str(((tick - 1) % 3) * 3 + 3)
    if engine in ("core10_original", "core10_chunked"):
        next_state = tick % 10
        return {0: "3", 1: "6", 2: "9"}[next_state % 3]
    raise ValueError(engine)

def simulate(engine: str, items: int, ticks: int, change_probability: float,
             priority_fraction: float = 0.10, seed: int = 20261208) -> Result:
    allowed = ("strict_369", "core10_original", "core10_chunked", "binary")
    if engine not in allowed:
        raise ValueError("unknown engine")
    if items < 1 or ticks < 3 or not 0 <= change_probability <= 1:
        raise ValueError("invalid workload dimensions")

    rng = random.Random(seed)
    priority_count = max(1, int(items * priority_fraction)) if priority_fraction else 0
    priority = set(rng.sample(range(items), priority_count))
    truth = [0] * items
    seen = [0] * items
    dirty_since: list[int | None] = [None] * items
    pending: set[int] = set()
    ages: list[int] = []
    phase_counts = {"3": 0, "6": 0, "9": 0}
    per_tick: list[int] = []
    event_checks = priority_checks = full_checks = 0
    max_pending = 0
    scan_restarts = 0
    scan_cursor: int | None = None
    budget = max(1, math.ceil(items / 3)) if engine == "core10_chunked" else items

    def reconcile(item: int, tick: int) -> None:
        if seen[item] != truth[item] and dirty_since[item] is not None:
            ages.append(tick - dirty_since[item])
        seen[item] = truth[item]
        dirty_since[item] = None
        pending.discard(item)

    tick = 0
    # Workload interval.
    for tick in range(1, ticks + 1):
        changed = []
        for item in range(items):
            if rng.random() < change_probability:
                truth[item] += 1
                changed.append(item)
                if dirty_since[item] is None:
                    dirty_since[item] = tick
                pending.add(item)
        max_pending = max(max_pending, len(pending))
        phase = phase_for(engine, tick) if engine != "binary" else ("9" if tick % 3 == 0 else "3")
        phase_counts[phase] += 1
        used = 0

        if engine == "binary":
            if tick % 3 == 0:
                targets = range(items)
                full_checks += items
                for item in targets:
                    reconcile(item, tick)
                used += items
            else:
                targets = sorted(pending)
                event_checks += len(targets)
                for item in targets:
                    reconcile(item, tick)
                used += len(targets)

        elif engine in ("strict_369", "core10_original"):
            if phase == "3":
                targets = changed
                event_checks += len(targets)
            elif phase == "6":
                targets = sorted(i for i in pending if i in priority)
                priority_checks += len(targets)
            else:
                targets = range(items)
                full_checks += items
            for item in targets:
                reconcile(item, tick)
            used += len(targets)

        else:  # core10_chunked
            remaining = budget
            # Serve the phase-specific queue first, but never exceed the tick budget.
            if phase == "3":
                targets = sorted(pending)[:remaining]
                event_checks += len(targets)
                for item in targets:
                    reconcile(item, tick)
                used += len(targets)
                remaining -= len(targets)
            elif phase == "6":
                targets = sorted(i for i in pending if i in priority)[:remaining]
                priority_checks += len(targets)
                for item in targets:
                    reconcile(item, tick)
                used += len(targets)
                remaining -= len(targets)

            if phase == "9":
                if scan_cursor is None:
                    scan_cursor = 0
                else:
                    scan_restarts += 1

            # Continue the active full scan in bounded slices, including across phases.
            if scan_cursor is not None and remaining:
                end = min(items, scan_cursor + remaining)
                targets = range(scan_cursor, end)
                full_checks += end - scan_cursor
                for item in targets:
                    reconcile(item, tick)
                used += end - scan_cursor
                scan_cursor = None if end >= items else end

        per_tick.append(used)
        max_pending = max(max_pending, len(pending))

    # Quiet drain: measure how many additional bounded ticks are needed to
    # reach a consistent state after arrivals stop.
    drain_guard = 0
    while (pending or scan_cursor is not None or seen != truth) and drain_guard < 10000:
        drain_guard += 1
        tick += 1
        phase = phase_for(engine, tick) if engine != "binary" else ("9" if tick % 3 == 0 else "3")
        phase_counts[phase] += 1
        used = 0
        if engine == "binary":
            if tick % 3 == 0:
                for item in range(items):
                    reconcile(item, tick)
                full_checks += items
                used += items
            else:
                targets = sorted(pending)
                for item in targets:
                    reconcile(item, tick)
                event_checks += len(targets)
                used += len(targets)
        elif engine in ("strict_369", "core10_original"):
            if phase == "3":
                targets = sorted(pending)
                event_checks += len(targets)
            elif phase == "6":
                targets = sorted(i for i in pending if i in priority)
                priority_checks += len(targets)
            else:
                targets = range(items)
                full_checks += items
            for item in targets:
                reconcile(item, tick)
            used += len(targets)
        else:
            remaining = budget
            if phase == "3":
                targets = sorted(pending)[:remaining]
                event_checks += len(targets)
                for item in targets:
                    reconcile(item, tick)
                used += len(targets)
                remaining -= len(targets)
            elif phase == "6":
                targets = sorted(i for i in pending if i in priority)[:remaining]
                priority_checks += len(targets)
                for item in targets:
                    reconcile(item, tick)
                used += len(targets)
                remaining -= len(targets)
            if phase == "9" and scan_cursor is None:
                scan_cursor = 0
            if scan_cursor is not None and remaining:
                end = min(items, scan_cursor + remaining)
                full_checks += end - scan_cursor
                for item in range(scan_cursor, end):
                    reconcile(item, tick)
                used += end - scan_cursor
                scan_cursor = None if end >= items else end
        per_tick.append(used)
        max_pending = max(max_pending, len(pending))

    total = event_checks + priority_checks + full_checks
    return Result(
        engine=engine, items=items, workload_ticks=ticks, total_ticks=tick,
        change_probability=change_probability, inspections=total,
        peak_inspections_per_tick=max(per_tick, default=0),
        mean_inspections_per_tick=total / len(per_tick) if per_tick else 0.0,
        event_inspections=event_checks, priority_inspections=priority_checks,
        full_scan_inspections=full_checks,
        mean_stale_age_ticks=sum(ages) / len(ages) if ages else 0.0,
        max_stale_age_ticks=max(ages, default=0), max_pending_items=max_pending,
        scan_restarts_while_active=scan_restarts,
        final_consistent=(seen == truth and not pending and scan_cursor is None),
        phase_counts=phase_counts,
    )

def build_report(ticks: int = 3000) -> dict:
    rows = []
    engines = ("binary", "strict_369", "core10_original", "core10_chunked")
    for items in (100, 1000, 10000):
        for rate in (0.005, 0.02, 0.10):
            results = {name: asdict(simulate(name, items, ticks, rate)) for name in engines}
            rows.append({
                "items": items,
                "change_probability": rate,
                "results": results,
                "chunked_vs_original_peak_reduction_percent": (
                    100 * (1 - results["core10_chunked"]["peak_inspections_per_tick"]
                           / results["core10_original"]["peak_inspections_per_tick"])
                    if results["core10_original"]["peak_inspections_per_tick"] else 0.0
                ),
                "chunked_vs_original_inspection_delta_percent": (
                    100 * (results["core10_chunked"]["inspections"]
                           / results["core10_original"]["inspections"] - 1)
                    if results["core10_original"]["inspections"] else 0.0
                ),
                "all_finish_consistent": all(results[name]["final_consistent"] for name in engines),
            })
    return {
        "model": "bounded per-tick inspection budget; chunk size ceil(items/3)",
        "phase_roles": {
            "3": "drain pending changed items",
            "6": "revalidate pending priority items",
            "9": "start or continue a full scan in bounded chunks"
        },
        "fairness_notes": [
            "All engines receive the same deterministic random change stream for each workload.",
            "Chunked CORE-10 has a total inspection budget of ceil(items/3) per tick.",
            "Event and priority work use the same budget before the scan slice.",
            "Quiet drain ticks are included in total_ticks and inspection metrics.",
            "This is an abstract operation-count model, not CPU, battery, memory, or Android I/O measurement."
        ],
        "results": rows
    }

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--ticks", type=int, default=3000)
    parser.add_argument("--output")
    args = parser.parse_args()
    report = build_report(args.ticks)
    output = json.dumps(report, indent=2)
    if args.output:
        with open(args.output, "w", encoding="utf-8") as handle:
            handle.write(output + "\n")
    else:
        print(output)

if __name__ == "__main__":
    main()

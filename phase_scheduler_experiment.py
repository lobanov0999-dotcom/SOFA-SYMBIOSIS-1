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

        if engine in ("phase369", "core10_actual"):
            if engine == "phase369":
                phase = str(((tick - 1) % 3) * 3 + 3)
            else:
                # Exact mapping from CoreEngine.kt: increment modulo ten,
                # then map nextState % 3 to phase 3, 6, or 9.
                next_state = tick % 10
                phase = {"0": "3", "1": "6", "2": "9"}[str(next_state % 3)]
            phase_counts[phase] += 1
            if phase == "3":
                event_checks += len(changed)
                targets = changed
            elif phase == "6":
                targets = [i for i in priority if seen[i] != truth[i]]
                priority_checks += len(targets)
            else:
                full_checks += items
                targets = range(items)
        else:
            # Binary baseline drains all stale events immediately, with a
            # full consistency pass every third tick.
            targets = [i for i in range(items) if seen[i] != truth[i]]
            event_checks += len(targets)
            if tick % 3 == 0:
                full_checks += items
                targets = range(items)


#!/usr/bin/env python3
"""Reproducible CORE-10 vs binary-state scheduler comparison.

Both variants share identical density traces, EMA, thresholds, and HOLD
semantics. Only the metadata counter differs. Timings are Python diagnostics,
not Android benchmarks. Estimated item counts are a deterministic work model.
"""
from __future__ import annotations
import argparse, json, math, statistics, time
from dataclasses import dataclass
from typing import Callable

SPARSE, DENSE = 0.28, 0.38
PREV_WEIGHT, SAMPLE_WEIGHT = 0.65, 0.35
ITEMS, TICKS = 10_000, 10_000

@dataclass(frozen=True)
class Scenario:
    name: str
    density_at: Callable[[int], float]

def scenarios(n=TICKS):
    return [
        Scenario("sparse", lambda _: .05),
        Scenario("dense", lambda _: .75),
        Scenario("medium", lambda _: .33),
        Scenario("short_bursts", lambda i: .85 if i % 100 < 5 else .05),
        Scenario("alternating", lambda i: .05 if i % 2 == 0 else .85),
        Scenario("gradual_ramp", lambda i: i / (n - 1)),
        Scenario("deterministic_noise", lambda i: ((i * 37) % 100) / 100),
        Scenario("threshold_edges", lambda i: .28 if i % 2 == 0 else .38),
        Scenario("rare_spikes", lambda i: .95 if i % 250 == 0 else .10),
        Scenario("four_regimes", lambda i: (.05, .33, .75, .12)[min(i // (n // 4), 3)]),
    ]

def bounded(x):
    if math.isnan(x): return 0.0
    return min(1.0, max(0.0, x))

def ema(previous, sample):
    d = bounded(sample)
    if not math.isfinite(previous) or previous < 0: return d
    return .65 * min(1.0, max(0.0, previous)) + .35 * d

def choose(value):
    if value < SPARSE: return "EVENTS"
    if value > DENSE: return "FULL_SCAN"
    return "HOLD"

def phase(state):
    return (3, 6, 9)[state % 3]

def run(engine, scenario, items=ITEMS, ticks=TICKS):
    if engine not in ("core10", "binary"): raise ValueError(engine)
    state, smooth, active = 0, -1.0, "EVENTS"
    counts = {"EVENTS": 0, "FULL_SCAN": 0, "HOLD": 0}
    effective = {"EVENTS": 0, "FULL_SCAN": 0}
    work, phase_ops = 0, 0
    start = time.perf_counter_ns()
    for tick in range(ticks):
        density = bounded(scenario.density_at(tick))
        smooth = ema(smooth, density)
        decision = choose(smooth)
        counts[decision] += 1
        if decision != "HOLD": active = decision
        effective[active] += 1
        work += math.ceil(density * items) if active == "EVENTS" else items
        if engine == "core10":
            state = (max(0, min(9, state)) + 1) % 10
            phase_ops += 1
            current_phase = phase(state)
        else:
            state = (state + 1) % 2
            current_phase = None
    elapsed = time.perf_counter_ns() - start
    return {
        "decisions": counts, "effective": effective, "estimated_items": work,
        "final_state": state, "final_phase": current_phase,
        "phase_calculations": phase_ops, "elapsed_ns": elapsed,
    }

def compare(scenario, repeats=7, items=ITEMS, ticks=TICKS):
    a_runs = [run("core10", scenario, items, ticks) for _ in range(repeats)]
    b_runs = [run("binary", scenario, items, ticks) for _ in range(repeats)]
    a, b = a_runs[-1], b_runs[-1]
    assert a["decisions"] == b["decisions"]
    assert a["effective"] == b["effective"]
    assert a["estimated_items"] == b["estimated_items"]
    am = statistics.median(x["elapsed_ns"] for x in a_runs)
    bm = statistics.median(x["elapsed_ns"] for x in b_runs)
    return {
        "scenario": scenario.name, "ticks": ticks, "items": items,
        "decisions": a["decisions"], "effective_ticks": a["effective"],
        "estimated_items_processed": a["estimated_items"],
        "core10": {"final_state": a["final_state"], "final_phase": a["final_phase"],
                   "phase_calculations": a["phase_calculations"], "median_ns_per_tick": am/ticks},
        "binary": {"final_state": b["final_state"], "phase_calculations": b["phase_calculations"],
                   "median_ns_per_tick": bm/ticks},
        "binary_over_core10_timing_ratio": bm/am if am else None,
    }

def build_report(repeats=7, items=ITEMS, ticks=TICKS):
    return {
        "method": {
            "same_inputs_ema_thresholds_and_hold_semantics": True,
            "ema": "0.65 * previous + 0.35 * sample",
            "thresholds": {"EVENTS_below": SPARSE, "FULL_SCAN_above": DENSE},
            "HOLD": "retains previous active strategy, matching Android MainActivity",
            "work_model": "EVENTS=ceil(density*items), FULL_SCAN=items",
            "limitations": [
                "Estimated work is a model, not measured Android I/O.",
                "Python timings are not phone CPU, battery, or memory measurements.",
                "The scheduler policy is intentionally identical; no superiority is assumed."
            ],
        },
        "results": [compare(s, repeats, items, ticks) for s in scenarios(ticks)]
    }

def markdown(report):
    lines = [
        "# CORE-10 vs binary-state scheduler",
        "",
        "Same traces, EMA, thresholds and HOLD semantics. Only state bookkeeping differs.",
        "Python timing is diagnostic only; estimated work is a deterministic model.",
        "",
        "| Scenario | EVENTS | FULL_SCAN | HOLD | Estimated items | CORE-10 ns/tick | Binary ns/tick |",
        "|---|---:|---:|---:|---:|---:|---:|",
    ]
    for r in report["results"]:
        d = r["decisions"]
        lines.append(f"| {r['scenario']} | {d['EVENTS']} | {d['FULL_SCAN']} | {d['HOLD']} | {r['estimated_items_processed']} | {r['core10']['median_ns_per_tick']:.1f} | {r['binary']['median_ns_per_tick']:.1f} |")
    lines += ["", "CORE-10 computes an additional 3/6/9 phase marker. Identical policy/work is expected because policy inputs are held equal.", ""]
    return "\n".join(lines)

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--ticks", type=int, default=TICKS)
    p.add_argument("--items", type=int, default=ITEMS)
    p.add_argument("--repeats", type=int, default=7)
    p.add_argument("--format", choices=("json", "markdown"), default="json")
    p.add_argument("--output")
    a = p.parse_args()
    if a.ticks < 4 or a.items < 1 or a.repeats < 1: p.error("invalid workload dimensions")
    report = build_report(a.repeats, a.items, a.ticks)
    output = markdown(report) if a.format == "markdown" else json.dumps(report, indent=2)
    if a.output:
        with open(a.output, "w", encoding="utf-8") as f: f.write(output + "\n")
    else: print(output)

if __name__ == "__main__": main()

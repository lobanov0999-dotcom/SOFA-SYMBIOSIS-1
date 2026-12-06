# SOFA CORE LAB v0

Status: isolated experiment harness; not a production scheduler
Date: 2026-12-06

## Safety boundary

- The production `CoreEngine.kt` is the immutable baseline for this experiment.
- Candidate algorithms live only inside the test harness.
- No candidate is wired into the Android UI, task queue, or local gateway.
- No production CORE state, phase mapping, EMA weight, or threshold is changed.
- Promotion requires a separate review and explicit user approval.

## Experimental candidates

All candidates process the same deterministic ten workloads, each for 10,000 ticks:

| Candidate | Single changed dimension |
|---|---|
| BASELINE | Existing `CoreEngine.decide` |
| FAST_EMA | EMA sample weight 0.55 |
| STABLE_EMA | EMA sample weight 0.20 |
| WIDE_THRESHOLDS | Sparse/dense thresholds 0.25 / 0.42 |

The scenarios cover sparse and dense load, medium load, bursts, alternating input, ramp, deterministic noise, threshold edges, rare spikes, and regime changes.

## Recorded metrics

- Strategy distribution: EVENTS / FULL_SCAN / HOLD.
- Strategy changes per run.
- Mean absolute tracking error between smoothed density and the input sample.
- Phase counts for 3, 6, and 9.

The harness verifies that every candidate preserves the same 10-state progression and phase distribution. It does not claim CPU speed, battery, RAM, or real-device throughput improvements: those require Android device benchmarks on the target phone, with controlled thermal and battery conditions.

## Interpretation rules

1. Compare candidates scenario-by-scenario against BASELINE.
2. Do not collapse different metrics into one unsupported "improvement percentage".
3. A lower tracking error is not automatically better; responsiveness, strategy churn, and workload cost must also be considered.
4. Preserve raw test output and record the device/runtime when measuring real performance.
5. A candidate that wins one workload but regresses another is a trade-off, not a universal improvement.

## Next validation

Add Android instrumentation/device benchmarks for execution time, allocations, memory pressure, battery/thermal impact, and long-run stability. Only then consider a production change, behind a reversible feature flag and after explicit approval.

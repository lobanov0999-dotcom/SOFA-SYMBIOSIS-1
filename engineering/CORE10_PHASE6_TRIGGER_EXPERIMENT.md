# CORE-10 phase-6 trigger hypothesis — observation protocol

Status: non-invasive experiment specification. No CORE-10 implementation changes are authorized or made by this document.

## Question

Does phase **6** merely label one position in the existing 3–6–9 cycle, or does reaching phase 6 produce an additional, independently observable change in scheduler behavior?

## What the current implementation predicts

The known CORE-10 implementation advances the state by one modulo 10 and derives the displayed phase from the next state modulo 3:

- remainder 0 -> phase 3
- remainder 1 -> phase 6
- remainder 2 -> phase 9

The scheduling strategy is selected from the EMA and its thresholds (EVENTS below 0.28, HOLD from 0.28 through 0.38, FULL_SCAN above 0.38). In the implementation reviewed so far, the phase is not an input to that strategy selection.

Therefore, with identical density and previous EMA, the expected strategy is the same at phases 3, 6, and 9. The phase label and next state will differ as expected. This is the null hypothesis, not a measured result from a fresh device run.

## Hypotheses

- **H0 — phase is descriptive:** phase 6 has no independent effect. With identical numeric inputs, the strategy and other non-phase outputs are identical across phases.
- **H1 — phase-6 effect:** phase 6 is associated with a repeatable additional output or state transition not explained by the documented state increment, phase mapping, EMA, or thresholds.
- **H2 — apparent effect from confounding:** a difference near phase 6 is caused by different EMA history, density, timing, app lifecycle, or another changing input.

Do not call H1 supported merely because the journal prints 6, or because the cycle advances at that point.

## Experiment A — controlled input comparison

Use the same build and unchanged CORE-10 code. For each test, hold density and previous EMA constant while selecting starting states that produce each next phase:

| Next phase | Example starting CORE states |
|---|---|
| 3 | 2, 5, 8 |
| 6 | 0, 3, 6 |
| 9 | 1, 4, 7 |

The examples follow the known increment-by-one and modulo-3 phase mapping. Confirm them against the exact app build before testing.

Run the same input set at three representative density levels:
- sparse: 0.20
- middle band: 0.33
- dense: 0.45

Use a controlled previous EMA for each comparison, and repeat each phase/input combination at least 30 times if the app permits reproducible setup. If the app cannot set the previous EMA or starting state directly, do not pretend the phone test is controlled; use journal runs as observational data and record the uncontrolled variables.

Expected strategy under the known thresholds is EVENTS, HOLD, and FULL_SCAN respectively, provided the EMA itself falls in the corresponding band. Density alone does not determine strategy; EMA does.

## Experiment B — natural-cycle observation

Run the app without changing its core or forcing a desired phase. Capture consecutive journal entries across multiple complete cycles and, where practical, at low, middle, and high slider settings.

For each entry record:
- run/build identifier;
- timestamp and sequence number;
- CORE state before and after, if available;
- displayed phase;
- density input;
- previous and resulting EMA, if available;
- selected strategy;
- any additional event, counter, or output actually exposed by the app;
- whether the app was just started/resumed or had been running continuously.

Mark the slider as **synthetic input**, not measured device load. Do not infer CPU or memory load from it.

## What counts as evidence

A possible phase-6 effect requires all of the following:
1. A specific additional output or transition is named before reviewing results.
2. The effect occurs at phase 6 and not comparably at phases 3 or 9 under matched inputs.
3. It repeats across independent cycles and is not explained by EMA, density, state increment, app restart, or timing.
4. The result can be reproduced from the same build and raw journal entries.
5. The exact code path responsible can be identified before claiming a mechanism.

If only the phase label changes, that is the expected mapping, not a trigger. If the strategy changes while EMA/input conditions are not matched, the result is inconclusive.

## Reporting template

For every run, separate:
- **Observation:** exactly what the journal or app displayed.
- **Interpretation:** the simplest explanation consistent with the code.
- **Alternative explanations:** input history, EMA, timing, lifecycle, logging order, or build differences.
- **Conclusion:** supported, not supported, or inconclusive.

Do not change phase mapping, EMA coefficients, thresholds, journal schema, or state progression to make a pattern appear. Do not add a phase-6 branch until the effect is independently demonstrated and the owner explicitly approves a separate implementation change.

## Current status

- Static expectation from the known code: no phase-specific strategy trigger is present in the reviewed logic.
- Controlled phone experiment: not yet run in this document.
- Natural-cycle journal evidence: requires fresh consecutive exports with enough fields to compare inputs and outputs.
- Conclusion: **hypothesis open; no hidden phase-6 trigger established.**

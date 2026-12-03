# SOFA hybrid reasoning architecture: CORE-10 + nine analysis axes

Status: design specification only. This document does not claim that nine axes create a more capable neural model. It defines a testable orchestration layer around a language model.

## Design principle

Use the representation best suited to each layer:

- **Binary:** ordinary machine storage, transport, arithmetic, and model tensor execution remain binary underneath.
- **CORE-10:** the existing ten-state scheduler decides when to sample, hold, or perform a fuller pass. Its implementation is unchanged.
- **Nine analysis axes:** a structured review of a candidate answer. The axes are not nine physical dimensions, not a new numeral base, and not nine independent neural networks.
- **Language model:** generates candidate reasoning and answers. The model remains the source of semantic inference; the scheduler and rubric organize and check its work.

## The nine axes

1. **Goal and intent** — what is actually being asked; constraints and success condition.
2. **Evidence** — which claims are supported, missing, or merely assumed.
3. **Logic** — consistency, valid inference, and contradictions.
4. **Causality** — mechanisms, dependencies, and distinction between correlation and cause.
5. **Context** — relevant conversation and domain context; avoid irrelevant memory.
6. **Time and state** — ordering, freshness, state transitions, and whether information may be stale.
7. **Alternatives** — competing explanations, approaches, and counterexamples.
8. **Risk and uncertainty** — failure modes, confidence, safety boundaries, and unknowns.
9. **Verification and action** — what can be checked, measurable acceptance criteria, and the smallest reversible next step.

## Processing sequence

1. Receive a task and preserve its original wording.
2. Use CORE-10 unchanged to select the existing scheduling strategy.
3. Ask the model for a candidate answer.
4. Review the candidate against all nine axes. Record evidence and unresolved questions, not just numeric scores.
5. If a critical axis exposes a gap, request a focused revision or verification pass.
6. Return the answer with uncertainty stated plainly.
7. Store only explicitly permitted local notes. Never allow model output or axis scores to modify CORE-10 automatically.

The nine-axis review can be skipped for trivial requests and expanded for complex or high-impact tasks. The policy for when to invoke it must be measured for latency and quality.

## Data contract for a future implementation

A review record may contain:
- task identifier (non-personal random ID);
- axis identifier;
- short finding;
- evidence references or quoted input spans;
- status: `supported`, `gap`, `conflict`, or `not_applicable`;
- optional confidence estimate with a documented calibration method.

Do not store hidden chain-of-thought. Store concise findings, evidence pointers, decisions, and verification outcomes. Do not log secrets or full private conversations by default.

## Evaluation plan

Compare three configurations on the same frozen task set:

- **A — Model only:** same model, no CORE-10 orchestration and no nine-axis review.
- **B — Model + CORE-10:** same model with the existing scheduler; no nine-axis review.
- **C — Model + CORE-10 + nine-axis review:** same model, same prompts and task set, with the review layer.

Measure:
- factual accuracy against answer keys or expert labels;
- reasoning/constraint satisfaction using a predeclared rubric;
- calibration (e.g. Brier score where probabilities are elicited);
- critical error and contradiction rate;
- latency, token use, memory, and compute cost;
- repeatability across multiple runs.

Keep model version, decoding settings, hardware, prompts, and task set fixed. Randomize run order where practical. Report sample size and confidence intervals. Do not select only tasks where the new layer is expected to win.

## Falsifiable hypotheses

- H1: the nine-axis review reduces omissions and unsupported claims on complex tasks.
- H2: it may increase latency and token use.
- H3: it may provide little or no benefit on simple tasks.
- H4: CORE-10 scheduling may reduce unnecessary full reviews under sparse workloads, but this must be measured against a simple baseline.

A result supports an improvement only if the predefined quality metric improves without unacceptable regressions in critical errors, latency, or resource use. A score produced by the framework is not proof of intelligence.

## Invariants

- Do not change CORE-10 states, phase mapping (3–6–9), EMA coefficients, thresholds, or journal schema in this experiment.
- Do not tune the rubric after seeing test outcomes without versioning it and rerunning the full comparison.
- Keep observations, hypotheses, and confirmed results separate.
- The model cannot grant itself permissions, execute actions, or rewrite its own core based on its output.

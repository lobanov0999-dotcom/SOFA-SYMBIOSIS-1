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

## Adaptive thinking modes

The intended behavior is to vary analysis depth with task complexity and time budget, not to run the most expensive path on every request.

- **Fast pass:** quickly identify intent, constraints, and the highest-risk uncertainty; produce a concise candidate. Escalate if a critical gap is detected.
- **Deep pass:** examine all nine axes for the same task, reconcile conflicts, compare alternatives, and run verification where possible.
- **Adaptive pass:** begin with a fast pass, then expand only the axes that reveal uncertainty, contradiction, missing evidence, or high impact.

A future implementation may execute independent axis checks concurrently, then perform a synthesis step that reconciles their findings. This is logical parallelism at the orchestration level. It does not imply that every neuron in a neural network is literally active or synchronized at once. Actual model execution depends on architecture, hardware, batching, memory bandwidth, and runtime scheduling. Parallel checks also consume additional compute and must be benchmarked.

The phrase "one-second overview, two-second calculation" is a performance target to test, not a guaranteed response time. Measure latency distributions (including p50 and p95) on the actual target hardware and across task sizes.

CORE-10 remains unchanged. The fast/deep/adaptive policy is a separate orchestration layer until a reviewed experiment demonstrates how it should interact with the existing scheduler.

## Compact data representation: hypothesis and trade-offs

The engineering goal is to reduce storage, memory traffic, and transfer size where possible, while preserving answer quality. It is not possible to remove binary representation from ordinary digital hardware merely by describing values in base 9 or base 10: the underlying bits still encode the data.

Candidate techniques to test independently:

- **Quantization:** represent model weights or activations with fewer bits (for example, 8-bit or 4-bit instead of 16-bit/32-bit). This can reduce memory use and bandwidth, but may reduce accuracy or stability.
- **Sparse representation:** store only nonzero or changed values when data is genuinely sparse; include index/metadata overhead in measurements.
- **Delta/event encoding:** store changes from a prior state rather than repeating unchanged state.
- **Packed categorical states:** encode small finite state identifiers using the minimum fixed-width bit field needed; for ten states, four bits encode one state, with six unused patterns.
- **Entropy coding:** compress stored or transmitted data when its distribution contains redundancy; account for encode/decode cost and random-access limitations.

Do not assume that fewer bits always means faster inference. Decoding overhead, memory alignment, hardware support, cache behavior, and parallel access patterns can reverse the expected benefit. Keep model-weight compression separate from CORE-10 state encoding and from the nine-axis review records.

## Processing sequence

1. Receive a task and preserve its original wording.
2. Use CORE-10 unchanged to select the existing scheduling strategy.
3. Choose fast, deep, or adaptive review in the separate orchestration layer.
4. Ask the model for a candidate answer.
5. Review the candidate against the selected axes. In deep mode, cover all nine. Record evidence and unresolved questions, not just numeric scores.
6. If a critical axis exposes a gap, request a focused revision or verification pass.
7. Return the answer with uncertainty stated plainly.
8. Store only explicitly permitted local notes. Never allow model output or axis scores to modify CORE-10 automatically.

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

Compare at least these configurations on the same frozen task set:

- **A — Model only:** same model, no CORE-10 orchestration and no nine-axis review.
- **B — Model + CORE-10:** same model with the existing scheduler; no nine-axis review.
- **C — Model + CORE-10 + nine-axis review:** same model, same prompts and task set, with the review layer.
- **D — Model + CORE-10 + adaptive modes:** same model with fast/deep/adaptive selection and the nine-axis review policy.

Separately compare data formats on identical model/task inputs: baseline precision, 8-bit, 4-bit where supported; dense versus sparse/event representation where applicable; and raw versus entropy-compressed storage/transfer. Do not conflate storage compression with compute speed.

Measure:
- factual accuracy against answer keys or expert labels;
- reasoning/constraint satisfaction using a predeclared rubric;
- calibration (e.g. Brier score where probabilities are elicited);
- critical error and contradiction rate;
- latency, token use, memory, and compute cost;
- model quality after quantization;
- encoded size and encode/decode time;
- repeatability across multiple runs.

Keep model version, decoding settings, hardware, prompts, and task set fixed. Randomize run order where practical. Report sample size and confidence intervals. Do not select only tasks where the new layer is expected to win.

## Falsifiable hypotheses

- H1: the nine-axis review reduces omissions and unsupported claims on complex tasks.
- H2: it may increase latency and token use.
- H3: it may provide little or no benefit on simple tasks.
- H4: CORE-10 scheduling may reduce unnecessary full reviews under sparse workloads, but this must be measured against a simple baseline.
- H5: lower-bit model representations can reduce memory and bandwidth requirements, with a possible quality trade-off.
- H6: adaptive review can approach deep-pass quality on complex tasks while using less compute on simple tasks.

A result supports an improvement only if the predefined quality metric improves without unacceptable regressions in critical errors, latency, or resource use. A score produced by the framework is not proof of intelligence.

## Invariants

- Do not change CORE-10 states, phase mapping (3–6–9), EMA coefficients, thresholds, or journal schema in this experiment.
- Do not tune the rubric after seeing test outcomes without versioning it and rerunning the full comparison.
- Keep observations, hypotheses, and confirmed results separate.
- The model cannot grant itself permissions, execute actions, or rewrite its own core based on its output.

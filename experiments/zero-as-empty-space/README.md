# Zero-as-empty-space model (experimental)

Status: hypothesis/specification only. This document does not change the production CORE-10 engine.

## Agreed working interpretation

- The model keeps the existing ten labels: `0,1,2,3,4,5,6,7,8,9`.
- `0` has a distinguished semantic role: **empty space / blank / absence of content**.
- `1` is its conceptual counterpart: **presence / first occupied value**.
- `2..9` retain their existing meanings and ordering.
- The existing CORE-10 state progression and phase mapping (including the observed 3–6–9 pattern) remain unchanged for this experiment.
- The analogy “zero is a space” is semantic. It does **not** mean replacing the ASCII/UTF-8 space character with a zero byte, changing binary encoding, or claiming that an empty slot costs zero physical bits.

## Minimal abstract model

Treat each position as a symbol from the same ten-symbol alphabet. For this hypothesis, interpret symbol `0` as an explicit empty position and symbols `1..9` as occupied positions carrying one of nine values.

Examples:

| Sequence | Interpretation |
|---|---|
| `0` | one explicitly empty position |
| `1` | one occupied position with value 1 |
| `1,0,2` | value 1, an empty position, then value 2 |
| `3,6,9` | three occupied values; the existing phase observation is not redefined |

An explicit empty marker is not the same thing as a missing position in a data structure. A missing position has no symbol; `0` is a symbol whose meaning is “empty”.

## Invariants for any prototype

1. Do not alter `CoreEngine`, its thresholds, EMA, state increment, or phase mapping.
2. Do not silently reinterpret existing journal values or migrate stored data.
3. Keep this model in a separate experimental module/branch.
4. Compare it against a baseline using identical input sequences and workloads.
5. Record storage size, encode/decode cost, ambiguity, and information loss. Do not claim compression or energy savings without measurements.
6. Preserve the distinction between a semantic blank and a character-encoding space (for example, ASCII/UTF-8 U+0020).

## Questions left open (must be decided before implementation)

- Is `0` only an empty position, or does it also separate adjacent data blocks?
- Can an ordinary numeric zero ever be payload data? If yes, it needs an unambiguous escape/tag rule.
- Are leading, trailing, and repeated empty positions significant?
- What exact binary wire format represents the ten symbols?

Until these are answered, this is a precise hypothesis, not a finished compression format.

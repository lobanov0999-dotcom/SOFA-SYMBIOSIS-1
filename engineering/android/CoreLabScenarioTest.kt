package com.sofa.symbiosis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Offline experiment harness. It never replaces or mutates CoreEngine.
 * Candidates change exactly one parameter family at a time.
 */
class CoreLabScenarioTest {
    private enum class Candidate { BASELINE, FAST_EMA, STABLE_EMA, WIDE_THRESHOLDS }
    private data class Scenario(val name: String, val sampleAt: (Int) -> Double)
    private data class Metrics(
        val events: Int,
        val fullScans: Int,
        val holds: Int,
        val strategyChanges: Int,
        val meanAbsoluteTrackingError: Double,
        val phase3: Int,
        val phase6: Int,
        val phase9: Int
    )

    @Test fun candidatesRunIdenticalWorkloadsAndPreserveTenStatePhaseCycle() {
        val ticks = 10_000
        val scenarios = listOf(
            Scenario("sparse") { 0.05 },
            Scenario("dense") { 0.75 },
            Scenario("medium") { 0.33 },
            Scenario("short_bursts") { if (it % 100 in 0..4) 0.85 else 0.05 },
            Scenario("alternating") { if (it % 2 == 0) 0.05 else 0.85 },
            Scenario("gradual_ramp") { it.toDouble() / (ticks - 1) },
            Scenario("deterministic_noise") { ((it * 37) % 100) / 100.0 },
            Scenario("threshold_edges") { if (it % 2 == 0) 0.28 else 0.38 },
            Scenario("rare_spikes") { if (it % 250 == 0) 0.95 else 0.10 },
            Scenario("four_regimes") {
                when (it / 2500) { 0 -> 0.05; 1 -> 0.33; 2 -> 0.75; else -> 0.12 }
            }
        )

        assertEquals(10, scenarios.size)
        val allMetrics = mutableMapOf<Candidate, MutableList<Metrics>>()
        Candidate.values().forEach { candidate ->
            allMetrics[candidate] = scenarios.map { scenario ->
                runScenario(candidate, scenario, ticks)
            }.toMutableList()
        }

        // State and phase schedule are invariant across all experimental variants.
        val baseline = allMetrics.getValue(Candidate.BASELINE)
        Candidate.values().filter { it != Candidate.BASELINE }.forEach { candidate ->
            allMetrics.getValue(candidate).forEachIndexed { index, metric ->
                val reference = baseline[index]
                assertEquals(reference.phase3, metric.phase3)
                assertEquals(reference.phase6, metric.phase6)
                assertEquals(reference.phase9, metric.phase9)
            }
        }

        Candidate.values().forEach { candidate ->
            allMetrics.getValue(candidate).forEachIndexed { index, m ->
                assertEquals(ticks, m.events + m.fullScans + m.holds)
                assertEquals(ticks * 4 / 10, m.phase3)
                assertEquals(ticks * 3 / 10, m.phase6)
                assertEquals(ticks * 3 / 10, m.phase9)
                assertTrue(m.meanAbsoluteTrackingError.isFinite())
                println(
                    "CORE_LAB candidate=${candidate.name},scenario=${scenarios[index].name}," +
                        "EVENTS=${m.events},FULL_SCAN=${m.fullScans},HOLD=${m.holds}," +
                        "strategy_changes=${m.strategyChanges}," +
                        "mean_abs_tracking_error=${"%.6f".format(java.util.Locale.US, m.meanAbsoluteTrackingError)}," +
                        "phase3=${m.phase3},phase6=${m.phase6},phase9=${m.phase9}"
                )
            }
        }
    }

    private fun runScenario(candidate: Candidate, scenario: Scenario, ticks: Int): Metrics {
        var state = 0
        var ema = -1.0
        var previousStrategy: String? = null
        var events = 0
        var fullScans = 0
        var holds = 0
        var changes = 0
        var errorSum = 0.0
        var phase3 = 0
        var phase6 = 0
        var phase9 = 0

        repeat(ticks) { tick ->
            val sample = scenario.sampleAt(tick).coerceIn(0.0, 1.0)
            val decision = when (candidate) {
                Candidate.BASELINE -> CoreEngine.decide(state, sample, ema)
                Candidate.FAST_EMA -> experimentalDecision(state, sample, ema, 0.55, 0.28, 0.38)
                Candidate.STABLE_EMA -> experimentalDecision(state, sample, ema, 0.20, 0.28, 0.38)
                Candidate.WIDE_THRESHOLDS -> experimentalDecision(state, sample, ema, 0.35, 0.25, 0.42)
            }
            state = decision.coreState
            ema = decision.predictedDensity
            errorSum += abs(ema - sample)
            when (decision.strategy) {
                "EVENTS" -> events++
                "FULL_SCAN" -> fullScans++
                "HOLD" -> holds++
                else -> throw AssertionError("Unknown strategy: ${decision.strategy}")
            }
            if (previousStrategy != null && previousStrategy != decision.strategy) changes++
            previousStrategy = decision.strategy
            when (decision.phase) {
                3 -> phase3++
                6 -> phase6++
                9 -> phase9++
                else -> throw AssertionError("Invalid phase: ${decision.phase}")
            }
        }
        return Metrics(events, fullScans, holds, changes, errorSum / ticks, phase3, phase6, phase9)
    }

    private fun experimentalDecision(
        state: Int,
        sample: Double,
        previousEma: Double,
        sampleWeight: Double,
        sparse: Double,
        dense: Double
    ): CoreEngine.Decision {
        val d = if (sample.isFinite()) sample.coerceIn(0.0, 1.0) else 0.0
        val prior = if (!previousEma.isFinite() || previousEma < 0.0) d else previousEma.coerceIn(0.0, 1.0)
        val smoothed = (1.0 - sampleWeight) * prior + sampleWeight * d
        val strategy = when {
            smoothed < sparse -> "EVENTS"
            smoothed > dense -> "FULL_SCAN"
            else -> "HOLD"
        }
        val next = (state.coerceIn(0, 9) + 1) % 10
        val phase = when (next % 3) { 0 -> 3; 1 -> 6; else -> 9 }
        return CoreEngine.Decision(
            coreState = next,
            phase = phase,
            density = d,
            predictedDensity = smoothed,
            strategy = strategy,
            nextThreshold = dense,
            explanation = "CORE LAB experimental candidate; not production"
        )
    }
}

package com.sofa.symbiosis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic workload coverage for the real CORE-10 decision function.
 * This measures strategy selection, not device CPU time or event-loss guarantees.
 */
class CoreEngineScenarioTest {
    private data class Scenario(val name: String, val densityAt: (Int) -> Double)

    @Test fun tenWorkloadsRunTenThousandTicksEach() {
        val n = 10_000
        val scenarios = listOf(
            Scenario("sparse") { 0.05 },
            Scenario("dense") { 0.75 },
            Scenario("medium") { 0.33 },
            Scenario("short_bursts") { if (it % 100 in 0..4) 0.85 else 0.05 },
            Scenario("alternating") { if (it % 2 == 0) 0.05 else 0.85 },
            Scenario("gradual_ramp") { it.toDouble() / (n - 1) },
            Scenario("deterministic_noise") { ((it * 37) % 100) / 100.0 },
            Scenario("threshold_edges") { if (it % 2 == 0) 0.28 else 0.38 },
            Scenario("rare_spikes") { if (it % 250 == 0) 0.95 else 0.10 },
            Scenario("four_regimes") {
                when (it / 2500) {
                    0 -> 0.05
                    1 -> 0.33
                    2 -> 0.75
                    else -> 0.12
                }
            }
        )

        assertEquals(10, scenarios.size)
        scenarios.forEach { scenario ->
            var state = 0
            var ema = -1.0
            var events = 0
            var fullScans = 0
            var holds = 0

            repeat(n) { tick ->
                val decision = CoreEngine.decide(state, scenario.densityAt(tick), ema)
                state = decision.coreState
                ema = decision.predictedDensity

                assertTrue(decision.coreState in 0..9)
                assertTrue(decision.phase == 3 || decision.phase == 6 || decision.phase == 9)
                assertTrue(decision.predictedDensity in 0.0..1.0)

                when (decision.strategy) {
                    "EVENTS" -> events++
                    "FULL_SCAN" -> fullScans++
                    "HOLD" -> holds++
                    else -> throw AssertionError("Unknown strategy: ${decision.strategy}")
                }
            }

            assertEquals(n, events + fullScans + holds)
            println(
                "CORE10_SCENARIO ${scenario.name}: ticks=$n, " +
                    "EVENTS=$events, FULL_SCAN=$fullScans, HOLD=$holds"
            )
        }
    }
}

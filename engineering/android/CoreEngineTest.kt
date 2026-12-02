package com.sofa.symbiosis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CoreEngineTest {
    @Test fun firstEmaUsesCurrentSample() {
        assertEquals(0.2, CoreEngine.ema(-1.0, 0.2), 1e-9)
    }

    @Test fun emaUsesConfiguredWeights() {
        assertEquals(0.4405, CoreEngine.ema(0.5, 0.33), 1e-9)
    }

    @Test fun emaClampsSampleAndPreviousValue() {
        assertEquals(0.65, CoreEngine.ema(1.5, 0.0), 1e-9)
        assertEquals(0.675, CoreEngine.ema(0.5, 2.0), 1e-9)
    }

    @Test fun emaTreatsNonFiniteValuesSafely() {
        assertEquals(0.3, CoreEngine.ema(Double.NaN, 0.3), 1e-9)
        assertEquals(0.325, CoreEngine.ema(0.5, Double.NaN), 1e-9)
    }

    @Test fun coreStateWrapsFromNineToZero() {
        val d = CoreEngine.decide(9, 0.2, -1.0)
        assertEquals(0, d.coreState)
        assertEquals(3, d.phase)
    }

    @Test fun corruptCoreStateIsClampedBeforeAdvancing() {
        assertEquals(0, CoreEngine.decide(99, 0.2, -1.0).coreState)
        assertEquals(1, CoreEngine.decide(-99, 0.2, -1.0).coreState)
    }

    @Test fun phaseMarkerCyclesThroughThreeSixNine() {
        assertEquals(6, CoreEngine.decide(0, 0.2, -1.0).phase)
        assertEquals(9, CoreEngine.decide(1, 0.2, -1.0).phase)
        assertEquals(3, CoreEngine.decide(2, 0.2, -1.0).phase)
    }

    @Test fun sparseDensitySelectsEvents() {
        assertEquals("EVENTS", CoreEngine.decide(0, 0.1, -1.0).strategy)
    }

    @Test fun denseDensitySelectsFullScan() {
        assertEquals("FULL_SCAN", CoreEngine.decide(0, 0.9, -1.0).strategy)
    }

    @Test fun valuesOnThresholdBoundariesSelectHold() {
        assertEquals("HOLD", CoreEngine.decide(0, 0.28, -1.0).strategy)
        assertEquals("HOLD", CoreEngine.decide(0, 0.38, -1.0).strategy)
    }

    @Test fun previousEmaIsClampedBeforeDecision() {
        val d = CoreEngine.decide(0, 0.0, 5.0)
        assertEquals(0.65, d.predictedDensity, 1e-9)
        assertEquals("FULL_SCAN", d.strategy)
    }

    @Test fun invalidThresholdOrderingIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            CoreEngine.decide(0, 0.2, -1.0, 0.4, 0.3)
        }
    }
}

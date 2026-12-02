package com.sofa.symbiosis

/** Pure local scheduler prototype. CORE-10 is a 10-state cycle, not a numeral base. */
object CoreEngine {
    data class Decision(
        val coreState: Int,
        val phase: Int,
        val density: Double,
        val predictedDensity: Double,
        val strategy: String,
        val nextThreshold: Double,
        val explanation: String
    )

    private const val EMA_PREVIOUS_WEIGHT = 0.65
    private const val EMA_SAMPLE_WEIGHT = 0.35

    fun decide(
        coreState: Int,
        density: Double,
        previousEma: Double,
        sparseThreshold: Double = 0.28,
        denseThreshold: Double = 0.38
    ): Decision {
        require(sparseThreshold.isFinite() && denseThreshold.isFinite() &&
            sparseThreshold in 0.0..1.0 && denseThreshold in 0.0..1.0 &&
            sparseThreshold < denseThreshold) {
            "Thresholds must be finite, within 0..1, and sparseThreshold < denseThreshold"
        }

        val d = bounded(density, 0.0)
        val safePreviousEma = if (!previousEma.isFinite() || previousEma < 0.0) {
            -1.0
        } else {
            previousEma.coerceIn(0.0, 1.0)
        }
        val smoothed = if (safePreviousEma < 0.0) {
            d
        } else {
            EMA_PREVIOUS_WEIGHT * safePreviousEma + EMA_SAMPLE_WEIGHT * d
        }

        val strategy = when {
            smoothed < sparseThreshold -> "EVENTS"
            smoothed > denseThreshold -> "FULL_SCAN"
            else -> "HOLD"
        }

        // Keep corrupted persisted values from skipping or breaking the 10-state cycle.
        val next = (coreState.coerceIn(0, 9) + 1).mod(10)
        val phase = when (next.mod(3)) {
            0 -> 3
            1 -> 6
            else -> 9
        }
        val explanation = when (strategy) {
            "EVENTS" -> "Низкая активность: обрабатывать только изменившиеся элементы."
            "FULL_SCAN" -> "Высокая активность: полный проход может быть дешевле."
            else -> "Пограничная нагрузка: сохранить предыдущую стратегию."
        }

        return Decision(next, phase, d, smoothed, strategy, denseThreshold, explanation)
    }

    fun ema(previous: Double, sample: Double): Double {
        val d = bounded(sample, 0.0)
        if (!previous.isFinite() || previous < 0.0) return d
        val safePrevious = previous.coerceIn(0.0, 1.0)
        return (EMA_PREVIOUS_WEIGHT * safePrevious + EMA_SAMPLE_WEIGHT * d).coerceIn(0.0, 1.0)
    }

    private fun bounded(value: Double, fallback: Double): Double =
        if (value.isNaN()) fallback else value.coerceIn(0.0, 1.0)
}

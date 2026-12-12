package com.sponsorcut

internal enum class KpmGmmState {
    GATE_CLOSED,
    EMPTY_DATA,
    INSUFFICIENT_DATA,
    INVALID_CONFIG,
    INVALID_DATA,
    DEGENERATE_VARIANCE,
    NON_CONVERGED,
    CONVERGED
}

internal data class KpmGmmConfig(
    val initialMeans: List<Double>,
    val initialVariances: List<Double>,
    val initialWeights: List<Double>,
    val maxIterations: Int,
    val convergenceThreshold: Double,
    val minimumVariance: Double,
    val minimumEffectiveComponentObservations: Double
)

internal data class KpmGmmComponent(
    val mean: Double,
    val variance: Double,
    val weight: Double
)

internal data class KpmGmmResult(
    val state: KpmGmmState,
    val components: List<KpmGmmComponent> = emptyList(),
    val iterations: Int = 0,
    val logLikelihood: Double? = null
)

internal class KpmGmm {
    fun fit(
        observations: List<Double>,
        config: KpmGmmConfig,
        researchGateOpen: Boolean
    ): KpmGmmResult {
        if (!researchGateOpen) return KpmGmmResult(KpmGmmState.GATE_CLOSED)
        if (observations.isEmpty()) return KpmGmmResult(KpmGmmState.EMPTY_DATA)
        if (observations.any { !it.isFinite() }) {
            return KpmGmmResult(KpmGmmState.INVALID_DATA)
        }
        if (!config.isValid()) return KpmGmmResult(KpmGmmState.INVALID_CONFIG)

        val componentCount = config.initialMeans.size
        if (observations.size < componentCount) {
            return KpmGmmResult(KpmGmmState.INSUFFICIENT_DATA)
        }
        val mean = observations.average()
        val dataVariance = observations.sumOf { (it - mean) * (it - mean) } /
            observations.size
        if (!dataVariance.isFinite() || dataVariance < config.minimumVariance) {
            return KpmGmmResult(KpmGmmState.DEGENERATE_VARIANCE)
        }

        var means = config.initialMeans.toDoubleArray()
        var variances = config.initialVariances
            .map { it.coerceAtLeast(config.minimumVariance) }
            .toDoubleArray()
        var weights = config.initialWeights.toDoubleArray()
        val weightSum = weights.sum()
        weights = DoubleArray(componentCount) { weights[it] / weightSum }
        if (observations.size * weights.minOrNull()!! <
            config.minimumEffectiveComponentObservations
        ) {
            return KpmGmmResult(KpmGmmState.INSUFFICIENT_DATA)
        }
        var previousLikelihood: Double? = null

        repeat(config.maxIterations) { iteration ->
            val responsibilities = Array(observations.size) {
                DoubleArray(componentCount)
            }
            var logLikelihood = 0.0
            for ((observationIndex, value) in observations.withIndex()) {
                val logProbabilities = DoubleArray(componentCount) { component ->
                    kotlin.math.ln(weights[component]) +
                        logGaussian(value, means[component], variances[component])
                }
                val maximum = logProbabilities.maxOrNull()
                    ?: return KpmGmmResult(KpmGmmState.DEGENERATE_VARIANCE)
                val normalization = logProbabilities.sumOf {
                    kotlin.math.exp(it - maximum)
                }
                if (!normalization.isFinite() || normalization <= 0.0) {
                    return KpmGmmResult(KpmGmmState.DEGENERATE_VARIANCE)
                }
                val logNormalizer = maximum + kotlin.math.ln(normalization)
                logLikelihood += logNormalizer
                for (component in 0 until componentCount) {
                    responsibilities[observationIndex][component] =
                        kotlin.math.exp(logProbabilities[component] - logNormalizer)
                }
            }
            if (!logLikelihood.isFinite()) {
                return KpmGmmResult(KpmGmmState.DEGENERATE_VARIANCE)
            }

            val newMeans = DoubleArray(componentCount)
            val newVariances = DoubleArray(componentCount)
            val newWeights = DoubleArray(componentCount)
            for (component in 0 until componentCount) {
                val responsibilitySum = responsibilities.sumOf { it[component] }
                if (!responsibilitySum.isFinite() || responsibilitySum <= 0.0) {
                    return KpmGmmResult(
                        KpmGmmState.DEGENERATE_VARIANCE,
                        iterations = iteration + 1,
                        logLikelihood = logLikelihood
                    )
                }
                newWeights[component] = responsibilitySum / observations.size
                if (responsibilitySum < config.minimumEffectiveComponentObservations) {
                    return KpmGmmResult(
                        KpmGmmState.DEGENERATE_VARIANCE,
                        iterations = iteration + 1,
                        logLikelihood = logLikelihood
                    )
                }
                newMeans[component] = observations.indices.sumOf { index ->
                    responsibilities[index][component] * observations[index]
                } / responsibilitySum
                val variance = observations.indices.sumOf { index ->
                    val delta = observations[index] - newMeans[component]
                    responsibilities[index][component] * delta * delta
                } / responsibilitySum
                if (!newMeans[component].isFinite() || !variance.isFinite()) {
                    return KpmGmmResult(
                        KpmGmmState.DEGENERATE_VARIANCE,
                        iterations = iteration + 1,
                        logLikelihood = logLikelihood
                    )
                }
                newVariances[component] = variance.coerceAtLeast(config.minimumVariance)
            }

            means = newMeans
            variances = newVariances
            weights = newWeights
            val converged = previousLikelihood?.let {
                kotlin.math.abs(logLikelihood - it) <= config.convergenceThreshold
            } ?: false
            previousLikelihood = logLikelihood
            if (converged) {
                return KpmGmmResult(
                    state = KpmGmmState.CONVERGED,
                    components = means.indices.map { index ->
                        KpmGmmComponent(means[index], variances[index], weights[index])
                    },
                    iterations = iteration + 1,
                    logLikelihood = logLikelihood
                )
            }
        }

        return KpmGmmResult(
            state = KpmGmmState.NON_CONVERGED,
            components = means.indices.map { index ->
                KpmGmmComponent(means[index], variances[index], weights[index])
            },
            iterations = config.maxIterations,
            logLikelihood = previousLikelihood
        )
    }

    private fun KpmGmmConfig.isValid(): Boolean {
        val count = initialMeans.size
        return count > 0 &&
            initialVariances.size == count &&
            initialWeights.size == count &&
            maxIterations > 0 &&
            convergenceThreshold.isFinite() &&
            convergenceThreshold > 0.0 &&
            minimumVariance.isFinite() &&
            minimumVariance > 0.0 &&
            minimumEffectiveComponentObservations.isFinite() &&
            minimumEffectiveComponentObservations > 0.0 &&
            initialMeans.all(Double::isFinite) &&
            initialVariances.all { it.isFinite() && it > 0.0 } &&
            initialWeights.all { it.isFinite() && it > 0.0 } &&
            initialWeights.sum().isFinite() &&
            initialWeights.sum() > 0.0
    }

    fun fitCohort(
        observations: List<Double>,
        maxIterations: Int,
        convergenceThreshold: Double,
        minimumVariance: Double,
        minimumEffectiveComponentObservations: Double,
        researchGateOpen: Boolean
    ): KpmGmmResult {
        if (!researchGateOpen) return KpmGmmResult(KpmGmmState.GATE_CLOSED)
        if (observations.isEmpty()) return KpmGmmResult(KpmGmmState.EMPTY_DATA)
        if (observations.any { !it.isFinite() || it <= 0.0 }) {
            return KpmGmmResult(KpmGmmState.INVALID_DATA)
        }
        if (observations.size < KpmEstimateModel.GMM_MINIMUM_OBSERVATIONS) {
            return KpmGmmResult(KpmGmmState.INSUFFICIENT_DATA)
        }
        if (maxIterations <= 0 ||
            !convergenceThreshold.isFinite() || convergenceThreshold <= 0.0 ||
            !minimumVariance.isFinite() || minimumVariance <= 0.0 ||
            !minimumEffectiveComponentObservations.isFinite() ||
            minimumEffectiveComponentObservations <= 0.0
        ) return KpmGmmResult(KpmGmmState.INVALID_CONFIG)
        if (observations.size * 0.5 < minimumEffectiveComponentObservations) {
            return KpmGmmResult(KpmGmmState.INSUFFICIENT_DATA)
        }
        val config = KpmEstimateModel.createDataDerivedConfig(
            observations = observations,
            maxIterations = maxIterations,
            convergenceThreshold = convergenceThreshold,
            minimumVariance = minimumVariance,
            minimumEffectiveComponentObservations =
                minimumEffectiveComponentObservations
        ) ?: return KpmGmmResult(
            if (observations.size < KpmEstimateModel.GMM_MINIMUM_OBSERVATIONS) {
                KpmGmmState.INSUFFICIENT_DATA
            } else {
                KpmGmmState.DEGENERATE_VARIANCE
            }
        )
        return fit(
            observations,
            config.copy(
                minimumEffectiveComponentObservations =
                    minimumEffectiveComponentObservations
            ),
            researchGateOpen = true
        )
    }

    private fun logGaussian(value: Double, mean: Double, variance: Double): Double =
        -0.5 * (
            kotlin.math.ln(2.0 * Math.PI * variance) +
                (value - mean) * (value - mean) / variance
            )
}

internal data class KpmGmmReferenceFixture(
    val mean: Double,
    val standardDeviation: Double,
    val weight: Double
)

internal object KpmResearchReferenceFixtures {
    val descriptiveHwH264AReported = listOf(
        KpmGmmReferenceFixture(mean = 0.387, standardDeviation = 0.061, weight = 0.70),
        KpmGmmReferenceFixture(mean = 0.599, standardDeviation = 0.057, weight = 0.30)
    )
}

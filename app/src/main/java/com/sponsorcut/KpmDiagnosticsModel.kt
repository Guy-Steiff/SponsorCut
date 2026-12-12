package com.sponsorcut

internal data class KpmComponentDiagnostics(
    val gmmMean: Double,
    val weight: Double,
    val assignedSampleCount: Int,
    val mean: Double?,
    val median: Double?,
    val standardDeviation: Double?,
    val minimum: Double?,
    val maximum: Double?
)

internal data class KpmDiagnosticGroup(
    val mode: String,
    val streamKind: String,
    val inputVideoCodec: String,
    val outputVideoCodec: String,
    val sampleCount: Int,
    val validObservedCount: Int,
    val mean: Double?,
    val median: Double?,
    val standardDeviation: Double?,
    val minimum: Double?,
    val maximum: Double?,
    val lowerComponent: KpmComponentDiagnostics? = null,
    val higherComponent: KpmComponentDiagnostics? = null
)

internal object KpmDiagnosticsModel {
    fun summarize(rows: List<KpmCsvRow>): List<KpmDiagnosticGroup> =
        rows.asSequence()
            .filter { it.values.size == ProcessingReport.CSV_COLUMNS.size }
            .filter { it.value("status") == "done" }
            .mapNotNull { row ->
                val mode = row.value("mode")
                    ?.lowercase()
                    ?.takeIf { it == "fast" || it == "hw" || it == "sw" }
                    ?: return@mapNotNull null
                val streamKind = row.value("stream_kind")
                    ?.trim()
                    ?.lowercase()
                    ?.replace('_', '-')
                    ?.takeIf(String::isNotBlank)
                    ?: "unknown"
                val inputCodecRaw = if (streamKind == "audio-only") {
                    row.value("input_audio_codec")
                } else {
                    row.value("input_video_codec")
                }
                val outputCodecRaw = if (streamKind == "audio-only") {
                    row.value("output_audio_codec")
                } else {
                    row.value("output_video_codec")
                }
                val inputCodec = KpmEstimateModel.normalizeVideoCodec(inputCodecRaw)
                    ?: "unknown"
                val outputCodec = KpmEstimateModel.normalizeVideoCodec(outputCodecRaw)
                    ?: "unknown"
                val observed = KpmEstimateModel.validObservedCoefficient(
                    row.value("a_observed")?.toDoubleOrNull()
                )
                KpmDiagnosticGroup(
                    mode = mode,
                    streamKind = streamKind,
                    inputVideoCodec = inputCodec,
                    outputVideoCodec = outputCodec,
                    sampleCount = 1,
                    validObservedCount = if (observed != null) 1 else 0,
                    mean = observed,
                    median = observed,
                    standardDeviation = null,
                    minimum = observed,
                    maximum = observed
                )
            }
            .groupBy {
                listOf(it.mode, it.streamKind, it.inputVideoCodec, it.outputVideoCodec)
            }
            .map { (key, groups) ->
                val samples = groups.mapNotNull { it.mean }.sorted()
                val mean = if (samples.isEmpty()) null else samples.average()
                val variance = mean?.let { average ->
                    samples.sumOf { (it - average) * (it - average) } / samples.size
                }
                val (lowerComponent, higherComponent) =
                    componentDiagnostics(samples)

                KpmDiagnosticGroup(
                    mode = key[0],
                    streamKind = key[1],
                    inputVideoCodec = key[2],
                    outputVideoCodec = key[3],
                    sampleCount = groups.size,
                    validObservedCount = samples.size,
                    mean = mean,
                    median = samples.medianOrNull(),
                    standardDeviation = variance?.let { kotlin.math.sqrt(it) },
                    minimum = samples.firstOrNull(),
                    maximum = samples.lastOrNull(),
                    lowerComponent = lowerComponent,
                    higherComponent = higherComponent
                )
            }
            .sortedWith(
                compareBy(
                    KpmDiagnosticGroup::mode,
                    KpmDiagnosticGroup::streamKind,
                    KpmDiagnosticGroup::inputVideoCodec,
                    KpmDiagnosticGroup::outputVideoCodec
                )
            )

    private fun componentDiagnostics(
        observations: List<Double>
    ): Pair<KpmComponentDiagnostics?, KpmComponentDiagnostics?> {
        if (observations.size < KpmEstimateModel.GMM_MINIMUM_OBSERVATIONS) {
            return null to null
        }

        val fit = try {
            KpmGmm().fitCohort(
                observations = observations,
                maxIterations = 200,
                convergenceThreshold = 1e-6,
                minimumVariance = 1e-8,
                minimumEffectiveComponentObservations =
                    KpmEstimateModel.MINIMUM_EFFECTIVE_COMPONENT_OBSERVATIONS,
                researchGateOpen = true
            )
        } catch (_: Exception) {
            null
        }

        if (fit == null ||
            fit.state != KpmGmmState.CONVERGED ||
            fit.components.size != KpmEstimateModel.COMPONENT_COUNT ||
            fit.logLikelihood?.isFinite() != true
        ) {
            return null to null
        }

        val components = fit.components
            .filter {
                it.mean.isFinite() && it.mean > 0.0 &&
                    it.variance.isFinite() && it.variance > 0.0 &&
                    it.weight.isFinite() && it.weight >= 0.0
            }
            .sortedBy { it.mean }

        if (components.size != KpmEstimateModel.COMPONENT_COUNT) {
            return null to null
        }

        val responsibilities = observations.map { observation ->
            componentResponsibilities(observation, components)
        }

        val lowerValues = observations
            .zip(responsibilities)
            .filter { it.second.first >= it.second.second }
            .map { it.first }
        val higherValues = observations
            .zip(responsibilities)
            .filter { it.second.second > it.second.first }
            .map { it.first }

        val lower = componentDiagnostics(
            component = components[0],
            assignedValues = lowerValues
        )
        val higher = componentDiagnostics(
            component = components[1],
            assignedValues = higherValues
        )

        return lower to higher
    }

    private fun componentDiagnostics(
        component: KpmGmmComponent,
        assignedValues: List<Double>
    ): KpmComponentDiagnostics {
        val sorted = assignedValues.sorted()
        val mean = if (sorted.isEmpty()) null else sorted.average()
        val variance = mean?.let { average ->
            sorted.sumOf { (it - average) * (it - average) } / sorted.size
        }

        return KpmComponentDiagnostics(
            gmmMean = component.mean,
            weight = component.weight,
            assignedSampleCount = sorted.size,
            mean = mean,
            median = sorted.medianOrNull(),
            standardDeviation = variance?.let { kotlin.math.sqrt(it) },
            minimum = sorted.firstOrNull(),
            maximum = sorted.lastOrNull()
        )
    }

    private fun componentResponsibilities(
        observation: Double,
        components: List<KpmGmmComponent>
    ): Pair<Double, Double> {
        val logScores = components.map { component ->
            val variance = component.variance
            val logNormal = -0.5 * kotlin.math.ln(2.0 * Math.PI * variance) -
                ((observation - component.mean) * (observation - component.mean)) /
                (2.0 * variance)
            kotlin.math.ln(component.weight.coerceAtLeast(Double.MIN_VALUE)) + logNormal
        }
        val maximum = logScores.max()
        val expScores = logScores.map { kotlin.math.exp(it - maximum) }
        val total = expScores.sum()
        if (!total.isFinite() || total <= 0.0) return 0.5 to 0.5
        return (expScores[0] / total) to (expScores[1] / total)
    }

    private fun List<Double>.medianOrNull(): Double? = when {
        isEmpty() -> null
        size % 2 == 1 -> this[size / 2]
        else -> (this[size / 2 - 1] + this[size / 2]) / 2.0
    }
}

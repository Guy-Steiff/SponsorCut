package com.sponsorcut

import kotlin.math.ceil

internal data class KpmEstimate(
    val coefficient: Double,
    val sourceDurationSeconds: Double,
    val estimatedProcessingSeconds: Double,
    val estimateRangeSeconds: Pair<Double, Double>? = null
)

internal data class KpmEstimateRequestIdentity(
    val generation: Long,
    val mediaIdentity: String,
    val selectedMode: String,
    val inputVideoCodec: String?,
    val outputCodec: String? = null,
    val streamKind: String = "unknown",
    val sourceDurationSeconds: Double?,
    val segmentationEnabled: Boolean = false,
    val selectedSegmentIndexes: List<Int> = emptyList(),
    val segmentCount: Int = 0,
    val totalRemovedDurationSeconds: Double? = null,
    val effectiveKeptDurationSeconds: Double? = null,
    val segmentSelectionCanonical: String = "",
    val workloadValid: Boolean = true
) {
    fun matches(current: KpmEstimateRequestIdentity): Boolean =
        generation == current.generation &&
            mediaIdentity == current.mediaIdentity &&
            selectedMode == current.selectedMode &&
            streamKind == current.streamKind &&
            inputVideoCodec == current.inputVideoCodec &&
            (!KpmEstimateModel.OUTPUT_CODEC_COHORT_ENABLED ||
                outputCodec == current.outputCodec) &&
            sourceDurationSeconds == current.sourceDurationSeconds &&
            segmentationEnabled == current.segmentationEnabled &&
            selectedSegmentIndexes == current.selectedSegmentIndexes &&
            segmentCount == current.segmentCount &&
            totalRemovedDurationSeconds == current.totalRemovedDurationSeconds &&
            effectiveKeptDurationSeconds == current.effectiveKeptDurationSeconds &&
            segmentSelectionCanonical == current.segmentSelectionCanonical &&
            workloadValid == current.workloadValid

    fun sameRequest(current: KpmEstimateRequestIdentity): Boolean =
        copy(generation = 0).matches(current.copy(generation = 0))

    fun hasValidWorkload(): Boolean {
        if (!workloadValid || segmentCount < 0 ||
            selectedSegmentIndexes != selectedSegmentIndexes.distinct().sorted() ||
            selectedSegmentIndexes.any { it !in 0 until segmentCount } ||
            (segmentCount > 0 && segmentSelectionCanonical.isBlank())
        ) return false
        val duration = sourceDurationSeconds?.takeIf { it.isFinite() && it > 0.0 }
            ?: return false
        val removed = totalRemovedDurationSeconds?.takeIf { it.isFinite() && it >= 0.0 }
            ?: return false
        val kept = effectiveKeptDurationSeconds?.takeIf { it.isFinite() && it >= 0.0 }
            ?: return false
        return removed <= duration && kotlin.math.abs(duration - removed - kept) < 1e-6
    }
}

internal object KpmEstimateModel {
    const val MINIMUM_COHORT_OBSERVATIONS = 1
    const val GMM_MINIMUM_OBSERVATIONS = 8
    const val MINIMUM_EFFECTIVE_COMPONENT_OBSERVATIONS = 3.0
    const val COMPONENT_COUNT = 2
    const val ESTIMATE_DISPLAY_GATE_OPEN = true

    /**
     * Experimental fourth cohort dimension: output/processing codec.
     *
     * Set to false to restore the previous cohort behavior:
     * cut_mode x input_codec x stream_type.
     */
    const val OUTPUT_CODEC_COHORT_ENABLED = true

    fun normalizeVideoCodec(codec: String?): String? {
        val normalized = codec?.trim()?.lowercase()?.replace(Regex("[^a-z0-9]+"), "")
            ?.takeIf(String::isNotBlank) ?: return null
        return when {
            normalized.contains("h264") ||
                normalized.contains("avc") ||
                normalized.contains("x264") -> "h264"
            normalized.contains("h265") ||
                normalized.contains("hevc") ||
                normalized.contains("x265") -> "h265"
            else -> normalized
        }
    }

    fun validObservedCoefficient(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it > 0.0 }

    fun preRunUnavailableReason(
        mediaLoaded: Boolean,
        inspectionSucceeded: Boolean,
        selectedMode: String,
        inputVideoCodec: String?,
        sourceDurationSeconds: Double?,
        processingActive: Boolean
    ): String? = when {
        processingActive -> "processing_active"
        !mediaLoaded -> "no_media_loaded"
        !inspectionSucceeded -> "inspection_not_successful"
        selectedMode.lowercase() !in setOf("hw", "fast", "sw") ->
            "mode_not_supported"
        inputVideoCodec.isNullOrBlank() -> "input_codec_unknown"
        sourceDurationSeconds?.isFinite() != true -> "duration_unknown_or_invalid"
        sourceDurationSeconds?.let { it <= 0.0 } == true -> "duration_not_positive"
        else -> null
    }

    fun selectConservativeComponent(
        result: KpmGmmResult,
        validCohortCount: Int
    ): Double? {
        if (validCohortCount < GMM_MINIMUM_OBSERVATIONS ||
            result.state != KpmGmmState.CONVERGED ||
            result.components.size != COMPONENT_COUNT ||
            result.logLikelihood?.isFinite() != true
        ) return null
        val components = result.components
        if (components.any {
                !it.mean.isFinite() || it.mean <= 0.0 ||
                    !it.variance.isFinite() || it.variance <= 0.0 ||
                    !it.weight.isFinite() ||
                    it.weight * validCohortCount < MINIMUM_EFFECTIVE_COMPONENT_OBSERVATIONS
            }
        ) return null
        val totalWeight = components.sumOf { it.weight }
        if (!totalWeight.isFinite() || kotlin.math.abs(totalWeight - 1.0) > 1e-6) return null
        return components.maxOfOrNull { it.mean }
    }

    /**
     * Returns the two GMM component means as a meaningful estimate range only
     * when the fit is converged, has exactly two valid components, and both
     * components retain enough effective observations.
     *
     * A range is deliberately unavailable for small, degenerate, invalid, or
     * non-converged cohorts; callers retain the existing conservative fallback.
     */
    fun selectPreRunCoefficientRange(
        observations: List<Double>,
        fit: KpmGmmResult?
    ): Pair<Double, Double>? {
        val valid = observations.mapNotNull(::validObservedCoefficient)
        if (valid.size < GMM_MINIMUM_OBSERVATIONS) return null
        if (fit == null ||
            fit.state != KpmGmmState.CONVERGED ||
            fit.components.size != COMPONENT_COUNT ||
            fit.logLikelihood?.isFinite() != true
        ) return null

        val components = fit.components
        if (components.any {
                !it.mean.isFinite() || it.mean <= 0.0 ||
                    !it.variance.isFinite() || it.variance <= 0.0 ||
                    !it.weight.isFinite() ||
                    it.weight * valid.size < MINIMUM_EFFECTIVE_COMPONENT_OBSERVATIONS
            }
        ) return null

        val totalWeight = components.sumOf { it.weight }
        if (!totalWeight.isFinite() || kotlin.math.abs(totalWeight - 1.0) > 1e-6) {
            return null
        }

        val sortedMeans = components.map { it.mean }.sorted()
        val lower = sortedMeans[0]
        val upper = sortedMeans[1]
        if (!lower.isFinite() || !upper.isFinite() ||
            lower <= 0.0 || upper <= 0.0 || lower >= upper
        ) return null

        return lower to upper
    }

    fun selectPreRunCoefficient(
        observations: List<Double>,
        fit: KpmGmmResult?
    ): Double? {
        val valid = observations.mapNotNull(::validObservedCoefficient)
        if (valid.size < MINIMUM_COHORT_OBSERVATIONS) return null
        val gmmCoefficient = if (valid.size >= GMM_MINIMUM_OBSERVATIONS) {
            fit?.let { selectConservativeComponent(it, valid.size) }
        } else {
            null
        }
        return gmmCoefficient ?: valid.maxOrNull()
    }

    fun preRunEstimate(
        selectedMode: String,
        inputVideoCodec: String?,
        sourceDurationSeconds: Double?,
        coefficient: Double?
    ): KpmEstimate? {
        val mode = selectedMode.lowercase()
        if (mode !in setOf("hw", "fast", "sw") || inputVideoCodec.isNullOrBlank()) {
            return null
        }
        val duration = sourceDurationSeconds?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val a = validObservedCoefficient(coefficient) ?: return null
        val estimate = estimatedProcessingSeconds(a, duration) ?: return null
        return KpmEstimate(a, duration, estimate)
    }

    fun estimatedProcessingSeconds(
        coefficient: Double,
        sourceDurationSeconds: Double
    ): Double? {
        if (!coefficient.isFinite() || coefficient <= 0.0 ||
            !sourceDurationSeconds.isFinite() || sourceDurationSeconds <= 0.0
        ) return null
        val estimate = coefficient * sourceDurationSeconds
        if (!estimate.isFinite() || estimate <= 0.0) return null
        return estimate
    }

    fun formatDuration(seconds: Double): String? {
        if (!seconds.isFinite() || seconds <= 0.0) return null
        if (seconds < 60.0) {
            return String.format(java.util.Locale.US, "%.3f sec", seconds)
        }

        val totalMinutes = ceil(seconds / 60.0).toLong().coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours hr $minutes min"
            hours > 0L -> "$hours hr"
            else -> "$totalMinutes min"
        }
    }

    fun displayDuration(estimate: KpmEstimate?, processingActive: Boolean): String? {
        if (!ESTIMATE_DISPLAY_GATE_OPEN || processingActive || estimate == null) return null
        return formatDuration(estimate.estimatedProcessingSeconds)
    }

    /**
     * Returns the formatted lower and upper GMM component-mean estimates only
     * when both are valid and distinct. The caller decides how to present them.
     */
    fun displayDurationRange(
        estimate: KpmEstimate?,
        processingActive: Boolean
    ): Pair<String, String>? {
        if (!ESTIMATE_DISPLAY_GATE_OPEN || processingActive || estimate == null) return null
        val range = estimate.estimateRangeSeconds ?: return null

        val lower = formatDuration(range.first)
        val upper = formatDuration(range.second)
        if (lower != null && upper != null && lower != upper) {
            return lower to upper
        }

        // Two distinct GMM means can round to the same coarse display value,
        // such as 33.2 sec and 33.8 sec both becoming "34 sec". Preserve the
        // meaningful range with one-decimal precision in that case.
        val preciseLower = String.format(
            java.util.Locale.US,
            "%.3f sec",
            range.first
        )
        val preciseUpper = String.format(
            java.util.Locale.US,
            "%.3f sec",
            range.second
        )
        if (preciseLower != preciseUpper) {
            return preciseLower to preciseUpper
        }

        return null
    }

    fun createDataDerivedConfig(
        observations: List<Double>,
        maxIterations: Int,
        convergenceThreshold: Double,
        minimumVariance: Double,
        minimumEffectiveComponentObservations: Double
    ): KpmGmmConfig? {
        if (observations.size < GMM_MINIMUM_OBSERVATIONS ||
            observations.any { !it.isFinite() || it <= 0.0 } ||
            maxIterations <= 0 ||
            !convergenceThreshold.isFinite() || convergenceThreshold <= 0.0 ||
            !minimumVariance.isFinite() || minimumVariance <= 0.0 ||
            !minimumEffectiveComponentObservations.isFinite() ||
            minimumEffectiveComponentObservations <= 0.0
        ) return null
        val sorted = observations.sorted()
        val mean = sorted.average()
        val variance = sorted.sumOf { (it - mean) * (it - mean) } / sorted.size
        if (!variance.isFinite() || variance < minimumVariance) return null
        val low = sorted[(sorted.lastIndex * 0.25).toInt()]
        val high = sorted[(sorted.lastIndex * 0.75).toInt()]
        if (low >= high) return null
        return KpmGmmConfig(
            initialMeans = listOf(low, high),
            initialVariances = listOf(variance, variance),
            initialWeights = listOf(0.5, 0.5),
            maxIterations = maxIterations,
            convergenceThreshold = convergenceThreshold,
            minimumVariance = minimumVariance,
            minimumEffectiveComponentObservations = minimumEffectiveComponentObservations
        )
    }
}

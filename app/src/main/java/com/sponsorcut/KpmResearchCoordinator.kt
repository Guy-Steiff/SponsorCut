package com.sponsorcut

import android.content.Context
import android.util.Log
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicLong

private const val KPM_RESEARCH_TAG = "KpmResearch"

internal data class KpmCompatibilityMetadata(
    val mode: String,
    val aObserved: Double?,
    val inputVideoCodec: String?,
    val outputVideoCodec: String?,
    val inputAudioCodec: String?,
    val outputAudioCodec: String?,
    val inputContainer: String?,
    val outputContainer: String?,
    val inputWidth: String?,
    val inputHeight: String?,
    val inputFps: String?,
    val outputWidth: String?,
    val outputHeight: String?,
    val outputFps: String?,
    val inputPixelsPerSecond: String?,
    val outputPixelsPerSecond: String?,
    val segmentationEnabled: String?,
    val segmentCount: String?,
    val sourceDurationS: String?,
    val removedDurationS: String?,
    val keptDurationS: String?,
    val powerState: String?,
    val thermalStatus: String?
)

internal data class KpmResearchSnapshot(
    val requestGeneration: Long,
    val displayRequestGeneration: Long?,
    val estimateRequestIdentity: KpmEstimateRequestIdentity?,
    val mediaIdentity: String,
    val selectedMode: String,
    val streamSelectionSnapshot: String,
    val observations: List<KpmCompatibilityMetadata>,
    val fit: KpmGmmResult?,
    val conservativeCoefficient: Double?
)

internal class KpmResearchCoordinator {
    private val requestGeneration = AtomicLong(0)
    @Volatile
    private var activeRequest: RequestIdentity? = null

    private data class RequestIdentity(
        val generation: Long,
        val displayGeneration: Long?,
        val mediaIdentity: String,
        val mode: String,
        val streamSelection: String,
        val estimateRequestIdentity: KpmEstimateRequestIdentity?
    )

    fun loadCompatibleRows(
        context: Context,
        mediaIdentity: String,
        selectedMode: String,
        streamSelectionSnapshot: String,
        displayRequestGeneration: Long? = null,
        estimateRequestIdentity: KpmEstimateRequestIdentity? = null
    ): CompletableFuture<KpmResearchSnapshot?> {
        val mode = selectedMode.lowercase()
            .takeIf { it == "fast" || it == "hw" || it == "sw" }
            ?: return CompletableFuture.completedFuture(null)
        if (estimateRequestIdentity != null &&
            (estimateRequestIdentity.mediaIdentity != mediaIdentity ||
                estimateRequestIdentity.selectedMode != mode ||
                estimateRequestIdentity.generation != displayRequestGeneration ||
                !estimateRequestIdentity.hasValidWorkload())
        ) {
            return CompletableFuture.completedFuture(null)
        }
        val identity = RequestIdentity(
            generation = requestGeneration.incrementAndGet(),
            displayGeneration = displayRequestGeneration,
            mediaIdentity = mediaIdentity,
            mode = mode,
            streamSelection = streamSelectionSnapshot,
            estimateRequestIdentity = estimateRequestIdentity
        )
        activeRequest = identity

        return KpmPerformanceStore.loadDurable(context, repairMirror = false)
            .thenApplyAsync({ rows ->
                if (activeRequest != identity) return@thenApplyAsync null
                val observations = compatibleCohort(
                    rows,
                    mode,
                    estimateRequestIdentity?.inputVideoCodec,
                    estimateRequestIdentity?.streamKind,
                    estimateRequestIdentity?.outputCodec
                )
                DiagLog.append(
                    "KPMEstimate",
                    "cohort requested mode=$mode " +
                        "codec=${estimateRequestIdentity?.inputVideoCodec} " +
                        "outputCodec=${estimateRequestIdentity?.outputCodec} " +
                        "streamKind=${estimateRequestIdentity?.streamKind} " +
                        "matched=${observations.size}"
                )
                val coefficients = observations.mapNotNull { it.aObserved }
                val fit = if (mode in setOf("hw", "fast", "sw") && coefficients.size >=
                    KpmEstimateModel.GMM_MINIMUM_OBSERVATIONS
                ) {
                    try {
                        KpmGmm().fitCohort(
                            observations = coefficients,
                            maxIterations = 200,
                            convergenceThreshold = 1e-6,
                            minimumVariance = 1e-8,
                            minimumEffectiveComponentObservations =
                                KpmEstimateModel.MINIMUM_EFFECTIVE_COMPONENT_OBSERVATIONS,
                            researchGateOpen = true
                        )
                    } catch (e: Exception) {
                        Log.w(KPM_RESEARCH_TAG, "GMM fit failed; using observed fallback", e)
                        DiagLog.append("KPMEstimate", "GMM fit exception; observed fallback used")
                        null
                    }
                } else {
                    if (mode == "hw" || mode == "fast") {
                        Log.i(
                            KPM_RESEARCH_TAG,
                            "GMM skipped for valid HW/H264 cohort size=${coefficients.size}; " +
                                "using highest observed fallback"
                        )
                    }
                    null
                }
                if (fit != null && fit.state != KpmGmmState.CONVERGED) {
                    Log.i(
                        KPM_RESEARCH_TAG,
                        "Pre-run estimate unavailable: GMM state=${fit.state}"
                    )
                }
                if (activeRequest != identity) {
                    null
                } else {
                    KpmResearchSnapshot(
                        requestGeneration = identity.generation,
                        displayRequestGeneration = identity.displayGeneration,
                        estimateRequestIdentity = identity.estimateRequestIdentity,
                        mediaIdentity = identity.mediaIdentity,
                        selectedMode = identity.mode,
                        streamSelectionSnapshot = identity.streamSelection,
                        observations = observations,
                        fit = fit,
                        conservativeCoefficient =
                            KpmEstimateModel.selectPreRunCoefficient(coefficients, fit)
                    )
                }
            }, KpmPerformanceStore.ioExecutor())
    }

    fun loadPreRunEstimate(
        context: Context,
        streamSelectionSnapshot: String,
        estimateRequestIdentity: KpmEstimateRequestIdentity
    ): CompletableFuture<KpmEstimate?> {
        if (estimateRequestIdentity.generation <= 0L ||
            estimateRequestIdentity.mediaIdentity.isBlank() ||
            !estimateRequestIdentity.hasValidWorkload()
        ) {
            return CompletableFuture.completedFuture(null)
        }
        return loadCompatibleRows(
            context,
            estimateRequestIdentity.mediaIdentity,
            estimateRequestIdentity.selectedMode,
            streamSelectionSnapshot,
            estimateRequestIdentity.generation,
            estimateRequestIdentity
        ).thenApplyAsync({ snapshot ->
            if (snapshot == null ||
                snapshot.requestGeneration != requestGeneration.get() ||
                snapshot.displayRequestGeneration != estimateRequestIdentity.generation ||
                snapshot.estimateRequestIdentity?.matches(estimateRequestIdentity) != true
            ) {
                DiagLog.append(
                    "KPMEstimate",
                    "discarded worker result generation=${estimateRequestIdentity.generation} " +
                        "mediaId=${Integer.toHexString(estimateRequestIdentity.mediaIdentity.hashCode())} " +
                        "reason=stale_request"
                )
                return@thenApplyAsync null
            }
            val selectedA = snapshot.conservativeCoefficient
            val coefficientRange = snapshot.fit?.let {
                KpmEstimateModel.selectPreRunCoefficientRange(
                    snapshot.observations.mapNotNull {
                        KpmEstimateModel.validObservedCoefficient(it.aObserved)
                    },
                    it
                )
            }
            val estimateRangeSeconds = coefficientRange?.let { (lowerCoefficient, upperCoefficient) ->
                val duration = estimateRequestIdentity.effectiveKeptDurationSeconds
                val lowerSeconds = duration?.let {
                    KpmEstimateModel.estimatedProcessingSeconds(lowerCoefficient, it)
                }
                val upperSeconds = duration?.let {
                    KpmEstimateModel.estimatedProcessingSeconds(upperCoefficient, it)
                }
                if (lowerSeconds != null && upperSeconds != null &&
                    lowerSeconds < upperSeconds
                ) {
                    lowerSeconds to upperSeconds
                } else {
                    null
                }
            }
            val estimate = KpmEstimateModel.preRunEstimate(

                selectedMode = snapshot.selectedMode,
                inputVideoCodec = estimateRequestIdentity.inputVideoCodec,
                sourceDurationSeconds = estimateRequestIdentity.effectiveKeptDurationSeconds,
                coefficient = selectedA
            )?.copy(estimateRangeSeconds = estimateRangeSeconds)
            val gmmCoefficient = snapshot.fit?.let {
                KpmEstimateModel.selectConservativeComponent(
                    it,
                    snapshot.observations.size
                )
            }
            val unavailableReason = when {
                snapshot.observations.isEmpty() -> "empty_cohort"
                snapshot.observations.size < KpmEstimateModel.GMM_MINIMUM_OBSERVATIONS ->
                    "highest_observed_fallback"
                snapshot.fit?.state != KpmGmmState.CONVERGED ->
                    "highest_observed_fallback_${snapshot.fit?.state ?: "fit_unavailable"}"
                gmmCoefficient == null -> "highest_observed_fallback_invalid_gmm"
                selectedA == null -> "conservative_component_unavailable"
                estimate == null -> "invalid_estimate"
                else -> "none"
            }
            val finalUnavailableReason = if (!estimateRequestIdentity.hasValidWorkload()) {
                "invalid_segment_workload"
            } else {
                unavailableReason
            }
            val eligibleEstimate = estimate.takeIf { estimateRequestIdentity.workloadValid }
            DiagLog.append(
                "KPMEstimate",
                "model generation=${estimateRequestIdentity.generation} " +
                    "mediaId=${Integer.toHexString(estimateRequestIdentity.mediaIdentity.hashCode())} " +
                    "mode=${snapshot.selectedMode} " +
                    "codec=${KpmEstimateModel.normalizeVideoCodec(estimateRequestIdentity.inputVideoCodec)} " +
                    "duration=${estimateRequestIdentity.sourceDurationSeconds} " +
                    "segmentation=${estimateRequestIdentity.segmentationEnabled} " +
                    "segments=${estimateRequestIdentity.segmentCount} " +
                    "removed=${estimateRequestIdentity.totalRemovedDurationSeconds} " +
                    "kept=${estimateRequestIdentity.effectiveKeptDurationSeconds} " +
                    "cohortRows=${snapshot.observations.size} " +
                    "fitState=${snapshot.fit?.state} selectedA=$selectedA " +
                    "estimateSeconds=${eligibleEstimate?.estimatedProcessingSeconds} " +
                "estimateRangeSeconds=${eligibleEstimate?.estimateRangeSeconds} " +
                    "hiddenReason=$finalUnavailableReason"
            )
            if (eligibleEstimate == null) {
                Log.i(
                    KPM_RESEARCH_TAG,
                    "Pre-run estimate unavailable: mode=${snapshot.selectedMode}, " +
                        "codec=${KpmEstimateModel.normalizeVideoCodec(estimateRequestIdentity.inputVideoCodec)}, " +
                        "validDuration=${estimateRequestIdentity.sourceDurationSeconds?.isFinite() == true && estimateRequestIdentity.sourceDurationSeconds > 0.0}, " +
                        "cohortRows=${snapshot.observations.size}, fitState=${snapshot.fit?.state}"
                )
            }
            eligibleEstimate
        }, KpmPerformanceStore.ioExecutor())
    }

    internal fun compatibleCohort(
        rows: List<KpmCsvRow>,
        selectedMode: String,
        inputVideoCodec: String?,
        streamKind: String? = null,
        outputCodec: String? = null
    ): List<KpmCompatibilityMetadata> {
        val mode = selectedMode.lowercase()
        val requestedCodec = KpmEstimateModel.normalizeVideoCodec(inputVideoCodec)
        val requestedOutputCodec = KpmEstimateModel.normalizeVideoCodec(outputCodec)
        val requestedStreamKind = streamKind?.trim()?.lowercase()
            ?.replace('_', '-')
            ?.takeIf(String::isNotBlank)
            ?: "unknown"
        return rows.asSequence()
            .filter { it.values.size == ProcessingReport.CSV_COLUMNS.size }
            .filter {
                it.value("status") == "done" &&
                    it.value("mode")?.lowercase() == mode
            }
            .filter {
                val rowStreamKind = it.value("stream_kind")?.trim()?.lowercase()
                    ?.replace('_', '-')
                    ?.takeIf(String::isNotBlank)
                    ?: "unknown"
                rowStreamKind == requestedStreamKind
            }
            .filter {
                if (!KpmEstimateModel.OUTPUT_CODEC_COHORT_ENABLED ||
                    requestedOutputCodec == null
                ) {
                    true
                } else {
                    val rowOutputCodec = if (requestedStreamKind == "audio-only") {
                        it.value("output_audio_codec")
                    } else {
                        it.value("output_video_codec")
                    }
                    KpmEstimateModel.normalizeVideoCodec(rowOutputCodec) ==
                        requestedOutputCodec
                }
            }
            .filter {
                val rowCodec = if (requestedStreamKind == "audio-only") {
                    it.value("input_audio_codec")
                } else {
                    it.value("input_video_codec")
                }
                KpmEstimateModel.normalizeVideoCodec(rowCodec) == requestedCodec
            }
            .mapNotNull { row ->
                val aObserved = KpmEstimateModel.validObservedCoefficient(
                    row.value("a_observed")?.toDoubleOrNull()
                ) ?: return@mapNotNull null
                KpmCompatibilityMetadata(
                    mode = mode,
                    aObserved = aObserved,
                    inputVideoCodec = requestedCodec,
                    outputVideoCodec = row.value("output_video_codec"),
                    inputAudioCodec = row.value("input_audio_codec"),
                    outputAudioCodec = row.value("output_audio_codec"),
                    inputContainer = row.value("input_container"),
                    outputContainer = row.value("output_container"),
                    inputWidth = row.value("input_width"),
                    inputHeight = row.value("input_height"),
                    inputFps = row.value("input_fps"),
                    outputWidth = row.value("output_width"),
                    outputHeight = row.value("output_height"),
                    outputFps = row.value("output_fps"),
                    inputPixelsPerSecond = row.value("input_pixels_per_second"),
                    outputPixelsPerSecond = row.value("output_pixels_per_second"),
                    segmentationEnabled = row.value("segmentation_enabled"),
                    segmentCount = row.value("segment_count"),
                    sourceDurationS = row.value("source_duration_s"),
                    removedDurationS = row.value("removed_duration_s"),
                    keptDurationS = row.value("kept_duration_s"),
                    powerState = row.value("power_state"),
                    thermalStatus = row.value("thermal_status")
                )
            }
            .toList()
    }

    fun invalidate() {
        requestGeneration.incrementAndGet()
        activeRequest = null
    }
}

package com.sponsorcut

internal data class KpmTimelineObservation(
    val processedMediaSeconds: Double,
    val totalMediaSeconds: Double,
    val elapsedProcessingSeconds: Double
)

internal data class KpmLiveEtaSnapshot(
    val processedMediaSeconds: Double,
    val totalMediaSeconds: Double,
    val percentage: Double,
    val remainingSeconds: Double?
)

internal class KpmLiveEta(
    private val smoothingAlpha: Double
) {
    private var highWaterProcessedSeconds = 0.0
    private var lastElapsedSeconds = 0.0
    private var totalSeconds: Double? = null
    private var validObservationCount = 0
    private var smoothedRate: Double? = null
    private var hasAcceptedObservation = false

    init {
        require(smoothingAlpha.isFinite() && smoothingAlpha > 0.0 && smoothingAlpha <= 1.0)
    }

    @Synchronized
    fun accept(observation: KpmTimelineObservation): KpmLiveEtaSnapshot? {
        val processed = observation.processedMediaSeconds
        val total = observation.totalMediaSeconds
        val elapsed = observation.elapsedProcessingSeconds
        if (!processed.isFinite() || !total.isFinite() || !elapsed.isFinite()) return null
        if (processed < 0.0 || total <= 0.0 || processed > total || elapsed <= 0.0) return null
        if ((hasAcceptedObservation && processed <= highWaterProcessedSeconds) ||
            elapsed <= lastElapsedSeconds
        ) return null
        val previousTotal = totalSeconds
        if (previousTotal != null && kotlin.math.abs(previousTotal - total) > 0.001) return null

        val latestRate = processed / elapsed
        if (!latestRate.isFinite() || latestRate < 0.0) return null
        val nextSmoothedRate = if (latestRate > 0.0) {
            smoothedRate?.let {
                smoothingAlpha * latestRate + (1.0 - smoothingAlpha) * it
            } ?: latestRate
        } else {
            smoothedRate
        }
        if (nextSmoothedRate != null &&
            (!nextSmoothedRate.isFinite() || nextSmoothedRate <= 0.0)
        ) return null

        totalSeconds = total
        highWaterProcessedSeconds = processed
        lastElapsedSeconds = elapsed
        validObservationCount++
        hasAcceptedObservation = true
        smoothedRate = nextSmoothedRate

        val remainingMedia = (total - processed).coerceAtLeast(0.0)
        val rate = smoothedRate
        val remaining = rate?.let { remainingMedia / it }
        return KpmLiveEtaSnapshot(
            processedMediaSeconds = processed,
            totalMediaSeconds = total,
            percentage = (processed / total * 100.0).coerceIn(0.0, 100.0),
            remainingSeconds = remaining?.takeIf {
                validObservationCount >= 3 && it.isFinite() && it >= 0.0
            }
        )
    }

    @Synchronized
    fun reset() {
        highWaterProcessedSeconds = 0.0
        lastElapsedSeconds = 0.0
        totalSeconds = null
        validObservationCount = 0
        smoothedRate = null
        hasAcceptedObservation = false
    }
}

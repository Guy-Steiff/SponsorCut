package com.sponsorcut

internal data class ProgressBarUpdate(
    val determinate: Boolean,
    val current: Int = 0,
    val total: Int = 0
)

internal fun progressBarUpdate(
    kind: String?,
    current: Int,
    total: Int
): ProgressBarUpdate? = when (kind) {
    ProcessingService.PROGRESS_REAL_MEDIA -> {
        if (total <= 0 || current < 0 || current > total) {
            null
        } else {
            ProgressBarUpdate(determinate = true, current = current, total = total)
        }
    }
    ProcessingService.PROGRESS_PART,
    ProcessingService.PROGRESS_PHASE -> ProgressBarUpdate(determinate = false)
    else -> null
}

internal fun shouldAdvanceProgress(
    previous: Pair<Int, Int>?,
    next: Pair<Int, Int>
): Boolean =
    next.second > 0 &&
        next.first in 0..next.second &&
        (previous == null ||
            (previous.second == next.second && next.first > previous.first))

internal data class RetainedProgressSnapshot(
    val text: String,
    val kind: String,
    val current: Int?,
    val total: Int?,
    val realMediaCurrent: Int?,
    val realMediaTotal: Int?,
    val elapsedSeconds: Double?
) {
    val realMediaProgress: Pair<Int, Int>?
        get() = if (realMediaCurrent != null && realMediaTotal != null) {
            realMediaCurrent to realMediaTotal
        } else {
            null
        }

    val broadcastKind: String
        get() = if (realMediaProgress != null) {
            ProcessingService.PROGRESS_REAL_MEDIA
        } else {
            kind
        }
}

internal class RetainedProgressState(
    initialText: String,
    initialKind: String
) {
    @Volatile
    private var retained = RetainedProgressSnapshot(
        text = initialText,
        kind = initialKind,
        current = null,
        total = null,
        realMediaCurrent = null,
        realMediaTotal = null,
        elapsedSeconds = null
    )

    @Synchronized
    fun reset(text: String, kind: String): RetainedProgressSnapshot =
        RetainedProgressSnapshot(text, kind, null, null, null, null, null).also {
            retained = it
        }

    @Synchronized
    fun enterPhase(
        text: String,
        kind: String,
        elapsedSeconds: Double?
    ): RetainedProgressSnapshot =
        retained.copy(
            text = text,
            kind = kind,
            current = null,
            total = null,
            elapsedSeconds = elapsedSeconds
        ).also {
            retained = it
        }

    @Synchronized
    fun enterPart(
        current: Int,
        total: Int,
        kind: String,
        elapsedSeconds: Double?
    ): RetainedProgressSnapshot {
        val text = if (kind == ProcessingService.PROGRESS_PART) {
            "Part $current/$total"
        } else {
            retained.text
        }
        return retained.copy(
            text = text,
            kind = kind,
            current = current,
            total = total,
            elapsedSeconds = elapsedSeconds
        ).also {
            retained = it
        }
    }

    @Synchronized
    fun enterRealMedia(
        current: Int,
        total: Int,
        kind: String,
        elapsedSeconds: Double?
    ): RetainedProgressSnapshot? {
        if (progressBarUpdate(kind, current, total)?.determinate != true) return null
        val previous = retained.realMediaProgress
        if (previous != null && (total != previous.second || current < previous.first)) {
            return retained.copy(
                kind = kind,
                current = previous.first,
                total = previous.second,
                elapsedSeconds = elapsedSeconds
            ).also { retained = it }
        }
        return retained.copy(
            kind = kind,
            current = current,
            total = total,
            realMediaCurrent = current,
            realMediaTotal = total,
            elapsedSeconds = elapsedSeconds
        ).also { retained = it }
    }

    @Synchronized
    fun refreshElapsed(elapsedSeconds: Double?): RetainedProgressSnapshot =
        retained.copy(elapsedSeconds = elapsedSeconds).also {
            retained = it
        }

    fun snapshot(): RetainedProgressSnapshot = retained
}

internal class ProgressDotState(
    private val phases: List<String>
) {
    private var phaseIndex = 0

    @Volatile
    private var active = false

    @Volatile
    var baseText: String = ""
        private set

    val isActive: Boolean
        get() = active

    @Synchronized
    fun updateBase(text: String) {
        if (text.isNotBlank()) baseText = text
    }

    @Synchronized
    fun startIfNeeded(text: String? = null): Boolean {
        text?.let(::updateBase)
        if (baseText.isBlank() || active) return false
        active = true
        return true
    }

    @Synchronized
    fun nextPhase(): String {
        val phase = phases[phaseIndex]
        phaseIndex = (phaseIndex + 1) % phases.size
        return phase
    }

    @Synchronized
    fun stop() {
        active = false
    }

    @Synchronized
    fun reset() {
        active = false
        baseText = ""
        phaseIndex = 0
    }
}

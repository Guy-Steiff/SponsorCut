package com.sponsorcut

internal object KpmCsvExportContract {
    const val MIME_TYPE = "text/csv"

    fun proposedDisplayName(requestedFileName: String): String {
        var stem = requestedFileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        while (stem.endsWith(".csv", ignoreCase = true) ||
            stem.endsWith(".txt", ignoreCase = true)
        ) {
            stem = stem.substringBeforeLast('.')
        }
        return "${stem.ifBlank { "report" }}.csv"
    }

    fun collisionSafeDisplayName(
        requestedFileName: String,
        exists: (String) -> Boolean
    ): String {
        val proposed = proposedDisplayName(requestedFileName)
        val stem = proposed.removeSuffix(".csv")
        var suffix = 0
        var candidate: String
        do {
            candidate = if (suffix == 0) proposed else "${stem}_$suffix.csv"
            suffix++
        } while (exists(candidate))
        return candidate
    }
}

package com.sponsorcut

object ProcessingReportStore {
    @Volatile
    var lastReport: ProcessingReport? = null

    @Volatile
    var lastReportFileName: String? = null

    @Volatile
    var lastReportJobId: String? = null

    fun clear() {
        lastReport = null
        lastReportFileName = null
        lastReportJobId = null
    }

    fun isCurrentSuccessfulReport(report: ProcessingReport?, expectedJobId: String?): Boolean =
        !expectedJobId.isNullOrBlank() &&
            report?.status == "done" &&
            report.jobId == expectedJobId &&
            lastReportJobId == expectedJobId
}

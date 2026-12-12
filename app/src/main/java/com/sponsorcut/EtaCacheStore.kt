package com.sponsorcut

import android.content.Context
import org.json.JSONObject
import java.io.File

object EtaCacheStore {
    private const val CACHE_DIRECTORY = "eta_cache"
    private const val CACHE_FILE_NAME = "processing_runs.jsonl"

    fun append(context: Context, report: ProcessingReport) {
        val jobId = report.jobId?.takeIf { it.isNotBlank() } ?: return
        val cacheFile = cacheFile(context)

        cacheFile.parentFile?.mkdirs()

        val existing = if (cacheFile.exists()) {
            cacheFile.readLines().filter { line ->
                val cachedJobId = runCatching {
                    JSONObject(line).optString("job_id")
                }.getOrNull()

                cachedJobId != jobId
            }
        } else {
            emptyList()
        }

        val updated = existing + report.toCacheJson().toString()
        val lineSeparator = System.lineSeparator()

        cacheFile.writeText(
            updated.joinToString(separator = lineSeparator) { it } +
                lineSeparator
        )
    }

    fun load(context: Context): List<JSONObject> {
        val cacheFile = cacheFile(context)

        if (!cacheFile.exists()) return emptyList()

        return cacheFile.readLines()
            .mapNotNull { line ->
                line.takeIf { it.isNotBlank() }?.let { raw ->
                    runCatching { JSONObject(raw) }.getOrNull()
                }
            }
    }

    fun clear(context: Context) {
        cacheFile(context).delete()
    }

    private fun cacheFile(context: Context): File {
        return File(File(context.filesDir, CACHE_DIRECTORY), CACHE_FILE_NAME)
    }
}

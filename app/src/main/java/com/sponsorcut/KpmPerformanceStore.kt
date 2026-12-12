package com.sponsorcut

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.Executor

data class KpmCsvRow(
    val values: List<String>
) {
    fun value(column: String): String? =
        ProcessingReport.CSV_COLUMNS.indexOf(column)
            .takeIf { it >= 0 }
            ?.let(values::get)

    val jobId: String
        get() = value("job_id").orEmpty()
}

data class KpmAppendResult(
    val appended: Boolean,
    val duplicate: Boolean = false,
    val error: String? = null
)

object KpmPerformanceStore {
    private const val TAG = "KpmPerformanceStore"
    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "SponsorCut-KPM-IO").apply { isDaemon = true }
    }

    internal fun ioExecutor(): Executor = io

    internal data class ParsedCsv(
        val hasValidHeader: Boolean,
        val rows: List<List<String>>,
        val incompleteFinalRecord: Boolean,
        val incompleteFinalQuoted: Boolean
    )

    fun append(
        context: Context,
        report: ProcessingReport
    ): CompletableFuture<KpmAppendResult> {
        val future = CompletableFuture<KpmAppendResult>()
        io.execute {
            future.complete(appendToFiles(durableFile(context), mirrorFile(context), report))
        }
        return future
    }

    internal fun appendToFiles(
        durable: File,
        mirror: File,
        report: ProcessingReport
    ): KpmAppendResult {
        return try {
            val jobId = report.jobId?.takeIf(String::isNotBlank)
                ?: error("Cannot append KPM report without a job ID")
            durable.parentFile?.let {
                if (!it.exists() && !it.mkdirs()) error("Cannot create KPM directory")
            }

            val isNew = !durable.exists()
            if (!isNew && !durable.isFile) error("Durable KPM path is not a file")
            if (!isNew) {
                migrateLegacyDurableFile(durable)
            }
            val existingBytes = if (isNew) byteArrayOf() else durable.readBytes()
            val parsed = if (isNew) {
                ParsedCsv(true, emptyList(), false, false)
            } else {
                parseCsv(String(existingBytes, StandardCharsets.UTF_8))
            }
            if (!parsed.hasValidHeader) {
                error("Durable KPM CSV header is invalid; preserved existing file")
            }

            val existingJobIds = parsed.rows
                .asSequence()
                .filter { it.size == ProcessingReport.CSV_COLUMNS.size }
                .map { it[1] }
                .filter(String::isNotBlank)
                .toSet()
            if (jobId in existingJobIds) {
                KpmAppendResult(appended = false, duplicate = true)
            } else {
                val prefix = when {
                    isNew -> ProcessingReport.CSV_HEADER + "\n"
                    parsed.incompleteFinalRecord && parsed.incompleteFinalQuoted -> "\n\"x,\n"
                    parsed.incompleteFinalRecord -> "\n"
                    existingBytes.isNotEmpty() &&
                        existingBytes.last() != '\n'.code.toByte() &&
                        existingBytes.last() != '\r'.code.toByte() -> "\n"
                    else -> ""
                }
                FileOutputStream(durable, true).use { stream ->
                    if (prefix.isNotEmpty()) {
                        stream.write(prefix.toByteArray(StandardCharsets.UTF_8))
                    }
                    stream.write(report.toCsvRow().toByteArray(StandardCharsets.UTF_8))
                    stream.write('\n'.code)
                    stream.flush()
                    stream.fd.sync()
                }

                try {
                    repairMirrorFile(mirror, durable.readBytes())
                } catch (e: Exception) {
                    logFailure("Cache mirror refresh failed after job=$jobId append", e)
                }
                DiagLog.append(
                    TAG,
                    "Appended KPM job=$jobId mode=${report.mode} " +
                        "streamKind=${report.streamKind} " +
                        "inputVideo=${report.inputVideoCodec} " +
                        "inputAudio=${report.inputAudioCodec} " +
                        "sourceDuration=${report.sourceDurationS} " +
                        "keptDuration=${report.keptDurationS} " +
                        "processingTime=${report.processingTimeS} " +
                        "aObserved=${report.aObserved}"
                )
                KpmAppendResult(appended = true)
            }
        } catch (e: Exception) {
            logFailure("Durable KPM append failed", e)
            KpmAppendResult(appended = false, error = e.message)
        }
    }

    fun loadDurable(
        context: Context,
        repairMirror: Boolean = true
    ): CompletableFuture<List<KpmCsvRow>> {
        val future = CompletableFuture<List<KpmCsvRow>>()
        io.execute {
            val rows = try {
                val file = durableFile(context)
                if (!file.isFile || file.length() == 0L) {
                    emptyList()
                } else {
                    migrateLegacyDurableFile(file)
                    val parsed = parseCsv(
                        file.readText(StandardCharsets.UTF_8)
                    )
                    if (!parsed.hasValidHeader) {
                        Log.e(TAG, "Durable KPM CSV header is invalid; history unavailable")
                        emptyList()
                    } else {
                        val seenJobIds = mutableSetOf<String>()
                        parsed.rows.mapNotNull { values ->
                            val jobId = values.getOrNull(1).orEmpty()
                            if (
                                values.size == ProcessingReport.CSV_COLUMNS.size &&
                                values.getOrNull(2) == "done" &&
                                jobId.isNotBlank() &&
                                seenJobIds.add(jobId)
                            ) {
                                KpmCsvRow(values)
                            } else {
                                null
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                logFailure("Unable to load durable KPM history", e)
                emptyList()
            }
            if (repairMirror) {
                try {
                    val durable = durableFile(context)
                    if (durable.isFile) {
                        repairMirrorFile(mirrorFile(context), durable.readBytes())
                    }
                } catch (e: Exception) {
                    logFailure("Cache mirror repair failed during KPM load", e)
                }
            }
            future.complete(rows)
        }
        return future
    }

    fun clear(context: Context): CompletableFuture<Boolean> {
        val future = CompletableFuture<Boolean>()
        io.execute {
            val result = try {
                val durable = durableFile(context)
                val mirror = mirrorFile(context)
                val durableRemoved = if (durable.exists()) durable.delete() else true
                val mirrorRemoved = if (mirror.exists()) mirror.delete() else true
                DiagLog.append(
                    TAG,
                    "KPM history cleared durable=$durableRemoved mirror=$mirrorRemoved"
                )
                durableRemoved && mirrorRemoved
            } catch (e: Exception) {
                logFailure("Unable to clear KPM history", e)
                false
            }
            future.complete(result)
        }
        return future
    }

    fun repairMirror(context: Context): CompletableFuture<Boolean> {
        val future = CompletableFuture<Boolean>()
        io.execute {
            val repaired = try {
                val durable = durableFile(context)
                if (!durable.isFile) {
                    false
                } else {
                    repairMirrorFile(mirrorFile(context), durable.readBytes())
                    true
                }
            } catch (e: Exception) {
                logFailure("Cache mirror repair failed", e)
                false
            }
            future.complete(repaired)
        }
        return future
    }

    private val legacyCsvColumns: List<String> =
        ProcessingReport.CSV_COLUMNS.filterNot { it == "stream_kind" }

    private fun migrateLegacyDurableFile(file: File): Boolean {
        if (!file.isFile || file.length() == 0L) return false

        val original = file.readText(StandardCharsets.UTF_8)
        if (parseCsv(original).hasValidHeader) return false

        val legacy = parseCsv(original, legacyCsvColumns)
        if (!legacy.hasValidHeader) return false

        val migratedRows = legacy.rows.joinToString("\n") { row ->
            val upgraded = row.toMutableList()
            upgraded.add(5, "")
            upgraded.joinToString(",") { ProcessingReport.csvEscape(it) }
        }
        val migrated = ProcessingReport.CSV_HEADER + "\n" + migratedRows + "\n"

        val parent = file.parentFile ?: error("KPM durable directory is unavailable")
        if (!parent.exists() && !parent.mkdirs()) {
            error("Cannot create KPM durable directory")
        }
        val temp = File(parent, "${file.name}.migrate.tmp")
        try {
            FileOutputStream(temp, false).use { stream ->
                stream.write(migrated.toByteArray(StandardCharsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
            try {
                java.nio.file.Files.move(
                    temp.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                java.nio.file.Files.move(
                    temp.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            }
            DiagLog.append(
                TAG,
                "Migrated legacy KPM history to stream_kind schema; " +
                    "rows=${legacy.rows.size}"
            )
            return true
        } finally {
            temp.delete()
        }
    }

    private fun durableFile(context: Context): File =
        File(File(context.filesDir, "kpm"), "performance_runs.csv")

    private fun mirrorFile(context: Context): File =
        File(File(context.cacheDir, "kpm"), "performance_runs.csv")

    internal fun repairMirrorFile(mirror: File, durableBytes: ByteArray) {
        val mirrorIsComplete = try {
            val current = mirror.takeIf(File::isFile)?.readBytes()
            current != null &&
                    current.contentEquals(durableBytes) &&
                    parseCsv(String(current, StandardCharsets.UTF_8)).let {
                        it.hasValidHeader && !it.incompleteFinalRecord
                    }
        } catch (_: Exception) {
            false
        }
        if (mirrorIsComplete) return

        val parent = mirror.parentFile ?: error("KPM mirror has no parent directory")
        if (!parent.exists() && !parent.mkdirs()) error("Cannot create KPM mirror directory")
        val temp = File(parent, "${mirror.name}.tmp")
        try {
            FileOutputStream(temp, false).use { stream ->
                stream.write(durableBytes)
                stream.flush()
                stream.fd.sync()
            }
            try {
                java.nio.file.Files.move(
                    temp.toPath(),
                    mirror.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Exception) {
                java.nio.file.Files.move(
                    temp.toPath(),
                    mirror.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    internal fun parseCsv(
        text: String,
        expectedColumns: List<String> = ProcessingReport.CSV_COLUMNS
    ): ParsedCsv {
        val records = mutableListOf<Pair<List<String>, Boolean>>()
        var fields = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var afterQuote = false
        var malformed = false
        var hasRecordContent = false
        var incompleteFinal = false
        var index = 0

        fun endField() {
            fields += field.toString()
            field.setLength(0)
            afterQuote = false
        }

        fun endRecord() {
            endField()
            records += fields.toList() to malformed
            fields = mutableListOf()
            malformed = false
            hasRecordContent = false
        }

        while (index < text.length) {
            val ch = text[index]
            hasRecordContent = true
            if (quoted) {
                if (ch == '"') {
                    if (index + 1 < text.length && text[index + 1] == '"') {
                        field.append('"')
                        index++
                    } else {
                        quoted = false
                        afterQuote = true
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when {
                    afterQuote && ch == ',' -> endField()
                    afterQuote && (ch == '\n' || ch == '\r') -> {
                        endRecord()
                        if (ch == '\r' && index + 1 < text.length && text[index + 1] == '\n') {
                            index++
                        }
                    }
                    afterQuote -> {
                        malformed = true
                        afterQuote = false
                        field.append(ch)
                    }
                    ch == '"' && field.isEmpty() -> quoted = true
                    ch == '"' -> {
                        malformed = true
                        field.append(ch)
                    }
                    ch == ',' -> endField()
                    ch == '\n' || ch == '\r' -> {
                        endRecord()
                        if (ch == '\r' && index + 1 < text.length && text[index + 1] == '\n') {
                            index++
                        }
                    }
                    else -> field.append(ch)
                }
            }
            index++
        }

        if (quoted) {
            incompleteFinal = true
        } else if (hasRecordContent || fields.isNotEmpty() || field.isNotEmpty()) {
            incompleteFinal = true
        }

        val headerRecord = records.firstOrNull()
        val validHeader = headerRecord != null &&
                !headerRecord.second &&
                headerRecord.first == expectedColumns
        val validRows = if (validHeader) {
            records.drop(1)
                .filterNot { it.second }
                .map { it.first }
                .filter { it.size == expectedColumns.size }
        } else {
            emptyList()
        }
        return ParsedCsv(validHeader, validRows, incompleteFinal, quoted)
    }

    private fun logFailure(message: String, error: Exception) {
        Log.e(TAG, message, error)
        DiagLog.append(TAG, "$message: ${error.message}")
    }
}

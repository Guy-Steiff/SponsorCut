package com.sponsorcut

import org.json.JSONObject

data class ProcessingReport(
    val logFile: String? = null,
    val jobId: String?,
    val status: String?,
    val source: String?,
    val mode: String?,
    val streamKind: String? = null,
    val inputContainer: String?,
    val inputVideoCodec: String?,
    val inputAudioCodec: String?,
    val inputWidth: Int?,
    val inputHeight: Int?,
    val inputFps: Double?,
    val inputVideoBitrateKbps: Double?,
    val inputAudioSampleRateHz: Int?,
    val inputAudioChannels: Int?,
    val sourceDurationS: Double?,
    val inputSizeMb: Double?,
    val segmentationEnabled: Boolean?,
    val segmentCount: Int?,
    val removedDurationS: Double?,
    val keptDurationS: Double?,
    val outputContainer: String?,
    val outputVideoCodec: String?,
    val outputAudioCodec: String?,
    val outputWidth: Int?,
    val outputHeight: Int?,
    val outputFps: Double?,
    val outputVideoBitrateKbps: Double?,
    val outputAudioBitrateKbps: Double?,
    val outputDurationS: Double?,
    val outputSizeMb: Double?,
    val processingTimeS: Double?,
    val aReported: Double?,
    val aObserved: Double?,
    val ffmpegFinalSpeedX: Double?,
    val ffmpegFinalFps: Double?,
    val ffmpegFinalFrameCount: Long?,
    val inputPixelsPerSecond: Double?,
    val outputPixelsPerSecond: Double?,
    val powerState: String?,
    val batteryTempC: Double?,
    val thermalStatus: String?,
    val warningCount: Int?,
    val errorCount: Int?,
    val savedTo: String?
) {
    val playTimeS: String
        get() = ""

    fun toCsvRow(): String {
        val values = listOf(
            logFile, jobId, status, source, mode, streamKind, inputContainer,
            inputVideoCodec, inputAudioCodec, inputWidth, inputHeight,
            inputFps, inputVideoBitrateKbps, inputAudioSampleRateHz,
            inputAudioChannels, sourceDurationS, inputSizeMb,
            segmentationEnabled?.let { if (it) "yes" else "no" },
            segmentCount, removedDurationS, keptDurationS, outputContainer,
            outputVideoCodec, outputAudioCodec, outputWidth, outputHeight,
            outputFps, outputVideoBitrateKbps, outputAudioBitrateKbps,
            outputDurationS, outputSizeMb, processingTimeS, playTimeS,
            aReported, aObserved, ffmpegFinalSpeedX, ffmpegFinalFps,
            ffmpegFinalFrameCount, inputPixelsPerSecond,
            outputPixelsPerSecond, powerState, batteryTempC, thermalStatus,
            warningCount, errorCount, savedTo
        )
        return values.joinToString(",") { value ->
            csvEscape(value?.toString().orEmpty())
        }

    }

    fun toCsvDocumentContent(): String =
        "$CSV_HEADER\n${toCsvRow()}\n"

    fun toCacheJson(): JSONObject = JSONObject().apply {
        put("job_id", jobId ?: "")
        put("csv_row", toCsvRow())
    }

    companion object {
        val CSV_COLUMNS = listOf(
            "log_file", "job_id", "status", "source", "mode", "stream_kind",
            "input_container", "input_video_codec", "input_audio_codec",
            "input_width", "input_height", "input_fps",
            "input_video_bitrate_kbps", "input_audio_sample_rate_hz",
            "input_audio_channels", "source_duration_s", "input_size_mb",
            "segmentation_enabled", "segment_count", "removed_duration_s",
            "kept_duration_s", "output_container", "output_video_codec",
            "output_audio_codec", "output_width", "output_height",
            "output_fps", "output_video_bitrate_kbps",
            "output_audio_bitrate_kbps", "output_duration_s",
            "output_size_mb", "processing_time_s", "play_time_s",
            "a_reported", "a_observed", "ffmpeg_final_speed_x",
            "ffmpeg_final_fps", "ffmpeg_final_frame_count",
            "input_pixels_per_second", "output_pixels_per_second",
            "power_state", "battery_temp_c", "thermal_status",
            "warning_count", "error_count", "saved_to"
        )
        val CSV_HEADER: String = CSV_COLUMNS.joinToString(",")

        fun fromCsvRow(values: List<String>): ProcessingReport? {
            if (values.size != CSV_COLUMNS.size) return null
            fun value(column: String): String? =
                values[CSV_COLUMNS.indexOf(column)].takeIf(String::isNotEmpty)
            fun double(column: String): Double? =
                value(column)?.toDoubleOrNull()?.takeIf(Double::isFinite)
            fun int(column: String): Int? = value(column)?.toIntOrNull()
            fun long(column: String): Long? = value(column)?.toLongOrNull()
            fun yesNo(column: String): Boolean? = when (value(column)) {
                "yes" -> true
                "no" -> false
                else -> null
            }

            val id = value("job_id") ?: return null
            if (value("status") != "done") return null
            return ProcessingReport(
                logFile = value("log_file"),
                jobId = id,
                status = value("status"),
                source = value("source"),
                mode = value("mode"),
                streamKind = value("stream_kind"),
                inputContainer = value("input_container"),
                inputVideoCodec = value("input_video_codec"),
                inputAudioCodec = value("input_audio_codec"),
                inputWidth = int("input_width"),
                inputHeight = int("input_height"),
                inputFps = double("input_fps"),
                inputVideoBitrateKbps = double("input_video_bitrate_kbps"),
                inputAudioSampleRateHz = int("input_audio_sample_rate_hz"),
                inputAudioChannels = int("input_audio_channels"),
                sourceDurationS = double("source_duration_s"),
                inputSizeMb = double("input_size_mb"),
                segmentationEnabled = yesNo("segmentation_enabled"),
                segmentCount = int("segment_count"),
                removedDurationS = double("removed_duration_s"),
                keptDurationS = double("kept_duration_s"),
                outputContainer = value("output_container"),
                outputVideoCodec = value("output_video_codec"),
                outputAudioCodec = value("output_audio_codec"),
                outputWidth = int("output_width"),
                outputHeight = int("output_height"),
                outputFps = double("output_fps"),
                outputVideoBitrateKbps = double("output_video_bitrate_kbps"),
                outputAudioBitrateKbps = double("output_audio_bitrate_kbps"),
                outputDurationS = double("output_duration_s"),
                outputSizeMb = double("output_size_mb"),
                processingTimeS = double("processing_time_s"),
                aReported = double("a_reported"),
                aObserved = double("a_observed"),
                ffmpegFinalSpeedX = double("ffmpeg_final_speed_x"),
                ffmpegFinalFps = double("ffmpeg_final_fps"),
                ffmpegFinalFrameCount = long("ffmpeg_final_frame_count"),
                inputPixelsPerSecond = double("input_pixels_per_second"),
                outputPixelsPerSecond = double("output_pixels_per_second"),
                powerState = value("power_state"),
                batteryTempC = double("battery_temp_c"),
                thermalStatus = value("thermal_status"),
                warningCount = int("warning_count"),
                errorCount = int("error_count"),
                savedTo = value("saved_to")
            )
        }

        internal fun csvEscape(value: String): String =
            if (value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
                "\"${value.replace("\"", "\"\"")}\""
            } else {
                value
            }
    }
}

package com.sponsorcut

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

class KpmDiagnosticsActivity : Activity() {
    private lateinit var content: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (16 * resources.displayMetrics.density).toInt()
        content = TextView(this).apply {
            textSize = 14f
            setPadding(padding, padding, padding, padding)
        }
        val scroll = ScrollView(this).apply {
            addView(content, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@KpmDiagnosticsActivity).apply {
                text = getString(R.string.kpm_diagnostics_title)
                textSize = 22f
                setPadding(padding, padding, padding, padding / 2)
            })
            addView(scroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ))
        }
        setContentView(layout)
        content.text = getString(R.string.kpm_diagnostics_empty)

        KpmPerformanceStore.loadDurable(this, repairMirror = false)
            .thenApplyAsync(
                KpmDiagnosticsModel::summarize,
                KpmPerformanceStore.ioExecutor()
            )
            .whenComplete { groups, failure ->
                runOnUiThread {
                    if (failure != null || groups.isNullOrEmpty()) {
                        content.text = getString(R.string.kpm_diagnostics_empty)
                    } else {
                        content.text = groups.joinToString("\n\n") { group ->
                            val mode = when (group.mode) {
                                "fast" -> "Fast"
                                "hw" -> "HW-Accurate"
                                "sw" -> "SW-Accurate"
                                else -> group.mode
                            }
                            val streamLabel = when (group.streamKind) {
                                "audio-only" -> "Audio only"
                                "video-only" -> "Video only"
                                "both" -> "Video and audio"
                                else -> "Unknown stream kind"
                            }

                            buildString {
                                append("$mode · $streamLabel")
                                append(
                                    "\nInput codec: " +
                                        group.inputVideoCodec.uppercase(Locale.ROOT)
                                )
                                append(
                                    "\nOutput codec: " +
                                        group.outputVideoCodec.uppercase(Locale.ROOT)
                                )
                                append("\nSamples: ${group.sampleCount}")
                                append("\nValid a_observed: ${group.validObservedCount}")
                                if (group.validObservedCount == 0) {
                                    append("\n")
                                    append(getString(R.string.kpm_diagnostics_limited))
                                } else {
                                    append("\nMean: ${number(group.mean)}")
                                    append("\nMedian: ${number(group.median)}")
                                    append("\nStandard deviation: ${number(group.standardDeviation)}")
                                    append("\nMinimum: ${number(group.minimum)}")
                                    append("\nMaximum: ${number(group.maximum)}")

                                    group.lowerComponent?.let { component ->
                                        append("\n\nLower a component")
                                        append("\nGMM mean: ${number(component.gmmMean)}")
                                        append("\nWeight: ${number(component.weight)}")
                                        append("\nAssigned samples: ${component.assignedSampleCount}")
                                        append("\nMean: ${number(component.mean)}")
                                        append("\nMedian: ${number(component.median)}")
                                        append("\nStandard deviation: ${number(component.standardDeviation)}")
                                        append("\nMinimum: ${number(component.minimum)}")
                                        append("\nMaximum: ${number(component.maximum)}")
                                    }

                                    group.higherComponent?.let { component ->
                                        append("\n\nHigher a component")
                                        append("\nGMM mean: ${number(component.gmmMean)}")
                                        append("\nWeight: ${number(component.weight)}")
                                        append("\nAssigned samples: ${component.assignedSampleCount}")
                                        append("\nMean: ${number(component.mean)}")
                                        append("\nMedian: ${number(component.median)}")
                                        append("\nStandard deviation: ${number(component.standardDeviation)}")
                                        append("\nMinimum: ${number(component.minimum)}")
                                        append("\nMaximum: ${number(component.maximum)}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
    }

    private fun number(value: Double?): String =
        value?.takeIf(Double::isFinite)
            ?.let { String.format(Locale.ROOT, "%.4f", it) }
            ?: "—"
}

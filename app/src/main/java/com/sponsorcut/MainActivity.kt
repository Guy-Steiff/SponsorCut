// app/src/main/java/com/sponsorcut/MainActivity.kt

package com.sponsorcut

import android.app.Activity
import android.annotation.SuppressLint
import androidx.core.content.ContextCompat
import android.content.BroadcastReceiver
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.CheckBox
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import androidx.core.content.withStyledAttributes
import androidx.core.net.toUri
import androidx.core.view.isEmpty
import androidx.core.view.isVisible
import androidx.core.view.isNotEmpty
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import com.sponsorcut.core.model.ExecutionMode
import com.sponsorcut.core.model.StreamSelection
import java.util.Locale
import java.util.Calendar
import kotlin.math.roundToLong
//note:
//a solution that I gave for that problem for other spinners was:
//for the available codecs list
//create a special dataframe like variable for the spinner representation and choice
//example:
//index, original_name, spinner_name
//0, MPEG-4 Part 2, MPEG-4 Part 2
//1, H.264 MediaCodec, H.264 MediaCodec
//2, HEVC MediaCodec, HEVC MediaCodec
//
//then if the the input is of H.264 MediaCodec codec adjust the dataframe:
//index, original_name, spinner_name
//1, H.264 MediaCodec, H.264 MediaCodec - input
//0, MPEG-4 Part 2, MPEG-4 Part 2
//2, HEVC MediaCodec, HEVC MediaCodec
//
//that way no dupliocates exist and the identity of each codec is preserved and not confused
//
//sinmilarly for fallback, this is what should appear in the spinner, resorted for the fallback / input, but with its original identity preserved
class MainActivity : Activity() {

    private companion object {
        private const val SEGMENT_END_DURATION_TOLERANCE_SEC = 0.05
    }


    private lateinit var statusView: TextView
    private lateinit var idInput: EditText
    private lateinit var retryButton: Button
    private lateinit var pickFolderButton: Button
    private lateinit var radioFast: RadioButton
    private lateinit var radioSwAccurate: RadioButton
    private lateinit var radioHwAccurate: RadioButton
    private lateinit var radioKeepBoth: RadioButton
    private lateinit var radioAudioOnly: RadioButton
    private lateinit var radioVideoOnly: RadioButton
    private lateinit var containerSpinner: Spinner
    private lateinit var videoCodecSpinner: Spinner
    private lateinit var audioCodecSpinner: Spinner
    private lateinit var audioContainerSpinner: Spinner
    private lateinit var videoSectionSpinner: Spinner
    private lateinit var audioSectionSpinner: Spinner
    private lateinit var qualityModeSpinner: Spinner
    private lateinit var crfSpinner: Spinner
    private lateinit var cqSpinner: Spinner
    private lateinit var bitrateInput: EditText
    private lateinit var presetSpinner: Spinner
    private lateinit var frameRateSpinner: Spinner
    private lateinit var resolutionSpinner: Spinner
    private lateinit var audioSampleRateSpinner: Spinner
    private lateinit var audioBitrateInput: EditText
    private lateinit var audioBitratePresetSpinner: Spinner
    private lateinit var videoInputInfoView: TextView
    private lateinit var audioInputInfoView: TextView
    private lateinit var segmentCategoryContainer: LinearLayout
    private lateinit var segmentListContainer: LinearLayout
    private lateinit var megaCutVariantSpinner: Spinner

    private var encoderCatalog: List<EncoderOption> = emptyList()
    private var uiVideoChoices: List<SpinnerRow<EncoderOption?>> = emptyList()
    private var uiAudioChoices: List<SpinnerRow<EncoderOption?>> = emptyList()
    private var videoSectionRows: List<SpinnerRow<Boolean>> = emptyList()
    private var audioSectionRows: List<SpinnerRow<Boolean>> = emptyList()
    private var videoContainerRows: List<SpinnerRow<String?>> = emptyList()
    private var audioContainerRows: List<SpinnerRow<String?>> = emptyList()
    private var qualityModeRows: List<SpinnerRow<Boolean>> = emptyList()
    private var crfRows: List<SpinnerRow<Int>> = emptyList()
    private var cqRows: List<SpinnerRow<Int?>> = emptyList()
    private var videoBitratePresetRows: List<SpinnerRow<Long?>> = emptyList()
    private var videoPresetRows: List<SpinnerRow<String>> = emptyList()
    private var resolutionRows: List<SpinnerRow<Int?>> = emptyList()
    private var audioSampleRateRows: List<SpinnerRow<Int?>> = emptyList()
    private var audioBitratePresetRows: List<SpinnerRow<Long?>> = emptyList()
    private val spinnerRows = mutableMapOf<Spinner, List<SpinnerRow<*>>>()
    private val expectedSpinnerSelectionIds = mutableMapOf<Spinner, String>()
    private var refreshOutputOptionsCallback: ((String) -> Unit)? = null
    private var inspectionGeneration = 0L
    private val segmentFetchHandler = Handler(Looper.getMainLooper())
    private var pendingSegmentFetchId: String? = null
    private var detectedCategories: List<String> = emptyList()
    private val dynamicCategoryCheckboxes = mutableMapOf<String, CheckBox>()

    private var segmentEditingLocked = false
    private var aboutArticleVisible = false
    private var aboutBackAction: (() -> Unit)? = null
    private val selectedSegmentIndexes = mutableSetOf<Int>()
    private val segmentCheckboxes = mutableMapOf<Int, CheckBox>()
    private var megaCutVariants: List<MegaCutVariant> = emptyList()
    private var selectedMegaCutVariantId: String? = null
    private var suppressMegaCutVariantSelection = false
    private var activeMegaCutLookup: MediaLookupResult? = null
    private var currentSegments: List<SponsorSegmentInfo> = emptyList()
    private val invalidSegmentIndexes = mutableSetOf<Int>()
    private var hasManualSegmentEdits = false
    private var pendingSegmentSaveFormat: String? = null
    private lateinit var addSegmentButton: Button
    private lateinit var saveSegmentsTxtButton: Button
    private lateinit var saveSegmentsJsonButton: Button
    private lateinit var clearSummaryButton: Button
    private var suppressCategoryCallbacks = false
    private lateinit var streamGroup: RadioGroup
    private var manualStreamSelection: StreamSelection = StreamSelection.BOTH
    private var streamSelectionForced = false
    private var suppressStreamCallbacks = false
    private lateinit var streamOptionsLabel: TextView

    private var videoSectionCustom = false
    private var audioSectionCustom = false
    private var selectedVideoEncoder: String? = null
    private var selectedAudioEncoder: String? = null
    private var selectedAudioContainer: String? = null
    private var selectedContainer: String? = null
    private var policyPreviewVideoEncoder: String? = null
    private var policyPreviewAudioEncoder: String? = null
    private var qualityUsesCrf = false
    private var selectedCrf: Int = 23
    private var selectedCq: Int? = null
    private var selectedPreset: String = "medium"
    private var presetControlAvailable = false
    private var inputFrameRate: String? = null

    private val frameRateTable = DropdownTable(
        originalValues = listOf(
            "30",
            "23.976",
            "24",
            "25",
            "29.97",
            "50",
            "59.94",
            "60"
        ),
        normalize = { value ->
            val raw = value.trim()
            val match = Regex("\\d+(?:\\.\\d+)?").find(raw)
            val number = match?.value ?: raw
            if (number.contains('.')) {
                number.trimEnd('0').trimEnd('.')
            } else {
                number
            }
        }
    )

    private var frameRateRows: List<SpinnerRow<String>> = emptyList()
    private var selectedFrameRate: String? = null
    private var frameRateIsAuto = true
    private var videoBitrateIsAuto = true
    private var selectedVideoBitratePreset = "input"
    private var updatingVideoBitrateInput = false
    private var outputResolutionPreview: TranscodePolicy.OutputResolution? = null
    private var selectedResolutionHeight: Int? = null
    private var selectedAudioSampleRate: Int? = null
    private var selectedAudioBitratePreset: String? = null
    private var audioBitrateFallbackActive = false
    private var audioBitrateIsAuto = true
    private var updatingAudioBitrateInput = false
    private var suppressOutputCallbacks = false
    private lateinit var bitratePresetSpinner: Spinner
    private lateinit var outputConsequenceView: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var browseFileButton: Button
    private lateinit var loadSegmentsButton: Button
    private lateinit var openPlayerButton: Button
    private lateinit var cancelButton: Button
    private lateinit var logButton: Button
    private lateinit var saveLogButton: Button
    private lateinit var saveReportButton: Button
    private var completedKpmJobId: String? = null
    private var completedKpmRestoreGeneration = 0L
    private lateinit var preRunEstimateView: TextView
    private lateinit var estimateDebugOverlay: TextView
    private lateinit var processGateOverlay: TextView
    private lateinit var gmmDebugOverlay: TextView
    private var preRunEstimateRequestGeneration = 0L
    private val estimateRefreshHandler = Handler(Looper.getMainLooper())
    private var estimateRefreshRunnable: Runnable? = null
    private var activePreRunEstimateRequest: KpmEstimateRequestIdentity? = null
    private var lastPreRunEstimateIdentity: KpmEstimateRequestIdentity? = null
    private lateinit var liveEtaView: TextView
    private val kpmResearchCoordinator = KpmResearchCoordinator()
    private lateinit var logView: TextView
    private lateinit var donationView: LinearLayout
    private lateinit var databaseStatusView: TextView
    private lateinit var databaseSearchInput: EditText
    private lateinit var databaseSearchButton: Button
    private lateinit var databaseAdvancedButton: Button
    private lateinit var databaseAdvancedPanel: LinearLayout
    private lateinit var databasePlatformSpinner: Spinner
    private lateinit var databaseVariantSpinner: Spinner
    private lateinit var databaseDateFromInput: EditText
    private lateinit var databaseDateToInput: EditText
    private lateinit var databaseResultsContainer: LinearLayout
    private lateinit var databasePreviousPageButton: Button
    private lateinit var databasePageLabel: TextView
    private lateinit var databaseNextPageButton: Button
    private var databaseNextOffset = 0
    private var databaseIsLoading = false
    private var databaseCurrentPage = 0
    private var databaseHasNextPage = false
    private var showProcessScreen: (() -> Unit)? = null
    private var currentDestination = 0
    private lateinit var modeHintView: TextView
    private lateinit var idCardView: LinearLayout
    private lateinit var idCardIcon: TextView
    private lateinit var idCardNote: TextView
    private lateinit var fileCardView: LinearLayout
    private lateinit var fileCardIcon: TextView
    private lateinit var fileCardLabel: TextView
    private lateinit var processWithoutSegmentsCheckBox: CheckBox
    private lateinit var selectedSegmentsTotalView: TextView

    private enum class CardState { PENDING, CHECKING, OK, ERROR }

    private var idCardState = CardState.PENDING
    private var fileCardState = CardState.PENDING
    private val dotHandler = Handler(Looper.getMainLooper())
    private var dotRunnable: Runnable? = null
    private val dotPhases = arrayOf(".", "..", "...")
    private var dotPhaseIdx = 0
    private var dotBaseText = ""
    private var pendingUri: Uri? = null
    private var cachedSegments: List<SponsorSegmentInfo>? = null  // null=not fetched yet
    private var lastFetchedId: String = ""
    private var mediaLookupGeneration = 0L
    private var activeMediaLookupKey: String? = null
    private var cachedTitle: String? = null
    private var cachedAuthor: String? = null
    private var cachedFileName: String? = null
    private var cachedPlatform: String? = null
    private var cachedMediaSource: MediaSource? = null
    private val megaCutClient = MegaCutClient()
    private val prefsName = "sponsorcut_prefs"
    private val keyLastVideoId = "last_video_id"
    private val keyLastVideoIdTs = "last_video_id_ts"

    // Shared seven-day memory for the most recently successfully identified source.
    private val keyLastSourcePlatform = "last_source_platform"
    private val keyLastSourceExternalId = "last_source_external_id"
    private val keyLastSourceIdentifierKind = "last_source_identifier_kind"
    private val keyLastSourceCanonicalUrl = "last_source_canonical_url"
    private val keyLastSourceTs = "last_source_ts"
    private val keyOutputFolderUri = "output_folder_uri"
    private val keyFrameAccurate = "frame_accurate"
    private val keyHwAccurate = "hw_accurate"
    private val keyUseSegmentation = "use_segmentation"
    private val keyLastFileUri = "last_file_uri"
    private val keyLastFileName = "last_file_name"
    private val keyActiveProcessingId = "active_processing_id"
    private val keyActiveProcessingUri = "active_processing_uri"
    private val keyActiveProcessingFileName = "active_processing_file_name"
    private val keyActiveProcessingTitle = "active_processing_title"
    private val keyActiveProcessingAuthor = "active_processing_author"
    private val keyLastOutputFileName = "last_output_file_name"
    private val keyLastCompletedStatus = "last_completed_status"
    private val keyLastCompletedLog = "last_completed_log"
    private val recentIdMaxAgeMs = 7 * 24 * 60 * 60 * 1000L  // 7 days
    private val tag = "SponsorCut"
    private val pickFolderRequestCode = 42
    private val browseFileRequestCode = 43
    private val pickSegmentsRequestCode = 44
    private val saveSegmentsTxtRequestCode = 45
    private val saveSegmentsJsonRequestCode = 46

    private var localSegmentFileUri: Uri? = null

    // Prevents programmatic YouTube-ID updates from being treated as an
    // explicit user selection of SponsorBlock.
    private var suppressIdTextWatcher = false
    private var localSegmentFileName: String? = null
    private var localSegments: List<SponsorSegmentInfo>? = null
    private var localSegmentWarnings: List<SegmentWarning> = emptyList()
    private var localSegmentText: String? = null
    private var localSegmentsAwaitingDuration = false
    private var localSegmentsResolvedDurationSec: Double? = null
    private var suppressLocalSegmentReloadOnce = false

    private val categoryCheckboxes = mutableMapOf<String, CheckBox>()

    private val progressReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val receivedIntent = intent ?: return

            val current = receivedIntent.getIntExtra(
                ProcessingService.EXTRA_PROGRESS_CURRENT,
                -1
            )
            val total = receivedIntent.getIntExtra(
                ProcessingService.EXTRA_PROGRESS_TOTAL,
                -1
            )
            val text = receivedIntent.getStringExtra(
                ProcessingService.EXTRA_PROGRESS_TEXT
            ) ?: return
            val done = receivedIntent.getBooleanExtra(
                ProcessingService.EXTRA_DONE,
                false
            )
            val error = receivedIntent.getBooleanExtra(
                ProcessingService.EXTRA_ERROR,
                false
            )
            val cancelled = receivedIntent.getBooleanExtra(
                ProcessingService.EXTRA_CANCELLED,
                false
            )

            if (done || error || cancelled) {
                val terminalJobId = receivedIntent.getStringExtra(
                    ProcessingService.EXTRA_JOB_ID
                )
                val activeJobId = ProcessingService.currentJobId

                if (activeJobId != null && activeJobId != terminalJobId) {
                    // A stale terminal result must never unlock a different
                    // running job.
                    Log.w(
                        "ProcessingJob",
                        "Ignoring terminal broadcast for job=$terminalJobId; " +
                            "active job=$activeJobId"
                    )
                    DiagLog.append(
                        "Job",
                        "UI ignored stale terminal broadcast " +
                            "job=$terminalJobId active job=$activeJobId"
                    )
                    return
                }

                Log.i(
                    "ProcessingJob",
                    "UI received terminal broadcast for job=$terminalJobId"
                )

                val finalStatus = if (cancelled) {
                    "⏹ Cancelled."
                } else {
                    text
                }

                saveCompletedRunState(finalStatus, DiagLog.get())
                clearActiveProcessingSnapshot()

                if (error && isUriAccessError(text)) {
                    pendingUri = null
                    fileCardState = CardState.PENDING
                    runOnUiThread {
                        fileCardLabel.text = getString(R.string.no_file_selected)
                        browseFileButton.text = getString(R.string.browse_video_file)
                    }
                }

                setStatus(finalStatus)
                runOnUiThread {
                    setProcessingUi(active = false)
                    logButton.visibility = View.VISIBLE
                    saveLogButton.visibility = View.VISIBLE

                    if (done && !error && !cancelled) {
                        donationView.visibility = View.VISIBLE
                    }
                }

                return
            }

            // One rendering path for every active-job update. The service sends
            // a preformatted display string so segmented and non-segmented jobs
            // cannot diverge.
            val displayText = receivedIntent.getStringExtra(
                ProcessingService.EXTRA_PROGRESS_DISPLAY_TEXT
            ) ?: text

            runOnUiThread {
                if (current >= 0 && total > 0) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.max = total
                    progressBar.progress = current
                }

                startDotAnim(displayText)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                if (!handleAboutArticleBack()) finish()
            }
        }

        // Show launch crashes even when statusView does not yet exist.
        val previousExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("SponsorCutCRASH", "UNCAUGHT", throwable)

            val message = buildString {
                append(getString(R.string.launch_crash_heading))
                append("\n\n")
                append(throwable.javaClass.name)
                append("\n\n")
                append(throwable.message ?: getString(R.string.launch_crash_no_message))
                append("\n\n")
                append(throwable.stackTraceToString().take(4000))
            }

            try {
                DiagLog.append("LAUNCH CRASH", message)
            } catch (_: Throwable) {
            }

            try {
                runOnUiThread {
                    try {
                        setContentView(
                            TextView(this).apply {
                                text = message
                                textSize = 11f
                                typeface = android.graphics.Typeface.MONOSPACE
                                setTextIsSelectable(true)
                                setPadding(32, 32, 32, 32)
                                setBackgroundColor(0xFF220000.toInt())
                                setTextColor(0xFFFFCCCC.toInt())
                            }
                        )
                    } catch (_: Throwable) {
                    }
                }
            } catch (_: Throwable) {
            }

            try {
                Thread.sleep(1000)
            } catch (_: InterruptedException) {
            }
            previousExceptionHandler?.uncaughtException(thread, throwable)
        }

        try {
            DiagLog.append("Launch", "MainActivity.onCreate entered")
            setupUi()
            DiagLog.append("Launch", "MainActivity.setupUi completed")
        } catch (e: Throwable) {
            DiagLog.append("Launch", "setupUi failed: ${e.stackTraceToString()}")
            throw e
        }
        restoreActiveProcessingSnapshotIfNeeded()

        // Request notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val requested = mutableListOf(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_MEDIA_AUDIO
            ).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    add(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                }
            }.filter {
                checkSelfPermission(it) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED
            }

            if (requested.isNotEmpty()) {
                requestPermissions(requested.toTypedArray(), 99)
            }
        }

        // Initialize output-form availability after the complete UI exists.
        // With no inspected media, both Video and Audio forms remain disabled.
        updateStreamSelectionAvailability()

        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(ProcessingService.BROADCAST_PROGRESS)
        ContextCompat.registerReceiver(
            this,
            progressReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (ProcessingService.isProcessingActive) {
            restoreActiveProcessingSnapshotIfNeeded()
            setProcessingUi(active = true)
        } else {
            // A completion, failure, or cancellation broadcast may have arrived
            // while this Activity was paused and its receiver was unregistered.
            // Reconcile the visible UI with the Service's actual state.
            clearActiveProcessingSnapshot()
            setProcessingUi(active = false)
            restoreCompletedRunStateIfNeeded()

            val savedInputUri = getSharedPreferences(prefsName, MODE_PRIVATE)
                .getString("sponsorcut_last_input_uri", null)
                ?.let { runCatching { it.toUri() }.getOrNull() }

            if (savedInputUri != null) {
                // Only restore a previous media selection if Android still has
                // usable access to it. Otherwise, clear the stale entry and show
                // the normal pending state.
                if (!canReadUri(savedInputUri)) {
                    pendingUri = null
                    fileCardState = CardState.PENDING
                    fileCardLabel.text = getString(R.string.no_file_selected)
                    browseFileButton.text = getString(R.string.browse_video_file)

                    getSharedPreferences(prefsName, MODE_PRIVATE).edit {
                        remove("sponsorcut_last_input_uri")
                        remove(keyLastFileName)
                    }

                    updateCards()
                } else if (pendingUri == null) {
                    // A share intent can recreate this Activity. Restore the media
                    // selection before inspection; inspection alone does not set
                    // pendingUri or the file card.
                    pendingUri = savedInputUri
                    fileCardState = CardState.OK

                    val savedFileName = FileResolver.getDisplayName(this, savedInputUri)
                        .ifBlank {
                            savedInputUri.lastPathSegment ?: "previous file"
                        }

                    fileCardLabel.text = getString(R.string.file_name_with_icon, savedFileName)
                    browseFileButton.text = getString(R.string.change_file)
                    inspectSelectedUri(savedInputUri)
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == 99 && pendingUri != null) {
            val mediaPermissions = buildSet {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(android.Manifest.permission.READ_MEDIA_VIDEO)
                    add(android.Manifest.permission.READ_MEDIA_AUDIO)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    add(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                }
            }
            val mediaPermissionGranted = permissions.indices.any { index ->
                permissions[index] in mediaPermissions &&
                    grantResults.getOrNull(index) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (mediaPermissionGranted) {
                pendingUri?.let(::inspectSelectedUri)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(progressReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }


    private fun showSavedToast(message: String) {
        runOnUiThread {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickFolderRequestCode && resultCode == RESULT_OK) {
            val treeUri = data?.data ?: return
            contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            getSharedPreferences(prefsName, MODE_PRIVATE).edit {
                putString(keyOutputFolderUri, treeUri.toString())
            }
            val path = treeUri.lastPathSegment ?: treeUri.toString()
            setStatus(getString(R.string.output_folder_set, path))
            pickFolderButton.text = getString(R.string.output_folder_button, path)
        }
        if (
            (requestCode == saveSegmentsTxtRequestCode ||
                    requestCode == saveSegmentsJsonRequestCode) &&
            resultCode == RESULT_OK
        ) {
            val uri = data?.data ?: return
            val format = if (requestCode == saveSegmentsJsonRequestCode) "json" else "txt"
            val content = if (format == "json") {
                segmentsJsonExport(currentSegments)
            } else {
                segmentsTxtExport(currentSegments)
            }

            try {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray())
                    showSavedToast("$format segmentation saved to home folder")
                }
                setStatus(getString(R.string.segments_saved, uri))
            } catch (e: Exception) {
                setStatus(getString(R.string.segments_save_failed, e.message))
            }

            pendingSegmentSaveFormat = null
        }

        if (requestCode == pickSegmentsRequestCode && resultCode == RESULT_OK) {
            val segmentUri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(
                    segmentUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }

            clearLocalSegmentSource()

            localSegmentFileUri = segmentUri
            localSegmentFileName = FileResolver.getDisplayName(this, segmentUri)
                .ifBlank { segmentUri.lastPathSegment ?: "segments" }
            clearCompletedRunState()
            localSegments = null
            localSegmentWarnings = emptyList()
            cachedSegments = null
            cachedTitle = null
            cachedAuthor = null
            lastFetchedId = ""

            loadSegmentsButton.text = getString(
                R.string.file_name_with_icon,
                localSegmentFileName
            )
            setStatus(getString(R.string.segment_file_selected_parsing))
            loadLocalSegments(segmentUri, pendingVideoInfo?.durationSec)
        }

        if (requestCode == browseFileRequestCode && resultCode == RESULT_OK) {
            val fileUri = data?.data ?: return

            // Returning from the file picker must always reveal the Process
            // screen, even if the user was on Database or About.
            showProcessScreen?.invoke()

            try {
                contentResolver.takePersistableUriPermission(
                    fileUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            pendingUri = fileUri
            fileCardState = CardState.OK
            clearCompletedRunState()
            val fileName = FileResolver.getDisplayName(this, fileUri)
                .ifBlank { fileUri.lastPathSegment ?: "file" }
            fileCardLabel.text = getString(R.string.file_name_with_icon, fileName)
            browseFileButton.text = getString(R.string.change_file)
            saveFileUri(fileUri, fileName)
            updateCards()
            inspectSelectedUri(fileUri)

            // Priority 1: whatever is already typed/shown in idInput (covers the URL-share→browse flow)
            val currentInput = idInput.text?.toString().orEmpty()
            val videoId = if (currentInput.length == 11 &&
                currentInput.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' }
            ) {
                currentInput
            } else {
                extractId(currentInput)
            }
            // Do NOT fall back to the cache here — a stale cached ID from a different
            // session will silently corrupt the pairing. The user must provide the ID explicitly.

            setIdInputProgrammatically(videoId)
            idInput.visibility = View.VISIBLE
            retryButton.visibility = View.VISIBLE
            browseFileButton.visibility = View.VISIBLE
            if (videoId.isBlank())
                setStatus(getString(R.string.file_selected_no_youtube_id))
            else {
                setStatus(getString(R.string.file_selected_fetching_segments, videoId))
                fetchSegmentsForId(videoId, force = true)
            }
            applyModeRecommendation()
        }
    }

    private fun refreshFrameRateDropdown() {
        frameRateRows = if (inputFrameRate == null) {
            listOf(
                SpinnerRow(
                    id = "input-unresolved",
                    value = "",
                    label = "Input (unresolved)",
                    isInput = true
                )
            ) +
                frameRateTable.rowsForInput(inputValue = null)
        } else {
            frameRateTable.rowsForInput(inputValue = inputFrameRate)
        }

        if (frameRateRows.firstOrNull()?.isInput == true &&
            outputResolutionPreview?.inputFrameRateDisplay != null
        ) {
            frameRateRows = frameRateRows.toMutableList().also { rows ->
                rows[0] = rows[0].copy(label =
                    "${outputResolutionPreview?.inputFrameRateDisplay} - input")
            }
        }

        val selectedRow = if (frameRateIsAuto) {
            frameRateRows.first()
        } else {
            frameRateTable.rowForId(
                rows = frameRateRows,
                id = selectedFrameRate?.let(frameRateTable::valueId)
            ) ?: frameRateRows.first()
        }

        if (selectedRow.isInput) {
            frameRateIsAuto = true
            selectedFrameRate = null
        } else {
            frameRateIsAuto = false
            selectedFrameRate = selectedRow.value
        }

        setSpinnerRowsKeepingSelection(
            frameRateSpinner,
            frameRateRows,
            selectedRow.id
        )
    }

    private fun <T> setSpinnerRowsKeepingSelection(
        spinner: Spinner,
        rows: List<SpinnerRow<T>>,
        selectedId: String?
    ) {
        val currentRows = spinnerRows[spinner]
        val sameRows = currentRows?.map { Triple(it.id, it.label, it.enabled) } ==
            rows.map { Triple(it.id, it.label, it.enabled) }
        val labels = rows.map { it.label }
        val selectedIndex = rows.indexOfFirst { it.id == selectedId }
            .takeIf { it >= 0 } ?: 0

        expectedSpinnerSelectionIds[spinner] = rows.getOrNull(selectedIndex)?.id.orEmpty()
        spinnerRows[spinner] = rows
        if (!sameRows) {
            suppressOutputCallbacks = true
            try {
                spinner.adapter = object : ArrayAdapter<String>(
                    this,
                    android.R.layout.simple_spinner_dropdown_item,
                    labels
                ) {
                    override fun isEnabled(position: Int): Boolean =
                        rows.getOrNull(position)?.enabled == true

                    override fun getDropDownView(
                        position: Int,
                        convertView: View?,
                        parent: ViewGroup
                    ): View {
                        return super.getDropDownView(position, convertView, parent).also {
                            it.alpha = if (isEnabled(position)) 1f else 0.45f
                        }
                    }
                }
            } finally {
                suppressOutputCallbacks = false
            }
        }

        if (spinner.selectedItemPosition != selectedIndex) {
            spinner.setSelection(selectedIndex, false)
        }
    }

    private fun setupUi() {
        val p = (16 * resources.displayMetrics.density).toInt()

        statusView = TextView(this).apply {
            text = getString(R.string.share_downloaded_video)
            textSize = 15f
            setPadding(p, p, p, p)
            setTextIsSelectable(true)
        }

        idInput = EditText(this).apply {
            hint = getString(R.string.youtube_url_or_id_hint)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int
                ) {
                }

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (suppressIdTextWatcher) return

                    val raw = s?.toString().orEmpty()
                    val source = megaCutClient.parseMediaSource(raw)

                    segmentFetchHandler.removeCallbacksAndMessages(null)

                    if (source == null) {
                        pendingSegmentFetchId = null
                        return
                    }

                    clearLocalSegmentSource()
                    updateCards()
                    statusView.text = getString(R.string.media_source_entered_source_discarded)

                    val fetchKey = sourceIdentifierKey(source)
                    pendingSegmentFetchId = fetchKey

                    segmentFetchHandler.postDelayed({
                        val currentSource = megaCutClient.parseMediaSource(
                            idInput.text?.toString().orEmpty()
                        )

                        if (currentSource != null &&
                            sourceIdentifierKey(currentSource) == pendingSegmentFetchId
                        ) {
                            fetchSegmentsForMediaSource(
                                source = currentSource,
                                force = true,
                                replaceLocalSourceOnSuccess = true
                            )
                        }
                    }, 450)
                }
            })
        }

        retryButton = Button(this).apply {
            text = getString(R.string.process_with_id)
            isEnabled = false
            alpha = 0.5f
            setBackgroundColor(0xFF2E7D32.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener {
                // Never mutate segments or start work while a job owns the slot.
                if (rejectIfBusy(source = "process button")) return@setOnClickListener

                // Commit any in-progress timestamp/category edit before
                // validating segments or deciding whether processing can start.
                currentFocus?.clearFocus()

                val uri = pendingUri
                if (uri == null) {
                    setStatus(getString(R.string.no_shared_video_pending))
                    return@setOnClickListener
                }

                // A local media file can be processed without YouTube metadata.
                // A YouTube ID is required only when SponsorBlock segmentation
                // is enabled and no self-contained local/manual segments exist.
                val segmentationEnabled = processWithoutSegmentsCheckBox.isChecked

                if (!segmentationEnabled) {
                    startProcessing(uri, "")
                    return@setOnClickListener
                }

                // An open-ended manual segment means "through end of media".
                // If media duration is known, resolve it now instead of blocking
                // processing with "Load a media file...".
                val mediaDuration = pendingVideoInfo?.durationSec
                if (mediaDuration != null && currentSegments.any { it.endIsOpen }) {
                    val resolved = currentSegments.map { segment ->
                        if (segment.endIsOpen) {
                            segment.copy(end = mediaDuration, endIsOpen = false)
                        } else {
                            segment
                        }
                    }

                    currentSegments = resolved
                    hasManualSegmentEdits = true
                    renderSegmentList(resolved, preserveSelection = true)
                    updateCards()
                }

                // Local TXT/JSON segments and manually created segments are
                // self-contained: neither requires nor validates a YouTube ID.
                val hasManualSegments = hasManualSegmentEdits && currentSegments.isNotEmpty()

                if (localSegments != null || hasManualSegments) {
                    if (currentSegments.any { !isSegmentRowValid(it) }) {
                        setStatus(getString(R.string.invalid_segment_timestamps))
                        return@setOnClickListener
                    }

                    if (currentSegments.any { it.endIsOpen }) {
                        setStatus(
                            getString(R.string.resolve_open_ended_segment)
                        )
                        return@setOnClickListener
                    }

                    startProcessing(uri, "")
                    return@setOnClickListener
                }

                val raw = idInput.text?.toString().orEmpty()
                val videoId =
                    if (raw.length == 11 && raw.all { it.isLetterOrDigit() || it == '_' || it == '-' }) raw
                    else extractId(raw)
                if (videoId.isBlank()) {
                    setStatus(getString(R.string.invalid_youtube_url_or_id))
                    return@setOnClickListener
                }
                startProcessing(uri, videoId)
            }
        }

        val savedFolder =
            getSharedPreferences(prefsName, MODE_PRIVATE).getString(keyOutputFolderUri, null)
        val folderLabel = if (savedFolder != null)
            getString(
                R.string.output_folder_button,
                savedFolder.toUri().lastPathSegment ?: savedFolder
            )
        else
            getString(R.string.pick_output_folder_optional)
        pickFolderButton = Button(this).apply {
            text = folderLabel
            setOnClickListener {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                startActivityForResult(i, pickFolderRequestCode)
            }
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            isIndeterminate = false
        }

        cancelButton = Button(this).apply {
            text = getString(R.string.cancel_job)
            visibility = View.GONE
            setBackgroundColor(0xFFCC3333.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener {
                if (!ProcessingService.isProcessingActive) {
                    clearActiveProcessingSnapshot()
                    setProcessingUi(active = false)
                    return@setOnClickListener
                }

                isEnabled = false
                alpha = 0.5f
                text = getString(R.string.cancelling)
                val cancelIntent = Intent(this@MainActivity, ProcessingService::class.java).apply {
                    action = ProcessingService.ACTION_CANCEL
                    putExtra(ProcessingService.EXTRA_JOB_ID, ProcessingService.currentJobId)
                }
                startService(cancelIntent)
            }
        }

        browseFileButton = Button(this).apply {
            text = getString(R.string.browse_video_file)
            setOnClickListener {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        arrayOf("video/*", "audio/*", "application/octet-stream")
                    )
                }
                startActivityForResult(i, browseFileRequestCode)
            }
        }

        // "Open player" button — just reminds user to copy URL; no longer launches player
        // because launching PipePipe/NewPipe via getLaunchIntentForPackage plays the video
        // rather than showing the URL to copy.
        openPlayerButton = Button(this).apply {
            text = getString(R.string.how_to_get_youtube_id)
            setOnClickListener {
                toast(getString(R.string.how_to_get_youtube_id_instructions))
            }
        }

        loadSegmentsButton = Button(this).apply {
            text = getString(R.string.load_txt_json_segments)
            setOnClickListener {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        arrayOf("text/plain", "application/json", "application/octet-stream")
                    )
                }
                startActivityForResult(i, pickSegmentsRequestCode)
            }
        }

        val scrollContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(statusView, lp)

            clearSummaryButton = Button(context).apply {
                text = getString(R.string.clear_summary)
                isEnabled = false
                alpha = 0.5f
                visibility = View.GONE
                setOnClickListener {
                    clearCompletedRunState()
                    statusView.text = ""
                    isEnabled = false
                    alpha = 0.5f
                    visibility = View.GONE
                }
            }
            addView(clearSummaryButton, lp)

            addView(progressBar, lp)
            addView(cancelButton, lp)

            // ── Provided segment categories ────────────────────────────────
            segmentCategoryContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(p * 2, p / 4, p, p / 4)
            }
            addView(segmentCategoryContainer, lp)

            // ── MuxCut variant selector ───────────────────────────────
            megaCutVariantSpinner = Spinner(context).apply {
                visibility = View.GONE

                onItemSelectedListener =
                    object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(
                            parent: AdapterView<*>,
                            view: View?,
                            position: Int,
                            id: Long
                        ) {
                            if (suppressMegaCutVariantSelection) return

                            val variant = megaCutVariants
                                .getOrNull(position)
                                ?: return

                            if (variant.id == selectedMegaCutVariantId) return

                            loadMegaCutVariant(variant)
                        }

                        override fun onNothingSelected(
                            parent: AdapterView<*>?
                        ) {
                            // Retain the currently displayed variant.
                        }
                    }
            }
            addView(megaCutVariantSpinner, lp)

            // ── Selected segment total ────────────────────────────────
            selectedSegmentsTotalView = TextView(context).apply {
                text = getString(
                    R.string.selected_segments_total,
                    "00:00:00.00"
                )
                textSize = 13f
                setPadding(0, p / 2, 0, p / 4)
                visibility = View.GONE
            }
            addView(selectedSegmentsTotalView, lp)

            // ── Individual segment rundown ─────────────────────────────
            segmentListContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(p * 2, p / 4, p, p / 4)
            }
            addView(segmentListContainer, lp)

            val segmentToolbar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                visibility = View.GONE
            }

            fun toolbarButton(label: String, onClick: () -> Unit): Button {
                return Button(context).apply {
                    text = label
                    gravity = android.view.Gravity.CENTER
                    isSingleLine = true
                    setPadding(0, 0, 0, 0)
                    setOnClickListener { onClick() }
                }
            }

            addSegmentButton = toolbarButton("+ Add segment") {
                addManualSegment()
            }
            saveSegmentsTxtButton = toolbarButton("Save TXT") {
                beginSaveSegments("txt")
            }
            saveSegmentsJsonButton = toolbarButton("Save JSON") {
                beginSaveSegments("json")
            }
            segmentToolbar.addView(
                addSegmentButton, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            segmentToolbar.addView(
                saveSegmentsTxtButton, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            segmentToolbar.addView(
                saveSegmentsJsonButton, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            addView(segmentToolbar, lp)
            segmentListContainer.tag = segmentToolbar

            renderDetectedCategories()

            // ── Card 1: YouTube ID ────────────────────────────────────────────
            idCardView = makeCard(p, cardColor(CardState.PENDING)).also { card ->
                processWithoutSegmentsCheckBox = CheckBox(context).apply {
                    text = getString(R.string.use_segmentation)
                    isChecked = getSharedPreferences(prefsName, MODE_PRIVATE)
                        .getBoolean(keyUseSegmentation, true)
                    setOnCheckedChangeListener { _, checked ->
                        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
                            putBoolean(keyUseSegmentation, checked)
                        }
                        updateCards()
                        updateSelectedSegmentTotal()
                    }
                }
                idCardIcon = TextView(context).apply {
                    text = "⏳"
                    textSize = 20f
                    setPadding(0, 0, p / 2, 0)
                }
                idCardNote = TextView(context).apply {
                    text = ""
                    textSize = 12f
                    visibility = View.GONE
                }
                val idTopRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(
                        processWithoutSegmentsCheckBox, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                    addView(
                        idCardIcon, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
                val col = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(
                        idTopRow, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                    addView(
                        idInput, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                    addView(
                        openPlayerButton, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                    addView(
                        loadSegmentsButton, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                    addView(
                        idCardNote, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
                card.addView(
                    col, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            addView(idCardView, lp)

            // ── Card 2: Video file ────────────────────────────────────────────
            fileCardView = makeCard(p, cardColor(CardState.PENDING)).also { card ->
                fileCardIcon = TextView(context).apply {
                    text = "⏳"
                    textSize = 20f
                    setPadding(0, 0, p / 2, 0)
                }
                fileCardLabel = TextView(context).apply {
                    text = getString(R.string.no_file_selected)
                    textSize = 14f
                }
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(
                        fileCardIcon, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                    addView(
                        fileCardLabel, LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                        )
                    )
                }
                card.addView(
                    row, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
                card.addView(
                    browseFileButton, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            addView(fileCardView, lp)

            addView(retryButton, lp)
            addView(pickFolderButton, lp)

            // Cut mode selector
            val modeLabel = TextView(context).apply {
                text = getString(R.string.cut_mode)
                setPadding(p, p / 2, p, 0)
            }
            addView(modeLabel, lp)

            val radioGroup = RadioGroup(context).apply {
                orientation = RadioGroup.VERTICAL
                setPadding(p, 0, p, 0)
            }
            val modePrefs = getSharedPreferences(prefsName, MODE_PRIVATE)
            val savedFrameAccurate = modePrefs.getBoolean(keyFrameAccurate, false)
            val savedHwAccurate = modePrefs.getBoolean(keyHwAccurate, false)
            radioFast = RadioButton(context).apply {
                id = View.generateViewId()
                text = getString(R.string.fast_mode_description)
                isChecked = !savedFrameAccurate && !savedHwAccurate
            }
            radioHwAccurate = RadioButton(context).apply {
                id = View.generateViewId()
                text = getString(R.string.hw_accurate_mode_description)
                isChecked = savedHwAccurate
            }
            radioSwAccurate = RadioButton(context).apply {
                id = View.generateViewId()
                text = getString(R.string.sw_accurate_mode_description)
                isChecked = savedFrameAccurate
            }
            radioGroup.addView(radioFast)
            radioGroup.addView(radioHwAccurate)
            radioGroup.addView(radioSwAccurate)

            val initialId = when {
                savedHwAccurate -> radioHwAccurate.id
                savedFrameAccurate -> radioSwAccurate.id
                else -> radioFast.id
            }
            radioGroup.check(initialId)
            radioGroup.setOnCheckedChangeListener { _, _ ->
                getSharedPreferences(prefsName, MODE_PRIVATE).edit {
                    putBoolean(keyFrameAccurate, radioSwAccurate.isChecked)
                    putBoolean(keyHwAccurate, radioHwAccurate.isChecked)
                }
            }
            addView(radioGroup, lp)

            modeHintView = TextView(context).apply {
                visibility = View.GONE
                textSize = 13f
                setPadding(p, p / 2, p, p / 2)
            }
            addView(modeHintView, lp)

            // ── Processing options ─────────────────────────────────────────
            val streamLabel = TextView(context).apply {
                text = getString(R.string.output_streams)
                setPadding(p, p, p, 0)
                textSize = 14f
            }
            streamOptionsLabel = streamLabel
            addView(streamLabel, lp)

            streamGroup = RadioGroup(context).apply {
                orientation = RadioGroup.VERTICAL
                setPadding(p * 2, 0, p, p / 2)
            }

            radioKeepBoth = RadioButton(context).apply {
                id = View.generateViewId()
                text = getString(R.string.keep_audio_and_video)
                isChecked = true
            }
            radioAudioOnly = RadioButton(context).apply {
                id = View.generateViewId()
                text = getString(R.string.audio_only)
            }
            radioVideoOnly = RadioButton(context).apply {
                id = View.generateViewId()
                text = getString(R.string.video_only)
            }

            streamGroup.addView(radioKeepBoth)
            streamGroup.addView(radioAudioOnly)
            streamGroup.addView(radioVideoOnly)
            streamGroup.check(radioKeepBoth.id)
            addView(streamGroup, lp)

            outputConsequenceView = TextView(context).apply {
                textSize = 12f
                setTextColor(0xFFCCCCCC.toInt())
                setPadding(p, p / 2, p, p)
            }
            addView(outputConsequenceView, lp)

            streamGroup.setOnCheckedChangeListener { _, _ ->
                if (suppressStreamCallbacks) return@setOnCheckedChangeListener

                manualStreamSelection = when {
                    radioAudioOnly.isChecked -> StreamSelection.AUDIO_ONLY
                    radioVideoOnly.isChecked -> StreamSelection.VIDEO_ONLY
                    else -> StreamSelection.BOTH
                }

                updateStreamSelectionAvailability()
                refreshOutputOptionsCallback?.invoke("stream selection")
            }

            // ── Output format controls ─────────────────────────────────────
            fun makeRow(label: String, control: View, annotation: TextView? = null): LinearLayout {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(0, p / 3, 0, p / 3)
                }

                val title = TextView(context).apply {
                    text = label
                    textSize = 13f
                    setPadding(0, 0, p / 2, 0)
                }
                row.addView(
                    title, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                row.addView(
                    control, LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    )
                )

                annotation?.let {
                    it.textSize = 11f
                    it.alpha = 0.65f
                    it.setPadding(p / 2, 0, 0, 0)
                    row.addView(
                        it, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }

                return row
            }

            videoSectionSpinner = Spinner(context)
            audioSectionSpinner = Spinner(context)
            containerSpinner = Spinner(context)
            videoCodecSpinner = Spinner(context)
            audioCodecSpinner = Spinner(context)
            audioContainerSpinner = Spinner(context)
            qualityModeSpinner = Spinner(context)
            bitratePresetSpinner = Spinner(context)
            presetSpinner = Spinner(context)
            frameRateSpinner = Spinner(context)
            resolutionSpinner = Spinner(context)
            audioSampleRateSpinner = Spinner(context)
            audioBitrateInput = EditText(context).apply {
                hint = getString(R.string.audio_bitrate_hint)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(
                        s: CharSequence?,
                        start: Int,
                        count: Int,
                        after: Int
                    ) = Unit

                    override fun onTextChanged(
                        s: CharSequence?,
                        start: Int,
                        before: Int,
                        count: Int
                    ) = Unit

                    override fun afterTextChanged(s: Editable?) {
                        if (!updatingAudioBitrateInput) {
                            audioBitrateIsAuto = false
                            selectedAudioBitratePreset = "custom"
                            markAudioCustom()
                            refreshOutputOptionsCallback?.invoke("audio bitrate text edit")
                        }
                    }
                })
            }

            audioBitratePresetSpinner = Spinner(context).apply {
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != audioBitratePresetSpinner.selectedItemPosition
                        ) return
                        val row = audioBitratePresetRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[audioBitratePresetSpinner] == row.id) return
                        expectedSpinnerSelectionIds[audioBitratePresetSpinner] = row.id
                        selectedAudioBitratePreset = row.id

                        when {
                            row.id == "custom" -> {
                                if (audioBitrateIsAuto) setAudioBitrateInput("")
                                audioBitrateIsAuto = false
                                markAudioCustom()
                            }

                            row.isAuto -> {
                                audioBitrateIsAuto = true
                                markAudioCustom()
                                val displayValue = outputResolutionPreview
                                    ?.audioBitrateBps
                                    ?.let(::formatBitrateKbps)
                                    .orEmpty()
                                setAudioBitrateInput(displayValue)
                            }
                            else -> {
                                val bps = row.value ?: return
                                audioBitrateIsAuto = false
                                markAudioCustom()
                                setAudioBitrateInput(formatBitrateKbps(bps))
                            }
                        }
                        refreshOutputOptionsCallback?.invoke("audio bitrate preset selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }
            }

            crfSpinner = Spinner(context)
            cqSpinner = Spinner(context)
            bitrateInput = EditText(context).apply {
                hint = getString(R.string.video_bitrate_hint)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(
                        s: CharSequence?, start: Int, count: Int, after: Int
                    ) = Unit

                    override fun onTextChanged(
                        s: CharSequence?, start: Int, before: Int, count: Int
                    ) = Unit

                    override fun afterTextChanged(s: Editable?) {
                        if (!updatingVideoBitrateInput) {
                            videoBitrateIsAuto = false
                            selectedVideoBitratePreset = "custom"
                            markVideoCustom()
                            refreshOutputOptionsCallback?.invoke("video bitrate text edit")
                        }
                    }
                })
            }
            videoInputInfoView = TextView(context)
            audioInputInfoView = TextView(context)

            addView(makeRow(getString(R.string.video_label), videoSectionSpinner), lp)
            addView(videoInputInfoView, lp)
            addView(makeRow(getString(R.string.video_codec_label), videoCodecSpinner), lp)
            addView(makeRow(getString(R.string.container_label), containerSpinner), lp)
            addView(
                makeRow(
                    getString(R.string.quality_label),
                    qualityModeSpinner,
                    TextView(context)
                ), lp
            )

            val qualityValueRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(p * 2, 0, 0, 0)
            }
            qualityValueRow.addView(
                crfSpinner, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            qualityValueRow.addView(
                cqSpinner, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            qualityValueRow.addView(
                bitrateInput, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            )
            qualityValueRow.addView(
                bitratePresetSpinner, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(qualityValueRow, lp)

            addView(makeRow(getString(R.string.preset_label), presetSpinner), lp)
            addView(
                makeRow(
                    getString(R.string.frame_rate_label),
                    frameRateSpinner,
                    TextView(context)
                ), lp
            )
            addView(makeRow(getString(R.string.resolution_label), resolutionSpinner), lp)

            addView(makeRow(getString(R.string.audio_label), audioSectionSpinner), lp)
            addView(audioInputInfoView, lp)
            addView(makeRow(getString(R.string.audio_codec_label), audioCodecSpinner), lp)
            addView(makeRow(getString(R.string.audio_container_label), audioContainerSpinner), lp)
            addView(makeRow(getString(R.string.sample_rate_label), audioSampleRateSpinner), lp)
            val audioBitrateValueRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(p * 2, 0, 0, 0)
            }

            audioBitrateValueRow.addView(
                audioBitrateInput, LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )
            audioBitrateValueRow.addView(
                audioBitratePresetSpinner, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            addView(makeRow(getString(R.string.audio_bitrate_label), audioBitrateValueRow), lp)

            var refreshInProgress = false
            var refreshTrigger = "initial"
            var refreshStageName = "initial"

            fun refreshOutputOptions() {
                if (suppressOutputCallbacks) return

                refreshStageName = "mode-and-encoder-catalog"
                val mode = when {
                    radioHwAccurate.isChecked -> ExecutionMode.HW_ACCURATE
                    radioSwAccurate.isChecked -> ExecutionMode.SW_ACCURATE
                    else -> ExecutionMode.FAST
                }
                val videoCatalog = EncoderCatalog.videoOptions(encoderCatalog, mode)
                    .filter { it.available }
                val audioCatalog = EncoderCatalog.audioOptions(encoderCatalog)
                    .filter { it.available }

                videoSectionRows = listOf(
                    SpinnerRow(id = "auto", label = "Auto", value = false, isAuto = true),
                    SpinnerRow(id = "custom", label = "Custom", value = true)
                )
                audioSectionRows = listOf(
                    SpinnerRow(id = "auto", label = "Auto", value = false, isAuto = true),
                    SpinnerRow(id = "custom", label = "Custom", value = true)
                )
                setSpinnerRowsKeepingSelection(
                    videoSectionSpinner,
                    videoSectionRows,
                    if (videoSectionCustom) "custom" else "auto"
                )
                setSpinnerRowsKeepingSelection(
                    audioSectionSpinner,
                    audioSectionRows,
                    if (audioSectionCustom) "custom" else "auto"
                )

                refreshStageName = "policy-preview"
                val previewInfo = pendingVideoInfo
                val requestedOutputPreferences = currentOutputPreferences()
                val streamSelection = when {
                    radioAudioOnly.isChecked -> StreamSelection.AUDIO_ONLY
                    radioVideoOnly.isChecked -> StreamSelection.VIDEO_ONLY
                    else -> StreamSelection.BOTH
                }
                val preview = previewInfo?.let { info ->
                    TranscodePolicy.resolveForUi(
                        info = info,
                        frameAccurate = mode == ExecutionMode.SW_ACCURATE,
                        hwAccurate = mode == ExecutionMode.HW_ACCURATE,
                        streamSelection = streamSelection,
                        preferences = requestedOutputPreferences,
                        catalog = encoderCatalog
                    )
                }
                val defaultContainerPreview = previewInfo?.let { info ->
                    TranscodePolicy.resolveForUi(
                        info = info,
                        frameAccurate = mode == ExecutionMode.SW_ACCURATE,
                        hwAccurate = mode == ExecutionMode.HW_ACCURATE,
                        streamSelection = streamSelection,
                        preferences = requestedOutputPreferences.copy(
                            container = null
                        ),
                        catalog = encoderCatalog
                    )
                }
                policyPreviewVideoEncoder = preview?.videoEncoder
                policyPreviewAudioEncoder = preview?.audioEncoder
                outputResolutionPreview = preview?.outputResolution
                val unsupportedDisplayMessage = preview?.unsupportedMessage
                unsupportedDisplayMessage?.let { message ->
                    DiagLog.append(
                        "OutputRefresh",
                        "trigger=$refreshTrigger stage=policy-preview expected policy failure: " +
                            "$message\n${preview.failureStackTrace.orEmpty()}"
                    )
                    setStatus(message)
                }
                val outputResolution = preview?.outputResolution

                refreshStageName = "codec-and-container-controls"
                val inputVideoFamily =
                    EncoderCatalog.familyForInputCodec(previewInfo?.videoCodec)
                val inputAudioFamily =
                    EncoderCatalog.familyForInputCodec(previewInfo?.audioCodec)
                val inputContainerFormats = previewInfo?.containerFormat
                    ?.split(',')
                    ?.map { it.trim().lowercase() }
                    .orEmpty()
                val resolvedVideoLabel = when {
                    unsupportedDisplayMessage != null -> unsupportedDisplayMessage
                    preview == null -> getString(R.string.auto_unresolved)
                    preview.canCopyVideo -> getString(R.string.copy_input_video)
                    else -> {
                        val encoder = EncoderCatalog.find(encoderCatalog, preview.videoEncoder)
                        val suffix = if (encoder?.codecFamily == inputVideoFamily) {
                            getString(R.string.input_choice_suffix)
                        } else {
                            getString(R.string.fallback_choice_suffix)
                        }
                        "${encoder?.label ?: preview.videoEncoder} - $suffix"
                    }
                }
                val effectiveVideoFamily = preview?.videoEncoder
                    ?.let { EncoderCatalog.find(encoderCatalog, it)?.codecFamily }
                    ?: inputVideoFamily
                val videoFallbackActive = preview?.videoEncoder?.let { encoder ->
                    EncoderCatalog.find(encoderCatalog, encoder)?.codecFamily !=
                        inputVideoFamily
                } ?: false

                val resolvedVideoEncoder = preview
                    ?.takeUnless { it.canCopyVideo }
                    ?.videoEncoder
                    ?: if (mode == ExecutionMode.FAST || preview?.canCopyVideo == true) {
                        null
                    } else videoCatalog
                        .firstOrNull { it.codecFamily == inputVideoFamily }
                        ?.name
                val uniqueVideoCatalog = videoCatalog.distinctBy { it.name }
                val videoOptionIndexes =
                    uniqueVideoCatalog.withIndex().associate { it.value.name to it.index }
                val selectedVideoOption = selectedVideoEncoder?.let { name ->
                    encoderCatalog.firstOrNull { it.name == name }
                        ?: EncoderOption(
                            name = name,
                            label = name,
                            codecFamily = "Unknown",
                            mediaType = "video",
                            hardware = false,
                            available = false
                        )
                }
                val customVideoOptions = when {
                    mode == ExecutionMode.FAST -> emptyList()
                    videoSectionCustom -> uniqueVideoCatalog +
                        listOfNotNull(selectedVideoOption).filterNot { option ->
                            uniqueVideoCatalog.any { it.name == option.name }
                        }
                    else -> uniqueVideoCatalog
                }.distinctBy { it.name }
                uiVideoChoices = if (mode == ExecutionMode.FAST ||
                    (!videoSectionCustom && preview?.canCopyVideo == true)
                ) {
                    listOf(
                        SpinnerRow(
                            id = "copy-input",
                            label = getString(R.string.copy_input_video),
                            value = null,
                            isAuto = true,
                            isInput = true
                        )
                    )
                } else if (preview != null || selectedVideoOption != null) {
                    customVideoOptions.map { encoder ->
                        val availableInMode = mode != ExecutionMode.FAST &&
                            videoCatalog.any { it.name == encoder.name && it.available }
                        val resolved = !videoSectionCustom &&
                            encoder.name == resolvedVideoEncoder
                        val label = when {
                            !availableInMode -> "${encoder.label} — unavailable in this mode"
                            resolved -> resolvedVideoLabel
                            else -> encoder.label
                        }
                        SpinnerRow(
                            id = encoder.name,
                            label = label,
                            value = encoder,
                            enabled = availableInMode,
                            originalIndex = videoOptionIndexes[encoder.name]
                        )
                    }.let { rows ->
                        if (videoSectionCustom) rows
                        else rows.sortedBy { it.id != resolvedVideoEncoder }
                    }
                } else {
                    listOf(
                        SpinnerRow(
                            id = "unresolved",
                            label = getString(R.string.auto_unresolved),
                            value = null,
                            enabled = false,
                            isAuto = true
                        )
                    )
                }
                val preferredVideoId = if (mode == ExecutionMode.FAST) {
                    "copy-input"
                } else if (videoSectionCustom) {
                    selectedVideoEncoder
                } else {
                    resolvedVideoEncoder
                }

                setSpinnerRowsKeepingSelection(
                    videoCodecSpinner,
                    uiVideoChoices,
                    preferredVideoId
                )

                val resolvedAudioLabel = when {
                    unsupportedDisplayMessage != null -> unsupportedDisplayMessage
                    preview == null -> getString(R.string.auto_unresolved)
                    preview.canCopyAudio -> getString(R.string.copy_compatible_audio)
                    else -> {
                        val encoder = EncoderCatalog.find(encoderCatalog, preview.audioEncoder)
                        val suffix = if (encoder?.codecFamily == inputAudioFamily) {
                            getString(R.string.input_choice_suffix)
                        } else {
                            getString(R.string.fallback_choice_suffix)
                        }
                        "${encoder?.label ?: preview.audioEncoder} - $suffix"
                    }
                }
                val resolvedAudioEncoder = preview
                    ?.takeUnless { it.canCopyAudio }
                    ?.audioEncoder
                    ?: if (mode == ExecutionMode.FAST || preview?.canCopyAudio == true) {
                        null
                    } else audioCatalog.firstOrNull { it.codecFamily == inputAudioFamily }?.name
                val uniqueAudioCatalog = audioCatalog.distinctBy { it.name }
                val audioOptionIndexes =
                    uniqueAudioCatalog.withIndex().associate { it.value.name to it.index }
                val selectedAudioOption = selectedAudioEncoder?.let { name ->
                    encoderCatalog.firstOrNull { it.name == name }
                        ?: EncoderOption(
                            name = name,
                            label = name,
                            codecFamily = "Unknown",
                            mediaType = "audio",
                            hardware = false,
                            available = false
                        )
                }
                val customAudioOptions = when {
                    mode == ExecutionMode.FAST -> emptyList()
                    audioSectionCustom -> uniqueAudioCatalog +
                        listOfNotNull(selectedAudioOption).filterNot { option ->
                            uniqueAudioCatalog.any { it.name == option.name }
                        }
                    else -> uniqueAudioCatalog
                }.distinctBy { it.name }
                uiAudioChoices = if (mode == ExecutionMode.FAST ||
                    (!audioSectionCustom && preview?.canCopyAudio == true)
                ) {
                    listOf(
                        SpinnerRow(
                            id = "copy-input",
                            label = getString(R.string.copy_compatible_audio),
                            value = null,
                            isAuto = true,
                            isInput = true
                        )
                    )
                } else if (preview != null || selectedAudioOption != null) {
                    customAudioOptions.map { encoder ->
                        val availableInMode = mode != ExecutionMode.FAST &&
                            audioCatalog.any { it.name == encoder.name && it.available }
                        val resolved = !audioSectionCustom &&
                            encoder.name == resolvedAudioEncoder
                        val label = when {
                            !availableInMode -> "${encoder.label} — unavailable in this mode"
                            resolved -> resolvedAudioLabel
                            else -> encoder.label
                        }
                        SpinnerRow(
                            id = encoder.name,
                            label = label,
                            value = encoder,
                            enabled = availableInMode,
                            originalIndex = audioOptionIndexes[encoder.name]
                        )
                    }.let { rows ->
                        if (audioSectionCustom) rows
                        else rows.sortedBy { it.id != resolvedAudioEncoder }
                    }
                } else {
                    listOf(
                        SpinnerRow(
                            id = "unresolved",
                            label = getString(R.string.auto_unresolved),
                            value = null,
                            enabled = false,
                            isAuto = true
                        )
                    )
                }
                val preferredAudioId = if (audioSectionCustom) {
                    selectedAudioEncoder
                } else {
                    if (mode == ExecutionMode.FAST) "copy-input" else resolvedAudioEncoder
                }
                setSpinnerRowsKeepingSelection(
                    audioCodecSpinner,
                    uiAudioChoices,
                    preferredAudioId
                )

                val effectiveAudioFamily = preview?.audioEncoder
                    ?.let { EncoderCatalog.find(encoderCatalog, it)?.codecFamily }
                    ?: inputAudioFamily

                val inputAudioCodecForContainer =
                    pendingVideoInfo?.audioCodec?.lowercase().orEmpty()

                val resolvedAudioContainerLabel = when {
                    unsupportedDisplayMessage != null ->
                        unsupportedDisplayMessage
                    effectiveAudioFamily == null ->
                        getString(R.string.auto_unresolved)
                    effectiveAudioFamily == "AAC" -> {
                        if (!videoFallbackActive &&
                            inputAudioCodecForContainer.contains("aac")
                        ) {
                            "M4A - input"
                        } else {
                            "M4A - fallback"
                        }
                    }

                    effectiveAudioFamily == "MP3" -> {
                        if (!videoFallbackActive &&
                            inputAudioCodecForContainer.contains("mp3")
                        ) {
                            "MP3 - input"
                        } else {
                            "MP3 - fallback"
                        }
                    }

                    effectiveAudioFamily == "Opus" -> {
                        if (!videoFallbackActive &&
                            inputAudioCodecForContainer.contains("opus")
                        ) {
                            "OPUS - input"
                        } else {
                            "OPUS - fallback"
                        }
                    }

                    effectiveAudioFamily == "Vorbis" -> {
                        if (!videoFallbackActive &&
                            inputAudioCodecForContainer.contains("vorbis")
                        ) {
                            "OGG - input"
                        } else {
                            "OGG - fallback"
                        }
                    }

                    else -> "M4A - fallback"
                }

                val audioContainerOptions = when (effectiveAudioFamily) {
                    "AAC" -> listOf("M4A", "ADTS")
                    "MP3" -> listOf("MP3")
                    "Opus" -> listOf("OPUS", "OGG")
                    "Vorbis" -> listOf("OGG")
                    "FLAC" -> listOf("FLAC")
                    else -> listOf("M4A", "MKV")
                }

                val resolvedAudioContainer = when (effectiveAudioFamily) {
                    "AAC" -> "m4a"
                    "MP3" -> "mp3"
                    "Opus" -> "opus"
                    "Vorbis" -> "ogg"
                    "FLAC" -> "flac"
                    else -> "m4a"
                }
                val uniqueAudioContainers = audioContainerOptions.distinctBy {
                    it.lowercase()
                }
                audioContainerRows = uniqueAudioContainers.mapIndexed { index, container ->
                    val normalized = container.lowercase()
                    SpinnerRow(
                        id = "container:$normalized",
                        label = if (normalized == resolvedAudioContainer) {
                            resolvedAudioContainerLabel
                        } else {
                            container
                        },
                        value = normalized,
                        originalIndex = index
                    )
                }.let { rows ->
                    if (selectedAudioContainer != null) rows
                    else rows.sortedBy {
                        !it.value.equals(resolvedAudioContainer, ignoreCase = true)
                    }
                }
                val selectedAudioContainerValue = selectedAudioContainer
                if (selectedAudioContainerValue != null &&
                    audioContainerRows.none {
                        it.value.equals(selectedAudioContainerValue, ignoreCase = true)
                    }
                ) {
                    audioContainerRows = audioContainerRows + SpinnerRow(
                        id = "container:${selectedAudioContainerValue.lowercase()}",
                        label = "${selectedAudioContainerValue.uppercase()} — unavailable",
                        value = selectedAudioContainerValue,
                        enabled = false
                    )
                }
                setSpinnerRowsKeepingSelection(
                    audioContainerSpinner,
                    audioContainerRows,
                    selectedAudioContainer?.let {
                        "container:${it.lowercase()}"
                    } ?: "container:$resolvedAudioContainer"
                )

                val effectiveVideoEncoder = preview?.videoEncoder

                val selectedVideo = effectiveVideoEncoder?.let { name ->
                    videoCatalog.firstOrNull { it.name == name }
                }

                val isSoftwareX264X265 = selectedVideo?.name in setOf(
                    "libx264",
                    "libx265"
                )
                val isMediaCodec = selectedVideo?.name in setOf(
                    "h264_mediacodec",
                    "hevc_mediacodec"
                )
                // MediaCodec CQ is intentionally unavailable in the current
                // FFmpegKit path. Earlier testing found the CQ flags
                // non-operational with FFmpegKit. Keep the capability probe
                // available for a future FFmpegKitNext investigation, but do
                // not expose CQ in the active UI until that path is
                // implemented and validated.
                val supportsQuality = isSoftwareX264X265

                val qualityLabel = "CRF"

                qualityModeRows = buildList {
                    if (supportsQuality) {
                        add(
                            SpinnerRow(
                                id = "quality",
                                label = qualityLabel,
                                value = true
                            )
                        )
                    } else if (qualityUsesCrf) {
                        add(
                            SpinnerRow(
                                id = "quality-unavailable",
                                label = "$qualityLabel — unavailable",
                                value = true,
                                enabled = false
                            )
                        )
                    }
                    add(
                        SpinnerRow(
                            id = "bitrate",
                            label = "Bitrate",
                            value = false
                        )
                    )
                }
                setSpinnerRowsKeepingSelection(
                    qualityModeSpinner,
                    qualityModeRows,
                    if (qualityUsesCrf) {
                        qualityModeRows.firstOrNull { it.value }?.id ?: "quality-unavailable"
                    } else {
                        "bitrate"
                    }
                )

                crfSpinner.visibility = if (
                    supportsQuality && qualityUsesCrf && isSoftwareX264X265
                ) View.VISIBLE else View.GONE

                // MediaCodec CQ is intentionally unavailable in the current
                // FFmpegKit path. It previously produced errors when the CQ
                // flags were supplied, and FFmpegKit complained when they were
                // omitted. Do not expose CQ until FFmpegKitNext CQ support is
                // implemented and validated.
                cqSpinner.visibility = View.GONE

                bitrateInput.visibility = if (supportsQuality && qualityUsesCrf) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

                bitratePresetSpinner.visibility = bitrateInput.visibility

                crfRows = if (isSoftwareX264X265) {
                    (0..51).map { value ->
                        SpinnerRow(
                            id = "crf:$value",
                            label = value.toString(),
                            value = value
                        )
                    }
                } else {
                    listOf(
                        SpinnerRow(
                            id = "crf-unavailable",
                            label = "CRF unavailable for this encoder",
                            value = selectedCrf,
                            enabled = false
                        )
                    )
                }
                setSpinnerRowsKeepingSelection(crfSpinner, crfRows, "crf:$selectedCrf")

                if (supportsQuality && isMediaCodec && selectedVideo != null) {
                    val capability = mediaCodecCqCapability(selectedVideo.codecFamily)

                    val cqChoices = if (capability.supported) {
                        (capability.min..capability.max).toList()
                    } else {
                        emptyList()
                    }
                    if (selectedCq == null && cqChoices.isNotEmpty()) {
                        selectedCq = cqChoices.first()
                    }

                    cqRows = cqChoices.map { value ->
                        SpinnerRow(
                            id = "cq:$value",
                            label = value.toString(),
                            value = value
                        )
                    }
                    if (selectedCq != null && cqRows.none { it.value == selectedCq }) {
                        cqRows = cqRows + SpinnerRow(
                            id = "cq:$selectedCq",
                            label = "$selectedCq — unavailable on this device",
                            value = selectedCq,
                            enabled = false
                        )
                    }
                    if (cqRows.isEmpty()) {
                        cqRows = listOf(
                            SpinnerRow(
                                id = "cq-unavailable",
                                label = "CQ unavailable on this device",
                                value = null,
                                enabled = false
                            )
                        )
                    }
                    setSpinnerRowsKeepingSelection(
                        cqSpinner,
                        cqRows,
                        selectedCq?.let { "cq:$it" } ?: cqRows.first().id
                    )
                } else {
                    cqRows = listOf(
                        SpinnerRow(
                            id = "cq-unavailable",
                            label = "CQ unavailable for this encoder",
                            value = selectedCq,
                            enabled = false
                        )
                    )
                    setSpinnerRowsKeepingSelection(cqSpinner, cqRows, "cq-unavailable")
                }

                videoBitratePresetRows = listOf(
                    SpinnerRow(id = "input", label = "Input", value = null, isAuto = true)
                ) + listOf(
                    "1M" to 1_000_000L,
                    "2M" to 2_000_000L,
                    "4M" to 4_000_000L,
                    "8M" to 8_000_000L,
                    "12M" to 12_000_000L
                ).map { (label, bps) ->
                    SpinnerRow(
                        id = "bitrate:$bps",
                        label = label,
                        value = bps
                    )
                } + SpinnerRow(
                    id = "custom",
                    label = getString(R.string.custom),
                    value = null
                )
                setSpinnerRowsKeepingSelection(
                    bitratePresetSpinner,
                    videoBitratePresetRows,
                    selectedVideoBitratePreset
                )

                videoPresetRows = listOf(
                    "ultrafast", "superfast", "veryfast", "faster", "fast",
                    "medium", "slow", "slower", "veryslow", "placebo"
                ).map { preset ->
                    SpinnerRow(
                        id = "preset:$preset",
                        label = preset,
                        value = preset
                    )
                }
                setSpinnerRowsKeepingSelection(
                    presetSpinner,
                    videoPresetRows,
                    "preset:$selectedPreset"
                )

                presetControlAvailable = isSoftwareX264X265 &&
                        mode == ExecutionMode.SW_ACCURATE

                presetSpinner.isEnabled = presetControlAvailable
                presetSpinner.alpha = if (presetControlAvailable) 1f else 0.35f

                val inputHeight = pendingVideoInfo?.height
                val allHeights = listOf(2160, 1440, 1080, 720, 480, 360, 240, 144)
                val availableHeights = inputHeight?.let { height ->
                    allHeights.filter { it <= height }
                } ?: allHeights

                val resolutionInputValue = inputHeight?.let { "${it}p" }
                val resolutionInputLabel = resolutionInputValue?.let { "$it - input" }
                    ?: "Unknown - input"

                resolutionRows = listOf(
                    SpinnerRow(
                        id = "input",
                        label = resolutionInputLabel,
                        value = null,
                        isInput = true
                    )
                ) + availableHeights.map { height ->
                    SpinnerRow(
                        id = "height:$height",
                        label = "${height}p",
                        value = height
                    )
                }
                if (selectedResolutionHeight != null &&
                    resolutionRows.none { it.value == selectedResolutionHeight }
                ) {
                    resolutionRows = resolutionRows + SpinnerRow(
                        id = "height:$selectedResolutionHeight",
                        label = "${selectedResolutionHeight}p — unavailable for input",
                        value = selectedResolutionHeight,
                        enabled = false
                    )
                }
                setSpinnerRowsKeepingSelection(
                    resolutionSpinner,
                    resolutionRows,
                    selectedResolutionHeight?.let { "height:$it" } ?: "input"
                )

                val probeSampleRate = pendingVideoInfo?.sampleRate
                val sampleRateInputLabel = probeSampleRate?.let { "$it Hz - input" }
                    ?: "Unknown - input"

                audioSampleRateRows = listOf(
                    SpinnerRow(
                        id = "input",
                        label = sampleRateInputLabel,
                        value = null,
                        isInput = true
                    )
                ) + listOf(44100, 48000).map { sampleRate ->
                    SpinnerRow(
                        id = "sample-rate:$sampleRate",
                        label = "$sampleRate",
                        value = sampleRate
                    )
                }
                if (selectedAudioSampleRate != null &&
                    audioSampleRateRows.none { it.value == selectedAudioSampleRate }
                ) {
                    audioSampleRateRows = audioSampleRateRows + SpinnerRow(
                        id = "sample-rate:$selectedAudioSampleRate",
                        label = "$selectedAudioSampleRate — unavailable",
                        value = selectedAudioSampleRate,
                        enabled = false
                    )
                }
                setSpinnerRowsKeepingSelection(
                    audioSampleRateSpinner,
                    audioSampleRateRows,
                    selectedAudioSampleRate?.let { "sample-rate:$it" } ?: "input"
                )

                val resolvedAutoContainerValue = defaultContainerPreview?.outputExtension
                    ?.lowercase()
                    ?.takeIf { it.isNotBlank() }
                val resolvedContainerLabel = when {
                    defaultContainerPreview?.unsupportedMessage != null ->
                        defaultContainerPreview.unsupportedMessage
                    resolvedAutoContainerValue == null ->
                        getString(R.string.auto_unresolved)
                    else -> {
                        val outputIsInput =
                            resolvedAutoContainerValue in inputContainerFormats ||
                            (resolvedAutoContainerValue == "mp4" &&
                                inputContainerFormats.any {
                                    it in setOf("mov", "m4a", "3gp", "3g2")
                                })
                        val provenance = if (outputIsInput) {
                            getString(R.string.input_choice_suffix)
                        } else {
                            getString(R.string.fallback_choice_suffix)
                        }
                        "${resolvedAutoContainerValue.uppercase()} - $provenance"
                    }
                }
                // Container choices must follow the effective output encoder,
                // not merely the input codec family. MPEG-TS output is currently
                // unsupported for transcoding; TS inputs are automatically planned
                // as MP4 output. TS preservation will be re-examined after the
                // FFmpegKitNext upgrade.
                val supportedContainers = when (effectiveVideoFamily) {
                    "H.264" -> listOf("mp4", "mkv", "mov", "avi")
                    "H.265/HEVC" -> listOf("mp4", "mkv", "mov")
                    "VP9" -> listOf("webm", "mkv")
                    "AV1" -> listOf("mp4", "mkv", "webm")
                    "MPEG-4 Part 2" -> listOf("mp4", "mkv", "avi")
                    else -> listOf("mp4", "mkv", "avi")
                }
                val canonicalContainers = listOf("mp4", "mkv", "mov", "avi", "webm")
                val uniqueContainers = (canonicalContainers + listOfNotNull(
                    resolvedAutoContainerValue
                ) + listOfNotNull(selectedContainer)).distinctBy { it.lowercase() }
                val supportedContainerSet = supportedContainers
                    .map { it.lowercase() }
                    .toSet()
                videoContainerRows = uniqueContainers.mapIndexed { index, container ->
                    val normalized = container.lowercase()
                    val isSelected = selectedContainer?.equals(
                        normalized,
                        ignoreCase = true
                    ) == true
                    val isResolvedInput = normalized == resolvedAutoContainerValue
                    val isSupported = normalized in supportedContainerSet
                    val label = when {
                        !isSupported -> "${container.uppercase()} — unavailable"
                        isSelected -> "${container.uppercase()} — selected"
                        isResolvedInput -> resolvedContainerLabel
                        else -> container.uppercase()
                    }
                    SpinnerRow(
                        id = "container:$normalized",
                        label = label,
                        value = container,
                        enabled = isSupported,
                        originalIndex = index
                    )
                }.let { rows ->
                    val preferredContainer = selectedContainer ?: resolvedAutoContainerValue
                    rows.sortedBy {
                        !it.value.equals(preferredContainer, ignoreCase = true)
                    }
                }
                setSpinnerRowsKeepingSelection(
                    containerSpinner,
                    videoContainerRows,
                    selectedContainer?.let { "container:${it.lowercase()}" }
                        ?: resolvedAutoContainerValue?.let { "container:$it" }
                )

                refreshStageName = "frame-rate-and-bitrate-controls"
                inputFrameRate = outputResolution?.inputFrameRate
                refreshFrameRateDropdown()

                if (videoBitrateIsAuto) {
                    val autoDisplay = when {
                        outputResolution == null -> ""
                        outputResolution.videoBitrateProvenance ==
                            TranscodePolicy.VideoBitrateProvenance.STREAM_COPY ->
                            outputResolution.videoBitrateBps?.let(::formatBitrateKbps)
                                .orEmpty()
                        else -> outputResolution.videoBitrateBps
                            ?.let(::formatBitrateKbps)
                            .orEmpty()
                    }
                    setVideoBitrateInput(autoDisplay)
                }

                audioBitrateFallbackActive =
                    audioBitrateIsAuto &&
                        outputResolution?.audioBitrateProvenance ==
                        TranscodePolicy.AudioBitrateProvenance.POLICY_FALLBACK
                if (audioBitrateIsAuto) {
                    setAudioBitrateInput(
                        outputResolution?.audioBitrateBps
                            ?.let(::formatBitrateKbps)
                            .orEmpty()
                    )
                }

                refreshStageName = "input-summary-and-audio-options"
                val inputSummary = pendingVideoInfo?.summaryLine ?: "unknown"
                val inputAudioCodec = pendingVideoInfo?.audioCodec ?: "unknown"
                val inputSampleRate = pendingVideoInfo?.sampleRate
                    ?.let { "$it Hz" } ?: "unknown"
                val inputAudioBitrate = pendingVideoInfo?.audioBitrate
                    ?.let { "${formatBitrateKbps(it).removeSuffix("k")} kbps" } ?: "unknown"

                videoInputInfoView.text = getString(R.string.input_summary, inputSummary)
                audioInputInfoView.text = getString(
                    R.string.audio_input_summary,
                    inputAudioCodec,
                    inputSampleRate,
                    inputAudioBitrate
                )

                val audioBitrateFallback = audioBitrateFallbackActive

                audioBitratePresetRows = listOf(
                    SpinnerRow(
                        id = if (audioBitrateFallback) "auto-fallback" else "input",
                        label = if (audioBitrateFallback) {
                            getString(R.string.audio_bitrate_fallback)
                        } else {
                            getString(R.string.input_bitrate)
                        },
                        value = null,
                        isAuto = true,
                        isInput = !audioBitrateFallback
                    )
                ) + listOf(40_000L, 60_000L, 80_000L, 100_000L, 128_000L, 150_000L)
                    .map { bps ->
                        SpinnerRow(
                            id = "bitrate:$bps",
                            label = formatBitrateKbps(bps),
                            value = bps
                        )
                    } + listOf(
                    SpinnerRow(
                        id = "custom",
                        label = getString(R.string.custom),
                        value = null
                    )
                )
                val preferredAudioBitrateId = selectedAudioBitratePreset
                    ?.takeIf { selected -> audioBitratePresetRows.any { it.id == selected } }
                    ?: if (audioBitrateFallback) "auto-fallback" else "input"
                selectedAudioBitratePreset = preferredAudioBitrateId
                setSpinnerRowsKeepingSelection(
                    audioBitratePresetSpinner,
                    audioBitratePresetRows,
                    preferredAudioBitrateId
                )

                outputConsequenceView.text = getString(
                    R.string.output_consequence,
                    getString(
                        when (mode) {
                            ExecutionMode.FAST -> R.string.fast_stream_copy
                            ExecutionMode.SW_ACCURATE -> R.string.sw_accurate_processing
                            ExecutionMode.HW_ACCURATE -> R.string.hw_accurate_processing
                        }
                    ),
                    getString(
                        when {
                            radioAudioOnly.isChecked -> R.string.audio_only_output
                            radioVideoOnly.isChecked -> R.string.video_only_output
                            else -> R.string.both_streams
                        }
                    ),
                    getString(R.string.remove_selected_provided_segments)
                )
                refreshStageName = "complete"
                updateStreamSelectionAvailability()
            }

            fun refreshOutputOptionsSafely(trigger: String) {
                if (suppressOutputCallbacks) return
                if (refreshInProgress) {
                    DiagLog.append(
                        "OutputRefresh",
                        "trigger=$trigger ignored during active refresh=$refreshTrigger"
                    )
                    return
                }

                refreshInProgress = true
                refreshTrigger = trigger
                try {
                    refreshOutputOptions()
                } catch (e: TranscodePolicy.PolicyResolutionException) {
                    DiagLog.append(
                        "OutputRefresh",
                        "trigger=$trigger stage=$refreshStageName policy resolution failed:\n" +
                            e.stackTraceToString()
                    )
                    setStatus(
                        getString(
                            R.string.output_policy_preview_failed,
                            e.message ?: "Unknown policy error"
                        )
                    )
                } catch (e: Throwable) {
                    DiagLog.append(
                        "OutputRefresh",
                        "trigger=$trigger stage=$refreshStageName unexpected refresh failure:\n" +
                            e.stackTraceToString()
                    )
                    throw e
                } finally {
                    refreshInProgress = false
                    refreshTrigger = "idle"
                    refreshStageName = "idle"
                }
            }

            refreshOutputOptionsCallback = { trigger ->
                refreshOutputOptionsSafely(trigger)
            }

            videoSectionSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks || position != videoSectionSpinner.selectedItemPosition) return
                        val row = videoSectionRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[videoSectionSpinner] == row.id) return
                        expectedSpinnerSelectionIds[videoSectionSpinner] = row.id
                        val custom = row.value
                        if (videoSectionCustom == custom) return
                        videoSectionCustom = custom
                        if (!videoSectionCustom) {
                            clearVideoOutputOverrides()
                        } else if (selectedVideoEncoder == null) {
                            selectedVideoEncoder = policyPreviewVideoEncoder
                        }
                        refreshOutputOptionsSafely("video section selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            audioSectionSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks || position != audioSectionSpinner.selectedItemPosition) return
                        val row = audioSectionRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[audioSectionSpinner] == row.id) return
                        expectedSpinnerSelectionIds[audioSectionSpinner] = row.id
                        val custom = row.value
                        if (audioSectionCustom == custom) return
                        audioSectionCustom = custom

                        if (!audioSectionCustom) {
                            clearAudioOutputOverrides()
                        } else if (selectedAudioEncoder == null) {
                            selectedAudioEncoder = policyPreviewAudioEncoder
                        }

                        refreshOutputOptionsSafely("audio section selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            videoCodecSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks || position != videoCodecSpinner.selectedItemPosition) return
                        val row = uiVideoChoices.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[videoCodecSpinner] == row.id) return
                        expectedSpinnerSelectionIds[videoCodecSpinner] = row.id

                        if (row.isInput) return
                        val encoder = row.value ?: return
                        if (videoSectionCustom && selectedVideoEncoder == encoder.name) return
                        selectedVideoEncoder = encoder.name
                        markVideoCustom()
                        DiagLog.append("UI", "video codec selected: ${encoder.name}")

                        refreshOutputOptionsSafely("video encoder selection")
                        schedulePreRunEstimateRefresh("video_codec_change")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            audioCodecSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks || position != audioCodecSpinner.selectedItemPosition) return
                        val row = uiAudioChoices.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[audioCodecSpinner] == row.id) return
                        expectedSpinnerSelectionIds[audioCodecSpinner] = row.id

                        if (row.isInput) return
                        val encoder = row.value ?: return
                        if (audioSectionCustom && selectedAudioEncoder == encoder.name) return
                        selectedAudioEncoder = encoder.name
                        markAudioCustom()
                        DiagLog.append("UI", "audio codec selected: ${encoder.name}")

                        refreshOutputOptionsSafely("audio encoder selection")
                        schedulePreRunEstimateRefresh("audio_codec_change")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            audioContainerSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != audioContainerSpinner.selectedItemPosition
                        ) return
                        val row = audioContainerRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[audioContainerSpinner] == row.id) return
                        expectedSpinnerSelectionIds[audioContainerSpinner] = row.id
                        val selection = row.value
                        if (selectedAudioContainer == selection) return
                        selectedAudioContainer = selection
                        markAudioCustom()

                        refreshOutputOptionsSafely("audio container selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            containerSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != containerSpinner.selectedItemPosition
                        ) return
                        val row = videoContainerRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[containerSpinner] == row.id) return
                        expectedSpinnerSelectionIds[containerSpinner] = row.id
                        val selection = row.value ?: return
                        if (selectedContainer == selection) return
                        selectedContainer = selection
                        markVideoCustom()
                        refreshOutputOptionsSafely("video container selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            resolutionSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != resolutionSpinner.selectedItemPosition
                        ) return
                        val row = resolutionRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[resolutionSpinner] == row.id) return
                        expectedSpinnerSelectionIds[resolutionSpinner] = row.id
                        val height = row.value
                        if (selectedResolutionHeight == height) return
                        selectedResolutionHeight = height
                        markVideoCustom()
                        refreshOutputOptionsSafely("resolution selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            qualityModeSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != qualityModeSpinner.selectedItemPosition
                        ) return
                        val row = qualityModeRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[qualityModeSpinner] == row.id) return
                        expectedSpinnerSelectionIds[qualityModeSpinner] = row.id
                        val usesCrf = row.value
                        if (qualityUsesCrf == usesCrf) return
                        qualityUsesCrf = usesCrf
                        markVideoCustom()
                        refreshOutputOptionsSafely("quality mode selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            cqSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != cqSpinner.selectedItemPosition
                        ) return
                        val row = cqRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[cqSpinner] == row.id) return
                        expectedSpinnerSelectionIds[cqSpinner] = row.id
                        val value = row.value

                        if (selectedCq != value) {
                            selectedCq = value
                            markVideoCustom()
                            refreshOutputOptionsSafely("CQ selection")
                        }
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            crfSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != crfSpinner.selectedItemPosition
                        ) return
                        val row = crfRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[crfSpinner] == row.id) return
                        expectedSpinnerSelectionIds[crfSpinner] = row.id
                        if (selectedCrf == row.value) return
                        selectedCrf = row.value
                        markVideoCustom()
                        refreshOutputOptionsSafely("CRF selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            bitratePresetSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != bitratePresetSpinner.selectedItemPosition
                        ) return
                        val row = videoBitratePresetRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[bitratePresetSpinner] == row.id) return
                        expectedSpinnerSelectionIds[bitratePresetSpinner] = row.id
                        selectedVideoBitratePreset = row.id
                        when {
                            row.id == "custom" -> {
                                if (videoBitrateIsAuto) setVideoBitrateInput("")
                                videoBitrateIsAuto = false
                                markVideoCustom()
                            }
                            row.isAuto -> {
                                videoBitrateIsAuto = true
                                markVideoCustom()
                                setVideoBitrateInput(
                                    outputResolutionPreview?.videoBitrateBps
                                        ?.let(::formatBitrateKbps)
                                        .orEmpty()
                                )
                            }
                            else -> {
                                videoBitrateIsAuto = false
                                markVideoCustom()
                                setVideoBitrateInput(
                                    row.value?.let(::formatBitrateKbps).orEmpty()
                                )
                            }
                        }
                        refreshOutputOptionsCallback?.invoke("video bitrate preset selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            presetSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != presetSpinner.selectedItemPosition
                        ) return
                        val row = videoPresetRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[presetSpinner] == row.id) return
                        expectedSpinnerSelectionIds[presetSpinner] = row.id
                        selectedPreset = row.value
                        markVideoCustom()
                        refreshOutputOptionsSafely("video preset selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            frameRateSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks || position != frameRateSpinner.selectedItemPosition) return
                        val row = frameRateRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[frameRateSpinner] == row.id) return
                        expectedSpinnerSelectionIds[frameRateSpinner] = row.id
                        if (row.isInput) {
                            frameRateIsAuto = true
                            selectedFrameRate = null
                        } else {
                            val selected = row.value
                            frameRateIsAuto = false
                            selectedFrameRate = selected
                        }
                        markVideoCustom()
                        refreshOutputOptionsCallback?.invoke("frame-rate selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            audioSampleRateSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?, view: View?, position: Int, id: Long
                    ) {
                        if (suppressOutputCallbacks ||
                            position != audioSampleRateSpinner.selectedItemPosition
                        ) return
                        val row = audioSampleRateRows.getOrNull(position) ?: return
                        if (expectedSpinnerSelectionIds[audioSampleRateSpinner] == row.id) return
                        expectedSpinnerSelectionIds[audioSampleRateSpinner] = row.id
                        if (selectedAudioSampleRate == row.value) return
                        selectedAudioSampleRate = row.value
                        markAudioCustom()
                        refreshOutputOptionsSafely("audio sample rate selection")
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }

            refreshOutputOptionsSafely("initial UI setup")

            radioGroup.setOnCheckedChangeListener { _, _ ->
                getSharedPreferences(prefsName, MODE_PRIVATE).edit {
                    putBoolean(keyFrameAccurate, radioSwAccurate.isChecked)
                    putBoolean(keyHwAccurate, radioHwAccurate.isChecked)
                }
                refreshOutputOptionsSafely("processing mode selection")
            }

            // ── Merge files placeholder ────────────────────────────────────
//            mergeCard = makeCard(p, 0x44666666).apply {
//                val title = TextView(context).apply {
//                    text = "🔗 Merge files"
//                    textSize = 15f
//                }
//                val subtitle = TextView(context).apply {
//                    text = "Combine multiple media files into one output. Coming soon."
//                    textSize = 12f
//                    alpha = 0.75f
//                }
//                val button = Button(context).apply {
//                    text = "Choose files"
//                    isEnabled = false
//                    alpha = 0.45f
//                }
//                addView(title)
//                addView(subtitle)
//                addView(button)
//            }
//            addView(mergeCard, lp)

            radioGroup.setOnCheckedChangeListener { _, _ ->
                getSharedPreferences(prefsName, MODE_PRIVATE).edit {
                    putBoolean(keyFrameAccurate, radioSwAccurate.isChecked)
                    putBoolean(keyHwAccurate, radioHwAccurate.isChecked)
                }
                refreshOutputOptionsSafely("processing mode selection")
            }

            // Signature
            val sig = TextView(context).apply {
                val url = "https://megacut-web.onrender.com/"
                val textContent = "By: Guy Steiff\nAbout: $url"

                val spannable = SpannableString(textContent)

                val start = textContent.indexOf(url)
                val end = start + url.length

                spannable.setSpan(
                    URLSpan(url),
                    start,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )

                text = spannable
                movementMethod = LinkMovementMethod.getInstance()

                textSize = 12f
                setPadding(p, p * 2, p, p)
                alpha = 0.5f
            }
            addView(sig, lp)


            // Diagnostic log — hidden until a run completes
            logButton = Button(context).apply {
                text = getString(R.string.show_diagnostic_log)
                visibility = View.GONE
                setOnClickListener {
                    val showing = logView.isVisible
                    logView.isVisible = !showing
                    text = getString(
                        if (showing) R.string.show_diagnostic_log
                        else R.string.hide_diagnostic_log
                    )
                    if (!showing) logView.text = DiagLog.get().ifBlank { "(log is empty)" }
                }
            }
            addView(logButton, lp)

            saveLogButton = Button(context).apply {
                text = getString(R.string.save_diagnostic_log)
                visibility = View.GONE
                setOnClickListener {
                    if (ProcessingService.isProcessingActive) {
                        return@setOnClickListener
                    }
                    saveDiagnosticLog()
                }
            }
            addView(saveLogButton, lp)

            logView = TextView(context).apply {
                visibility = View.GONE
                textSize = 10f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextIsSelectable(true)
                setPadding(p, p / 2, p, p)
                setBackgroundColor(0xFF111111.toInt())
                setTextColor(0xFFCCCCCC.toInt())
            }
            addView(logView, lp)

            // ── Donation footer — hidden until a successful job completes ──────
            donationView = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(p, p, p, p)
                setBackgroundColor(0xFF1A1A2E.toInt())

                val title = TextView(context).apply {
                    text = getString(R.string.donation_title)
                    textSize = 14f
                    setTextColor(0xFFFFFFFF.toInt())
                    setPadding(0, 0, 0, p / 2)
                }
                addView(
                    title, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                val subtitle = TextView(context).apply {
                    text = getString(R.string.donation_subtitle)
                    textSize = 12f
                    setTextColor(0xFFCCCCCC.toInt())
                    setPadding(0, 0, 0, p)
                }
                addView(
                    subtitle, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                val coffeeBtn = Button(context).apply {
                    text = getString(R.string.buy_me_a_coffee)
                    setOnClickListener {
                        val i = Intent(
                            Intent.ACTION_VIEW,
                            "https://buymeacoffee.com/steiff".toUri()
                        )
                        startActivity(i)
                    }
                }
                addView(
                    coffeeBtn, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                val btcAddress = "bc1qqz6dxwc38lrhmp6u9880alkvretwv2d6ds5had"
                val btcUri = "bitcoin:$btcAddress?label=SponsorCut%20Donation"

                val btcLabel = TextView(context).apply {
                    text = getString(R.string.bitcoin_address, btcAddress)
                    textSize = 11f
                    setTextColor(0xFFAAAAAA.toInt())
                    setTextIsSelectable(true)
                    setPadding(0, p, 0, p / 4)
                    typeface = android.graphics.Typeface.MONOSPACE
                }
                addView(
                    btcLabel, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                val btcPayBtn = Button(context).apply {
                    text = getString(R.string.donate_with_bitcoin)
                    setOnClickListener {
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            btcUri.toUri()
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

                        try {
                            startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            val clipboard = getSystemService(CLIPBOARD_SERVICE)
                                    as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    getString(R.string.bitcoin_address_copied),
                                    btcAddress
                                )
                            )
                            Toast.makeText(
                                context,
                                getString(R.string.bitcoin_wallet_missing_copied),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
                addView(
                    btcPayBtn, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            addView(donationView, lp)
        }

        val scroll = ScrollView(this).apply {
            addView(scrollContent)
        }

        databaseStatusView = TextView(this@MainActivity).apply {
            textSize = 14f
            setPadding(16, 16, 16, 8)
        }

        databaseSearchInput = EditText(this@MainActivity).apply {
            hint = "Search MuxCut entries"
            maxLines = 1
            setPadding(16, 12, 16, 12)
        }

        databaseSearchButton = Button(this@MainActivity).apply {
            text = getString(R.string.database_search)
            setOnClickListener {
                goToDatabasePage(0)
            }
        }

        databaseAdvancedButton = Button(this@MainActivity).apply {
            text = getString(R.string.database_advanced_search)
            setOnClickListener {
                databaseAdvancedPanel.isVisible = !databaseAdvancedPanel.isVisible
            }
        }

        databaseAdvancedPanel = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(16, 8, 16, 8)
            setBackgroundColor(0xFF22223A.toInt())

            addView(
                TextView(this@MainActivity).apply {
                    text = getString(R.string.database_platform)
                    textSize = 12f
                    setTextColor(0xFFCCCCCC.toInt())
                }
            )

            databasePlatformSpinner = Spinner(this@MainActivity).apply {
                adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_item,
                    listOf("Any", "Rumble", "Spotify")
                ).also {
                    it.setDropDownViewResource(
                        android.R.layout.simple_spinner_dropdown_item
                    )
                }
            }

            addView(
                databasePlatformSpinner,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            addView(
                TextView(this@MainActivity).apply {
                    text = getString(R.string.database_variant)
                    textSize = 12f
                    setTextColor(0xFFCCCCCC.toInt())
                }
            )

            databaseVariantSpinner = Spinner(this@MainActivity).apply {
                adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_item,
                    listOf("All") + (1..10).map { it.toString() }
                ).also {
                    it.setDropDownViewResource(
                        android.R.layout.simple_spinner_dropdown_item
                    )
                }
                setSelection(0, false)
            }

            addView(
                databaseVariantSpinner,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            fun datePickerButton(field: EditText): Button {
                return Button(this@MainActivity).apply {
                    text = "📅"
                    setOnClickListener {
                        val parts = field.text?.toString()?.split("-")
                        val today = Calendar.getInstance()

                        val year = parts?.getOrNull(0)?.toIntOrNull()
                            ?: today.get(Calendar.YEAR)
                        val month = parts?.getOrNull(1)?.toIntOrNull()?.minus(1)
                            ?: today.get(Calendar.MONTH)
                        val day = parts?.getOrNull(2)?.toIntOrNull()
                            ?: today.get(Calendar.DAY_OF_MONTH)

                        android.app.DatePickerDialog(
                            this@MainActivity,
                            { _, selectedYear, selectedMonth, selectedDay ->
                                field.text = Editable.Factory.getInstance().newEditable(
                                    String.format(
                                        Locale.US,
                                        "%04d-%02d-%02d",
                                        selectedYear,
                                        selectedMonth + 1,
                                        selectedDay
                                    )
                                )
                            },
                            year,
                            month,
                            day
                        ).show()
                    }
                }
            }

            addView(
                TextView(this@MainActivity).apply {
                    text = getString(R.string.database_submission_date_from)
                    textSize = 12f
                    setTextColor(0xFFCCCCCC.toInt())
                }
            )

            databaseDateFromInput = EditText(this@MainActivity).apply {
                hint = "YYYY-MM-DD"
                maxLines = 1
            }

            val fromDateRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL

                addView(
                    databaseDateFromInput,
                    LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                )

                addView(
                    Button(this@MainActivity).apply {
                        text = "-∞"
                        setOnClickListener {
                            databaseDateFromInput.setText("")
                            goToDatabasePage(0)
                        }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                addView(
                    datePickerButton(databaseDateFromInput),
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            addView(
                fromDateRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            addView(
                TextView(this@MainActivity).apply {
                    text = getString(R.string.database_submission_date_to)
                    textSize = 12f
                    setTextColor(0xFFCCCCCC.toInt())
                }
            )

            databaseDateToInput = EditText(this@MainActivity).apply {
                hint = "YYYY-MM-DD"
                maxLines = 1
            }

            attachDateMask(databaseDateFromInput)
            attachDateMask(databaseDateToInput)

            val toDateRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL

                addView(
                    databaseDateToInput,
                    LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                )

                addView(
                    Button(this@MainActivity).apply {
                        text = getString(R.string.database_date_to_now)
                        setOnClickListener {
                            databaseDateToInput.setText("")
                            goToDatabasePage(0)
                        }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                addView(
                    datePickerButton(databaseDateToInput),
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            addView(
                toDateRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        databaseResultsContainer = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
        }

        val databaseScroll = ScrollView(this@MainActivity).apply {
            addView(databaseResultsContainer)
        }

        databasePreviousPageButton = Button(this@MainActivity).apply {
            text = getString(R.string.database_previous_page)
            isEnabled = false
            setOnClickListener {
                goToDatabasePage(databaseCurrentPage - 1)
            }
        }

        databasePageLabel = TextView(this@MainActivity).apply {
            text = getString(R.string.database_page, 1)
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setPadding(8, 12, 8, 12)
        }

        databaseNextPageButton = Button(this@MainActivity).apply {
            text = getString(R.string.database_next_page)
            isEnabled = false
            setOnClickListener {
                goToDatabasePage(databaseCurrentPage + 1)
            }
        }

        val databasePagerRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL

            addView(
                databasePreviousPageButton,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            addView(
                databasePageLabel,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            addView(
                databaseNextPageButton,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )
        }

        val databaseContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE

            addView(
                databaseStatusView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                databaseSearchInput,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                databaseSearchButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                databaseAdvancedButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                databaseAdvancedPanel,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                databaseScroll,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )
            addView(
                databasePagerRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        // About page: lightweight, native, offline-readable articles.
        val aboutContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val aboutContent = FrameLayout(this)
        aboutContainer.addView(
            aboutContent,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val aboutLanding = ScrollView(this)
        val aboutLandingContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 28)
        }

        aboutLanding.addView(aboutLandingContent)

        val aboutArticlePage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        val aboutArticleContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 8, 20, 28)
        }

        val aboutArticleScroll = ScrollView(this).apply {
            addView(aboutArticleContent)
        }

        val aboutArticleTitle = TextView(this).apply {
            textSize = 22f
            setPadding(16, 12, 16, 12)
        }

        fun returnToAboutLanding() {
            aboutArticleVisible = false
            aboutArticlePage.visibility = View.GONE
            aboutLanding.visibility = View.VISIBLE
        }

        aboutBackAction = {
            returnToAboutLanding()
        }

        val aboutBackButton = Button(this).apply {
            text = getString(R.string.back_to_about)
            setOnClickListener {
                returnToAboutLanding()
            }
        }

        aboutArticlePage.addView(
            aboutBackButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        aboutArticlePage.addView(
            aboutArticleTitle,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        aboutArticlePage.addView(
            aboutArticleScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        aboutContent.addView(
            aboutLanding,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        aboutContent.addView(
            aboutArticlePage,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        fun openAboutUrl(url: String) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(
                    this,
                    "No application available to open this link.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        fun addAboutText(
            parent: LinearLayout,
            text: String,
            size: Float = 15f,
            bold: Boolean = false
        ) {
            parent.addView(
                TextView(this).apply {
                    this.text = text
                    textSize = size
                    if (bold) {
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    setPadding(4, 9, 4, 9)
                    setTextIsSelectable(true)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        fun showAboutArticle(
            title: String,
            body: String,
            actions: List<Pair<String, () -> Unit>> = emptyList()
        ) {
            aboutArticleTitle.text = title
            aboutArticleContent.removeAllViews()

            addAboutText(aboutArticleContent, body)

            actions.forEach { (label, action) ->
                aboutArticleContent.addView(
                    Button(this).apply {
                        text = label
                        isAllCaps = false
                        setOnClickListener { action() }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = 8
                    }
                )
            }

            aboutArticleVisible = true
            aboutLanding.visibility = View.GONE
            aboutArticlePage.visibility = View.VISIBLE
            aboutArticleScroll.scrollTo(0, 0)
        }

        addAboutText(
            aboutLandingContent,
            "SponsorCut",
            27f,
            true
        )

        addAboutText(
            aboutLandingContent,
            "Offline media processing with community-powered segment removal."
        )

        val websiteLink = TextView(this).apply {
            text = getString(R.string.visit_megacut_website)
            textSize = 15f
            setTextColor(0xFF64B5F6.toInt())
            paint.isUnderlineText = true
            setPadding(4, 14, 4, 14)
            setOnClickListener {
                openAboutUrl("https://megacut-web.onrender.com")
            }
        }

        aboutLandingContent.addView(
            websiteLink,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val tileIconSize = (46 * resources.displayMetrics.density).toInt()
        val tileMinimumHeight = (118 * resources.displayMetrics.density).toInt()

        fun addAboutTile(
            title: String,
            description: String,
            iconResource: Int,
            action: () -> Unit
        ): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setBackgroundColor(0xFF1A1A2E.toInt())
                setPadding(16, 20, 16, 20)
                minimumHeight = tileMinimumHeight
                isClickable = true
                isFocusable = true

                addView(
                    ImageView(this@MainActivity).apply {
                        setImageResource(iconResource)
                        setColorFilter(0xFF64B5F6.toInt())
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    LinearLayout.LayoutParams(
                        tileIconSize,
                        tileIconSize
                    ).apply {
                        bottomMargin = 10
                    }
                )

                addView(
                    TextView(this@MainActivity).apply {
                        text = title
                        textSize = 16f
                        setTextColor(0xFFFFFFFF.toInt())
                        gravity = android.view.Gravity.CENTER
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                addView(
                    TextView(this@MainActivity).apply {
                        text = description
                        textSize = 12f
                        setTextColor(0xFFCCCCCC.toInt())
                        gravity = android.view.Gravity.CENTER
                        setPadding(0, 4, 0, 0)
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )

                setOnClickListener {
                    action()
                }
            }
        }

        fun addAboutTileRow(
            firstTile: LinearLayout?,
            secondTile: LinearLayout?
        ) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            fun addTile(tile: LinearLayout?) {
                val params = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    setMargins(5, 5, 5, 5)
                }

                if (tile == null) {
                    row.addView(
                        View(this),
                        params
                    )
                } else {
                    row.addView(
                        tile,
                        params
                    )
                }
            }

            addTile(firstTile)
            addTile(secondTile)

            aboutLandingContent.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val quickStartTile = addAboutTile(
            "Quick Start",
            "A step-by-step guide to using SponsorCut.",
            R.drawable.ic_about_quick_start
        ) {
            showAboutArticle(
                "Quick Start",
                """
1. Pick a default results folder

Choose the folder where SponsorCut should save completed media files.

2. Share a YouTube link with segments

Go to a YouTube video that has SponsorBlock segments, then share its link with SponsorCut.

The segments requirement is now satisfied.

3. Provide the downloaded media file

Browse to your downloaded YouTube media file, or share it from your file manager into SponsorCut.

Both the segments and media requirements are now satisfied.

4. Choose a cutting mode

Fast mode

Done in seconds, but may miss precise cuts by up to two seconds. Nearly perfect for audio-only files and very good for video, although a little unwanted segment noise may remain around cuts.

HW-Accurate

Lengthy processing using the device's hardware codec. Produces precise cuts without unwanted segment noise.

SW-Accurate

Lengthy processing using the CPU. Produces precise cuts without unwanted segment noise, although fewer codecs may be available.

5. Press “Process with this ID”

Once the YouTube ID, segments, and media file are ready, press Process with this ID to begin.

6. Wait for the completion notification

SponsorCut processes the file in the background. Wait for the completion notification before opening or moving the output file.

7. Enjoy your segment-free media

Open, share, or move the completed media from your selected results folder.
                """.trimIndent()
            )
        }

        val supportTile = addAboutTile(
            "☕ Support development",
            "Donations and other ways to support the project.",
            R.drawable.ic_about_support
        ) {
            val btcAddress = "bc1qqz6dxwc38lrhmp6u9880alkvretwv2d6ds5had"
            val btcUri = "bitcoin:$btcAddress?label=SponsorCut%20Donation"

            showAboutArticle(
                "Support development",
                """
SponsorCut and MuxCut are independently maintained open-source projects.

If these tools are useful to you, you can support ongoing development through Buy Me a Coffee or Bitcoin.

Sharing SponsorCut, reporting issues, contributing segment files, or integrating MuxCut Core are equally valuable ways to support the project.
                """.trimIndent(),
                listOf(
                    getString(R.string.buy_me_a_coffee) to {
                        openAboutUrl("https://buymeacoffee.com/steiff")
                    },
                    getString(R.string.donate_with_bitcoin) to {
                        try {
                            startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    btcUri.toUri()
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: ActivityNotFoundException) {
                            val clipboard = getSystemService(CLIPBOARD_SERVICE)
                                    as ClipboardManager

                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    getString(R.string.bitcoin_address_copied),
                                    btcAddress
                                )
                            )

                            Toast.makeText(
                                this,
                                getString(R.string.bitcoin_wallet_missing_copied),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            )

            aboutArticleContent.addView(
                TextView(this).apply {
                    text = getString(R.string.bitcoin_address, btcAddress)
                    textSize = 11f
                    setTextColor(0xFFAAAAAA.toInt())
                    setTextIsSelectable(true)
                    setPadding(0, 12, 0, 0)
                    typeface = android.graphics.Typeface.MONOSPACE
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val developerTile = addAboutTile(
            "About the Developer",
            "Background, contact, and professional availability.",
            R.drawable.ic_about_developer
        ) {
            showAboutArticle(
                "About the Developer",
                """
Last updated 4 November 2026

Guy Steiff is an electrical engineer with around nine years of industrial experience and the sole developer of MuxCut and SponsorCut.

He builds offline, privacy-respecting media-processing tools, including SponsorCut for removing selected sponsor segments from local video and audio, and MuxCut Core for FFmpeg-oriented integration into other applications and infrastructure.

He is available for remote and flexible work involving:

• Signal processing
• ADC/DAC characterization
• High-speed I/O measurement
• Test automation
• Media encoding and transcoding
• FFmpeg integration
• MuxCut Core integration

Contact:
guy.steiff-muxcuthire@bytz.me
                """.trimIndent(),
                listOf(
                    "Contact the developer" to {
                        openAboutUrl(
                            "mailto:guy.steiff-muxcuthire@bytz.me"
                        )
                    },
                    getString(R.string.buy_me_a_coffee) to {
                        openAboutUrl("https://buymeacoffee.com/steiff")
                    }
                )
            )
        }

        val licenseTile = addAboutTile(
            "License",
            "Licensing information for SponsorCut and MuxCut.",
            R.drawable.ic_about_license
        ) {
            showAboutArticle(
                "License",
                """
Last updated 4 November 2026

IMPORTANT: SponsorCut releases have different historical licenses.

SponsorCut 1.0.3 and earlier

These releases are distributed under the MIT License. Their original licensing remains unchanged.

SponsorCut 1.1.0 and subsequent releases

These releases are licensed under the GNU General Public License version 3.0 or later (GPL-3.0-or-later).

You may use, study, modify, and redistribute the GPL-licensed application under the terms of that license.

MuxCut

The future MuxCut end-user application is intended to use GPL-3.0-or-later.

MuxCut Core

The reusable local-first media-processing platform is intended to use GPL-3.0-or-later.

MuxCut Web

The web platform, including its server-side code, APIs, editorial infrastructure, and database schema, is intended to use AGPL-3.0-or-later.

FFmpeg and media libraries

FFmpeg, FFmpegKit, FFmpegKitNext, and other third-party components retain their own licenses. The obligations applicable to a distributed build depend on its actual components and configuration.

Commercial integration

Closed-source commercial integration opportunities are welcome through a separate specialized agreement.

Such an agreement cannot override the license obligations of GPL-covered SponsorCut or MuxCut code, AGPL-covered MuxCut Web code, or separately licensed third-party components.

This page is an overview, not a replacement for the complete license texts accompanying a particular release.
                """.trimIndent(),
                listOf(
                    "GNU GPL version 3" to {
//                        openAboutUrl("https://www.gnu.org/licenses/gpl-3.0.html")
                        openAboutUrl("https://spdx.org/licenses/GPL-3.0-or-later.html")
                    }
                )
            )
        }

        val thirdPartyTile = addAboutTile(
            "Third-Party Notices",
            "Libraries, external services, and their licenses.",
            R.drawable.ic_about_notices
        ) {
            showAboutArticle(
                "Third-Party Notices",
                """
Last updated 4 November 2026

FFmpeg and FFmpegKit

SponsorCut uses FFmpeg n6.0 for local video and audio processing through FFmpegKit.

The pinned FFmpegKit LTS source revision is:

efd648489598efdc65e2e2f06ae69e065e257077

The Android build configuration uses:

--lts
--enable-android-media-codec
--enable-android-zlib
--disable-x86
--disable-arm-v7a
--disable-arm-v7a-neon

This build does not enable GPL or nonfree components.

The FFmpegKit distribution also includes OpenSSL, cpu-features, and GMP. Each component retains its own copyright notices and license terms.

SponsorBlock

SponsorCut uses the external SponsorBlock community API to retrieve
community-submitted segment information for supported YouTube media.

SponsorCut does not incorporate SponsorBlock source code.

SponsorBlock segment data is provided by the SponsorBlock community and
is used by SponsorCut under the Creative Commons Attribution-NonCommercial-
ShareAlike 4.0 International License (CC BY-NC-SA 4.0).

SponsorBlock is created by Ajay Ramachandran and SponsorBlock contributors.
SponsorCut is not affiliated with, endorsed by, or sponsored by SponsorBlock
or its contributors.

For more information, visit:
https://sponsor.ajay.app/

License:
https://creativecommons.org/licenses/by-nc-sa/4.0/

PostgreSQL and Neon

MuxCut's community segment database for Rumble and Spotify uses PostgreSQL hosted by Neon.

These are server-side components of MuxCut Web, not libraries distributed inside the SponsorCut Android application.

Other software

The wider MuxCut ecosystem also uses or plans to use Android MediaCodec, React, React Router, Vite, Tailwind CSS, and Frappe Gantt.

Each third-party project retains its own licensing terms.

License notices and source availability

Complete license texts, copyright notices, and applicable source materials accompany or are referenced by the relevant project releases and build materials.

This summary does not replace those notices or the license terms of individual components.
                """.trimIndent()
            )
        }

        addAboutTileRow(
            quickStartTile,
            supportTile
        )

        addAboutTileRow(
            developerTile,
            licenseTile
        )

        aboutLandingContent.addView(
            thirdPartyTile,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(5, 5, 5, 5)
            }
        )

        val processButton = Button(this).apply {
            text = getString(R.string.nav_process)
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF2E7D32.toInt())
        }

        val databaseButton = Button(this).apply {
            text = getString(R.string.nav_database)
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF1A1A2E.toInt())
        }

        val aboutButton = Button(this).apply {
            text = getString(R.string.nav_about)
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF1A1A2E.toInt())
        }

        val navigationButtons = listOf(processButton, databaseButton, aboutButton)

        // Keep all three existing screens alive inside the pager.
        // No screen contents are reconstructed during navigation.
        val pageViews = listOf(
            scroll,
            databaseContainer,
            aboutContainer
        )

        pageViews.forEach {
            it.visibility = View.VISIBLE
        }

        val pager = ViewPager2(this).apply {
            orientation = ViewPager2.ORIENTATION_HORIZONTAL

            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

                override fun getItemCount(): Int = pageViews.size

                override fun onCreateViewHolder(
                    parent: ViewGroup,
                    viewType: Int
                ): RecyclerView.ViewHolder {
                    val frame = FrameLayout(parent.context)

                    frame.layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    return object : RecyclerView.ViewHolder(frame) {}
                }

                override fun onBindViewHolder(
                    holder: RecyclerView.ViewHolder,
                    position: Int
                ) {
                    val page = pageViews[position]
                    val container = holder.itemView as FrameLayout

                    // Safely transfer the existing page view into
                    // its pager container without recreating it.
                    container.removeAllViews()
                    (page.parent as? ViewGroup)?.removeView(page)

                    container.addView(
                        page,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }

            // Three pages total: retain both neighbouring pages.
            offscreenPageLimit = 2
        }

        fun updateNavigationButtons(selected: Int) {
            navigationButtons.forEachIndexed { index, button ->
                button.setBackgroundColor(
                    if (index == selected) 0xFF2E7D32.toInt()
                    else 0xFF1A1A2E.toInt()
                )
            }
        }

        fun selectDestination(selected: Int) {
            val destination = selected.coerceIn(0, 2)

            updateNavigationButtons(destination)

            if (destination == currentDestination) {
                if (destination == 1 && databaseNextOffset == 0) {
                    loadDatabasePage()
                }
                return
            }

            // ViewPager2 handles the actual smooth transition.
            pager.setCurrentItem(destination, true)
        }

        pager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {

                override fun onPageSelected(position: Int) {
                    currentDestination = position
                    updateNavigationButtons(position)

                    // Preserve existing database lazy loading.
                    if (position == 1 && databaseNextOffset == 0) {
                        loadDatabasePage()
                    }
                }
            }
        )

        showProcessScreen = {
            selectDestination(0)
        }

        processButton.setOnClickListener {
            selectDestination(0)
        }

        databaseButton.setOnClickListener {
            selectDestination(1)
        }

        aboutButton.setOnClickListener {
            selectDestination(2)
        }

        val bottomNavigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF1A1A2E.toInt())
        }

        navigationButtons.forEach { button ->
            bottomNavigation.addView(
                button,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )
        }

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL

            addView(
                pager,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )

            addView(
                bottomNavigation,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        currentDestination = 0
        updateNavigationButtons(0)

        setContentView(rootLayout)
    }

    // API 33+ is handled by the OnBackInvokedCallback registered in onCreate.
    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (handleAboutArticleBack()) return
        super.onBackPressed()
    }

    private fun handleAboutArticleBack(): Boolean {
        val backAction = aboutBackAction
        if (!aboutArticleVisible || backAction == null) return false

        aboutArticleVisible = false
        backAction()
        return true
    }

    private var pendingVideoInfo: FFProbeInspector.VideoInfo? = null

    private fun loadKpmResearchForCurrentMedia(
        displayWhenReady: Boolean = true,
        forceRefresh: Boolean = false,
        source: String = "unspecified"
    ) {
        DiagLog.append(
            "KPMEstimate",
            "refresh entry source=$source " +
                "processingActive=${ProcessingService.isProcessingActive}"
        )
        updateEstimateDebugOverlay(
            "refresh source=$source processing=${ProcessingService.isProcessingActive}"
        )
        val baseIdentity = buildPreRunEstimateIdentity(generation = 0L)
        if (baseIdentity == null) {
            updateEstimateDebugOverlay("invalid identity source=$source")
            if (lastPreRunEstimateIdentity != null || activePreRunEstimateRequest != null) {
                invalidatePreRunEstimate()
                lastPreRunEstimateIdentity = null
            } else {
                hidePreRunEstimate()
            }
            return
        }

        val identityChanged = forceRefresh ||
            lastPreRunEstimateIdentity?.sameRequest(baseIdentity) != true
        if (identityChanged) {
            preRunEstimateRequestGeneration++
            kpmResearchCoordinator.invalidate()
            activePreRunEstimateRequest = null
            hidePreRunEstimate()
        }
        val requestIdentity = baseIdentity.copy(
            generation = preRunEstimateRequestGeneration
        )
        lastPreRunEstimateIdentity = requestIdentity
        val generation = requestIdentity.generation
        val mode = requestIdentity.selectedMode
        val info = pendingVideoInfo
        val uri = pendingUri
        val codec = requestIdentity.inputVideoCodec
        val duration = requestIdentity.sourceDurationSeconds
        val unavailableReason = KpmEstimateModel.preRunUnavailableReason(
            mediaLoaded = uri != null,
            inspectionSucceeded = info != null,
            selectedMode = mode,
            inputVideoCodec = codec,
            sourceDurationSeconds = duration,
            processingActive = ProcessingService.isProcessingActive
        ) ?: if (!requestIdentity.hasValidWorkload()) "invalid_segment_workload" else null
        if (unavailableReason != null || info == null || uri == null) {
            val reason = unavailableReason ?: "media_identity_unavailable"
            Log.i(
                tag,
                "Pre-run GMM estimate unavailable: generation=$generation " +
                    "mode=$mode codec=${KpmEstimateModel.normalizeVideoCodec(codec)} " +
                    "duration=$duration reason=$reason"
            )
            DiagLog.append(
                "KPMEstimate",
                "unavailable generation=$generation mode=$mode " +
                    "codec=${KpmEstimateModel.normalizeVideoCodec(codec)} " +
                    "duration=$duration reason=$reason"
            )
            return
        }
        val streams = when {
            radioAudioOnly.isChecked -> StreamSelection.AUDIO_ONLY
            radioVideoOnly.isChecked -> StreamSelection.VIDEO_ONLY
            else -> StreamSelection.BOTH
        }
        activePreRunEstimateRequest = requestIdentity
        updateEstimateDebugOverlay(
            "requested gen=$generation mode=$mode segmentation=" +
                "${requestIdentity.segmentationEnabled} removed=" +
                "${requestIdentity.totalRemovedDurationSeconds} kept=" +
                "${requestIdentity.effectiveKeptDurationSeconds}"
        )
        DiagLog.append(
            "KPMEstimate",
            "requested generation=$generation mediaId=${Integer.toHexString(uri.toString().hashCode())} " +
                "mode=$mode codec=${KpmEstimateModel.normalizeVideoCodec(codec)} " +
                "duration=$duration segmentation=${requestIdentity.segmentationEnabled} " +
                "selected=${requestIdentity.selectedSegmentIndexes} " +
                "segmentCount=${requestIdentity.segmentCount} " +
                "removed=${requestIdentity.totalRemovedDurationSeconds} " +
                "kept=${requestIdentity.effectiveKeptDurationSeconds}"
        )
        kpmResearchCoordinator.loadPreRunEstimate(
            context = applicationContext,
            streamSelectionSnapshot = streams.name,
            estimateRequestIdentity = requestIdentity
        ).whenComplete { estimate, failure ->
            if (failure != null) {
                Log.w(tag, "KPM pre-run research load failed", failure)
            }
            runOnUiThread {
                val currentIdentity = buildPreRunEstimateIdentity(generation)
                if (currentIdentity == null ||
                    activePreRunEstimateRequest?.matches(currentIdentity) != true ||
                    ProcessingService.isProcessingActive
                ) {
                    updateEstimateDebugOverlay(
                        "discarded gen=$generation processing=" +
                            "${ProcessingService.isProcessingActive}"
                    )
                    DiagLog.append(
                        "KPMEstimate",
                        "discarded stale result generation=$generation " +
                            "mediaId=${Integer.toHexString(uri.toString().hashCode())}"
                    )
                    return@runOnUiThread
                }
                if (!displayWhenReady) return@runOnUiThread
                if (failure != null) {
                    updateEstimateDebugOverlay(
                        "hidden gen=$generation failure=true estimateNull=${estimate == null}"
                    )
                    DiagLog.append(
                        "KPMEstimate",
                        "hidden generation=$generation " +
                            "mediaId=${Integer.toHexString(uri.toString().hashCode())} " +
                            "reason=research_error"
                    )
                    hidePreRunEstimate()
                    return@runOnUiThread
                }
                if (estimate == null) {
                    updateEstimateDebugOverlay(
                        "shown gen=$generation estimateNull=true reason=insufficient_cohort"
                    )
                    DiagLog.append(
                        "KPMEstimate",
                        "shown generation=$generation " +
                            "mediaId=${Integer.toHexString(uri.toString().hashCode())} " +
                            "reason=insufficient_cohort"
                    )
                    preRunEstimateView.text =
                        getString(R.string.kpm_estimate_need_more_attempts)
                    preRunEstimateView.visibility = View.VISIBLE
                    return@runOnUiThread
                }
                val formattedDuration = KpmEstimateModel.displayDuration(
                    estimate,
                    ProcessingService.isProcessingActive
                )
                if (formattedDuration == null) {
                    Log.w(tag, "KPM pre-run estimate produced an invalid duration")
                    preRunEstimateView.text =
                        getString(R.string.kpm_estimate_need_more_attempts)
                    preRunEstimateView.visibility = View.VISIBLE
                    return@runOnUiThread
                }

                val formattedRange = KpmEstimateModel.displayDurationRange(
                    estimate,
                    ProcessingService.isProcessingActive
                )
                preRunEstimateView.text = if (formattedRange != null) {
                    getString(
                        R.string.kpm_estimated_processing_time_range,
                        formattedRange.first,
                        formattedRange.second
                    )
                } else {
                    getString(
                        R.string.kpm_estimated_processing_time,
                        formattedDuration
                    )
                }
                preRunEstimateView.visibility = View.VISIBLE
                updateEstimateDebugOverlay(
                    "shown gen=$generation estimate=$formattedDuration"
                )
                if (this::gmmDebugOverlay.isInitialized) {
                    val updateGmmDebug = {
                        gmmDebugOverlay.text = buildString {
                            append("GMM DEBUG: ")
                            append("range=${estimate.estimateRangeSeconds} ")
                            append("estimate=${estimate.estimatedProcessingSeconds} ")
                            append("coefficient=${estimate.coefficient} ")
                            append("duration=${estimate.sourceDurationSeconds}")
                        }
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        updateGmmDebug()
                    } else {
                        runOnUiThread { updateGmmDebug() }
                    }
                }
                DiagLog.append(
                    "KPMEstimate",
                    "shown generation=$generation " +
                        "mediaId=${Integer.toHexString(uri.toString().hashCode())} " +
                        "estimateSeconds=${estimate.estimatedProcessingSeconds}"
                )
            }
        }
    }

    private fun buildPreRunEstimateIdentity(
        generation: Long
    ): KpmEstimateRequestIdentity? {
        val uri = pendingUri ?: return null
        val info = pendingVideoInfo ?: return null
        val mode = when {
            radioHwAccurate.isChecked -> "hw"
            radioSwAccurate.isChecked -> "sw"
            else -> "fast"
        }
        val segmentationEnabled = this::processWithoutSegmentsCheckBox.isInitialized &&
            processWithoutSegmentsCheckBox.isChecked
        val selectedIndexes = selectedSegmentIndexes.sorted()
        val duration = info.durationSec
        val canonicalSegments = currentSegments.mapIndexed { index, segment ->
            val category = segment.category
            "${category.length}:$category:${segment.start.toBits()}:" +
                "${segment.end.toBits()}:${segment.endIsOpen}:${index in selectedSegmentIndexes}"
        }.joinToString("|")
        val selectedIndexesValid = selectedIndexes.all {
            it in currentSegments.indices && it !in invalidSegmentIndexes
        }
        val effectiveSegments = when {
            !segmentationEnabled -> emptyList()
            selectedIndexes.isNotEmpty() -> selectedIndexes.mapNotNull(currentSegments::getOrNull)
            localSegments != null -> localSegments.orEmpty()
            else -> emptyList()
        }
        val effectiveSegmentsCanonical = effectiveSegments.mapIndexed { index, segment ->
            val category = segment.category
            "$index:${category.length}:$category:${segment.start.toBits()}:" +
                "${segment.end.toBits()}:${segment.endIsOpen}"
        }.joinToString("|")
        var workloadValid = selectedIndexesValid
        var removedDuration: Double? = 0.0
        val requestSegmentsCanonical =
            "$canonicalSegments#effective=$effectiveSegmentsCanonical"
        if (segmentationEnabled) {
            val removed = effectiveSegments.sumOf { segment ->
                if (!segment.start.isFinite() || segment.start < 0.0) {
                    workloadValid = false
                    return@sumOf 0.0
                }
                val end = when {
                    segment.endIsOpen -> duration
                    segment.end.isFinite() -> segment.end.coerceAtMost(duration ?: segment.end)
                    else -> null
                }
                if (end == null || !end.isFinite() || end <= segment.start ||
                    (duration != null && segment.start >= duration)
                ) {
                    workloadValid = false
                    0.0
                } else {
                    (end - segment.start).coerceAtLeast(0.0)
                }
            }
            removedDuration = removed.takeIf { it.isFinite() && workloadValid }
            if (removedDuration != null && duration != null && removedDuration > duration) {
                workloadValid = false
                removedDuration = null
            }
        }
        val keptDuration = if (workloadValid && duration?.isFinite() == true &&
            duration > 0.0 && removedDuration != null
        ) {
            (duration - removedDuration).takeIf { it.isFinite() && it >= 0.0 }
        } else {
            null
        }
        if (segmentationEnabled && selectedIndexes.isNotEmpty() &&
            (removedDuration == null || keptDuration == null)
        ) {
            workloadValid = false
        }
        val estimateCodec = if (isAudioOnlyJob(pendingUri, info)) {
            info.audioCodec
        } else {
            info.videoCodec
        }
        val estimateStreamKind = when {
            isAudioOnlyJob(pendingUri, info) -> "audio-only"
            manualStreamSelection == StreamSelection.VIDEO_ONLY -> "video-only"
            manualStreamSelection == StreamSelection.AUDIO_ONLY -> "audio-only"
            else -> "both"
        }
        val estimateOutputEncoderName = if (estimateStreamKind == "audio-only") {
            selectedAudioEncoder ?: policyPreviewAudioEncoder
        } else {
            selectedVideoEncoder ?: policyPreviewVideoEncoder
        }
        val resolvedOutputFamily = estimateOutputEncoderName
            ?.let { EncoderCatalog.find(encoderCatalog, it)?.codecFamily }
            ?: estimateOutputEncoderName
        val estimateOutputCodec = KpmEstimateModel.normalizeVideoCodec(
            resolvedOutputFamily ?: estimateCodec
        )
        return KpmEstimateRequestIdentity(
            generation = generation,
            mediaIdentity = uri.toString(),
            selectedMode = mode,
            streamKind = estimateStreamKind,
            inputVideoCodec = estimateCodec,
            outputCodec = estimateOutputCodec,
            sourceDurationSeconds = duration,
            segmentationEnabled = segmentationEnabled,
            selectedSegmentIndexes = selectedIndexes,
            segmentCount = currentSegments.size,
            totalRemovedDurationSeconds = removedDuration,
            effectiveKeptDurationSeconds = keptDuration,
            segmentSelectionCanonical = requestSegmentsCanonical,
            workloadValid = workloadValid
        )
    }

    private fun invalidatePreRunEstimate() {
        preRunEstimateRequestGeneration++
        kpmResearchCoordinator.invalidate()
        lastPreRunEstimateIdentity = null
        hidePreRunEstimate()
    }

    private fun schedulePreRunEstimateRefresh(source: String) {
        estimateRefreshRunnable?.let(estimateRefreshHandler::removeCallbacks)
        val runnable = Runnable {
            estimateRefreshRunnable = null
            loadKpmResearchForCurrentMedia(source = source)
        }
        estimateRefreshRunnable = runnable
        estimateRefreshHandler.postDelayed(runnable, 50L)
    }

    private fun schedulePostCompletionKpmRefresh() {
        val deadlineMs = System.currentTimeMillis() + 5_000L

        val runnable = object : Runnable {
            override fun run() {
                if (ProcessingService.isProcessingActive) {
                    if (System.currentTimeMillis() < deadlineMs) {
                        estimateRefreshHandler.postDelayed(this, 100L)
                    }
                    return
                }

                loadKpmResearchForCurrentMedia(
                    displayWhenReady = false,
                    forceRefresh = true
                )
            }
        }

        estimateRefreshHandler.postDelayed(runnable, 100L)
    }

    private fun updateEstimateDebugOverlay(message: String) {
        if (!this::estimateDebugOverlay.isInitialized) return
        val update = {
            estimateDebugOverlay.text = "ESTIMATE DEBUG: $message"
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            update()
        } else {
            runOnUiThread { update() }
        }
    }

    private fun hidePreRunEstimate() {
        activePreRunEstimateRequest = null
        if (this::gmmDebugOverlay.isInitialized) {
            gmmDebugOverlay.text = "GMM DEBUG: no active estimate"
        }
        if (!this::preRunEstimateView.isInitialized) return
        val hide = {
            preRunEstimateView.visibility = View.GONE
            preRunEstimateView.text = ""
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hide()
        } else {
            runOnUiThread { hide() }
        }
    }

    private fun renderDetectedCategories() {
        segmentCategoryContainer.removeAllViews()
        dynamicCategoryCheckboxes.clear()

        if (detectedCategories.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.no_segment_categories_detected)
                textSize = 12f
                alpha = 0.7f
            }
            segmentCategoryContainer.addView(empty)
            return
        }

        val title = TextView(this).apply {
            text = getString(R.string.detected_categories)
            textSize = 13f
            setPadding(0, 0, 0, 8)
        }
        segmentCategoryContainer.addView(title)

        val counts = currentSegments
            .groupBy { it.category }
            .mapValues { it.value.size }

        for (category in detectedCategories) {
            val checkbox = CheckBox(this).apply {
                text = getString(
                    R.string.category_count,
                    categoryLabel(category),
                    counts[category] ?: 0
                )
                isChecked = true
                setOnCheckedChangeListener { _, isChecked ->
                    if (suppressCategoryCallbacks) return@setOnCheckedChangeListener

                    currentSegments.forEachIndexed { index, segment ->
                        if (segment.category == category) {
                            segmentCheckboxes[index]?.isChecked = isChecked
                            if (isChecked) {
                                selectedSegmentIndexes.add(index)
                            } else {
                                selectedSegmentIndexes.remove(index)
                            }
                        }
                    }

                    updateSelectedSegmentTotal()
                }
            }
            dynamicCategoryCheckboxes[category] = checkbox
            segmentCategoryContainer.addView(checkbox)
        }
    
        applySegmentEditingState()
}

    private fun categoryLabel(category: String): String = when (category) {
        "sponsor" -> "Sponsor"
        "selfpromo" -> "Self-promotion"
        "interaction" -> "Interaction reminder"
        "intro" -> "Intro / intermission"
        "outro" -> "Outro / end cards"
        "preview" -> "Preview / recap"
        "filler" -> "Filler / tangent"
        "music_offtopic" -> "Non-music section"
        "poi_highlight" -> "Highlight"
        "exclusive_access" -> "Members-only access"
        "chapter" -> "Chapter"
        else -> category.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    private data class MediaCodecCqCapability(
        val supported: Boolean,
        val min: Int,
        val max: Int
    )

    private fun mediaCodecCqCapability(codecFamily: String): MediaCodecCqCapability {
        val mime = when (codecFamily) {
            "H.264" -> "video/avc"
            "H.265/HEVC" -> "video/hevc"
            else -> return MediaCodecCqCapability(false, 0, 0)
        }

        return try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)

            for (codecInfo in codecList.codecInfos) {
                if (!codecInfo.isEncoder) continue
                if (codecInfo.supportedTypes.none { it.equals(mime, ignoreCase = true) }) continue

                val capabilities = codecInfo.getCapabilitiesForType(mime)
                val encoderCapabilities = capabilities.encoderCapabilities ?: continue

                val supportsCq = encoderCapabilities.isBitrateModeSupported(
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ
                )

                if (supportsCq) {
                    // EncoderCapabilities.getQualityRange() requires API 28.
                    // Older Android versions do not expose a quality range, so
                    // CQ cannot be safely offered there.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        return MediaCodecCqCapability(false, 0, 0)
                    }

                    val range = encoderCapabilities.qualityRange
                    return MediaCodecCqCapability(
                        supported = true,
                        min = range.lower,
                        max = range.upper
                    )
                }
            }

            MediaCodecCqCapability(false, 0, 0)
        } catch (e: Exception) {
            DiagLog.append(
                "CQCapability",
                "$codecFamily CQ probe failed: ${e.message}"
            )
            MediaCodecCqCapability(false, 0, 0)
        }
    }

    private fun currentOutputPreferences(): OutputPreferences {
        return OutputPreferences(
            videoSectionMode = if (videoSectionCustom) SectionMode.CUSTOM else SectionMode.AUTO,
            audioSectionMode = if (audioSectionCustom) SectionMode.CUSTOM else SectionMode.AUTO,
            videoCodec = selectedVideoEncoder,
            audioCodec = selectedAudioEncoder,
            container = selectedContainer,
            audioContainer = if (radioAudioOnly.isChecked) selectedAudioContainer else null,
            qualityMode = if (qualityUsesCrf) {
                QualityMode.CRF
            } else {
                QualityMode.BITRATE
            },
            crf = if (qualityUsesCrf) {
                selectedCrf
            } else {
                null
            },
            cq = selectedCq,
            videoBitrate = if (videoBitrateIsAuto) {
                null
            } else {
                parseBitrateBps(bitrateInput.text?.toString())
            },
            // Preset is meaningful only for libx264/libx265 in SW-Accurate.
            // Decouple the serialized request from the Spinner's transient
            // enabled state so a UI-state bug cannot leak a preset into an
            // unsupported encoder path.
            preset = if (presetControlAvailable) selectedPreset else null,
            videoFrameRate = if (frameRateIsAuto) null else selectedFrameRate,
            audioSampleRate = selectedAudioSampleRate,
            audioBitrate = if (audioBitrateIsAuto) {
                null
            } else {
                parseBitrateBps(audioBitrateInput.text?.toString())
            },
            videoMaxHeight = selectedResolutionHeight
        )
    }

    private fun clearVideoOutputOverrides() {
        selectedVideoEncoder = null
        selectedContainer = null
        qualityUsesCrf = false
        selectedCrf = 23
        selectedCq = null
        selectedPreset = "medium"
        selectedVideoBitratePreset = "input"
        videoBitrateIsAuto = true
        selectedResolutionHeight = null
        selectedFrameRate = null
        frameRateIsAuto = true
        setVideoBitrateInput(
            outputResolutionPreview?.videoBitrateBps?.let(::formatBitrateKbps).orEmpty()
        )
    }

    private fun clearAudioOutputOverrides() {
        selectedAudioEncoder = null
        selectedAudioContainer = null
        selectedAudioSampleRate = null
        selectedAudioBitratePreset = null
        audioBitrateIsAuto = true
        setAudioBitrateInput(
            outputResolutionPreview?.audioBitrateBps?.let(::formatBitrateKbps).orEmpty()
        )
    }

    private fun markVideoCustom() {
        if (!videoSectionCustom && selectedVideoEncoder == null) {
            selectedVideoEncoder = policyPreviewVideoEncoder
        }
        videoSectionCustom = true
    }

    private fun markAudioCustom() {
        if (!audioSectionCustom && selectedAudioEncoder == null) {
            selectedAudioEncoder = policyPreviewAudioEncoder
        }
        audioSectionCustom = true
    }

    private fun inspectSelectedUri(uri: Uri) {
        val generation = ++inspectionGeneration
        pendingUri = uri
        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            putString("sponsorcut_last_input_uri", uri.toString())
        }
        pendingVideoInfo = null
        outputResolutionPreview = null
        updateStreamSelectionAvailability()
        DiagLog.append("ColdOpen", "inspection started uri=$uri")
        refreshOutputOptionsCallback?.invoke("input inspection started")

        Thread {
            var inspectionFailure: Exception? = null
            val info = try {
                val cached = FileResolver.uriToFile(this, uri)
                FFProbeInspector.inspect(cached)
            } catch (e: Exception) {
                DiagLog.append("TaskUI", "input inspection failed: ${e.message}")
                inspectionFailure = e
                null
            }

            runOnUiThread {
                if (generation != inspectionGeneration || pendingUri != uri) {
                    DiagLog.append(
                        "TaskUI",
                        "Ignoring stale inspection result generation=$generation current=$inspectionGeneration uri=$uri"
                    )
                    return@runOnUiThread
                }

                // FFprobe returns a non-null minimal VideoInfo even when it cannot
                // inspect the input. Treat that as invalid only when neither a
                // usable video nor audio stream was identified; audio-only and
                // video-only inputs remain valid.
                val inspectionValid = info?.let { inspected ->
                    val videoUnknown = inspected.videoCodec
                        .trim()
                        .equals("unknown", ignoreCase = true)
                    val audioUnknown = inspected.audioCodec
                        ?.trim()
                        ?.equals("unknown", ignoreCase = true)
                        ?: true

                    !(videoUnknown && audioUnknown)
                } ?: false

                if (inspectionFailure != null) {
                    setStatus("Media inspection failed:\n${inspectionFailure.message}")
                } else if (!inspectionValid) {
                    setStatus("Media inspection failed: no usable audio or video stream was found.")
                }

                pendingVideoInfo = if (inspectionValid) info else null
                updateCards()
                DiagLog.append(
                    "ColdOpen",
                    "inspection completed valid=$inspectionValid info=${info != null} " +
                        "summary=${info?.summaryLine} " +
                        "video=${info?.videoCodec} audio=${info?.audioCodec}"
                )

                // Discover encoders now that we know an input is present.
                encoderCatalog = EncoderCatalog.discover()
                audioBitrateFallbackActive = false

                refreshOutputOptionsCallback?.invoke("post-inspection output refresh")

                try {
                    // Local TXT/JSON segments require the actual media duration for
                    // "end" resolution and duration clamping.
                    loadLocalSegmentsIfNeeded()
                } catch (e: Throwable) {
                    DiagLog.append(
                        "TaskUI",
                        "POST-INSPECT FAILURE in loadLocalSegmentsIfNeeded:\n" +
                                e.stackTraceToString()
                    )
                    setStatus(
                        getString(R.string.media_loaded_segment_reload_failed, e.message)
                    )
                }

                try {
                    DiagLog.append(
                        "ColdOpen",
                        "before stream UI refresh mediaLoaded=${pendingVideoInfo != null}"
                    )
                    updateStreamSelectionAvailability()
                    DiagLog.append(
                        "ColdOpen",
                        "after stream UI refresh mediaLoaded=${pendingVideoInfo != null}"
                    )
                } catch (e: Throwable) {
                    DiagLog.append(
                        "TaskUI",
                        "POST-INSPECT FAILURE in updateStreamSelectionAvailability:\n" +
                                e.stackTraceToString()
                    )
                    setStatus(
                        getString(R.string.media_loaded_stream_ui_failed, e.message)
                    )
                }

                val inputSummary = info?.summaryLine ?: "unknown"
                val inputAudioCodec = info?.audioCodec ?: "unknown"
                val inputSampleRate = info?.sampleRate?.let { "$it Hz" } ?: "unknown"
                val inputAudioBitrate = info?.audioBitrate
                    ?.let { "${formatBitrateKbps(it).removeSuffix("k")} kbps" } ?: "unknown"

                videoInputInfoView.text = getString(R.string.input_summary, inputSummary)
                audioInputInfoView.text = getString(
                    R.string.audio_input_summary,
                    inputAudioCodec,
                    inputSampleRate,
                    inputAudioBitrate
                )

            }
        }.start()
    }

    private fun loadLocalSegmentsIfNeeded() {
        if (suppressLocalSegmentReloadOnce) {
            suppressLocalSegmentReloadOnce = false
            return
        }

        val uri = localSegmentFileUri ?: return

        val duration = pendingVideoInfo?.durationSec

        // Keep parsed segments when the same media duration is still active.
        // Reparse when they were provisional, or when the user switches to a
        // different media file with a different duration.
        if (
            localSegments != null &&
            !localSegmentsAwaitingDuration &&
            duration == localSegmentsResolvedDurationSec
        ) {
            return
        }

        loadLocalSegments(uri, duration)
    }

    private fun loadLocalSegments(uri: Uri, duration: Double?) {
        val fileName = localSegmentFileName ?: "segment file"

        Thread {
            try {
                val text = try {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader().readText()
                    } ?: throw SegmentParseException(
                        code = "segment_file_read_failed",
                        message = "Cannot open segment file: $fileName"
                    )
                } catch (e: Exception) {
                    localSegmentText ?: throw e
                }

                localSegmentText = text

                // Before media is available, parse provisionally with an
                // effectively unbounded duration. This exposes categories and
                // checkboxes immediately; media inspection later reparses with
                // the real duration.
                val parseDuration = duration ?: Double.MAX_VALUE

                val parsed = SegmentParser.parseSegmentFile(
                    text = text,
                    duration = parseDuration,
                    reference = fileName
                )

                // With real media, an explicit "end" becomes ffprobe's media
                // duration. Without media, retain it as an unresolved marker.
                val result = if (duration == null) {
                    parsed
                } else {
                    parsed.copy(
                        segments = parsed.segments.map { segment ->
                            if (segment.endIsOpen) {
                                segment.copy(
                                    end = duration,
                                    endIsOpen = false
                                )
                            } else {
                                segment
                            }
                        }
                    )
                }

                runOnUiThread {
                    clearYouTubeIdSource()

                    localSegments = result.segments
                    localSegmentWarnings = result.warnings
                    localSegmentsAwaitingDuration = duration == null
                    localSegmentsResolvedDurationSec = duration
                    cachedSegments = result.segments
                    cachedTitle = null
                    cachedAuthor = null
                    idCardState = CardState.OK

                    updateCategoryAvailability(result.segments)
                    applySegmentUiState(
                        videoId = "",
                        segments = result.segments
                    )
                    updateCards()
                    updateStreamSelectionAvailability()

                    val unresolvedEndCount = result.segments.count { it.endIsOpen }
                    val totalCut = result.segments
                        .filter { !it.endIsOpen }
                        .sumOf { it.end - it.start }
                    val warningCount = result.warnings.size
                    val durationPending = duration == null
                    setStatus(
                        (if (durationPending) {
                            "Local segments loaded ✓ (waiting for media duration)\n"
                        } else {
                            "Local segments loaded ✓\n"
                        }) +
                                "File: $fileName\n" +
                                "${result.segments.size} segment(s)" +
                                (if (!durationPending) {
                                    ", removing ~${formatSegmentTimestamp(totalCut)}."
                                } else {
                                    "."
                                }) + "\n" +
                                (if (unresolvedEndCount > 0) {
                                    "$unresolvedEndCount unresolved \"end\" segment(s) — load media to resolve timing.\n"
                                } else {
                                    ""
                                }) +
                                (if (warningCount > 0) "$warningCount warning(s)." else "No warnings.")
                    )
                }
            } catch (e: Exception) {
                localSegments = null
                localSegmentWarnings = emptyList()
                cachedSegments = null
                idCardState = CardState.ERROR

                runOnUiThread {
                    updateCards()

                    val parseError = e as? SegmentParseException
                    val details = parseError?.details
                        .orEmpty()
                        .filter { it.isNotBlank() }
                        .joinToString("\n") { "• $it" }

                    setStatus(
                        "❌ Segment file failed\n" +
                                "$fileName\n\n" +
                                (e.message ?: e.toString()) +
                                (if (details.isNotBlank()) "\n\n$details" else "") +
                                "\n\nPlease correct the segment file and try again."
                    )
                }
            }
        }.start()
    }

    private fun segmentSourceLabel(videoId: String): String {
        if (hasManualSegmentEdits) return "ID: Manual"

        return when {
            localSegmentFileUri != null -> {
                val name = localSegmentFileName ?: "segment file"
                "Segmentation file TXT/JSON: $name (${localSegmentFileUri})"
            }

            cachedMediaSource != null -> {
                val source = cachedMediaSource!!
                "${source.platform.replaceFirstChar { it.uppercase() }}: ${source.externalId}"
            }

            videoId.isNotBlank() -> "YouTube: https://youtu.be/$videoId"
            else -> "ID: Manual"
        }
    }

    private fun localSegmentsJson(
        segments: List<SponsorSegmentInfo>? = null
    ): String? {
        // The visible, editable segment list is the authoritative processing
        // payload. Callers may pass an already-selected subset; otherwise use
        // the full current editable list, falling back to a parsed local file.
        val effectiveSegments: List<SponsorSegmentInfo> = segments
            ?: currentSegments.ifEmpty { localSegments.orEmpty() }

        if (effectiveSegments.isEmpty()) return null

        val array = org.json.JSONArray()
        for ((category, start, end) in effectiveSegments) {
            val obj = org.json.JSONObject()
            obj.put("category", category)
            obj.put("start", start)
            obj.put("end", end)
            array.put(obj)
        }

        return array.toString()
    }

    private fun setAudioBitrateInput(value: String) {
        updatingAudioBitrateInput = true
        try {
            audioBitrateInput.setText(value)
        } finally {
            updatingAudioBitrateInput = false
        }
    }

    private fun setVideoBitrateInput(value: String) {
        updatingVideoBitrateInput = true
        try {
            bitrateInput.setText(value)
        } finally {
            updatingVideoBitrateInput = false
        }
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            "com.sponsorcut.PROCESS_FILE" -> handleDirectIntent(intent)
            Intent.ACTION_SEND -> handleShareIntent(intent)
            Intent.ACTION_VIEW -> handleViewIntent(intent)
            else -> {
                // While a job is active, never run cold-open restore/fetch logic.
                // This avoids re-fetching segments when returning from background.
                if (ProcessingService.isProcessingActive) {
                    DiagLog.append("ColdOpen", "handle: processing active; restore snapshot")
                    restoreActiveProcessingSnapshotIfNeeded()
                    setProcessingUi(active = true)
                    return
                }

                // A launcher intent may arrive while an existing session already
                // has media and a usable segment source. Preserve its status and
                // do not invite the user to add another media file.
                val sessionAlreadyReady =
                    pendingUri != null &&
                            (localSegments != null || idCardState == CardState.OK)

                DiagLog.append(
                    "ColdOpen",
                    "handle: default branch pendingUri=$pendingUri " +
                        "localSegments=${localSegments != null} " +
                        "idCardState=$idCardState sessionAlreadyReady=$sessionAlreadyReady"
                )

                if (sessionAlreadyReady) {
                    DiagLog.append("ColdOpen", "handle: session already ready; returning")
                    return
                }

                // Cold open — restore the most recently successfully identified source.
                val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)

                val savedPlatform = prefs.getString(keyLastSourcePlatform, null)
                val savedExternalId = prefs.getString(keyLastSourceExternalId, null)
                val savedIdentifierKind =
                    prefs.getString(keyLastSourceIdentifierKind, null)
                val savedCanonicalUrl =
                    prefs.getString(keyLastSourceCanonicalUrl, null)
                val savedTs = prefs.getLong(keyLastSourceTs, 0L)

                // Backward compatibility with installations containing only YouTube memory.
                val legacyId = prefs.getString(keyLastVideoId, "").orEmpty()
                val legacyTs = prefs.getLong(keyLastVideoIdTs, 0L)

                val source = if (
                    !savedPlatform.isNullOrBlank() &&
                    !savedExternalId.isNullOrBlank() &&
                    !savedIdentifierKind.isNullOrBlank()
                ) {
                    MediaSource(
                        platform = savedPlatform,
                        externalId = savedExternalId,
                        canonicalUrl = savedCanonicalUrl,
                        identifierKind = savedIdentifierKind
                    )
                } else if (legacyId.isNotBlank()) {
                    MediaSource(
                        platform = "youtube",
                        externalId = legacyId,
                        canonicalUrl = "https://www.youtube.com/watch?v=$legacyId",
                        identifierKind = "youtube"
                    )
                } else {
                    null
                }

                val rememberedTs =
                    if (source?.platform == "youtube" && savedPlatform.isNullOrBlank()) {
                        legacyTs
                    } else {
                        savedTs
                    }

                val ageMs = System.currentTimeMillis() - rememberedTs
                val isRecent = rememberedTs > 0L &&
                        ageMs in 0..recentIdMaxAgeMs

                if (source != null && isRecent) {
                    val displayValue = source.canonicalUrl ?: source.externalId

                    setIdInputProgrammatically(displayValue)
                    idCardState = CardState.CHECKING
                    updateCards()
                    restoreLastFileUri()

                    setStatus(
                        "Welcome back — last source: ${source.platform}\n\n" +
                                "Share or browse a video file to process it."
                    )

                    if (source.platform == "youtube") {
                        fetchSegmentsForId(source.externalId)
                    } else {
                        fetchSegmentsForMediaSource(source, force = true)
                    }
                } else {
                    restoreLastFileUri()
                    setStatus("Paste a YouTube URL or ID above, then browse for your video file.")
                }
            }
        }
    }

    // Called by PipePipe/NewPipe fork with both URI and video ID pre-populated
    private fun handleDirectIntent(intent: Intent) {
        if (rejectIfBusy()) return
        val uriString = intent.getStringExtra("uri")
        val videoId = intent.getStringExtra("video_id").orEmpty()

        if (uriString.isNullOrBlank()) {
            setStatus(getString(R.string.direct_intent_missing_uri))
            return
        }
        val uri = uriString.toUri()
        pendingUri = uri
        fileCardState = CardState.OK
        clearCompletedRunState()
        runOnUiThread {
            fileCardLabel.text = getString(
                R.string.file_name_with_icon,
                uri.lastPathSegment ?: uriString
            )
            browseFileButton.text = getString(R.string.change_file)
        }
        inspectSelectedUri(uri)

        if (videoId.length == 11) {
            clearLocalSegmentSource()
            setIdInputProgrammatically(videoId)
            idCardState = CardState.CHECKING
            updateCards()
            setStatus("PipePipe/NewPipe ✓\nFetching segments for ID: $videoId")
            fetchSegmentsForId(videoId)
        } else {
            setStatus("PipePipe/NewPipe ✓\nNo video ID provided — paste it in the field above.")
        }
    }

    @Suppress("DEPRECATION")
    private fun Intent.getUriExtra(name: String): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(name, Uri::class.java)
        } else {
            getParcelableExtra(name)
        }

    private fun handleShareIntent(intent: Intent) {
        if (rejectIfBusy()) return

        // A share intent must always return the user to the Process screen,
        // even if the app was previously showing Database or About.
        showProcessScreen?.invoke()
        Log.d(
            tag, "handleShareIntent: action=${intent.action} type=${intent.type} " +
                    "EXTRA_TEXT=${intent.getStringExtra(Intent.EXTRA_TEXT)?.take(80)} " +
                    "EXTRA_STREAM=${intent.getUriExtra(Intent.EXTRA_STREAM)}"
        )
        val rawUri = intent.getUriExtra(Intent.EXTRA_STREAM)
            ?: intent.clipData?.getItemAt(0)?.uri

        // Discard share-sheet image previews (e.g. android_share_sheet_image_preview.jpg)
        val uri = if (rawUri != null && isImageUri(rawUri)) null else rawUri

        if (uri != null) {
            val sharedFileName = FileResolver.getDisplayName(this, uri)
                .ifBlank { uri.lastPathSegment ?: "file" }
            val sharedExtension = sharedFileName.substringAfterLast('.', "").lowercase()
            val sharedMimeType = intent.type?.lowercase()

            val isSegmentFile =
                sharedExtension == "txt" ||
                        sharedExtension == "json" ||
                        sharedMimeType == "text/plain" ||
                        sharedMimeType == "application/json"

            if (isSegmentFile) {
                handleSharedSegmentFile(uri, sharedFileName)
                return
            }
        }

        if (uri == null) {
            val candidates = listOfNotNull(
                intent.getStringExtra(Intent.EXTRA_TEXT),
                intent.getStringExtra(Intent.EXTRA_SUBJECT),
                intent.getStringExtra(Intent.EXTRA_TITLE),
                intent.dataString,
                intent.clipData?.getItemAt(0)?.text?.toString(),
                intent.clipData?.getItemAt(0)?.uri?.toString()
            )

            var parsedSource: MediaSource? = null
            var sourceText = ""

            for (candidate in candidates) {
                val parsed = megaCutClient.parseMediaSource(candidate)
                if (parsed != null) {
                    parsedSource = parsed
                    sourceText = candidate
                    break
                }
            }

            if (parsedSource != null) {
                runOnUiThread { setIdInputProgrammatically(sourceText) }
                idCardState = CardState.CHECKING
                updateCards()

                clearLocalSegmentSource()
                suppressLocalSegmentReloadOnce = true
                restoreLastFileUri()

                val platformLabel = parsedSource.platform
                    .replaceFirstChar { it.uppercase() }

                val capturedIdentifierLabel = when (parsedSource.identifierKind) {
                    "rumble-page" -> "Rumble page"
                    else -> platformLabel
                }

                setStatus(
                    "✓ $capturedIdentifierLabel captured: ${parsedSource.externalId}\n\n" +
                            "Now browse to your downloaded media file."
                )

                fetchSegmentsForMediaSource(
                    source = parsedSource,
                    force = true,
                    replaceLocalSourceOnSuccess = true
                )
                return
            }

            setStatus("No video file or supported media URL detected. Share a downloaded video file.")
            return
        }

        pendingUri = uri
        fileCardState = CardState.OK
        clearCompletedRunState()
        inspectSelectedUri(uri)
        val sharedFileName =
            FileResolver.getDisplayName(this, uri).ifBlank { uri.lastPathSegment ?: "file" }
        runOnUiThread {
            fileCardLabel.text = getString(R.string.file_name_with_icon, sharedFileName)
            browseFileButton.text = getString(R.string.change_file)
        }
        saveFileUri(uri, sharedFileName)
        var idSource = "intent"
        var videoId = extractIdFromIntent(intent, uri)

        if (videoId.isBlank()) {
            videoId = extractIdFromClipboard()
            if (videoId.isNotBlank()) idSource = "clipboard"
        }

        // If still blank, suggest the cached ID — but label it clearly so user can verify.
        // Unlike the old silent fallback, this pre-fills the field visibly so the user
        // can confirm or overwrite before tapping Process.
        if (videoId.isBlank()) {
            val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
            val savedId = prefs.getString(keyLastVideoId, "").orEmpty()
            val savedTs = prefs.getLong(keyLastVideoIdTs, 0L)
            val ageMs = System.currentTimeMillis() - savedTs
            Log.i(
                tag,
                "Cache lookup: savedId='$savedId' savedTs=$savedTs ageMs=$ageMs maxAgeMs=$recentIdMaxAgeMs"
            )
            if (savedId.isNotBlank() && ageMs <= recentIdMaxAgeMs) {
                videoId = savedId
                idSource = "memory"
            }
        }

        Log.i(tag, "Detected id='$videoId' source=$idSource uri=$uri")

        // Source persistence happens only after successful identification.

        setIdInputProgrammatically(videoId)
        if (videoId.isBlank()) {
            setStatus("No YouTube ID detected.\nPaste a URL/ID in the field above.")
        } else {
            val sourceLabel =
                if (idSource == "memory") "⚠️ from memory — verify!" else "source: $idSource"
            setStatus("ID: $videoId ($sourceLabel)\nFetching title and segments…")
            idCardState = CardState.CHECKING
            updateCards()
            fetchSegmentsForId(videoId, force = true)
            applyModeRecommendation()
        }
    }

    private fun handleViewIntent(intent: Intent) {
        setStatus("Open-with intent received.\nURI: ${intent.data}\nType: ${intent.type}")
        if (rejectIfBusy()) return

        // An Open With intent must always reveal the Process screen.
        showProcessScreen?.invoke()

        val uri = intent.data ?: run {
            setStatus("Open-with intent received, but no file URI was provided.")
            return
        }

        setStatus("Open-with file selected:\n$uri")
        pendingUri = uri
        fileCardState = CardState.OK
        clearCompletedRunState()
        inspectSelectedUri(uri)

        val fileName = FileResolver.getDisplayName(this, uri)
            .ifBlank { uri.lastPathSegment ?: "file" }

        runOnUiThread {
            fileCardLabel.text = getString(R.string.file_name_with_icon, fileName)
            browseFileButton.text = getString(R.string.change_file)
        }

        saveFileUri(uri, fileName)

        // Open With replaces the status text with file-selection information.
        // If a segment source is already loaded, restore its metadata and
        // segment summary without refetching or clearing the active segments.
        if (cachedSegments != null) {
            applySegmentUiState(
                videoId = lastFetchedId,
                segments = cachedSegments,
                title = cachedTitle,
                author = cachedAuthor,
                platform = cachedPlatform,
                preserveSelection = true
            )
        }

        updateCards()
    }

    private fun handleSharedSegmentFile(uri: Uri, fileName: String) {
        clearYouTubeIdSource()
        clearLocalSegmentSource()

        localSegmentFileUri = uri
        localSegmentFileName = fileName
        clearCompletedRunState()
        localSegments = null
        localSegmentWarnings = emptyList()
        cachedSegments = null
        cachedTitle = null
        cachedAuthor = null
        idCardState = CardState.PENDING

        loadSegmentsButton.text = getString(R.string.file_name_with_icon, fileName)
        setStatus(getString(R.string.segments_shared_parsing, fileName))
        updateCards()
        loadLocalSegments(uri, pendingVideoInfo?.durationSec)
    }

    private fun setIdInputProgrammatically(value: String) {
        suppressIdTextWatcher = true
        idInput.setText(value)
        suppressIdTextWatcher = false
    }

    private fun clearLocalSegmentSource() {
        // Release persisted access when the TXT/JSON was selected in-app.
        // Share-intent URIs may not have persistable grants; ignore that.
        localSegmentFileUri?.let { uri ->
            runCatching {
                contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }

        localSegmentFileUri = null
        localSegmentFileName = null
        localSegments = null
        localSegmentWarnings = emptyList()
        localSegmentText = null
        localSegmentsAwaitingDuration = false
        localSegmentsResolvedDurationSec = null
        loadSegmentsButton.text = getString(R.string.load_txt_json_segments)

        cachedSegments = null
        currentSegments = emptyList()
        invalidSegmentIndexes.clear()
        hasManualSegmentEdits = false
        selectedSegmentIndexes.clear()
        segmentCheckboxes.clear()
        segmentCategoryContainer.removeAllViews()
        segmentListContainer.removeAllViews()
    }

    private fun clearYouTubeIdSource() {
        setIdInputProgrammatically("")
        pendingSegmentFetchId = null
        segmentFetchHandler.removeCallbacksAndMessages(null)
        lastFetchedId = ""
        cachedSegments = null
        cachedTitle = null
        cachedAuthor = null
        cachedPlatform = null
        cachedMediaSource = null
        idCardState = CardState.PENDING

        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            remove(keyLastVideoId)
            remove(keyLastVideoIdTs)
            remove(keyLastSourcePlatform)
            remove(keyLastSourceExternalId)
            remove(keyLastSourceIdentifierKind)
            remove(keyLastSourceCanonicalUrl)
            remove(keyLastSourceTs)
        }
    }

    private fun isAudioOnlyContainer(uri: Uri?): Boolean {
        if (uri == null) return false

        val mime = runCatching { contentResolver.getType(uri) }
            .getOrNull()
            ?.lowercase()

        val audioMimePrefixes = listOf(
            "audio/mpeg",
            "audio/mp3",
            "audio/mp4",
            "audio/x-m4a",
            "audio/m4a",
            "audio/aac",
            "audio/opus",
            "audio/ogg",
            "audio/vorbis",
            "audio/flac",
            "audio/x-flac",
            "audio/wav",
            "audio/x-wav",
            "audio/x-aiff",
            "audio/aiff",
            "audio/x-ms-wma",
            "audio/amr",
            "audio/x-caf"
        )

        if (mime != null && audioMimePrefixes.any { mime.startsWith(it) }) {
            return true
        }

        val extension = uri.lastPathSegment
            ?.substringAfterLast('.', "")
            ?.lowercase()

        return extension in setOf(
            "mp3",
            "m4a",
            "m4b",
            "m4r",
            "aac",
            "opus",
            "oga",
            "ogg",
            "wav",
            "flac",
            "alac",
            "aiff",
            "aif",
            "wma",
            "amr",
            "caf"
        )
    }

    private fun isAudioOnlyJob(
        uri: Uri?,
        info: FFProbeInspector.VideoInfo?
    ): Boolean {
        val videoCodec = info?.videoCodec?.trim()?.lowercase()
        val audioCodec = info?.audioCodec?.trim()?.lowercase()

        val hasAudio = !audioCodec.isNullOrBlank() && audioCodec != "unknown"
        val hasVideo = !videoCodec.isNullOrBlank() && videoCodec != "unknown"

        // FFprobe is authoritative when it finds both usable streams. Do not
        // let a container/URI heuristic force a video+audio file into
        // permanent Audio-only mode.
        if (hasVideo && hasAudio) return false

        if (isAudioOnlyContainer(uri)) return true

        if (info == null) return false

        if (hasAudio) return true

        val extension = uri?.lastPathSegment
            ?.substringAfterLast('.', "")
            ?.lowercase()

        val isMp3 = extension == "mp3" ||
                info.summaryLine.contains("mp3", ignoreCase = true)

        return isMp3 && videoCodec == "mjpeg"
    }

    private fun updateStreamSelectionAvailability() {
        val info = pendingVideoInfo

        val audioOnly = isAudioOnlyJob(pendingUri, info)

        val videoCodec = info?.videoCodec?.trim()?.lowercase()
        val audioCodec = info?.audioCodec?.trim()?.lowercase()

        val hasAudio = !audioCodec.isNullOrBlank() && audioCodec != "unknown"
        val hasVideo = !audioOnly &&
                !videoCodec.isNullOrBlank() &&
                videoCodec != "unknown"

        val videoOnly = hasVideo && !hasAudio

        DiagLog.append(
            "StreamUI",
            "videoCodec=$videoCodec audioCodec=$audioCodec " +
                    "hasVideo=$hasVideo hasAudio=$hasAudio " +
                    "audioOnly=$audioOnly videoOnly=$videoOnly"
        )

        applyStreamAwareUiState(
            audioOnly = audioOnly,
            hasVideo = hasVideo,
            hasAudio = hasAudio,
            videoOnly = videoOnly
        )
    }


    private fun applyStreamAwareUiState(
        hasVideo: Boolean,
        hasAudio: Boolean,
        audioOnly: Boolean,
        videoOnly: Boolean
    ) {
        val processingActive = ProcessingService.isProcessingActive
        // A successful FFprobe inspection is the authoritative condition for
        // enabling output controls. File-card state can be updated separately
        // and must not prevent otherwise valid media from being configured.
        val mediaLoaded = pendingVideoInfo != null

        fun setFormState(views: List<View>, enabled: Boolean) {
            fun apply(view: View) {
                view.isEnabled = enabled
                view.alpha = if (enabled) 1f else 0.35f

                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) {
                        apply(view.getChildAt(index))
                    }
                }
            }

            views.forEach(::apply)
        }

        fun row(view: View): View = view.parent as View

        fun commonAncestor(a: View, b: View): ViewGroup? {
            var left: View? = a
            while (left != null) {
                var right: View? = b
                while (right != null) {
                    if (left === right) return left as? ViewGroup
                    right = right.parent as? View
                }
                left = left.parent as? View
            }
            return null
        }

        commonAncestor(
            row(videoSectionSpinner),
            row(audioSectionSpinner)
        ) ?: return

        // Preset is managed separately below. The generic stream-state
        // recursion must not re-enable it after the encoder-specific
        // gray-out has been applied.
        val videoViews = listOf(
            row(videoSectionSpinner),
            videoInputInfoView,
            row(videoCodecSpinner),
            row(containerSpinner),
            row(qualityModeSpinner),
            row(crfSpinner),
            row(cqSpinner),
            row(bitrateInput),
            row(bitratePresetSpinner),
            row(frameRateSpinner),
            row(resolutionSpinner)
        )

        val audioViews = listOf(
            row(audioSectionSpinner),
            audioInputInfoView,
            row(audioCodecSpinner),
            row(audioContainerSpinner),
            row(audioSampleRateSpinner),
            row(audioBitrateInput),
            row(audioBitratePresetSpinner)
        )

        val streamChoiceForced = audioOnly || videoOnly

        // Until ffprobe has inspected the media, do not let the user select a
        // stream mode. Content URIs often hide the real file extension, so an
        // audio-only file cannot be identified reliably before inspection.
        val inspectionPending = pendingVideoInfo == null && !audioOnly
        val streamControlsEnabled =
            !processingActive && !streamChoiceForced && !inspectionPending

        // TEMPORARY DIAGNOSTIC: identify why output forms remain disabled.
//        val gateMessage = buildString {
//            append("Form gate: ")
//            append("mediaLoaded=$mediaLoaded, ")
//            append("hasVideo=$hasVideo, ")
//            append("hasAudio=$hasAudio, ")
//            append("processingActive=$processingActive, ")
//            append("audioOnly=$audioOnly, ")
//            append("videoOnly=$videoOnly, ")
//            append("manualStream=$manualStreamSelection, ")
//            append("videoCodec=${pendingVideoInfo?.videoCodec}, ")
//            append("audioCodec=${pendingVideoInfo?.audioCodec}")
//        }
//        DiagLog.append("FormGate", gateMessage)
//        setStatus(gateMessage)

        radioKeepBoth.isEnabled = streamControlsEnabled
        radioAudioOnly.isEnabled = streamControlsEnabled
        radioVideoOnly.isEnabled = streamControlsEnabled

        suppressStreamCallbacks = true

        if (audioOnly) {
            streamOptionsLabel.text =
                getString(R.string.output_streams_audio_only_unavailable)
            manualStreamSelection = StreamSelection.AUDIO_ONLY
            streamSelectionForced = true
            streamGroup.check(radioAudioOnly.id)
        } else if (videoOnly) {
            streamOptionsLabel.text =
                getString(R.string.output_streams_video_only_unavailable)
            manualStreamSelection = StreamSelection.VIDEO_ONLY
            streamSelectionForced = true
            streamGroup.check(radioVideoOnly.id)
        } else if (inspectionPending) {
            streamOptionsLabel.text = getString(R.string.output_streams_detecting)

            when (manualStreamSelection) {
                StreamSelection.AUDIO_ONLY -> streamGroup.check(radioAudioOnly.id)
                StreamSelection.VIDEO_ONLY -> streamGroup.check(radioVideoOnly.id)
                StreamSelection.BOTH -> streamGroup.check(radioKeepBoth.id)
            }
        } else {
            streamOptionsLabel.text = getString(R.string.output_streams_both)

            // A prior audio-only or video-only file may have forced the stream
            // selection. Restore the normal default when the newly loaded file
            // supports both streams; afterward, preserve explicit user choice.
            if (streamSelectionForced) {
                manualStreamSelection = StreamSelection.BOTH
                streamSelectionForced = false
            }

            when (manualStreamSelection) {
                StreamSelection.AUDIO_ONLY -> streamGroup.check(radioAudioOnly.id)
                StreamSelection.VIDEO_ONLY -> streamGroup.check(radioVideoOnly.id)
                StreamSelection.BOTH -> streamGroup.check(radioKeepBoth.id)
            }
        }

        suppressStreamCallbacks = false

        val selectedAudioOnly = audioOnly ||
                (!videoOnly && manualStreamSelection == StreamSelection.AUDIO_ONLY)

        val selectedVideoOnly = videoOnly ||
                (!audioOnly && manualStreamSelection == StreamSelection.VIDEO_ONLY)

        // Do not reparent or reorder forms. The original layout already places
        // Video before Audio. Hiding the irrelevant Video form for a strict
        // audio file removes the buffer naturally and avoids orphaned rows.
        if (selectedAudioOnly) {
            videoViews.forEach { it.visibility = View.GONE }
            audioViews.forEach { it.visibility = View.VISIBLE }

            setFormState(audioViews, mediaLoaded && hasAudio && !processingActive)
            setFormState(videoViews, false)
        } else {
            videoViews.forEach { it.visibility = View.VISIBLE }
            audioViews.forEach { it.visibility = View.VISIBLE }

            if (selectedVideoOnly) {
                setFormState(videoViews, mediaLoaded && hasVideo && !processingActive)
                setFormState(audioViews, false)
            } else {
                setFormState(videoViews, mediaLoaded && hasVideo && !processingActive)
                setFormState(audioViews, mediaLoaded && hasAudio && !processingActive)
            }
        }

        // Preset is meaningful only for libx264/libx265 in SW-Accurate.
        // Apply the same disabled-state technique to both its row and control,
        // after the generic stream-state recursion has completed.
        val presetRow = row(presetSpinner)
        val presetEnabled = mediaLoaded &&
                hasVideo &&
                !processingActive &&
                presetControlAvailable

        presetRow.isEnabled = presetEnabled
        presetRow.alpha = if (presetEnabled) 1f else 0.35f
        presetSpinner.isEnabled = presetEnabled
        presetSpinner.alpha = if (presetEnabled) 1f else 0.35f

        // The Audio container is meaningful only when the output is audio-only.
        // It must remain disabled for Keep-both and Video-only jobs.
        val audioContainerEnabled = selectedAudioOnly && !processingActive
        audioContainerSpinner.isEnabled = audioContainerEnabled
        audioContainerSpinner.alpha = if (audioContainerEnabled) 1f else 0.35f

        if (radioFast.isChecked) {
            // Disable the controls themselves. Disabling only the parent row
            // leaves Spinners and EditTexts interactive.
            listOf(
                videoSectionSpinner,
                audioSectionSpinner,
                videoCodecSpinner,
                audioCodecSpinner,
                qualityModeSpinner,
                crfSpinner,
                cqSpinner,
                bitrateInput,
                bitratePresetSpinner,
                presetSpinner,
                frameRateSpinner,
                resolutionSpinner,
                audioSampleRateSpinner,
                audioBitrateInput,
                audioBitratePresetSpinner
            ).forEach { control ->
                control.isEnabled = false
                control.alpha = 0.35f
            }

            listOf(
                row(videoSectionSpinner),
                row(audioSectionSpinner),
                row(videoCodecSpinner),
                row(qualityModeSpinner),
                row(crfSpinner),
                row(cqSpinner),
                row(bitrateInput),
                row(bitratePresetSpinner),
                row(presetSpinner),
                row(frameRateSpinner),
                row(resolutionSpinner),
                row(audioSampleRateSpinner),
                row(audioBitrateInput),
                row(audioBitratePresetSpinner)
            ).forEach { view ->
                view.isEnabled = false
                view.alpha = 0.35f
            }

            // Container remains user-selectable in Fast mode.
            containerSpinner.isEnabled =
                mediaLoaded && hasVideo && !processingActive
            containerSpinner.alpha =
                if (containerSpinner.isEnabled) 1f else 0.35f

            // Audio container remains selectable for Fast audio-only jobs.
            audioContainerSpinner.isEnabled =
                selectedAudioOnly && mediaLoaded && hasAudio && !processingActive
            audioContainerSpinner.alpha =
                if (audioContainerSpinner.isEnabled) 1f else 0.35f
        }
    }

    private fun startProcessing(uri: Uri, videoId: String) {
        if (rejectIfBusy(source = "startProcessing")) return

        if (pendingVideoInfo == null) {
            setStatus("Media inspection failed or is still in progress.")
            return
        }

        if (!canReadUri(uri)) {
            pendingUri = null
            fileCardState = CardState.PENDING
            runOnUiThread {
                fileCardLabel.text = getString(R.string.no_file_selected)
                browseFileButton.text = getString(R.string.browse_video_file)
                setStatus(getString(R.string.file_access_expired))
                updateCards()
            }
            return
        }

        val outputFolderUri = getSharedPreferences(prefsName, MODE_PRIVATE)
            .getString(keyOutputFolderUri, null)
        val frameAccurate = radioSwAccurate.isChecked
        val removeSegments = processWithoutSegmentsCheckBox.isChecked
        val streamSelection = when {
            radioAudioOnly.isChecked -> StreamSelection.AUDIO_ONLY
            radioVideoOnly.isChecked -> StreamSelection.VIDEO_ONLY
            else -> StreamSelection.BOTH
        }
        val activeFileName = runCatching { FileResolver.getDisplayName(this, uri) }
            .getOrElse { uri.lastPathSegment ?: "file" }
        cachedFileName = activeFileName
        saveActiveProcessingSnapshot(
            videoId = videoId,
            uri = uri,
            fileName = activeFileName,
            title = cachedTitle,
            author = cachedAuthor
        )

        clearCompletedRunState()
        setProcessingUi(active = true)
        DiagLog.clear()
        logButton.text = getString(R.string.show_diagnostic_log)
        logButton.visibility = View.GONE
        saveLogButton.visibility = View.GONE
        logView.text = ""
        logView.visibility = View.GONE
        val videoHeader = when {
            cachedPlatform == "youtube" && cachedTitle != null && cachedAuthor != null ->
                getString(
                    R.string.video_title_author_platform,
                    cachedTitle,
                    cachedAuthor,
                    "YouTube"
                )

            cachedPlatform == "youtube" && cachedTitle != null ->
                getString(R.string.video_title_platform, cachedTitle, "YouTube")

            cachedTitle == null -> ""
            cachedAuthor == null -> getString(R.string.video_title_only, cachedTitle)
            else -> getString(R.string.video_title_author, cachedTitle, cachedAuthor)
        }
        val operation = buildString {
            if (removeSegments) {
                append(
                    getString(
                        when {
                            localSegments != null &&
                                    (cachedPlatform == "rumble" || cachedPlatform == "spotify") ->
                                R.string.megacut_removal

                            localSegments != null -> R.string.local_segment_removal

                            else -> R.string.sponsorblock_removal
                        }
                    )
                )
            }
            when (streamSelection) {
                StreamSelection.AUDIO_ONLY -> append(
                    getString(
                        if (removeSegments) {
                            R.string.audio_extraction_suffix
                        } else {
                            R.string.audio_extraction
                        }
                    )
                )

                StreamSelection.VIDEO_ONLY -> append(
                    getString(
                        if (removeSegments) {
                            R.string.video_extraction_suffix
                        } else {
                            R.string.video_extraction
                        }
                    )
                )

                StreamSelection.BOTH -> if (!removeSegments) {
                    append(getString(R.string.media_processing))
                }
            }
        }
        val modeLabel = getString(
            when {
                radioHwAccurate.isChecked -> R.string.hw_accurate_mode
                radioSwAccurate.isChecked -> R.string.sw_accurate_mode
                else -> R.string.fast_mode
            }
        )
        val processingHeader = cachedFileName
            ?.takeIf { it.isNotBlank() }
            ?.let { getString(R.string.file_name_with_icon, it) }
            ?: videoHeader

        val message = "$processingHeader\n\n" +
            getString(R.string.starting_job, "", operation, modeLabel)

        setStatus(message)

        val serviceIntent = Intent(this, ProcessingService::class.java).apply {
            action = ProcessingService.ACTION_PROCESS
            putExtra(ProcessingService.EXTRA_URI, uri.toString())
            putExtra(ProcessingService.EXTRA_VIDEO_ID, videoId)
            putExtra(ProcessingService.EXTRA_FRAME_ACCURATE, frameAccurate)
            putStringArrayListExtra(
                ProcessingService.EXTRA_CATEGORIES,
                ArrayList(selectedCategories())
            )
            putExtra(ProcessingService.EXTRA_HW_ACCURATE, radioHwAccurate.isChecked)
            putExtra(ProcessingService.EXTRA_REMOVE_SEGMENTS, removeSegments)
            putExtra(ProcessingService.EXTRA_STREAM_SELECTION, streamSelection.name)
            putExtra(
                ProcessingService.EXTRA_INPUT_SUMMARY,
                pendingVideoInfo?.summaryLine ?: "unknown"
            )
            putExtra(
                ProcessingService.EXTRA_SEGMENT_SOURCE_LABEL,
                segmentSourceLabel(videoId)
            )

            if (removeSegments) {
                // Serialize exactly the checked visible segments. The service
                // processes this payload directly, avoiding any mismatch
                // between UI indexes, category filtering, and source lists.
                val selectedVisibleSegments = currentSegments
                    .filterIndexed { index, _ -> index in selectedSegmentIndexes }

                if (selectedVisibleSegments.isNotEmpty()) {
                    putExtra(
                        ProcessingService.EXTRA_LOCAL_SEGMENTS_JSON,
                        localSegmentsJson(selectedVisibleSegments)
                    )
                } else if (localSegments != null) {
                    putExtra(
                        ProcessingService.EXTRA_LOCAL_SEGMENTS_JSON,
                        localSegmentsJson()
                    )
                }

                // Checkbox indexes are meaningful only for the SponsorBlock
                // branch. The local/manual JSON payload already contains exactly
                // the selected visible segments, so sending indexes too would
                // apply selection twice.
                if (selectedVisibleSegments.isEmpty() && localSegments == null) {
                    putExtra(
                        ProcessingService.EXTRA_SELECTED_SEGMENT_INDEXES,
                        selectedSegmentIndexes.toIntArray()
                    )
                }
            }
            putExtra(
                ProcessingService.EXTRA_OUTPUT_PREFERENCES_JSON,
                currentOutputPreferences().toJson()
            )
            if (outputFolderUri != null) putExtra(
                ProcessingService.EXTRA_OUTPUT_FOLDER_URI,
                outputFolderUri
            )
        }

        // Claim the single processing slot synchronously on the UI thread
        // before the service is started, so no later refresh or tap can start
        // a second job while this one is pending.
        val jobId = ProcessingService.claimJob()
        if (jobId == null) {
            rejectIfBusy(source = "startProcessing claim")
            return
        }
        serviceIntent.putExtra(ProcessingService.EXTRA_JOB_ID, jobId)
        try {
            startForegroundService(serviceIntent)
            Log.i("ProcessingJob", "Start requested: job=$jobId uri=$uri")
            DiagLog.append("Job", "Start requested: job=$jobId")
        } catch (e: Exception) {
            Log.e("ProcessingJob", "Start failed: job=$jobId", e)
            ProcessingService.releaseJob(jobId, "service start failed")
            clearActiveProcessingSnapshot()
            setProcessingUi(active = false)
            setStatus("Failed: could not start processing (${e.message ?: e.javaClass.simpleName})")
        }
    }

    /** Grey out / restore all interactive controls during processing. */

    private fun setSegmentEditingLocked(locked: Boolean) {
        segmentEditingLocked = locked
        applySegmentEditingState()
    }

    private fun applySegmentEditingState() {
        val enabled = !segmentEditingLocked
        val alpha = if (enabled) 1f else 0.45f

        segmentListContainer.alpha = alpha
        segmentCategoryContainer.alpha = alpha

        setViewTreeEnabled(segmentListContainer, enabled)
        setViewTreeEnabled(segmentCategoryContainer, enabled)
    }

    private fun setViewTreeEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                setViewTreeEnabled(view.getChildAt(index), enabled)
            }
        }
    }

    private fun setProcessingUi(active: Boolean) {
        setSegmentEditingLocked(active)
        runOnUiThread {
            // Keep screen on while processing, release when done
            if (active) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val controls = listOf(
                retryButton, browseFileButton, openPlayerButton,
                pickFolderButton, idInput, radioFast, radioSwAccurate, radioHwAccurate,
                radioKeepBoth, radioAudioOnly, radioVideoOnly,
                processWithoutSegmentsCheckBox, audioBitrateInput,
                audioBitratePresetSpinner,
                videoSectionSpinner, audioSectionSpinner,
                containerSpinner, videoCodecSpinner, audioCodecSpinner,
                audioContainerSpinner,
                qualityModeSpinner, crfSpinner, cqSpinner,
                bitrateInput, bitratePresetSpinner,
                frameRateSpinner, resolutionSpinner, audioSampleRateSpinner
            ) +
                    categoryCheckboxes.values.toList()
            for (v in controls) {
                v.isEnabled = !active
                v.alpha = if (active) 0.35f else 1f
            }

            // Preset is meaningful only for libx264/libx265 in SW-Accurate.
            // Do not let the generic processing-state loop re-enable it for
            // MPEG-4 Part 2 or MediaCodec encoders.
            presetSpinner.isEnabled = !active && presetControlAvailable
            presetSpinner.alpha = if (presetSpinner.isEnabled) 1f else 0.35f
            cancelButton.visibility = if (active) View.VISIBLE else View.GONE
            cancelButton.isEnabled = active
            cancelButton.alpha = 1f
            cancelButton.text = getString(R.string.cancel_job)
            progressBar.visibility = if (active) View.VISIBLE else View.GONE
            loadSegmentsButton.isEnabled = !active
            loadSegmentsButton.alpha = if (active) 0.5f else 1f
            addSegmentButton.isEnabled = !active
            addSegmentButton.alpha = if (active) 0.45f else 1f
            if (!active) {
                progressBar.progress = 0
                // Re-enable controls; retryButton state managed by updateCards()
                updateCards()
                updateStreamSelectionAvailability()
            }
        }
    }

    /**
     * After a SponsorBlock fetch, enable/disable checkboxes based on what actually
     * exists for this video and show segment counts on each label.
     */
    private fun updateCategoryAvailability(segments: List<SponsorSegmentInfo>?) {
        runOnUiThread {
            detectedCategories = segments
                ?.map { it.category }
                ?.distinct()
                ?.sorted()
                ?: emptyList()
            renderDetectedCategories()
        }
    }

    private fun selectedCategories(): List<String> {
        return dynamicCategoryCheckboxes
            .filter { it.value.isChecked }
            .keys
            .toList()
            .sorted()
    }

    /**
     * Remembers the latest successfully identified source for seven-day cold-open restoration.
     * Segment availability is deliberately not part of this decision.
     */
    private fun saveMediaSource(source: MediaSource) {
        val now = System.currentTimeMillis()

        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            putString(keyLastSourcePlatform, source.platform)
            putString(keyLastSourceExternalId, source.externalId)
            putString(keyLastSourceIdentifierKind, source.identifierKind)
            putString(keyLastSourceCanonicalUrl, source.canonicalUrl)
            putLong(keyLastSourceTs, now)

            // Maintain legacy YouTube preferences for backward compatibility.
            if (source.platform == "youtube") {
                putString(keyLastVideoId, source.externalId)
                putLong(keyLastVideoIdTs, now)
            }
        }
    }

    private fun saveFileUri(uri: Uri, displayName: String) {
        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            putString(keyLastFileUri, uri.toString())
            putString(keyLastFileName, displayName)
        }
    }

    /** Restores last known file URI from prefs if pendingUri is still null. Shows it with a note. */
    private fun restoreLastFileUri() {
        DiagLog.append(
            "ColdOpen",
            "restoreLastFileUri entered pendingUri=$pendingUri"
        )
        if (pendingUri != null) {
            DiagLog.append("ColdOpen", "restoreLastFileUri: pendingUri already set; returning")
            return
        }
        val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
        val uriString = prefs.getString(keyLastFileUri, null)
        DiagLog.append(
            "ColdOpen",
            "restoreLastFileUri: savedUri=${uriString != null}"
        )
        if (uriString == null) return
        val fileName = prefs.getString(keyLastFileName, null) ?: "previous file"
        val uri = uriString.toUri()
        if (!canReadUri(uri)) {
            DiagLog.append("ColdOpen", "restoreLastFileUri: saved URI unreadable; clearing")
            prefs.edit {
                remove(keyLastFileUri)
                remove(keyLastFileName)
            }
            return
        }

        DiagLog.append("ColdOpen", "restoreLastFileUri: saved URI readable; inspecting")
        pendingUri = uri
        fileCardState = CardState.OK
        runOnUiThread {
            fileCardLabel.text = getString(R.string.file_name_with_icon, fileName)
            browseFileButton.text = getString(R.string.change_file)
            updateCards()
        }

        inspectSelectedUri(uri)
    }

    /** Returns true if the URI is an image (e.g. share-sheet preview JPG) — should be ignored as a file input. */
    private fun isImageUri(uri: Uri): Boolean {
        val mimeType = contentResolver.getType(uri) ?: return false
        return mimeType.startsWith("image/")
    }

    private fun extractIdFromIntent(intent: Intent, uri: Uri): String {
        val candidates = listOfNotNull(
            intent.getStringExtra(Intent.EXTRA_TEXT),
            intent.getStringExtra(Intent.EXTRA_SUBJECT),
            intent.getStringExtra(Intent.EXTRA_TITLE),
            intent.dataString,
            if (uri != Uri.EMPTY) uri.toString() else null,
            intent.clipData?.getItemAt(0)?.text?.toString(),
            intent.clipData?.getItemAt(0)?.uri?.toString()
        )
        for (candidate in candidates) {
            val id = extractId(candidate)
            if (id.isNotBlank()) return id
        }
        return ""
    }

    private fun extractIdFromClipboard(): String {
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        val clip = cm.primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        val text = clip.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        return extractId(text)
    }

    private fun extractId(text: String): String {
        if (text.isBlank()) return ""
        val decoded = Uri.decode(text)
        val patterns = listOf(
            Regex("[?&]v=([a-zA-Z0-9_-]{11})"),
            Regex("youtu\\.be/([a-zA-Z0-9_-]{11})"),
            Regex("youtube\\.com/shorts/([a-zA-Z0-9_-]{11})"),
            Regex("youtube\\.com/live/([a-zA-Z0-9_-]{11})"),
            Regex("youtube\\.com/embed/([a-zA-Z0-9_-]{11})")
        )
        for (pattern in patterns) {
            val match = pattern.find(decoded)
            if (match != null) return match.groupValues[1]
        }

        return ""
    }

    /** Fetch SponsorBlock segments for [videoId] in background; update UI when done. */
    private fun fetchSegmentsForId(
        videoId: String,
        force: Boolean = false,
        replaceLocalSourceOnSuccess: Boolean = false
    ) {
        if (ProcessingService.isProcessingActive) return
        if (videoId.length != 11) return
        if (!force && videoId == lastFetchedId) return
        lastFetchedId = videoId
        clearCompletedRunState()

        // A local TXT/JSON source remains active until SponsorBlock returns a
        // successful, non-empty segment list for the entered ID.
        cachedSegments = null
        cachedTitle = null
        cachedAuthor = null
        runOnUiThread {
            modeHintView.visibility = View.GONE
            highlightRadio(radioFast, false)
            highlightRadio(radioSwAccurate, false)
            idCardState = CardState.CHECKING
            updateCards()
        }
        runOnUiThread {
            retryButton.isEnabled = false
            retryButton.alpha = 0.5f
            retryButton.text = getString(R.string.checking_sponsorblock)
        }
        Thread {
            // Fetch title and segments in parallel
            var title: String? = null
            var author: String? = null
            try {
                val url =
                    java.net.URL("https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$videoId&format=json")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                if (conn.responseCode == 200) {
                    val json = org.json.JSONObject(conn.inputStream.bufferedReader().readText())
                    title = json.optString("title").ifBlank { null }
                    author = json.optString("author_name").ifBlank { null }
                }
            } catch (e: Exception) {
                Log.w(tag, "oEmbed title fetch failed: ${e.message}")
            }

            val segments = try {
                SponsorBlockClient().fetchRich(
                    videoId,
                    listOf(
                        "sponsor", "selfpromo", "interaction", "intro", "outro",
                        "preview", "filler", "music_offtopic", "poi_highlight",
                        "exclusive_access", "chapter"
                    )
                )
            } catch (e: Exception) {
                Log.w(tag, "Segment pre-fetch failed: ${e.message}")
                null
            }

            // A successful title lookup or SponsorBlock response identifies the source.
            // An empty segment list is still a successful lookup.
            if (title != null || segments != null) {
                saveMediaSource(
                    MediaSource(
                        platform = "youtube",
                        externalId = videoId,
                        canonicalUrl = "https://www.youtube.com/watch?v=$videoId",
                        identifierKind = "youtube"
                    )
                )
            }

            // Only a direct user ID edit that produces a successful, non-empty
            // SponsorBlock response replaces a local TXT/JSON source. Automatic
            // fetches triggered by media or URL shares always preserve it.
            val sponsorBlockSourceReady =
                replaceLocalSourceOnSuccess &&
                        !segments.isNullOrEmpty()

            cachedSegments = segments
            cachedTitle = title
            cachedAuthor = author

            runOnUiThread {
                if (sponsorBlockSourceReady) {
                    clearLocalSegmentSource()
                }

                updateCategoryAvailability(segments)
                idCardState = when {
                    segments == null -> CardState.ERROR
                    segments.isEmpty() -> CardState.ERROR
                    else -> CardState.OK
                }
                applySegmentUiState(videoId, segments, title, author)
                updateCards()
                applyModeRecommendation()
            }
        }.start()
    }

    private data class MediaLookupResult(
        val source: MediaSource,
        val title: String?,
        val author: String?,
        val platform: String,
        val segments: List<SponsorSegmentInfo>,
        val variants: List<MegaCutVariant> = emptyList()
    )

    private fun sourceIdentifierKey(source: MediaSource): String {
        return "${source.platform}:${source.identifierKind}:${source.externalId}"
    }

    private fun fetchSegmentsForMediaSource(
        source: MediaSource,
        force: Boolean = false,
        replaceLocalSourceOnSuccess: Boolean = false
    ) {
        if (ProcessingService.isProcessingActive) return

        val fetchKey = sourceIdentifierKey(source)
        if (!force && fetchKey == lastFetchedId) return

        // Each user-initiated lookup supersedes any older background lookup.
        // This prevents a delayed cold-open restoration result from replacing
        // a newer successful Rumble/Spotify/MuxCut result.
        val lookupGeneration = ++mediaLookupGeneration
        activeMediaLookupKey = fetchKey
        lastFetchedId = fetchKey
        clearCompletedRunState()

        cachedSegments = null
        cachedTitle = null
        cachedAuthor = null
        cachedPlatform = null
        cachedMediaSource = source

        runOnUiThread {
            modeHintView.visibility = View.GONE
            highlightRadio(radioFast, false)
            highlightRadio(radioSwAccurate, false)
            idCardState = CardState.CHECKING
            updateCards()

            activeMegaCutLookup = null
            resetMegaCutVariantUi()

            retryButton.isEnabled = false
            retryButton.alpha = 0.5f
            retryButton.text = getString(R.string.checking_segments)
        }

        Thread {
            val result = resolveMediaSourceSegments(source)

            runOnUiThread {
                // A newer lookup supersedes this one.
                if (lookupGeneration != mediaLookupGeneration) {
                    return@runOnUiThread
                }

                if (activeMediaLookupKey == fetchKey) {
                    activeMediaLookupKey = null
                }

                // Non-null means platform identification succeeded.
                // Save even when SponsorBlock/MuxCut returned no segments.
                if (result != null) {
                    saveMediaSource(result.source)
                }

                if (replaceLocalSourceOnSuccess) {
                    clearLocalSegmentSource()
                }

                if (result == null) {
                    cachedSegments = null
                    cachedTitle = null
                    cachedAuthor = null
                    cachedPlatform = null
                    localSegments = null
                    idCardState = CardState.ERROR

                    applySegmentUiState(
                        videoId = source.externalId,
                        segments = null,
                        title = null,
                        author = null,
                        platform = source.platform
                    )

                    if (source.platform != "youtube") {
                        statusView.text = getString(
                            R.string.no_media_source_found,
                            source.externalId
                        )
                    }

                    updateCards()
                    applyModeRecommendation()
                    return@runOnUiThread
                }

                val segments = result.segments

                cachedSegments = segments
                cachedTitle = result.title
                cachedAuthor = result.author
                cachedPlatform = result.platform
                activeMegaCutLookup = result
                applyMegaCutVariantChoices(result)

                // A successful source lookup with no MegaCut segments is not an
                // ID failure. Keep the file card authoritative: the user may
                // still process the loaded media without segmentation.
                idCardState = CardState.OK

                if (segments.isEmpty()) {
                    // The platform oEmbed lookup succeeded, so the source is
                    // known to exist. MegaCut simply has no usable segment set.
                    localSegments = null
                    renderSegmentList(emptyList())
                    updateCategoryAvailability(emptyList())

                    val titleLine = when {
                        result.title == null -> ""
                        result.author == null ->
                            getString(
                                R.string.video_title_platform,
                                result.title,
                                result.platform
                            )

                        else ->
                            getString(
                                R.string.video_title_author_platform,
                                result.title,
                                result.author,
                                result.platform
                            )
                    }

                    statusView.text = getString(
                        R.string.status_with_title,
                        titleLine,
                        getString(R.string.verified_source_no_segments)
                    )

                    updateCards()
                    applyModeRecommendation()
                    return@runOnUiThread
                }

                // MegaCut segments use the existing local-segment processing
                // route. This sends the user's selected visible segments to
                // ProcessingService and avoids a second MegaCut query there.
                localSegments = segments

                updateCategoryAvailability(segments)
                applySegmentUiState(
                    videoId = source.externalId,
                    segments = segments,
                    title = result.title,
                    author = result.author,
                    platform = result.platform
                )
                updateCards()
                applyModeRecommendation()
            }
        }.start()
    }

    private fun attachDateMask(editor: EditText) {
        var suppressUpdate = false
        var targetDigitIndex = 0

        fun formattedDate(digits: String): String {
            if (digits.isEmpty()) return ""

            val padded = digits.padEnd(8, '0')

            return "${padded.substring(0, 4)}-" +
                    "${padded.substring(4, 6)}-" +
                    padded.substring(6, 8)
        }

        fun displayPosition(digitIndex: Int): Int {
            return when {
                digitIndex <= 3 -> digitIndex
                digitIndex <= 5 -> digitIndex + 1
                else -> digitIndex + 2
            }.coerceIn(0, 10)
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {
                val selection = editor.selectionStart.coerceAtLeast(0)
                val text = s?.toString().orEmpty()
                val digitsBefore = text.take(selection).count { it.isDigit() }

                targetDigitIndex = if (after > 0) {
                    digitsBefore + after
                } else {
                    digitsBefore
                }
            }

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {}

            override fun afterTextChanged(editable: Editable?) {
                if (suppressUpdate) return

                val current = editable ?: return
                val digits = current.toString()
                    .filter { it.isDigit() }
                    .take(8)
                val formatted = formattedDate(digits)

                if (formatted != current.toString()) {
                    suppressUpdate = true
                    current.replace(0, current.length, formatted)
                    suppressUpdate = false
                }

                val cursor = if (digits.isEmpty()) {
                    0
                } else {
                    displayPosition(
                        targetDigitIndex.coerceIn(0, digits.length)
                    )
                }

                editor.setSelection(cursor)
            }
        }

        editor.apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            isSingleLine = true

            val existingDigits = text.toString()
                .filter { it.isDigit() }
                .take(8)

            text = Editable.Factory.getInstance().newEditable(
                formattedDate(existingDigits)
            )
            addTextChangedListener(watcher)
        }
    }

    private fun isValidDatabaseDate(value: String): Boolean {
        return try {
            val formatter = java.text.SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
            ).apply {
                isLenient = false
            }

            formatter.parse(value)?.let {
                formatter.format(it) == value
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun goToDatabasePage(page: Int) {
        val targetPage = page.coerceAtLeast(0)

        databaseCurrentPage = targetPage
        databaseNextOffset = targetPage * 20

        loadDatabasePage()
    }

    private fun loadDatabasePage() {
        if (databaseIsLoading) return

        databaseIsLoading = true
        databasePreviousPageButton.isEnabled = false
        databaseNextPageButton.isEnabled = false

        val requestedOffset = databaseNextOffset

        databaseResultsContainer.removeAllViews()
        databaseStatusView.text = getString(R.string.database_loading)

        val searchQuery = databaseSearchInput.text?.toString()?.trim().orEmpty()

        val platformChoice = when (databasePlatformSpinner.selectedItemPosition) {
            1 -> "rumble"
            2 -> "spotify"
            else -> ""
        }

        val variantChoice = databaseVariantSpinner.selectedItemPosition
            .takeIf { it > 0 }

        val dateFromChoice = databaseDateFromInput.text?.toString()
            ?.trim()
            ?.ifBlank { null }

        val dateToChoice = databaseDateToInput.text?.toString()
            ?.trim()
            ?.ifBlank { null }

        if (
            (dateFromChoice != null && !isValidDatabaseDate(dateFromChoice)) ||
            (dateToChoice != null && !isValidDatabaseDate(dateToChoice)) ||
            (dateFromChoice != null && dateToChoice != null &&
                dateFromChoice > dateToChoice)
        ) {
            Toast.makeText(
                this,
                "Please enter valid submission dates and ensure From is not after To.",
                Toast.LENGTH_LONG
            ).show()

            databaseIsLoading = false
            databasePreviousPageButton.isEnabled = databaseCurrentPage > 0
            databaseNextPageButton.isEnabled = databaseHasNextPage
            return
        }

        Thread {
            val response = megaCutClient.fetchRecentSegmentSummaries(
                limit = 20,
                offset = requestedOffset,
                query = searchQuery.ifBlank { null },
                platform = platformChoice.ifBlank { null },
                variant = variantChoice,
                submittedFrom = dateFromChoice,
                submittedTo = dateToChoice,
                onWaiting = { startColdStartWait(databaseStatusView) }
            )

            runOnUiThread {
                stopColdStartWait(databaseStatusView)
                databaseIsLoading = false

                if (response == null) {
                    if (requestedOffset == 0) {
                        databaseResultsContainer.removeAllViews()
                        databaseStatusView.text =
                            getString(R.string.database_load_failed)
                    }

                    databasePreviousPageButton.isEnabled = databaseCurrentPage > 0
                    databaseNextPageButton.isEnabled = databaseHasNextPage
                    return@runOnUiThread
                }

                val count = response.length()
                val density = resources.displayMetrics.density

                for (index in 0 until count) {
                    val item = response.optJSONObject(index) ?: continue

                    val title = item.optString("title").ifBlank { "Untitled entry" }
                    val platform = item.optString("platform").ifBlank { "unknown" }
                    val variant = item.optInt("variant", 0)
                    val segmentCount = item.optInt("segmentCount", 0)
                    val createdAt = item.optString("createdAt").ifBlank { "" }
                    val sourceUrl = item.optString("sourceUrl").ifBlank { "" }
                    val thumbnailUrl = item.optString("thumbnailUrl").ifBlank { "" }

                    val row = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(16, 12, 16, 16)
                        setBackgroundColor(0xFF22223A.toInt())
                        isClickable = true
                        setOnClickListener {
                            openDatabaseEntryInProcess(item)
                        }
                    }

                    val headerRow = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                    }

                    if (thumbnailUrl.isNotBlank()) {
                        val thumbnail = ImageView(this@MainActivity).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                (120 * density).toInt(),
                                (68 * density).toInt()
                            ).also {
                                it.rightMargin = (12 * density).toInt()
                            }
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            setBackgroundColor(0xFF333333.toInt())
                        }

                        headerRow.addView(thumbnail)
                        loadDatabaseThumbnail(thumbnailUrl, thumbnail)
                    }

                    val actionRow = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER
                    }

                    actionRow.addView(
                        Button(this@MainActivity).apply {
                            text = getString(R.string.database_open_link)
                            textSize = 12f
                            setCompoundDrawablesRelativeWithIntrinsicBounds(
                                android.R.drawable.ic_menu_send,
                                0,
                                0,
                                0
                            )
                            setOnClickListener {
                                openDatabaseSourceUrl(sourceUrl)
                            }
                        }
                    )

                    actionRow.addView(
                        Button(this@MainActivity).apply {
                            text = getString(R.string.database_share)
                            textSize = 12f
                            setCompoundDrawablesRelativeWithIntrinsicBounds(
                                android.R.drawable.ic_menu_share,
                                0,
                                0,
                                0
                            )
                            setOnClickListener {
                                shareDatabaseSourceUrl(sourceUrl)
                            }
                        }
                    )

                    headerRow.addView(
                        actionRow,
                        LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f
                        )
                    )

                    if (headerRow.isNotEmpty()) {
                        row.addView(headerRow)
                    }

                    row.addView(
                        TextView(this@MainActivity).apply {
                            text = title
                            textSize = 15f
                            setTextColor(0xFFFFFFFF.toInt())
                            setPadding(0, 8, 0, 0)
                            setOnClickListener {
                                openDatabaseEntryInProcess(item)
                            }
                        }
                    )

                    row.addView(
                        TextView(this@MainActivity).apply {
                            text = buildString {
                                append(platform.replaceFirstChar { it.uppercase() })
                                if (variant > 0) append(" · Variant $variant")
                                append(" · $segmentCount segment(s)")
                                if (createdAt.isNotBlank()) append(" · $createdAt")
                            }
                            textSize = 12f
                            setTextColor(0xFFCCCCCC.toInt())
                            setPadding(0, 4, 0, 0)
                            setOnClickListener {
                                openDatabaseEntryInProcess(item)
                            }
                        }
                    )

                    row.addView(
                        TextView(this@MainActivity).apply {
                            text = sourceUrl
                            textSize = 11f
                            setTextColor(0xFF99AABB.toInt())
                            setPadding(0, 4, 0, 0)
                            setOnClickListener {
                                openDatabaseEntryInProcess(item)
                            }
                        }
                    )

                    databaseResultsContainer.addView(
                        row,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, 0, (16 * density).toInt())
                        }
                    )
                }

                databaseCurrentPage = requestedOffset / 20
                databaseHasNextPage = count == 20

                databasePageLabel.text =
                    getString(R.string.database_page, databaseCurrentPage + 1)
                databasePreviousPageButton.isEnabled = databaseCurrentPage > 0
                databaseNextPageButton.isEnabled = databaseHasNextPage

                databaseStatusView.text = when {
                    databaseResultsContainer.isEmpty() ->
                        getString(R.string.database_no_entries)

                    databaseHasNextPage ->
                        getString(
                            R.string.database_page_status_has_more,
                            databaseCurrentPage + 1,
                            resources.getQuantityString(
                                R.plurals.database_entry_count,
                                databaseResultsContainer.childCount,
                                databaseResultsContainer.childCount
                            )
                        )

                    else ->
                        getString(
                            R.string.database_page_status_no_more,
                            databaseCurrentPage + 1,
                            resources.getQuantityString(
                                R.plurals.database_entry_count,
                                databaseResultsContainer.childCount,
                                databaseResultsContainer.childCount
                            )
                        )
                }
            }
        }.start()
    }

    private fun openDatabaseEntryInProcess(item: org.json.JSONObject) {
        val sourceUrl = item.optString("sourceUrl").ifBlank { "" }
        val externalId = item.optString("externalId").ifBlank { "" }
        val sourceText = sourceUrl.ifBlank { externalId }

        if (sourceText.isBlank()) {
            databaseStatusView.text =
                getString(R.string.database_entry_missing_source)
            return
        }

        val parsed = megaCutClient.parseMediaSource(sourceText)

        if (parsed == null) {
            databaseStatusView.text =
                getString(R.string.database_source_not_recognized)
            return
        }

        showProcessScreen?.invoke()
        setIdInputProgrammatically(sourceText)
        clearLocalSegmentSource()
        suppressLocalSegmentReloadOnce = true
        restoreLastFileUri()

        idCardState = CardState.CHECKING
        updateCards()

        val platformLabel = parsed.platform
            .replaceFirstChar { it.uppercase() }

        setStatus(
            "✓ $platformLabel source captured: ${parsed.externalId}\n\n" +
                    "Now browse to your downloaded media file."
        )

        fetchSegmentsForMediaSource(
            source = parsed,
            force = true,
            replaceLocalSourceOnSuccess = true
        )
    }

    private fun openDatabaseSourceUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "No browser available.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun shareDatabaseSourceUrl(url: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }

        startActivity(
            Intent.createChooser(
                sendIntent,
                "Share source link"
            )
        )
    }

    private fun loadDatabaseThumbnail(
        url: String,
        imageView: ImageView
    ) {
        Thread {
            val bitmap = try {
                val connection = java.net.URL(url).openConnection()
                        as java.net.HttpURLConnection

                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                connection.inputStream.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream)
                }
            } catch (e: Exception) {
                Log.w(tag, "Thumbnail load failed: ${e.message}")
                null
            }

            if (bitmap != null) {
                runOnUiThread {
                    imageView.setImageBitmap(bitmap)
                }
            }
        }.start()
    }

    private fun resolveMediaSourceSegments(source: MediaSource): MediaLookupResult? {
        return when (source.platform) {
            "youtube" -> fetchYouTubeCandidate(source)
            "unknown" -> fetchGenericFallbackSource(source)
            else -> fetchMegaCutSource(source)
        }
    }

    private fun fetchGenericFallbackSource(source: MediaSource): MediaLookupResult? {
        // Final fallback for input that matched no platform-specific pattern.
        //
        // First try the entire input as a Rumble embed ID:
        // https://rumble.com/embed/<input>/
        //
        // Then try it as a Spotify episode ID:
        // https://open.spotify.com/episode/<input>
        //
        // Platform oEmbed must succeed before MegaCut is queried. If neither
        // platform verifies the input, there is no matching supported source.
        val rumbleSource = source.copy(
            platform = "rumble",
            identifierKind = "rumble-embed",
            canonicalUrl = "https://rumble.com/embed/${source.externalId}/"
        )

        fetchMegaCutSource(rumbleSource)?.let { return it }

        val spotifySource = source.copy(
            platform = "spotify",
            identifierKind = "episode",
            canonicalUrl = "https://open.spotify.com/episode/${source.externalId}"
        )

        return fetchMegaCutSource(spotifySource)
    }

    private fun fetchYouTubeCandidate(source: MediaSource): MediaLookupResult? {
        if (source.platform != "youtube") return null

        return try {
            var title: String? = null
            var author: String? = null

            try {
                val url = java.net.URL(
                    "https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=${source.externalId}&format=json"
                )
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                if (connection.responseCode == 200) {
                    val json = org.json.JSONObject(
                        connection.inputStream.bufferedReader().readText()
                    )
                    title = json.optString("title").ifBlank { null }
                    author = json.optString("author_name").ifBlank { null }
                }
            } catch (e: Exception) {
                Log.w(tag, "YouTube oEmbed lookup failed: ${e.message}")
            }

            // If YouTube oEmbed did not verify the source, allow an ambiguous
            // bare-ID lookup to continue to Rumble/Spotify.
            if (title == null) return null

            val segments = try {
                SponsorBlockClient().fetchRich(
                    source.externalId,
                    listOf(
                        "sponsor", "selfpromo", "interaction", "intro", "outro",
                        "preview", "filler", "music_offtopic", "poi_highlight",
                        "exclusive_access", "chapter"
                    )
                )
            } catch (e: Exception) {
                Log.w(tag, "SponsorBlock lookup failed: ${e.message}")
                emptyList()
            }

            MediaLookupResult(
                source = source,
                title = title,
                author = author,
                platform = "youtube",
                segments = segments
            )
        } catch (e: Exception) {
            Log.w(tag, "YouTube candidate lookup failed: ${e.message}")
            null
        }
    }

    private fun fetchMegaCutSource(source: MediaSource): MediaLookupResult? {
        if (source.platform == "youtube" || source.platform == "unknown") return null

        return try {
            // Platform oEmbed must succeed before MegaCut is queried. It proves
            // that the supplied Rumble/Spotify link is live and supplies the
            // canonical metadata used by the UI.
            val verificationUrl = when (source.identifierKind) {
                "rumble-embed" -> "https://rumble.com/embed/${source.externalId}/"
                else -> source.canonicalUrl
            }

            val verified = megaCutClient.verifyOEmbed(source, verificationUrl)
                ?: return null

            val oEmbedTitle = verified.optString("title").ifBlank { null }
            val oEmbedAuthor = verified.optString("author_name").ifBlank { null }

            // Retain an oEmbed-derived embed ID when one can be extracted.
            // This supports records where MegaCut's page and embed IDs differ.
            val oEmbedExternalId = Regex(
                "rumble\\.com/embed/(v[A-Za-z0-9]+)",
                RegexOption.IGNORE_CASE
            ).find(verified.optString("html").orEmpty())
                ?.groupValues
                ?.getOrNull(1)

            val effectiveSource = if (oEmbedExternalId != null) {
                source.copy(oEmbedExternalId = oEmbedExternalId)
            } else {
                source
            }

            // The oEmbed response has resolved the canonical Rumble embed ID.
            // Replace the preliminary page-identifier status before the
            // MegaCut variant/detail lookup continues.
            val resolvedIdentifier = oEmbedExternalId ?: source.externalId
            val resolvedSourceLabel = when (source.identifierKind) {
                "rumble-page" -> "Rumble source"
                else -> source.platform.replaceFirstChar { it.uppercase() }
            }

            runOnUiThread {
                setStatus(
                    "✓ $resolvedSourceLabel captured: $resolvedIdentifier\n\n" +
                            "Now browse to your downloaded media file."
                )
            }

            // MegaCut identifies a Rumble logical source by its embed ID.
            // For a Rumble page URL, oEmbed supplies that embed ID.
            val variantExternalId = oEmbedExternalId ?: source.externalId

            val variants = megaCutClient.fetchMegaCutVariants(
                platform = source.platform,
                externalId = variantExternalId,
                onWaiting = { startColdStartWait(statusView) }
            )

            val selectedVariant = variants.firstOrNull()
            val detail = selectedVariant?.id
                ?.takeIf { it.isNotBlank() }
                ?.let {
                    megaCutClient.fetchSegmentSetDetail(
                        id = it,
                        onWaiting = { startColdStartWait(statusView) }
                    )
                }

            stopColdStartWait(statusView)

            MediaLookupResult(
                source = effectiveSource,
                title = detail?.title ?: oEmbedTitle,
                author = detail?.channelName ?: oEmbedAuthor,
                platform = detail?.platform ?: source.platform,
                segments = detail?.segments ?: emptyList(),
                variants = variants
            )
        } catch (e: Exception) {
            stopColdStartWait(statusView)
            Log.w(tag, "MuxCut source lookup failed: ${e.message}")
            null
        }
    }

    private fun resetMegaCutVariantUi() {
        megaCutVariants = emptyList()
        selectedMegaCutVariantId = null
        activeMegaCutLookup = null
        suppressMegaCutVariantSelection = true

        megaCutVariantSpinner.adapter = null
        megaCutVariantSpinner.visibility = View.GONE
        megaCutVariantSpinner.setSelection(0, false)

        megaCutVariantSpinner.post {
            suppressMegaCutVariantSelection = false
        }
    }

    private fun applyMegaCutVariantChoices(result: MediaLookupResult) {
        megaCutVariants = result.variants
        selectedMegaCutVariantId = result.variants.firstOrNull()?.id

        if (result.variants.size < 2) {
            suppressMegaCutVariantSelection = true
            megaCutVariantSpinner.adapter = null
            megaCutVariantSpinner.visibility = View.GONE
            megaCutVariantSpinner.setSelection(0, false)

            megaCutVariantSpinner.post {
                suppressMegaCutVariantSelection = false
            }

            return
        }

        val labels = result.variants.map(::megaCutVariantLabel)

        suppressMegaCutVariantSelection = true
        megaCutVariantSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labels
        ).apply {
            setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
            )
        }

        megaCutVariantSpinner.setSelection(0, false)
        megaCutVariantSpinner.visibility = View.VISIBLE

        megaCutVariantSpinner.post {
            suppressMegaCutVariantSelection = false
        }
    }

    private fun megaCutVariantLabel(variant: MegaCutVariant): String {
        val segmentText = "(${variant.segmentCount} segments)"
        val description = variant.variantDescription
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return if (description == null) {
            "Variant ${variant.variant} $segmentText"
        } else {
            "Variant ${variant.variant} — $description $segmentText"
        }
    }

    private fun loadMegaCutVariant(variant: MegaCutVariant) {
        if (activeMegaCutLookup == null) return
        selectedMegaCutVariantId = variant.id

        Thread {
            val detail = megaCutClient.fetchSegmentSetDetail(
                id = variant.id,
                onWaiting = { startColdStartWait(statusView) }
            )

            runOnUiThread {
                stopColdStartWait(statusView)

                if (selectedMegaCutVariantId != variant.id) {
                    return@runOnUiThread
                }

                if (detail == null) {
                    statusView.text =
                        getString(R.string.database_variant_load_failed)
                    return@runOnUiThread
                }

                val segments = detail.segments

                cachedSegments = segments
                localSegments = segments

                updateCategoryAvailability(segments)
                renderSegmentList(segments)
                updateCards()
                applyModeRecommendation()
            }
        }.start()
    }

    private fun applySegmentUiState(
        videoId: String, segments: List<SponsorSegmentInfo>?,
        title: String? = null, author: String? = null,
        platform: String? = null,
        preserveSelection: Boolean = false
    ) {
        val titleLine = when {
            title == null -> ""
            platform != null && author == null ->
                getString(R.string.video_title_platform, title, platform)
            platform != null ->
                getString(R.string.video_title_author_platform, title, author, platform)
            author == null -> getString(R.string.video_title_only, title)
            else -> getString(R.string.video_title_author, title, author)
        }
        when {
            segments == null -> {
                renderSegmentList(emptyList())
                retryButton.isEnabled = false
                retryButton.alpha = 0.4f
                retryButton.text = getString(R.string.no_segments_cannot_process)
                if (title != null) {
                    val currentStatus = statusView.text?.toString().orEmpty()
                    if (!currentStatus.contains(title)) {
                        statusView.text =
                            getString(R.string.status_with_title, titleLine, currentStatus)
                    }
                }
            }

            segments.isEmpty() -> {
                renderSegmentList(emptyList())
                retryButton.isEnabled = false
                retryButton.alpha = 0.4f
                retryButton.text = getString(R.string.no_segments_cannot_process)
                val currentStatus = statusView.text?.toString().orEmpty()
                val note = getString(R.string.no_sponsorblock_segments_for_id, videoId)
                val base =
                    if (title != null && !currentStatus.startsWith("\"")) titleLine + currentStatus else currentStatus
                if (!base.contains("No SponsorBlock segments")) {
                    statusView.text = getString(R.string.status_with_title, base, note)
                }
            }

            else -> {
                renderSegmentList(segments, preserveSelection = preserveSelection)
                renderDetectedCategories()
                val processingActive = ProcessingService.isProcessingActive
                val canProcess = pendingVideoInfo != null
                retryButton.isEnabled = canProcess && !processingActive
                retryButton.alpha = when {
                    processingActive -> 0.35f
                    canProcess -> 1f
                    else -> 0.5f
                }
                retryButton.text = getString(R.string.process_with_id_button)
                val totalCut = segments.sumOf { it.end - it.start }
                val note = resources.getQuantityString(
                    R.plurals.segments_to_cut_count,
                    segments.size,
                    segments.size,
                    formatSegmentTimestamp(totalCut)
                )
                // Replace full status with: title + note (clean, no stacking)
                val currentStatus = statusView.text?.toString().orEmpty()
                val baseStatus = when {
                    currentStatus.contains("SponsorBlock segment") || currentStatus.startsWith("✅") -> {
                        // strip old segment note, keep everything before it
                        val cut = currentStatus.indexOf("\n\n✅").takeIf { it >= 0 }
                            ?: currentStatus.indexOf("\n\n⚠️").takeIf { it >= 0 }
                            ?: currentStatus.indexOf("✅").takeIf { it == 0 }?.let { 0 }
                        if (cut != null && cut > 0) currentStatus.substring(0, cut) else ""
                    }

                    else -> currentStatus
                }
                val previousStatus = if (baseStatus.isNotBlank() && !baseStatus.startsWith("\"")) {
                    getString(R.string.status_with_title, baseStatus, "\n\n")
                } else {
                    ""
                }
                statusView.text = getString(
                    R.string.segment_status,
                    if (title != null) titleLine else "",
                    previousStatus,
                    note
                )
            }
        }
    }

    private fun updateSelectedSegmentTotal() {
        if (!::selectedSegmentsTotalView.isInitialized ||
            !::processWithoutSegmentsCheckBox.isInitialized
        ) {
            return
        }

        val segmentationEnabled = processWithoutSegmentsCheckBox.isChecked
        val selectedSegments = currentSegments.filterIndexed { index, _ ->
            index in selectedSegmentIndexes
        }
        val mediaDuration = pendingVideoInfo?.durationSec

        val hasUnresolvedOpenEnded = selectedSegments.any { segment ->
            segment.endIsOpen && mediaDuration == null
        }

        val totalSeconds = selectedSegments.sumOf { segment ->
            val end = if (segment.endIsOpen) {
                mediaDuration ?: segment.start
            } else {
                segment.end.coerceAtMost(mediaDuration ?: segment.end)
            }

            (end - segment.start).coerceAtLeast(0.0)
        }

        selectedSegmentsTotalView.visibility =
            if (segmentationEnabled && currentSegments.isNotEmpty()) {
                View.VISIBLE
            } else {
                View.GONE
            }

        val formattedTotal = formatSegmentTotal(totalSeconds)
        selectedSegmentsTotalView.text = if (hasUnresolvedOpenEnded) {
            getString(R.string.selected_segments_total_open_ended, formattedTotal)
        } else {
            getString(R.string.selected_segments_total, formattedTotal)
        }
    }

    private fun formatSegmentTotal(totalSeconds: Double): String {
        val totalMillis = (totalSeconds * 1000).roundToLong()
        val hours = totalMillis / 3_600_000
        val minutes = (totalMillis / 60_000) % 60
        val seconds = (totalMillis / 1_000) % 60
        val centiseconds = (totalMillis % 1_000) / 10

        return String.format(
            Locale.US,
            "%02d:%02d:%02d.%02d",
            hours,
            minutes,
            seconds,
            centiseconds
        )
    }

    private fun renderSegmentList(
        segments: List<SponsorSegmentInfo>,
        preserveSelection: Boolean = false
    ) {
        val previousSelection =
            if (preserveSelection) selectedSegmentIndexes.toSet() else null

        segmentListContainer.removeAllViews()
        segmentCheckboxes.clear()
        currentSegments = segments
        invalidSegmentIndexes.retainAll(segments.indices.toSet())

        if (segments.isEmpty()) {
            selectedSegmentIndexes.clear()
            updateSelectedSegmentTotal()
            return
        }

        val title = TextView(this).apply {
            text = getString(R.string.segments_to_remove)
            textSize = 13f
            setPadding(0, 0, 0, 8)
        }
        segmentListContainer.addView(title)

        selectedSegmentIndexes.clear()
        if (preserveSelection && previousSelection != null) {
            selectedSegmentIndexes.addAll(
                previousSelection.filter { it in segments.indices }
            )
        } else {
            selectedSegmentIndexes.addAll(segments.indices)
        }

        val lastIndex = segments.lastIndex

        segments.forEachIndexed { index, segment ->
            segmentListContainer.addView(
                buildCompactSegmentRow(index, segment, index == lastIndex)
            )
        }

        updateSelectedSegmentTotal()
    
        applySegmentEditingState()
}

    private fun isSegmentRowValid(segment: SponsorSegmentInfo): Boolean {
        val duration = pendingVideoInfo?.durationSec

        if (segment.endIsOpen) {
            duration ?: return false
            return segment.start < duration
        }

        if (segment.end <= segment.start) return false

        duration ?: return true

        if (segment.start >= duration) return false

        val effectiveEnd = if (segment.end <= duration + SEGMENT_END_DURATION_TOLERANCE_SEC) {
            duration
        } else {
            segment.end.coerceAtMost(duration)
        }

        return effectiveEnd > segment.start
    }

    private fun circularControl(label: String, onClick: () -> Unit): TextView {
        val size = (26 * resources.displayMetrics.density).toInt()
        return TextView(this).apply {
            text = label
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                setMargins(2, 0, 2, 0)
            }
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xFF333333.toInt())
                setStroke(1, 0x66FFFFFF)
            }
            setTextColor(0xFFFFFFFF.toInt())
        }
    }

    private fun buildCompactSegmentRow(
        index: Int,
        segment: SponsorSegmentInfo,
        isLastRow: Boolean
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 1, 0, 1)
        }

        row.addView(
            circularControl("−") {
                val updated = currentSegments.toMutableList()
                if (index in updated.indices) {
                    hasManualSegmentEdits = true
                    // Remove the deleted index and shift later selections so
                    // the user's enabled segments remain enabled.
                    val remappedSelection = selectedSegmentIndexes
                        .filter { it != index }
                        .map { if (it > index) it - 1 else it }
                        .toSet()

                    selectedSegmentIndexes.clear()
                    selectedSegmentIndexes.addAll(remappedSelection)

                    updated.removeAt(index)
                    renderSegmentList(updated, preserveSelection = true)
                    updateCards()
                }
            }
        )

        val checkbox = CheckBox(this).apply {
            isChecked = index in selectedSegmentIndexes
            setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    selectedSegmentIndexes.add(index)
                } else {
                    selectedSegmentIndexes.remove(index)
                }

                suppressCategoryCallbacks = true
                syncCategoryCheckbox(segment.category)
                suppressCategoryCallbacks = false

                updateSelectedSegmentTotal()
            }
        }
        segmentCheckboxes[index] = checkbox
        row.addView(checkbox)

        if (segment.category == "manual") {
            val categoryEditor = EditText(this).apply {
                hint = getString(R.string.category_hint)
                text = Editable.Factory.getInstance().newEditable(segment.category)
                textSize = 12f
                isSingleLine = true
                setPadding(4, 1, 4, 1)
                setBackgroundColor(0xFF222222.toInt())
                setTextColor(0xFFFFFFFF.toInt())
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    0.8f
                )
                setOnFocusChangeListener { _, hasFocus ->
                    if (!hasFocus) {
                        val newCategory = text?.toString().orEmpty().trim()
                            .ifBlank { "manual" }

                        val updated = currentSegments.toMutableList()
                        if (index in updated.indices && newCategory != segment.category) {
                            updated[index] = updated[index].copy(category = newCategory)
                            currentSegments = updated
                            hasManualSegmentEdits = true

                            post {
                                renderSegmentList(currentSegments, preserveSelection = true)
                                updateCards()
                            }
                        }
                    }
                }
            }
            row.addView(categoryEditor)
        } else {
            row.addView(TextView(this).apply {
                text = getString(R.string.segment_category_display, segment.category)
                textSize = 12f
            })
        }

        val startView = timestampTextView(segment.start)
        startView.setOnClickListener {
            replaceWithTimestampEditor(row, startView, index, true)
        }
        row.addView(startView)

        row.addView(TextView(this).apply {
            text = "-"
            textSize = 12f
            setPadding(2, 0, 2, 0)
        })

        if (segment.endIsOpen) {
            row.addView(TextView(this).apply {
                text = getString(R.string.segment_end)
                textSize = 12f
            })
        } else {
            val endView = timestampTextView(segment.end)
            endView.setOnClickListener {
                replaceWithTimestampEditor(row, endView, index, false)
            }
            row.addView(endView)
        }

        if (isLastRow) {
            val endToken = CheckBox(this).apply {
                text = getString(R.string.segment_end)
                textSize = 10f
                isChecked = segment.endIsOpen
                isEnabled = pendingVideoInfo?.durationSec != null
                alpha = if (isEnabled) 1f else 0.4f
                setOnCheckedChangeListener { _, checked ->
                    val updated = currentSegments.toMutableList()
                    if (index in updated.indices) {
                        updated[index] = updated[index].copy(endIsOpen = checked)
                        hasManualSegmentEdits = true
                        renderSegmentList(updated, preserveSelection = true)
                    }
                }
            }
            row.addView(endToken)

            row.addView(
                circularControl("+") {
                    addManualSegment()
                }
            )
        }

        // Red means the start value conflicts with an already-entered end time.
        // An incomplete manual segment (end still 00:00:00.000) must not make
        // a correctly entered start time look invalid.
        val startConflictsWithEnd =
            !segment.endIsOpen &&
                    segment.end > 0.0 &&
                    segment.end <= segment.start

        val startInvalid = index in invalidSegmentIndexes || startConflictsWithEnd

        if (startInvalid) {
            startView.setTextColor(0xFFFF6666.toInt())
        } else {
            startView.setTextColor(0xFFFFFFFF.toInt())
        }

        return row
    }

    private fun timestampTextView(seconds: Double): TextView {
        return TextView(this).apply {
            text = formatSegmentTimestamp(seconds)
            textSize = 12f
            setPadding(4, 1, 4, 1)
            setBackgroundColor(0xFF222222.toInt())
            setTextColor(0xFFFFFFFF.toInt())
        }
    }

    private fun replaceWithTimestampEditor(
        row: LinearLayout,
        timestampView: TextView,
        index: Int,
        editingStart: Boolean
    ) {
        val segment = currentSegments.getOrNull(index) ?: return
        val initialSeconds = if (editingStart) segment.start else segment.end

        // Exactly nine digits are the editable state. ":" and "." are display
        // separators only and can never be deleted.
        val digits = StringBuilder(maskedDigitsFromSeconds(initialSeconds))
        var suppressMaskUpdate = false

        val editor = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            textSize = 12f
            isSingleLine = true
            setPadding(4, 1, 4, 1)
            setBackgroundColor(0xFF333333.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            text = Editable.Factory.getInstance().newEditable(
                formatMaskedDigits(digits.toString())
            )
        }

        val maskWatcher = object : TextWatcher {
            private var oldText = ""
            private var changeStart = 0
            private var removedCount = 0
            private var addedCount = 0

            override fun beforeTextChanged(
                text: CharSequence?, start: Int, count: Int, after: Int
            ) {
                oldText = text?.toString().orEmpty()
                changeStart = start
                removedCount = count
                addedCount = after
            }

            override fun onTextChanged(
                text: CharSequence?, start: Int, before: Int, count: Int
            ) {
            }

            override fun afterTextChanged(editable: Editable?) {
                if (suppressMaskUpdate) return
                val editable = editable ?: return

                var targetDigitIndex: Int

                if (removedCount == 1 && addedCount == 0) {
                    // Backspace: replace one digit with zero. Never delete a
                    // separator or change the template length.
                    val deletedChar = oldText.getOrNull(changeStart)
                    val digitsBefore = oldText
                        .substring(0, changeStart)
                        .count { it.isDigit() }

                    val digitIndex = if (deletedChar?.isDigit() == true) {
                        digitsBefore
                    } else {
                        digitsBefore - 1
                    }

                    if (digitIndex in digits.indices) {
                        digits[digitIndex] = '0'
                    }

                    targetDigitIndex = digitIndex.coerceIn(0, digits.length - 1)
                } else {
                    // Typing overwrites the digit at the cursor, then advances.
                    // This makes 000515 become 00:05:15.000.
                    val digitsBefore = oldText
                        .substring(0, changeStart)
                        .count { it.isDigit() }

                    val insertedEnd = (changeStart + addedCount)
                        .coerceAtMost(editable.length)

                    val insertedDigits = editable
                        .toString()
                        .getOrNull(changeStart)
                        ?.let {
                            editable.toString().substring(changeStart, insertedEnd)
                        }
                        .orEmpty()
                        .filter { it.isDigit() }

                    var digitIndex = digitsBefore
                    for (digit in insertedDigits) {
                        if (digitIndex > digits.lastIndex) break
                        digits[digitIndex] = digit
                        digitIndex++
                    }

                    targetDigitIndex = digitIndex.coerceIn(0, digits.length)
                }

                val formatted = formatMaskedDigits(digits.toString())

                // Avoid re-entrant TextWatcher updates. Remove, replace, then
                // reattach before moving the cursor.
                suppressMaskUpdate = true
                editor.removeTextChangedListener(this)
                editor.text = Editable.Factory.getInstance().newEditable(formatted)
                editor.addTextChangedListener(this)
                suppressMaskUpdate = false

                val cursorPosition = if (targetDigitIndex >= digits.length) {
                    formatted.length
                } else {
                    digitPosition(formatted, targetDigitIndex)
                }

                editor.setSelection(cursorPosition.coerceIn(0, formatted.length))
            }

            fun digitPosition(formatted: String, digitIndex: Int): Int {
                var seen = 0
                for (position in formatted.indices) {
                    if (formatted[position].isDigit()) {
                        if (seen == digitIndex) return position
                        seen++
                    }
                }
                return formatted.length
            }
        }

        editor.addTextChangedListener(maskWatcher)

        editor.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                editor.clearFocus()
                true
            } else {
                false
            }
        }

        editor.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val value = maskedFieldValue(editor)
                val isValid = value != null

                if (index < currentSegments.size) {
                    if (isValid) {
                        invalidSegmentIndexes.remove(index)

                        val updated = currentSegments.toMutableList()
                        updated[index] = if (editingStart) {
                            updated[index].copy(start = value)
                        } else {
                            updated[index].copy(end = value, endIsOpen = false)
                        }
                        currentSegments = updated
                        hasManualSegmentEdits = true
                    } else {
                        invalidSegmentIndexes.add(index)
                    }
                }

                editor.post {
                    renderSegmentList(currentSegments, preserveSelection = true)
                    updateCards()
                }
            }
        }

        val editorIndex = row.indexOfChild(timestampView)
        row.removeView(timestampView)
        row.addView(editor, editorIndex)

        editor.requestFocus()
        editor.setSelection(0)

        val imm = getSystemService(INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(editor, 0)
    }

    private fun maskedDigitsFromSeconds(seconds: Double): String {
        val totalMillis = (seconds * 1000).toLong()
        val hh = totalMillis / 3600000
        val mm = (totalMillis % 3600000) / 60000
        val ss = (totalMillis % 60000) / 1000
        val mmm = totalMillis % 1000

        return String.format(Locale.ROOT, "%02d%02d%02d%03d", hh, mm, ss, mmm)
    }

    private fun formatMaskedDigits(digits: String): String {
        val d = digits.take(9)
        val parts = mutableListOf<String>()

        if (d.isNotEmpty()) parts += d.take(2)
        if (d.length > 2) parts += d.substring(2, 4)
        if (d.length > 4) parts += d.substring(4, 6)
        if (d.length > 6) parts += d.substring(6)

        val timePart = parts.take(3).joinToString(":")
        val millisPart = if (d.length > 6) parts.last() else ""

        return if (millisPart.isEmpty()) timePart else "$timePart.$millisPart"
    }

    private fun maskedFieldValue(field: EditText): Double? {
        val digits = field.text?.toString().orEmpty().filter { it.isDigit() }
        if (digits.length != 9) return null

        val hh = digits.substring(0, 2).toLong()
        val mm = digits.substring(2, 4).toLong()
        val ss = digits.substring(4, 6).toLong()
        val mmm = digits.substring(6, 9).toLong()

        if (mm > 59 || ss > 59 || mmm > 999) return null

        return hh * 3600.0 + mm * 60.0 + ss + mmm / 1000.0
    }

    private fun addManualSegment() {
        hasManualSegmentEdits = true
        val updated = currentSegments.toMutableList()
        updated.add(
            SponsorSegmentInfo(
                category = "manual",
                start = 0.0,
                end = 0.0
            )
        )

        // A newly added manual segment should always start selected, even when
        // every previously displayed segment was unchecked.
        selectedSegmentIndexes.add(updated.lastIndex)

        renderSegmentList(updated, preserveSelection = true)
        syncCategoryCheckbox("manual")
        updateCards()
    }

    private fun beginSaveSegments(format: String) {
        val segments = currentSegments
        if (segments.isEmpty()) {
            toast("No segments to save.")
            return
        }

        val baseName = pendingUri?.let { uri ->
            runCatching { FileResolver.getDisplayName(this, uri) }.getOrNull()
        }?.substringBeforeLast('.').takeUnless { it.isNullOrBlank() } ?: "output"

        val fileName = "$baseName-segments.$format"
        val mime = if (format == "json") "application/json" else "text/plain"
        val content = if (format == "json") {
            segmentsJsonExport(segments)
        } else {
            segmentsTxtExport(segments)
        }

        val folderUri = getSharedPreferences(prefsName, MODE_PRIVATE)
            .getString(keyOutputFolderUri, null)
            ?.let { runCatching { it.toUri() }.getOrNull() }

        if (folderUri != null) {
            try {
                val documentUri = android.provider.DocumentsContract.createDocument(
                    contentResolver,
                    folderUri,
                    mime,
                    fileName
                )

                if (documentUri != null) {
                    contentResolver.openOutputStream(documentUri)?.use { stream ->
                        stream.write(content.toByteArray())
                    
            showSavedToast("$format segmentation saved to home folder")
                    }

                    setStatus("Segments saved:\n$documentUri")
                    return
                }
            } catch (e: Exception) {
                DiagLog.append("SegmentExport", "Output-folder save failed: ${e.message}")
            }
        }

        pendingSegmentSaveFormat = format
        val request = if (format == "json") {
            saveSegmentsJsonRequestCode
        } else {
            saveSegmentsTxtRequestCode
        }

        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, fileName)
        }

        startActivityForResult(intent, request)
    }

    private fun formatSegmentExportTimestamp(seconds: Double): String {
        val totalMs = (seconds * 1000.0).toLong().coerceAtLeast(0L)
        val hours = totalMs / 3_600_000
        val minutes = (totalMs % 3_600_000) / 60_000
        val secs = (totalMs % 60_000) / 1000
        val millis = totalMs % 1000

        return if (hours > 0) {
            "%d:%02d:%02d.%03d".format(hours, minutes, secs, millis)
        } else {
            "%d:%02d.%03d".format(minutes, secs, millis)
        }
    }

    private fun segmentsTxtExport(segments: List<SponsorSegmentInfo>): String {
        return segments.joinToString("\n") { segment ->
            val end = if (segment.endIsOpen) {
                "end"
            } else {
                formatSegmentExportTimestamp(segment.end)
            }

            formatSegmentExportTimestamp(segment.start) + " - " + end + " " + segment.category
        } + "\n"
    }

    private fun segmentsJsonExport(segments: List<SponsorSegmentInfo>): String {
        val array = org.json.JSONArray()

        segments.forEach { segment ->
            val interval = org.json.JSONArray()
            interval.put(segment.start)
            interval.put(segment.end)

            array.put(
                org.json.JSONObject().apply {
                    put("category", segment.category)
                    put("segment", interval)
                }
            )
        }

        return array.toString(2)
    }

    private fun syncCategoryCheckbox(category: String) {
        val indexes = currentSegments.mapIndexedNotNull { index, segment ->
            if (segment.category == category) index else null
        }

        val checkbox = dynamicCategoryCheckboxes[category] ?: return
        checkbox.isChecked = indexes.isNotEmpty() &&
                indexes.all { it in selectedSegmentIndexes }
    }

    private fun makeCard(p: Int, bgColor: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(p, p * 3 / 4, p, p * 3 / 4)
            val margin = (8 * resources.displayMetrics.density).toInt()
            val shape = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 12f * resources.displayMetrics.density
                setColor(bgColor)
                setStroke((1.5f * resources.displayMetrics.density).toInt(), 0x44FFFFFF)
            }
            background = shape
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(margin, margin / 2, margin, margin / 2)
            layoutParams = lp
        }
    }

    private fun cardColor(state: CardState): Int = when (state) {
        CardState.PENDING -> 0x44888888
        CardState.CHECKING -> 0x44CCAA00
        CardState.OK -> 0x4400AA44
        CardState.ERROR -> 0x44CC3333
    }

    private fun cardBorder(state: CardState): Int = when (state) {
        CardState.PENDING -> 0x88888888.toInt()
        CardState.CHECKING -> 0xFFCCAA00.toInt()
        CardState.OK -> 0xFF00CC44.toInt()
        CardState.ERROR -> 0xFFCC3333.toInt()
    }

    private fun cardIcon(state: CardState): String = when (state) {
        CardState.PENDING -> "⏳"
        CardState.CHECKING -> "⏳"
        CardState.OK -> "✅"
        CardState.ERROR -> "❌"
    }

    private fun applyCardState(card: LinearLayout, icon: TextView, state: CardState) {
        val shape = android.graphics.drawable.GradientDrawable().apply {
            this.shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 12f * resources.displayMetrics.density
            setColor(cardColor(state))
            setStroke((1.5f * resources.displayMetrics.density).toInt(), cardBorder(state))
        }
        card.background = shape
        icon.text = cardIcon(state)
    }

    /** Re-evaluate both card states and enable/disable the Process button accordingly. */
    private fun updateCards() {
        runOnUiThread {
            applyCardState(idCardView, idCardIcon, idCardState)
            applyCardState(fileCardView, fileCardIcon, fileCardState)

            val segmentationEnabled = processWithoutSegmentsCheckBox.isChecked
            updateSelectedSegmentTotal()

            if (!segmentationEnabled) {
                val greyShape = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 12f * resources.displayMetrics.density
                    setColor(0x22888888)
                    setStroke(
                        (1.5f * resources.displayMetrics.density).toInt(),
                        0x66888888.toInt()
                    )
                }
                idCardView.background = greyShape
                idCardIcon.alpha = 0.45f
                idInput.alpha = 0.45f
                loadSegmentsButton.alpha = 0.45f

                segmentCategoryContainer.visibility = View.GONE
                segmentListContainer.visibility = View.GONE

                if (localSegmentFileName != null) {
                    idCardNote.text = getString(
                        R.string.segment_file_loaded_ignored,
                        localSegmentFileName
                    )
                    idCardNote.visibility = View.VISIBLE
                } else {
                    idCardNote.visibility = View.GONE
                }
            } else {
                idCardIcon.alpha = 1f
                idInput.alpha = 1f
                loadSegmentsButton.alpha = 1f
                idCardNote.visibility = View.GONE

                segmentCategoryContainer.visibility = View.VISIBLE
                segmentListContainer.visibility = View.VISIBLE
            }

            (segmentListContainer.tag as? View)?.visibility =
                if (segmentationEnabled) View.VISIBLE else View.GONE

            val hasExportableSegments = segmentationEnabled && currentSegments.isNotEmpty()
            saveSegmentsTxtButton.isEnabled = hasExportableSegments
            saveSegmentsTxtButton.alpha = if (hasExportableSegments) 1f else 0.45f
            saveSegmentsJsonButton.isEnabled = hasExportableSegments
            saveSegmentsJsonButton.alpha = if (hasExportableSegments) 1f else 0.45f

            val localSourceReady = segmentationEnabled && localSegments != null
            val manualSourceReady = segmentationEnabled && currentSegments.isNotEmpty()
            // ensure ffprobe ran succesfully before alllowing processing button to be clickable
            val mediaReady = fileCardState == CardState.OK &&
                    pendingVideoInfo != null
            val hasInvalidSegments = invalidSegmentIndexes.isNotEmpty() ||
                    (segmentationEnabled && currentSegments.any { !isSegmentRowValid(it) })

            val canProcess = mediaReady &&
                    !(segmentationEnabled && hasInvalidSegments)
            // Segment edits/focus refresh this card; they must never re-enable
            // processing while a job owns the single processing slot.
            val processingActive = ProcessingService.isProcessingActive

            retryButton.isEnabled = canProcess && !processingActive
            retryButton.alpha = when {
                processingActive -> 0.35f
                canProcess -> 1f
                else -> 0.5f
            }
            retryButton.text = when {
                !segmentationEnabled -> "▶ Process without segmentation"
                localSourceReady -> "▶ Process local segments"
                manualSourceReady -> "▶ Process manual segments"
                idCardState == CardState.CHECKING -> "Checking SponsorBlock…"
                idCardState == CardState.ERROR -> "No segments — cannot process"
                !canProcess -> "Process with this ID"
                else -> "▶ Process with this ID"
            }
        }
    }

    private fun applyModeRecommendation() {
        val uri = pendingUri ?: return
        Thread {
            // Use MediaMetadataRetriever for fast duration + mime check — no ffprobe needed
            var durationMs: Long? = null
            var isAudio = false
            try {
                val mmr = android.media.MediaMetadataRetriever()
                mmr.setDataSource(this, uri)
                durationMs =
                    mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                val mime =
                    mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                        ?: ""
                isAudio = mime.startsWith("audio/") ||
                        mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes"
                mmr.release()
            } catch (e: Exception) {
                Log.w(tag, "MediaMetadataRetriever failed: ${e.message}")
            }

            val durationMin = if (durationMs != null) durationMs / 60000.0 else null

            val (hint, recommendFast) = when {
                isAudio ->
                    "💡 Fast recommended — audio files gain nothing from frame-accurate mode.\n" +
                            "Fast stream-copies with ~0.1s precision and results in a smaller file." to true

                durationMin != null && durationMin > 30 ->
                    "💡 Fast recommended — frame-accurate re-encodes the full video (1–3h on a phone).\n" +
                            "Fast mode takes under a minute, cuts within ~2s, and results in a smaller file." to true

                else -> "" to false
            }

            runOnUiThread {
                if (hint.isBlank()) {
                    modeHintView.visibility = View.GONE
                    highlightRadio(radioFast, false)
                    highlightRadio(radioSwAccurate, false)
                    highlightRadio(radioHwAccurate, false)
                } else {
                    modeHintView.text = hint
                    modeHintView.visibility = View.VISIBLE
                    highlightRadio(radioFast, recommendFast)
                    highlightRadio(radioSwAccurate, !recommendFast)
                    highlightRadio(radioHwAccurate, false)
                }
            }
        }.start()
    }

    private fun highlightRadio(button: RadioButton, recommended: Boolean) {
        if (recommended) {
            // Orange glow: rounded rectangle background
            val shape = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 12f * resources.displayMetrics.density
                setStroke((2 * resources.displayMetrics.density).toInt(), 0xFFFF8C00.toInt())
                setColor(0x22FF8C00.toInt())
            }
            button.background = shape
            button.setTextColor(0xFFFF8C00.toInt())
        } else {
            button.background = null
            withStyledAttributes(attrs = intArrayOf(android.R.attr.textColorPrimary)) {
                button.setTextColor(getColor(0, android.graphics.Color.WHITE))
            }
        }
    }

    private fun startDotAnim(baseText: String) {
        stopDotAnim()
        dotBaseText = baseText
        dotPhaseIdx = 0

        val header = when {
            !cachedFileName.isNullOrBlank() ->
                getString(R.string.file_name_with_icon, cachedFileName)

            cachedTitle != null && cachedAuthor != null ->
                getString(
                    R.string.video_title_author,
                    cachedTitle,
                    cachedAuthor
                )

            cachedTitle != null ->
                getString(R.string.video_title_only, cachedTitle)

            else -> ""
        }

        val tick = object : Runnable {
            override fun run() {
                if (dotRunnable !== this) return

                val status = getString(
                    R.string.animated_status,
                    header,
                    dotBaseText,
                    dotPhases[dotPhaseIdx]
                )

                statusView.text = status
                dotPhaseIdx = (dotPhaseIdx + 1) % dotPhases.size
                dotHandler.postDelayed(this, 500)
            }
        }

        dotRunnable = tick
        dotHandler.post(tick)
    }

    private fun stopDotAnim() {
        dotRunnable?.let { dotHandler.removeCallbacks(it) }
        dotRunnable = null
    }

    // Similar time-format helper exists in FfmpegEngine (formatTimestamp), but this one is
    // intentionally separate: segment preview in the selection UI needs h:mm:ss.ms precision,
    // while engine progress favors coarser, fast-to-scan timestamps for runtime updates.
    private fun formatSegmentTimestamp(seconds: Double): String {
        val totalMs = (seconds * 1000.0).toLong().coerceAtLeast(0L)
        val h = totalMs / 3_600_000
        val m = (totalMs % 3_600_000) / 60_000
        val s = (totalMs % 60_000) / 1_000
        val ms = totalMs % 1_000
        return "%d:%02d:%02d.%03d".format(h, m, s, ms)
    }

    private val coldStartSavedProcessStatus = mutableMapOf<TextView, String>()

    private fun startColdStartWait(target: TextView) {
        runOnUiThread {
            stopColdStartWait(target)

            var phase = 0
            var started = false
            val waitingPrefix = getString(R.string.megacut_cold_start_waiting, "")
            val currentText = target.text?.toString().orEmpty()
            if (target === statusView && !currentText.startsWith(waitingPrefix)) {
                coldStartSavedProcessStatus[target] = currentText
            }
            val tick = object : Runnable {
                override fun run() {
                    if (target.tag !== this) return

                    // The first tick initializes the waiting state. Later ticks
                    // stop if a final status message has replaced it, including
                    // messages assigned directly to the TextView rather than
                    // through setStatus().
                    if (started && !target.text.toString().startsWith(waitingPrefix)) {
                        target.tag = null
                        return
                    }
                    started = true

                    target.text = getString(
                        R.string.megacut_cold_start_waiting,
                        dotPhases[phase]
                    )
                    phase = (phase + 1) % dotPhases.size
                    target.postDelayed(this, 500)
                }
            }

            target.tag = tick
            target.post(tick)
        }
    }

    private fun stopColdStartWait(target: TextView) {
        runOnUiThread {
            (target.tag as? Runnable)?.let { target.removeCallbacks(it) }
            target.tag = null
            if (target === statusView) {
                coldStartSavedProcessStatus.remove(target)?.let { restored ->
                    target.text = restored
                }
            }
        }
    }

    private fun setStatus(text: String) {
        runOnUiThread {
            stopColdStartWait(statusView)
            stopDotAnim()
            statusView.text = text
        }
    }

    private fun saveDiagnosticLog() {
        val folderUri = getSharedPreferences(prefsName, MODE_PRIVATE)
            .getString(keyOutputFolderUri, null)
        val outputFileName = getSharedPreferences(prefsName, MODE_PRIVATE)
            .getString(keyLastOutputFileName, null)

        if (folderUri.isNullOrBlank()) {
            setStatus("Set an output folder before saving the diagnostic log.")
            return
        }

        if (outputFileName.isNullOrBlank()) {
            setStatus("No completed output is available for a diagnostic-log file name.")
            return
        }

        val logFileName = "${outputFileName.substringBeforeLast('.', outputFileName)}.txt"
        val logText = DiagLog.get().ifBlank { "(log is empty)" }

        try {
            FileResolver.saveTextToOutputFolder(
                context = this,
                treeUri = folderUri.toUri(),
                fileName = logFileName,
                text = logText
            )
            showSavedToast("Log saved to home folder")
            setStatus("Diagnostic log saved:\n$logFileName")
        } catch (e: Exception) {
            setStatus("Failed to save diagnostic log:\n${e.message}")
        }
    }

    private fun toast(text: String) {
        runOnUiThread { Toast.makeText(this, text, Toast.LENGTH_LONG).show() }
    }

    private fun rejectIfBusy(source: String = "incoming intent"): Boolean {
        if (!ProcessingService.isProcessingActive) return false
        val activeJobId = ProcessingService.currentJobId
        Log.w("ProcessingJob", "Start rejected from $source; active job=$activeJobId")
        DiagLog.append("Job", "Start rejected from $source; active job=$activeJobId")
        // Keep existing job state untouched; reject new incoming share/direct intents.
        val msg = "please wait for current job to conclude and try again..."
        runOnUiThread {
            toast(msg)
            restoreActiveProcessingSnapshotIfNeeded()
            setProcessingUi(active = true)
        }
        return true
    }

    private fun canReadUri(uri: Uri): Boolean {
        return try {
            contentResolver.openInputStream(uri)?.use { }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isUriAccessError(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("cannot open uri") ||
                t.contains("bad uri") ||
                t.contains("permission denied") ||
                t.contains("no such file")
    }

    private fun saveCompletedRunState(status: String, log: String) {
        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            putString(keyLastCompletedStatus, status)
            putString(keyLastCompletedLog, log)
        }
        if (this::clearSummaryButton.isInitialized) {
            clearSummaryButton.isEnabled = true
            clearSummaryButton.alpha = 1f
            clearSummaryButton.visibility = View.VISIBLE
        }
    }

    private fun clearCompletedRunState() {
        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            remove(keyLastCompletedStatus)
            remove(keyLastCompletedLog)
        }
        if (this::clearSummaryButton.isInitialized) {
            clearSummaryButton.isEnabled = false
            clearSummaryButton.alpha = 0.5f
            clearSummaryButton.visibility = View.GONE
        }
    }

    private fun restoreCompletedRunStateIfNeeded() {
        if (ProcessingService.isProcessingActive) return

        val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
        val status = prefs.getString(keyLastCompletedStatus, null)
        val log = prefs.getString(keyLastCompletedLog, null)

        if (status.isNullOrBlank() && log.isNullOrBlank()) return

        if (!status.isNullOrBlank()) {
            setStatus(status)
        }

        if (!log.isNullOrBlank()) {
            logView.text = log
            logButton.visibility = View.VISIBLE
            logView.visibility = View.GONE
        }
        saveLogButton.visibility = View.VISIBLE

        // The Clear Summary control must remain available for exactly as long
        // as its restored summary remains available.
        if (this::clearSummaryButton.isInitialized) {
            clearSummaryButton.isEnabled = true
            clearSummaryButton.alpha = 1f
            clearSummaryButton.visibility = View.VISIBLE
        }
    }

    private fun saveActiveProcessingSnapshot(
        videoId: String,
        uri: Uri,
        fileName: String,
        title: String?,
        author: String?
    ) {
        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            putString(keyActiveProcessingId, videoId)
            putString(keyActiveProcessingUri, uri.toString())
            putString(keyActiveProcessingFileName, fileName)
            putString(keyActiveProcessingTitle, title)
            putString(keyActiveProcessingAuthor, author)
        }
    }

    private fun clearActiveProcessingSnapshot() {
        getSharedPreferences(prefsName, MODE_PRIVATE).edit {
            remove(keyActiveProcessingId)
            remove(keyActiveProcessingUri)
            remove(keyActiveProcessingFileName)
            remove(keyActiveProcessingTitle)
            remove(keyActiveProcessingAuthor)
        }
    }

    private fun restoreActiveProcessingSnapshotIfNeeded() {
        if (!ProcessingService.isProcessingActive) return

        val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
        val activeId = prefs.getString(keyActiveProcessingId, "").orEmpty()

        val activeUri = prefs.getString(keyActiveProcessingUri, null)?.let {
            runCatching { it.toUri() }.getOrNull()
        }

        // An active URI is sufficient: no-segmentation jobs have no video ID.
        if (activeUri == null) return
        val activeFileName = prefs.getString(keyActiveProcessingFileName, null)
        val activeTitle = prefs.getString(keyActiveProcessingTitle, null)
        val activeAuthor = prefs.getString(keyActiveProcessingAuthor, null)

        pendingUri = activeUri
        cachedTitle = activeTitle
        cachedAuthor = activeAuthor
        cachedFileName = activeFileName

        // Restore media probing and output-field state for the active file.
        if (pendingVideoInfo == null) {
            inspectSelectedUri(activeUri)
        }

        runOnUiThread {
            if (activeId.isNotBlank()) {
                setIdInputProgrammatically(activeId)
            }
            idCardState = CardState.OK

            if (!activeFileName.isNullOrBlank()) {
                fileCardLabel.text = getString(R.string.file_name_with_icon, activeFileName)
                browseFileButton.text = getString(R.string.change_file)
                fileCardState = CardState.OK
            }

            val header = buildString {
//                if (!activeTitle.isNullOrBlank()) {
////                    append("\"$activeTitle\"")
//                    append("$activeTitle")
//                    if (!activeAuthor.isNullOrBlank()) append("\nby $activeAuthor")
//                    append("\n\n")
//                }
                if (!activeFileName.isNullOrBlank()) {
                    append(getString(R.string.file_name_with_icon, activeFileName))
                    append("\n\n")
                }
                append(getString(R.string.background_processing))
            }
            setStatus(header)
            updateCards()
        }
    }
}

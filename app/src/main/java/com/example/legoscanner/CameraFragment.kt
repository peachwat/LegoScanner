package com.example.legoscanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.legoscanner.data.Detection
import com.example.legoscanner.data.DetectionStatus
import com.example.legoscanner.data.PartRow
import com.example.legoscanner.data.ScanResult
import com.example.legoscanner.ui.CameraViewModel
import com.example.legoscanner.ui.DetectionOverlayView
import com.example.legoscanner.ui.ZoomableFrameLayout
import com.example.legoscanner.ui.DetectionsAdapter
import com.example.legoscanner.ui.PartPickerSheet
import com.example.legoscanner.ui.RejectedAdapter
import com.example.legoscanner.ui.ManualBoxView
import com.example.legoscanner.ui.ScanErrorReason
import com.example.legoscanner.ui.ScanState
import com.example.legoscanner.util.ImageUtils
import com.example.legoscanner.data.ModelChoice
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import kotlinx.coroutines.launch

class CameraFragment : Fragment(R.layout.fragment_camera) {

    private val viewModel: CameraViewModel by viewModels()

    private val detectionsAdapter = DetectionsAdapter(
        onConfirm = { viewModel.confirm(it) },
        onCorrect = { showManualPicker(it) },
        onSelect = { toggleHighlight(it) },
        onChange = { showChangePicker(it) }
    )

    /** Klocek wybrany na liście – jego ramka jest niebieska. */
    private var selectedDetectionId: Int? = null

    private val rejectedAdapter = RejectedAdapter(
        onCorrect = { viewModel.markRejectionCorrect(it.id) },
        onWrong = { showRestorePicker(it) },
        onSelect = { toggleRejectedHighlight(it) }
    )

    /** true = na liście i zdjęciu widać wykrycia odrzucone automatycznie. */
    private var showingRejected = false
    private var selectedRejectedId: Int? = null
    private var lastResult: ScanResult? = null

    private lateinit var previewView: PreviewView
    private lateinit var permissionPanel: LinearLayout
    private lateinit var grantPermissionButton: MaterialButton
    private lateinit var captureButton: MaterialButton
    private lateinit var pickButton: MaterialButton
    private lateinit var scanAgainButton: MaterialButton
    private lateinit var rejectedButton: MaterialButton
    private lateinit var verifyButton: MaterialButton
    private lateinit var modelToggle: MaterialButtonToggleGroup
    private lateinit var scanStatus: TextView
    private lateinit var scanProgress: ProgressBar
    private lateinit var hint: TextView
    private lateinit var resultPanel: LinearLayout
    private lateinit var resultImage: ImageView
    private lateinit var resultHeader: TextView
    private lateinit var detectionOverlay: DetectionOverlayView
    private lateinit var resultZoom: ZoomableFrameLayout
    private lateinit var manualBoxView: ManualBoxView
    private lateinit var manualButton: MaterialButton
    private lateinit var zoomHint: TextView
    private var shownPhoto: Bitmap? = null
    private lateinit var detectionsList: RecyclerView

    private var imageCapture: ImageCapture? = null
    private var currentSetParts: List<PartRow> = emptyList()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else showPermissionPanel()
    }

    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching { ImageUtils.prepare(requireContext(), uri) }
            .onSuccess { viewModel.analyze(it) }
            .onFailure { viewModel.onImageReadFailed() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindViews(view)
        setupList()
        setupButtons()
        setupModelToggle()
        observeScanState()

        if (hasCameraPermission()) startCamera() else requestCameraPermission()
    }

    private fun bindViews(view: View) {
        previewView = view.findViewById(R.id.cameraPreview)
        permissionPanel = view.findViewById(R.id.permissionPanel)
        grantPermissionButton = view.findViewById(R.id.grantPermissionButton)
        captureButton = view.findViewById(R.id.btn_capture)
        pickButton = view.findViewById(R.id.btn_pick)
        scanAgainButton = view.findViewById(R.id.btn_scan_again)
        rejectedButton = view.findViewById(R.id.btn_rejected)
        verifyButton = view.findViewById(R.id.btn_verify)
        modelToggle = view.findViewById(R.id.modelToggle)
        scanStatus = view.findViewById(R.id.scanStatus)
        scanProgress = view.findViewById(R.id.scanProgress)
        hint = view.findViewById(R.id.hint)
        resultPanel = view.findViewById(R.id.resultPanel)
        resultImage = view.findViewById(R.id.resultImage)
        resultHeader = view.findViewById(R.id.resultHeader)
        detectionOverlay = view.findViewById(R.id.detectionOverlay)
        resultZoom = view.findViewById(R.id.resultZoom)
        manualBoxView = view.findViewById(R.id.manualBoxView)
        manualButton = view.findViewById(R.id.btn_manual)
        zoomHint = view.findViewById(R.id.zoomHint)
        resultZoom.onZoomChanged = {
            detectionOverlay.setZoom(it)
            manualBoxView.setZoom(it)
        }
        manualButton.setOnClickListener { setManualMode(!manualBoxView.drawingEnabled) }
        manualBoxView.onBoxDrawn = { onManualBoxDrawn(it) }
        detectionsList = view.findViewById(R.id.detectionsList)
    }

    private fun setupList() {
        detectionsList.layoutManager = LinearLayoutManager(requireContext())
        detectionsList.adapter = detectionsAdapter
    }

    private fun setupButtons() {
        grantPermissionButton.setOnClickListener { requestCameraPermission() }
        captureButton.setOnClickListener { capture() }
        scanAgainButton.setOnClickListener { viewModel.reset() }
        rejectedButton.setOnClickListener { setRejectedMode(!showingRejected) }
        verifyButton.setOnClickListener { showVerifyDialog() }
        pickButton.setOnClickListener {
            imagePickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    private fun setupModelToggle() {
        val offlineButton = modelToggle.findViewById<MaterialButton>(R.id.btn_model_offline)
        if (!viewModel.offlineModelAvailable) {
            offlineButton.isEnabled = false
            if (viewModel.modelChoice.value == ModelChoice.OFFLINE) {
                viewModel.selectModel(ModelChoice.CLOUD)
            }
        }

        modelToggle.check(
            when (viewModel.modelChoice.value) {
                ModelChoice.CLOUD -> R.id.btn_model_cloud
                ModelChoice.OFFLINE -> R.id.btn_model_offline
            }
        )

        modelToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            when (checkedId) {
                R.id.btn_model_cloud -> viewModel.selectModel(ModelChoice.CLOUD)
                R.id.btn_model_offline -> viewModel.selectModel(ModelChoice.OFFLINE)
            }
        }
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestCameraPermission() {
        permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun showPermissionPanel() {
        permissionPanel.visibility = View.VISIBLE
        captureButton.visibility = View.GONE
        hint.visibility = View.GONE
    }

    private fun startCamera() {
        permissionPanel.visibility = View.GONE
        captureButton.visibility = View.VISIBLE
        hint.visibility = View.VISIBLE

        val providerFuture = ProcessCameraProvider.getInstance(requireContext())
        providerFuture.addListener({
            val provider = providerFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            provider.unbindAll()
            provider.bindToLifecycle(
                viewLifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageCapture
            )
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun capture() {
        val capture = imageCapture ?: return

        capture.takePicture(
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    runCatching { image.use { ImageUtils.prepare(it) } }
                        .onSuccess { viewModel.analyze(it) }
                        .onFailure { viewModel.onImageReadFailed() }
                }

                override fun onError(exception: ImageCaptureException) {
                    viewModel.onImageReadFailed()
                }
            }
        )
    }

    private fun observeScanState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.scanState.collect { render(it) }
            }
        }
    }

    private fun render(state: ScanState) {
        when (state) {
            is ScanState.Idle -> renderIdle()
            is ScanState.Analyzing -> renderAnalyzing()
            is ScanState.Done -> renderDone(state)
            is ScanState.Failed -> renderFailed(state)
        }
    }

    private fun renderFailed(state: ScanState.Failed) {
        resultPanel.visibility = View.GONE
        scanProgress.visibility = View.GONE
        captureButton.isEnabled = true
        pickButton.isEnabled = true

        val base = errorMessage(state.reason, state.code)
        showStatus(if (state.details.isNullOrBlank()) base else "$base\n${state.details}")
    }

    private fun renderIdle() {
        resultPanel.visibility = View.GONE
        scanProgress.visibility = View.GONE
        scanStatus.visibility = View.GONE
        captureButton.isEnabled = true
        pickButton.isEnabled = true
        detectionOverlay.clear()
        shownPhoto = null
        lastResult = null
        resultZoom.reset()
        setHighlight(null)
        setManualMode(false)
        showingRejected = false
        selectedRejectedId = null
    }

    private fun renderAnalyzing() {
        resultPanel.visibility = View.GONE
        scanProgress.visibility = View.VISIBLE
        captureButton.isEnabled = false
        pickButton.isEnabled = false
        showStatus(getString(R.string.camera_analyzing))
    }

    private fun renderDone(state: ScanState.Done) {
        currentSetParts = state.setParts

        scanProgress.visibility = View.GONE
        scanStatus.visibility = View.GONE
        captureButton.isEnabled = true
        pickButton.isEnabled = true

        if (state.photo !== shownPhoto) {
            // Nowe zdjęcie: pokazujemy je w całości. Przy potwierdzaniu klocków
            // na tym samym zdjęciu powiększenie zostaje.
            shownPhoto = state.photo
            resultImage.setImageBitmap(state.photo)
            resultZoom.reset()
            setHighlight(null)
            setManualMode(false)
            showingRejected = false
            selectedRejectedId = null
        }
        lastResult = state.result
        detectionOverlay.setDetections(
            state.result.accepted,
            state.result.imageWidth,
            state.result.imageHeight
        )
        detectionsAdapter.submitList(state.result.detections)
        rejectedAdapter.setParts = state.setParts
        rejectedAdapter.submitList(state.result.rejected)
        resultHeader.text = buildString {
            append(headerText(state.result))
            if (state.result.modelName.isNotEmpty()) {
                append('\n')
                append(
                    getString(
                        R.string.result_model_format,
                        state.result.modelName,
                        state.result.inferenceMs.toInt()
                    )
                )
            }
            if (state.result.setFromCache) {
                append('\n')
                append(getString(R.string.set_from_cache_notice))
            }
        }
        verifyButton.text = if (state.result.verified) {
            state.result.bricksOnPhoto?.let { getString(R.string.verify_done_count_format, it) }
                ?: getString(R.string.verify_done)
        } else {
            getString(R.string.verify_button)
        }
        applyListMode(state.result)
        resultPanel.visibility = View.VISIBLE
    }

    /** Przełącza listę i zdjęcie między wykryciami a odrzuconymi automatycznie. */
    private fun setRejectedMode(enabled: Boolean) {
        showingRejected = enabled
        selectedRejectedId = null
        setHighlight(null)
        setManualMode(false)
        resultZoom.animateReset()
        lastResult?.let { applyListMode(it) }
    }

    private fun applyListMode(result: ScanResult) {
        detectionOverlay.setRejected(result.rejected, showingRejected)
        detectionOverlay.setHighlightedRejected(selectedRejectedId)
        rejectedAdapter.selectedId = selectedRejectedId
        val wantedAdapter = if (showingRejected) rejectedAdapter else detectionsAdapter
        if (detectionsList.adapter !== wantedAdapter) detectionsList.adapter = wantedAdapter
        manualButton.visibility = if (showingRejected) View.GONE else View.VISIBLE
        rejectedButton.text = if (showingRejected) {
            getString(R.string.rejected_hide)
        } else {
            getString(R.string.rejected_show_format, result.rejected.size)
        }
        rejectedButton.isEnabled = showingRejected || result.rejected.isNotEmpty()
    }

    private fun toggleRejectedHighlight(item: com.example.legoscanner.data.RejectedDetection) {
        if (selectedRejectedId == item.id) {
            selectedRejectedId = null
            resultZoom.animateReset()
        } else {
            selectedRejectedId = item.id
            detectionOverlay.sourceToView(item.box)?.let { resultZoom.zoomToRect(it) }
        }
        detectionOverlay.setHighlightedRejected(selectedRejectedId)
        rejectedAdapter.selectedId = selectedRejectedId
    }

    /** Błędne odrzucenie: użytkownik wskazuje, jaki klocek leży w tym miejscu. */
    private fun showRestorePicker(item: com.example.legoscanner.data.RejectedDetection) {
        val parts = currentSetParts
        if (parts.isEmpty()) return
        PartPickerSheet(
            context = requireContext(),
            subtitle = getString(
                R.string.restore_pick_subtitle_format,
                item.partNum,
                (item.confidence * 100).toInt()
            ),
            suggestedPartNum = item.partNum,
            parts = parts,
            onPicked = { part -> viewModel.restoreRejected(item.id, part) }
        ).show()
    }

    /** Zakończenie sprawdzania zdjęcia, z liczbą klocków faktycznie na nim leżących. */
    private fun showVerifyDialog() {
        val result = lastResult ?: return
        val input = android.widget.EditText(requireContext()).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.verify_count_hint)
            result.bricksOnPhoto?.let { setText(it.toString()) }
        }
        val container = android.widget.FrameLayout(requireContext()).apply {
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, 0, padding, 0)
            addView(input)
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.verify_title)
            .setMessage(R.string.verify_message)
            .setView(container)
            .setPositiveButton(R.string.verify_confirm) { _, _ ->
                viewModel.markVerified(input.text.toString().trim().toIntOrNull())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Tryb ręcznego zaznaczania klocka pominiętego przez model. */
    private fun setManualMode(enabled: Boolean) {
        manualBoxView.drawingEnabled = enabled
        manualButton.setText(if (enabled) R.string.manual_cancel else R.string.manual_add)
        zoomHint.setText(if (enabled) R.string.manual_hint else R.string.zoom_hint)
    }

    private fun onManualBoxDrawn(viewRect: RectF) {
        setManualMode(false)
        val sourceBox = detectionOverlay.viewToSource(viewRect)
        if (sourceBox == null || currentSetParts.isEmpty()) {
            Toast.makeText(requireContext(), R.string.manual_outside_photo, Toast.LENGTH_SHORT).show()
            return
        }
        PartPickerSheet(
            context = requireContext(),
            subtitle = getString(R.string.manual_pick_subtitle),
            suggestedPartNum = null,
            parts = currentSetParts,
            onPicked = { part -> viewModel.addManual(sourceBox, part) }
        ).show()
    }

        /** Kliknięcie tego samego klocka drugi raz wyłącza wyróżnienie, innego – przenosi je. */
    private fun toggleHighlight(detection: Detection) {
        if (selectedDetectionId == detection.id) {
            setHighlight(null)
            resultZoom.animateReset()
        } else {
            setHighlight(detection.id)
            // Przybliżenie i przesunięcie zdjęcia na wybrany klocek.
            detectionOverlay.sourceToView(detection.box)?.let { resultZoom.zoomToRect(it) }
        }
    }

    private fun setHighlight(id: Int?) {
        selectedDetectionId = id
        detectionsAdapter.selectedId = id
        detectionOverlay.setHighlighted(id)
    }

        private fun headerText(result: ScanResult): String {
        if (result.detections.isEmpty()) return getString(R.string.result_nothing)

        val counted = result.detections.count {
            it.status == DetectionStatus.AUTO_ACCEPTED ||
                it.status == DetectionStatus.CONFIRMED ||
                it.status == DetectionStatus.CORRECTED ||
                it.status == DetectionStatus.MANUAL ||
                it.status == DetectionStatus.RESTORED
        }
        return getString(
            R.string.result_summary_format,
            counted,
            result.needingReview.size,
            result.rejected.size
        )
    }

    private fun showManualPicker(detection: Detection) {
        val parts = currentSetParts
        if (parts.isEmpty()) return

        PartPickerSheet(
            context = requireContext(),
            detection = detection,
            parts = parts,
            onPicked = { viewModel.correct(detection, it) },
            onDismissDetection = { viewModel.dismiss(detection) }
        ).show()
    }

    /** Zmiana klocka już zaliczonego – ten sam panel wyboru, z aktualnym wyborem w podtytule. */
    private fun showChangePicker(detection: Detection) {
        val parts = currentSetParts
        if (parts.isEmpty()) return

        PartPickerSheet(
            context = requireContext(),
            subtitle = getString(
                R.string.change_pick_subtitle_format,
                detection.matchedPart.name,
                detection.matchedPart.colorName
            ),
            suggestedPartNum = detection.partNum,
            parts = parts,
            onPicked = { viewModel.change(detection, it) },
            onDismissDetection = { viewModel.dismiss(detection) }
        ).show()
    }

        private fun errorMessage(reason: ScanErrorReason, code: Int): String = when (reason) {
        ScanErrorReason.NOT_CONFIGURED -> getString(R.string.scan_error_not_configured)
        ScanErrorReason.NO_NETWORK -> getString(R.string.scan_error_no_network)
        ScanErrorReason.MODEL_MISSING -> getString(R.string.scan_error_model_missing)
        ScanErrorReason.MODEL_UNSUPPORTED -> getString(R.string.scan_error_model_unsupported)
        ScanErrorReason.SERVER_ERROR -> getString(R.string.scan_error_server, code)
        ScanErrorReason.IMAGE_READ -> getString(R.string.camera_pick_failed)
        ScanErrorReason.UNKNOWN -> getString(R.string.scan_error_unknown)
    }

    private fun showStatus(text: String) {
        scanStatus.text = text
        scanStatus.visibility = View.VISIBLE
    }
}

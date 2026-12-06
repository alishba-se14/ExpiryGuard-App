package com.iiui.expiryguard.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.snackbar.Snackbar
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.iiui.expiryguard.R
import com.iiui.expiryguard.data.AppExecutors
import com.iiui.expiryguard.data.DatabaseHandler
import com.iiui.expiryguard.databinding.FragmentScanBinding
import com.iiui.expiryguard.logic.DateParser
import com.iiui.expiryguard.logic.Validators
import com.iiui.expiryguard.model.Category
import com.iiui.expiryguard.model.Item
import com.iiui.expiryguard.model.ItemState
import com.iiui.expiryguard.model.Product
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * P2 Scan & Add Item screen.
 *
 * Offline CameraX + ML Kit scanning pipeline (explained for viva):
 * 1. CameraX Preview streams frames to PreviewView inside the rounded viewfinder card.
 * 2. Barcode mode binds ImageAnalysis -> ML Kit BarcodeScanning -> DatabaseHandler.findProductByBarcode().
 *    Detected barcodes only identify the product (name & category); expiry date stays separate.
 * 3. Expiry date mode binds ImageCapture -> user taps "Read date" -> ML Kit TextRecognition ->
 *    DateParser.parseExpiryDate() extracts candidate date near EXP / USE BY / BB keywords.
 * 4. Parsed values ONLY prefill the review form; the user always reviews/edits and taps "Save item".
 * 5. Saving inserts the Item and remembers any scanned barcode in the `products` table (INSERT OR REPLACE).
 */
class ScanFragment : Fragment() {

    private enum class ScanMode {
        BARCODE,
        EXPIRY_DATE
    }

    private var _binding: FragmentScanBinding? = null
    private val binding get() = _binding!!

    private lateinit var db: DatabaseHandler
    private lateinit var cameraExecutor: ExecutorService

    private val barcodeScanner by lazy { BarcodeScanning.getClient() }
    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null

    private var scanMode: ScanMode = ScanMode.BARCODE
    private var scannedBarcode: String? = null
    private var selectedCategory: Category = Category.GROCERY
    private var selectedExpiryDate: LocalDate? = null

    private var manualModeChosen = false
    private var hasPromptedPermission = false
    private var permissionDeniedOnce = false
    private var isProcessingBarcode = false
    private var lastDetectedBarcode: String? = null
    private var lastBarcodeTimeMs: Long = 0L

    private val displayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (_binding == null || !isAdded) return@registerForActivityResult
        if (granted) {
            manualModeChosen = false
            permissionDeniedOnce = false
            showCameraPreviewState()
            startCamera()
        } else {
            permissionDeniedOnce = true
            manualModeChosen = true
            showCameraOffState(R.string.scan_camera_off_title, showEnableButton = true)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentScanBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        db = DatabaseHandler.getInstance(requireContext())
        cameraExecutor = Executors.newSingleThreadExecutor()

        restoreState(savedInstanceState)
        setupToolbar()
        setupSegmentedModes()
        setupFormControls()
        setupPermissionDialogListener()
        setupCameraActions()

        applyModeUi()
        updateBarcodeBadgeUi()
        refreshExpiryDisplay()

        if (hasCameraPermission()) {
            showCameraPreviewState()
            startCamera()
        } else {
            showCameraOffState(R.string.scan_camera_off_title, showEnableButton = true)
            if (!hasPromptedPermission && !manualModeChosen) {
                hasPromptedPermission = true
                CameraPermissionDialog.newInstance()
                    .show(childFragmentManager, CameraPermissionDialog.TAG)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null && hasCameraPermission() && cameraProvider == null) {
            manualModeChosen = false
            showCameraPreviewState()
            startCamera()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SCAN_MODE, scanMode.name)
        outState.putString(STATE_BARCODE, scannedBarcode)
        outState.putString(STATE_CATEGORY, selectedCategory.name)
        outState.putString(STATE_EXPIRY, selectedExpiryDate?.toString())
        outState.putBoolean(STATE_MANUAL_MODE, manualModeChosen)
        outState.putBoolean(STATE_PROMPTED_PERMISSION, hasPromptedPermission)
        outState.putBoolean(STATE_PERMISSION_DENIED_ONCE, permissionDeniedOnce)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cameraProvider?.unbindAll()
        cameraProvider = null
        imageCapture = null
        cameraExecutor.shutdown()
        runCatching { barcodeScanner.close() }
        runCatching { textRecognizer.close() }
        _binding = null
    }

    private fun restoreState(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) {
            selectedCategory = Category.GROCERY
            binding.actvCategory.setText(getString(selectedCategory.labelRes), false)
            binding.etQuantity.setText("1")
            return
        }

        scanMode = savedInstanceState.getString(STATE_SCAN_MODE)
            ?.let { runCatching { ScanMode.valueOf(it) }.getOrNull() }
            ?: ScanMode.BARCODE
        scannedBarcode = savedInstanceState.getString(STATE_BARCODE)
        selectedCategory = savedInstanceState.getString(STATE_CATEGORY)
            ?.let { runCatching { Category.valueOf(it) }.getOrNull() }
            ?: Category.GROCERY
        selectedExpiryDate = savedInstanceState.getString(STATE_EXPIRY)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        manualModeChosen = savedInstanceState.getBoolean(STATE_MANUAL_MODE, false)
        hasPromptedPermission = savedInstanceState.getBoolean(STATE_PROMPTED_PERMISSION, false)
        permissionDeniedOnce = savedInstanceState.getBoolean(STATE_PERMISSION_DENIED_ONCE, false)

        binding.actvCategory.setText(getString(selectedCategory.labelRes), false)
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener {
            (activity as? MainActivity)?.selectTab(MainActivity.TAB_HOME)
        }
    }

    private fun setupSegmentedModes() {
        binding.tabBarcode.setOnClickListener { switchScanMode(ScanMode.BARCODE) }
        binding.tabExpiryDate.setOnClickListener { switchScanMode(ScanMode.EXPIRY_DATE) }
    }

    private fun switchScanMode(targetMode: ScanMode) {
        if (scanMode == targetMode) return
        scanMode = targetMode
        // Allow re-scanning a barcode cleanly when returning to Barcode mode
        if (targetMode == ScanMode.BARCODE) {
            lastDetectedBarcode = null
        }
        applyModeUi()
        if (hasCameraPermission() && cameraProvider != null) {
            bindCameraUseCases()
        }
    }

    private fun applyModeUi() {
        val ctx = requireContext()
        val primaryColor = ContextCompat.getColor(ctx, R.color.eg_primary)
        val onPrimaryColor = ContextCompat.getColor(ctx, R.color.eg_on_primary)
        val textPrimaryColor = ContextCompat.getColor(ctx, R.color.eg_text_primary)

        val isBarcode = scanMode == ScanMode.BARCODE
        if (isBarcode) {
            binding.tabBarcode.backgroundTintList = ColorStateList.valueOf(primaryColor)
            binding.tabBarcode.setTextColor(onPrimaryColor)
            binding.tabExpiryDate.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.tabExpiryDate.setTextColor(textPrimaryColor)

            binding.btnCaptureExpiry.visibility = View.GONE
            binding.tvScanHint.setText(R.string.scan_hint_barcode)
        } else {
            binding.tabExpiryDate.backgroundTintList = ColorStateList.valueOf(primaryColor)
            binding.tabExpiryDate.setTextColor(onPrimaryColor)
            binding.tabBarcode.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.tabBarcode.setTextColor(textPrimaryColor)

            binding.btnCaptureExpiry.visibility = if (hasCameraPermission()) View.VISIBLE else View.GONE
            binding.tvScanHint.setText(R.string.scan_hint_expiry)
        }
    }

    private fun setupFormControls() {
        val categories = Category.entries
        val labels = categories.map { getString(it.labelRes) }
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, labels)
        binding.actvCategory.setAdapter(adapter)
        binding.actvCategory.setOnItemClickListener { _, _, position, _ ->
            selectedCategory = categories[position]
        }

        binding.tilQuantity.setStartIconOnClickListener {
            val current = binding.etQuantity.text?.toString()?.trim()?.toIntOrNull() ?: 1
            val next = (current - 1).coerceIn(1, 9999)
            binding.etQuantity.setText(next.toString())
            binding.tilQuantity.error = null
        }

        binding.tilQuantity.setEndIconOnClickListener {
            val current = binding.etQuantity.text?.toString()?.trim()?.toIntOrNull() ?: 0
            val next = (current + 1).coerceIn(1, 9999)
            binding.etQuantity.setText(next.toString())
            binding.tilQuantity.error = null
        }

        binding.etExpiry.setOnClickListener { openDatePicker() }
        binding.tilExpiry.setStartIconOnClickListener { openDatePicker() }

        binding.etName.doAfterTextChanged { binding.tilName.error = null }
        binding.etQuantity.doAfterTextChanged { binding.tilQuantity.error = null }

        binding.btnClearBarcode.setOnClickListener {
            scannedBarcode = null
            lastDetectedBarcode = null
            updateBarcodeBadgeUi()
            if (scanMode == ScanMode.BARCODE) {
                binding.tvScanHint.setText(R.string.scan_hint_barcode)
            }
        }

        binding.btnSave.setOnClickListener { saveItem() }
    }

    private fun setupPermissionDialogListener() {
        childFragmentManager.setFragmentResultListener(
            CameraPermissionDialog.REQUEST_CAMERA_PERMISSION,
            viewLifecycleOwner
        ) { _, bundle ->
            when (bundle.getString(CameraPermissionDialog.RESULT_ACTION)) {
                CameraPermissionDialog.ACTION_ALLOW_CAMERA -> {
                    requestCameraPermissionOrSettings()
                }
                CameraPermissionDialog.ACTION_ENTER_MANUALLY -> {
                    manualModeChosen = true
                    showCameraOffState(R.string.scan_camera_off_title, showEnableButton = true)
                    binding.etName.requestFocus()
                }
            }
        }
    }

    private fun setupCameraActions() {
        binding.btnAllowCameraFallback.setOnClickListener {
            requestCameraPermissionOrSettings()
        }
        binding.btnCaptureExpiry.setOnClickListener {
            captureAndReadExpiryDate()
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCameraPermissionOrSettings() {
        val canAskSystemPrompt = !permissionDeniedOnce ||
            shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        if (canAskSystemPrompt) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            val settingsIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", requireContext().packageName, null)
            )
            startActivity(settingsIntent)
        }
    }

    private fun showCameraPreviewState() {
        binding.layoutCameraOff.visibility = View.GONE
        binding.previewView.visibility = View.VISIBLE
        binding.overlayViewfinder.visibility = View.VISIBLE
        binding.btnCaptureExpiry.visibility =
            if (scanMode == ScanMode.EXPIRY_DATE) View.VISIBLE else View.GONE
    }

    private fun showCameraOffState(messageRes: Int, showEnableButton: Boolean) {
        binding.previewView.visibility = View.INVISIBLE
        binding.overlayViewfinder.visibility = View.GONE
        binding.layoutCameraOff.visibility = View.VISIBLE
        binding.tvCameraOffMessage.setText(messageRes)
        binding.btnAllowCameraFallback.visibility = if (showEnableButton) View.VISIBLE else View.GONE
    }

    // -------------------------------------------------------------------------
    // CameraX Lifecycle & Use-Case Binding
    // -------------------------------------------------------------------------

    private fun startCamera() {
        val ctx = context ?: return
        val providerFuture = ProcessCameraProvider.getInstance(ctx)
        providerFuture.addListener({
            if (_binding == null || !isAdded || view == null) return@addListener
            try {
                cameraProvider = providerFuture.get()
                bindCameraUseCases()
            } catch (_: Exception) {
                showCameraOffState(R.string.scan_camera_unavailable, showEnableButton = false)
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    private fun bindCameraUseCases() {
        val provider = cameraProvider ?: return
        if (_binding == null || !isAdded || view == null) return

        val preview = Preview.Builder()
            .build()
            .also { it.surfaceProvider = binding.previewView.surfaceProvider }

        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        provider.unbindAll()

        try {
            if (scanMode == ScanMode.BARCODE) {
                imageCapture = null
                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                            analyzeBarcodeFrame(imageProxy)
                        }
                    }

                provider.bindToLifecycle(
                    viewLifecycleOwner,
                    cameraSelector,
                    preview,
                    imageAnalysis
                )
            } else {
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture

                provider.bindToLifecycle(
                    viewLifecycleOwner,
                    cameraSelector,
                    preview,
                    capture
                )
            }
        } catch (_: Exception) {
            showCameraOffState(R.string.scan_camera_unavailable, showEnableButton = false)
        }
    }

    // -------------------------------------------------------------------------
    // ML Kit Pipeline 1: Live Barcode Detection -> Learned Product Lookup
    // -------------------------------------------------------------------------

    @OptIn(ExperimentalGetImage::class)
    private fun analyzeBarcodeFrame(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || scanMode != ScanMode.BARCODE || isProcessingBarcode) {
            imageProxy.close()
            return
        }

        isProcessingBarcode = true
        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

        barcodeScanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val rawValue = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue?.trim()
                if (!rawValue.isNullOrEmpty()) {
                    val now = System.currentTimeMillis()
                    val isCooldownActive = rawValue == lastDetectedBarcode &&
                        (now - lastBarcodeTimeMs) < BARCODE_COOLDOWN_MS
                    if (!isCooldownActive) {
                        lastDetectedBarcode = rawValue
                        lastBarcodeTimeMs = now
                        onBarcodeDetected(rawValue)
                    }
                }
            }
            .addOnCompleteListener {
                isProcessingBarcode = false
                // Always close the ImageProxy so CameraX can deliver the next frame.
                imageProxy.close()
            }
    }

    private fun onBarcodeDetected(barcode: String) {
        AppExecutors.diskIO.execute {
            val learnedProduct = db.findProductByBarcode(barcode)
            AppExecutors.runOnMain {
                if (_binding == null || !isAdded) return@runOnMain

                triggerShortVibration()
                scannedBarcode = barcode
                updateBarcodeBadgeUi()

                if (learnedProduct != null) {
                    binding.etName.setText(learnedProduct.name)
                    binding.tilName.error = null
                    selectedCategory = learnedProduct.category
                    binding.actvCategory.setText(getString(learnedProduct.category.labelRes), false)
                    binding.tvScanHint.text = getString(
                        R.string.scan_product_matched_format,
                        learnedProduct.name
                    )
                } else {
                    binding.tvScanHint.setText(R.string.scan_product_new_barcode)
                    if (binding.etName.text.isNullOrBlank()) {
                        binding.etName.requestFocus()
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // ML Kit Pipeline 2: Still Capture -> OCR Text Recognition -> DateParser
    // -------------------------------------------------------------------------

    private fun captureAndReadExpiryDate() {
        val capture = imageCapture ?: return
        val bindingRef = _binding ?: return

        bindingRef.btnCaptureExpiry.isEnabled = false
        bindingRef.tvScanHint.setText(R.string.scan_reading_date)

        capture.takePicture(
            cameraExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                @OptIn(ExperimentalGetImage::class)
                override fun onCaptureSuccess(imageProxy: ImageProxy) {
                    val mediaImage = imageProxy.image
                    if (mediaImage == null) {
                        imageProxy.close()
                        showOcrFailure()
                        return
                    }

                    val inputImage = InputImage.fromMediaImage(
                        mediaImage,
                        imageProxy.imageInfo.rotationDegrees
                    )
                    textRecognizer.process(inputImage)
                        .addOnSuccessListener { visionText ->
                            val parsedDate = DateParser.parseExpiryDate(visionText.text)
                            AppExecutors.runOnMain {
                                if (_binding == null || !isAdded) return@runOnMain
                                binding.btnCaptureExpiry.isEnabled = true
                                if (parsedDate != null) {
                                    // OCR only prefills the date field; user always verifies and saves.
                                    selectedExpiryDate = parsedDate
                                    refreshExpiryDisplay()
                                    val formatted = parsedDate.format(displayFormatter)
                                    binding.tvScanHint.text = getString(
                                        R.string.scan_date_detected_format,
                                        formatted
                                    )
                                    triggerShortVibration()
                                } else {
                                    binding.tvScanHint.setText(R.string.scan_date_not_found)
                                    showFragmentSnackbar(R.string.scan_date_not_found)
                                }
                            }
                        }
                        .addOnFailureListener {
                            showOcrFailure()
                        }
                        .addOnCompleteListener {
                            imageProxy.close()
                        }
                }

                override fun onError(exception: ImageCaptureException) {
                    showOcrFailure()
                }
            }
        )
    }

    private fun showOcrFailure() {
        AppExecutors.runOnMain {
            if (_binding == null || !isAdded) return@runOnMain
            binding.btnCaptureExpiry.isEnabled = true
            binding.tvScanHint.setText(R.string.scan_date_not_found)
            showFragmentSnackbar(R.string.scan_date_not_found)
        }
    }

    // -------------------------------------------------------------------------
    // Review Form & Save
    // -------------------------------------------------------------------------

    private fun updateBarcodeBadgeUi() {
        val code = scannedBarcode
        if (code.isNullOrBlank()) {
            binding.layoutBarcodeBadge.visibility = View.GONE
        } else {
            binding.layoutBarcodeBadge.visibility = View.VISIBLE
            binding.tvBarcodeBadge.text = getString(R.string.scan_barcode_badge_format, code)
        }
    }

    private fun openDatePicker() {
        val initialDate = selectedExpiryDate ?: LocalDate.now()
        val initialUtcMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.hint_expiry_date)
            .setSelection(initialUtcMillis)
            .build()

        picker.addOnPositiveButtonClickListener { utcMillis ->
            selectedExpiryDate = Instant.ofEpochMilli(utcMillis)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
            refreshExpiryDisplay()
        }

        picker.show(childFragmentManager, TAG_DATE_PICKER)
    }

    private fun refreshExpiryDisplay() {
        val date = selectedExpiryDate
        if (date != null) {
            binding.etExpiry.setText(date.format(displayFormatter))
            binding.tilExpiry.error = null
            val expiryCheck = Validators.validateExpiryDate(date)
            binding.tilExpiry.helperText = if (expiryCheck.isPastWarning) {
                getString(R.string.warning_past_date)
            } else {
                null
            }
        } else {
            binding.etExpiry.setText("")
            binding.tilExpiry.helperText = null
        }
    }

    private fun saveItem() {
        val nameRaw = binding.etName.text?.toString().orEmpty()
        val qtyRaw = binding.etQuantity.text?.toString().orEmpty()

        val nameResult = Validators.validateItemName(nameRaw)
        val qtyResult = Validators.validateQuantity(qtyRaw)
        val expiryResult = Validators.validateExpiryDate(selectedExpiryDate)

        var hasError = false
        if (!nameResult.isValid) {
            binding.tilName.error = getString(R.string.error_item_name_required)
            hasError = true
        }
        if (!qtyResult.isValid) {
            binding.tilQuantity.error = getString(R.string.error_quantity_invalid)
            hasError = true
        }
        if (!expiryResult.isValid) {
            binding.tilExpiry.error = getString(R.string.error_expiry_required)
            hasError = true
        }
        if (hasError) return

        val expiryDate = selectedExpiryDate ?: return
        val trimmedName = nameRaw.trim()
        val barcodeToSave = scannedBarcode?.trim()?.takeIf { it.isNotEmpty() }

        binding.btnSave.isEnabled = false

        AppExecutors.diskIO.execute {
            val insertedId = runCatching {
                val newItem = Item(
                    name = trimmedName,
                    category = selectedCategory,
                    quantity = qtyResult.value,
                    expiryDate = expiryDate,
                    barcode = barcodeToSave,
                    state = ItemState.ACTIVE,
                    createdAt = System.currentTimeMillis()
                )
                val id = db.insertItem(newItem)
                if (id > 0L && barcodeToSave != null) {
                    // Remember barcode -> name & category mapping for future scans
                    db.saveProduct(
                        Product(
                            barcode = barcodeToSave,
                            name = trimmedName,
                            category = selectedCategory
                        )
                    )
                }
                id
            }.getOrDefault(-1L)

            AppExecutors.runOnMain {
                if (_binding == null || !isAdded) return@runOnMain
                binding.btnSave.isEnabled = true
                if (insertedId > 0L) {
                    (activity as? MainActivity)?.onItemSavedFromScan(trimmedName)
                } else {
                    showFragmentSnackbar(R.string.error_save_item_failed)
                }
            }
        }
    }

    private fun showFragmentSnackbar(messageRes: Int) {
        val root = _binding?.scanRoot ?: return
        Snackbar.make(root, messageRes, Snackbar.LENGTH_SHORT).show()
    }

    private fun triggerShortVibration() {
        val ctx = context ?: return
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(
                VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    companion object {
        private const val BARCODE_COOLDOWN_MS = 1800L
        private const val TAG_DATE_PICKER = "scan_expiry_date_picker"

        private const val STATE_SCAN_MODE = "state_scan_mode"
        private const val STATE_BARCODE = "state_barcode"
        private const val STATE_CATEGORY = "state_category"
        private const val STATE_EXPIRY = "state_expiry"
        private const val STATE_MANUAL_MODE = "state_manual_mode"
        private const val STATE_PROMPTED_PERMISSION = "state_prompted_permission"
        private const val STATE_PERMISSION_DENIED_ONCE = "state_permission_denied_once"
    }
}

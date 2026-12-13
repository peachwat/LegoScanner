package com.example.legoscanner.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.RectF
import com.example.legoscanner.data.BoundingBox
import com.example.legoscanner.util.ColorMatcher
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.legoscanner.data.Detection
import com.example.legoscanner.data.DetectionFailedException
import com.example.legoscanner.data.DetectionRepository
import com.example.legoscanner.data.Detector
import com.example.legoscanner.data.ModelChoice
import com.example.legoscanner.data.ModelStore
import com.example.legoscanner.data.OfflineModelMissingException
import com.example.legoscanner.data.OfflineModelUnsupportedException
import com.example.legoscanner.data.OnDeviceDetector
import com.example.legoscanner.data.RoboflowDetector
import com.example.legoscanner.data.DetectionStatus
import com.example.legoscanner.data.NoNetworkException
import com.example.legoscanner.data.PartRow
import com.example.legoscanner.data.PartsRepository
import com.example.legoscanner.data.ProgressStore
import com.example.legoscanner.data.HistoryStore
import com.example.legoscanner.data.RejectionReason
import com.example.legoscanner.data.RejectionVerdict
import com.example.legoscanner.data.RejectedDetection
import com.example.legoscanner.data.RejectedEntry
import com.example.legoscanner.data.RoboflowNotConfiguredException
import com.example.legoscanner.data.ScanEntry
import com.example.legoscanner.data.ScanRecord
import com.example.legoscanner.data.ScanResult
import com.example.legoscanner.data.SetStore
import com.example.legoscanner.util.PreparedImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ScanState {
    data object Idle : ScanState
    data object Analyzing : ScanState
    data class Done(
        val result: ScanResult,
        val photo: Bitmap,
        val setParts: List<PartRow>
    ) : ScanState
    data class Failed(
        val reason: ScanErrorReason,
        val code: Int = 0,
        val details: String? = null
    ) : ScanState
}

enum class ScanErrorReason {
    NOT_CONFIGURED,
    NO_NETWORK,
    MODEL_MISSING,
    MODEL_UNSUPPORTED,
    SERVER_ERROR,
    IMAGE_READ,
    UNKNOWN
}

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val progressStore = ProgressStore(application)
    private val setStore = SetStore(application)
    private val historyStore = HistoryStore(application)
    private val modelStore = ModelStore(application)
    private val detectionRepository = DetectionRepository()
    private val roboflowDetector = RoboflowDetector()
    private val partsRepository = PartsRepository(
        progressStore = progressStore,
        cacheDir = java.io.File(application.filesDir, "sets")
    )

    private val _modelChoice = MutableStateFlow(modelStore.choice)
    val modelChoice: StateFlow<ModelChoice> = _modelChoice.asStateFlow()

    /** Czy w aplikacji jest plik modelu offline (assets/lego_model.tflite). */
    val offlineModelAvailable: Boolean = OnDeviceDetector.isAvailable(application)

    fun selectModel(choice: ModelChoice) {
        modelStore.choice = choice
        _modelChoice.value = choice
    }

    private fun currentDetector(): Detector = when (modelStore.choice) {
        ModelChoice.CLOUD -> roboflowDetector
        ModelChoice.OFFLINE -> OnDeviceDetector.get(getApplication<Application>())
    }

    private var currentRecordId: Long = 0L
    private var currentAnalysisNo: Int = 0

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    fun analyze(image: PreparedImage) {
        _scanState.value = ScanState.Analyzing

        viewModelScope.launch {
            _scanState.value = try {
                val setParts = partsRepository.loadSetParts(setStore.setNum)
                // Pierwsze wczytanie modelu offline (~20 MB) – poza wątkiem UI.
                val detector = withContext(Dispatchers.Default) { currentDetector() }
                val result = detectionRepository.detect(
                    detector,
                    image.base64,
                    image.bitmap,
                    setParts
                ).copy(
                    photoName = image.name,
                    setFromCache = partsRepository.lastLoadedFromCache
                )
                applyAutoAccepted(result)
                currentRecordId = System.currentTimeMillis()
                currentAnalysisNo = historyStore.nextAnalysisNumber()
                saveToHistory(result)
                ScanState.Done(result, image.bitmap, setParts)
            } catch (_: RoboflowNotConfiguredException) {
                ScanState.Failed(ScanErrorReason.NOT_CONFIGURED)
            } catch (_: NoNetworkException) {
                ScanState.Failed(ScanErrorReason.NO_NETWORK)
            } catch (_: OfflineModelMissingException) {
                ScanState.Failed(ScanErrorReason.MODEL_MISSING)
            } catch (e: OfflineModelUnsupportedException) {
                ScanState.Failed(ScanErrorReason.MODEL_UNSUPPORTED, details = e.message)
            } catch (e: DetectionFailedException) {
                ScanState.Failed(ScanErrorReason.SERVER_ERROR, e.code, e.serverMessage)
            } catch (e: Exception) {
                ScanState.Failed(ScanErrorReason.UNKNOWN, details = e.message?.take(300))
            }
        }
    }

    fun confirm(detection: Detection) {
        increment(detection.matchedPart)
        updateStatus(detection.id) { it.copy(status = DetectionStatus.CONFIRMED) }
    }

    fun correct(detection: Detection, chosenPart: PartRow) {
        increment(chosenPart)
        updateStatus(detection.id) {
            it.copy(matchedPart = chosenPart, status = DetectionStatus.CORRECTED)
        }
    }

    /**
     * Dodaje klocek, którego model nie zauważył. [box] jest w układzie współrzędnych wyniku
     * (ScanResult.imageWidth × imageHeight), tak jak ramki z modelu.
     */
    fun addManual(box: RectF, part: PartRow) {
        val current = _scanState.value as? ScanState.Done ?: return
        val result = current.result
        val photo = current.photo

        val toBitmapX = photo.width.toFloat() / result.imageWidth
        val toBitmapY = photo.height.toFloat() / result.imageHeight
        val sampledColor = ColorMatcher.dominantColor(
            photo,
            box.left * toBitmapX,
            box.top * toBitmapY,
            box.width() * toBitmapX,
            box.height() * toBitmapY
        )

        val detection = Detection(
            id = (result.detections.maxOfOrNull { it.id } ?: -1) + 1,
            partNum = part.partNum,
            className = part.partNum,
            confidence = 0f,
            box = BoundingBox(box.centerX(), box.centerY(), box.width(), box.height()),
            matchedPart = part,
            sampledColor = sampledColor,
            colorAmbiguous = false,
            colorCandidates = 1,
            status = DetectionStatus.MANUAL
        )

        increment(part)
        val newResult = result.copy(detections = result.detections + detection)
        _scanState.value = current.copy(result = newResult)
        saveToHistory(newResult)
    }

    /**
     * Zmiana klocka, który był już zaliczony (automatycznie, potwierdzony, poprawiony
     * albo dodany ręcznie) – np. gdy przez pomyłkę wybrano zły element z listy.
     */
    fun change(detection: Detection, newPart: PartRow) {
        val current = currentDetection(detection.id) ?: return
        if (current.status in COUNTED) decrement(current.matchedPart)
        increment(newPart)
        updateStatus(current.id) {
            it.copy(
                matchedPart = newPart,
                // Klocek dodany ręcznie lub przywrócony zachowuje swój status;
                // pozostałe to korekta wyniku modelu (pierwotny wynik zostaje w originalPart).
                status = when (it.status) {
                    DetectionStatus.MANUAL, DetectionStatus.RESTORED -> it.status
                    else -> DetectionStatus.CORRECTED
                }
            )
        }
    }

    /** Odrzucenie automatyczne było słuszne. Cofa ewentualne wcześniejsze przywrócenie. */
    fun markRejectionCorrect(rejectedId: Int) {
        val current = _scanState.value as? ScanState.Done ?: return
        val restored = current.result.detections.firstOrNull {
            it.restoredFromRejectedId == rejectedId && it.status == DetectionStatus.RESTORED
        }
        if (restored != null) decrement(restored.matchedPart)
        val newResult = current.result.copy(
            detections = current.result.detections.filterNot { it.restoredFromRejectedId == rejectedId },
            rejected = current.result.rejected.map {
                if (it.id == rejectedId) it.copy(verdict = RejectionVerdict.CORRECT) else it
            }
        )
        _scanState.value = current.copy(result = newResult)
        saveToHistory(newResult)
    }

    /**
     * Odrzucenie automatyczne było błędne: w tym miejscu leży klocek [part] z zestawu.
     * Klocek trafia do listy ze statusem RESTORED i jest wliczany do zestawu.
     */
    fun restoreRejected(rejectedId: Int, part: PartRow) {
        val current = _scanState.value as? ScanState.Done ?: return
        val result = current.result
        val rejected = result.rejected.firstOrNull { it.id == rejectedId } ?: return

        // Przy ponownym wyborze zastępujemy wcześniej przywrócony klocek.
        val previous = result.detections.firstOrNull { it.restoredFromRejectedId == rejectedId }
        if (previous != null && previous.status in COUNTED) decrement(previous.matchedPart)

        val photo = current.photo
        val toBitmapX = photo.width.toFloat() / result.imageWidth
        val toBitmapY = photo.height.toFloat() / result.imageHeight
        val sampledColor = ColorMatcher.dominantColor(
            photo,
            rejected.box.left * toBitmapX,
            rejected.box.top * toBitmapY,
            rejected.box.width * toBitmapX,
            rejected.box.height * toBitmapY
        )

        val others = result.detections.filterNot { it.restoredFromRejectedId == rejectedId }
        val detection = Detection(
            id = previous?.id ?: ((result.detections.maxOfOrNull { it.id } ?: -1) + 1),
            partNum = rejected.partNum,
            className = rejected.className,
            confidence = rejected.confidence,
            box = rejected.box,
            matchedPart = part,
            sampledColor = sampledColor,
            colorAmbiguous = false,
            colorCandidates = 1,
            status = DetectionStatus.RESTORED,
            restoredFromRejectedId = rejectedId
        )

        increment(part)
        val newResult = result.copy(
            detections = others + detection,
            rejected = result.rejected.map {
                if (it.id == rejectedId) it.copy(verdict = RejectionVerdict.WRONG) else it
            }
        )
        _scanState.value = current.copy(result = newResult)
        saveToHistory(newResult)
    }

    /**
     * Użytkownik sprawdził całe zdjęcie: wszystkie wykrycia (także zaliczone automatycznie)
     * i odrzucenia. [bricksOnPhoto] to liczba klocków faktycznie leżących na zdjęciu.
     */
    fun markVerified(bricksOnPhoto: Int?) {
        val current = _scanState.value as? ScanState.Done ?: return
        val newResult = current.result.copy(verified = true, bricksOnPhoto = bricksOnPhoto)
        _scanState.value = current.copy(result = newResult)
        saveToHistory(newResult)
    }

    fun dismiss(detection: Detection) {
        val current = currentDetection(detection.id) ?: return
        // Jeśli klocek był już wliczony do zestawu, cofamy to.
        if (current.status in COUNTED) decrement(current.matchedPart)
        updateStatus(current.id) { it.copy(status = DetectionStatus.DISMISSED) }
    }

    private fun currentDetection(id: Int): Detection? =
        (_scanState.value as? ScanState.Done)?.result?.detections?.firstOrNull { it.id == id }

    private fun decrement(part: PartRow) {
        progressStore.add(setStore.setNum, part.key, delta = -1, limit = part.required)
    }

    fun onImageReadFailed() {
        _scanState.value = ScanState.Failed(ScanErrorReason.IMAGE_READ)
    }

    fun reset() {
        _scanState.value = ScanState.Idle
    }

    private fun applyAutoAccepted(result: ScanResult) {
        result.detections
            .filter { it.status == DetectionStatus.AUTO_ACCEPTED }
            .forEach { increment(it.matchedPart) }
    }

    private fun increment(part: PartRow) {
        progressStore.add(setStore.setNum, part.key, delta = 1, limit = part.required)
    }

    private fun updateStatus(id: Int, transform: (Detection) -> Detection) {
        val current = _scanState.value as? ScanState.Done ?: return
        val updated = current.result.detections.map { if (it.id == id) transform(it) else it }
        val newResult = current.result.copy(detections = updated)
        _scanState.value = current.copy(result = newResult)
        saveToHistory(newResult)
    }

    private fun saveToHistory(result: ScanResult) {
        historyStore.save(
            ScanRecord(
                id = currentRecordId,
                setNum = setStore.setNum,
                timestamp = currentRecordId,
                entries = result.detections.map { it.toEntry() },
                rejectedNotInSet = result.rejected.count {
                    it.reason == RejectionReason.NOT_IN_SET
                },
                rejectedLowConfidence = result.rejected.count {
                    it.reason == RejectionReason.BELOW_THRESHOLD
                },
                model = result.modelName,
                inferenceMs = result.inferenceMs,
                analysisNo = currentAnalysisNo,
                photoName = result.photoName,
                imageWidth = result.imageWidth,
                imageHeight = result.imageHeight,
                setFromCache = result.setFromCache,
                verified = result.verified,
                bricksOnPhoto = result.bricksOnPhoto,
                rejected = result.rejected.map { it.toEntry() }
            )
        )
    }

    private fun Detection.toEntry() = ScanEntry(
        partNum = partNum,
        partName = matchedPart.name,
        colorName = matchedPart.colorName,
        confidence = confidence,
        colorAmbiguous = colorAmbiguous,
        status = status.name,
        correctedToPartNum = if (status == DetectionStatus.CORRECTED) matchedPart.partNum else null,
        correctedToColorName = if (status == DetectionStatus.CORRECTED) matchedPart.colorName else null,
        detectionId = id,
        modelClass = className.takeIf { status != DetectionStatus.MANUAL },
        originalPartNum = originalPart?.partNum ?: partNum.takeIf { status == DetectionStatus.RESTORED },
        originalColorName = originalPart?.colorName,
        finalPartNum = matchedPart.partNum,
        finalPartName = matchedPart.name,
        finalColorName = matchedPart.colorName,
        boxX = box.centerX,
        boxY = box.centerY,
        boxWidth = box.width,
        boxHeight = box.height,
        restoredFromRejectedId = restoredFromRejectedId
    )

    private fun RejectedDetection.toEntry() = RejectedEntry(
        rejectedId = id,
        modelClass = className,
        partNum = partNum,
        confidence = confidence,
        reason = reason.name,
        duplicateOfClass = duplicateOfClass,
        verdict = verdict?.name,
        boxX = box.centerX,
        boxY = box.centerY,
        boxWidth = box.width,
        boxHeight = box.height
    )

    private companion object {
        /** Statusy, przy których klocek jest już wliczony do postępu zestawu. */
        val COUNTED = setOf(
            DetectionStatus.AUTO_ACCEPTED,
            DetectionStatus.CONFIRMED,
            DetectionStatus.CORRECTED,
            DetectionStatus.MANUAL,
            DetectionStatus.RESTORED
        )
    }
}

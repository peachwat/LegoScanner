package com.example.legoscanner.data

/**
 * Jedna analiza zdjęcia zapisana w historii.
 *
 * Pola dodane później są nullowalne albo mają wartości domyślne, bo Gson przy odczycie
 * starszych zapisów nie wywołuje konstruktora i zostawia w nich null.
 */
data class ScanRecord(
    val id: Long,
    val setNum: String,
    val timestamp: Long,
    val entries: List<ScanEntry>,
    val rejectedNotInSet: Int,
    val rejectedLowConfidence: Int,
    /** Model użyty do skanu (null w starszych zapisach). */
    val model: String? = null,
    /** Czas rozpoznania w ms. */
    val inferenceMs: Long = 0,
    /** Kolejny numer analizy (1, 2, 3, …), 0 w starszych zapisach. */
    val analysisNo: Int = 0,
    /** Nazwa pliku zdjęcia. */
    val photoName: String? = null,
    /** Rozmiar obrazu, w którego układzie zapisane są ramki. */
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    /** true, jeśli lista elementów zestawu pochodziła z pamięci telefonu. */
    val setFromCache: Boolean = false,
    /** Użytkownik potwierdził, że sprawdził wszystkie wykrycia i odrzucenia. */
    val verified: Boolean = false,
    /** Liczba klocków leżących na zdjęciu, podana przez użytkownika (null = nie podano). */
    val bricksOnPhoto: Int? = null,
    /** Wszystkie wykrycia odrzucone automatycznie, z powodem i oceną użytkownika. */
    val rejected: List<RejectedEntry>? = null
) {
    private val allEntries: List<ScanEntry> get() = entries.orEmpty()
    private val allRejected: List<RejectedEntry> get() = rejected.orEmpty()

    /** Liczba wykryć modelu (bez klocków dodanych ręcznie i przywróconych). */
    val detected: Int
        get() = allEntries.count {
            it.status != DetectionStatus.MANUAL.name && it.status != DetectionStatus.RESTORED.name
        }

    val autoAccepted: Int get() = allEntries.count { it.status == DetectionStatus.AUTO_ACCEPTED.name }
    val confirmed: Int get() = allEntries.count { it.status == DetectionStatus.CONFIRMED.name }
    val corrected: Int get() = allEntries.count { it.status == DetectionStatus.CORRECTED.name }
    val dismissed: Int get() = allEntries.count { it.status == DetectionStatus.DISMISSED.name }
    val pending: Int get() = allEntries.count { it.status == DetectionStatus.NEEDS_REVIEW.name }

    /** Klocki, których model nie zauważył (false negatives) – dodane ręcznie. */
    val missedByModel: Int get() = allEntries.count { it.status == DetectionStatus.MANUAL.name }

    /** Klocki odrzucone automatycznie, które użytkownik uznał za błędnie odrzucone. */
    val restored: Int get() = allEntries.count { it.status == DetectionStatus.RESTORED.name }

    val counted: Int get() = autoAccepted + confirmed + corrected + missedByModel + restored

    val rejectedDuplicates: Int
        get() = allRejected.count { it.reason == RejectionReason.DUPLICATE.name }

    val rejectedTotal: Int
        get() = if (rejected != null) allRejected.size else rejectedNotInSet + rejectedLowConfidence

    val averageConfidence: Float
        get() = allEntries.filter {
            it.status != DetectionStatus.MANUAL.name && it.status != DetectionStatus.RESTORED.name
        }
            .map { it.confidence }
            .takeIf { it.isNotEmpty() }
            ?.average()?.toFloat() ?: 0f

    /**
     * Ile razy model się pomylił: wynik poprawiony na inny element lub kolor albo odrzucony
     * przez użytkownika. Zmiana na ten sam element nie jest liczona jako błąd.
     */
    val modelErrors: Int get() = allEntries.count { it.isChanged() } + dismissed
}

data class ScanEntry(
    /** Numer części rozpoznany przez model (dla klocka ręcznego: wybrany przez użytkownika). */
    val partNum: String,
    /** Nazwa i kolor elementu po decyzji użytkownika (stare pola, zachowane dla zgodności). */
    val partName: String,
    val colorName: String,
    val confidence: Float,
    val colorAmbiguous: Boolean,
    val status: String,
    val correctedToPartNum: String? = null,
    val correctedToColorName: String? = null,
    /** Id wykrycia w obrębie analizy. */
    val detectionId: Int = -1,
    /** Surowa nazwa klasy zwrócona przez model. */
    val modelClass: String? = null,
    /** Wynik systemu przed decyzją użytkownika. */
    val originalPartNum: String? = null,
    val originalColorName: String? = null,
    /** Wynik końcowy po decyzji użytkownika. */
    val finalPartNum: String? = null,
    val finalPartName: String? = null,
    val finalColorName: String? = null,
    /** Ramka w układzie współrzędnych obrazu (środek, szerokość, wysokość). */
    val boxX: Float = 0f,
    val boxY: Float = 0f,
    val boxWidth: Float = 0f,
    val boxHeight: Float = 0f,
    /** Dla klocka przywróconego: id odrzuconego wykrycia. */
    val restoredFromRejectedId: Int? = null
) {
    /** Czy użytkownik zmienił element albo kolor względem wyniku systemu. */
    fun isChanged(): Boolean {
        if (status != DetectionStatus.CORRECTED.name) return false
        val original = originalPartNum ?: return true
        return original != finalPartNum || originalColorName != finalColorName
    }
}

/** Wykrycie odrzucone automatycznie, zapisane w historii. */
data class RejectedEntry(
    val rejectedId: Int,
    val modelClass: String,
    val partNum: String,
    val confidence: Float,
    /** Nazwa z [RejectionReason]. */
    val reason: String,
    val duplicateOfClass: String? = null,
    /** Nazwa z [RejectionVerdict]; null = nie sprawdzono. */
    val verdict: String? = null,
    val boxX: Float = 0f,
    val boxY: Float = 0f,
    val boxWidth: Float = 0f,
    val boxHeight: Float = 0f
)

package com.example.legoscanner.data

import android.content.Context
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Eksport historii do CSV (separator ";", kropka dziesiętna).
 *
 * Jeden wiersz to jedno wykrycie (row_type = DETECTION), jedno odrzucenie automatyczne
 * (row_type = REJECTED) albo analiza bez żadnych wykryć (row_type = EMPTY_ANALYSIS).
 * Kolumny analizy (analysis_no … bricks_on_photo) powtarzają się w każdym wierszu,
 * dzięki czemu plik da się grupować po numerze analizy bez łączenia tabel.
 */
object CsvExporter {

    private const val EXPORT_DIR = "exports"

    private val timestampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val fileStampFormat = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)

    val HEADER = listOf(
        // analiza
        "analysis_no", "scan_id", "timestamp", "set_num", "set_from_cache",
        "model", "inference_ms", "photo_name", "image_width", "image_height",
        "analysis_verified", "bricks_on_photo",
        // wiersz
        "row_type", "item_id", "status",
        "reject_reason", "duplicate_of_class", "reject_verdict",
        "model_class", "original_part", "original_color",
        "final_part", "final_part_name", "final_color", "changed_by_user",
        "confidence", "color_ambiguous",
        "box_x", "box_y", "box_w", "box_h",
        "restored_from_rejected_id"
    )

    fun export(context: Context, records: List<ScanRecord>): android.net.Uri {
        val csv = buildCsv(records)

        val directory = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
        val name = "lego_scanner_${fileStampFormat.format(Date())}.csv"
        // BOM, żeby Excel poprawnie odczytał polskie znaki.
        val file = File(directory, name).apply { writeText("﻿" + csv, Charsets.UTF_8) }

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun buildCsv(records: List<ScanRecord>): String = buildString {
        appendLine(HEADER.joinToString(";"))

        records.sortedWith(compareBy({ it.analysisNo }, { it.timestamp })).forEach { record ->
            val analysis = listOf(
                record.analysisNo,
                record.id,
                timestampFormat.format(Date(record.timestamp)),
                record.setNum,
                record.setFromCache,
                escape(record.model.orEmpty()),
                record.inferenceMs,
                escape(record.photoName.orEmpty()),
                record.imageWidth,
                record.imageHeight,
                record.verified,
                record.bricksOnPhoto?.toString().orEmpty()
            )

            val entries = record.entries.orEmpty()
            val rejected = record.rejected.orEmpty()

            if (entries.isEmpty() && rejected.isEmpty()) {
                appendLine((analysis + listOf("EMPTY_ANALYSIS") + List(HEADER.size - analysis.size - 1) { "" })
                    .joinToString(";"))
                return@forEach
            }

            entries.forEach { e ->
                val row = listOf(
                    "DETECTION",
                    e.detectionId,
                    e.status,
                    "", "", "",
                    escape(e.modelClass.orEmpty()),
                    escape(e.originalPartNum.orEmpty()),
                    escape(e.originalColorName.orEmpty()),
                    escape(e.finalPartNum ?: e.correctedToPartNum ?: e.partNum),
                    escape(e.finalPartName ?: e.partName),
                    escape(e.finalColorName ?: e.correctedToColorName ?: e.colorName),
                    e.isChanged(),
                    if (e.status == DetectionStatus.MANUAL.name) "" else format(e.confidence),
                    e.colorAmbiguous,
                    format(e.boxX), format(e.boxY), format(e.boxWidth), format(e.boxHeight),
                    e.restoredFromRejectedId?.toString().orEmpty()
                )
                appendLine((analysis + row).joinToString(";"))
            }

            rejected.forEach { r ->
                val row = listOf(
                    "REJECTED",
                    r.rejectedId,
                    "AUTO_REJECTED",
                    r.reason,
                    escape(r.duplicateOfClass.orEmpty()),
                    r.verdict.orEmpty(),
                    escape(r.modelClass),
                    escape(r.partNum),
                    "",
                    "", "", "",
                    "",
                    format(r.confidence),
                    "",
                    format(r.boxX), format(r.boxY), format(r.boxWidth), format(r.boxHeight),
                    ""
                )
                appendLine((analysis + row).joinToString(";"))
            }
        }
    }

    private fun escape(value: String): String = value.replace(';', ',').replace('\n', ' ')

    private fun format(value: Float): String = String.format(Locale.US, "%.4f", value)
}

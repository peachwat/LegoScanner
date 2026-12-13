package com.example.legoscanner.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.legoscanner.Config
import com.example.legoscanner.R
import com.example.legoscanner.data.Detection
import com.example.legoscanner.data.DetectionStatus
import com.google.android.material.button.MaterialButton

class DetectionsAdapter(
    private val onConfirm: (Detection) -> Unit,
    private val onCorrect: (Detection) -> Unit,
    private val onSelect: (Detection) -> Unit = {},
    private val onChange: (Detection) -> Unit = {}
) : ListAdapter<Detection, DetectionsAdapter.DetectionViewHolder>(DIFF) {

    /** Id klocka wyróżnionego na zdjęciu (null = brak wyróżnienia). */
    var selectedId: Int? = null
        set(value) {
            if (field == value) return
            val old = field
            field = value
            positionOf(old)?.let { notifyItemChanged(it) }
            positionOf(value)?.let { notifyItemChanged(it) }
        }

    private fun positionOf(id: Int?): Int? =
        id?.let { target -> currentList.indexOfFirst { it.id == target }.takeIf { it >= 0 } }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DetectionViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_detection, parent, false)
        return DetectionViewHolder(view, onConfirm, onCorrect, onSelect, onChange)
    }

    override fun onBindViewHolder(holder: DetectionViewHolder, position: Int) {
        val item = getItem(position)
        holder.bind(item, selected = item.id == selectedId)
    }

    class DetectionViewHolder(
        itemView: View,
        private val onConfirm: (Detection) -> Unit,
        private val onCorrect: (Detection) -> Unit,
        private val onSelect: (Detection) -> Unit,
        private val onChange: (Detection) -> Unit
    ) : RecyclerView.ViewHolder(itemView) {

        private val image: ImageView = itemView.findViewById(R.id.detectionImage)
        private val sampledColorDot: View = itemView.findViewById(R.id.sampledColorDot)
        private val name: TextView = itemView.findViewById(R.id.detectionName)
        private val meta: TextView = itemView.findViewById(R.id.detectionMeta)
        private val confidence: TextView = itemView.findViewById(R.id.detectionConfidence)
        private val bar: View = itemView.findViewById(R.id.confidenceBar)
        private val reviewButtons: LinearLayout = itemView.findViewById(R.id.reviewButtons)
        private val confirmButton: MaterialButton = itemView.findViewById(R.id.btnConfirm)
        private val correctButton: MaterialButton = itemView.findViewById(R.id.btnCorrect)
        private val changeButton: MaterialButton = itemView.findViewById(R.id.btnChange)

        fun bind(item: Detection, selected: Boolean) {
            val color = DetectionOverlayView.confidenceColor(item.confidence)
            val percent = (item.confidence * 100).toInt()

            name.text = item.matchedPart.name
            val userAdded = item.status == DetectionStatus.MANUAL ||
                item.status == DetectionStatus.RESTORED
            meta.text = if (userAdded) {
                itemView.context.getString(
                    R.string.pick_meta_format,
                    item.matchedPart.colorName,
                    statusLabel(item)
                )
            } else {
                itemView.context.getString(
                    R.string.detection_full_meta,
                    item.matchedPart.colorName,
                    shapeLabel(item.confidence),
                    statusLabel(item)
                )
            }

            if (userAdded) {
                // Zamiast napisu "ręcznie" – przycisk "Zmień" (poniżej).
                confidence.visibility = View.GONE
                bar.visibility = View.GONE
            } else {
                confidence.visibility = View.VISIBLE
                confidence.text = itemView.context.getString(R.string.percent_format, percent)
                confidence.setTextColor(color)
                bar.visibility = View.VISIBLE
                bar.setBackgroundColor(color)
                bar.layoutParams = bar.layoutParams.apply {
                    width = (itemView.resources.displayMetrics.density * percent).toInt()
                }
                bar.requestLayout()
            }

            sampledColorDot.setBackgroundColor(item.sampledColor)

            image.load(item.matchedPart.imgUrl) {
                placeholder(android.R.drawable.ic_menu_gallery)
                error(android.R.drawable.ic_menu_report_image)
            }

            val needsReview = item.status == DetectionStatus.NEEDS_REVIEW
            reviewButtons.visibility = if (needsReview) View.VISIBLE else View.GONE
            itemView.alpha = if (item.status == DetectionStatus.DISMISSED) 0.4f else 1f

            // Klocek już zaliczony można zmienić na inny (np. po pomyłce przy wyborze z listy).
            val changeable = item.status in CHANGEABLE
            changeButton.visibility = if (changeable) View.VISIBLE else View.GONE
            changeButton.setOnClickListener { onChange(item) }

                        confirmButton.setOnClickListener { onConfirm(item) }
            correctButton.setOnClickListener { onCorrect(item) }

            // Kliknięcie w wiersz wyróżnia ramkę tego klocka na zdjęciu.
            itemView.setBackgroundColor(if (selected) SELECTED_BACKGROUND else Color.TRANSPARENT)
            itemView.setOnClickListener { onSelect(item) }
        }

        private fun shapeLabel(confidence: Float): String = itemView.context.getString(
            when {
                confidence >= Config.CONFIDENCE_ACCEPT -> R.string.confidence_certain
                confidence >= Config.CONFIDENCE_REVIEW -> R.string.confidence_review
                else -> R.string.confidence_low
            }
        )

        private fun statusLabel(item: Detection): String {
            if (item.status == DetectionStatus.NEEDS_REVIEW && item.colorAmbiguous) {
                return itemView.context.getString(R.string.color_ambiguous)
            }
            return itemView.context.getString(
                when (item.status) {
                    DetectionStatus.AUTO_ACCEPTED -> R.string.status_auto_accepted
                    DetectionStatus.NEEDS_REVIEW -> R.string.status_needs_review
                    DetectionStatus.CONFIRMED -> R.string.status_confirmed
                    DetectionStatus.CORRECTED -> R.string.status_corrected
                    DetectionStatus.DISMISSED -> R.string.status_dismissed
                    DetectionStatus.MANUAL -> R.string.status_manual
                    DetectionStatus.RESTORED -> R.string.status_restored
                }
            ).let { label ->
                // Przy korekcie pokazujemy, co pierwotnie rozpoznał system.
                val original = item.originalPart
                if (item.status == DetectionStatus.CORRECTED && original != null &&
                    (original.partNum != item.matchedPart.partNum || original.colorName != item.matchedPart.colorName)
                ) {
                    itemView.context.getString(
                        R.string.status_corrected_from_format, label, original.partNum, original.colorName
                    )
                } else label
            }
        }
    }

    private companion object {
        val CHANGEABLE = setOf(
            DetectionStatus.AUTO_ACCEPTED,
            DetectionStatus.CONFIRMED,
            DetectionStatus.CORRECTED,
            DetectionStatus.MANUAL,
            DetectionStatus.RESTORED
        )

        val SELECTED_BACKGROUND = Color.parseColor("#402196F3")

        val DIFF = object : DiffUtil.ItemCallback<Detection>() {
            override fun areItemsTheSame(oldItem: Detection, newItem: Detection): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: Detection, newItem: Detection): Boolean =
                oldItem == newItem
        }
    }
}

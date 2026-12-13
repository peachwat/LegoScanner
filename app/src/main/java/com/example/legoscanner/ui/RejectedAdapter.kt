package com.example.legoscanner.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.legoscanner.R
import com.example.legoscanner.data.PartRow
import com.example.legoscanner.data.RejectedDetection
import com.example.legoscanner.data.RejectionReason
import com.example.legoscanner.data.RejectionVerdict
import com.google.android.material.button.MaterialButton

/**
 * Lista wykryć odrzuconych automatycznie (niska pewność, spoza zestawu, duplikat).
 * Przy każdym użytkownik ocenia, czy odrzucenie było słuszne.
 */
class RejectedAdapter(
    private val onCorrect: (RejectedDetection) -> Unit,
    private val onWrong: (RejectedDetection) -> Unit,
    private val onSelect: (RejectedDetection) -> Unit
) : ListAdapter<RejectedDetection, RejectedAdapter.ViewHolder>(DIFF) {

    /** Elementy zestawu – do pokazania nazwy i zdjęcia, jeśli odrzucona klasa jest w zestawie. */
    var setParts: List<PartRow> = emptyList()

    var selectedId: Int? = null
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_rejected, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        holder.bind(item, setParts.firstOrNull { it.partNum == item.partNum }, item.id == selectedId)
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val image: ImageView = itemView.findViewById(R.id.rejectedImage)
        private val name: TextView = itemView.findViewById(R.id.rejectedName)
        private val meta: TextView = itemView.findViewById(R.id.rejectedMeta)
        private val verdict: TextView = itemView.findViewById(R.id.rejectedVerdict)
        private val correctButton: MaterialButton = itemView.findViewById(R.id.btnRejectCorrect)
        private val wrongButton: MaterialButton = itemView.findViewById(R.id.btnRejectWrong)

        fun bind(item: RejectedDetection, part: PartRow?, selected: Boolean) {
            val context = itemView.context
            val percent = (item.confidence * 100).toInt()

            name.text = context.getString(
                R.string.rejected_name_format,
                item.partNum,
                part?.name ?: context.getString(R.string.rejected_not_in_set_name)
            )
            val reason = when (item.reason) {
                RejectionReason.BELOW_THRESHOLD -> context.getString(R.string.reject_reason_low)
                RejectionReason.NOT_IN_SET -> context.getString(R.string.reject_reason_not_in_set)
                RejectionReason.DUPLICATE -> context.getString(
                    R.string.reject_reason_duplicate_format, item.duplicateOfClass.orEmpty()
                )
            }
            meta.text = context.getString(R.string.rejected_meta_format, percent, reason)

            verdict.text = context.getString(
                when (item.verdict) {
                    RejectionVerdict.CORRECT -> R.string.reject_verdict_correct
                    RejectionVerdict.WRONG -> R.string.reject_verdict_wrong
                    null -> R.string.reject_verdict_none
                }
            )
            verdict.setTextColor(DetectionOverlayView.rejectedColor(item))

            image.visibility = if (part != null) View.VISIBLE else View.INVISIBLE
            if (part != null) {
                image.load(part.imgUrl) {
                    placeholder(android.R.drawable.ic_menu_gallery)
                    error(android.R.drawable.ic_menu_report_image)
                }
            }

            correctButton.setOnClickListener { onCorrect(item) }
            wrongButton.setOnClickListener { onWrong(item) }
            itemView.setOnClickListener { onSelect(item) }
            itemView.setBackgroundColor(if (selected) SELECTED_BACKGROUND else Color.TRANSPARENT)
        }
    }

    private companion object {
        val SELECTED_BACKGROUND = Color.parseColor("#402196F3")

        val DIFF = object : DiffUtil.ItemCallback<RejectedDetection>() {
            override fun areItemsTheSame(a: RejectedDetection, b: RejectedDetection) = a.id == b.id
            override fun areContentsTheSame(a: RejectedDetection, b: RejectedDetection) = a == b
        }
    }
}

package com.example.legoscanner.ui

import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.legoscanner.R
import com.example.legoscanner.data.Detection
import com.example.legoscanner.data.PartRow
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors

/**
 * Panel wysuwany od dołu do ręcznej korekty rozpoznania:
 * lista elementów zestawu ze zdjęciami, kolorem i licznikiem, z wyszukiwarką.
 * Elementy o tym samym kształcie, co rozpoznany, są na początku listy.
 */
class PartPickerSheet(
    private val context: Context,
    private val subtitle: String,
    /** Numer części proponowany przez model (null przy ręcznym zaznaczeniu). */
    private val suggestedPartNum: String?,
    parts: List<PartRow>,
    private val onPicked: (PartRow) -> Unit,
    /** Akcja przycisku odrzucenia; null = przycisk ukryty. */
    private val onDismissDetection: (() -> Unit)? = null
) {

    /** Korekta istniejącego wykrycia. */
    constructor(
        context: Context,
        detection: Detection,
        parts: List<PartRow>,
        onPicked: (PartRow) -> Unit,
        onDismissDetection: () -> Unit
    ) : this(
        context = context,
        subtitle = context.getString(
            R.string.pick_subtitle_format,
            detection.matchedPart.name,
            (detection.confidence * 100).toInt()
        ),
        suggestedPartNum = detection.partNum,
        parts = parts,
        onPicked = onPicked,
        onDismissDetection = onDismissDetection
    )

    private val dialog = BottomSheetDialog(context)

    /** Najpierw propozycje (ten sam numer części), potem niekompletne, na końcu reszta. */
    private val allParts: List<PartRow> = parts.sortedWith(
        compareByDescending<PartRow> { it.partNum == suggestedPartNum }
            .thenBy { it.isComplete }
            .thenBy { it.name }
    )

    private val adapter = PickAdapter(suggestedPartNum) { part ->
        dialog.dismiss()
        onPicked(part)
    }

    fun show() {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_pick_part, null)

        view.findViewById<TextView>(R.id.pickSubtitle).text = subtitle

        view.findViewById<RecyclerView>(R.id.pickList).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@PartPickerSheet.adapter
        }
        adapter.submit(allParts)

        view.findViewById<EditText>(R.id.pickSearch).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                adapter.submit(filter(s?.toString().orEmpty()))
            }
        })

        view.findViewById<MaterialButton>(R.id.pickDismiss).apply {
            val action = onDismissDetection
            if (action == null) {
                visibility = View.GONE
            } else {
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            }
        }

        dialog.setContentView(view)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.show()
    }

    private fun filter(query: String): List<PartRow> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return allParts
        return allParts.filter {
            it.name.lowercase().contains(q) ||
                it.partNum.lowercase().contains(q) ||
                it.colorName.lowercase().contains(q)
        }
    }

    private class PickAdapter(
        private val suggestedPartNum: String?,
        private val onClick: (PartRow) -> Unit
    ) : RecyclerView.Adapter<PickAdapter.Holder>() {

        private var items: List<PartRow> = emptyList()

        fun submit(newItems: List<PartRow>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_pick_part, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position], items[position].partNum == suggestedPartNum, onClick)
        }

        class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val image: ImageView = itemView.findViewById(R.id.pickImage)
            private val colorBar: View = itemView.findViewById(R.id.pickColor)
            private val name: TextView = itemView.findViewById(R.id.pickName)
            private val meta: TextView = itemView.findViewById(R.id.pickMeta)
            private val badge: TextView = itemView.findViewById(R.id.pickBadge)
            private val count: TextView = itemView.findViewById(R.id.pickCount)

            fun bind(part: PartRow, suggested: Boolean, onClick: (PartRow) -> Unit) {
                val ctx = itemView.context

                name.text = part.name
                meta.text = ctx.getString(R.string.pick_meta_format, part.colorName, part.partNum)
                count.text = ctx.getString(R.string.pick_count_format, part.found, part.required)
                count.setTextColor(
                    if (part.isComplete) COMPLETE_COLOR
                    else MaterialColors.getColor(itemView, com.google.android.material.R.attr.colorOnSurface)
                )
                badge.visibility = if (suggested) View.VISIBLE else View.GONE
                colorBar.setBackgroundColor(parseRgb(part.colorRgb))
                itemView.alpha = if (part.isComplete) 0.55f else 1f

                image.load(part.imgUrl) {
                    placeholder(android.R.drawable.ic_menu_gallery)
                    error(android.R.drawable.ic_menu_report_image)
                }

                itemView.setOnClickListener { onClick(part) }
            }

            private fun parseRgb(rgb: String?): Int =
                runCatching { Color.parseColor(if (rgb!!.startsWith("#")) rgb else "#$rgb") }
                    .getOrDefault(Color.GRAY)

            private companion object {
                val COMPLETE_COLOR = Color.parseColor("#66BB6A")
            }
        }
    }
}

package com.example.legoscanner

import android.os.Bundle
import android.graphics.Typeface
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.getSystemService
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.legoscanner.data.PartRow
import com.example.legoscanner.data.ThemeStore
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.example.legoscanner.ui.ErrorReason
import com.example.legoscanner.ui.HomeUiState
import com.example.legoscanner.ui.HomeViewModel
import kotlinx.coroutines.launch

class HomeFragment : Fragment(R.layout.fragment_home) {

    private val viewModel: HomeViewModel by viewModels()

    private val adapter = PartsAdapter { part, delta -> viewModel.adjust(part, delta) }

    private lateinit var partsList: RecyclerView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var setTitle: TextView
    private lateinit var setSubtitle: TextView
    private lateinit var setInput: EditText
    private lateinit var loadButton: Button
    private lateinit var resetButton: Button
    private lateinit var themeToggle: MaterialButtonToggleGroup

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindViews(view)
        setupList()
        setupInput()
        setupThemeToggle()
        observeState()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshProgress()
    }

    private fun bindViews(view: View) {
        partsList = view.findViewById(R.id.partsList)
        progress = view.findViewById(R.id.progress)
        status = view.findViewById(R.id.status)
        setTitle = view.findViewById(R.id.setTitle)
        setSubtitle = view.findViewById(R.id.setSubtitle)
        setInput = view.findViewById(R.id.setInput)
        loadButton = view.findViewById(R.id.loadButton)
        resetButton = view.findViewById(R.id.resetButton)
        themeToggle = view.findViewById(R.id.themeToggle)
        view.findViewById<View>(R.id.paletteButton).setOnClickListener { showPalettePicker() }
    }

    /**
     * Wybór palety kolorów: kafelki z dwoma głównymi kolorami każdej palety.
     * Po zmianie ekran odświeża się z nowymi kolorami.
     */
    private fun showPalettePicker() {
        val ctx = requireContext()
        val store = ThemeStore(ctx)
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val tiles = listOf(
            Triple(ThemeStore.Palette.BLUE, R.string.palette_blue_short, "blue"),
            Triple(ThemeStore.Palette.PINK, R.string.palette_pink_short, "pink"),
            Triple(ThemeStore.Palette.LEMON, R.string.palette_lemon_short, "lemon"),
            Triple(ThemeStore.Palette.GREEN, R.string.palette_green_short, "green")
        )

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), 0)
        }

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.palette_title)
            .setView(row)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        tiles.forEach { (palette, labelRes, prefix) ->
            val primary = colorRes(ctx, "${prefix}_primary")
            val second = colorRes(ctx, "${prefix}_secondary_container")
            val selected = palette == store.palette

            val card = MaterialCardView(ctx).apply {
                radius = dp(14).toFloat()
                cardElevation = 0f
                strokeWidth = if (selected) dp(3) else dp(1)
                strokeColor = MaterialColors.getColor(
                    this,
                    if (selected) com.google.android.material.R.attr.colorOnSurface
                    else com.google.android.material.R.attr.colorOutline
                )
                contentDescription = getString(labelRes)
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(View(ctx).apply { setBackgroundColor(primary) },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
                    addView(View(ctx).apply { setBackgroundColor(second) },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
                }, FrameLayout.LayoutParams(dp(56), dp(56)))
            }

            val label = TextView(ctx).apply {
                text = getString(labelRes)
                textSize = 12f
                gravity = Gravity.CENTER
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setPadding(0, dp(6), 0, 0)
            }

            row.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(4), dp(6), dp(4))
                addView(card)
                addView(label)
                setOnClickListener {
                    dialog.dismiss()
                    if (palette != store.palette) {
                        store.palette = palette
                        requireActivity().recreate()
                    }
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        dialog.show()
    }

    /** Kolor z zasobów po nazwie (np. "blue_primary") – w wersji dla aktualnego motywu jasny/ciemny. */
    private fun colorRes(ctx: android.content.Context, name: String): Int {
        val id = resources.getIdentifier(name, "color", ctx.packageName)
        return if (id != 0) ContextCompat.getColor(ctx, id) else android.graphics.Color.GRAY
    }

    private fun setupThemeToggle() {
        val store = ThemeStore(requireContext())
        themeToggle.check(
            when (store.mode) {
                ThemeStore.Mode.LIGHT -> R.id.themeLight
                ThemeStore.Mode.DARK -> R.id.themeDark
                ThemeStore.Mode.SYSTEM -> R.id.themeAuto
            }
        )
        themeToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            store.mode = when (checkedId) {
                R.id.themeLight -> ThemeStore.Mode.LIGHT
                R.id.themeDark -> ThemeStore.Mode.DARK
                else -> ThemeStore.Mode.SYSTEM
            }
        }
    }

        private fun setupList() {
        partsList.layoutManager = LinearLayoutManager(requireContext())
        partsList.adapter = adapter
        partsList.addItemDecoration(
            DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL)
        )
    }

    private fun setupInput() {
        setInput.setText(viewModel.currentSetNum)

        loadButton.setOnClickListener { submitSetNumber() }

        resetButton.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.reset_confirm_title)
                .setMessage(R.string.reset_confirm_message)
                .setPositiveButton(android.R.string.ok) { _, _ -> viewModel.resetProgress() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        setInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitSetNumber()
                true
            } else {
                false
            }
        }
    }

    private fun submitSetNumber() {
        hideKeyboard()
        viewModel.onSetNumberEntered(setInput.text.toString())
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { render(it) }
            }
        }
    }

    private fun render(state: HomeUiState) {
        when (state) {
            is HomeUiState.Loading -> renderLoading(state.setNum)
            is HomeUiState.Success -> renderSuccess(state.setNum, state.parts, state.fromCache)
            is HomeUiState.Error -> renderError(state.setNum, state.reason)
        }
    }

    private fun renderLoading(setNum: String) {
        setTitle.text = getString(R.string.set_title_format, setNum)
        setSubtitle.text = getString(R.string.loading_parts)
        setInput.setText(setNum)
        loadButton.isEnabled = false

        progress.visibility = View.VISIBLE
        partsList.visibility = View.GONE
        status.visibility = View.GONE
    }

    private fun renderSuccess(setNum: String, parts: List<PartRow>, fromCache: Boolean) {
        adapter.submitList(parts)

        setTitle.text = getString(R.string.set_title_format, setNum)
        val summary = getString(
            R.string.summary_format,
            parts.distinctBy { it.partNum }.size,
            parts.size,
            parts.sumOf { it.required }
        )
        // Brak internetu: lista z pamięci telefonu – użytkownik powinien o tym wiedzieć.
        setSubtitle.text = if (fromCache) {
            summary + "\n" + getString(R.string.set_from_cache_notice)
        } else {
            summary
        }
        loadButton.isEnabled = true

        progress.visibility = View.GONE
        status.visibility = View.GONE
        partsList.visibility = View.VISIBLE
    }

    private fun renderError(setNum: String, reason: ErrorReason) {
        setTitle.text = getString(R.string.set_title_format, setNum)
        setSubtitle.text = getString(R.string.error_header)
        status.text = errorMessage(setNum, reason)
        loadButton.isEnabled = true

        progress.visibility = View.GONE
        partsList.visibility = View.GONE
        status.visibility = View.VISIBLE
    }

    private fun errorMessage(setNum: String, reason: ErrorReason): String = when (reason) {
        ErrorReason.INVALID_KEY -> getString(R.string.error_invalid_key)
        ErrorReason.SET_NOT_FOUND -> getString(R.string.error_set_not_found, setNum)
        ErrorReason.RATE_LIMIT -> getString(R.string.error_rate_limit)
        ErrorReason.NO_NETWORK -> getString(R.string.error_no_network)
        ErrorReason.EMPTY_INVENTORY -> getString(R.string.error_empty_inventory, setNum)
        ErrorReason.UNKNOWN -> getString(R.string.error_unknown)
    }

    private fun hideKeyboard() {
        requireContext().getSystemService<InputMethodManager>()
            ?.hideSoftInputFromWindow(setInput.windowToken, 0)
    }
}

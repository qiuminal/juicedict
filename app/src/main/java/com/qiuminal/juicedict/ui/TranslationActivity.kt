package com.qiuminal.juicedict.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.qiuminal.juicedict.R
import com.qiuminal.juicedict.databinding.ActivityTranslationBinding
import com.qiuminal.juicedict.translation.TranslationClient
import com.qiuminal.juicedict.translation.TranslationError
import com.qiuminal.juicedict.translation.TranslationException
import com.qiuminal.juicedict.translation.TranslationLanguage
import kotlinx.coroutines.launch

class TranslationActivity : AppCompatActivity() {
    private lateinit var binding: ActivityTranslationBinding
    private val viewModel: TranslationViewModel by viewModels()
    private val preferences by lazy { getSharedPreferences("translation", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTranslationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        enableEdgeToEdge()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(
                left = bars.left, top = bars.top, right = bars.right,
                bottom = maxOf(bars.bottom, ime.bottom),
            )
            insets
        }
        binding.toolbar.setNavigationOnClickListener { finish() }
        viewModel.initializeTarget(preferences.getString("target", null))

        binding.targetLanguage.setAdapter(
            TranslationLanguageAdapter(this, TranslationLanguage.entries.map { it.label }.toTypedArray())
        )
        binding.targetLanguage.setOnItemClickListener { _, _, position, _ ->
            val target = TranslationLanguage.entries[position]
            viewModel.setTarget(target)
            preferences.edit().putString("target", target.apiValue).apply()
        }
        // 先恢复内容，再监听编辑，防止旋转屏幕后误取消正在运行的请求。
        render(viewModel.state.value)
        binding.sourceInput.doAfterTextChanged { viewModel.setInput(it?.toString().orEmpty()) }
        binding.clearButton.setOnClickListener {
            viewModel.clear()
            binding.sourceInput.requestFocus()
            binding.sourceInput.post {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(binding.sourceInput, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        binding.translateButton.setOnClickListener {
            if (viewModel.state.value.loading) {
                viewModel.cancel()
            } else {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(binding.sourceInput.windowToken, 0)
                binding.sourceInput.clearFocus()
                viewModel.translate()
            }
        }
        binding.copyButton.setOnClickListener {
            val text = viewModel.state.value.result
            if (text.isNotEmpty()) {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.translation_result), text))
                Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
            }
        }
        binding.shareButton.setOnClickListener {
            val text = viewModel.state.value.result
            if (text.isNotEmpty()) {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }, getString(R.string.share)))
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: TranslationState) {
        if (binding.sourceInput.text?.toString() != state.input) {
            binding.sourceInput.setText(state.input)
            binding.sourceInput.setSelection(state.input.length)
        }
        if (binding.targetLanguage.text.toString() != state.target.label) {
            binding.targetLanguage.setText(state.target.label, false)
        }
        binding.clearButton.isEnabled = state.input.isNotEmpty() || state.loading || state.failure != null
        binding.translateButton.isEnabled = state.loading ||
            (state.input.isNotBlank() && state.input.length <= TranslationClient.MAX_INPUT_LENGTH)
        binding.translateButton.setText(when {
            state.loading -> R.string.translation_cancel
            state.failure != null -> R.string.translation_retry
            else -> R.string.translation_action
        })
        binding.loadingRow.isVisible = state.loading
        binding.errorText.isVisible = state.failure != null
        binding.errorText.text = state.failure?.let { errorMessage(it) }.orEmpty()
        val hasResult = state.result.isNotEmpty()
        binding.resultPlaceholder.isVisible = !hasResult
        binding.resultText.isVisible = hasResult
        binding.resultActions.isVisible = hasResult
        if (binding.resultText.text.toString() != state.result) binding.resultText.text = state.result
    }

    private fun errorMessage(failure: TranslationException): String = when (failure.error) {
        TranslationError.NETWORK -> getString(R.string.translation_error_network)
        TranslationError.TIMEOUT -> getString(R.string.translation_error_timeout)
        TranslationError.HTTP -> getString(R.string.translation_error_http, failure.statusCode)
        TranslationError.EMPTY_RESULT -> getString(R.string.translation_error_empty)
        TranslationError.INVALID_RESPONSE -> getString(R.string.translation_error_response)
        TranslationError.TOO_LONG -> getString(R.string.translation_error_length)
    }
}

/** Bidirectional scripts must never change the direction or alignment of a menu row. */
private class TranslationLanguageAdapter(context: Context, labels: Array<String>) :
    ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, labels) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        forceLeftToRight(super.getView(position, convertView, parent))

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
        forceLeftToRight(super.getDropDownView(position, convertView, parent))

    private fun forceLeftToRight(view: View): View {
        val label = view as? TextView ?: return view
        label.layoutDirection = View.LAYOUT_DIRECTION_LTR
        label.textDirection = View.TEXT_DIRECTION_LTR
        label.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        label.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        return label
    }
}

package com.qiuminal.juicedict.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qiuminal.juicedict.translation.TranslationCall
import com.qiuminal.juicedict.translation.TranslationClient
import com.qiuminal.juicedict.translation.TranslationException
import com.qiuminal.juicedict.translation.TranslationLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TranslationState(
    val input: String = "",
    val target: TranslationLanguage = TranslationLanguage.ENGLISH,
    val result: String = "",
    val loading: Boolean = false,
    val failure: TranslationException? = null,
)

/** 旋转屏幕时保留请求；进程重建时恢复原文、语种和已有译文，不自动联网。 */
class TranslationViewModel(private val savedState: SavedStateHandle) : ViewModel() {
    private val client = TranslationClient()
    private var call: TranslationCall? = null
    private var job: Job? = null
    private val mutableState = MutableStateFlow(TranslationState(
        input = savedState[INPUT] ?: "",
        target = TranslationLanguage.fromApiValue(savedState[TARGET]),
        result = savedState[RESULT] ?: "",
    ))
    val state = mutableState.asStateFlow()

    fun initializeTarget(preferred: String?) {
        if (!savedState.contains(TARGET)) {
            update(state.value.copy(target = TranslationLanguage.fromApiValue(preferred)))
        }
    }

    fun setInput(input: String) {
        if (input == state.value.input) return
        cancel()
        update(state.value.copy(input = input, result = "", failure = null))
    }

    fun setTarget(target: TranslationLanguage) {
        if (target == state.value.target) return
        cancel()
        update(state.value.copy(target = target, result = "", failure = null))
    }

    fun translate() {
        val current = state.value
        if (current.loading || current.input.isBlank() ||
            current.input.length > TranslationClient.MAX_INPUT_LENGTH) return
        val request = client.newCall(current.input, current.target)
        call = request
        update(current.copy(loading = true, result = "", failure = null))
        job = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { request.execute() }
                if (call === request) update(state.value.copy(result = result))
            } catch (e: CancellationException) {
                throw e
            } catch (e: TranslationException) {
                if (call === request) update(state.value.copy(failure = e))
            } finally {
                if (call === request) {
                    call = null
                    update(state.value.copy(loading = false))
                }
            }
        }
    }

    fun clear() {
        cancel()
        update(state.value.copy(input = "", result = "", failure = null))
    }

    fun cancel() {
        call?.cancel()
        call = null
        job?.cancel()
        job = null
        update(state.value.copy(loading = false))
    }

    private fun update(next: TranslationState) {
        mutableState.value = next
        savedState[INPUT] = next.input
        savedState[TARGET] = next.target.apiValue
        savedState[RESULT] = next.result
    }

    override fun onCleared() {
        call?.cancel()
        job?.cancel()
    }

    private companion object {
        const val INPUT = "translation_input"
        const val TARGET = "translation_target"
        const val RESULT = "translation_result"
    }
}

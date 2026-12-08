package com.manhwa.pdf.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class JobRequest(
    val url: String,
    val startCh: Double?,
    val endCh: Double?,
    val width: Int,
)

data class JobUiState(
    val running: Boolean = false,
    val progress: Int = 0,
    val status: String = "Ready. Paste a manhwa URL to begin.",
    val error: String? = null,
    val pdfUri: String? = null,
    val pdfName: String? = null,
    val logs: List<String> = emptyList(),
)

/** Process-wide job state shared by the foreground service and the UI. */
object JobController {
    private val _state = MutableStateFlow(JobUiState())
    val state: StateFlow<JobUiState> = _state.asStateFlow()

    fun begin() {
        _state.value = JobUiState(running = true, progress = 2, status = "Fetching chapter list...")
    }

    fun progress(pct: Int, status: String) {
        _state.update { it.copy(progress = pct, status = status) }
    }

    fun log(msg: String) {
        _state.update { it.copy(logs = (it.logs + msg).takeLast(200)) }
    }

    fun finishOk(name: String, uri: String, status: String) {
        _state.update {
            it.copy(running = false, progress = 100, status = status, pdfName = name, pdfUri = uri, error = null)
        }
    }

    fun fail(message: String) {
        _state.update { it.copy(running = false, progress = 0, status = "Failed.", error = message) }
    }

    fun cancelled() {
        _state.update { it.copy(running = false, progress = 0, status = "Cancelled.", error = null) }
    }
}

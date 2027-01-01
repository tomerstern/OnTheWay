package com.tomer.ontheway.feature.packages

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data class Running(val processed: Int, val total: Int) : ScanUiState
    /** [emailsScanned] is null when Gmail isn't connected. */
    data class Succeeded(val emailsScanned: Int?, val packagesCreated: Int, val suggestionsCreated: Int, val packagesUpdated: Int = 0) : ScanUiState
    data class Failed(val message: String?) : ScanUiState
}

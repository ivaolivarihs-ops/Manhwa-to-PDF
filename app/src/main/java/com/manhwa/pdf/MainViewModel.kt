package com.manhwa.pdf

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/** Holds the form fields so they survive screen rotation. */
class MainViewModel : ViewModel() {
    var url by mutableStateOf("")
    var startCh by mutableStateOf("")
    var endCh by mutableStateOf("")
    var width by mutableStateOf("800")
}

package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.PendingExport
import com.example.model.StudioLoadState
import com.example.model.StudioUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface StudioEvent {
  data class RequestSaveDocument(val export: PendingExport) : StudioEvent

  data class RequestShareFile(val export: PendingExport) : StudioEvent

  data class ShowSnackbar(val message: String) : StudioEvent

  data class LoadJsonIntoEditor(val jsonContent: String) : StudioEvent

  data object ReloadWebStudio : StudioEvent
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

  private val _uiState = MutableStateFlow(StudioUiState())
  val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

  private val _events = Channel<StudioEvent>(Channel.BUFFERED)
  val events = _events.receiveAsFlow()

  private var pendingExport: PendingExport? = null

  fun loadStudioHtml(): String {
    return getApplication<Application>()
      .assets
      .open("blockforge.html")
      .bufferedReader(Charsets.UTF_8)
      .use { it.readText() }
  }

  fun onStudioReady() {
    _uiState.update { it.copy(loadState = StudioLoadState.Ready) }
  }

  fun onStudioError(message: String) {
    _uiState.update { it.copy(loadState = StudioLoadState.Error(message)) }
  }

  fun onProjectUpdated(projectName: String) {
    val cleaned = projectName.trim().ifEmpty { "Untitled Project" }
    _uiState.update { it.copy(projectName = cleaned) }
  }

  fun retryLoad() {
    _uiState.update { it.copy(loadState = StudioLoadState.Loading) }
    viewModelScope.launch { _events.send(StudioEvent.ReloadWebStudio) }
  }

  fun enqueueBase64Export(filename: String, mimeType: String, base64Data: String) {
    viewModelScope.launch {
      val bytes =
        withContext(Dispatchers.Default) {
          Base64.decode(base64Data, Base64.DEFAULT)
        }
      val export = PendingExport(filename = filename, mimeType = mimeType, bytes = bytes)
      pendingExport = export
      _events.send(StudioEvent.RequestSaveDocument(export))
    }
  }

  fun exportSingleFileStudioHtml() {
    viewModelScope.launch {
      val htmlBytes =
        withContext(Dispatchers.IO) {
          loadStudioHtml().toByteArray(Charsets.UTF_8)
        }
      val export =
        PendingExport(
          filename = "blockforge-studio.html",
          mimeType = "text/html",
          bytes = htmlBytes,
        )
      pendingExport = export
      _events.send(StudioEvent.RequestSaveDocument(export))
    }
  }

  fun writePendingExportToUri(uri: Uri) {
    val export = pendingExport ?: return
    viewModelScope.launch {
      val result =
        withContext(Dispatchers.IO) {
          runCatching {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
              stream.write(export.bytes)
              stream.flush()
            } ?: error("Unable to open output stream")
          }
        }
      if (result.isSuccess) {
        _uiState.update { it.copy(lastSavedFile = export.filename) }
        _events.send(StudioEvent.ShowSnackbar("Saved ${export.filename}"))
      } else {
        _events.send(
          StudioEvent.ShowSnackbar(
            "Save failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
          )
        )
      }
      pendingExport = null
    }
  }

  fun cancelPendingExport() {
    pendingExport = null
  }

  fun importProjectFromUri(uri: Uri) {
    viewModelScope.launch {
      val textResult =
        withContext(Dispatchers.IO) {
          runCatching {
            getApplication<Application>()
              .contentResolver
              .openInputStream(uri)
              ?.bufferedReader(Charsets.UTF_8)
              ?.use { it.readText() }
              ?: error("Unable to read selected file")
          }
        }
      if (textResult.isSuccess) {
        _events.send(StudioEvent.LoadJsonIntoEditor(textResult.getOrThrow()))
      } else {
        _events.send(
          StudioEvent.ShowSnackbar(
            "Could not load file: ${textResult.exceptionOrNull()?.message ?: "Unknown error"}"
          )
        )
      }
    }
  }
}

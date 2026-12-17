package com.example.model

sealed interface StudioLoadState {
  data object Loading : StudioLoadState

  data object Ready : StudioLoadState

  data class Error(val message: String) : StudioLoadState
}

data class PendingExport(
  val filename: String,
  val mimeType: String,
  val bytes: ByteArray,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is PendingExport) return false
    return filename == other.filename && mimeType == other.mimeType && bytes.contentEquals(other.bytes)
  }

  override fun hashCode(): Int {
    var result = filename.hashCode()
    result = 31 * result + mimeType.hashCode()
    result = 31 * result + bytes.contentHashCode()
    return result
  }
}

data class StudioUiState(
  val loadState: StudioLoadState = StudioLoadState.Loading,
  val projectName: String = "Hello World Counter",
  val lastSavedFile: String? = null,
)

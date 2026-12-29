package com.example.data

import android.webkit.JavascriptInterface

class AppWebBridge(
  private val onPrintRequested: () -> Unit,
  private val onSaveRequested: (filename: String, base64Data: String, mimeType: String) -> Unit,
) {
  @JavascriptInterface
  fun print() {
    onPrintRequested()
  }

  @JavascriptInterface
  fun save(filename: String?, base64Data: String?, mimeType: String?) {
    if (base64Data.isNullOrEmpty()) return
    onSaveRequested(
      filename.orEmpty(),
      base64Data,
      mimeType.orEmpty(),
    )
  }
}

package com.example.data

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView

object PrintHelper {
  fun printWebViewA4(context: Context, webView: WebView, jobName: String): Boolean {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
    val adapter = webView.createPrintDocumentAdapter(jobName)
    val attributes =
      PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
        .build()
    printManager.print(jobName, adapter, attributes)
    return true
  }
}

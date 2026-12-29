package com.example.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.AppWebBridge
import com.example.data.ExportedFile
import com.example.data.FileExportHelper
import com.example.data.PrintHelper
import com.example.ui.theme.CharterBrass
import com.example.ui.theme.CharterNavy
import com.example.ui.theme.CharterParchment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val APP_HOST = "appassets.androidplatform.net"
private const val APP_START_URL = "https://$APP_HOST/index.html"

private sealed interface JsDialogState {
  data class Alert(val message: String, val result: JsResult) : JsDialogState

  data class Confirm(val message: String, val result: JsResult) : JsDialogState
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun QPaperWebScreen(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()

  var isReady by remember { mutableStateOf(false) }
  var hasLoadError by remember { mutableStateOf(false) }
  var loadProgress by remember { mutableIntStateOf(0) }
  var jsDialog by remember { mutableStateOf<JsDialogState?>(null) }
  var savedFileBanner by remember { mutableStateOf<ExportedFile?>(null) }
  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var lastBackPressedAt by remember { mutableLongStateOf(0L) }

  val filePickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
      val callback = pendingFileCallback
      pendingFileCallback = null
      if (callback == null) return@rememberLauncherForActivityResult

      val data = result.data
      val uris =
        if (result.resultCode == Activity.RESULT_OK && data != null) {
          buildList {
            val clipData = data.clipData
            if (clipData != null) {
              for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i)?.uri?.let(::add)
              }
            } else {
              data.data?.let(::add)
            }
          }
            .toTypedArray()
        } else {
          null
        }
      callback.onReceiveValue(uris)
    }

  // Fallback dismissal so flaky external CDNs/fonts never keep the splash screen stuck
  LaunchedEffect(hasLoadError) {
    if (!hasLoadError && !isReady) {
      delay(2200L)
      isReady = true
    }
  }

  // Auto-hide saved file banner after 8 seconds
  LaunchedEffect(savedFileBanner) {
    if (savedFileBanner != null) {
      delay(8000L)
      savedFileBanner = null
    }
  }

  // Flush IndexedDB state when app moves to background
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      val wv = webViewRef ?: return@LifecycleEventObserver
      when (event) {
        Lifecycle.Event.ON_PAUSE,
        Lifecycle.Event.ON_STOP -> {
          wv.evaluateJavascript("if(window.qpSaveHook){window.qpSaveHook();}", null)
        }
        Lifecycle.Event.ON_RESUME -> {
          wv.onResume()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Clean up WebView & any unresolved callbacks when disposed
  DisposableEffect(Unit) {
    onDispose {
      pendingFileCallback?.onReceiveValue(null)
      pendingFileCallback = null
      webViewRef?.apply {
        removeJavascriptInterface("App")
        stopLoading()
        destroy()
      }
      webViewRef = null
    }
  }

  // Smart back navigation: closes open HTML overlays before exiting
  BackHandler(enabled = true) {
    val wv = webViewRef
    if (wv == null) {
      (context as? Activity)?.finish()
      return@BackHandler
    }
    wv.evaluateJavascript(
      """
      (function(){
        var subj=document.getElementById('subj-overlay');
        if(subj&&subj.classList.contains('open')){subj.classList.remove('open');return 'closed';}
        var pdf=document.getElementById('pdf-overlay');
        if(pdf&&pdf.classList.contains('open')){pdf.classList.remove('open');return 'closed';}
        var bank=document.getElementById('bank-overlay');
        if(bank&&bank.classList.contains('open')){bank.classList.remove('open');return 'closed';}
        var saved=document.getElementById('saved-overlay');
        if(saved&&saved.classList.contains('open')){saved.classList.remove('open');return 'closed';}
        if(document.body.classList.contains('cp-open')){document.body.classList.remove('cp-open');return 'closed';}
        var ddx=document.getElementById('dd-x');
        if(ddx&&ddx.parentNode&&ddx.parentNode.style.display==='block'){ddx.parentNode.style.display='none';return 'closed';}
        return 'none';
      })()
      """
        .trimIndent(),
    ) { result ->
      val closedOverlay = result?.contains("closed") == true
      if (closedOverlay) return@evaluateJavascript
      if (wv.canGoBack()) {
        wv.goBack()
      } else {
        val now = System.currentTimeMillis()
        if (now - lastBackPressedAt < 2000L) {
          (context as? Activity)?.finish()
        } else {
          lastBackPressedAt = now
          Toast.makeText(
              context,
              context.getString(R.string.exit_confirm_message),
              Toast.LENGTH_SHORT,
            )
            .show()
        }
      }
    }
  }

  val appBridge = remember {
    AppWebBridge(
      onPrintRequested = {
        val wv = webViewRef ?: return@AppWebBridge
        wv.post {
          val ok =
            PrintHelper.printWebViewA4(
              context = context,
              webView = wv,
              jobName = context.getString(R.string.print_job_name),
            )
          if (!ok) {
            Toast.makeText(
                context,
                context.getString(R.string.print_unavailable),
                Toast.LENGTH_LONG,
              )
              .show()
          }
        }
      },
      onSaveRequested = { filename, base64Data, mimeType ->
        scope.launch {
          val result =
            FileExportHelper.saveBase64File(
              context = context,
              rawFilename = filename,
              base64Data = base64Data,
              rawMimeType = mimeType,
            )
          result
            .onSuccess { exported -> savedFileBanner = exported }
            .onFailure {
              Toast.makeText(
                  context,
                  context.getString(R.string.file_save_failed),
                  Toast.LENGTH_LONG,
                )
                .show()
            }
        }
      },
    )
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(CharterNavy),
  ) {
    // Bottom safe-area band matches warm parchment canvas
    Box(
      modifier =
        Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .height(64.dp)
          .background(CharterParchment),
    )

    // Main WebView viewport respecting notch/status bar, nav bar, and soft keyboard insets
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.statusBars)
          .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
          .background(CharterParchment),
    ) {
      AndroidView(
        modifier = Modifier.fillMaxSize().testTag("qpaper_webview"),
        factory = { viewContext ->
          WebView(viewContext).apply {
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
            setBackgroundColor(android.graphics.Color.parseColor("#F7F4EC"))

            settings.apply {
              javaScriptEnabled = true
              domStorageEnabled = true
              @Suppress("DEPRECATION")
              databaseEnabled = true
              allowContentAccess = true
              allowFileAccess = false
              useWideViewPort = true
              loadWithOverviewMode = true
              builtInZoomControls = true
              displayZoomControls = false
              setSupportMultipleWindows(true)
              javaScriptCanOpenWindowsAutomatically = true
              mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
              cacheMode = WebSettings.LOAD_DEFAULT
              mediaPlaybackRequiresUserGesture = true
            }

            addJavascriptInterface(appBridge, "App")

            webViewClient =
              object : WebViewClient() {
                override fun shouldInterceptRequest(
                  view: WebView?,
                  request: WebResourceRequest?,
                ): WebResourceResponse? {
                  val uri = request?.url ?: return null
                  if (uri.host != APP_HOST) return null
                  val path = uri.path.orEmpty()
                  return when (path) {
                    "",
                    "/",
                    "/index.html" -> {
                      runCatching {
                        val stream = viewContext.assets.open("index.html")
                        WebResourceResponse("text/html", "UTF-8", stream)
                      }
                        .getOrNull()
                    }
                    "/favicon.ico" ->
                      WebResourceResponse(
                        "image/x-icon",
                        "UTF-8",
                        204,
                        "No Content",
                        emptyMap(),
                        null,
                      )
                    else ->
                      WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        404,
                        "Not Found",
                        emptyMap(),
                        null,
                      )
                  }
                }

                override fun shouldOverrideUrlLoading(
                  view: WebView?,
                  request: WebResourceRequest?,
                ): Boolean {
                  val uri = request?.url ?: return false
                  if (uri.host == APP_HOST) return false
                  openExternalUri(viewContext, uri)
                  return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                  super.onPageStarted(view, url, favicon)
                  if (url?.startsWith("https://$APP_HOST") == true) {
                    hasLoadError = false
                  }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                  super.onPageCommitVisible(view, url)
                  if (url?.startsWith("https://$APP_HOST") == true) {
                    isReady = true
                  }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                  super.onPageFinished(view, url)
                  if (url?.startsWith("https://$APP_HOST") == true) {
                    isReady = true
                  }
                }

                override fun onReceivedError(
                  view: WebView?,
                  request: WebResourceRequest?,
                  error: WebResourceError?,
                ) {
                  super.onReceivedError(view, request, error)
                  if (
                    request?.isForMainFrame == true &&
                      request.url?.host == APP_HOST
                  ) {
                    hasLoadError = true
                    isReady = true
                  }
                }
              }

            webChromeClient =
              object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                  super.onProgressChanged(view, newProgress)
                  loadProgress = newProgress
                  if (newProgress >= 85 && view?.url?.startsWith("https://$APP_HOST") == true) {
                    isReady = true
                  }
                }

                override fun onJsAlert(
                  view: WebView?,
                  url: String?,
                  message: String?,
                  result: JsResult?,
                ): Boolean {
                  if (result == null) return false
                  jsDialog = JsDialogState.Alert(message.orEmpty(), result)
                  return true
                }

                override fun onJsConfirm(
                  view: WebView?,
                  url: String?,
                  message: String?,
                  result: JsResult?,
                ): Boolean {
                  if (result == null) return false
                  jsDialog = JsDialogState.Confirm(message.orEmpty(), result)
                  return true
                }

                override fun onCreateWindow(
                  view: WebView?,
                  isDialog: Boolean,
                  isUserGesture: Boolean,
                  resultMsg: Message?,
                ): Boolean {
                  val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                  val tempWebView =
                    WebView(viewContext).apply {
                      webViewClient =
                        object : WebViewClient() {
                          override fun shouldOverrideUrlLoading(
                            childView: WebView?,
                            request: WebResourceRequest?,
                          ): Boolean {
                            val uri = request?.url
                            if (uri != null) openExternalUri(viewContext, uri)
                            childView?.destroy()
                            return true
                          }
                        }
                    }
                  transport.webView = tempWebView
                  resultMsg.sendToTarget()
                  return true
                }

                override fun onShowFileChooser(
                  webView: WebView?,
                  filePathCallback: ValueCallback<Array<Uri>>?,
                  fileChooserParams: FileChooserParams?,
                ): Boolean {
                  pendingFileCallback?.onReceiveValue(null)
                  pendingFileCallback = filePathCallback

                  val acceptRaw =
                    fileChooserParams?.acceptTypes?.joinToString(",")?.lowercase().orEmpty()
                  val pdfOnly = acceptRaw.contains("pdf") &&
                    !acceptRaw.contains("json") &&
                    !acceptRaw.contains("txt") &&
                    !acceptRaw.contains("doc")

                  val intent =
                    Intent(Intent.ACTION_GET_CONTENT).apply {
                      addCategory(Intent.CATEGORY_OPENABLE)
                      type = if (pdfOnly) "application/pdf" else "*/*"
                      if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                      }
                    }

                  return try {
                    val chooser =
                      Intent.createChooser(
                        intent,
                        viewContext.getString(R.string.file_picker_title),
                      )
                    filePickerLauncher.launch(chooser)
                    true
                  } catch (_: ActivityNotFoundException) {
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = null
                    Toast.makeText(
                        viewContext,
                        viewContext.getString(R.string.file_picker_unavailable),
                        Toast.LENGTH_LONG,
                      )
                      .show()
                    false
                  }
                }
              }

            webViewRef = this
            loadUrl(APP_START_URL)
          }
        },
        update = { webView ->
          webViewRef = webView
        },
      )

      // Saved file action banner (Open / Share)
      AnimatedVisibility(
        visible = savedFileBanner != null,
        enter = fadeIn(animationSpec = tween(200)),
        exit = fadeOut(animationSpec = tween(200)),
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 16.dp, vertical = 16.dp),
      ) {
        savedFileBanner?.let { exported ->
          SavedFileBanner(
            exportedFile = exported,
            onOpen = {
              val opened = FileExportHelper.openFile(context, exported)
              if (!opened) {
                Toast.makeText(
                    context,
                    context.getString(R.string.no_app_to_open),
                    Toast.LENGTH_SHORT,
                  )
                  .show()
              }
              savedFileBanner = null
            },
            onShare = {
              FileExportHelper.shareFile(
                context = context,
                file = exported,
                chooserTitle = context.getString(R.string.share_chooser_title),
              )
              savedFileBanner = null
            },
            onDismiss = { savedFileBanner = null },
          )
        }
      }

      // Error retry card if local asset ever fails
      AnimatedVisibility(
        visible = hasLoadError,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
      ) {
        ErrorRetryOverlay(
          onRetry = {
            hasLoadError = false
            isReady = false
            webViewRef?.loadUrl(APP_START_URL)
          },
        )
      }
    }

    // Charter-themed loading splash overlay
    AnimatedVisibility(
      visible = !isReady && !hasLoadError,
      enter = fadeIn(animationSpec = tween(150)),
      exit = fadeOut(animationSpec = tween(320)),
      modifier = Modifier.fillMaxSize(),
    ) {
      SplashOverlay(progress = loadProgress)
    }
  }

  // Native Material 3 dialogs for JavaScript alert() / confirm()
  jsDialog?.let { dialog ->
    when (dialog) {
      is JsDialogState.Alert -> {
        AlertDialog(
          onDismissRequest = {
            dialog.result.confirm()
            jsDialog = null
          },
          containerColor = MaterialTheme.colorScheme.surface,
          titleContentColor = MaterialTheme.colorScheme.primary,
          textContentColor = MaterialTheme.colorScheme.onSurface,
          title = { Text(text = stringResource(R.string.dialog_alert_title)) },
          text = { Text(text = dialog.message) },
          confirmButton = {
            TextButton(
              onClick = {
                dialog.result.confirm()
                jsDialog = null
              },
              modifier = Modifier.testTag("js_alert_ok_button"),
            ) {
              Text(text = stringResource(R.string.action_ok))
            }
          },
        )
      }
      is JsDialogState.Confirm -> {
        AlertDialog(
          onDismissRequest = {
            dialog.result.cancel()
            jsDialog = null
          },
          containerColor = MaterialTheme.colorScheme.surface,
          titleContentColor = MaterialTheme.colorScheme.primary,
          textContentColor = MaterialTheme.colorScheme.onSurface,
          title = { Text(text = stringResource(R.string.dialog_confirm_title)) },
          text = { Text(text = dialog.message) },
          dismissButton = {
            TextButton(
              onClick = {
                dialog.result.cancel()
                jsDialog = null
              },
              modifier = Modifier.testTag("js_confirm_cancel_button"),
            ) {
              Text(text = stringResource(R.string.action_cancel))
            }
          },
          confirmButton = {
            Button(
              onClick = {
                dialog.result.confirm()
                jsDialog = null
              },
              modifier = Modifier.testTag("js_confirm_ok_button"),
            ) {
              Text(text = stringResource(R.string.action_ok))
            }
          },
        )
      }
    }
  }
}

@Composable
private fun SplashOverlay(progress: Int) {
  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(CharterNavy)
        .windowInsetsPadding(WindowInsets.statusBars)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(32.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
      modifier = Modifier.widthIn(max = 320.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(104.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(width = 2.dp, color = CharterBrass, shape = RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center,
      ) {
        Image(
          painter = painterResource(id = R.drawable.ic_launcher_art),
          contentDescription = stringResource(R.string.app_icon_desc),
          modifier = Modifier.fillMaxSize(),
        )
      }

      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineSmall,
        color = CharterParchment,
        textAlign = TextAlign.Center,
      )

      HorizontalDivider(
        modifier = Modifier.fillMaxWidth(0.55f),
        thickness = 1.5.dp,
        color = CharterBrass,
      )

      Text(
        text = stringResource(R.string.loading_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = CharterParchment.copy(alpha = 0.85f),
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(4.dp))

      if (progress in 1..99) {
        LinearProgressIndicator(
          progress = { progress / 100f },
          modifier =
            Modifier
              .fillMaxWidth(0.65f)
              .height(4.dp)
              .clip(RoundedCornerShape(2.dp)),
          color = CharterBrass,
          trackColor = CharterParchment.copy(alpha = 0.2f),
        )
      } else {
        LinearProgressIndicator(
          modifier =
            Modifier
              .fillMaxWidth(0.65f)
              .height(4.dp)
              .clip(RoundedCornerShape(2.dp)),
          color = CharterBrass,
          trackColor = CharterParchment.copy(alpha = 0.2f),
        )
      }
    }
  }
}

@Composable
private fun ErrorRetryOverlay(onRetry: () -> Unit) {
  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(4.dp),
      tonalElevation = 2.dp,
      color = MaterialTheme.colorScheme.surface,
      modifier =
        Modifier
          .widthIn(max = 380.dp)
          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp)),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.ErrorOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(40.dp),
        )
        Text(
          text = stringResource(R.string.error_load_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.error_load_message),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Button(
          onClick = onRetry,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
          modifier = Modifier.testTag("retry_load_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.web_reload_desc),
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.size(8.dp))
          Text(text = stringResource(R.string.action_retry))
        }
      }
    }
  }
}

@Composable
private fun SavedFileBanner(
  exportedFile: ExportedFile,
  onOpen: () -> Unit,
  onShare: () -> Unit,
  onDismiss: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    shadowElevation = 6.dp,
    color = MaterialTheme.colorScheme.primary,
    contentColor = MaterialTheme.colorScheme.onPrimary,
    modifier =
      Modifier
        .fillMaxWidth()
        .widthIn(max = 520.dp)
        .border(1.dp, CharterBrass, RoundedCornerShape(6.dp)),
  ) {
    Column(
      modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(
          imageVector = Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = CharterBrass,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.size(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.file_saved_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Text(
            text = stringResource(R.string.file_saved_message, exportedFile.locationLabel),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("dismiss_saved_banner_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.action_cancel),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(20.dp),
          )
        }
      }
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 2.dp),
      ) {
        TextButton(
          onClick = onOpen,
          colors =
            ButtonDefaults.textButtonColors(contentColor = CharterBrass),
          modifier = Modifier.testTag("open_saved_file_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.size(6.dp))
          Text(text = stringResource(R.string.action_open))
        }
        TextButton(
          onClick = onShare,
          colors =
            ButtonDefaults.textButtonColors(contentColor = CharterParchment),
          modifier = Modifier.testTag("share_saved_file_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Share,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.size(6.dp))
          Text(text = stringResource(R.string.action_share))
        }
      }
    }
  }
}

private fun openExternalUri(context: Context, uri: Uri) {
  val intent = Intent(Intent.ACTION_VIEW, uri).apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  try {
    context.startActivity(intent)
  } catch (_: ActivityNotFoundException) {
    Toast.makeText(
        context,
        context.getString(R.string.no_app_to_open),
        Toast.LENGTH_SHORT,
      )
      .show()
  }
}

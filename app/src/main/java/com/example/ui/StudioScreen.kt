package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.StudioLoadState
import com.example.viewmodel.StudioEvent
import com.example.viewmodel.StudioViewModel
import org.json.JSONObject

private class CreateTypedDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
  override fun createIntent(context: Context, input: Pair<String, String>): Intent {
    return Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
      addCategory(Intent.CATEGORY_OPENABLE)
      type = input.first
      putExtra(Intent.EXTRA_TITLE, input.second)
    }
  }

  override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
    return if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
  }
}

private class BlockForgeJsBridge(
  private val onSaveFile: (filename: String, mimeType: String, base64Data: String) -> Unit,
  private val onReady: () -> Unit,
  private val onError: (String) -> Unit,
  private val onProjectChanged: (String) -> Unit,
) {
  @JavascriptInterface
  fun saveFile(filename: String, mimeType: String, base64Data: String) {
    onSaveFile(filename, mimeType, base64Data)
  }

  @JavascriptInterface
  fun onStudioReady() {
    onReady()
  }

  @JavascriptInterface
  fun onStudioError(message: String) {
    onError(message)
  }

  @JavascriptInterface
  fun onProjectUpdated(projectName: String) {
    onProjectChanged(projectName)
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StudioScreen(viewModel: StudioViewModel) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var pendingFileChooserCallback by remember {
    mutableStateOf<ValueCallback<Array<Uri>>?>(null)
  }
  var popupWebView by remember { mutableStateOf<WebView?>(null) }

  val saveDocumentLauncher =
    rememberLauncherForActivityResult(CreateTypedDocument()) { uri ->
      if (uri != null) {
        viewModel.writePendingExportToUri(uri)
      } else {
        viewModel.cancelPendingExport()
      }
    }

  val webFileChooserLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      val callback = pendingFileChooserCallback
      pendingFileChooserCallback = null
      if (callback != null) {
        callback.onReceiveValue(if (uri != null) arrayOf(uri) else null)
      } else if (uri != null) {
        viewModel.importProjectFromUri(uri)
      }
    }

  val directImportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        viewModel.importProjectFromUri(uri)
      }
    }

  LaunchedEffect(viewModel) {
    viewModel.events.collect { event ->
      when (event) {
        is StudioEvent.RequestSaveDocument -> {
          saveDocumentLauncher.launch(event.export.mimeType to event.export.filename)
        }
        is StudioEvent.RequestShareFile -> Unit
        is StudioEvent.ShowSnackbar -> {
          snackbarHostState.showSnackbar(event.message)
        }
        is StudioEvent.LoadJsonIntoEditor -> {
          val quoted = JSONObject.quote(event.jsonContent)
          webViewRef?.evaluateJavascript(
            "window.BlockForgeBridge && window.BlockForgeBridge.loadJsonString($quoted);",
            null,
          )
        }
        is StudioEvent.ReloadWebStudio -> {
          val html = viewModel.loadStudioHtml()
          webViewRef?.loadDataWithBaseURL(
            "https://blockforge.local/",
            html,
            "text/html",
            "UTF-8",
            null,
          )
        }
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      pendingFileChooserCallback?.onReceiveValue(null)
      pendingFileChooserCallback = null
    }
  }

  if (popupWebView != null) {
    BackHandler {
      popupWebView?.destroy()
      popupWebView = null
    }
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .height(50.dp)
              .padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                  .background(MaterialTheme.colorScheme.primaryContainer)
                  .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
              Text(
                text = "IDE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
            Text(
              text = uiState.projectName,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = {
                directImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
              },
              modifier = Modifier.testTag("native_load_json_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = stringResource(R.string.cd_load_json),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = { viewModel.exportSingleFileStudioHtml() },
              modifier = Modifier.testTag("export_studio_html_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = stringResource(R.string.cd_export_studio),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
              )
            }
            IconButton(
              onClick = { viewModel.retryLoad() },
              modifier = Modifier.testTag("reload_studio_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.cd_reload_studio),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .background(MaterialTheme.colorScheme.background)
    ) {
      AndroidView(
        modifier = Modifier.fillMaxSize().testTag("studio_webview"),
        factory = { ctx ->
          WebView(ctx).apply {
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
            setBackgroundColor(AndroidColor.parseColor("#0B1020"))
            settings.apply {
              javaScriptEnabled = true
              domStorageEnabled = true
              databaseEnabled = true
              setSupportMultipleWindows(true)
              javaScriptCanOpenWindowsAutomatically = true
              mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
              useWideViewPort = true
              loadWithOverviewMode = true
              setSupportZoom(false)
              builtInZoomControls = false
            }

            addJavascriptInterface(
              BlockForgeJsBridge(
                onSaveFile = viewModel::enqueueBase64Export,
                onReady = viewModel::onStudioReady,
                onError = viewModel::onStudioError,
                onProjectChanged = viewModel::onProjectUpdated,
              ),
              "AndroidBridge",
            )

            webViewClient =
              object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                  view: WebView?,
                  request: WebResourceRequest?,
                ): Boolean {
                  val url = request?.url ?: return false
                  if (url.host == "blockforge.local") {
                    return false
                  }
                  runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, url))
                  }
                  return true
                }

                override fun onReceivedError(
                  view: WebView?,
                  request: WebResourceRequest?,
                  error: WebResourceError?,
                ) {
                  if (request?.isForMainFrame == true) {
                    viewModel.onStudioError(
                      error?.description?.toString() ?: "Failed to load web studio"
                    )
                  }
                }
              }

            webChromeClient =
              object : WebChromeClient() {
                override fun onShowFileChooser(
                  webView: WebView?,
                  filePathCallback: ValueCallback<Array<Uri>>?,
                  fileChooserParams: FileChooserParams?,
                ): Boolean {
                  pendingFileChooserCallback?.onReceiveValue(null)
                  pendingFileChooserCallback = filePathCallback
                  webFileChooserLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                  return true
                }

                override fun onCreateWindow(
                  view: WebView?,
                  isDialog: Boolean,
                  isUserGesture: Boolean,
                  resultMsg: Message?,
                ): Boolean {
                  val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                  val child =
                    WebView(ctx).apply {
                      settings.javaScriptEnabled = true
                      settings.domStorageEnabled = true
                      webViewClient = WebViewClient()
                      webChromeClient =
                        object : WebChromeClient() {
                          override fun onCloseWindow(window: WebView?) {
                            popupWebView?.destroy()
                            popupWebView = null
                          }
                        }
                    }
                  popupWebView = child
                  transport.webView = child
                  resultMsg.sendToTarget()
                  return true
                }
              }

            val html = viewModel.loadStudioHtml()
            loadDataWithBaseURL("https://blockforge.local/", html, "text/html", "UTF-8", null)
            webViewRef = this
          }
        },
      )

      AnimatedVisibility(
        visible = uiState.loadState is StudioLoadState.Loading,
        enter = fadeIn(),
        exit = fadeOut(),
      ) {
        Box(
          modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(
              text = stringResource(R.string.studio_loading_title),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = stringResource(R.string.studio_loading_subtitle),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (uiState.loadState is StudioLoadState.Error) {
        val err = (uiState.loadState as StudioLoadState.Error).message
        Box(
          modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
          contentAlignment = Alignment.Center,
        ) {
          Surface(
            modifier =
              Modifier.padding(24.dp)
                .widthIn(max = 420.dp)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.error,
              )
              Text(
                text = stringResource(R.string.studio_error_title),
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = err,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Button(
                onClick = { viewModel.retryLoad() },
                modifier = Modifier.testTag("retry_studio_button"),
              ) {
                Text(stringResource(R.string.studio_retry))
              }
            }
          }
        }
      }
    }
  }

  popupWebView?.let { dialogWebView ->
    Dialog(
      onDismissRequest = {
        dialogWebView.destroy()
        popupWebView = null
      },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Surface(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Google Sign-In",
              style = MaterialTheme.typography.titleMedium,
            )
            IconButton(
              onClick = {
                dialogWebView.destroy()
                popupWebView = null
              }
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close_auth),
                modifier = Modifier.size(20.dp),
              )
            }
          }
          AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { dialogWebView },
          )
        }
      }
    }
  }
}

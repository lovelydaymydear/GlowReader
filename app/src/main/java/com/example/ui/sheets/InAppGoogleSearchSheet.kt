package com.example.ui.sheets

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.CoverUrlResolver
import com.example.ui.theme.LocalReaderTheme

private class GoogleCoverPickerBridge(
    private val mainHandler: Handler,
    private val onCandidateImageUrl: (String) -> Unit
) {
    @JavascriptInterface
    fun onImageSelected(rawUrl: String?) {
        val clean = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return
        mainHandler.post {
            onCandidateImageUrl(clean)
        }
    }
}

private const val GOOGLE_IMAGE_PICKER_JS = """
(function() {
  if (window.__luminaCoverHooked) return;
  window.__luminaCoverHooked = true;

  function isNoiseUrl(url) {
    if (!url) return true;
    var u = url.toLowerCase();
    if (u.indexOf('googlelogo') >= 0 || u.indexOf('/images/branding/') >= 0) return true;
    if (u.indexOf('gstatic.com/images/branding') >= 0 || u.indexOf('favicon') >= 0) return true;
    if (u.indexOf('1x1') >= 0 || u.indexOf('transparent.png') >= 0) return true;
    return false;
  }

  function extractFromImgresHref(href) {
    if (!href) return null;
    try {
      var u = new URL(href, location.origin);
      var imgurl = u.searchParams.get('imgurl') || u.searchParams.get('mediaurl') || u.searchParams.get('url');
      if (imgurl && imgurl.indexOf('http') === 0) return imgurl;
    } catch (e) {}
    return null;
  }

  function reportUrl(url) {
    if (url && !isNoiseUrl(url) && window.LuminaCoverBridge) {
      window.LuminaCoverBridge.onImageSelected(url);
    }
  }

  function scanExpandedPreview() {
    var links = document.querySelectorAll('a[href*="/imgres"], a[href*="imgurl="]');
    for (var j = links.length - 1; j >= 0; j--) {
      var u = extractFromImgresHref(links[j].href);
      if (u && !isNoiseUrl(u)) {
        var r = links[j].getBoundingClientRect();
        if (r && r.width > 120 && r.height > 120) {
          reportUrl(u);
          return true;
        }
      }
    }
    var imgs = document.querySelectorAll('img');
    for (var i = 0; i < imgs.length; i++) {
      var im = imgs[i];
      var src = im.getAttribute('data-iurl') || im.currentSrc || im.src || '';
      if (!src || isNoiseUrl(src)) continue;
      if (src.indexOf('http') === 0 &&
          src.indexOf('encrypted-tbn') < 0 &&
          src.indexOf('gstatic.com') < 0 &&
          (im.naturalWidth >= 140 || im.offsetWidth >= 140) &&
          (im.naturalHeight >= 140 || im.offsetHeight >= 140)) {
        reportUrl(src);
        return true;
      }
    }
    return false;
  }

  document.addEventListener('click', function(ev) {
    var target = ev.target;
    if (!target) return;
    var anchor = target.closest ? target.closest('a') : null;
    if (anchor && anchor.href) {
      var unwrapped = extractFromImgresHref(anchor.href);
      if (unwrapped) {
        reportUrl(unwrapped);
      }
    }
    var card = target.closest ? target.closest('[data-ri], [data-tbnid], .isv-r, .eA0Zlc, .F0uyec') : null;
    if (card) {
      var cardAnchor = card.querySelector('a[href*="/imgres"], a[href*="imgurl="]');
      if (cardAnchor && cardAnchor.href) {
        var cardImgUrl = extractFromImgresHref(cardAnchor.href);
        if (cardImgUrl) {
          reportUrl(cardImgUrl);
        }
      }
    }
    var img = (target.tagName === 'IMG') ? target : (target.querySelector ? target.querySelector('img') : null);
    if (!img && card) img = card.querySelector('img');
    if (img) {
      var candidate = img.getAttribute('data-iurl') || img.getAttribute('data-ou') || img.getAttribute('data-src') || img.currentSrc || img.src;
      if (candidate && (candidate.indexOf('http') === 0 || candidate.indexOf('data:image/') === 0)) {
        reportUrl(candidate);
      }
    }
    setTimeout(scanExpandedPreview, 280);
    setTimeout(scanExpandedPreview, 750);
  }, true);

  if (window.MutationObserver && document.body) {
    var obs = new MutationObserver(function() {
      scanExpandedPreview();
    });
    obs.observe(document.body, { childList: true, subtree: true });
  }

  setInterval(scanExpandedPreview, 900);
})();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppGoogleSearchSheet(
    initialQuery: String,
    coverPickerMode: Boolean = false,
    onSelectCoverImageUrl: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var queryText by remember(initialQuery) { mutableStateOf(initialQuery.trim()) }
    var currentUrl by remember(initialQuery, coverPickerMode) {
        val base = if (coverPickerMode) {
            "https://www.google.com/search?tbm=isch&q=${Uri.encode(initialQuery.trim())}"
        } else {
            "https://www.google.com/search?q=${Uri.encode(initialQuery.trim())}"
        }
        mutableStateOf(base)
    }
    var detectedCoverUrl by remember { mutableStateOf<String?>(null) }
    var loadingProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val coverBridge = remember(coverPickerMode) {
        if (!coverPickerMode) null
        else GoogleCoverPickerBridge(mainHandler) { raw ->
            val resolved = CoverUrlResolver.unwrapImageSearchUrl(raw)
            if (resolved.startsWith("http", ignoreCase = true) ||
                resolved.startsWith("data:image/", ignoreCase = true)
            ) {
                detectedCoverUrl = resolved
            }
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onDismiss()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    fun buildSearchUrl(rawQ: String): String {
        val encoded = Uri.encode(rawQ.trim())
        return if (coverPickerMode) {
            "https://www.google.com/search?tbm=isch&q=$encoded"
        } else {
            "https://www.google.com/search?q=$encoded"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .testTag(if (coverPickerMode) "in_app_google_cover_picker_dialog" else "in_app_google_search_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = theme.background,
            border = BorderStroke(1.dp, theme.glassBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header bar
                Surface(color = theme.surface) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    if (coverPickerMode) Icons.Rounded.Image else Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = theme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (coverPickerMode) "Escolher Capa no Google" else "Pesquisa Google no Leitor",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = theme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { webViewRef?.goBack() },
                                    enabled = canGoBack
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar página")
                                }
                                IconButton(
                                    onClick = { webViewRef?.goForward() },
                                    enabled = canGoForward
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Avançar página")
                                }
                                IconButton(onClick = { webViewRef?.reload() }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Recarregar")
                                }
                                if (!coverPickerMode) {
                                    IconButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Abrir no navegador")
                                    }
                                }
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.testTag("close_google_search_btn")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Fechar pesquisa")
                                }
                            }
                        }

                        OutlinedTextField(
                            value = queryText,
                            onValueChange = { queryText = it },
                            singleLine = true,
                            placeholder = {
                                Text(if (coverPickerMode) "Pesquisar capa no Google Imagens..." else "Pesquisar no Google...")
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val q = queryText.trim()
                                        if (q.isNotEmpty()) {
                                            val url = buildSearchUrl(q)
                                            currentUrl = url
                                            webViewRef?.loadUrl(url)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.Search, contentDescription = "Pesquisar")
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    val q = queryText.trim()
                                    if (q.isNotEmpty()) {
                                        val url = buildSearchUrl(q)
                                        currentUrl = url
                                        webViewRef?.loadUrl(url)
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (loadingProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadingProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = theme.primary
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                if (coverBridge != null) {
                                    addJavascriptInterface(coverBridge, "LuminaCoverBridge")
                                    setOnLongClickListener {
                                        val hit = hitTestResult
                                        val extra = hit.extra
                                        if (!extra.isNullOrBlank() &&
                                            (hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                                                hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
                                        ) {
                                            detectedCoverUrl = CoverUrlResolver.unwrapImageSearchUrl(extra)
                                        }
                                        false
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadingProgress = newProgress
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val uri = request?.url ?: return false
                                        val scheme = uri.scheme?.lowercase().orEmpty()
                                        if (scheme == "http" || scheme == "https") {
                                            val rawStr = uri.toString()
                                            if (coverPickerMode) {
                                                val unwrapped = CoverUrlResolver.unwrapImageSearchUrl(rawStr)
                                                if (unwrapped != rawStr) {
                                                    detectedCoverUrl = unwrapped
                                                }
                                            }
                                            currentUrl = rawStr
                                            return false
                                        }
                                        return true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        if (!url.isNullOrBlank()) {
                                            currentUrl = url
                                            if (coverPickerMode) {
                                                val unwrapped = CoverUrlResolver.unwrapImageSearchUrl(url)
                                                if (unwrapped != url) {
                                                    detectedCoverUrl = unwrapped
                                                }
                                            }
                                        }
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                        if (coverPickerMode) {
                                            view?.evaluateJavascript(GOOGLE_IMAGE_PICKER_JS, null)
                                        }
                                    }
                                }
                                webViewRef = this
                                loadUrl(currentUrl)
                            }
                        }
                    )
                }

                AnimatedVisibility(visible = coverPickerMode) {
                    val chosenOrPage = detectedCoverUrl ?: currentUrl.takeIf {
                        !it.startsWith("https://www.google.com/search", ignoreCase = true)
                    }
                    Surface(
                        color = theme.surface,
                        tonalElevation = 4.dp,
                        border = BorderStroke(1.dp, theme.glassBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (detectedCoverUrl != null) Icons.Rounded.CheckCircle else Icons.Rounded.Image,
                                contentDescription = null,
                                tint = if (detectedCoverUrl != null) theme.primary else theme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (detectedCoverUrl != null) {
                                        "Imagem detectada e pronta"
                                    } else {
                                        "Toque em uma imagem para selecioná-la"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = theme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = chosenOrPage ?: "Ou abra a página desejada e toque em Usar Capa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (detectedCoverUrl != null) {
                                OutlinedButton(
                                    onClick = { detectedCoverUrl = null },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Limpar")
                                }
                            }
                            Button(
                                onClick = {
                                    val finalTarget = chosenOrPage ?: return@Button
                                    onSelectCoverImageUrl?.invoke(finalTarget)
                                    onDismiss()
                                },
                                enabled = chosenOrPage != null,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = theme.primary),
                                modifier = Modifier.testTag("use_google_cover_btn")
                            ) {
                                Text("Usar Capa")
                            }
                        }
                    }
                }
            }
        }
    }
}

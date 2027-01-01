package com.example.webview

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.view.View
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.shield.ShieldPolicy

/**
 * WebViewClient enforcing Brave-like redirect blocking, safe-mode ad filtering, native Chromium
 * video streaming, and graceful renderer-process crash recovery.
 */
class StreamFlixWebViewClient(
  private val onRendererCrashed: () -> Unit,
  private val onPageReady: () -> Unit = {},
  private val onClearAllProgress: () -> Unit = {},
) : WebViewClient() {

  override fun onPageFinished(view: WebView?, url: String?) {
    super.onPageFinished(view, url)
    if (url == null || url.startsWith("file:///android_asset/")) {
      onPageReady()
    }
  }

  override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
    val uri = request?.url
    if (request?.isForMainFrame == true && uri?.toString() == "streamflix://clear-progress") {
      onClearAllProgress()
      return true
    }
    val allowed = ShieldPolicy.isNavigationAllowed(uri)
    if (!allowed) {
      Log.d(TAG, "Blocked external navigation/redirect: $uri")
    }
    return !allowed
  }

  override fun shouldInterceptRequest(
    view: WebView?,
    request: WebResourceRequest?,
  ): WebResourceResponse? {
    val uri = request?.url
    val headers = request?.requestHeaders
    if (ShieldPolicy.shouldBlockResource(uri, headers)) {
      Log.d(TAG, "Blocked ad/pop-under request: $uri")
      return ShieldPolicy.createEmptyBlockedResponse(uri, headers)
    }
    return super.shouldInterceptRequest(view, request)
  }

  override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
    val crashed =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        detail?.didCrash() ?: false
      } else {
        true
      }
    Log.e(TAG, "WebView renderer process gone (didCrash=$crashed); recovering WebView")
    onRendererCrashed()
    return true
  }

  companion object {
    private const val TAG = "StreamFlixShield"
  }
}

/**
 * WebChromeClient that blocks all pop-up windows/tabs and manages HTML5 fullscreen video playback.
 */
class StreamFlixWebChromeClient(
  private val onEnterFullscreen: (View, CustomViewCallback) -> Unit,
  private val onExitFullscreen: () -> Unit,
) : WebChromeClient() {

  private val darkVideoPoster: Bitmap by lazy {
    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.parseColor("#141414"))
    }
  }

  /** Always returns false so pop-ups, new tabs, and automatic external windows cannot open. */
  override fun onCreateWindow(
    view: WebView?,
    isDialog: Boolean,
    isUserGesture: Boolean,
    resultMsg: android.os.Message?,
  ): Boolean {
    Log.d(TAG, "Blocked pop-up/new window request (isDialog=$isDialog, isUserGesture=$isUserGesture)")
    return false
  }

  override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
    if (view == null || callback == null) {
      callback?.onCustomViewHidden()
      return
    }
    onEnterFullscreen(view, callback)
  }

  override fun onHideCustomView() {
    onExitFullscreen()
  }

  override fun onPermissionRequest(request: PermissionRequest?) {
    if (request == null) return
    val allowedResources =
      request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
    if (allowedResources.isNotEmpty()) {
      request.grant(allowedResources.toTypedArray())
    } else {
      request.deny()
    }
  }

  override fun getDefaultVideoPoster(): Bitmap = darkVideoPoster

  companion object {
    private const val TAG = "StreamFlixChrome"
  }
}

package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.notifications.MovieNotificationHelper
import com.example.notifications.MovieNotificationScheduler
import com.example.shield.ShieldPolicy
import com.example.shield.StreamtapeShieldScript
import com.example.ui.components.ExitConfirmationDialog
import com.example.ui.components.StreamFlixSplashOverlay
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.StreamFlixBackground
import com.example.webview.StreamFlixWebChromeClient
import com.example.webview.StreamFlixWebViewClient
import org.json.JSONObject

class MainActivity : ComponentActivity() {

  private lateinit var webViewHost: FrameLayout
  private lateinit var fullscreenContainer: FrameLayout
  private var webView: WebView? = null
  private var customView: View? = null
  private var customViewCallback: WebChromeClient.CustomViewCallback? = null
  private var isFullscreen by mutableStateOf(false)
  private var showSplash by mutableStateOf(true)
  private var isPageReady by mutableStateOf(false)
  private var showExitDialog by mutableStateOf(false)
  private var isRecoveringRenderer = false
  private var pendingMovieIdToOpen: String? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  private var hasRequestedNotificationPermission = false

  private lateinit var backPressedCallback: OnBackPressedCallback

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
    )

    if (BuildConfig.DEBUG) {
      WebView.setWebContentsDebuggingEnabled(true)
    }

    webViewHost =
      FrameLayout(this).apply {
        setBackgroundColor(AndroidColor.parseColor("#141414"))
        layoutParams =
          FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
      }

    fullscreenContainer =
      FrameLayout(this).apply {
        setBackgroundColor(AndroidColor.BLACK)
        layoutParams =
          FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
      }

    MovieNotificationHelper.ensureChannel(this)
    if (MovieNotificationHelper.hasNotificationPermission(this)) {
      MovieNotificationScheduler.schedulePeriodicCheck(this)
      MovieNotificationScheduler.checkNow(this)
    }
    pendingMovieIdToOpen = intent?.getStringExtra(MovieNotificationHelper.EXTRA_MOVIE_ID)

    attachNewWebView()
    setupBackNavigation()

    setContent {
      MyApplicationTheme {
        val notificationPermissionLauncher =
          rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
          ) { granted ->
            if (granted) {
              MovieNotificationScheduler.schedulePeriodicCheck(this@MainActivity)
              MovieNotificationScheduler.checkNow(this@MainActivity)
            }
          }

        // Request POST_NOTIFICATIONS only after the animated splash finishes (API 33+)
        LaunchedEffect(showSplash) {
          if (
            !showSplash &&
              !hasRequestedNotificationPermission &&
              Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
              !MovieNotificationHelper.hasNotificationPermission(this@MainActivity)
          ) {
            hasRequestedNotificationPermission = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          }
        }

        val webViewDescription = stringResource(id = R.string.webview_content_description)
        Box(modifier = Modifier.fillMaxSize().background(StreamFlixBackground)) {
          AndroidView(
            factory = { webViewHost },
            update = { host ->
              host.visibility = if (isFullscreen) View.INVISIBLE else View.VISIBLE
            },
            modifier =
              Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .semantics { contentDescription = webViewDescription }
                .testTag("streamflix_webview"),
          )

          if (isFullscreen) {
            AndroidView(
              factory = { fullscreenContainer },
              modifier =
                Modifier.fillMaxSize()
                  .background(Color.Black)
                  .testTag("fullscreen_video_container"),
            )
          }

          AnimatedVisibility(
            visible = showSplash && !isFullscreen,
            exit =
              fadeOut(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)) +
                scaleOut(
                  targetScale = 1.06f,
                  animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                ),
          ) {
            StreamFlixSplashOverlay(
              isPageReady = isPageReady,
              onSplashComplete = { showSplash = false },
            )
          }

          if (showExitDialog) {
            ExitConfirmationDialog(
              onStay = { showExitDialog = false },
              onConfirmExit = {
                showExitDialog = false
                exitAppCleanly()
              },
            )
          }
        }
      }
    }
  }

  private fun attachNewWebView() {
    val newWebView = createConfiguredWebView()
    webView = newWebView
    webViewHost.removeAllViews()
    webViewHost.addView(
      newWebView,
      FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      ),
    )
    newWebView.loadUrl(ShieldPolicy.ASSET_ENTRY_URL)
  }

  private fun recoverFromRendererCrash() {
    if (isRecoveringRenderer || isFinishing || isDestroyed) return
    isRecoveringRenderer = true
    runOnUiThread {
      try {
        if (customView != null) {
          exitFullscreen()
        }
        destroyCurrentWebView()
        if (!isFinishing && !isDestroyed) {
          attachNewWebView()
        }
      } finally {
        isRecoveringRenderer = false
      }
    }
  }

  private fun destroyCurrentWebView() {
    val current = webView ?: return
    webView = null
    (current.parent as? ViewGroup)?.removeView(current)
    runCatching { current.stopLoading() }
    runCatching { current.destroy() }
  }

  @SuppressLint("SetJavaScriptEnabled")
  @Suppress("DEPRECATION")
  private fun createConfiguredWebView(): WebView {
    return WebView(this).apply {
      setBackgroundColor(AndroidColor.parseColor("#141414"))
      // Avoid forcing an extra offscreen hardware FBO layer — AndroidManifest hardwareAccelerated
      // lets Chromium manage compositor memory safely and prevents renderer OOM crashes on video.
      isVerticalScrollBarEnabled = false
      isHorizontalScrollBarEnabled = false
      overScrollMode = View.OVER_SCROLL_NEVER

      layoutParams =
        ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
      }

      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        mediaPlaybackRequiresUserGesture = false
        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        cacheMode = WebSettings.LOAD_DEFAULT
        allowFileAccess = true
        allowContentAccess = true
        loadWithOverviewMode = true
        useWideViewPort = true
        loadsImagesAutomatically = true
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false

        // Required to catch and block target="_blank" and window.open() pop-up attempts
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = false

        // Strip WebView markers so Streamtape treats this as standard mobile Chrome
        userAgentString = ShieldPolicy.buildMobileChromeUserAgent(userAgentString)
      }

      val targetView = this
      CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(targetView, true)
      }

      if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        runCatching {
          WebViewCompat.addDocumentStartJavaScript(
            this,
            StreamtapeShieldScript.SCRIPT,
            ShieldPolicy.EMBED_SHIELD_ORIGIN_RULES,
          )
        }
      }

      webViewClient =
        StreamFlixWebViewClient(
          onRendererCrashed = ::recoverFromRendererCrash,
          onPageReady = {
            isPageReady = true
            flushPendingMovieDeepLink()
          },
        )
      webChromeClient =
        StreamFlixWebChromeClient(
          onEnterFullscreen = ::enterFullscreen,
          onExitFullscreen = ::exitFullscreen,
        )
    }
  }

  private fun enterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
    if (customView != null) {
      callback.onCustomViewHidden()
      return
    }
    customView = view
    customViewCallback = callback
    fullscreenContainer.removeAllViews()
    fullscreenContainer.addView(
      view,
      FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      ),
    )
    isFullscreen = true
    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    setSystemBarsVisible(false)
  }

  private fun exitFullscreen() {
    if (customView == null) return
    val viewToRemove = customView
    val callbackToNotify = customViewCallback
    customView = null
    customViewCallback = null

    if (viewToRemove != null) {
      fullscreenContainer.removeView(viewToRemove)
    }
    isFullscreen = false
    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    setSystemBarsVisible(true)
    callbackToNotify?.onCustomViewHidden()
  }

  private fun setSystemBarsVisible(visible: Boolean) {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    if (visible) {
      controller.show(WindowInsetsCompat.Type.systemBars())
      controller.isAppearanceLightStatusBars = false
      controller.isAppearanceLightNavigationBars = false
    } else {
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  private fun setupBackNavigation() {
    backPressedCallback =
      object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          when {
            showExitDialog -> showExitDialog = false
            customView != null -> exitFullscreen()
            showSplash -> Unit
            else -> handleWebBackNavigation()
          }
        }
      }
    onBackPressedDispatcher.addCallback(this, backPressedCallback)
  }

  private fun handleWebBackNavigation() {
    val activeWebView = webView
    if (activeWebView == null) {
      showExitDialog = true
      return
    }

    // Deterministically close the active overlay/modal/sub-page inside index.html so Back never
    // gets trapped inside Streamtape iframe history or loops on ?movie= query state.
    activeWebView.evaluateJavascript(BACK_NAVIGATION_JS) { rawResult ->
      val action = rawResult?.trim()?.removeSurrounding("\"")
      runOnUiThread {
        when (action) {
          "closed_player",
          "closed_details",
          "closed_search",
          "back_to_settings",
          "back_to_home" -> Unit
          "at_home" -> showExitDialog = true
          else -> {
            if (activeWebView.canGoBack()) {
              activeWebView.goBack()
            } else {
              showExitDialog = true
            }
          }
        }
      }
    }
  }

  private fun exitAppCleanly() {
    webView?.stopLoading()
    finish()
  }

  companion object {
    private val BACK_NAVIGATION_JS =
      """
      (function() {
        var player = document.getElementById('playerModal');
        if (player && !player.classList.contains('hidden')) {
          if (typeof closePlayerModal === 'function') {
            closePlayerModal(true);
            try { history.replaceState({ page: (typeof currentPage !== 'undefined' ? currentPage : 'home') }, '', window.location.pathname); } catch (e) {}
            return 'closed_player';
          }
        }
        var details = document.getElementById('detailsModal');
        if (details && !details.classList.contains('hidden')) {
          if (typeof closeDetailsModal === 'function') {
            closeDetailsModal(true);
            try { history.replaceState({ page: (typeof currentPage !== 'undefined' ? currentPage : 'home') }, '', window.location.pathname); } catch (e) {}
            return 'closed_details';
          }
        }
        var search = document.getElementById('searchOverlay');
        if (search && !search.classList.contains('hidden')) {
          if (typeof closeSearchOverlay === 'function') {
            closeSearchOverlay(true);
            try { history.replaceState({ page: (typeof currentPage !== 'undefined' ? currentPage : 'home') }, '', window.location.pathname); } catch (e) {}
            return 'closed_search';
          }
        }
        var cur = (typeof currentPage !== 'undefined') ? currentPage : 'home';
        if (cur === 'datacontrol' || cur === 'privacy' || cur === 'terms') {
          if (typeof switchPage === 'function') {
            switchPage('settings', false);
            try { history.replaceState({ page: 'settings' }, '', window.location.pathname); } catch (e) {}
            return 'back_to_settings';
          }
        }
        if (cur === 'settings') {
          if (typeof switchPage === 'function') {
            switchPage('home', false);
            try { history.replaceState({ page: 'home' }, '', window.location.pathname); } catch (e) {}
            return 'back_to_home';
          }
        }
        return 'at_home';
      })();
      """.trimIndent()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    val movieId = intent.getStringExtra(MovieNotificationHelper.EXTRA_MOVIE_ID)
    if (!movieId.isNullOrBlank()) {
      pendingMovieIdToOpen = movieId
      showSplash = false
      flushPendingMovieDeepLink()
    }
  }

  private fun flushPendingMovieDeepLink(attempt: Int = 0) {
    val movieId = pendingMovieIdToOpen ?: return
    val activeWebView = webView ?: return
    if (!isPageReady) return

    val quotedId = JSONObject.quote(movieId)
    val js =
      """
      (function() {
        if (typeof allMovies !== 'undefined' && Array.isArray(allMovies) && allMovies.length > 0 && typeof openDetailsModalById === 'function') {
          var found = allMovies.some(function(m) { return m.id === $quotedId; });
          if (found) {
            openDetailsModalById($quotedId);
            return 'opened';
          }
          return 'not_found';
        }
        return 'waiting';
      })();
      """.trimIndent()

    activeWebView.evaluateJavascript(js) { rawResult ->
      val status = rawResult?.trim()?.removeSurrounding("\"")
      when {
        status == "opened" || status == "not_found" -> pendingMovieIdToOpen = null
        attempt < 16 -> mainHandler.postDelayed({ flushPendingMovieDeepLink(attempt + 1) }, 500L)
        else -> pendingMovieIdToOpen = null
      }
    }
  }

  override fun onPause() {
    super.onPause()
    webView?.onPause()
  }

  override fun onResume() {
    super.onResume()
    webView?.onResume()
  }

  override fun onDestroy() {
    mainHandler.removeCallbacksAndMessages(null)
    if (customView != null) {
      fullscreenContainer.removeAllViews()
      customView = null
      customViewCallback = null
    }
    destroyCurrentWebView()
    super.onDestroy()
  }
}

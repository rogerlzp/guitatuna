package com.indiematrix.lubanscrew

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.ByteArrayInputStream
import java.io.IOException

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private var lastBackPressedMs: Long = 0L

    companion object {
        private const val LOCAL_HOST = "appassets.lubanscrew.local"
        private const val ENTRY_URL = "https://$LOCAL_HOST/apps/04-luban-screw/index.html"
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.parseColor("#160F0A")
        window.navigationBarColor = Color.parseColor("#160F0A")
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#160F0A"))
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#160F0A"))
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = WebView.OVER_SCROLL_NEVER

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                cacheMode = WebSettings.LOAD_DEFAULT
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }

            addJavascriptInterface(AndroidBridge(this@MainActivity), "LubanAndroidBridge")
            webChromeClient = WebChromeClient()
            webViewClient = LocalAssetsWebViewClient()
        }

        rootContainer.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            WindowInsetsCompat.CONSUMED
        }

        setContentView(rootContainer)
        ViewCompat.requestApplyInsets(rootContainer)
        webView.loadUrl(ENTRY_URL)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "(function(){return (typeof window.__lubanHandleBack==='function' && window.__lubanHandleBack()) ? '1' : '0';})();"
                ) { result ->
                    if (result != "\"1\"") {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressedMs < 1800L) {
                            finish()
                        } else {
                            lastBackPressedMs = now
                            Toast.makeText(this@MainActivity, getString(R.string.exit_prompt), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        })
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
        webView.pauseTimers()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        webView.resumeTimers()
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.removeAllViews()
        webView.destroy()
        super.onDestroy()
    }

    private inner class LocalAssetsWebViewClient : WebViewClient() {
        private fun notFoundResponse(): WebResourceResponse = WebResourceResponse(
            "text/plain",
            "UTF-8",
            404,
            "Not Found",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0))
        )

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val uri = request?.url ?: return null
            if (uri.host != LOCAL_HOST) return notFoundResponse()

            val rawPath = (uri.path ?: "").trimStart('/')
            if (rawPath.startsWith("api/v1/")) {
                return WebResourceResponse(
                    "application/json",
                    "UTF-8",
                    200,
                    "OK",
                    emptyMap(),
                    ByteArrayInputStream("{\"ok\":false,\"offline\":true}".toByteArray())
                )
            }

            val cleanPath = if (rawPath.isEmpty()) "apps/04-luban-screw/index.html" else rawPath
            if (cleanPath.contains("..")) return notFoundResponse()

            return try {
                val stream = assets.open("www/$cleanPath")
                WebResourceResponse(guessMimeType(cleanPath), "UTF-8", stream)
            } catch (_: IOException) {
                notFoundResponse()
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val host = request?.url?.host ?: return true
            return host != LOCAL_HOST
        }
    }

    private fun guessMimeType(path: String): String {
        return when {
            path.endsWith(".html", true) -> "text/html"
            path.endsWith(".js", true) -> "application/javascript"
            path.endsWith(".css", true) -> "text/css"
            path.endsWith(".json", true) -> "application/json"
            path.endsWith(".svg", true) -> "image/svg+xml"
            path.endsWith(".png", true) -> "image/png"
            else -> "application/octet-stream"
        }
    }

    private class AndroidBridge(private val context: Context) {
        @JavascriptInterface
        fun getAppVersion(): String = BuildConfig.VERSION_NAME

        @JavascriptInterface
        fun getChannel(): String = BuildConfig.CHANNEL_FLAVOR

        @JavascriptInterface
        fun getDefaultLang(): String = BuildConfig.DEFAULT_LANG

        @JavascriptInterface
        fun isGlobalBuild(): Boolean = BuildConfig.CHANNEL_FLAVOR == "global"

        @JavascriptInterface
        fun vibrate(style: String?) {
            val durationMs = when (style) {
                "heavy" -> 42L
                "error" -> 58L
                "medium" -> 26L
                else -> 14L
            }
            val amplitude = when (style) {
                "heavy", "error" -> 210
                "medium" -> 145
                else -> 90
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                } else {
                    @Suppress("DEPRECATION")
                    val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib?.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                    } else {
                        @Suppress("DEPRECATION")
                        vib?.vibrate(durationMs)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}

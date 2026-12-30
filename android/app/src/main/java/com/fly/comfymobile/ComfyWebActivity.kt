package com.fly.comfymobile

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.http.SslError
import android.os.Bundle
import android.view.Gravity
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity

/**
 * 内嵌的 ComfyUI 原生网页。
 * 顶部有「← 返回 App」，系统返回键也先走网页历史，再退出回 App。
 */
class ComfyWebActivity : ComponentActivity() {

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val base = intent.getStringExtra("base").orEmpty().trimEnd('/')
        val token = intent.getStringExtra("token").orEmpty()
        val insecure = intent.getBooleanExtra("insecure", true)
        val startUrl = if (token.isNotBlank()) "$base/app-login?t=$token" else "$base/"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#191724"))
        }

        // 顶栏
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 28, 24, 16)
            setBackgroundColor(Color.parseColor("#1F1D2E"))
        }
        val back = TextView(this).apply {
            text = "← 返回 App"
            setTextColor(Color.parseColor("#C4A7E7"))
            textSize = 15f
            setPadding(0, 8, 32, 8)
            setOnClickListener { finish() }
        }
        val title = TextView(this).apply {
            text = "ComfyUI"
            setTextColor(Color.parseColor("#E0DEF4"))
            textSize = 15f
        }
        bar.addView(back)
        bar.addView(title)

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = ProgressBar.GONE
        }

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?, url: String?
                ): Boolean = false

                // 自签名证书：仅本应用内放行
                override fun onReceivedSslError(
                    view: WebView?, handler: SslErrorHandler?, error: SslError?
                ) {
                    if (insecure) handler?.proceed() else handler?.cancel()
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (newProgress >= 100) progress.visibility = ProgressBar.GONE
                    else {
                        progress.visibility = ProgressBar.VISIBLE
                        progress.progress = newProgress
                    }
                }
            }
        }

        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        root.addView(progress, LinearLayout.LayoutParams(-1, 6))
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        onBackPressedDispatcher.addCallback(
            this,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (::web.isInitialized && web.canGoBack()) {
                        web.goBack()
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        )
        web.loadUrl(startUrl)
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            web.destroy()
        }
        super.onDestroy()
    }
}

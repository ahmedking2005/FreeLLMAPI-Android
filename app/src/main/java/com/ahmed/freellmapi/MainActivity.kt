package com.ahmed.freellmapi

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.OvershootInterpolator
import android.app.Activity
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Single-activity shell: a native glass status screen while the on-device
 * Node server boots, then the UNMODIFIED upstream dashboard in a WebView.
 * The only native chrome over the dashboard is a small floating glass
 * capsule (Stop) — glass lives on floating chrome only (permanent theme).
 */
class MainActivity : Activity() {

    private lateinit var statusContainer: View
    private lateinit var webContainer: View
    private lateinit var webView: WebView
    private lateinit var statusText: TextView
    private lateinit var detailText: TextView
    private lateinit var logText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startButton: Button
    private lateinit var stopButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private var polling = false
    private var dashboardShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusContainer = findViewById(R.id.statusContainer)
        webContainer = findViewById(R.id.webContainer)
        webView = findViewById(R.id.webView)
        statusText = findViewById(R.id.statusText)
        detailText = findViewById(R.id.detailText)
        logText = findViewById(R.id.logText)
        progress = findViewById(R.id.progress)
        startButton = findViewById(R.id.startButton)
        stopButton = findViewById(R.id.stopButton)

        // Spring-like entrance for the glass card (permanent theme: springs,
        // not fixed-duration fades; overshoot approximates the sheet spring).
        findViewById<View>(R.id.glassCard).apply {
            alpha = 0f
            scaleX = 0.96f
            scaleY = 0.96f
            animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setInterpolator(OvershootInterpolator(1.1f))
                .setDuration(450)
                .start()
        }

        setupWebView()

        startButton.setOnClickListener {
            pressEffect(it)
            dashboardShown = false
            NodeServerService.start(this)
            startPolling()
        }
        stopButton.setOnClickListener {
            pressEffect(it)
            NodeServerService.stop(this)
            showStatus()
        }
        findViewById<View>(R.id.floatingStop).setOnClickListener {
            pressEffect(it)
            NodeServerService.stop(this)
            showStatus()
        }

        requestNotificationPermissionIfNeeded()

        // Auto-start the server on launch (the whole point of the app).
        if (ServerState.phase == ServerState.Phase.STOPPED ||
            ServerState.phase == ServerState.Phase.FAILED
        ) {
            NodeServerService.start(this)
        }
        startPolling()
    }

    /** Button press feedback per theme: scale 0.97 + dim, no ripple. */
    private fun pressEffect(v: View) {
        v.animate().scaleX(0.97f).scaleY(0.97f).alpha(0.85f).setDuration(80)
            .withEndAction {
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).start()
            }.start()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            try {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 41
                )
            } catch (_: Throwable) {
                // Never let a permission edge case kill the launch path.
            }
        }
    }

    private fun startPolling() {
        if (polling) return
        polling = true
        handler.post(pollRunnable)
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            refreshUi()
            if (!dashboardShown) {
                probeServer()
            }
            handler.postDelayed(this, 1200)
        }
    }

    /** The server is READY only when it actually answers HTTP — never assumed. */
    private fun probeServer() {
        thread(name = "health-probe", isDaemon = true) {
            var ok = false
            try {
                val conn = URL("http://127.0.0.1:3001/").openConnection() as HttpURLConnection
                conn.connectTimeout = 900
                conn.readTimeout = 900
                conn.requestMethod = "GET"
                ok = conn.responseCode in 200..499
                conn.disconnect()
            } catch (_: Throwable) {
                ok = false
            }
            if (ok) {
                handler.post {
                    ServerState.phase = ServerState.Phase.READY
                    showDashboard()
                }
            }
        }
    }

    private fun refreshUi() {
        if (dashboardShown) return
        when (ServerState.phase) {
            ServerState.Phase.STARTING -> {
                statusText.text = getString(R.string.status_starting)
                progress.visibility = View.VISIBLE
                startButton.visibility = View.GONE
                stopButton.visibility = View.VISIBLE
            }
            ServerState.Phase.READY -> {
                statusText.text = getString(R.string.status_ready)
                progress.visibility = View.GONE
            }
            ServerState.Phase.FAILED -> {
                statusText.text = getString(R.string.status_failed)
                progress.visibility = View.GONE
                startButton.visibility = View.VISIBLE
                stopButton.visibility = View.GONE
            }
            ServerState.Phase.STOPPED -> {
                statusText.text = getString(R.string.status_stopped)
                progress.visibility = View.GONE
                startButton.visibility = View.VISIBLE
                stopButton.visibility = View.GONE
            }
        }
        detailText.text = ServerState.detail
        detailText.visibility = if (ServerState.detail.isBlank()) View.GONE else View.VISIBLE
        logText.text = tailLog()
    }

    private fun tailLog(): String {
        return try {
            val f = File(filesDir, "logs/server.log")
            if (!f.exists()) return ""
            val text = f.readText()
            if (text.length > 4000) text.substring(text.length - 4000) else text
        } catch (_: Throwable) {
            ""
        }
    }

    private fun showDashboard() {
        if (dashboardShown) return
        dashboardShown = true
        statusContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        webView.loadUrl("http://127.0.0.1:3001/")
    }

    private fun showStatus() {
        dashboardShown = false
        webContainer.visibility = View.GONE
        statusContainer.visibility = View.VISIBLE
        refreshUi()
        startPolling()
    }

    override fun onDestroy() {
        polling = false
        handler.removeCallbacks(pollRunnable)
        super.onDestroy()
    }
}

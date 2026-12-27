package com.saniotv.pk

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Shows the official ARY Plus website inside SanioTV.
 * The site's own player and ads are left exactly as they are.
 *
 * TV remote: arrows move the pointer, OK clicks, BACK goes back.
 * Moving the pointer against the top or bottom edge scrolls the page.
 * Phone: normal touch.
 */
class AryPlusActivity : ComponentActivity() {

    companion object {
        // Official ARY Plus website. Must start with https://
        private const val HOME_URL = "https://aryplus.tv/"

        private const val EXTRA_URL = "ary_url"

        /** Open the home page, or pass a drama/episode page link. */
        fun open(context: Context, pageUrl: String? = null) {
            val intent = Intent(context, AryPlusActivity::class.java)
            if (pageUrl != null) intent.putExtra(EXTRA_URL, pageUrl)
            context.startActivity(intent)
        }
    }

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var pointer: PointerView

    private var fullScreenView: View? = null
    private var fullScreenCallback: WebChromeClient.CustomViewCallback? = null

    private var isTv = false
    private var pointerX = 0f
    private var pointerY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val startUrl = intent.getStringExtra(EXTRA_URL) ?: HOME_URL
        if (!startUrl.startsWith("https://")) {
            Toast.makeText(this, "ARY Plus address is not set", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        isTv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        webView = WebView(this).apply { setBackgroundColor(Color.BLACK) }
        progress = ProgressBar(this)
        pointer = PointerView(this).apply {
            visibility = if (isTv) View.VISIBLE else View.GONE
        }

        root.addView(webView, matchParent())
        root.addView(
            progress,
            FrameLayout.LayoutParams(dp(48), dp(48), android.view.Gravity.CENTER)
        )
        root.addView(pointer, FrameLayout.LayoutParams(dp(28), dp(28)))
        setContentView(root)

        setUpWebView()
        setUpBack()

        root.post {
            pointerX = root.width / 2f
            pointerY = root.height / 2f
            placePointer()
        }

        if (isTv) hideSystemBars()
        webView.loadUrl(startUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setUpWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
        }
        // Keeps the viewer signed in between visits.
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                // Web pages open here. Links to other apps are ignored.
                val scheme = request.url.scheme
                return scheme != "https" && scheme != "http"
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.GONE
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    progress.visibility = View.GONE
                    Toast.makeText(
                        this@AryPlusActivity,
                        "ARY Plus could not load: ${error.description}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (fullScreenView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                fullScreenView = view
                fullScreenCallback = callback
                root.addView(view, matchParent())
                pointer.bringToFront()
                webView.visibility = View.INVISIBLE
                hideSystemBars()
            }

            override fun onHideCustomView() {
                closeFullScreen()
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                // Only protected video playback. Never camera or microphone.
                val drm = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                val fromSecurePage = request.origin.scheme == "https"
                if (fromSecurePage && request.resources.contains(drm)) {
                    request.grant(arrayOf(drm))
                } else {
                    request.deny()
                }
            }
        }
    }

    private fun setUpBack() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    fullScreenView != null -> webView.webChromeClient?.onHideCustomView()
                    webView.canGoBack() -> webView.goBack()
                    else -> finish()
                }
            }
        })
    }

    private fun closeFullScreen() {
        val view = fullScreenView ?: return
        root.removeView(view)
        fullScreenView = null
        webView.visibility = View.VISIBLE
        fullScreenCallback?.onCustomViewHidden()
        fullScreenCallback = null
        if (!isTv) showSystemBars()
    }

    // ---------- TV remote pointer ----------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!isTv) return super.dispatchKeyEvent(event)

        val down = event.action == KeyEvent.ACTION_DOWN
        // Holding an arrow makes the pointer move faster.
        val step = dp(14 + minOf(event.repeatCount, 20) * 2).toFloat()

        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) movePointer(-step, 0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) movePointer(step, 0f)
            KeyEvent.KEYCODE_DPAD_UP -> if (down) movePointer(0f, -step)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) movePointer(0f, step)
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (down && event.repeatCount == 0) clickAtPointer()
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun movePointer(dx: Float, dy: Float) {
        if (root.width == 0 || root.height == 0) return
        pointer.wake()

        val maxX = (root.width - 1).toFloat()
        val maxY = (root.height - 1).toFloat()
        val wantedY = pointerY + dy

        pointerX = (pointerX + dx).coerceIn(0f, maxX)
        pointerY = wantedY.coerceIn(0f, maxY)
        placePointer()

        if (fullScreenView == null) {
            if (wantedY < 0f) scrollPage(1f)
            if (wantedY > maxY) scrollPage(-1f)
        }
    }

    private fun placePointer() {
        pointer.x = pointerX
        pointer.y = pointerY
    }

    private fun clickAtPointer() {
        pointer.wake()
        val time = SystemClock.uptimeMillis()
        sendTouch(MotionEvent.ACTION_DOWN, time, time)
        root.postDelayed({
            sendTouch(MotionEvent.ACTION_UP, time, SystemClock.uptimeMillis())
        }, 60)
    }

    private fun sendTouch(action: Int, downTime: Long, eventTime: Long) {
        val event = MotionEvent.obtain(downTime, eventTime, action, pointerX, pointerY, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        root.dispatchTouchEvent(event)
        event.recycle()
    }

    /** Works like a mouse wheel at the pointer position. */
    private fun scrollPage(amount: Float) {
        val time = SystemClock.uptimeMillis()
        val properties = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            x = pointerX
            y = pointerY
            setAxisValue(MotionEvent.AXIS_VSCROLL, amount)
        })
        val event = MotionEvent.obtain(
            time, time, MotionEvent.ACTION_SCROLL, 1, properties, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
        )
        webView.dispatchGenericMotionEvent(event)
        event.recycle()
    }

    // ---------- Screen helpers ----------

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, root).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun showSystemBars() {
        WindowCompat.getInsetsController(window, root)
            .show(WindowInsetsCompat.Type.systemBars())
    }

    private fun matchParent() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    // ---------- Lifecycle ----------

    override fun onPause() {
        if (::webView.isInitialized) {
            webView.onPause()
            CookieManager.getInstance().flush()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            closeFullScreen()
            root.removeAllViews()
            webView.destroy()
        }
        super.onDestroy()
    }

    /** White arrow that hides itself after 4 seconds without use. */
    private class PointerView(context: Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val arrow = android.graphics.Path()
        private val hide = Runnable { alpha = 0f }

        fun wake() {
            alpha = 1f
            removeCallbacks(hide)
            postDelayed(hide, 4000)
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            arrow.reset()
            arrow.moveTo(2f, 2f)
            arrow.lineTo(w * 0.75f, h * 0.55f)
            arrow.lineTo(w * 0.40f, h * 0.60f)
            arrow.lineTo(w * 0.22f, h * 0.92f)
            arrow.close()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawPath(arrow, fill)
            canvas.drawPath(arrow, border)
        }
    }
}

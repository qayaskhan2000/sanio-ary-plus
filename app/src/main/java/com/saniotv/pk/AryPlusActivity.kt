package com.saniotv.pk

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError

/**
 * Shows the ARY Plus website inside the app, with its own player and ads.
 *
 * The app brings its own modern web engine (GeckoView), so it does not depend on
 * the old one built into many TVs.
 *
 * TV remote: arrows move between the tiles, OK opens, BACK goes back.
 * That part is in assets/tvnav/nav.js. On a phone, normal touch works.
 */
class AryPlusActivity : ComponentActivity() {

    companion object {
        private const val HOME_URL = "https://aryplus.tv/"
        private const val EXTRA_URL = "ary_url"

        // One engine for the whole app: it can only be created once.
        private var runtime: GeckoRuntime? = null

        /** Open the home page, or pass a drama or episode page link. */
        fun open(context: Context, pageUrl: String? = null) {
            val intent = Intent(context, AryPlusActivity::class.java)
            if (pageUrl != null) intent.putExtra(EXTRA_URL, pageUrl)
            context.startActivity(intent)
        }
    }

    private lateinit var root: FrameLayout
    private lateinit var page: GeckoView
    private lateinit var progress: ProgressBar
    private var session: GeckoSession? = null
    private var helpView: View? = null

    private var startUrl = HOME_URL
    private var isTv = false
    private var canGoBack = false
    private var fullScreen = false
    private var fullScreenBacks = 0
    private var lastBack = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        intent.getStringExtra(EXTRA_URL)?.let { if (it.startsWith("https://")) startUrl = it }
        isTv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        page = GeckoView(this).apply {
            coverUntilFirstPaint(Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        progress = ProgressBar(this)
        root.addView(page, matchParent())
        root.addView(progress, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        setContentView(root)
        if (isTv) hideSystemBars()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    helpView != null -> finish()
                    fullScreen -> backInFullScreen()
                    canGoBack -> session?.goBack()
                    else -> backOnFirstPage()
                }
            }
        })
        startEngine()
    }

    /** The page closes its open menu first, then its buttons, then leaves full screen. */
    private fun backInFullScreen() {
        fullScreenBacks++
        // Always a way out, even if the page does not answer.
        if (fullScreenBacks > 4) session?.exitFullScreen() else sendBackToPage()
    }

    /** First press closes an open side menu. A second press soon after leaves the app. */
    private fun backOnFirstPage() {
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < 2500) {
            finish()
            return
        }
        lastBack = now
        sendBackToPage()
        Toast.makeText(this, "Press Back again to exit", Toast.LENGTH_SHORT).show()
    }

    /** nav.js listens for F9 as the Back button. */
    private fun sendBackToPage() {
        val key = KeyEvent.KEYCODE_F9
        page.onKeyDown(key, KeyEvent(KeyEvent.ACTION_DOWN, key))
        page.onKeyUp(key, KeyEvent(KeyEvent.ACTION_UP, key))
    }

    private fun startEngine() {
        val engine = runtime ?: GeckoRuntime.create(
            applicationContext,
            GeckoRuntimeSettings.Builder()
                .aboutConfigEnabled(false)
                .consoleOutput(false)
                .build()
        ).also { runtime = it }

        // Load the remote navigation first, then the page, so it works from the start.
        engine.webExtensionController
            .ensureBuiltIn("resource://android/assets/tvnav/", "tvnav@sanio")
            .accept({ runOnUiThread { openPage() } }, { runOnUiThread { openPage() } })
    }

    private fun openPage() {
        if (isFinishing || isDestroyed) return
        hideHelp()
        closePage()
        val engine = runtime ?: return

        val s = GeckoSession(
            GeckoSessionSettings.Builder()
                .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .build()
        )
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                progress.visibility = View.VISIBLE
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                progress.visibility = View.GONE
            }
        }
        s.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@AryPlusActivity.canGoBack = canGoBack
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? {
                // Web pages only. Links that would start other apps are ignored.
                val web = request.uri.startsWith("https://") ||
                    request.uri.startsWith("http://") || request.uri.startsWith("about:")
                return if (web) GeckoResult.allow() else GeckoResult.deny()
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                // Links that ask for a new window open here, but advert windows do not.
                val host = android.net.Uri.parse(uri).host ?: ""
                if (host == "aryplus.tv" || host.endsWith(".aryplus.tv")) session.loadUri(uri)
                return null
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                showHelp("The page could not load. Check the internet, then try again. (code ${error.code})")
                return null
            }
        }
        s.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                this@AryPlusActivity.fullScreen = fullScreen
                fullScreenBacks = 0
                if (fullScreen || isTv) hideSystemBars() else showSystemBars()
            }

            override fun onCrash(session: GeckoSession) = stopped()
            override fun onKill(session: GeckoSession) = stopped()

            private fun stopped() =
                showHelp("The page stopped. The device may be low on memory. Close other apps, then try again.")
        }
        s.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int>? {
                // Playing video, and protected video. Never location, notifications and so on.
                val ok = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE,
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE,
                    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> true
                    else -> false
                }
                return GeckoResult.fromValue(
                    if (ok) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                )
            }
        }
        s.open(engine)
        page.setSession(s)
        session = s
        page.requestFocus()
        s.loadUri(startUrl)
    }

    private fun closePage() {
        val old = session ?: return
        session = null
        canGoBack = false
        fullScreen = false
        page.releaseSession()
        old.close()
    }

    /** Some remotes send "centre" for OK. The page expects Enter. */
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (helpView == null && event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            return super.dispatchKeyEvent(
                KeyEvent(
                    event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_ENTER,
                    event.repeatCount, event.metaState, event.deviceId, 0, event.flags, event.source
                )
            )
        }
        return super.dispatchKeyEvent(event)
    }

    // ---------- Message instead of an empty screen ----------

    private fun showHelp(reason: String) {
        if (isFinishing || isDestroyed) return
        hideHelp()
        progress.visibility = View.GONE
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(11, 11, 20))
            setPadding(dp(32), dp(24), dp(32), dp(24))
        }
        fun text(value: String, size: Float, shade: Int) = box.addView(TextView(this).apply {
            text = value
            textSize = size
            setTextColor(shade)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
        })
        text("ARY Plus could not be shown", 24f, Color.WHITE)
        text(reason, 17f, Color.LTGRAY)
        val again = Button(this).apply {
            text = "Try again"
            isAllCaps = false
            textSize = 18f
            setOnClickListener { openPage() }
        }
        box.addView(again, LinearLayout.LayoutParams(dp(300), dp(60)).apply { topMargin = dp(12) })
        text(
            "Sanio Drama ${packageManager.getPackageInfo(packageName, 0).versionName}" +
                " | Android ${android.os.Build.VERSION.RELEASE}",
            13f, Color.GRAY
        )
        helpView = box
        root.addView(box, matchParent())
        again.requestFocus()
    }

    private fun hideHelp() {
        helpView?.let { root.removeView(it) }
        helpView = null
    }

    // ---------- Screen helpers ----------

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, root).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun showSystemBars() {
        WindowCompat.getInsetsController(window, root).show(WindowInsetsCompat.Type.systemBars())
    }

    private fun matchParent() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    // Stops the sound when the viewer leaves the app.
    override fun onStop() {
        session?.setActive(false)
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        session?.setActive(true)
    }

    override fun onDestroy() {
        closePage()
        super.onDestroy()
    }
}

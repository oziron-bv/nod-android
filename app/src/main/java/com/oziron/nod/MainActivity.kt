package com.oziron.nod

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.provider.DocumentsContract
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.oziron.nod.connection.ConnectionError
import com.oziron.nod.connection.ConnectionPrefs
import com.oziron.nod.connection.NodAccess
import com.oziron.nod.connection.OriginError
import com.oziron.nod.connection.OriginParser
import com.oziron.nod.connection.OriginResult
import com.oziron.nod.connection.ServerOrigin
import com.oziron.nod.files.BlobExporter
import com.oziron.nod.files.DownloadPolicy
import com.oziron.nod.files.Downloader
import com.oziron.nod.files.SafeFileName
import com.oziron.nod.security.PermissionPolicy
import com.oziron.nod.security.SecretStores
import com.oziron.nod.security.SessionCookies
import com.oziron.nod.web.ExternalSignIn
import com.oziron.nod.web.NavigationDecision
import com.oziron.nod.web.NavigationPolicy
import java.io.ByteArrayInputStream
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The only screen of the app: a setup form, and after connecting the web
 * interface of the user's own Nod server in a locked-down WebView.
 */
class MainActivity : ComponentActivity() {

    private lateinit var root: FrameLayout
    private lateinit var setupView: ComposeView
    private lateinit var errorView: TextView
    private var connectedView: View? = null
    private var webView: WebView? = null

    private var connecting by mutableStateOf(false)
    private var savedServer by mutableStateOf<String?>(null)

    /** True once the cookie store was wiped because the app left the screen. */
    private var sessionPurged = false

    /**
     * True while a system screen that we opened ourselves (file picker, "save
     * as") covers the app. The page must survive that, otherwise the result has
     * nowhere to go.
     */
    private var awaitingResult = false

    /** Page to open after reconnecting. */
    private var returnUrl: String? = null

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingPermission: PermissionRequest? = null
    private var pendingDownload: PendingDownload? = null

    private val fileChooser = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        awaitingResult = false
        val callback = fileCallback ?: return@registerForActivityResult
        fileCallback = null
        val data = result.data
        val clip = data?.clipData
        val uris: Array<Uri>? = when {
            result.resultCode != Activity.RESULT_OK -> null
            clip != null -> Array(clip.itemCount) { clip.getItemAt(it).uri }
            else -> data?.data?.let { arrayOf(it) }
        }
        callback.onReceiveValue(uris)
    }

    private val audioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        awaitingResult = false
        val request = pendingPermission
        pendingPermission = null
        if (request != null) {
            if (granted) request.grant(arrayOf(PermissionPolicy.AUDIO)) else request.deny()
        }
    }

    private val createDownload = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        awaitingResult = false
        val download = pendingDownload
        pendingDownload = null
        val view = webView
        if (uri == null) return@registerForActivityResult
        if (download == null || view == null) {
            // The app was restarted behind the picker; do not leave an empty file.
            deleteTarget(uri)
            return@registerForActivityResult
        }
        startDownload(uri, download, view)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Remove any cookie left behind by a session that was killed.
        SessionCookies.purge()
        enableEdgeToEdge()
        root = FrameLayout(this)
        setupView = ComposeView(this)
        root.addView(setupView, matchParent())
        errorView = TextView(this).apply {
            setTextColor(Color.rgb(179, 38, 30))
            setBackgroundColor(Color.WHITE)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            elevation = dp(4).toFloat()
            visibility = View.GONE
        }
        root.addView(
            errorView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )
        // Keep the content clear of the system bars and of the keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setContentView(root)

        handleExternalCallback(intent?.dataString)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val web = webView
                if (web != null && web.canGoBack()) web.goBack() else finish()
            }
        })

        setupView.setContent {
            MaterialTheme {
                SetupScreen(
                    savedServer = savedServer,
                    connecting = connecting,
                    onConnect = { origin, key -> connect(origin, key) },
                    onReconnect = { reconnect() }
                )
            }
        }

        reconnect()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalCallback(intent.dataString)
    }

    /**
     * Handles the return from an external sign-in. Only a callback that carries
     * the state this app generated is accepted; the app then shows the original
     * Nod page again. No cookie or key is ever sent to the provider.
     */
    fun handleExternalCallback(callbackUrl: String?) {
        if (callbackUrl.isNullOrBlank() || !ExternalSignIn.isCallback(callbackUrl)) return
        val pending = ExternalSignIn.pending ?: return
        val outcome = ExternalSignIn.outcome(callbackUrl, pending.state)
        ExternalSignIn.pending = null
        when (outcome) {
            ExternalSignIn.Outcome.SUCCESS, ExternalSignIn.Outcome.CANCELLED -> {
                hideError()
                returnTo(pending.originalUrl)
            }
            ExternalSignIn.Outcome.INVALID_STATE -> {
                showError(R.string.error_sign_in_state)
                returnTo(pending.originalUrl)
            }
            ExternalSignIn.Outcome.IGNORED -> {}
        }
    }

    private fun returnTo(url: String) {
        returnUrl = url
        val web = webView ?: return
        web.loadUrl(url)
        // When coming back from the background, onStart reconnects first and
        // still needs returnUrl.
        if (!sessionPurged) returnUrl = null
    }

    override fun onStart() {
        super.onStart()
        // The session cookie was wiped in onStop. Sign in again with the stored
        // key and reopen the page the user was on.
        if (sessionPurged && connectedView != null) reconnect()
        sessionPurged = false
    }

    override fun onStop() {
        super.onStop()
        // Leaving the screen: wipe the cookie from memory and disk, so that no
        // usable Nod cookie is left behind if the process is killed.
        if (connectedView != null && !awaitingResult && !isChangingConfigurations) {
            if (returnUrl == null) returnUrl = currentPage()
            sessionPurged = true
            SessionCookies.purge()
        }
    }

    /** The page on screen, if it belongs to the connected server. */
    private fun currentPage(): String? {
        val url = webView?.url ?: return null
        val origin = ConnectionPrefs.loadOrigin(this) ?: return null
        return url.takeIf {
            NavigationPolicy.decide(origin, it, true) == NavigationDecision.ALLOW_IN_WEBVIEW
        }
    }

    /** Connects again with the stored server and key, if there are any. */
    private fun reconnect() {
        val origin = ConnectionPrefs.loadOrigin(this)
        val key = SecretStores.tokenStore(this).loadToken()
        if (origin.isNullOrBlank() || key.isNullOrBlank()) return
        savedServer = origin
        removeConnectedView()
        connect(origin, key)
    }

    private fun connect(originText: String, key: String) {
        if (connecting || connectedView != null) return
        val parsed = OriginParser.parse(originText)
        if (parsed is OriginResult.Invalid) {
            showError(messageFor(parsed.reason))
            return
        }
        val origin = (parsed as OriginResult.Valid).origin
        connecting = true
        lifecycleScope.launch {
            val access = withContext(Dispatchers.IO) {
                NodAccess.authenticate(origin.canonical, key)
            }
            connecting = false
            if (access.error != null) {
                showError(messageFor(access.error))
                return@launch
            }
            SessionCookies.setSessionCookie(origin.canonical, access.cookie) {
                SecretStores.tokenStore(this@MainActivity).saveToken(key)
                ConnectionPrefs.saveOrigin(this@MainActivity, origin.canonical)
                savedServer = origin.canonical
                showConnected(origin)
            }
        }
    }

    private fun showError(@StringRes message: Int, onTap: (() -> Unit)? = null) {
        errorView.setText(message)
        errorView.visibility = View.VISIBLE
        errorView.setOnClickListener(onTap?.let { action -> View.OnClickListener { action() } })
        errorView.isClickable = onTap != null
    }

    private fun hideError() {
        errorView.visibility = View.GONE
    }

    private fun showConnected(origin: ServerOrigin) {
        hideError()
        // Without this the keyboard can stay open over the Nod page and swallow
        // the first back press.
        hideKeyboard()
        removeConnectedView()
        setupView.visibility = View.GONE

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, 0, 0)
        }
        bar.addView(
            TextView(this).apply {
                text = origin.canonical.removePrefix("https://")
                maxLines = 1
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        bar.addView(
            TextView(this).apply {
                text = "\u22EE"
                contentDescription = getString(R.string.menu)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                isClickable = true
                isFocusable = true
                setOnClickListener { showMenu(it) }
            },
            LinearLayout.LayoutParams(dp(48), dp(44))
        )
        column.addView(bar)
        val web = createWebView(origin, returnUrl.also { returnUrl = null })
        webView = web
        column.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(column, 0, matchParent())
        connectedView = column
    }

    private fun removeConnectedView() {
        connectedView?.let { root.removeView(it) }
        connectedView = null
        webView?.destroy()
        webView = null
        setupView.visibility = View.VISIBLE
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(0, MENU_RELOAD, 0, R.string.menu_reload)
            menu.add(0, MENU_CHANGE_SERVER, 1, R.string.menu_change_server)
            menu.add(0, MENU_ABOUT, 2, R.string.menu_about)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_RELOAD -> reloadPage()
                    MENU_CHANGE_SERVER -> confirmChangeServer()
                    MENU_ABOUT -> showAbout()
                }
                true
            }
        }.show()
    }

    /** Reloads with a fresh session, which also helps after a server restart. */
    private fun reloadPage() {
        hideError()
        returnUrl = currentPage()
        reconnect()
    }

    private fun confirmChangeServer() {
        AlertDialog.Builder(this)
            .setMessage(R.string.change_server_question)
            .setPositiveButton(R.string.menu_change_server) { _, _ ->
                SecretStores.wipeSession(this)
                recreate()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("${getString(R.string.app_name)} ${versionName()}")
            .setMessage(R.string.about_text)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.about_source) { _, _ ->
                openExternal(this, Uri.parse(getString(R.string.source_url)))
            }
            .show()
    }

    private fun versionName(): String =
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }
            .getOrNull().orEmpty()

    private fun hideKeyboard() {
        val input = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        input.hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(origin: ServerOrigin, startUrl: String?): WebView {
        val trusted = origin.canonical
        val web = WebView(this)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = false
            setSupportZoom(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            javaScriptCanOpenWindowsAutomatically = false
            setGeolocationEnabled(false)
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        web.webChromeClient = NodChromeClient(trusted)
        web.webViewClient = NodWebViewClient(trusted)
        web.setDownloadListener { url, _, contentDisposition, _, _ ->
            if (!DownloadPolicy.isAllowedDownload(url, trusted)) return@setDownloadListener
            val name = SafeFileName.sanitize(suggestedFileName(contentDisposition))
            pendingDownload = PendingDownload(url, name)
            launchForResult { createDownload.launch(name) }
        }
        web.loadUrl(startUrl ?: "$trusted/")
        return web
    }

    /** Opens a system screen and keeps the page alive behind it. */
    private fun launchForResult(launch: () -> Unit): Boolean {
        awaitingResult = true
        return try {
            launch()
            true
        } catch (_: ActivityNotFoundException) {
            awaitingResult = false
            false
        }
    }

    private inner class NodChromeClient(private val trusted: String) : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) {
            val granted = PermissionPolicy.grantedResources(
                request.origin.toString(),
                trusted,
                request.resources.toSet()
            )
            if (granted.isEmpty()) {
                request.deny()
                return
            }
            val mayRecord = ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (mayRecord) {
                request.grant(granted.toTypedArray())
            } else {
                pendingPermission = request
                launchForResult { audioPermission.launch(Manifest.permission.RECORD_AUDIO) }
            }
        }

        override fun onShowFileChooser(
            view: WebView?,
            callback: ValueCallback<Array<Uri>>?,
            params: FileChooserParams?
        ): Boolean {
            if (callback == null) return false
            fileCallback?.onReceiveValue(null)
            fileCallback = callback
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(
                    Intent.EXTRA_ALLOW_MULTIPLE,
                    params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                )
            }
            val opened = launchForResult { fileChooser.launch(intent) }
            if (!opened) fileCallback = null
            return opened
        }
    }

    private inner class NodWebViewClient(private val trusted: String) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val target = request.url.toString()
            when (NavigationPolicy.decide(trusted, target, request.isForMainFrame)) {
                NavigationDecision.ALLOW_IN_WEBVIEW -> return false
                NavigationDecision.BLOCK -> return true
                NavigationDecision.OPEN_EXTERNAL -> Unit
            }
            if (ExternalSignIn.wantsAppCallback(target)) {
                val launch = ExternalSignIn.prepare(target, view.url ?: trusted)
                ExternalSignIn.pending = launch
                openExternal(this@MainActivity, Uri.parse(launch.url))
            } else {
                openExternal(this@MainActivity, request.url)
            }
            return true
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest
        ): WebResourceResponse? {
            val scheme = request.url.scheme?.lowercase()
            if (scheme == "data" || scheme == "blob" || scheme == "about") return null
            val decision = NavigationPolicy.decide(
                trusted,
                request.url.toString(),
                request.isForMainFrame
            )
            if (decision == NavigationDecision.ALLOW_IN_WEBVIEW) return null
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                403,
                "Forbidden",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0))
            )
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            if (request.isForMainFrame) showError(R.string.error_page) { reloadPage() }
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: SslError
        ) {
            // Never continue past a certificate error.
            handler.cancel()
        }
    }

    private fun startDownload(target: Uri, download: PendingDownload, web: WebView) {
        if (download.url.startsWith("blob:", ignoreCase = true)) {
            val output = runCatching { contentResolver.openOutputStream(target) }.getOrNull()
            if (output == null) {
                finishDownload(target, download, false)
                return
            }
            BlobExporter.export(web, download.url, output) { ok ->
                finishDownload(target, download, ok)
            }
            return
        }
        val cookie = CookieManager.getInstance().getCookie(download.url)
        thread {
            val ok = runCatching {
                contentResolver.openOutputStream(target)?.use { output ->
                    Downloader.fetch(download.url, cookie, output)
                } ?: false
            }.getOrDefault(false)
            runOnUiThread { finishDownload(target, download, ok) }
        }
    }

    private fun finishDownload(target: Uri, download: PendingDownload, ok: Boolean) {
        if (!ok) deleteTarget(target)
        val message = if (ok) {
            getString(R.string.download_saved, download.name)
        } else {
            getString(R.string.download_failed)
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    /** Never leaves an empty or partial file behind. */
    private fun deleteTarget(target: Uri) {
        runCatching { DocumentsContract.deleteDocument(contentResolver, target) }
            .onFailure { runCatching { contentResolver.delete(target, null, null) } }
    }

    private fun matchParent() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class PendingDownload(val url: String, val name: String)

    private companion object {
        const val MENU_RELOAD = 1
        const val MENU_CHANGE_SERVER = 2
        const val MENU_ABOUT = 3
    }
}

private fun suggestedFileName(contentDisposition: String?): String {
    val marker = "filename="
    val index = contentDisposition?.indexOf(marker, ignoreCase = true) ?: -1
    if (contentDisposition == null || index < 0) return "download"
    return contentDisposition.substring(index + marker.length)
        .substringBefore(';')
        .trim()
        .trim('"')
        .ifBlank { "download" }
}

private fun openExternal(context: Context, uri: Uri) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: ActivityNotFoundException) {
        // No browser installed: opening nothing is safer than using the WebView.
    }
}

@StringRes
private fun messageFor(reason: OriginError): Int = when (reason) {
    OriginError.EMPTY -> R.string.error_origin_empty
    OriginError.NOT_ABSOLUTE -> R.string.error_origin_not_absolute
    OriginError.UNSUPPORTED_SCHEME -> R.string.error_origin_scheme
    OriginError.HAS_USERINFO -> R.string.error_origin_userinfo
    OriginError.HAS_QUERY, OriginError.HAS_FRAGMENT, OriginError.HAS_PATH ->
        R.string.error_origin_path
    OriginError.BAD_HOST -> R.string.error_origin_host
    OriginError.BAD_PORT -> R.string.error_origin_port
}

@StringRes
private fun messageFor(error: ConnectionError): Int = when (error) {
    ConnectionError.OFFLINE -> R.string.error_offline
    ConnectionError.TLS -> R.string.error_tls
    ConnectionError.UNAUTHORIZED -> R.string.error_unauthorized
    ConnectionError.SERVER_REJECTED -> R.string.error_rejected
    ConnectionError.UNKNOWN -> R.string.error_unknown
}

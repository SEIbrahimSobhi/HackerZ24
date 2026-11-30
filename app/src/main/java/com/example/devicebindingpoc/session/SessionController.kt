package com.example.devicebindingpoc.session

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import com.example.devicebindingpoc.model.DeviceProfile
import com.example.devicebindingpoc.model.NameValue

/**
 * Device-binding session controller (same mechanics as original activateProfileSession /
 * setInactiveState, plus re-applying the full captured cookie set + clearing cache).
 */
class SessionController(private val webView: WebView) {

    var isSessionActive: Boolean = false; private set
    var activeProfile: DeviceProfile? = null; private set

    companion object {
        const val BASE = "https://student.metmans.edu.eg"
        const val LOGIN_URL = "$BASE/login"
        const val HOME_URL = "$BASE/home"
        const val MDK_MAX_AGE = 60 * 60 * 24 * 365 * 5   // 5 years, same as site + original
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(onPageFinished: (String) -> Unit, onProgress: (Int) -> Unit) {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        // We do NOT add a JavascriptInterface. Credential injection is one-shot evaluateJavascript.
        webView.webViewClient = object : android.webkit.WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) { onPageFinished(url.orEmpty()) }
        }
        webView.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) { onProgress(newProgress) }
        }
    }

    /** Same order as original: stop -> clear storage -> clear cookies -> set UA + cookies -> flush -> load. */
    fun activate(profile: DeviceProfile, onLoaded: () -> Unit = {}) {
        webView.stopLoading()
        WebStorage.getInstance().deleteAllData()

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.removeAllCookies {
            webView.settings.userAgentString = profile.userAgent.ifBlank { DeviceProfile.DEFAULT_USER_AGENT }

            // Core device-binding values
            if (profile.deviceKey.isNotBlank()) {
                cm.setCookie(BASE, "mdk=${profile.deviceKey}; path=/; max-age=$MDK_MAX_AGE; Secure; SameSite=Lax")
                // also localStorage met_device_key (site reads cookie first, then LS; this self-heals either way)
                webView.evaluateJavascript("try{localStorage.setItem('met_device_key', ${org.json.JSONObject.quote(profile.deviceKey)});}catch(e){}", null)
            }
            if (profile.deviceId.isNotBlank()) {
                cm.setCookie(BASE, "device_id=${profile.deviceId}; path=/")
            }
            // Re-apply any additional captured cookies (session cookies etc.)
            applyCookies(cm, profile.cookies)

            cm.flush()
            isSessionActive = true
            activeProfile = profile
            val startUrl = profile.tabs.firstOrNull()?.url ?: LOGIN_URL
            webView.loadUrl(startUrl)
            onLoaded()
        }
    }

    fun setInactive(clearWebView: Boolean) {
        isSessionActive = false
        activeProfile = null
        if (clearWebView) clearSession()
    }

    /** Same + more thorough clearing. */
    fun clearSession() {
        webView.stopLoading()
        WebStorage.getInstance().deleteAllData()
        webView.clearCache(true)
        webView.clearFormData()
        webView.clearHistory()
        CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
        webView.loadUrl("about:blank")
    }

    private fun applyCookies(cm: CookieManager, cookies: List<NameValue>) {
        // Don't override mdk/device_id we just set explicitly.
        cookies.filter { it.name != "mdk" && it.name != "device_id" }.forEach { c ->
            runCatching { cm.setCookie(BASE, "${c.name}=${c.value}; path=/") }
        }
    }
}

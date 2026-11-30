package com.example.devicebindingpoc.capture

import android.webkit.CookieManager
import android.webkit.WebView
import com.example.devicebindingpoc.model.AccountTabItem
import com.example.devicebindingpoc.model.DeviceProfile
import com.example.devicebindingpoc.model.NameValue

/**
 * Capture from our OWN WebView (original captureAndAutoSaveProfile) + read the site's hidden
 * device fields. NOTE v2 FIX: caller should SAVE *and* ACTIVATE (original only saved).
 */
object WebViewCapture {

    fun capture(
        webView: WebView,
        nextIndex: Int,
        homeUrl: String,
        onCaptured: (DeviceProfile) -> Unit
    ) {
        val cm = CookieManager.getInstance(); cm.flush()
        val cookieStr = cm.getCookie("https://student.metmans.edu.eg").orEmpty()
        val cookieList = CaptureParser.splitCookies(cookieStr)
        val cookieMap = cookieList.associate { it.name to it.value }

        // localStorage key + hidden fields, in one JS evaluation returning JSON.
        val js = """
            (function(){
              function val(n){var e=document.querySelector('input[name="'+n+'"]');return e?e.value:'';}
              return JSON.stringify({
                met_device_key: (function(){try{return localStorage.getItem('met_device_key')||'';}catch(e){return '';}})(),
                device_key: val('device_key'),
                device_id: val('device_id') || (document.getElementById('device_id')||{}).value || '',
                device_type: val('device_type'),
                os_version: val('os_version'),
                num_id: val('num_id'),
                user_agent: navigator.userAgent
              });
            })();
        """.trimIndent()

        webView.evaluateJavascript(js) { result ->
            val obj = runCatching { org.json.JSONObject(unquoteJs(result)) }.getOrNull()

            val lsKey = obj?.optString("met_device_key").orEmpty()
            val hiddenKey = obj?.optString("device_key").orEmpty()
            val mdk = cookieMap["mdk"].orEmpty().ifBlank { lsKey.ifBlank { hiddenKey } }
            val devId = cookieMap["device_id"].orEmpty().ifBlank { obj?.optString("device_id").orEmpty() }
            val ua = webView.settings.userAgentString ?: obj?.optString("user_agent").orEmpty()

            val profile = DeviceProfile(
                name = "account_$nextIndex",
                deviceId = devId,
                deviceKey = mdk,
                userAgent = ua,
                numId = obj?.optString("num_id").orEmpty(),     // v2: capture if present (original left blank)
                isOwnAccount = nextIndex == 1,
                tabs = mutableListOf(AccountTabItem(AccountTabItem.DEFAULT_TITLE, homeUrl)),
                deviceType = obj?.optString("device_type").orEmpty(),
                osVersion = obj?.optString("os_version").orEmpty(),
                cookies = cookieList,
                capturedAtMillis = System.currentTimeMillis(),
                source = "webview"
            )
            onCaptured(profile)
        }
    }

    /** evaluateJavascript returns a JSON-encoded string; unwrap one layer. */
    private fun unquoteJs(raw: String?): String {
        if (raw == null) return "{}"
        var s = raw.trim()
        if (s == "null") return "{}"
        if (s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
        }
        return s
    }
}

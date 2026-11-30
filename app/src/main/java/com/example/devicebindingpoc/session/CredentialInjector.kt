package com.example.devicebindingpoc.session

import android.webkit.WebView
import com.example.devicebindingpoc.model.DeviceProfile
import org.json.JSONObject

/** Same injection as original injectCredentialsIfPresent (safe-escaped, no auto-submit). */
object CredentialInjector {

    fun inject(webView: WebView, profile: DeviceProfile, onDone: (() -> Unit)? = null): Boolean {
        if (profile.numId.isBlank() && profile.password.isBlank()) return false
        val escNum = JSONObject.quote(profile.numId)
        val escPass = JSONObject.quote(profile.password)
        val js = """
            (function() {
                var n = document.querySelector('input[name="num_id"]');
                var p = document.querySelector('input[name="password"]');
                if (n && $escNum) {
                    n.value = $escNum;
                    n.dispatchEvent(new Event('input', { bubbles: true }));
                    n.dispatchEvent(new Event('change', { bubbles: true }));
                }
                if (p && $escPass) {
                    p.value = $escPass;
                    p.dispatchEvent(new Event('input', { bubbles: true }));
                    p.dispatchEvent(new Event('change', { bubbles: true }));
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { onDone?.invoke() }
        return true
    }
}

package com.example.devicebindingpoc.vpn

import com.example.devicebindingpoc.capture.CaptureParser
import com.example.devicebindingpoc.model.DeviceProfile
import com.example.devicebindingpoc.model.NameValue
import java.net.Socket

/**
 * TLS interception for a matched host.
 *
 * Real implementation:
 *   1) server side: SSLSocket(server=true) with a keystore containing our issued leaf, present it;
 *      require client NOT to send anything sensitive before we verify; client trusts our CA.
 *   2) client side: SSLSocket to real server, **verify the real server certificate against system
 *      trust anchors** (do NOT disable verification!), SNI=host, ALPN h2/http1.1.
 *   3) read decrypted HTTP request (+ body) and response; feed onHttpExchange; relay back.
 *   4) re-encrypt to client.
 *
 * We extract: Cookie header, Set-Cookie (mdk/device_id/session), `mdk`/`device_key` hidden fields,
 * `met_device_key`, User-Agent, and (only if captureLoginCredentials) `num_id`/`password` from a
 * login POST. UNVERIFIED scaffold.
 */
class TlsInterceptor(private val certificateAuthority: CertificateAuthority) {

    fun intercept(
        client: Socket,
        upstream: Socket,
        host: String,
        captureLoginCredentials: Boolean,
        onCapture: (DeviceProfile) -> Unit
    ) {
        val leaf = certificateAuthority.issueLeaf(host)   // ready; feed into SSLContext key manager
        // TODO(verify): build SSLSockets, pump, call onHttpExchange(...) on each request.
    }

    fun onHttpExchange(
        host: String,
        requestLine: String,
        requestHeaders: List<NameValue>,
        requestBody: String,
        responseHeaders: List<NameValue>,
        userAgent: String,
        captureLoginCredentials: Boolean,
        onCapture: (DeviceProfile) -> Unit
    ) {
        val cookieHeader = requestHeaders.firstOrNull { it.name.equals("Cookie", true) }?.value.orEmpty()
        val reqCookies = CaptureParser.splitCookies(cookieHeader)
        val setCookies = responseHeaders.filter { it.name.equals("Set-Cookie", true) }.map { it.value.substringBefore(";").trim() }
            .filter { it.contains("=") }.map { val i = it.indexOf('='); NameValue(it.substring(0, i), it.substring(i + 1)) }
        val all = (reqCookies + setCookies).distinctBy { it.name }
        val map = all.associate { it.name to it.value }

        val mdk = map["mdk"].orEmpty()
        val devId = map["device_id"].orEmpty()
        if (mdk.isBlank() && devId.isBlank()) return

        var numId = ""; var password = ""
        if (captureLoginCredentials && requestBody.contains("=")) {
            val params = requestBody.split("&").map { it.trim() }.filter { it.contains("=") }
                .associate { val i = it.indexOf('='); urlDecode(it.substring(0, i)) to urlDecode(it.substring(i + 1)) }
            numId = params["num_id"].orEmpty(); password = params["password"].orEmpty()
        }

        onCapture(
            DeviceProfile(
                name = "vpn_account", deviceId = devId, deviceKey = mdk, userAgent = userAgent,
                numId = numId, password = password, cookies = all,
                capturedAtMillis = System.currentTimeMillis(), source = "vpn"
            )
        )
    }

    private fun urlDecode(s: String) = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}

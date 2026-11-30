package com.example.devicebindingpoc.capture

import com.example.devicebindingpoc.model.AccountTabItem
import com.example.devicebindingpoc.model.DeviceProfile
import com.example.devicebindingpoc.model.NameValue
import org.json.JSONObject

/** Same logic as original parseSmartProfileText, cleaned up + cookie extraction. */
object CaptureParser {

    private val mdkRegex = Regex("""(?:^|[;\s"'&=])(?:mdk|device_key|met_device_key)\s*[:=]\s*["']?([a-zA-Z0-9._\-~+/=]{6,})["']?""")
    private val devIdRegex = Regex("""(?:^|[;\s"'&=])device_id\s*[:=]\s*["']?([a-zA-Z0-9._\-~+/=]{6,})["']?""")
    private val uaRegex = Regex("""(?i)(?:user-agent|user_agent|ua)\s*[:=]\s*["']?([^\r\n"']+)["']?""")
    private val numIdRegex = Regex("""(?:num_id)\s*[:=]\s*["']?(\d{10,16})["']?""")

    fun parseSmartProfileText(
        raw: String,
        currentUserAgent: String,
        nextIndex: Int,
        defaultUrl: String,
        source: String
    ): DeviceProfile? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // 1) JSON profile
        if (trimmed.startsWith("{")) {
            runCatching {
                val p = DeviceProfile.fromJson(JSONObject(trimmed), defaultUrl, "account_$nextIndex")
                if (p.deviceKey.isNotBlank() || p.deviceId.isNotBlank()) {
                    return p.copy(source = p.source.ifBlank { source }, tabs = p.tabs.ifEmpty { mutableListOf(AccountTabItem(AccountTabItem.DEFAULT_TITLE, defaultUrl)) })
                }
            }
        }

        // 2) Regex fallback
        val mdk = mdkRegex.find(trimmed)?.groupValues?.getOrNull(1).orEmpty()
        val devId = devIdRegex.find(trimmed)?.groupValues?.getOrNull(1).orEmpty()
        val ua = uaRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null } ?: currentUserAgent
        val numId = numIdRegex.find(trimmed)?.groupValues?.getOrNull(1).orEmpty()
        val cookies = parseCookieHeader(trimmed)

        if (mdk.isBlank() && devId.isBlank()) return null

        return DeviceProfile(
            name = "account_$nextIndex",
            deviceId = devId,
            deviceKey = mdk,
            userAgent = ua,
            numId = numId,
            isOwnAccount = false,                  // caller decides
            tabs = mutableListOf(AccountTabItem(AccountTabItem.DEFAULT_TITLE, defaultUrl)),
            cookies = cookies,
            capturedAtMillis = System.currentTimeMillis(),
            source = source
        )
    }

    /** Parse `a=b; c=d` cookie strings appearing in raw text. */
    fun parseCookieHeader(raw: String): List<NameValue> {
        val out = mutableListOf<NameValue>()
        // look for a Cookie header or `cookie` json key value
        Regex("""(?i)(?:^|\n)\s*(?:cookie|set-cookie)\s*:\s*([^\r\n]+)""").findAll(raw).forEach { m ->
            splitCookies(m.groupValues[1]).forEach { out.add(it) }
        }
        return out.distinctBy { it.name }
    }

    fun splitCookies(cookieStr: String): List<NameValue> =
        cookieStr.split(";").map { it.trim() }.filter { it.contains("=") }.map {
            val idx = it.indexOf('='); NameValue(it.substring(0, idx).trim(), it.substring(idx + 1).trim())
        }
}

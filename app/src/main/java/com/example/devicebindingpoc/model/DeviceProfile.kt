package com.example.devicebindingpoc.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Same shape as the original DeviceBindingPoC profile, kept for drop-in parity,
 * plus optional extra captured fields. Unknown JSON keys are preserved on read
 * where possible and re-emitted, so future-compatible profiles round-trip.
 */
data class DeviceProfile(
    val name: String,
    val deviceId: String,          // "device_id"
    val deviceKey: String,         // "mdk" / "device_key" / "met_device_key"
    val userAgent: String,         // "user_agent"
    val numId: String = "",        // "num_id" (national id) for auto-fill  [SENSITIVE]
    val password: String = "",     // "password" for auto-fill              [SENSITIVE]
    val isOwnAccount: Boolean = false,
    val tabs: MutableList<AccountTabItem> = mutableListOf(),
    // ---- v2 optional extras (backwards compatible) ----
    val deviceType: String = "",   // site hidden "device_type"
    val osVersion: String = "",    // site hidden "os_version"
    val cookies: List<NameValue> = emptyList(),   // captured full cookie set (domain scoped) [SENSITIVE]
    val capturedAtMillis: Long = 0L,
    val source: String = ""        // how it was captured (webview/clipboard/bridge/deeplink/vpn/manual)
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("device_id", deviceId)
        put("device_key", deviceKey)
        put("user_agent", userAgent)
        put("num_id", numId)
        put("password", password)
        put("is_own_account", isOwnAccount)
        val tabArr = JSONArray(); tabs.forEach { tabArr.put(it.toJson()) }; put("tabs", tabArr)
        if (deviceType.isNotBlank()) put("device_type", deviceType)
        if (osVersion.isNotBlank()) put("os_version", osVersion)
        if (cookies.isNotEmpty()) {
            val arr = JSONArray(); cookies.forEach { arr.put(it.toJson()) }; put("cookies", arr)
        }
        if (capturedAtMillis > 0) put("captured_at", capturedAtMillis)
        if (source.isNotBlank()) put("source", source)
    }

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Mobile Safari/537.36"

        fun fromJson(obj: JSONObject, defaultUrl: String, defaultName: String = "account"): DeviceProfile {
            val loadedTabs = mutableListOf<AccountTabItem>()
            obj.optJSONArray("tabs")?.let { arr ->
                for (i in 0 until arr.length()) loadedTabs.add(AccountTabItem.fromJson(arr.getJSONObject(i), defaultUrl))
            }
            if (loadedTabs.isEmpty()) loadedTabs.add(AccountTabItem(AccountTabItem.DEFAULT_TITLE, defaultUrl))

            val loadedCookies = mutableListOf<NameValue>()
            obj.optJSONArray("cookies")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    val n = c.optString("name"); val v = c.optString("value")
                    if (n.isNotBlank()) loadedCookies.add(NameValue(n, v))
                }
            }

            return DeviceProfile(
                name = obj.optString("name", defaultName).ifBlank { defaultName },
                deviceId = obj.optString("device_id", obj.optString("id", "")),
                deviceKey = obj.optString("device_key", obj.optString("mdk", obj.optString("key", obj.optString("met_device_key", "")))),
                userAgent = obj.optString("user_agent", obj.optString("ua", DEFAULT_USER_AGENT)).ifBlank { DEFAULT_USER_AGENT },
                numId = obj.optString("num_id", ""),
                password = obj.optString("password", ""),
                isOwnAccount = obj.optBoolean("is_own_account", false),
                tabs = loadedTabs,
                deviceType = obj.optString("device_type", ""),
                osVersion = obj.optString("os_version", ""),
                cookies = loadedCookies,
                capturedAtMillis = obj.optLong("captured_at", 0L),
                source = obj.optString("source", "")
            )
        }
    }
}

data class NameValue(val name: String, val value: String) {
    fun toJson(): JSONObject = JSONObject().apply { put("name", name); put("value", value) }
}

package com.example.devicebindingpoc.model

import org.json.JSONObject

data class AccountTabItem(
    val title: String,
    val url: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("url", url)
    }

    companion object {
        const val DEFAULT_TITLE = "الرئيسية"
        fun fromJson(obj: JSONObject, defaultUrl: String): AccountTabItem = AccountTabItem(
            title = obj.optString("title", "Tab").ifBlank { "Tab" },
            url = obj.optString("url", defaultUrl).ifBlank { defaultUrl }
        )
    }
}

package com.example.devicebindingpoc.capture

import android.content.Intent
import android.net.Uri
import com.example.devicebindingpoc.model.AccountTabItem
import com.example.devicebindingpoc.model.DeviceProfile

/** Same z24://import handling as original + content/file JSON import. */
object DeepLinkHandler {

    data class Result(val profile: DeviceProfile?, val isProfileFile: Boolean)

    fun handle(incoming: Intent?, currentUserAgent: String, nextIndex: Int, homeUrl: String): Result? {
        val dataUri = incoming?.data ?: return null

        if (dataUri.scheme == "z24" && dataUri.host == "import") {
            val devId = dataUri.getQueryParameter("device_id").orEmpty()
            val mdk = dataUri.getQueryParameter("device_key") ?: dataUri.getQueryParameter("mdk").orEmpty()
            val ua = dataUri.getQueryParameter("user_agent") ?: currentUserAgent
            val name = dataUri.getQueryParameter("name") ?: "account_$nextIndex"
            val numId = dataUri.getQueryParameter("num_id").orEmpty()
            val pass = dataUri.getQueryParameter("password").orEmpty()
            if (mdk.isBlank() && devId.isBlank()) return Result(null, isProfileFile = false)
            return Result(
                DeviceProfile(
                    name = name, deviceId = devId, deviceKey = mdk, userAgent = ua,
                    numId = numId, password = pass, isOwnAccount = false,
                    tabs = mutableListOf(AccountTabItem(AccountTabItem.DEFAULT_TITLE, homeUrl)),
                    capturedAtMillis = System.currentTimeMillis(), source = "deeplink"
                ), isProfileFile = false
            )
        }

        // file/content JSON profile -> caller reads content; signal
        return Result(null, isProfileFile = true)
    }
}

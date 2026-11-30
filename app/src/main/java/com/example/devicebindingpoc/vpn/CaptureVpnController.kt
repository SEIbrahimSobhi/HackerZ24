package com.example.devicebindingpoc.vpn

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.activity.result.ActivityResultLauncher
import java.io.File

/** App-facing controller: prepare -> user consent -> start; export CA; stop. */
class CaptureVpnController(private val appContext: Context) {

    /** Returns a consent Intent to launch, or null if VPN permission already granted. */
    fun prepareIntent(): Intent? = VpnService.prepare(appContext)

    fun start() {
        val i = Intent(appContext, CaptureVpnService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) appContext.startForegroundService(i)
        else appContext.startService(i)
    }

    fun stop() { appContext.startService(Intent(appContext, CaptureVpnService::class.java).setAction(CaptureVpnService.ACTION_STOP)) }

    /** Write the PUBLIC CA cert (PEM) to cache for the user to download + install. */
    fun exportCaCertificate(): File {
        val ca = CertificateAuthority(File(appContext.filesDir, "ca")).apply { CertificateAuthority.registerProvider(); ensureCa() }
        return ca.exportCaCertificate(File(appContext.cacheDir, "ca/devicebinding-ca.pem"))
    }

    companion object {
        /** Wire with registerForActivityResult(ActivityResultContracts.StartActivityForResult()). */
        fun onPrepareResult(launcher: ActivityResultLauncher<Intent>, intent: Intent?, controller: CaptureVpnController) {
            if (intent != null) launcher.launch(intent) else controller.start()
        }
    }
}

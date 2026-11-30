package com.example.devicebindingpoc.app

import android.app.Application
import com.example.devicebindingpoc.vpn.CertificateAuthority

class DeviceBindingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CertificateAuthority.registerProvider()   // BouncyCastle for local CA
    }
}

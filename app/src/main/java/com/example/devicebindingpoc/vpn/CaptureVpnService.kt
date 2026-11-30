package com.example.devicebindingpoc.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.devicebindingpoc.R
import java.io.File

/**
 * Built-in VPN for capture (Proxyman-style), implemented on Android VpnService.
 *
 * Flow (see docs/VPN_CAPTURE.md):
 *   app requests VpnService.prepare -> user grants VPN -> we build a TUN interface ->
 *   route device traffic to it -> a [Tunnel] turns raw IP into TCP -> local [MitmProxyServer]
 *   (SOCKS5/CONNECT) -> TLS interception with [CertificateAuthority] -> capture mdk/device_id/
 *   cookies/UA for OUR target -> emit into [CaptureStore]. NOTHING is sent off-device.
 *
 * SAFETY: we addDisallowedApplication(our package) so our own upstream sockets don't loop,
 * and protect() upstream fds. Only intended for capturing YOUR OWN traffic on YOUR OWN device.
 *
 * This is an UNVERIFIED scaffold; a real [Tunnel] + native tunnel are required to move packets.
 */
class CaptureVpnService : VpnService() {

    private var tunFd: ParcelFileDescriptor? = null
    private var tunnel: Tunnel? = null
    private var proxy: MitmProxyServer? = null
    private var ca: CertificateAuthority? = null

    override fun onCreate() {
        super.onCreate()
        CertificateAuthority.registerProvider()
        ca = CertificateAuthority(File(filesDir, "ca")).apply { ensureCa() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            else -> startCapture()
        }
        return START_STICKY
    }

    private fun startCapture() {
        startForegroundNotification()

        // Start local MITM proxy (SOCKS5/CONNECT) fed by the tunnel.
        val authority = ca ?: return
        val proxyServer = MitmProxyServer(
            port = PROXY_PORT,
            certificateAuthority = authority,
            targetMatcher = TargetMatcher.default(),     // only inspect our target host; tunnel rest through
            protectSocket = { fd -> protect(fd) },
            onCapture = { captured -> CaptureStore.add(captured); broadcastCapture() }
        )
        proxy = proxyServer
        proxyServer.start()

        val builder = Builder()
            .setSession(SESSION_NAME)
            .setMtu(1500)
            .addAddress("10.242.0.2", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
            .setBlocking(true)
            // avoid routing our OWN upstream traffic back into the TUN (loop):
            .addDisallowedApplication(packageName)

        val fd = builder.establish() ?: run { stopSelf(); return }
        tunFd = fd

        // Hand raw TUN fd to the tunnel which forwards to our local proxy.
        tunnel = (if (USE_TUN2SOCKS) Tun2SocksTunnel() else NoopTunnel()).also {
            it.start(fd, PROXY_PORT, protect = { sockFd -> protect(sockFd) })
        }
    }

    override fun onRevoke() { stopCapture(); super.onRevoke() }
    override fun onDestroy() { stopCapture(); super.onDestroy() }

    private fun stopCapture() {
        runCatching { tunnel?.stop() }; tunnel = null
        runCatching { proxy?.stop() }; proxy = null
        runCatching { tunFd?.close() }; tunFd = null
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, getString(R.string.vpn_title), NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(getString(R.string.vpn_notification_text))
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else startForeground(NOTIF_ID, notification)
    }

    private fun broadcastCapture() { /* emit local broadcast / call callback; in-app listens via CaptureStore */ }

    companion object {
        const val ACTION_STOP = "com.example.devicebindingpoc.STOP_VPN"
        const val SESSION_NAME = "DeviceBindingCapture"
        const val CHANNEL_ID = "vpn_capture"
        const val NOTIF_ID = 4242
        const val PROXY_PORT = 8888
        const val USE_TUN2SOCKS = true   // set false to use NoopTunnel while developing
    }
}

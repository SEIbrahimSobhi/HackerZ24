package com.example.devicebindingpoc.vpn

import com.example.devicebindingpoc.model.DeviceProfile
import com.example.devicebindingpoc.model.NameValue
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local MITM proxy (SOCKS5 + HTTP CONNECT) fed by the [Tunnel].
 *
 * For hosts matching [targetMatcher], terminate TLS with a leaf from [certificateAuthority],
 * re-originate TLS to the real server (verifying it against system CAs!), and inspect HTTP.
 * For everything else, just relay bytes. Upstream sockets are protect()'ed via [protectSocket].
 *
 * UNVERIFIED scaffold. A real SOCKS5/CONNECT state machine + TLS engine is required.
 * Nothing is transmitted off-device; [onCapture] fires locally only.
 */
class MitmProxyServer(
    private val port: Int,
    private val certificateAuthority: CertificateAuthority,
    private val targetMatcher: TargetMatcher,
    private val protectSocket: (Int) -> Boolean,
    private val onCapture: (DeviceProfile) -> Unit,
    private val captureLoginCredentials: Boolean = false     // sensitive; off by default
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val tls = TlsInterceptor(certificateAuthority)

    fun start() {
        if (running.getAndSet(true)) return
        Thread {
            try {
                val s = ServerSocket(); s.reuseAddress = true
                s.bind(InetSocketAddress("127.0.0.1", port)); serverSocket = s
                while (running.get()) { val c = try { s.accept() } catch (_: Exception) { break }; pool.execute { handle(c) } }
            } catch (_: Exception) { running.set(false) }
        }.start()
    }

    fun stop() { running.set(false); runCatching { serverSocket?.close() }; pool.shutdownNow() }

    private fun handle(client: Socket) {
        client.use { sock ->
            try {
                sock.soTimeout = 15000
                // TODO(verify): negotiate SOCKS5 (0x05) or HTTP CONNECT; obtain target host:port.
                //   SOCKS5: greeting, auth-none, CONNECT host/port; HTTP CONNECT host:port then 200.
                val targetHost = readTargetHost(sock.getInputStream()) ?: return
                val upstream = Socket(); protectSocket(upstreamToFd(upstream))      // protect() upstream!
                upstream.connect(InetSocketAddress(targetHost, 443), 15000)

                if (targetMatcher.shouldInspect(targetHost)) {
                    // Terminate client TLS with our leaf; re-originate to upstream; inspect HTTP.
                    tls.intercept(client = sock, upstream = upstream, host = targetHost,
                        captureLoginCredentials = captureLoginCredentials, onCapture = onCapture)
                } else {
                    // plain relay (don't inspect)
                    relay(sock.getInputStream(), upstream.getOutputStream())
                }
            } catch (_: Exception) {}
        }
    }

    // --- helpers (scaffold) ---
    private fun readTargetHost(input: InputStream): String? = null   // TODO(verify)
    private fun upstreamToFd(s: Socket): Int = -1                    // TODO(verify): use java.lang.reflect on impl to protect(fd)
    private fun relay(`in`: InputStream, out: OutputStream) {}       // TODO(verify)
}

/** Decide which hosts to MITM-inspect. Default: only our target site. */
class TargetMatcher(private val suffixes: List<String>) {
    fun shouldInspect(host: String): Boolean = suffixes.any { host == it || host.endsWith(".$it") }
    companion object { fun default() = TargetMatcher(listOf("metmans.edu.eg")) }
}

/** Capture sink (in-memory; nothing leaves device). */
object CaptureStore {
    private val captured = java.util.Collections.synchronizedList(mutableListOf<DeviceProfile>())
    fun add(p: DeviceProfile) { captured.add(p) }
    fun snapshot(): List<DeviceProfile> = captured.toList()
    fun clear() = captured.clear()
}

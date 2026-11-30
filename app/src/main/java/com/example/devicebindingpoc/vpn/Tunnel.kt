package com.example.devicebindingpoc.vpn

import android.os.ParcelFileDescriptor

/**
 * Seam for the raw-IP <-> TCP bridge.
 *
 * Android VpnService hands us a TUN fd of raw IP packets. Turning that into TCP streams
 * (IP reassembly, TCP state machine, retransmission) is NOT in the Android SDK. In production
 * implement this with a proven native tunnel (e.g. tun2socks / hev-socks5-tunnel / badvpn)
 * that forwards to a local SOCKS5 proxy, and protect() upstream sockets so they don't loop
 * back into the TUN. See docs/VPN_CAPTURE.md.
 */
interface Tunnel {
    /** Start forwarding TUN traffic to the local proxy at 127.0.0.1:[proxyPort]. */
    fun start(tunFd: ParcelFileDescriptor, proxyPort: Int, protect: (Int) -> Boolean)
    fun stop()
}

/** Placeholder: does NOT move packets. Replace with a real implementation. */
class NoopTunnel : Tunnel {
    override fun start(tunFd: ParcelFileDescriptor, proxyPort: Int, protect: (Int) -> Boolean) { /* TODO(verify) */ }
    override fun stop() {}
}

/**
 * Skeleton for a tun2socks-backed tunnel. Requires a pinned, reviewed native dependency
 * packaged under app/src/main/jniLibs/<abi>/. Not wired in this unverified scaffold.
 */
class Tun2SocksTunnel : Tunnel {
    override fun start(tunFd: ParcelFileDescriptor, proxyPort: Int, protect: (Int) -> Boolean) {
        // TODO(verify): load native lib; pass tunFd.fd, "127.0.0.1", proxyPort; route protect()
    }
    override fun stop() { /* TODO(verify) */ }
}

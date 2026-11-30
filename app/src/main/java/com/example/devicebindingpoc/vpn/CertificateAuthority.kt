package com.example.devicebindingpoc.vpn

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.X509v3CertificateBuilder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.openssl.jcajce.JcaPEMWriter
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.StringWriter
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

/**
 * Local Certificate Authority for MITM, built with BouncyCastle.
 *
 * Android has NO public API to CREATE X.509 certificates, hence BouncyCastle.
 * The CA private key stays in app-private storage (encrypt it with ProfileCrypto in production);
 * only the PUBLIC CA certificate is exported for the user to install. NOT committed anywhere.
 *
 * NOT verified by a build in this environment.
 */
class CertificateAuthority(private val storageDir: File) {

    data class Issued(val keyPair: KeyPair, val certificate: X509Certificate)

    private val rng = SecureRandom()
    private val leafCache = ConcurrentHashMap<String, Issued>()

    private val caKeyFile get() = File(storageDir, "ca.key.pem")
    private val caCertFile get() = File(storageDir, "ca.cert.pem")

    private var ca: Issued? = null

    fun ensureCa(): Issued {
        ca?.let { return it }
        val loaded = loadCa()
        if (loaded != null) { ca = loaded; return loaded }
        val created = createSelfSignedCa()
        persistCa(created)
        ca = created
        return created
    }

    /** PEM text of the PUBLIC CA certificate, for the user to download + install. */
    fun caCertificatePem(): String = pem(ensureCa().certificate)

    /** Public CA cert written to a shareable file. */
    fun exportCaCertificate(outFile: File): File {
        outFile.parentFile?.mkdirs()
        outFile.writeText(caCertificatePem())
        return outFile
    }

    /** Issue (and cache) a leaf cert for [host], signed by our CA. */
    fun issueLeaf(host: String): Issued {
        leafCache[host]?.let { return it }
        val caIssued = ensureCa()
        val keyPair = newKeyPair()
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 24L * 3600 * 1000)
        val notAfter = Date(now + 825L * 24 * 3600 * 1000)   // < ~825 days
        val issuer = X500Name(caIssued.certificate.subjectX500Principal.name)
        val subject = X500Name("CN=$host")

        val builder: X509v3CertificateBuilder = JcaX509v3CertificateBuilder(
            issuer, randomSerial(), notBefore, notAfter, subject, keyPair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        builder.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.digitalSignature or KeyUsage.keyEncipherment))
        builder.addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
        builder.addExtension(Extension.subjectAlternativeName, false, GeneralNames(GeneralName(GeneralName.dNSName, host)))

        val signer = JcaContentSignerBuilder(SIG_ALG).setProvider(BC).build(caIssued.keyPair.private)
        val cert = JcaX509CertificateConverter().setProvider(BC).getCertificate(builder.build(signer))
        val issued = Issued(keyPair, cert)
        leafCache[host] = issued
        return issued
    }

    // ---------- CA persistence ----------
    private fun createSelfSignedCa(): Issued {
        val keyPair = newKeyPair()
        val name = X500Name("CN=DeviceBindingPoC Local CA, O=DeviceBindingPoC, C=EG")
        val now = System.currentTimeMillis()
        val builder: X509v3CertificateBuilder = JcaX509v3CertificateBuilder(
            name, randomSerial(), Date(now - 24L * 3600 * 1000), Date(now + 3650L * 24 * 3600 * 1000), name, keyPair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(true))
        builder.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
        val signer = JcaContentSignerBuilder(SIG_ALG).setProvider(BC).build(keyPair.private)
        val cert = JcaX509CertificateConverter().setProvider(BC).getCertificate(builder.build(signer))
        return Issued(keyPair, cert)
    }

    private fun persistCa(issued: Issued) {
        storageDir.mkdirs()
        // NOTE: protect ca.key.pem! (app-private + encrypt in production). Never export it.
        caKeyFile.writeText(pemPrivate(issued.keyPair))
        caCertFile.writeText(pem(issued.certificate))
    }

    private fun loadCa(): Issued? = null   // TODO(verify): implement PEM reload (private key + cert) across restarts.

    private fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("RSA", BC).apply { initialize(2048, rng) }.generateKeyPair()

    private fun randomSerial(): BigInteger = BigInteger(128, rng).abs().add(BigInteger.ONE)

    companion object {
        private const val BC = BouncyCastleProvider.PROVIDER_NAME
        private const val SIG_ALG = "SHA256withRSA"

        init { /* caller registers BouncyCastleProvider in app */ }

        fun registerProvider() {
            if (java.security.Security.getProvider(BC) == null)
                java.security.Security.insertProviderAt(BouncyCastleProvider(), 1)
        }

        fun pem(cert: X509Certificate): String = StringWriter().also { sw -> JcaPEMWriter(sw).use { it.writeObject(cert) } }.toString()
        fun pemPrivate(kp: KeyPair): String = StringWriter().also { sw -> JcaPEMWriter(sw).use { it.writeObject(kp.private) } }.toString()
    }
}

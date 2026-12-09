package com.shieldguard.app.worker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Encoding
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Date
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class AdbIdentity(
    val privateKey: PrivateKey,
    val certificate: X509Certificate,
)

/**
 * Generates, seals, and loads Cyphora's persistent 2048-bit RSA + self-signed X.509 certificate
 * used for local Android 11+ Wireless Debugging (TLS 1.3 + ADB auth).
 */
@Singleton
class AdbKeyStoreManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val lock = Any()

    @Volatile
    private var cachedIdentity: AdbIdentity? = null

    fun getOrCreateIdentity(): AdbIdentity {
        cachedIdentity?.let { return it }
        synchronized(lock) {
            cachedIdentity?.let { return it }

            val p12File = File(context.filesDir, PKCS12_FILENAME)
            val passFile = File(context.filesDir, WRAPPED_PASS_FILENAME)

            if (p12File.isFile && passFile.isFile) {
                val loaded = runCatching {
                    val password = unwrapP12Password(passFile.readBytes())
                    val ks = KeyStore.getInstance("PKCS12")
                    FileInputStream(p12File).use { fis -> ks.load(fis, password) }
                    val key = ks.getKey(KEY_ALIAS, password) as? PrivateKey
                    val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                    password.fill('\u0000')
                    if (key != null && cert != null && cert.notAfter.after(Date())) {
                        AdbIdentity(key, cert)
                    } else {
                        null
                    }
                }.getOrNull()
                if (loaded != null) {
                    cachedIdentity = loaded
                    return loaded
                }
            }

            val created = generateRsaIdentity()
            persistIdentity(created, p12File, passFile)
            cachedIdentity = created
            return created
        }
    }

    fun resetIdentity() {
        synchronized(lock) {
            cachedIdentity = null
            File(context.filesDir, PKCS12_FILENAME).delete()
            File(context.filesDir, WRAPPED_PASS_FILENAME).delete()
        }
    }

    private fun persistIdentity(
        identity: AdbIdentity,
        p12File: File,
        passFile: File,
    ) {
        val rawPassBytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        val password = Base64.encodeToString(rawPassBytes, Base64.NO_WRAP).toCharArray()
        rawPassBytes.fill(0)

        try {
            val wrapped = wrapP12Password(password)
            val ks = KeyStore.getInstance("PKCS12")
            ks.load(null, password)
            ks.setKeyEntry(
                KEY_ALIAS,
                identity.privateKey,
                password,
                arrayOf(identity.certificate),
            )
            val tmpP12 = File(context.filesDir, "$PKCS12_FILENAME.tmp")
            FileOutputStream(tmpP12).use { fos -> ks.store(fos, password) }
            if (!tmpP12.renameTo(p12File)) {
                tmpP12.copyTo(p12File, overwrite = true)
                tmpP12.delete()
            }
            val tmpPass = File(context.filesDir, "$WRAPPED_PASS_FILENAME.tmp")
            tmpPass.writeBytes(wrapped)
            if (!tmpPass.renameTo(passFile)) {
                tmpPass.copyTo(passFile, overwrite = true)
                tmpPass.delete()
            }
        } finally {
            password.fill('\u0000')
        }
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(WRAPPING_KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val spec = KeyGenParameterSpec.Builder(
            WRAPPING_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private fun wrapP12Password(password: CharArray): ByteArray {
        val secretKey = getOrCreateWrappingKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val plain = String(password).toByteArray(Charsets.UTF_8)
        val encrypted = cipher.doFinal(plain)
        plain.fill(0)
        return byteArrayOf(iv.size.toByte()) + iv + encrypted
    }

    private fun unwrapP12Password(blob: ByteArray): CharArray {
        require(blob.size > 16) { "Corrupt wrapped key blob" }
        val ivLen = blob[0].toInt() and 0xFF
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val ciphertext = blob.copyOfRange(1 + ivLen, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateWrappingKey(), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(ciphertext)
        val chars = String(plain, Charsets.UTF_8).toCharArray()
        plain.fill(0)
        return chars
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val WRAPPING_KEY_ALIAS = "cyphora_adb_wrap_v1"
        private const val PKCS12_FILENAME = "cyphora_adb_identity.p12"
        private const val WRAPPED_PASS_FILENAME = "cyphora_adb_pass.bin"
        private const val KEY_ALIAS = "cyphora_adb"
        private const val TEN_YEARS_MS = 10L * 365L * 24L * 60L * 60L * 1000L

        /**
         * Pure JCA + BouncyCastle ASN.1 generator producing an RFC 5280 self-signed X.509 v3
         * certificate and software 2048-bit RSA PrivateKey compatible with Android adbd & TLS 1.3.
         */
        fun generateRsaIdentity(nowMs: Long = System.currentTimeMillis()): AdbIdentity {
            val kpg = KeyPairGenerator.getInstance("RSA").apply {
                initialize(2048, SecureRandom())
            }
            val keyPair = kpg.generateKeyPair()

            val sigAlgId = AlgorithmIdentifier(
                PKCSObjectIdentifiers.sha256WithRSAEncryption,
                DERNull.INSTANCE,
            )
            val serial = BigInteger(63, SecureRandom()).abs().max(BigInteger.ONE)
            val dn = X500Name("CN=Cyphora Local ADB,O=Cyphora,C=US")

            val tbsGen = V3TBSCertificateGenerator().apply {
                setSerialNumber(ASN1Integer(serial))
                setSignature(sigAlgId)
                setIssuer(dn)
                setSubject(dn)
                setStartDate(Time(Date(nowMs - 86_400_000L)))
                setEndDate(Time(Date(nowMs + TEN_YEARS_MS)))
                setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(keyPair.public.encoded))
            }

            val tbsCert = tbsGen.generateTBSCertificate()
            val tbsBytes = tbsCert.getEncoded(ASN1Encoding.DER)
            val sigBytes = Signature.getInstance("SHA256withRSA").apply {
                initSign(keyPair.private)
                update(tbsBytes)
            }.sign()

            val certSeq = DERSequence(
                ASN1EncodableVector().apply {
                    add(tbsCert)
                    add(sigAlgId)
                    add(DERBitString(sigBytes))
                },
            )
            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(certSeq.getEncoded(ASN1Encoding.DER))) as X509Certificate

            return AdbIdentity(privateKey = keyPair.private, certificate = cert)
        }
    }
}

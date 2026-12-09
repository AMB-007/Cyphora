package com.shieldguard.app.worker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.security.interfaces.RSAPublicKey

class LocalAdbIdentityAndCleanerTest {

    @Test
    fun `generateRsaIdentity creates verifiable 2048-bit self-signed X509 certificate`() {
        val identity = AdbKeyStoreManager.generateRsaIdentity()
        val pubKey = identity.certificate.publicKey as RSAPublicKey

        assertTrue(pubKey.modulus.bitLength() >= 2048)
        identity.certificate.verify(pubKey)
        identity.certificate.checkValidity()
        assertTrue(identity.certificate.subjectX500Principal.name.contains("Cyphora Local ADB"))
    }

    @Test
    fun `pairing code validator accepts only 6-digit numeric strings`() {
        assertTrue(LocalAdbCacheCleaner.isValidPairingCode("042918"))
        assertTrue(LocalAdbCacheCleaner.isValidPairingCode(" 123456 "))
        assertFalse(LocalAdbCacheCleaner.isValidPairingCode("12345"))
        assertFalse(LocalAdbCacheCleaner.isValidPairingCode("1234567"))
        assertFalse(LocalAdbCacheCleaner.isValidPairingCode("12ab56"))
        assertFalse(LocalAdbCacheCleaner.isValidPairingCode(""))
    }

    @Test
    fun `local address guard allows only loopback and private local interfaces`() {
        assertTrue(LocalAdbCacheCleaner.isAllowedLocalAddress(InetAddress.getByName("127.0.0.1")))
        assertTrue(LocalAdbCacheCleaner.isAllowedLocalAddress(InetAddress.getByName("::1")))
        assertTrue(LocalAdbCacheCleaner.isAllowedLocalAddress(InetAddress.getByName("192.168.1.25")))
        assertTrue(LocalAdbCacheCleaner.isAllowedLocalAddress(InetAddress.getByName("10.0.0.4")))

        assertFalse(LocalAdbCacheCleaner.isAllowedLocalAddress(InetAddress.getByName("8.8.8.8")))
        assertFalse(LocalAdbCacheCleaner.isAllowedLocalAddress(InetAddress.getByName("1.1.1.1")))
    }
}

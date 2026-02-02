package de.anton.lanvoice.crypto

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement

class KeyExchange {
    private val keyPair: KeyPair

    init {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(256)
        keyPair = kpg.generateKeyPair()
    }

    fun getPublicKeyEncoded(): ByteArray {
        return keyPair.public.encoded
    }

    fun deriveSharedSecret(otherPublicKeyEncoded: ByteArray): ByteArray {
        val keyFactory = KeyFactory.getInstance("EC")
        val x509KeySpec = X509EncodedKeySpec(otherPublicKeyEncoded)
        val otherPublicKey: PublicKey = keyFactory.generatePublic(x509KeySpec)

        val keyAgreement = KeyAgreement.getInstance("ECDH")
        keyAgreement.init(keyPair.private)
        keyAgreement.doPhase(otherPublicKey, true)
        val secret = keyAgreement.generateSecret()

        // Hash to get 32 bytes for AES-256
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(secret)
    }
}

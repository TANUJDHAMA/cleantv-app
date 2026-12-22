package tv.cleantv.adb.wire

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher

/**
 * RSA-2048 ADB authentication key handling, including AOSP RSAPublicKey wire encoding
 * and PKCS#1 v1.5 SHA-1 DigestInfo signing expected by adbd.
 */
class AdbKeyPair(
    val privateKey: PrivateKey,
    val publicKey: PublicKey,
    val label: String = "cleantv-phone@local",
) {
    /**
     * Produces the null-terminated base64 ADB public key sent during AUTH_RSAPUBLICKEY.
     */
    fun encodedPublicKey(): ByteArray {
        val rsa = publicKey as RSAPublicKey
        val nWords = 64 // 2048 / 32
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n = rsa.modulus
        val n0inv = r32.subtract(n.modInverse(r32)).toLong()
        val rr = BigInteger.ONE.shiftLeft(2048 * 2).mod(n)

        val buf = ByteBuffer.allocate(4 + 4 + nWords * 4 + nWords * 4 + 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(nWords)
        buf.putInt(n0inv.toInt())
        writeBigIntWordsLE(buf, n, nWords)
        writeBigIntWordsLE(buf, rr, nWords)
        buf.putInt(rsa.publicExponent.toInt())

        val b64 = Base64.getEncoder().encodeToString(buf.array())
        return "$b64 $label\u0000".toByteArray(Charsets.UTF_8)
    }

    /**
     * Signs an ADB 20-byte SHA-1 token using raw RSA with SHA-1 DigestInfo prefix
     * (matching adbd's RSA_verify(NID_sha1, token, 20, sig, ...)).
     */
    fun signToken(token: ByteArray): ByteArray {
        require(token.size == 20) { "Expected 20-byte ADB auth token, got ${token.size}" }
        val payload = SHA1_DIGEST_INFO_PREFIX + token
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, privateKey)
        return cipher.doFinal(payload)
    }

    fun exportPrivateBytes(): ByteArray = privateKey.encoded
    fun exportPublicBytes(): ByteArray = publicKey.encoded

    private fun writeBigIntWordsLE(buf: ByteBuffer, value: BigInteger, words: Int) {
        val r32 = BigInteger.ONE.shiftLeft(32)
        var tmp = value
        repeat(words) {
            buf.putInt(tmp.mod(r32).toLong().toInt())
            tmp = tmp.shiftRight(32)
        }
    }

    companion object {
        // ASN.1 DigestInfo prefix for SHA-1
        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )

        fun generate(label: String = "cleantv-phone@local"): AdbKeyPair {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            val pair: KeyPair = kpg.generateKeyPair()
            return AdbKeyPair(pair.private, pair.public, label)
        }

        fun fromEncoded(privateBytes: ByteArray, publicBytes: ByteArray, label: String = "cleantv-phone@local"): AdbKeyPair {
            val kf = KeyFactory.getInstance("RSA")
            val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privateBytes))
            val pub = kf.generatePublic(X509EncodedKeySpec(publicBytes))
            return AdbKeyPair(priv, pub, label)
        }
    }
}

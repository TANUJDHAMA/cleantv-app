package tv.cleantv.adb.wire

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdbProtocolTest {
    @Test
    fun roundTripPacket() {
        val payload = "shell:getprop ro.product.model\u0000".toByteArray(Charsets.UTF_8)
        val encoded = AdbProtocol.encode(AdbProtocol.A_OPEN, 7, 0, payload)
        val decoded = AdbProtocol.readPacket(DataInputStream(ByteArrayInputStream(encoded)))
        assertEquals(AdbProtocol.A_OPEN, decoded.command)
        assertEquals(7, decoded.arg0)
        assertEquals(0, decoded.arg1)
        assertContentEquals(payload, decoded.payload)
    }

    @Test
    fun rsaKeyPairEncodesAndSigns() {
        val kp = AdbKeyPair.generate("test@cleantv")
        val pub = String(kp.encodedPublicKey(), Charsets.UTF_8)
        assertTrue(pub.contains("test@cleantv"))
        assertTrue(pub.endsWith("\u0000"))

        val token = ByteArray(20) { it.toByte() }
        val sig = kp.signToken(token)
        assertEquals(256, sig.size) // 2048-bit RSA signature
    }

    @Test
    fun checksumMatchesByteSum() {
        val data = byteArrayOf(1, 2, 3, 255.toByte())
        assertEquals(261, AdbProtocol.checksum(data))
    }
}

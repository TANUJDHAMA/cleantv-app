package tv.cleantv.adb.wire

import java.io.Closeable
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-Kotlin ADB-over-TCP client supporting:
 * - CNXN / AUTH (token signing + RSA public key approval flow)
 * - shell:<command> execution
 * - sync: SEND file push (APK & config push directly from Android phone)
 */
class AdbConnection(
    private val host: String,
    private val port: Int = 5555,
    private val keyPair: AdbKeyPair,
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 45_000,
    private val onAwaitingApproval: (() -> Unit)? = null,
) : Closeable {

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: OutputStream? = null
    private val localIdCounter = AtomicInteger(1)
    private var remoteBanner: String = ""
    private val ioLock = Any()

    val banner: String get() = remoteBanner
    val isConnected: Boolean get() = socket?.isConnected == true && socket?.isClosed == false

    fun connect() {
        val sock = Socket()
        sock.connect(InetSocketAddress(host, port), connectTimeoutMs)
        sock.soTimeout = readTimeoutMs
        sock.tcpNoDelay = true
        val inp = DataInputStream(sock.getInputStream())
        val out = sock.getOutputStream()
        socket = sock
        input = inp
        output = out

        val identity = "host::features=shell_v2,cmd\u0000".toByteArray(Charsets.UTF_8)
        AdbProtocol.writePacket(out, AdbProtocol.A_CNXN, AdbProtocol.A_VERSION, AdbProtocol.MAX_PAYLOAD, identity)

        var sentSignature = false
        var sentPubKey = false
        while (true) {
            val pkt = AdbProtocol.readPacket(inp)
            when (pkt.command) {
                AdbProtocol.A_CNXN -> {
                    remoteBanner = String(pkt.payload, Charsets.UTF_8).trimEnd('\u0000')
                    return
                }
                AdbProtocol.A_AUTH -> {
                    if (pkt.arg0 != AdbProtocol.AUTH_TOKEN) {
                        error("Unexpected AUTH arg0: ${pkt.arg0}")
                    }
                    if (!sentSignature) {
                        sentSignature = true
                        val sig = keyPair.signToken(pkt.payload)
                        AdbProtocol.writePacket(out, AdbProtocol.A_AUTH, AdbProtocol.AUTH_SIGNATURE, 0, sig)
                    } else if (!sentPubKey) {
                        sentPubKey = true
                        onAwaitingApproval?.invoke()
                        sock.soTimeout = 120_000 // give user time to tap Allow on TV
                        AdbProtocol.writePacket(
                            out,
                            AdbProtocol.A_AUTH,
                            AdbProtocol.AUTH_RSAPUBLICKEY,
                            0,
                            keyPair.encodedPublicKey(),
                        )
                    } else {
                        error("TV rejected ADB authentication.")
                    }
                }
                else -> error("Unexpected ADB handshake packet: ${pkt.commandName()}")
            }
        }
    }

    /**
     * Executes a shell command and returns stdout/stderr text.
     */
    fun shell(command: String): String = synchronized(ioLock) {
        val inp = requireNotNull(input) { "Not connected" }
        val out = requireNotNull(output) { "Not connected" }
        val localId = localIdCounter.getAndIncrement()
        val dest = "shell:$command\u0000".toByteArray(Charsets.UTF_8)
        AdbProtocol.writePacket(out, AdbProtocol.A_OPEN, localId, 0, dest)

        var remoteId = 0
        val result = StringBuilder()
        while (true) {
            val pkt = AdbProtocol.readPacket(inp)
            when (pkt.command) {
                AdbProtocol.A_OKAY -> {
                    if (pkt.arg1 == localId) remoteId = pkt.arg0
                }
                AdbProtocol.A_WRTE -> {
                    if (pkt.arg1 == localId) {
                        result.append(String(pkt.payload, Charsets.UTF_8))
                        AdbProtocol.writePacket(out, AdbProtocol.A_OKAY, localId, pkt.arg0)
                    }
                }
                AdbProtocol.A_CLSE -> {
                    if (pkt.arg1 == localId || pkt.arg0 == remoteId) {
                        AdbProtocol.writePacket(out, AdbProtocol.A_CLSE, localId, pkt.arg0)
                        break
                    }
                }
            }
        }
        return result.toString()
    }

    /**
     * Pushes a stream directly to [remotePath] on the TV via the ADB `sync:` protocol.
     */
    fun pushFile(
        stream: InputStream,
        totalBytes: Long,
        remotePath: String,
        mode: Int = 0b110_100_100, // 0644
        onProgress: ((sent: Long, total: Long) -> Unit)? = null,
    ) = synchronized(ioLock) {
        val inp = requireNotNull(input) { "Not connected" }
        val out = requireNotNull(output) { "Not connected" }
        val localId = localIdCounter.getAndIncrement()
        AdbProtocol.writePacket(out, AdbProtocol.A_OPEN, localId, 0, "sync:\u0000".toByteArray(Charsets.UTF_8))

        val openReply = AdbProtocol.readPacket(inp)
        require(openReply.command == AdbProtocol.A_OKAY && openReply.arg1 == localId) {
            "Failed to open sync channel: ${openReply.commandName()}"
        }
        val remoteId = openReply.arg0

        fun writeSync(bytes: ByteArray) {
            AdbProtocol.writePacket(out, AdbProtocol.A_WRTE, localId, remoteId, bytes)
            while (true) {
                val ack = AdbProtocol.readPacket(inp)
                if (ack.command == AdbProtocol.A_OKAY && ack.arg1 == localId) return
                if (ack.command == AdbProtocol.A_CLSE && ack.arg1 == localId) {
                    error("Sync channel closed unexpectedly during transfer")
                }
            }
        }

        // SEND <path>,<mode>
        val pathSpec = "$remotePath,$mode".toByteArray(Charsets.UTF_8)
        val sendHdr = ByteBuffer.allocate(8 + pathSpec.size).order(ByteOrder.LITTLE_ENDIAN)
        sendHdr.put("SEND".toByteArray(Charsets.US_ASCII))
        sendHdr.putInt(pathSpec.size)
        sendHdr.put(pathSpec)
        writeSync(sendHdr.array())

        // DATA chunks (max 64 KB each)
        val buffer = ByteArray(64 * 1024)
        var sent = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            val chunk = ByteBuffer.allocate(8 + read).order(ByteOrder.LITTLE_ENDIAN)
            chunk.put("DATA".toByteArray(Charsets.US_ASCII))
            chunk.putInt(read)
            chunk.put(buffer, 0, read)
            writeSync(chunk.array())
            sent += read
            onProgress?.invoke(sent, totalBytes)
        }

        // DONE <mtime>
        val done = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        done.put("DONE".toByteArray(Charsets.US_ASCII))
        done.putInt((System.currentTimeMillis() / 1000L).toInt())
        writeSync(done.array())

        // Read OKAY or FAIL response from adbd
        val statusBuf = ArrayList<Byte>()
        while (statusBuf.size < 8) {
            val pkt = AdbProtocol.readPacket(inp)
            if (pkt.command == AdbProtocol.A_WRTE && pkt.arg1 == localId) {
                for (b in pkt.payload) statusBuf.add(b)
                AdbProtocol.writePacket(out, AdbProtocol.A_OKAY, localId, pkt.arg0)
            } else if (pkt.command == AdbProtocol.A_CLSE) {
                break
            }
        }
        if (statusBuf.size >= 4) {
            val status = String(statusBuf.take(4).toByteArray(), Charsets.US_ASCII)
            if (status == "FAIL") {
                val msg = if (statusBuf.size > 8) {
                    String(statusBuf.drop(8).toByteArray(), Charsets.UTF_8)
                } else "Unknown sync error"
                error("ADB push failed for $remotePath: $msg")
            }
        }

        // QUIT
        val quit = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        quit.put("QUIT".toByteArray(Charsets.US_ASCII))
        quit.putInt(0)
        AdbProtocol.writePacket(out, AdbProtocol.A_WRTE, localId, remoteId, quit.array())
        AdbProtocol.writePacket(out, AdbProtocol.A_CLSE, localId, remoteId)
    }

    override fun close() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
    }
}

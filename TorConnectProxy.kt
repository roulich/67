package app.ghostbrowser

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal loopback HTTP CONNECT proxy -> Tor SOCKS5.
 * It only accepts HTTPS CONNECT requests. SOCKS5 receives the hostname,
 * not a locally resolved IP, so destination DNS resolution stays in Tor.
 * No external interface is bound.
 */
class TorConnectProxy {
    @Volatile private var socksPort: Int = -1
    @Volatile private var server: ServerSocket? = null
    @Volatile private var running = false
    private val workers: ExecutorService = Executors.newCachedThreadPool()

    val localPort: Int
        get() = server?.localPort ?: -1

    fun setTorSocksPort(port: Int) { socksPort = port }

    fun start(): Int {
        if (server != null) return localPort
        val s = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        server = s
        running = true
        workers.execute {
            while (running) {
                try {
                    val client = s.accept()
                    workers.execute { handle(client) }
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    if (!running) break
                }
            }
        }
        return s.localPort
    }

    private fun handle(client: Socket) {
        client.use { c ->
            c.soTimeout = 20_000
            try {
                val input = BufferedInputStream(c.getInputStream())
                val header = readHeader(input) ?: return
                val first = header.toString(StandardCharsets.ISO_8859_1)
                    .substringBefore("\r\n")
                val parts = first.split(" ")
                if (parts.size < 3 || !parts[0].equals("CONNECT", true)) {
                    reply(c, "HTTP/1.1 403 Forbidden\r\nConnection: close\r\nContent-Length: 0\r\n\r\n")
                    return
                }
                val authority = parts[1]
                val host: String
                val port: Int
                if (authority.startsWith("[")) {
                    val end = authority.indexOf(']')
                    if (end < 0) return
                    host = authority.substring(1, end)
                    port = authority.substring(end + 2).toIntOrNull() ?: 443
                } else {
                    val split = authority.lastIndexOf(':')
                    host = if (split > 0) authority.substring(0, split) else authority
                    port = if (split > 0) authority.substring(split + 1).toIntOrNull() ?: 443 else 443
                }
                if (host.isBlank() || port !in 1..65535 || port != 443) {
                    reply(c, "HTTP/1.1 403 Forbidden\r\nConnection: close\r\nContent-Length: 0\r\n\r\n")
                    return
                }
                val p = socksPort
                if (p !in 1..65535) {
                    reply(c, "HTTP/1.1 502 Tor unavailable\r\nConnection: close\r\nContent-Length: 0\r\n\r\n")
                    return
                }
                val remote = connectSocks(host, port, p)
                remote.use { r ->
                    reply(c, "HTTP/1.1 200 Connection Established\r\n\r\n")
                    c.soTimeout = 0
                    r.soTimeout = 0
                    relay(c, r, input)
                }
            } catch (_: Exception) {
                try { reply(c, "HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\nContent-Length: 0\r\n\r\n") } catch (_: Exception) {}
            }
        }
    }

    private fun readHeader(input: BufferedInputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var matched = 0
        while (out.size() < 32 * 1024) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            matched = when {
                matched == 0 && b == 13 -> 1
                matched == 1 && b == 10 -> 2
                matched == 2 && b == 13 -> 3
                matched == 3 && b == 10 -> 4
                b == 13 -> 1
                else -> 0
            }
            if (matched == 4) return out.toByteArray()
        }
        return null
    }

    private fun connectSocks(host: String, targetPort: Int, socks: Int): Socket {
        val socket = Socket()
        socket.connect(java.net.InetSocketAddress("127.0.0.1", socks), 10_000)
        socket.soTimeout = 15_000
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        output.write(byteArrayOf(5, 1, 0))
        output.flush()
        val greeting = ByteArray(2)
        readFully(input, greeting)
        if (greeting[0].toInt() != 5 || greeting[1].toInt() != 0) {
            socket.close(); throw java.io.IOException("SOCKS auth negotiation failed")
        }
        val hostBytes = host.toByteArray(StandardCharsets.UTF_8)
        if (hostBytes.size > 255) { socket.close(); throw java.io.IOException("Host too long") }
        val request = ByteArrayOutputStream()
        request.write(byteArrayOf(5, 1, 0, 3, hostBytes.size.toByte()))
        request.write(hostBytes)
        request.write(byteArrayOf((targetPort shr 8).toByte(), targetPort.toByte()))
        output.write(request.toByteArray())
        output.flush()
        val response = ByteArray(4)
        readFully(input, response)
        if (response[0].toInt() != 5 || response[1].toInt() != 0) {
            socket.close(); throw java.io.IOException("Tor SOCKS connect failed: ${response[1]}")
        }
        val addressLength = when (response[3].toInt() and 0xff) {
            1 -> 4
            4 -> 16
            3 -> {
                val n = input.read()
                if (n < 0) throw java.io.IOException("Bad SOCKS reply")
                n
            }
            else -> throw java.io.IOException("Bad SOCKS address type")
        }
        val discard = ByteArray(addressLength + 2)
        readFully(input, discard)
        socket.soTimeout = 0
        return socket
    }

    private fun readFully(input: java.io.InputStream, bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            val n = input.read(bytes, offset, bytes.size - offset)
            if (n < 0) throw java.io.IOException("Unexpected EOF")
            offset += n
        }
    }

    private fun reply(socket: Socket, text: String) {
        socket.getOutputStream().write(text.toByteArray(StandardCharsets.ISO_8859_1))
        socket.getOutputStream().flush()
    }

    private fun relay(client: Socket, remote: Socket, clientInput: BufferedInputStream) {
        val latch = CountDownLatch(2)
        fun pump(src: java.io.InputStream, dst: java.io.OutputStream, halfClose: Socket) {
            try {
                src.copyTo(dst)
                dst.flush()
            } catch (_: Exception) {
            } finally {
                try { halfClose.shutdownOutput() } catch (_: Exception) {}
                latch.countDown()
            }
        }
        workers.execute { pump(clientInput, remote.getOutputStream(), remote) }
        workers.execute { pump(remote.getInputStream(), client.getOutputStream(), client) }
        latch.await(10, TimeUnit.MINUTES)
    }

    fun stop() {
        running = false
        try { server?.close() } catch (_: Exception) {}
        server = null
        socksPort = -1
    }
}

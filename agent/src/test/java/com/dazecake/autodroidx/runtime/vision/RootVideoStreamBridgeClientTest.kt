package com.dazecake.autodroidx.runtime.vision

import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test

class RootVideoStreamBridgeClientTest {
    @Test
    fun `waitPixel sends full frame strategy by default`() {
        val requestLine = AtomicReference<String>()
        val server = ServerSocket(0)
        val serverThread = thread(start = true) {
            server.use { socketServer ->
                socketServer.accept().use { socket ->
                    requestLine.set(socket.getInputStream().bufferedReader().readLine())
                    socket.getOutputStream().bufferedWriter().use { writer ->
                        writer.write(
                            "OK 1 0 -1 -1 -1 -1 -1 1080 2400 64 rgba_8888 ${RootVideoBridgeDefaults.FRAME_SOURCE_TYPE}_full_frame 10 1 -1 -1 -1"
                        )
                        writer.newLine()
                        writer.flush()
                    }
                }
            }
        }

        RootVideoStreamBridgeClient(port = server.localPort).waitPixel(
            target = RgbColor(1, 2, 3),
            tolerance = 4,
            x = 5,
            y = 6,
            timeoutMs = 7L,
            pollMs = 8L,
        )

        serverThread.join(2_000L)
        assertEquals("WAIT_PIXEL 1 2 3 4 5 6 7 8 full_frame", requestLine.get())
    }

    @Test
    fun `waitPixel sends explicit roi strategy`() {
        val requestLine = AtomicReference<String>()
        val server = ServerSocket(0)
        val serverThread = thread(start = true) {
            server.use { socketServer ->
                socketServer.accept().use { socket ->
                    requestLine.set(socket.getInputStream().bufferedReader().readLine())
                    socket.getOutputStream().bufferedWriter().use { writer ->
                        writer.write(
                            "OK 1 0 -1 -1 -1 -1 -1 33 33 64 rgba_8888 ${RootVideoBridgeDefaults.FRAME_SOURCE_TYPE}_roi 10 1 -1 -1 -1"
                        )
                        writer.newLine()
                        writer.flush()
                    }
                }
            }
        }

        RootVideoStreamBridgeClient(port = server.localPort).waitPixel(
            target = RgbColor(1, 2, 3),
            tolerance = 4,
            x = 5,
            y = 6,
            timeoutMs = 7L,
            pollMs = 8L,
            strategy = "roi",
        )

        serverThread.join(2_000L)
        assertEquals("WAIT_PIXEL 1 2 3 4 5 6 7 8 roi", requestLine.get())
    }
}

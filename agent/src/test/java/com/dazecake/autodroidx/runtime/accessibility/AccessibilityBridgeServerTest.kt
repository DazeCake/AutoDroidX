package com.dazecake.autodroidx.runtime.accessibility

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.StringReader
import java.io.StringWriter
import java.net.SocketException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityBridgeServerTest {
    @Test
    fun `start twice does not bind twice`() {
        val bindCount = AtomicInteger(0)
        val closeCount = AtomicInteger(0)
        val server = AccessibilityBridgeServer(
            port = 0,
            serverSocketFactory = AccessibilityServerSocketFactory { _, _ ->
                bindCount.incrementAndGet()
                FakeBridgeServerSocket(onClose = closeCount::incrementAndGet)
            },
            requestHandler = { "{}" },
        )

        server.start()
        server.start()
        waitFor(bindCount, expected = 1)

        server.stop()
        waitFor(closeCount, expected = 1)

        assertEquals(1, bindCount.get())
        assertEquals(1, closeCount.get())
    }

    @Test
    fun `restart closes previous socket before rebinding`() {
        val bindCount = AtomicInteger(0)
        val closeCount = AtomicInteger(0)
        val server = AccessibilityBridgeServer(
            port = 0,
            serverSocketFactory = AccessibilityServerSocketFactory { _, _ ->
                bindCount.incrementAndGet()
                FakeBridgeServerSocket(onClose = closeCount::incrementAndGet)
            },
            requestHandler = { "{}" },
        )

        server.start()
        waitFor(bindCount, expected = 1)

        server.restart()
        waitFor(bindCount, expected = 2)
        waitFor(closeCount, expected = 1)

        server.stop()
        waitFor(closeCount, expected = 2)

        assertEquals(2, bindCount.get())
        assertEquals(2, closeCount.get())
    }

    @Test
    fun `accepted request is forwarded to handler and response is written`() {
        val accepted = CountDownLatch(1)
        val client = FakeBridgeClientSocket(request = """{"command":"ping"}""")
        val socket = FakeBridgeServerSocket(acceptedClient = client)
        val server = AccessibilityBridgeServer(
            port = 0,
            serverSocketFactory = AccessibilityServerSocketFactory { _, _ ->
                socket
            },
            requestHandler = { request ->
                accepted.countDown()
                """{"echo":$request}"""
            },
        )

        server.start()

        assertTrue(accepted.await(2, TimeUnit.SECONDS))
        waitForResponse(client)
        server.stop()

        val response = client.written.trim()
        assertEquals("""{"echo":{"command":"ping"}}""", response)
    }

    private fun waitFor(counter: AtomicInteger, expected: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (System.nanoTime() < deadline) {
            if (counter.get() >= expected) {
                return
            }
            Thread.sleep(10)
        }
        assertEquals(expected, counter.get())
    }

    private fun waitForResponse(client: FakeBridgeClientSocket) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (System.nanoTime() < deadline) {
            if (client.written.isNotBlank()) {
                return
            }
            Thread.sleep(10)
        }
        assertTrue("expected response to be written", client.written.isNotBlank())
    }

}

private class FakeBridgeServerSocket(
    val acceptedClient: FakeBridgeClientSocket? = null,
    private val onClose: () -> Unit = {},
) : BridgeServerSocket {
    @Volatile
    private var closed = false
    @Volatile
    private var delivered = false

    override fun accept(): BridgeClientSocket {
        while (!closed) {
            acceptedClient?.takeUnless { delivered }?.let { client ->
                delivered = true
                return client
            }
            Thread.sleep(10)
        }
        throw SocketException("closed")
    }

    override fun close() {
        if (closed) {
            return
        }
        closed = true
        onClose()
    }
}

private class FakeBridgeClientSocket(
    request: String,
) : BridgeClientSocket {
    private val requestReader = BufferedReader(StringReader(request))
    private val responseWriter = StringWriter()
    private val bufferedWriter = BufferedWriter(responseWriter)
    val written: String
        get() {
            bufferedWriter.flush()
            return responseWriter.toString()
        }

    override fun reader(): BufferedReader = requestReader

    override fun writer(): BufferedWriter = bufferedWriter

    override fun close() = Unit
}

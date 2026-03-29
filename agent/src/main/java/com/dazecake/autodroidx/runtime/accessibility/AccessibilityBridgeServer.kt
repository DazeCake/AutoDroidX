package com.dazecake.autodroidx.runtime.accessibility

import com.dazecake.autodroidx.utils.Log
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

internal class AccessibilityBridgeServer(
    private val port: Int = AccessibilityRuntimeDefaults.BRIDGE_PORT,
    private val backlog: Int = 8,
    private val serverSocketFactory: AccessibilityServerSocketFactory = DefaultAccessibilityServerSocketFactory(),
    private val requestHandler: (String) -> String,
) {
    private val workerThread = AtomicReference<Thread?>()
    private val serverSocketRef = AtomicReference<BridgeServerSocket?>()
    private val activeRunId = AtomicLong(0)

    @Synchronized
    fun start() {
        if (workerThread.get()?.isAlive == true) {
            return
        }

        val runId = activeRunId.incrementAndGet()
        val worker = thread(
            start = true,
            isDaemon = true,
            name = "adx-accessibility-bridge",
        ) {
            runLoop(runId)
        }
        workerThread.set(worker)
    }

    fun restart() {
        stop()
        start()
    }

    @Synchronized
    fun stop() {
        activeRunId.incrementAndGet()
        serverSocketRef.getAndSet(null)?.close()
        workerThread.getAndSet(null)?.interrupt()
    }

    private fun runLoop(runId: Long) {
        var boundServerSocket: BridgeServerSocket? = null
        runCatching {
            serverSocketFactory.create(port = port, backlog = backlog).use { serverSocket ->
                boundServerSocket = serverSocket
                serverSocketRef.set(serverSocket)
                while (isActive(runId)) {
                    val client = runCatching { serverSocket.accept() }.getOrElse { error ->
                        if (isActive(runId) && error !is SocketException) {
                            warn("Accessibility bridge accept failed: ${error.message}")
                        }
                        return@use
                    }

                    client.use { socket ->
                        val requestFrame = socket.reader().readLine()?.trim().orEmpty()
                        val responseFrame = requestHandler(requestFrame)
                        val writer = socket.writer()
                        writer.write(responseFrame)
                        writer.newLine()
                        writer.flush()
                    }
                }
            }
        }.onFailure { error ->
            if (isActive(runId)) {
                warn("Accessibility bridge loop stopped: ${error.message}")
            }
        }

        boundServerSocket?.let { serverSocketRef.compareAndSet(it, null) }
        workerThread.compareAndSet(Thread.currentThread(), null)
    }

    private fun warn(message: String) {
        runCatching { Log.w(message) }
    }

    private fun isActive(runId: Long): Boolean = activeRunId.get() == runId
}

internal fun interface AccessibilityServerSocketFactory {
    fun create(port: Int, backlog: Int): BridgeServerSocket
}

internal interface BridgeServerSocket : Closeable {
    fun accept(): BridgeClientSocket
}

internal interface BridgeClientSocket : Closeable {
    fun reader(): java.io.BufferedReader
    fun writer(): java.io.BufferedWriter
}

internal class DefaultAccessibilityServerSocketFactory : AccessibilityServerSocketFactory {
    override fun create(port: Int, backlog: Int): BridgeServerSocket {
        val serverSocket = ServerSocket(port, backlog, InetAddress.getByName("127.0.0.1"))
        return JdkBridgeServerSocket(serverSocket)
    }
}

private class JdkBridgeServerSocket(
    private val delegate: ServerSocket,
) : BridgeServerSocket {
    override fun accept(): BridgeClientSocket = JdkBridgeClientSocket(delegate.accept())

    override fun close() {
        delegate.close()
    }
}

private class JdkBridgeClientSocket(
    private val delegate: java.net.Socket,
) : BridgeClientSocket {
    override fun reader(): java.io.BufferedReader = delegate.getInputStream().bufferedReader()

    override fun writer(): java.io.BufferedWriter = delegate.getOutputStream().bufferedWriter()

    override fun close() {
        delegate.close()
    }
}

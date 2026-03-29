package com.dazecake.autodroidx.runtime

import com.dazecake.autodroidx.api.operation.DefaultOperationApi
import com.dazecake.autodroidx.api.system.DefaultSystemApi
import com.dazecake.autodroidx.api.vision.DefaultVisionApi
import com.dazecake.autodroidx.plugin.PlaceholderPluginManager
import com.dazecake.autodroidx.runner.AgentRunner
import com.dazecake.autodroidx.runner.benchmark.BenchmarkColorReactionRunner
import com.dazecake.autodroidx.runtime.accessibility.BridgeAccessibilityRuntime
import com.dazecake.autodroidx.runtime.root.DefaultRootRuntime
import com.dazecake.autodroidx.runtime.shell.ShellAppRuntime
import com.dazecake.autodroidx.runtime.shell.ShellCommandExecutor
import com.dazecake.autodroidx.runtime.shell.ShellFocusedComponentRuntime
import com.dazecake.autodroidx.runtime.shell.ShellInputRuntime
import com.dazecake.autodroidx.runtime.shell.ShellUiRuntime
import com.dazecake.autodroidx.runtime.vision.RuntimeFrameSource
import com.dazecake.autodroidx.runtime.vision.RootFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.RootAtomicVisionRuntime
import com.dazecake.autodroidx.runtime.vision.RootVideoStreamFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.ShellFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.FallbackAtomicVisionRuntime
import com.dazecake.autodroidx.runtime.vision.SurfaceControlBitmapSnapshotFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.SurfaceControlFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.SurfaceControlMirrorAtomicVisionRuntime
import com.dazecake.autodroidx.runtime.vision.SurfaceControlNativeSnapshotFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.VisionFrameCoordinator
import com.dazecake.autodroidx.runtime.vision.snapshot.SnapshotFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.SnapshotBridgeStreamFrameSourceRuntime
import com.dazecake.autodroidx.runtime.vision.stream.StreamFrameSourcePipeline
import com.dazecake.autodroidx.runtime.vision.stream.StreamSessionRuntime
import com.dazecake.autodroidx.script.PlaceholderScriptManager
import com.dazecake.autodroidx.session.AgentSessionManager
import com.dazecake.autodroidx.utils.Log
import java.net.InetAddress
import java.net.ServerSocket

class AgentSocketServer(
    private val port: Int,
    private val metadata: RuntimeMetadata,
) {
    fun serve() {
        val shell = ShellCommandExecutor()
        val focusedComponentRuntime = ShellFocusedComponentRuntime(shell)
        val accessibilityRuntime = BridgeAccessibilityRuntime(shell)
        val rootRuntime = DefaultRootRuntime(shell)
        rootRuntime.prewarm()
        val shellUiRuntime = ShellUiRuntime(shell)
        val rootAtomicVisionRuntime = RootAtomicVisionRuntime(
            shell = shell,
            rootRuntime = rootRuntime,
        )
        val surfaceMirrorAtomicVisionRuntime = SurfaceControlMirrorAtomicVisionRuntime(
            shell = shell,
            rootRuntime = rootRuntime,
        )
        val atomicVisionRuntime = FallbackAtomicVisionRuntime(
            preferred = surfaceMirrorAtomicVisionRuntime,
            fallback = rootAtomicVisionRuntime,
        )
        val snapshotPipeline = SnapshotFrameSourcePipeline(
            sources = listOf(
                RuntimeFrameSource(
                    runtime = SurfaceControlNativeSnapshotFrameSourceRuntime(
                        shell = shell,
                        rootRuntime = rootRuntime,
                    ),
                    priority = 250,
                ),
                RuntimeFrameSource(
                    runtime = RootFrameSourceRuntime(rootRuntime),
                    priority = 200,
                ),
                RuntimeFrameSource(
                    runtime = SurfaceControlBitmapSnapshotFrameSourceRuntime(
                        shell = shell,
                        rootRuntime = rootRuntime,
                    ),
                    priority = 175,
                ),
                RuntimeFrameSource(
                    runtime = ShellFrameSourceRuntime(shellUiRuntime),
                    priority = 100,
                ),
            )
        )
        val streamPipeline = StreamFrameSourcePipeline(
            sources = listOf(
                RuntimeFrameSource(
                    runtime = RootVideoStreamFrameSourceRuntime(
                        shell = shell,
                        rootRuntime = rootRuntime,
                    ),
                    priority = 400,
                ),
                RuntimeFrameSource(
                    runtime = SurfaceControlFrameSourceRuntime(
                        shell = shell,
                        rootRuntime = rootRuntime,
                    ),
                    priority = 300,
                ),
                RuntimeFrameSource(
                    runtime = SnapshotBridgeStreamFrameSourceRuntime(snapshotPipeline),
                    priority = 50,
                ),
            )
        )
        val frameCoordinator = VisionFrameCoordinator(
            snapshotPipeline = snapshotPipeline,
            streamPipeline = streamPipeline,
            streamSessionRuntime = StreamSessionRuntime(streamPipeline),
            atomicVisionRuntime = atomicVisionRuntime,
        )
        val sessionManager = AgentSessionManager(
            runner = AgentRunner(
                metadata = metadata,
                port = port,
                systemApi = DefaultSystemApi(
                    accessibilityRuntime = accessibilityRuntime,
                    rootRuntime = rootRuntime,
                    focusedComponentRuntime = focusedComponentRuntime,
                    frameCoordinator = frameCoordinator,
                    metadata = metadata,
                ),
                operationApi = DefaultOperationApi(
                    accessibilityRuntime = accessibilityRuntime,
                    rootRuntime = rootRuntime,
                    shellInputRuntime = ShellInputRuntime(shell),
                    shellAppRuntime = ShellAppRuntime(shell),
                ),
                visionApi = DefaultVisionApi(
                    frameCoordinator = frameCoordinator,
                    accessibilityRuntime = accessibilityRuntime,
                    shellUiRuntime = shellUiRuntime,
                ),
                benchmarkColorReactionRunner = BenchmarkColorReactionRunner(
                    applicationId = metadata.applicationId,
                    systemApi = DefaultSystemApi(
                        accessibilityRuntime = accessibilityRuntime,
                        rootRuntime = rootRuntime,
                        focusedComponentRuntime = focusedComponentRuntime,
                        frameCoordinator = frameCoordinator,
                        metadata = metadata,
                    ),
                    operationApi = DefaultOperationApi(
                        accessibilityRuntime = accessibilityRuntime,
                        rootRuntime = rootRuntime,
                        shellInputRuntime = ShellInputRuntime(shell),
                        shellAppRuntime = ShellAppRuntime(shell),
                    ),
                    visionApi = DefaultVisionApi(
                        frameCoordinator = frameCoordinator,
                        accessibilityRuntime = accessibilityRuntime,
                        shellUiRuntime = shellUiRuntime,
                    ),
                    frameCoordinator = frameCoordinator,
                    defaultAtomicVisionRuntime = atomicVisionRuntime,
                    rootAtomicVisionRuntime = rootAtomicVisionRuntime,
                    surfaceMirrorAtomicVisionRuntime = surfaceMirrorAtomicVisionRuntime,
                ),
            ),
            scriptManager = PlaceholderScriptManager,
            pluginManager = PlaceholderPluginManager,
        )
        ServerSocket(port, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            Log.stage(BootstrapStage.READY, "agent socket server listening", mapOf(
                "port" to port.toString(),
            ))

            var running = true
            while (running) {
                val socket = server.accept()
                socket.use { client ->
                    val requestFrame = client.getInputStream().bufferedReader().readLine()?.trim().orEmpty()
                    val writer = client.getOutputStream().bufferedWriter()
                    val request = AgentJsonProtocol.parseRequest(requestFrame)
                    val command = request?.command

                    val response = runCatching {
                        val result = sessionManager.handle(
                            command = command,
                            payload = request?.payload ?: kotlinx.serialization.json.JsonObject(emptyMap()),
                        )
                        running = running && result.keepRunning
                        result.response
                    }.getOrElse { error ->
                        Log.w("Agent request failed for command=$command: ${error.message}")
                        AgentJsonProtocol.error(command, error.message ?: error::class.java.simpleName)
                    }

                    writer.write(response)
                    writer.newLine()
                    writer.flush()
                }
            }
        }
    }
}

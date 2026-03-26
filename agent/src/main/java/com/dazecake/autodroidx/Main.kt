package com.dazecake.autodroidx

import com.dazecake.autodroidx.runtime.AgentExitCode
import com.dazecake.autodroidx.runtime.AgentCommand
import com.dazecake.autodroidx.runtime.AgentSocketServer
import com.dazecake.autodroidx.runtime.CommandResultFrame
import com.dazecake.autodroidx.runtime.BootstrapException
import com.dazecake.autodroidx.runtime.BootstrapStage
import com.dazecake.autodroidx.runtime.Bootstrapper
import com.dazecake.autodroidx.utils.Log
import com.dazecake.autodroidx.utils.Options
import kotlin.system.exitProcess

object Main {
    /**
     * Main entry point for the agent.
     */
    @JvmStatic
    fun main(args: Array<String>) {
        var exitCode = AgentExitCode.OK
        try {
            init(args)
        } catch (e: IllegalArgumentException) {
            Log.stage(BootstrapStage.FAILURE, "invalid startup arguments", mapOf(
                "error" to (e.message ?: e::class.java.simpleName),
            ))
            Log.e("Invalid startup arguments", e)
            exitCode = AgentExitCode.INVALID_ARGUMENT
        } catch (e: BootstrapException) {
            Log.stage(BootstrapStage.FAILURE, "agent bootstrap failed", mapOf(
                "exitCode" to e.exitCode.name,
                "error" to (e.message ?: e::class.java.simpleName),
            ))
            Log.e("Agent bootstrap failed", e)
            exitCode = e.exitCode
        } catch (e: Throwable) {
            Log.stage(BootstrapStage.FAILURE, "unexpected bootstrap failure", mapOf(
                "error" to (e.message ?: e::class.java.simpleName),
            ))
            Log.e("Agent bootstrap failed", e)
            exitCode = AgentExitCode.BOOTSTRAP_FAILED
        } finally {
            Log.stage(BootstrapStage.SHUTDOWN, "agent process exiting", mapOf(
                "exitCode" to exitCode.name,
                "status" to exitCode.code.toString(),
            ))
            exitProcess(exitCode.code)
        }
    }

    private fun init(args: Array<String>) {
        Thread.setDefaultUncaughtExceptionHandler { t: Thread, e: Throwable? ->
            e?.let {
                Log.e(
                    "Exception on thread $t",
                    it
                )
            }
            exitProcess(AgentExitCode.UNCAUGHT_EXCEPTION.code)
        }

        Log.disableSystemStreams()
        Log.stage(BootstrapStage.STARTUP, "agent process created", mapOf(
            "args" to args.joinToString(" "),
        ))

        val options = Options().parse(args)
        Log.setLevel(options.logLevel)

        val result = Bootstrapper().run(options)
        when (result.command) {
            AgentCommand.SERVE -> {
                AgentSocketServer(
                    port = result.port ?: error("Serve port is missing"),
                    metadata = result.metadata,
                ).serve()
            }

            else -> {
                result.nativeSummary?.let { Log.i("Native bootstrap summary: $it") }
                Log.rawOut(
                    CommandResultFrame(
                        command = result.command,
                        exitCode = result.exitCode,
                        metadata = result.metadata,
                        nativeSummary = result.nativeSummary,
                    ).encode()
                )
            }
        }
    }
}

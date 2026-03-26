package com.dazecake.autodroidx.runtime

import com.dazecake.autodroidx.loader.JNI
import com.dazecake.autodroidx.utils.Log
import com.dazecake.autodroidx.utils.Options

class Bootstrapper(
    private val jni: JNI = JNI(),
) {
    fun run(options: Options): BootstrapResult {
        Log.stage(BootstrapStage.CONFIGURATION, "resolved agent options", mapOf(
            "command" to options.command.name,
            "logLevel" to options.logLevel.name,
            "printMetadata" to options.printMetadata.toString(),
            "port" to options.port.toString(),
        ))

        val metadata = RuntimeMetadata.collect()
        Log.stage(BootstrapStage.METADATA, "runtime metadata collected", metadata.toLogFields())

        if (options.printMetadata) {
            Log.i("Runtime metadata: ${metadata.toLogFields()}")
        }

        val nativeSummary = when (options.command) {
            AgentCommand.BOOTSTRAP -> {
                val summary = initializeNative()
                Log.stage(BootstrapStage.READY, "agent runtime is ready", mapOf(
                    "nativeSummary" to summary,
                ))
                summary
            }

            AgentCommand.DEVICE_INFO,
            AgentCommand.HEALTH,
            AgentCommand.CURRENT_ACTIVITY -> {
                Log.stage(BootstrapStage.READY, "agent command completed", mapOf(
                    "command" to options.command.name,
                ))
                null
            }

            AgentCommand.SERVE -> {
                Log.stage(BootstrapStage.READY, "agent serve mode initialized", mapOf(
                    "command" to options.command.name,
                    "port" to options.port.toString(),
                ))
                null
            }
        }

        return BootstrapResult(
            command = options.command,
            exitCode = AgentExitCode.OK,
            metadata = metadata,
            nativeSummary = nativeSummary,
            port = if (options.command == AgentCommand.SERVE) options.port else null,
        )
    }

    private fun initializeNative(): String {
        Log.stage(BootstrapStage.NATIVE_INIT, "initializing native script loader")

        if (!jni.isLoaded()) {
            throw BootstrapException(
                AgentExitCode.NATIVE_LOAD_FAILED,
                "Native library was not loaded",
            )
        }

        val nativeSummary = try {
            jni.bootstrap()
        } catch (e: Throwable) {
            throw BootstrapException(
                AgentExitCode.NATIVE_BOOTSTRAP_FAILED,
                "Native bootstrap invocation failed",
                e,
            )
        }
        if (nativeSummary.isBlank()) {
            throw BootstrapException(
                AgentExitCode.NATIVE_BOOTSTRAP_FAILED,
                "Native bootstrap returned empty summary",
            )
        }
        return nativeSummary
    }
}

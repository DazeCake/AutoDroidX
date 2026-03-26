package com.dazecake.autodroidx.runtime

import com.dazecake.autodroidx.loader.JNI
import com.dazecake.autodroidx.utils.Log
import com.dazecake.autodroidx.utils.Options

class Bootstrapper(
    private val jni: JNI = JNI(),
) {
    fun run(options: Options): BootstrapResult {
        Log.stage(BootstrapStage.CONFIGURATION, "resolved agent options", mapOf(
            "logLevel" to options.logLevel.name,
            "printMetadata" to options.printMetadata.toString(),
        ))

        val metadata = RuntimeMetadata.collect()
        Log.stage(BootstrapStage.METADATA, "runtime metadata collected", metadata.toLogFields())

        if (options.printMetadata) {
            Log.i("Runtime metadata: ${metadata.toLogFields()}")
        }

        val nativeSummary = initializeNative()
        Log.stage(BootstrapStage.READY, "agent runtime is ready", mapOf(
            "nativeSummary" to nativeSummary,
        ))

        return BootstrapResult(
            exitCode = AgentExitCode.OK,
            metadata = metadata,
            nativeSummary = nativeSummary,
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

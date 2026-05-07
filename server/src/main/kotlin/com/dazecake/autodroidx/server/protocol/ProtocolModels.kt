package com.dazecake.autodroidx.server.protocol

data class ProtocolVersion(
    val major: Int,
    val minor: Int,
) {
    override fun toString(): String = "$major.$minor"

    companion object {
        val CURRENT = ProtocolVersion(0, 2)
    }
}

data class RuntimeMetadataDto(
    val applicationId: String,
    val versionName: String,
    val versionCode: Int,
    val buildType: String,
    val sdkInt: Int,
    val release: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val capabilities: List<String>,
)

data class HealthResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val pid: Int,
    val port: Int,
    val startedAtEpochMs: Long,
    val uptimeMs: Long,
    val applicationId: String,
    val versionName: String,
    val versionCode: Int,
    val sdkInt: Int,
    val primaryAbi: String,
    val capabilities: List<String>,
    val runtimeProviders: List<RuntimeProviderState>,
)

data class RuntimeProviderState(
    val name: String,
    val enabled: Boolean,
    val detail: String?,
)

data class CurrentActivityResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val packageName: String?,
    val activityName: String?,
    val componentName: String?,
    val source: String,
    val rawLine: String?,
)

data class DumpUiResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val xml: String,
    val length: Int,
)

data class InputActionResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val command: String,
    val accepted: Boolean,
    val details: Map<String, String>,
)

data class ScreenshotResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val provider: String,
    val frameSourceType: String?,
    val format: String,
    val bytes: Int,
    val remotePath: String,
    val localPath: String,
)

data class PixelSampleResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val x: Int,
    val y: Int,
    val red: Int,
    val green: Int,
    val blue: Int,
    val hex: String,
    val provider: String,
    val frameSourceType: String?,
    val localPath: String,
)

data class ColorSearchResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val targetHex: String,
    val tolerance: Int,
    val matched: Boolean,
    val x: Int?,
    val y: Int?,
    val red: Int?,
    val green: Int?,
    val blue: Int?,
    val hex: String?,
    val provider: String,
    val frameSourceType: String?,
    val localPath: String,
)

data class WaitPixelResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val targetHex: String,
    val tolerance: Int,
    val matched: Boolean,
    val x: Int?,
    val y: Int?,
    val red: Int?,
    val green: Int?,
    val blue: Int?,
    val hex: String?,
    val provider: String,
    val frameSourceType: String?,
    val sequence: Long,
    val frameAcquireWaitMs: Long,
    val frameAnalysisMs: Long,
    val matchedFrameElapsedMs: Long,
    val matchedFrameListenerElapsedMs: Long,
    val matchedFrameSampledElapsedMs: Long,
    val resultReturnedElapsedMs: Long,
    val roiPreWaitMs: Long,
    val roiSessionBuildMs: Long,
    val roiSessionReused: Boolean,
    val roiLastFrameIntervalMs: Long,
    val roiAverageFrameIntervalMs: Long,
    val localPath: String,
)

data class RegionSampleResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val x: Int,
    val y: Int,
    val x2: Int,
    val y2: Int,
    val width: Int,
    val height: Int,
    val sampleCount: Int,
    val red: Int,
    val green: Int,
    val blue: Int,
    val hex: String,
    val provider: String,
    val frameSourceType: String?,
    val localPath: String,
)

data class StreamSessionResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val running: Boolean,
    val intervalMs: Int,
    val capturedFrames: Long,
    val bufferedFrames: Int,
    val lastCaptureEpochMs: Long?,
    val lastFrameIntervalMs: Long?,
    val averageFrameIntervalMs: Long?,
    val averageCaptureDurationMs: Long?,
    val maxCaptureDurationMs: Long?,
    val latestProvider: String?,
    val latestFrameSourceType: String?,
    val lastError: String?,
)

data class StreamFrameMetadataResponse(
    val sequence: Long,
    val capturedAtEpochMs: Long,
    val provider: String,
    val frameSourceType: String,
    val format: String,
    val bytes: Int,
    val hasBitmap: Boolean,
    val remotePath: String?,
)

data class StreamRecentFramesResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val running: Boolean,
    val requestedLimit: Int,
    val availableFrames: Int,
    val frames: List<StreamFrameMetadataResponse>,
)

data class ForegroundAppResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val packageName: String?,
    val activityName: String?,
    val componentName: String?,
    val source: String,
)

data class AppControlResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val command: String,
    val accepted: Boolean,
    val packageName: String,
    val activityName: String?,
)

data class WaitForAppResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val waitType: String,
    val matched: Boolean,
    val expectedPackageName: String?,
    val expectedActivityName: String?,
    val timeoutMs: Long,
    val elapsedMs: Long,
    val observedPackageName: String?,
    val observedActivityName: String?,
    val observedComponentName: String?,
)

data class WaitForUiTextResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val text: String,
    val matched: Boolean,
    val timeoutMs: Long,
    val elapsedMs: Long,
    val xmlLength: Int,
    val matchCount: Int,
)

data class UiNodeActionResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val command: String,
    val selectorType: String,
    val selectorValue: String,
    val matched: Boolean,
    val index: Int,
    val x: Int?,
    val y: Int?,
    val bounds: String?,
    val text: String?,
    val resourceId: String?,
)

data class ScriptRecordResponse(
    val id: String,
    val entryPath: String,
    val engine: String,
    val autoStart: Boolean,
    val state: String,
    val detail: String?,
    val updatedAtEpochMs: Long,
)

data class ScriptListResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val scripts: List<ScriptRecordResponse>,
)

data class ScriptStatusResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val script: ScriptRecordResponse,
)

data class PluginRecordResponse(
    val id: String,
    val type: String,
    val capabilityMetadata: List<String>,
    val enabled: Boolean,
    val detail: String?,
    val updatedAtEpochMs: Long,
)

data class PluginListResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val plugins: List<PluginRecordResponse>,
)

data class SmokeStepResult(
    val name: String,
    val success: Boolean,
    val detail: String,
)

data class SmokeTestResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val success: Boolean,
    val scenario: String,
    val steps: List<SmokeStepResult>,
)

data class StageEventDto(
    val stage: String,
    val message: String,
    val fields: Map<String, String>,
)

data class ProbeAgentResponse(
    val protocolVersion: ProtocolVersion,
    val serial: String,
    val exitCode: Int,
    val metadata: RuntimeMetadataDto?,
    val stages: List<StageEventDto>,
    val rawOutput: List<String>,
)

package com.dazecake.autodroidx.runner

import com.dazecake.autodroidx.api.operation.OperationApi
import com.dazecake.autodroidx.api.system.SystemApi
import com.dazecake.autodroidx.api.vision.VisionApi
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRunnerTest {
    @Test
    fun `runner routes current activity to system api`() {
        val runner = AgentRunner(
            metadata = fakeMetadata(),
            port = 12345,
            systemApi = object : SystemApi {
                override fun health(port: Int): JsonObject = JsonObject(emptyMap())
                override fun currentActivity(): JsonObject = buildJsonObject {
                    put("packageName", "com.example")
                    put("activityName", "MainActivity")
                    put("componentName", "com.example/MainActivity")
                    put("source", "test")
                    put("rawLine", "mock")
                }

                override fun foregroundApp(): JsonObject = JsonObject(emptyMap())
            },
            operationApi = passthroughOperationApi(),
            visionApi = emptyVisionApi(),
        )

        val response = runner.run("current_activity", JsonObject(emptyMap()))

        assertTrue(response.contains("\"command\":\"current_activity\""))
        assertTrue(response.contains("\"packageName\":\"com.example\""))
    }

    @Test
    fun `runner keeps device info compatibility frame`() {
        val runner = AgentRunner(
            metadata = fakeMetadata(),
            port = 12345,
            systemApi = object : SystemApi {
                override fun health(port: Int): JsonObject = JsonObject(emptyMap())
                override fun currentActivity(): JsonObject = JsonObject(emptyMap())
                override fun foregroundApp(): JsonObject = JsonObject(emptyMap())
            },
            operationApi = passthroughOperationApi(),
            visionApi = emptyVisionApi(),
        )

        val response = runner.run("device_info", JsonObject(emptyMap()))

        assertTrue(response.contains("\"command\":\"device_info\""))
        assertTrue(response.contains("\"metadata\""))
        assertTrue(response.contains("\"exitCode\":\"OK\""))
    }

    @Test
    fun `runner routes stream status to vision api`() {
        val runner = AgentRunner(
            metadata = fakeMetadata(),
            port = 12345,
            systemApi = object : SystemApi {
                override fun health(port: Int): JsonObject = JsonObject(emptyMap())
                override fun currentActivity(): JsonObject = JsonObject(emptyMap())
                override fun foregroundApp(): JsonObject = JsonObject(emptyMap())
            },
            operationApi = passthroughOperationApi(),
            visionApi = object : VisionApi {
                override fun dumpUi(): JsonObject = JsonObject(emptyMap())
                override fun screenshot(): JsonObject = JsonObject(emptyMap())
                override fun samplePixel(payload: JsonObject): JsonObject = payload
                override fun sampleRegion(payload: JsonObject): JsonObject = payload
                override fun findColor(payload: JsonObject): JsonObject = payload
                override fun streamStart(payload: JsonObject): JsonObject = payload
                override fun streamStatus(): JsonObject = buildJsonObject {
                    put("running", true)
                    put("capturedFrames", 3)
                }
                override fun streamStop(): JsonObject = JsonObject(emptyMap())
                override fun streamRecent(payload: JsonObject): JsonObject = payload
            },
        )

        val response = runner.run("stream_status", JsonObject(emptyMap()))

        assertTrue(response.contains("\"command\":\"stream_status\""))
        assertTrue(response.contains("\"running\":true"))
        assertTrue(response.contains("\"capturedFrames\":3"))
    }

    private fun fakeMetadata(): RuntimeMetadata = RuntimeMetadata(
        applicationId = "com.test",
        versionName = "1.0",
        versionCode = 1,
        buildType = "debug",
        sdkInt = 34,
        release = "14",
        manufacturer = "test",
        brand = "test",
        model = "test",
        primaryAbi = "arm64-v8a",
        supportedAbis = listOf("arm64-v8a"),
        capabilities = listOf("test"),
    )

    private fun passthroughOperationApi(): OperationApi = object : OperationApi {
        override fun inputTap(payload: JsonObject): JsonObject = payload
        override fun inputSwipe(payload: JsonObject): JsonObject = payload
        override fun inputText(payload: JsonObject): JsonObject = payload
        override fun inputKeyevent(payload: JsonObject): JsonObject = payload
        override fun tapUiText(payload: JsonObject): JsonObject = payload
        override fun tapUiResourceId(payload: JsonObject): JsonObject = payload
        override fun launchApp(payload: JsonObject): JsonObject = payload
        override fun stopApp(payload: JsonObject): JsonObject = payload
    }

    private fun emptyVisionApi(): VisionApi = object : VisionApi {
        override fun dumpUi(): JsonObject = JsonObject(emptyMap())
        override fun screenshot(): JsonObject = JsonObject(emptyMap())
        override fun samplePixel(payload: JsonObject): JsonObject = payload
        override fun sampleRegion(payload: JsonObject): JsonObject = payload
        override fun findColor(payload: JsonObject): JsonObject = payload
        override fun streamStart(payload: JsonObject): JsonObject = payload
        override fun streamStatus(): JsonObject = JsonObject(emptyMap())
        override fun streamStop(): JsonObject = JsonObject(emptyMap())
        override fun streamRecent(payload: JsonObject): JsonObject = payload
    }
}

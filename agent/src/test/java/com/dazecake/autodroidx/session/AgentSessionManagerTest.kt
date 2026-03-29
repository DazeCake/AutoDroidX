package com.dazecake.autodroidx.session

import com.dazecake.autodroidx.api.operation.OperationApi
import com.dazecake.autodroidx.api.system.SystemApi
import com.dazecake.autodroidx.api.vision.VisionApi
import com.dazecake.autodroidx.runner.AgentRunner
import com.dazecake.autodroidx.runtime.RuntimeMetadata
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSessionManagerTest {
    @Test
    fun `ping command stays in session layer`() {
        val manager = AgentSessionManager(fakeRunner())

        val result = manager.handle("ping", JsonObject(emptyMap()))

        assertTrue(result.keepRunning)
        assertTrue(result.response.contains("\"command\":\"ping\""))
        assertTrue(result.response.contains("\"pong\""))
    }

    @Test
    fun `shutdown command stops session loop`() {
        val manager = AgentSessionManager(fakeRunner())

        val result = manager.handle("shutdown", JsonObject(emptyMap()))

        assertFalse(result.keepRunning)
        assertTrue(result.response.contains("\"command\":\"shutdown\""))
    }

    private fun fakeRunner(): AgentRunner = AgentRunner(
        metadata = RuntimeMetadata(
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
        ),
        port = 27183,
        systemApi = object : SystemApi {
            override fun health(port: Int): JsonObject = buildJsonObject { put("port", port) }
            override fun currentActivity(): JsonObject = JsonObject(emptyMap())
            override fun foregroundApp(): JsonObject = JsonObject(emptyMap())
        },
        operationApi = object : OperationApi {
            override fun inputTap(payload: JsonObject): JsonObject = payload
            override fun inputSwipe(payload: JsonObject): JsonObject = payload
            override fun inputText(payload: JsonObject): JsonObject = payload
            override fun inputKeyevent(payload: JsonObject): JsonObject = payload
            override fun tapUiText(payload: JsonObject): JsonObject = payload
            override fun tapUiResourceId(payload: JsonObject): JsonObject = payload
            override fun launchApp(payload: JsonObject): JsonObject = payload
            override fun stopApp(payload: JsonObject): JsonObject = payload
        },
        visionApi = object : VisionApi {
            override fun dumpUi(): JsonObject = JsonObject(emptyMap())
            override fun screenshot(): JsonObject = JsonObject(emptyMap())
            override fun samplePixel(payload: JsonObject): JsonObject = payload
            override fun sampleRegion(payload: JsonObject): JsonObject = payload
            override fun findColor(payload: JsonObject): JsonObject = payload
            override fun streamStart(payload: JsonObject): JsonObject = payload
            override fun streamStatus(): JsonObject = JsonObject(emptyMap())
            override fun streamStop(): JsonObject = JsonObject(emptyMap())
            override fun streamRecent(payload: JsonObject): JsonObject = payload
        },
    )
}

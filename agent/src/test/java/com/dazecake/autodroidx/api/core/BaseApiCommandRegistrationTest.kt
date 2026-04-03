package com.dazecake.autodroidx.api.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BaseApiCommandRegistrationTest {
    @Test
    fun `command helper exports camelCase names as snake_case commands`() {
        val registry = DefaultApiRegistry()

        registry.registerApi(TestApi())

        assertEquals(
            listOf(
                "demo_api.input_tap",
                "demo_api.wait_pixel",
            ),
            registry.exportCommands().map(ApiCommandMetadata::command),
        )
    }
}

private class TestApi : BaseApi(
    metadata = ApiMetadata(
        id = "demo_api",
        version = "1.0.0",
        command = "demo_api",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "inputTap")
        command(registry, "waitPixel")
    }
}

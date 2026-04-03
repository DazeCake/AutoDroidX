package com.dazecake.autodroidx.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JvmPluginLoaderTest {
    @Test
    fun `loader only recognizes classes implementing JvmPlugin`() {
        val loader = JvmPluginLoader(
            logger = NoopTestLogger,
            locators = listOf(
                LoaderStaticPluginLocator(
                    listOf(
                        PluginLoadCandidate(LoaderTestPlugin::class.java.name, checkNotNull(javaClass.classLoader)),
                        PluginLoadCandidate(NotAPlugin::class.java.name, checkNotNull(javaClass.classLoader)),
                    )
                )
            )
        )

        val loaded = loader.loadAll()

        assertEquals(1, loaded.size)
        assertEquals("loader.test.plugin", loaded.single().plugin.description.id)
    }

    @Test
    fun `loader accepts descriptor override when ids match`() {
        val loader = JvmPluginLoader(
            logger = NoopTestLogger,
            locators = listOf(
                LoaderStaticPluginLocator(
                    listOf(
                        PluginLoadCandidate(
                            className = LoaderTestPlugin::class.java.name,
                            classLoader = checkNotNull(javaClass.classLoader),
                            descriptionOverride = PluginDescription(
                                id = "loader.test.plugin",
                                version = "2.0.0",
                                name = "Overridden Name",
                            ),
                        )
                    )
                )
            )
        )

        val plugin = loader.loadAll().single().plugin

        assertEquals("2.0.0", plugin.description.version)
        assertEquals("Overridden Name", plugin.description.name)
    }

    @Test
    fun `loader rejects non singleton classes`() {
        val loader = JvmPluginLoader(
            logger = NoopTestLogger,
            locators = listOf(
                LoaderStaticPluginLocator(
                    listOf(PluginLoadCandidate(NonSingletonPlugin::class.java.name, checkNotNull(javaClass.classLoader)))
                )
            )
        )

        val loaded = loader.loadAll()

        assertTrue(loaded.isEmpty())
    }
}

private class LoaderStaticPluginLocator(
    private val candidates: List<PluginLoadCandidate>,
) : JvmPluginLocator {
    override fun locate(): List<PluginLoadCandidate> = candidates
}

private data object NoopTestLogger : ADXLogger {
    override fun verbose(message: String) = Unit
    override fun debug(message: String) = Unit
    override fun info(message: String) = Unit
    override fun warn(message: String) = Unit
    override fun error(message: String) = Unit
    override fun error(message: String, error: Throwable) = Unit
}

private object LoaderTestPlugin : AbstractJvmPlugin(
    pluginType = PluginType.API_EXTENSION,
    description = PluginDescription(id = "loader.test.plugin", version = "1.0.0"),
), KotlinPlugin

private object NotAPlugin

private class NonSingletonPlugin : AbstractJvmPlugin(
    pluginType = PluginType.API_EXTENSION,
    description = PluginDescription(id = "non.singleton.plugin", version = "1.0.0"),
)

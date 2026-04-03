package com.dazecake.autodroidx.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultPluginManagerTest {
    private val testClassLoader: ClassLoader
        get() = checkNotNull(javaClass.classLoader)

    @Test
    fun `start service initializes loads and enables plugins in dependency order`() {
        LifecycleProbe.events.clear()
        val manager = DefaultPluginManager(
            pluginLoader = JvmPluginLoader(
                locators = listOf(
                    StaticPluginLocator(
                        listOf(
                            PluginLoadCandidate(TestDependencyPlugin::class.java.name, testClassLoader),
                            PluginLoadCandidate(TestFeaturePlugin::class.java.name, testClassLoader),
                        )
                    )
                )
            ),
            clock = { 100L },
        )

        manager.startService()

        val snapshot = manager.rawSnapshot().associateBy { it.definition.id }
        assertEquals(
            listOf(
                "dep:init",
                "feature:init",
                "dep:load",
                "feature:load",
                "dep:enable",
                "feature:enable",
            ),
            LifecycleProbe.events,
        )
        assertEquals(PluginLifecycleState.ENABLED, snapshot.getValue("dep.plugin").state)
        assertTrue(snapshot.getValue("feature.plugin").enabled)
    }

    @Test
    fun `session shutdown disables plugins in reverse dependency order`() {
        LifecycleProbe.events.clear()
        val manager = DefaultPluginManager(
            pluginLoader = JvmPluginLoader(
                locators = listOf(
                    StaticPluginLocator(
                        listOf(
                            PluginLoadCandidate(TestDependencyPlugin::class.java.name, testClassLoader),
                            PluginLoadCandidate(TestFeaturePlugin::class.java.name, testClassLoader),
                        )
                    )
                )
            ),
            clock = { 200L },
        )
        manager.startService()

        manager.onSessionShutdown()

        val snapshot = manager.rawSnapshot().associateBy { it.definition.id }
        assertEquals(listOf("feature:disable", "dep:disable"), LifecycleProbe.events.takeLast(2))
        assertFalse(snapshot.getValue("dep.plugin").enabled)
        assertEquals(PluginLifecycleState.DISABLED, snapshot.getValue("feature.plugin").state)
    }

    @Test
    fun `runtime state reports service and lifecycle aggregates`() {
        val manager = DefaultPluginManager(
            pluginLoader = JvmPluginLoader(
                locators = listOf(
                    StaticPluginLocator(
                        listOf(PluginLoadCandidate(TestDependencyPlugin::class.java.name, testClassLoader))
                    )
                )
            ),
            clock = { 300L },
        )

        manager.startService()

        val runtimeState = manager.runtimeStates().single()
        val detail = checkNotNull(runtimeState.detail)
        assertEquals("plugin_manager", runtimeState.name)
        assertTrue(runtimeState.enabled)
        assertTrue(detail.contains("serviceState=running"))
        assertTrue(detail.contains("enabled=1"))
    }

    @Test
    fun `manual registration is rejected after service start because hot load is unsupported`() {
        val manager = DefaultPluginManager(
            pluginLoader = JvmPluginLoader(locators = emptyList()),
            clock = { 400L },
        )
        manager.startService()

        val error = runCatching {
            manager.register(PluginDefinition(id = "late.plugin", type = PluginType.API_EXTENSION))
        }.exceptionOrNull()

        checkNotNull(error)
        assertTrue(checkNotNull(error.message).contains("hot load/hot unload"))
    }
}

private object LifecycleProbe {
    val events = mutableListOf<String>()
}

private class StaticPluginLocator(
    private val candidates: List<PluginLoadCandidate>,
) : JvmPluginLocator {
    override fun locate(): List<PluginLoadCandidate> = candidates
}

private object TestDependencyPlugin : AbstractJvmPlugin(
    pluginType = PluginType.API_EXTENSION,
    description = PluginDescription(
        id = "dep.plugin",
        version = "1.0.0",
        name = "Dependency Plugin",
    ),
), KotlinPlugin {
    override fun onPluginInit() {
        LifecycleProbe.events += "dep:init"
    }

    override fun onPluginLoad() {
        LifecycleProbe.events += "dep:load"
    }

    override fun onPluginEnable() {
        LifecycleProbe.events += "dep:enable"
    }

    override fun onPluginDisable() {
        LifecycleProbe.events += "dep:disable"
    }
}

private object TestFeaturePlugin : AbstractJvmPlugin(
    pluginType = PluginType.RUNTIME_PROVIDER_EXTENSION,
    description = PluginDescription(
        id = "feature.plugin",
        version = "1.1.0",
        dependencies = listOf(PluginDependency(id = "dep.plugin", versionRange = ">=1.0.0")),
        name = "Feature Plugin",
    ),
), KotlinPlugin {
    override fun onPluginInit() {
        LifecycleProbe.events += "feature:init"
    }

    override fun onPluginLoad() {
        LifecycleProbe.events += "feature:load"
    }

    override fun onPluginEnable() {
        LifecycleProbe.events += "feature:enable"
    }

    override fun onPluginDisable() {
        LifecycleProbe.events += "feature:disable"
    }
}

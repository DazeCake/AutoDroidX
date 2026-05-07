package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.api.core.ApiCommandMetadata
import com.dazecake.autodroidx.api.core.ApiMetadata
import com.dazecake.autodroidx.api.core.ApiRegistry

enum class ScriptExportVisibility {
    INTERNAL,
    PUBLIC,
    EXPERIMENTAL,
}

data class ScriptExportDefinition(
    val apiId: String,
    val command: String,
    val methodName: String,
    val exportNamespace: String,
    val exportName: String,
    val description: String? = null,
    val visibility: ScriptExportVisibility = ScriptExportVisibility.PUBLIC,
)

data class ScriptFacadeNamespaceSnapshot(
    val namespace: String,
    val commands: List<ScriptExportDefinition>,
)

data class ScriptFacadeSnapshot(
    val version: Long,
    val commands: List<ScriptExportDefinition>,
    val namespaces: List<ScriptFacadeNamespaceSnapshot>,
) {
    fun commandNames(): List<String> = commands.map(ScriptExportDefinition::command)

    fun namespace(name: String): ScriptFacadeNamespaceSnapshot? =
        namespaces.firstOrNull { it.namespace == name }
}

interface ScriptExportPolicy {
    fun exportDefinitions(registry: ApiRegistry): List<ScriptExportDefinition>
}

class DefaultScriptExportPolicy : ScriptExportPolicy {
    override fun exportDefinitions(registry: ApiRegistry): List<ScriptExportDefinition> {
        check(registry.isFrozen()) {
            "Script facade snapshot requires a frozen ApiRegistry."
        }
        val metadataById = registry.snapshotMetadata().associateBy(ApiMetadata::id)
        return registry.exportCommands()
            .mapNotNull { command -> command.toExportDefinition(metadataById[command.apiId]) }
            .sortedWith(compareBy(ScriptExportDefinition::exportNamespace, ScriptExportDefinition::exportName))
    }

    private fun ApiCommandMetadata.toExportDefinition(apiMetadata: ApiMetadata?): ScriptExportDefinition? {
        val namespace = apiMetadata?.command?.takeIf { it in supportedNamespaces } ?: return null
        return ScriptExportDefinition(
            apiId = apiId,
            command = command,
            methodName = methodName,
            exportNamespace = "adx.$namespace",
            exportName = command.substringAfter('.'),
            description = description,
            visibility = ScriptExportVisibility.PUBLIC,
        )
    }

    private companion object {
        val supportedNamespaces = setOf("operation", "vision", "system")
    }
}

class ScriptFacadeSnapshotFactory(
    private val exportPolicy: ScriptExportPolicy = DefaultScriptExportPolicy(),
) {
    fun create(
        registry: ApiRegistry,
        version: Long,
    ): ScriptFacadeSnapshot {
        val commands = exportPolicy.exportDefinitions(registry)
        val namespaces = commands
            .groupBy(ScriptExportDefinition::exportNamespace)
            .map { (namespace, exports) ->
                ScriptFacadeNamespaceSnapshot(
                    namespace = namespace,
                    commands = exports.sortedBy(ScriptExportDefinition::exportName),
                )
            }.sortedBy(ScriptFacadeNamespaceSnapshot::namespace)
        return ScriptFacadeSnapshot(
            version = version,
            commands = commands,
            namespaces = namespaces,
        )
    }
}

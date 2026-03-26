package com.dazecake.autodroidx.server.command

object CommandResultFormatter {
    fun format(result: CommandResult): String = when (result) {
        is ListDevicesResult -> buildString {
            appendLine("devices:")
            result.devices.forEach { device ->
                append("  - serial=")
                append(device.serial)
                append(" state=")
                append(device.state)
                if (device.details.isNotEmpty()) {
                    append(" details=")
                    append(device.details)
                }
                appendLine()
            }
        }

        is ProbeAgentResult -> buildString {
            val response = result.response
            appendLine("probe:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  exitCode=${response.exitCode}")
            response.metadata?.let { metadata ->
                appendLine("  metadata:")
                appendLine("    applicationId=${metadata.applicationId}")
                appendLine("    version=${metadata.versionName} (${metadata.versionCode})")
                appendLine("    buildType=${metadata.buildType}")
                appendLine("    android=${metadata.release} sdk=${metadata.sdkInt}")
                appendLine("    device=${metadata.manufacturer} ${metadata.brand} ${metadata.model}")
                appendLine("    abi=${metadata.primaryAbi}")
                appendLine("    capabilities=${metadata.capabilities.joinToString(",")}")
            }
            appendLine("  stages:")
            response.stages.forEach { stage ->
                appendLine("    - ${stage.stage}: ${stage.message} ${stage.fields}")
            }
        }

        is DeviceInfoResult -> buildString {
            val response = result.response
            val metadata = response.metadata
            appendLine("device_info:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  exitCode=${response.exitCode}")
            appendLine("  applicationId=${metadata.applicationId}")
            appendLine("  version=${metadata.versionName} (${metadata.versionCode})")
            appendLine("  buildType=${metadata.buildType}")
            appendLine("  android=${metadata.release} sdk=${metadata.sdkInt}")
            appendLine("  device=${metadata.manufacturer} ${metadata.brand} ${metadata.model}")
            appendLine("  abi=${metadata.primaryAbi}")
            appendLine("  capabilities=${metadata.capabilities.joinToString(",")}")
        }

        is HealthResult -> buildString {
            val response = result.response
            appendLine("health:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  pid=${response.pid}")
            appendLine("  port=${response.port}")
            appendLine("  startedAtEpochMs=${response.startedAtEpochMs}")
            appendLine("  uptimeMs=${response.uptimeMs}")
            appendLine("  applicationId=${response.applicationId}")
            appendLine("  version=${response.versionName} (${response.versionCode})")
            appendLine("  sdkInt=${response.sdkInt}")
            appendLine("  abi=${response.primaryAbi}")
            appendLine("  capabilities=${response.capabilities.joinToString(",")}")
        }

        is CurrentActivityResult -> buildString {
            val response = result.response
            appendLine("current_activity:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  packageName=${response.packageName.orEmpty()}")
            appendLine("  activityName=${response.activityName.orEmpty()}")
            appendLine("  componentName=${response.componentName.orEmpty()}")
            appendLine("  source=${response.source}")
            appendLine("  rawLine=${response.rawLine.orEmpty()}")
        }

        is DumpUiResult -> buildString {
            val response = result.response
            appendLine("dump_ui:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  length=${response.length}")
            appendLine("  xml:")
            response.xml.lines().forEach { appendLine("    $it") }
        }

        is ScreenshotResult -> buildString {
            val response = result.response
            appendLine("screenshot:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  format=${response.format}")
            appendLine("  bytes=${response.bytes}")
            appendLine("  remotePath=${response.remotePath}")
            appendLine("  localPath=${response.localPath}")
        }

        is InputActionResult -> buildString {
            val response = result.response
            appendLine("${response.command}:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  accepted=${response.accepted}")
            response.details.forEach { (key, value) ->
                appendLine("  $key=$value")
            }
        }
    }
}

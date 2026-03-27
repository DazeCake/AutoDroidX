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

        is AppControlResult -> buildString {
            val response = result.response
            appendLine("${response.command}:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  accepted=${response.accepted}")
            appendLine("  packageName=${response.packageName}")
            appendLine("  activityName=${response.activityName.orEmpty()}")
        }

        is ForegroundAppResult -> buildString {
            val response = result.response
            appendLine("foreground_app:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  packageName=${response.packageName.orEmpty()}")
            appendLine("  activityName=${response.activityName.orEmpty()}")
            appendLine("  componentName=${response.componentName.orEmpty()}")
            appendLine("  source=${response.source}")
        }

        is WaitForAppResult -> buildString {
            val response = result.response
            appendLine("wait_for_app:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  waitType=${response.waitType}")
            appendLine("  matched=${response.matched}")
            appendLine("  expectedPackageName=${response.expectedPackageName.orEmpty()}")
            appendLine("  expectedActivityName=${response.expectedActivityName.orEmpty()}")
            appendLine("  timeoutMs=${response.timeoutMs}")
            appendLine("  elapsedMs=${response.elapsedMs}")
            appendLine("  observedPackageName=${response.observedPackageName.orEmpty()}")
            appendLine("  observedActivityName=${response.observedActivityName.orEmpty()}")
            appendLine("  observedComponentName=${response.observedComponentName.orEmpty()}")
        }

        is WaitForUiTextResult -> buildString {
            val response = result.response
            appendLine("wait_for_ui_text:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  text=${response.text}")
            appendLine("  matched=${response.matched}")
            appendLine("  timeoutMs=${response.timeoutMs}")
            appendLine("  elapsedMs=${response.elapsedMs}")
            appendLine("  xmlLength=${response.xmlLength}")
            appendLine("  matchCount=${response.matchCount}")
        }

        is UiNodeActionResult -> buildString {
            val response = result.response
            appendLine("${response.command}:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  selectorType=${response.selectorType}")
            appendLine("  selectorValue=${response.selectorValue}")
            appendLine("  matched=${response.matched}")
            appendLine("  index=${response.index}")
            appendLine("  x=${response.x ?: ""}")
            appendLine("  y=${response.y ?: ""}")
            appendLine("  bounds=${response.bounds.orEmpty()}")
            appendLine("  text=${response.text.orEmpty()}")
            appendLine("  resourceId=${response.resourceId.orEmpty()}")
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

        is SmokeTestResult -> buildString {
            val response = result.response
            appendLine("smoke_test:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  scenario=${response.scenario}")
            appendLine("  success=${response.success}")
            appendLine("  steps:")
            response.steps.forEach { step ->
                appendLine("    - ${step.name}: success=${step.success} detail=${step.detail}")
            }
        }
    }
}

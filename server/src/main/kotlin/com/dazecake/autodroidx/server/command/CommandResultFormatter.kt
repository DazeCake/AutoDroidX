package com.dazecake.autodroidx.server.command

import com.dazecake.autodroidx.server.protocol.BenchmarkColorReactionRoundResponse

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
            appendLine("  runtimeProviders:")
            response.runtimeProviders.forEach { provider ->
                appendLine("    - name=${provider.name} enabled=${provider.enabled} detail=${provider.detail.orEmpty()}")
            }
        }

        is AccessibilityDiagnoseResult -> buildString {
            val response = result.response
            appendLine("accessibility_diagnose:")
            appendLine("  serial=${response.serial}")
            appendLine("  serviceId=${response.serviceId}")
            appendLine("  installed=${response.installed}")
            appendLine("  configuredEnabled=${response.configuredEnabled}")
            appendLine("  dumpsysEnabled=${response.dumpsysEnabled}")
            appendLine("  binding=${response.binding}")
            appendLine("  bound=${response.bound}")
            appendLine("  settingsAccessibilityEnabled=${response.settingsAccessibilityEnabled}")
            appendLine("  enabledServicesRaw=${response.enabledServicesRaw}")
            appendLine("  runtimeProviders:")
            response.runtimeProviders.forEach { provider ->
                appendLine("    - name=${provider.name} enabled=${provider.enabled} detail=${provider.detail.orEmpty()}")
            }
        }

        is AccessibilityAuthorizeResult -> buildString {
            val response = result.response
            appendLine("accessibility_authorize:")
            appendLine("  serial=${response.serial}")
            appendLine("  requestedMode=${response.requestedMode}")
            appendLine("  effectiveMode=${response.effectiveMode}")
            appendLine("  rootAvailable=${response.rootAvailable}")
            appendLine("  configureSucceeded=${response.configureSucceeded}")
            appendLine("  recoveryAttempted=${response.recoveryAttempted}")
            appendLine("  recoverySucceeded=${response.recoverySucceeded}")
            appendLine("  diagnose:")
            appendLine("    installed=${response.diagnose.installed}")
            appendLine("    configuredEnabled=${response.diagnose.configuredEnabled}")
            appendLine("    dumpsysEnabled=${response.diagnose.dumpsysEnabled}")
            appendLine("    binding=${response.diagnose.binding}")
            appendLine("    bound=${response.diagnose.bound}")
            appendLine("    settingsAccessibilityEnabled=${response.diagnose.settingsAccessibilityEnabled}")
            appendLine("    enabledServicesRaw=${response.diagnose.enabledServicesRaw}")
            appendLine("    runtimeProviders:")
            response.diagnose.runtimeProviders.forEach { provider ->
                appendLine("      - name=${provider.name} enabled=${provider.enabled} detail=${provider.detail.orEmpty()}")
            }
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
            appendLine("  provider=${response.provider}")
            appendLine("  frameSourceType=${response.frameSourceType.orEmpty()}")
            appendLine("  format=${response.format}")
            appendLine("  bytes=${response.bytes}")
            appendLine("  remotePath=${response.remotePath}")
            appendLine("  localPath=${response.localPath}")
        }

        is PixelSampleResult -> buildString {
            val response = result.response
            appendLine("sample_pixel:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  x=${response.x}")
            appendLine("  y=${response.y}")
            appendLine("  red=${response.red}")
            appendLine("  green=${response.green}")
            appendLine("  blue=${response.blue}")
            appendLine("  hex=${response.hex}")
            appendLine("  provider=${response.provider}")
            appendLine("  frameSourceType=${response.frameSourceType.orEmpty()}")
            appendLine("  localPath=${response.localPath}")
        }

        is RegionSampleResult -> buildString {
            val response = result.response
            appendLine("sample_region:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  x=${response.x}")
            appendLine("  y=${response.y}")
            appendLine("  x2=${response.x2}")
            appendLine("  y2=${response.y2}")
            appendLine("  width=${response.width}")
            appendLine("  height=${response.height}")
            appendLine("  sampleCount=${response.sampleCount}")
            appendLine("  red=${response.red}")
            appendLine("  green=${response.green}")
            appendLine("  blue=${response.blue}")
            appendLine("  hex=${response.hex}")
            appendLine("  provider=${response.provider}")
            appendLine("  frameSourceType=${response.frameSourceType.orEmpty()}")
            appendLine("  localPath=${response.localPath}")
        }

        is StreamSessionResult -> buildString {
            val response = result.response
            appendLine("stream_session:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  running=${response.running}")
            appendLine("  intervalMs=${response.intervalMs}")
            appendLine("  capturedFrames=${response.capturedFrames}")
            appendLine("  bufferedFrames=${response.bufferedFrames}")
            appendLine("  lastCaptureEpochMs=${response.lastCaptureEpochMs ?: ""}")
            appendLine("  latestProvider=${response.latestProvider.orEmpty()}")
            appendLine("  latestFrameSourceType=${response.latestFrameSourceType.orEmpty()}")
            appendLine("  lastError=${response.lastError.orEmpty()}")
        }

        is StreamRecentFramesResult -> buildString {
            val response = result.response
            appendLine("stream_recent:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  running=${response.running}")
            appendLine("  requestedLimit=${response.requestedLimit}")
            appendLine("  availableFrames=${response.availableFrames}")
            appendLine("  frames:")
            response.frames.forEach { frame ->
                appendLine("    - sequence=${frame.sequence} capturedAtEpochMs=${frame.capturedAtEpochMs} provider=${frame.provider} frameSourceType=${frame.frameSourceType} format=${frame.format} bytes=${frame.bytes} hasBitmap=${frame.hasBitmap} remotePath=${frame.remotePath.orEmpty()}")
            }
        }

        is ScriptListResult -> buildString {
            val response = result.response
            appendLine("script_list:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  scripts:")
            response.scripts.forEach { script ->
                appendLine("    - id=${script.id} state=${script.state} engine=${script.engine} autoStart=${script.autoStart} entryPath=${script.entryPath} detail=${script.detail.orEmpty()} updatedAtEpochMs=${script.updatedAtEpochMs}")
            }
        }

        is ScriptStatusResult -> buildString {
            val response = result.response
            val script = response.script
            appendLine("script_status:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  id=${script.id}")
            appendLine("  state=${script.state}")
            appendLine("  engine=${script.engine}")
            appendLine("  autoStart=${script.autoStart}")
            appendLine("  entryPath=${script.entryPath}")
            appendLine("  detail=${script.detail.orEmpty()}")
            appendLine("  updatedAtEpochMs=${script.updatedAtEpochMs}")
        }

        is ScriptUploadResult -> buildString {
            val response = result.response
            appendLine("script_upload:")
            appendLine("  serial=${response.serial}")
            appendLine("  localPath=${response.localPath}")
            appendLine("  remoteDir=${response.remoteDir}")
            appendLine("  remotePath=${response.remotePath}")
            appendLine("  remoteEntryPath=${response.remoteEntryPath}")
            appendLine("  pushedType=${response.pushedType}")
            appendLine("  entryRelative=${response.entryRelative.orEmpty()}")
        }

        is PluginListResult -> buildString {
            val response = result.response
            appendLine("plugin_list:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  plugins:")
            response.plugins.forEach { plugin ->
                appendLine("    - id=${plugin.id} type=${plugin.type} enabled=${plugin.enabled} capabilityMetadata=${plugin.capabilityMetadata.joinToString(",")} detail=${plugin.detail.orEmpty()} updatedAtEpochMs=${plugin.updatedAtEpochMs}")
            }
        }

        is ColorSearchResult -> buildString {
            val response = result.response
            appendLine("find_color:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  targetHex=${response.targetHex}")
            appendLine("  tolerance=${response.tolerance}")
            appendLine("  matched=${response.matched}")
            appendLine("  x=${response.x ?: ""}")
            appendLine("  y=${response.y ?: ""}")
            appendLine("  red=${response.red ?: ""}")
            appendLine("  green=${response.green ?: ""}")
            appendLine("  blue=${response.blue ?: ""}")
            appendLine("  hex=${response.hex.orEmpty()}")
            appendLine("  provider=${response.provider}")
            appendLine("  frameSourceType=${response.frameSourceType.orEmpty()}")
            appendLine("  localPath=${response.localPath}")
        }

        is WaitPixelResult -> buildString {
            val response = result.response
            appendLine("wait_pixel:")
            appendLine("  protocol=${response.protocolVersion}")
            appendLine("  serial=${response.serial}")
            appendLine("  targetHex=${response.targetHex}")
            appendLine("  tolerance=${response.tolerance}")
            appendLine("  matched=${response.matched}")
            appendLine("  x=${response.x ?: ""}")
            appendLine("  y=${response.y ?: ""}")
            appendLine("  red=${response.red ?: ""}")
            appendLine("  green=${response.green ?: ""}")
            appendLine("  blue=${response.blue ?: ""}")
            appendLine("  hex=${response.hex.orEmpty()}")
            appendLine("  provider=${response.provider}")
            appendLine("  frameSourceType=${response.frameSourceType.orEmpty()}")
            appendLine("  sequence=${response.sequence}")
            appendLine("  frameAcquireWaitMs=${response.frameAcquireWaitMs}")
            appendLine("  frameAnalysisMs=${response.frameAnalysisMs}")
            appendLine("  matchedFrameElapsedMs=${response.matchedFrameElapsedMs}")
            appendLine("  matchedFrameListenerElapsedMs=${response.matchedFrameListenerElapsedMs}")
            appendLine("  matchedFrameSampledElapsedMs=${response.matchedFrameSampledElapsedMs}")
            appendLine("  resultReturnedElapsedMs=${response.resultReturnedElapsedMs}")
            appendLine("  roiPreWaitMs=${response.roiPreWaitMs}")
            appendLine("  roiSessionBuildMs=${response.roiSessionBuildMs}")
            appendLine("  roiSessionReused=${response.roiSessionReused}")
            appendLine("  roiLastFrameIntervalMs=${response.roiLastFrameIntervalMs}")
            appendLine("  roiAverageFrameIntervalMs=${response.roiAverageFrameIntervalMs}")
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
            appendLine("冒烟测试结果")
            appendLine("场景: ${response.scenario.toSmokeScenarioLabel()}")
            appendLine("设备: ${response.serial}")
            appendLine("协议: ${response.protocolVersion}")
            appendLine("结果: ${if (response.success) "成功" else "失败"}")
            appendLine("步骤:")
            response.steps.forEach { step ->
                appendLine("  ${if (step.success) "✅" else "❌"} ${step.name.toSmokeStepLabel()}")
                appendLine("     详情: ${step.detail}")
            }
        }

        is BenchmarkColorReactionResult -> buildString {
            val response = result.response
            fun Long?.formatMs(): String = if (this == null || this < 0L) "不可用" else "${this}ms"
            appendLine("找色点击基准测试")
            appendLine()
            appendLine("测试配置:")
            appendLine("  设备: ${response.serial}")
            appendLine("  应用: ${response.packageName}")
            appendLine("  结果: ${if (response.success) "成功" else "失败"}")
            appendLine("  轮次: ${response.completedRounds}/${response.rounds}")
            appendLine("  目标颜色: ${response.targetHex}")
            appendLine("  帧流间隔: ${response.streamIntervalMs}ms")
            appendLine("  帧源: ${response.frameSourceType.orEmpty()}")
            appendLine("  点击 provider: ${response.clickProvider.orEmpty()}")
            appendLine()
            appendLine("核心结论:")
            appendLine("  agent 平均观察耗时: ${response.averageObservationLatencyMs}ms")
            appendLine("  agent 平均派发耗时: ${response.averageDispatchLatencyMs}ms")
            appendLine("  应用平均总延迟: ${response.averageEndToEndLatencyMs}ms")
            appendLine("  最小/最大应用总延迟: ${response.minEndToEndLatencyMs}ms / ${response.maxEndToEndLatencyMs}ms")
            appendLine()
            appendLine("时延拆解:")
            appendLine("  平均找色/观察延迟: ${response.averageFindColorLatencyMs}ms")
            appendLine("  平均帧等待延迟: ${response.averageFrameAcquireWaitMs}ms")
            appendLine("  平均帧分析延迟: ${response.averageFrameAnalysisMs}ms")
            appendLine("  平均派发后完成延迟: ${response.averageCompletionLatencyMs}ms")
            appendLine("  页面平均 UI fps: ${if (response.averageUiRenderFps >= 0) response.averageUiRenderFps else "不可用"}")
            appendLine("  页面最高 UI fps: ${if (response.maxUiRenderFps >= 0) response.maxUiRenderFps else "不可用"}")
            appendLine("  目标出现时平均 UI fps: ${if (response.averageVisibleUiFps >= 0) response.averageVisibleUiFps else "不可用"}")
            appendLine("  点击完成时平均 UI fps: ${if (response.averageClickedUiFps >= 0) response.averageClickedUiFps else "不可用"}")
            appendLine("  ROI 平均帧间隔: ${response.averageRoiFrameIntervalMs.formatMs()}")
            appendLine("  ROI 最近帧间隔: ${response.lastRoiFrameIntervalMs.formatMs()}")
            appendLine("  bridge 平均帧间隔: ${response.averageBridgeFrameIntervalMs.formatMs()}")
            appendLine("  流模式平均帧间隔: ${response.averageStreamFrameIntervalMs.formatMs()}")
            appendLine("  流模式平均抓帧耗时: ${response.averageStreamCaptureDurationMs.formatMs()}")
            appendLine("  流模式最大抓帧耗时: ${response.maxStreamCaptureDurationMs.formatMs()}")
            appendLine()
            appendLine("口径说明:")
            appendLine("  agent 平均观察耗时 = 目标颜色出现 -> runner 检测到目标")
            appendLine("  agent 平均派发耗时 = runner 检测到目标 -> runner 发出点击命令")
            appendLine("  平均派发后完成延迟 = runner 发出点击命令 -> 应用确认点击完成")
            appendLine("  应用平均总延迟 = 目标颜色出现 -> 应用确认点击完成")
            appendLine("  平均帧等待延迟 = 找色阶段等待下一帧到达的时间")
            appendLine()
            appendLine("Markdown 报告: ${response.markdownReportPath}")
            appendLine("分轮结果:")
            response.roundsResult.forEach { round ->
                appendLine(
                    "  ${if (response.success) "✅" else "•"} 第 ${round.roundIndex} 轮 observe=${round.observationLatencyMs}ms dispatch=${round.dispatchLatencyMs}ms complete=${round.completionLatencyMs}ms total=${round.endToEndLatencyMs}ms find=${round.findColorLatencyMs}ms wait=${round.frameAcquireWaitMs}ms analyze=${round.frameAnalysisMs}ms roiFrame=${round.roiLastFrameIntervalMs}/${round.roiAverageFrameIntervalMs}ms uiFps=${round.targetVisibleUiFps}->${round.clickCompletedUiFps} point=(${round.matchedX},${round.matchedY}) ${round.matchedHex}"
                )
            }
        }
    }
}

private fun String.toSmokeScenarioLabel(): String = when (this) {
    "smoke_settings" -> "系统设置场景"
    "smoke_launcher" -> "桌面场景"
    "smoke_test_app" -> "测试应用场景"
    else -> this
}

private fun String.toSmokeStepLabel(): String = when {
    this == "stop_test_app" -> "停止测试应用"
    this == "wait_test_app_stopped" -> "等待测试应用退出"
    this == "launch_test_app" -> "启动测试应用"
    this == "wait_test_app_foreground" -> "等待测试应用前台"
    this == "wait_ready_text" -> "等待就绪文本"
    this == "tap_reset_button" -> "点击重置按钮"
    this == "wait_reset_tap_count" -> "确认点击计数已重置"
    this == "wait_reset_swipe_count" -> "确认滑动计数已重置"
    this == "wait_reset_semantic_state" -> "确认语义状态已重置"
    this == "tap_semantic_button_beta" -> "点击语义按钮 Beta"
    this == "wait_semantic_state" -> "确认语义状态切换"
    this == "capture_test_app_dump" -> "抓取测试应用 UI 树"
    this == "capture_test_app_screenshot" -> "抓取测试应用截图"
    this == "start_frame_stream" -> "启动帧流"
    this == "wait_frame_stream_warmup" -> "等待帧流预热"
    this == "capture_recent_stream_frames" -> "读取最近缓冲帧"
    this == "find_red_strip_color" -> "识别红色色条"
    this == "find_green_strip_color" -> "识别绿色色条"
    this == "find_blue_strip_color" -> "识别蓝色色条"
    this == "sample_red_strip_region" -> "采样红色色条区域"
    this == "verify_stream_probe_pixel" -> "校验帧流探针像素"
    this == "prepare_reaction_test_reset" -> "重置找色点击压力测试"
    this == "wait_reaction_test_reset" -> "等待找色点击压力测试进入初始状态"
    this == "find_reaction_test_surface" -> "定位找色点击压力测试区域"
    this == "reaction_test_summary" -> "汇总找色点击压力测试"
    this == "stop_frame_stream" -> "停止帧流"
    this == "focus_input_target" -> "聚焦输入框"
    this == "input_text" -> "输入文本"
    this == "wait_input_text" -> "确认文本输入结果"
    this == "find_interaction_surface" -> "定位交互区域"
    this == "input_tap_surface" -> "点击交互区域"
    this == "wait_tap_count" -> "确认点击计数"
    this == "input_swipe_surface" -> "滑动交互区域"
    this == "wait_swipe_count" -> "确认滑动计数"
    this.startsWith("reaction_round_") && this.endsWith("_find_target") -> {
        val round = substringAfter("reaction_round_").substringBefore("_find_target")
        "第 ${round} 轮识别目标色块"
    }
    this.startsWith("reaction_round_") && this.endsWith("_target_visible") -> {
        val round = substringAfter("reaction_round_").substringBefore("_target_visible")
        "第 ${round} 轮等待目标色块出现"
    }
    this.startsWith("reaction_round_") && this.endsWith("_tap_target") -> {
        val round = substringAfter("reaction_round_").substringBefore("_tap_target")
        "第 ${round} 轮点击目标色块"
    }
    this.startsWith("reaction_round_") && this.endsWith("_latency") -> {
        val round = substringAfter("reaction_round_").substringBefore("_latency")
        "第 ${round} 轮延迟统计"
    }
    else -> this
}

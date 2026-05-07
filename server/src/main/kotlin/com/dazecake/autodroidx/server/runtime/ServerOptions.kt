package com.dazecake.autodroidx.server.runtime

data class ServerOptions(
    val command: Command,
    val serial: String?,
    val x: Int?,
    val y: Int?,
    val x2: Int?,
    val y2: Int?,
    val text: String?,
    val keyevent: String?,
    val provider: String?,
    val packageName: String?,
    val activityName: String?,
    val resourceId: String?,
    val index: Int?,
    val timeoutMs: Long?,
    val durationMs: Int?,
    val intervalMs: Int?,
    val limit: Int?,
    val rounds: Int?,
    val mode: String?,
    val tolerance: Int?,
    val atomicWait: String?,
    val id: String?,
    val entryPath: String?,
    val localPath: String?,
    val remoteDir: String?,
    val entryRelative: String?,
    val engine: String?,
    val enabled: Boolean?,
    val state: String?,
    val detail: String?,
    val type: String?,
    val capabilityMetadata: List<String>,
) {
    enum class Command {
        LIST_DEVICES,
        PROBE,
        DEVICE_INFO,
        HEALTH,
        ACCESSIBILITY_DIAGNOSE,
        ACCESSIBILITY_AUTHORIZE,
        CURRENT_ACTIVITY,
        DUMP_UI,
        SCREENSHOT,
        SAMPLE_PIXEL,
        SAMPLE_REGION,
        WAIT_PIXEL,
        STREAM_START,
        STREAM_STATUS,
        STREAM_STOP,
        STREAM_RECENT,
        SCRIPT_LIST,
        SCRIPT_STATUS,
        SCRIPT_REGISTER,
        SCRIPT_UPLOAD,
        SCRIPT_LOAD,
        SCRIPT_START,
        SCRIPT_CANCEL,
        SCRIPT_DISPOSE,
        SCRIPT_UPDATE,
        PLUGIN_LIST,
        PLUGIN_REGISTER,
        PLUGIN_SET_ENABLED,
        FIND_COLOR,
        LAUNCH_APP,
        STOP_APP,
        FOREGROUND_APP,
        WAIT_FOR_FOREGROUND_APP,
        WAIT_FOR_ACTIVITY,
        WAIT_FOR_PACKAGE_GONE,
        WAIT_FOR_UI_TEXT,
        TAP_UI_TEXT,
        TAP_UI_RESOURCE_ID,
        SMOKE_SETTINGS,
        SMOKE_LAUNCHER,
        SMOKE_TEST_APP,
        BENCHMARK_COLOR_REACTION,
        INPUT_TAP,
        INPUT_SWIPE,
        INPUT_TEXT,
        INPUT_KEYEVENT,
        BACK,
        HOME,
        RECENT_APPS,
    }

    companion object {
        fun parse(args: Array<String>): ServerOptions {
            if (args.isEmpty()) {
                return ServerOptions(
                    command = Command.PROBE,
                    serial = null,
                    x = null,
                    y = null,
                    x2 = null,
                    y2 = null,
                    text = null,
                    keyevent = null,
                    provider = null,
                    packageName = null,
                    activityName = null,
                    resourceId = null,
                    index = null,
                    timeoutMs = null,
                    durationMs = null,
                    intervalMs = null,
                    limit = null,
                    rounds = null,
                    mode = null,
                    tolerance = null,
                    atomicWait = null,
                    id = null,
                    entryPath = null,
                    localPath = null,
                    remoteDir = null,
                    entryRelative = null,
                    engine = null,
                    enabled = null,
                    state = null,
                    detail = null,
                    type = null,
                    capabilityMetadata = emptyList(),
                )
            }

            val command = when (args.first()) {
                "devices" -> Command.LIST_DEVICES
                "probe" -> Command.PROBE
                "device_info", "device-info" -> Command.DEVICE_INFO
                "health" -> Command.HEALTH
                "accessibility_diagnose", "accessibility-diagnose" -> Command.ACCESSIBILITY_DIAGNOSE
                "accessibility_authorize", "accessibility-authorize" -> Command.ACCESSIBILITY_AUTHORIZE
                "current_activity", "current-activity" -> Command.CURRENT_ACTIVITY
                "dump_ui", "dump-ui" -> Command.DUMP_UI
                "screenshot" -> Command.SCREENSHOT
                "sample_pixel", "sample-pixel" -> Command.SAMPLE_PIXEL
                "sample_region", "sample-region" -> Command.SAMPLE_REGION
                "wait_pixel", "wait-pixel" -> Command.WAIT_PIXEL
                "stream_start", "stream-start" -> Command.STREAM_START
                "stream_status", "stream-status" -> Command.STREAM_STATUS
                "stream_stop", "stream-stop" -> Command.STREAM_STOP
                "stream_recent", "stream-recent" -> Command.STREAM_RECENT
                "script_list", "script-list" -> Command.SCRIPT_LIST
                "script_status", "script-status" -> Command.SCRIPT_STATUS
                "script_register", "script-register" -> Command.SCRIPT_REGISTER
                "script_upload", "script-upload" -> Command.SCRIPT_UPLOAD
                "script_load", "script-load" -> Command.SCRIPT_LOAD
                "script_start", "script-start" -> Command.SCRIPT_START
                "script_cancel", "script-cancel" -> Command.SCRIPT_CANCEL
                "script_dispose", "script-dispose" -> Command.SCRIPT_DISPOSE
                "script_update", "script-update" -> Command.SCRIPT_UPDATE
                "plugin_list", "plugin-list" -> Command.PLUGIN_LIST
                "plugin_register", "plugin-register" -> Command.PLUGIN_REGISTER
                "plugin_set_enabled", "plugin-set-enabled" -> Command.PLUGIN_SET_ENABLED
                "find_color", "find-color" -> Command.FIND_COLOR
                "launch_app", "launch-app" -> Command.LAUNCH_APP
                "stop_app", "stop-app" -> Command.STOP_APP
                "foreground_app", "foreground-app" -> Command.FOREGROUND_APP
                "wait_for_foreground_app", "wait-for-foreground-app" -> Command.WAIT_FOR_FOREGROUND_APP
                "wait_for_activity", "wait-for-activity" -> Command.WAIT_FOR_ACTIVITY
                "wait_for_package_gone", "wait-for-package-gone" -> Command.WAIT_FOR_PACKAGE_GONE
                "wait_for_ui_text", "wait-for-ui-text" -> Command.WAIT_FOR_UI_TEXT
                "tap_ui_text", "tap-ui-text" -> Command.TAP_UI_TEXT
                "tap_ui_resource_id", "tap-ui-resource-id" -> Command.TAP_UI_RESOURCE_ID
                "smoke_settings", "smoke-settings" -> Command.SMOKE_SETTINGS
                "smoke_launcher", "smoke-launcher" -> Command.SMOKE_LAUNCHER
                "smoke_test_app", "smoke-test-app" -> Command.SMOKE_TEST_APP
                "benchmark_color_reaction", "benchmark-color-reaction" -> Command.BENCHMARK_COLOR_REACTION
                "input_tap", "input-tap" -> Command.INPUT_TAP
                "input_swipe", "input-swipe" -> Command.INPUT_SWIPE
                "input_text", "input-text" -> Command.INPUT_TEXT
                "input_keyevent", "input-keyevent" -> Command.INPUT_KEYEVENT
                "back" -> Command.BACK
                "home" -> Command.HOME
                "recent_apps", "recent-apps" -> Command.RECENT_APPS
                else -> throw IllegalArgumentException("Unknown command: ${args.first()}")
            }

            var serial: String? = null
            var x: Int? = null
            var y: Int? = null
            var x2: Int? = null
            var y2: Int? = null
            var text: String? = null
            var keyevent: String? = null
            var provider: String? = null
            var packageName: String? = null
            var activityName: String? = null
            var resourceId: String? = null
            var indexValue: Int? = null
            var timeoutMs: Long? = null
            var durationMs: Int? = null
            var intervalMs: Int? = null
            var limit: Int? = null
            var rounds: Int? = null
            var mode: String? = null
            var tolerance: Int? = null
            var atomicWait: String? = null
            var id: String? = null
            var entryPath: String? = null
            var localPath: String? = null
            var remoteDir: String? = null
            var entryRelative: String? = null
            var engine: String? = null
            var enabled: Boolean? = null
            var state: String? = null
            var detail: String? = null
            var type: String? = null
            val capabilityMetadata = mutableListOf<String>()
            var index = 1
            while (index < args.size) {
                when (val arg = args[index]) {
                    "--serial", "-s" -> {
                        index += 1
                        serial = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--x" -> {
                        index += 1
                        x = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--y" -> {
                        index += 1
                        y = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--text" -> {
                        index += 1
                        text = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--x2" -> {
                        index += 1
                        x2 = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--y2" -> {
                        index += 1
                        y2 = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--keyevent" -> {
                        index += 1
                        keyevent = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--provider" -> {
                        index += 1
                        provider = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--package" -> {
                        index += 1
                        packageName = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--activity" -> {
                        index += 1
                        activityName = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--resource-id" -> {
                        index += 1
                        resourceId = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--index" -> {
                        index += 1
                        indexValue = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--timeout-ms" -> {
                        index += 1
                        timeoutMs = args.getOrNull(index)?.toLongOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--duration-ms" -> {
                        index += 1
                        durationMs = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--interval-ms" -> {
                        index += 1
                        intervalMs = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--limit" -> {
                        index += 1
                        limit = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--rounds" -> {
                        index += 1
                        rounds = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--mode" -> {
                        index += 1
                        mode = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--id" -> {
                        index += 1
                        id = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--entry-path" -> {
                        index += 1
                        entryPath = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--local-path" -> {
                        index += 1
                        localPath = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--remote-dir" -> {
                        index += 1
                        remoteDir = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--entry-relative" -> {
                        index += 1
                        entryRelative = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--engine" -> {
                        index += 1
                        engine = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--enabled" -> {
                        index += 1
                        enabled = args.getOrNull(index)?.toBooleanStrictOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--state" -> {
                        index += 1
                        state = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--detail" -> {
                        index += 1
                        detail = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--type" -> {
                        index += 1
                        type = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--capability" -> {
                        index += 1
                        capabilityMetadata += args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    "--tolerance" -> {
                        index += 1
                        tolerance = args.getOrNull(index)?.toIntOrNull()
                            ?: throw IllegalArgumentException("Missing or invalid value for $arg")
                    }

                    "--atomic-wait" -> {
                        index += 1
                        atomicWait = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    else -> throw IllegalArgumentException("Unknown option: $arg")
                }
                index += 1
            }

            validate(command, x, y, x2, y2, text, keyevent, provider, packageName, activityName, resourceId, mode, tolerance, intervalMs, limit, atomicWait, id, entryPath, localPath, remoteDir, entryRelative, enabled, state, type)
            return ServerOptions(
                command, serial, x, y, x2, y2, text, keyevent, provider, packageName, activityName, resourceId, indexValue, timeoutMs, durationMs, intervalMs, limit, rounds, mode, tolerance, atomicWait, id, entryPath, localPath, remoteDir, entryRelative, engine, enabled, state, detail, type, capabilityMetadata
            )
        }

        private fun validate(
            command: Command,
            x: Int?,
            y: Int?,
            x2: Int?,
            y2: Int?,
            text: String?,
            keyevent: String?,
            provider: String?,
            packageName: String?,
            activityName: String?,
            resourceId: String?,
            mode: String?,
            tolerance: Int?,
            intervalMs: Int?,
            limit: Int?,
            atomicWait: String?,
            id: String?,
            entryPath: String?,
            localPath: String?,
            remoteDir: String?,
            entryRelative: String?,
            enabled: Boolean?,
            state: String?,
            type: String?,
        ) {
            when (command) {
                Command.ACCESSIBILITY_AUTHORIZE -> {
                    require(mode == null || mode in setOf("auto", "root", "shell")) {
                        "accessibility_authorize --mode must be one of: auto, root, shell"
                    }
                }

                Command.LAUNCH_APP,
                Command.STOP_APP -> {
                    require(!packageName.isNullOrEmpty()) { "${command.name.lowercase()} requires --package" }
                }

                Command.WAIT_FOR_FOREGROUND_APP -> {
                    require(!packageName.isNullOrEmpty()) { "wait_for_foreground_app requires --package" }
                }

                Command.WAIT_FOR_ACTIVITY -> {
                    require(!activityName.isNullOrEmpty()) { "wait_for_activity requires --activity" }
                }

                Command.WAIT_FOR_PACKAGE_GONE -> {
                    require(!packageName.isNullOrEmpty()) { "wait_for_package_gone requires --package" }
                }

                Command.WAIT_FOR_UI_TEXT -> {
                    require(!text.isNullOrEmpty()) { "wait_for_ui_text requires --text" }
                }

                Command.TAP_UI_TEXT -> {
                    require(!text.isNullOrEmpty()) { "tap_ui_text requires --text" }
                }

                Command.TAP_UI_RESOURCE_ID -> {
                    require(!resourceId.isNullOrEmpty()) { "tap_ui_resource_id requires --resource-id" }
                }

                Command.INPUT_TAP -> {
                    require(x != null && y != null) { "input_tap requires --x and --y" }
                    require(provider == null || provider in setOf("root_evdev_direct", "root_uinput_direct", "root_uinput_direct_async")) {
                        "input_tap --provider 目前仅支持: root_evdev_direct, root_uinput_direct, root_uinput_direct_async"
                    }
                }

                Command.SAMPLE_PIXEL -> {
                    require(x != null && y != null) { "sample_pixel requires --x and --y" }
                }

                Command.SAMPLE_REGION -> {
                    require(x != null && y != null && x2 != null && y2 != null) {
                        "sample_region requires --x --y --x2 --y2"
                    }
                }

                Command.WAIT_PIXEL -> {
                    require(!text.isNullOrEmpty()) { "wait_pixel requires --text with hex color like #D64B3B" }
                    require(x != null && y != null) { "wait_pixel requires --x and --y" }
                    require(tolerance == null || tolerance >= 0) { "wait_pixel --tolerance must be >= 0" }
                    require(intervalMs == null || intervalMs > 0) { "wait_pixel --interval-ms must be > 0" }
                    require(mode == null || mode in setOf("auto", "roi", "full_frame")) {
                        "wait_pixel --mode must be one of: auto, roi, full_frame"
                    }
                }

                Command.STREAM_START -> {
                    require(intervalMs == null || intervalMs > 0) { "stream_start --interval-ms must be > 0" }
                }

                Command.STREAM_RECENT -> {
                    require(limit == null || limit > 0) { "stream_recent --limit must be > 0" }
                }

                Command.SCRIPT_STATUS -> {
                    require(!id.isNullOrEmpty()) { "script_status requires --id" }
                }

                Command.SCRIPT_REGISTER -> {
                    require(!id.isNullOrEmpty()) { "script_register requires --id" }
                    require(!entryPath.isNullOrEmpty()) { "script_register requires --entry-path" }
                }

                Command.SCRIPT_UPLOAD -> {
                    require(!localPath.isNullOrEmpty()) { "script_upload requires --local-path" }
                    require(remoteDir == null || remoteDir.startsWith("/")) {
                        "script_upload --remote-dir must be an absolute device path"
                    }
                    require(entryRelative == null || !entryRelative.startsWith("/")) {
                        "script_upload --entry-relative must be relative inside the uploaded directory"
                    }
                }

                Command.SCRIPT_LOAD,
                Command.SCRIPT_START,
                Command.SCRIPT_CANCEL,
                Command.SCRIPT_DISPOSE,
                -> {
                    require(!id.isNullOrEmpty()) { "${command.name.lowercase()} requires --id" }
                }

                Command.SCRIPT_UPDATE -> {
                    require(!id.isNullOrEmpty()) { "script_update requires --id" }
                    require(!state.isNullOrEmpty()) { "script_update requires --state" }
                    require(
                        state in setOf(
                            "registered",
                            "loading",
                            "loaded",
                            "initializing",
                            "initialized",
                            "starting",
                            "running",
                            "completed",
                            "cancelling",
                            "cancelled",
                            "disposing",
                            "disposed",
                            "failed",
                        )
                    ) {
                        "script_update --state must be one of: registered, loading, loaded, initializing, initialized, starting, running, completed, cancelling, cancelled, disposing, disposed, failed"
                    }
                }

                Command.PLUGIN_REGISTER -> {
                    require(!id.isNullOrEmpty()) { "plugin_register requires --id" }
                    require(type in setOf("api_extension", "runtime_provider_extension")) {
                        "plugin_register --type must be one of: api_extension, runtime_provider_extension"
                    }
                }

                Command.PLUGIN_SET_ENABLED -> {
                    require(!id.isNullOrEmpty()) { "plugin_set_enabled requires --id" }
                    require(enabled != null) { "plugin_set_enabled requires --enabled true|false" }
                }

                Command.FIND_COLOR -> {
                    require(!text.isNullOrEmpty()) { "find_color requires --text with hex color like #D64B3B" }
                    require(tolerance == null || tolerance >= 0) { "find_color --tolerance must be >= 0" }
                    require((x == null && y == null && x2 == null && y2 == null) || (x != null && y != null && x2 != null && y2 != null)) {
                        "find_color region requires either no bounds or all of --x --y --x2 --y2"
                    }
                }

                Command.BENCHMARK_COLOR_REACTION -> {
                    require(mode == null || mode in setOf("auto", "atomic", "surface_mirror_atomic", "native_snapshot")) {
                        "benchmark_color_reaction --mode must be one of: auto, atomic, surface_mirror_atomic, native_snapshot"
                    }
                    require(provider == null || provider in setOf("root_uinput_direct", "root_uinput_direct_async", "root_evdev_direct", "root_bridge_async")) {
                        "benchmark_color_reaction --provider 目前仅支持: root_uinput_direct, root_uinput_direct_async, root_evdev_direct, root_bridge_async"
                    }
                    require(atomicWait == null || atomicWait in setOf("auto", "roi", "full_frame")) {
                        "benchmark_color_reaction --atomic-wait must be one of: auto, roi, full_frame"
                    }
                }

                Command.INPUT_SWIPE -> {
                    require(x != null && y != null && x2 != null && y2 != null) {
                        "input_swipe requires --x --y --x2 --y2"
                    }
                }

                Command.INPUT_TEXT -> {
                    require(!text.isNullOrEmpty()) { "input_text requires --text" }
                }

                Command.INPUT_KEYEVENT -> {
                    require(!keyevent.isNullOrEmpty()) { "input_keyevent requires --keyevent" }
                }

                else -> Unit
            }
        }
    }
}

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
    val packageName: String?,
    val activityName: String?,
    val resourceId: String?,
    val index: Int?,
    val timeoutMs: Long?,
    val durationMs: Int?,
) {
    enum class Command {
        LIST_DEVICES,
        PROBE,
        DEVICE_INFO,
        HEALTH,
        CURRENT_ACTIVITY,
        DUMP_UI,
        SCREENSHOT,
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
                    packageName = null,
                    activityName = null,
                    resourceId = null,
                    index = null,
                    timeoutMs = null,
                    durationMs = null,
                )
            }

            val command = when (args.first()) {
                "devices" -> Command.LIST_DEVICES
                "probe" -> Command.PROBE
                "device_info", "device-info" -> Command.DEVICE_INFO
                "health" -> Command.HEALTH
                "current_activity", "current-activity" -> Command.CURRENT_ACTIVITY
                "dump_ui", "dump-ui" -> Command.DUMP_UI
                "screenshot" -> Command.SCREENSHOT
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
            var packageName: String? = null
            var activityName: String? = null
            var resourceId: String? = null
            var indexValue: Int? = null
            var timeoutMs: Long? = null
            var durationMs: Int? = null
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

                    else -> throw IllegalArgumentException("Unknown option: $arg")
                }
                index += 1
            }

            validate(command, x, y, x2, y2, text, keyevent, packageName, activityName, resourceId)
            return ServerOptions(
                command, serial, x, y, x2, y2, text, keyevent, packageName, activityName, resourceId, indexValue, timeoutMs, durationMs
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
            packageName: String?,
            activityName: String?,
            resourceId: String?,
        ) {
            when (command) {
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

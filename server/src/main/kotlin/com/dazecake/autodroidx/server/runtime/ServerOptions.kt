package com.dazecake.autodroidx.server.runtime

data class ServerOptions(
    val command: Command,
    val serial: String?,
    val x: Int?,
    val y: Int?,
    val text: String?,
    val keyevent: String?,
) {
    enum class Command {
        LIST_DEVICES,
        PROBE,
        DEVICE_INFO,
        HEALTH,
        CURRENT_ACTIVITY,
        DUMP_UI,
        SCREENSHOT,
        INPUT_TAP,
        INPUT_TEXT,
        INPUT_KEYEVENT,
    }

    companion object {
        fun parse(args: Array<String>): ServerOptions {
            if (args.isEmpty()) {
                return ServerOptions(
                    command = Command.PROBE,
                    serial = null,
                    x = null,
                    y = null,
                    text = null,
                    keyevent = null,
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
                "input_tap", "input-tap" -> Command.INPUT_TAP
                "input_text", "input-text" -> Command.INPUT_TEXT
                "input_keyevent", "input-keyevent" -> Command.INPUT_KEYEVENT
                else -> throw IllegalArgumentException("Unknown command: ${args.first()}")
            }

            var serial: String? = null
            var x: Int? = null
            var y: Int? = null
            var text: String? = null
            var keyevent: String? = null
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

                    "--keyevent" -> {
                        index += 1
                        keyevent = args.getOrNull(index)
                            ?: throw IllegalArgumentException("Missing value for $arg")
                    }

                    else -> throw IllegalArgumentException("Unknown option: $arg")
                }
                index += 1
            }

            validate(command, x, y, text, keyevent)
            return ServerOptions(command, serial, x, y, text, keyevent)
        }

        private fun validate(
            command: Command,
            x: Int?,
            y: Int?,
            text: String?,
            keyevent: String?,
        ) {
            when (command) {
                Command.INPUT_TAP -> {
                    require(x != null && y != null) { "input_tap requires --x and --y" }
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

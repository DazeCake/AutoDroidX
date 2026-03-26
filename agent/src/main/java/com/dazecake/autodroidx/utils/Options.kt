package com.dazecake.autodroidx.utils

import com.dazecake.autodroidx.runtime.AgentCommand

data class Options(
    var logLevel: Level = Level.DEBUG,
    var printMetadata: Boolean = false,
    var command: AgentCommand = AgentCommand.BOOTSTRAP,
    var port: Int = 27183,
) {
    fun parse(args: Array<String>): Options {
        val options = Options()
        for (arg in args) {
            when {
                arg == "serve" || arg == "--command=serve" -> {
                    options.command = AgentCommand.SERVE
                }

                arg == "device_info" || arg == "device-info" || arg == "--command=device_info" || arg == "--command=device-info" -> {
                    options.command = AgentCommand.DEVICE_INFO
                }

                arg == "health" || arg == "--command=health" -> {
                    options.command = AgentCommand.HEALTH
                }

                arg == "current_activity" || arg == "current-activity" || arg == "--command=current_activity" || arg == "--command=current-activity" -> {
                    options.command = AgentCommand.CURRENT_ACTIVITY
                }

                arg == "-v" || arg == "--verbose" -> {
                    options.logLevel = Level.VERBOSE
                }

                arg == "--print-metadata" -> {
                    options.printMetadata = true
                }

                arg.startsWith("--log-level=") -> {
                    val rawLevel = arg.substringAfter('=')
                    options.logLevel = Level.valueOf(rawLevel.uppercase())
                }

                arg.startsWith("--port=") -> {
                    options.port = arg.substringAfter('=').toInt()
                }

                arg.startsWith("--command=") -> {
                    val rawCommand = arg.substringAfter('=')
                    options.command = when (rawCommand.lowercase()) {
                        "bootstrap" -> AgentCommand.BOOTSTRAP
                        "device_info", "device-info" -> AgentCommand.DEVICE_INFO
                        "health" -> AgentCommand.HEALTH
                        "current_activity", "current-activity" -> AgentCommand.CURRENT_ACTIVITY
                        "serve" -> AgentCommand.SERVE
                        else -> throw IllegalArgumentException("Unknown command: $rawCommand")
                    }
                }
            }
        }
        return options
    }
}

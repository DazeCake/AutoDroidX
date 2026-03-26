package com.dazecake.autodroidx.utils

data class Options(
    var logLevel: Level = Level.DEBUG,
    var printMetadata: Boolean = false,
) {
    fun parse(args: Array<String>): Options {
        val options = Options()
        for (arg in args) {
            when {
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
            }
        }
        return options
    }
}

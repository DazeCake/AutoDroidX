package com.dazecake.autodroidx.runtime

object RoutingPolicy {
    object SnapshotFrameSourcePriority {
        const val SURFACE_CONTROL_NATIVE_SNAPSHOT: Int = 400
        const val SURFACE_CONTROL_BITMAP_SNAPSHOT: Int = 300
        const val ROOT_SCREENSHOT: Int = 200
        const val SHELL_SCREENSHOT: Int = 100
    }

    object StreamFrameSourcePriority {
        const val SURFACE_CONTROL_STREAM: Int = 400
        const val ROOT_VIDEO_STREAM: Int = 300
        const val SNAPSHOT_BRIDGE_STREAM: Int = 100
    }

    object RootTapProviderOrder {
        val PERFORMANCE_DESCENDING: List<String> = listOf(
            "root_uinput_direct",
            "root_evdev_direct",
            "root_uinput_direct_async",
            "root_bridge_async",
            "root_reflection_async",
            "root_shell",
        )
    }
}

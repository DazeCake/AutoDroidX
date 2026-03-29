package com.dazecake.autodroidx.plugin

import com.dazecake.autodroidx.session.PluginManager

data object PlaceholderPluginManager : PluginManager {
    override fun onSessionShutdown() = Unit
}

package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.session.ScriptManager

data object PlaceholderScriptManager : ScriptManager {
    override fun onSessionShutdown() = Unit
}

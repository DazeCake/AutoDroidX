package com.dazecake.autodroidx.runtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dazecake.autodroidx.utils.Log

class AgentWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        Log.i(
            "AgentWakeReceiver received action=${intent?.action ?: "unknown"} package=${context?.packageName ?: "unknown"}"
        )
        setResultCode(0)
    }
}

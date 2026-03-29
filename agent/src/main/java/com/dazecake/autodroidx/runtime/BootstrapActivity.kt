package com.dazecake.autodroidx.runtime

import android.app.Activity
import android.os.Bundle
import com.dazecake.autodroidx.utils.Log

class BootstrapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i("BootstrapActivity launched package=$packageName")
        finish()
    }
}

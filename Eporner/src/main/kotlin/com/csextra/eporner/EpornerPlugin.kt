package com.csextra.eporner

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class EpornerPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(Eporner())
    }
}

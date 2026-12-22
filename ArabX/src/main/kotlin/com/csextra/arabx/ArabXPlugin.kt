package com.csextra.arabx

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class ArabXPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(ArabX())
    }
}

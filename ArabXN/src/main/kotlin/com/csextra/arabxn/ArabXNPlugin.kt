package com.csextra.arabxn

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class ArabXNPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(ArabXN())
    }
}

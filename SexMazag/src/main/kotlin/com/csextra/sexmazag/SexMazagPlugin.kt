package com.csextra.sexmazag

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class SexMazagPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(SexMazag())
    }
}

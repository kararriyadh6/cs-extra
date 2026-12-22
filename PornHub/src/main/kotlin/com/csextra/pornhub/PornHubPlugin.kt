package com.csextra.pornhub

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class PornHubPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(PornHub())
    }
}

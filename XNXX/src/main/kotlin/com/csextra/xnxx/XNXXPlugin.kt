package com.csextra.xnxx

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class XNXXPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(XNXX())
    }
}

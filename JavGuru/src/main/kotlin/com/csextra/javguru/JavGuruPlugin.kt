package com.csextra.javguru

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class JavGuruPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(JavGuru())
    }
}

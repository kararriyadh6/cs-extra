package com.csextra.naralsex

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class NaralSexPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(NaralSex())
    }
}

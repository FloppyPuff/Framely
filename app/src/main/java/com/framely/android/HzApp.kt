package com.framely.android

import android.app.Application
import com.framely.android.core.HzPrefsStore

class HzApp : Application() {
    override fun onCreate() {
        super.onCreate()
        HzPrefsStore.init(this)
    }
}

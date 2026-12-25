package com.follow.clash.common

import android.app.Application
import android.util.Log

object GlobalState {
    @Volatile
    private var appInstance: Application? = null

    val application: Application
        get() = checkNotNull(appInstance) { "GlobalState is not initialized" }

    fun init(application: Application) {
        appInstance = application
    }

    fun log(message: String) {
        Log.d("WepoAccel", message)
    }
}

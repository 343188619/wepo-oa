package com.follow.clash.service

import com.follow.clash.service.models.VpnOptions

object ServiceConfig {
    @Volatile
    private var currentVpnOptions: VpnOptions? = null

    val vpnOptions: VpnOptions?
        get() = currentVpnOptions

    fun updateVpnOptions(options: VpnOptions) {
        currentVpnOptions = options
    }
}

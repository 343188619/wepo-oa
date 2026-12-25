package org.wepo2021.office.core.location

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Geocoder
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.BuildConfig
import org.wepo2021.office.core.auth.DeviceName
import java.util.Locale

/**
 * 远程定位快照采集：仅在管理员发起定位请求时调用一次。
 * 采集精确位置、地址、电量/充电/温度、WiFi（SSID/BSSID/信号/IP）、
 * 网络类型、屏幕/锁屏/静音/飞行模式与机型系统等手机状态。
 */
object LocationSnapshotCollector {

    suspend fun collect(context: Context, requestId: String): JsonObject = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val location = runCatching { WeLocation.precise(appContext, timeoutMs = 12_000) }.getOrNull()
        val error = when {
            location != null -> null
            !WeLocation.hasPermission(appContext) -> "成员未授予定位权限，无法获取精确位置"
            else -> "暂时无法获取定位，请确认系统定位服务已开启"
        }
        val address = location?.let { loc ->
            runCatching { reverseGeocode(appContext, loc.latitude, loc.longitude) }.getOrNull()
        }
        val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = runCatching { connectivity?.activeNetwork }.getOrNull()
        val capabilities = runCatching {
            if (activeNetwork != null) connectivity?.getNetworkCapabilities(activeNetwork) else null
        }.getOrNull()
        buildJsonObject {
            put("requestId", requestId)
            if (location != null) {
                put("lat", location.latitude)
                put("lng", location.longitude)
                put("accuracy", location.accuracy.toDouble())
                if (location.hasAltitude()) put("altitude", location.altitude)
                if (location.hasSpeed()) put("speed", location.speed.toDouble())
                if (location.hasBearing()) put("bearing", location.bearing.toDouble())
                put("provider", location.provider ?: "unknown")
            } else if (error != null) {
                put("error", error)
            }
            if (!address.isNullOrBlank()) put("address", address)
            put("capturedAt", java.time.Instant.now().toString())
            put("battery", batteryJson(appContext))
            put("wifi", wifiJson(appContext, capabilities))
            put("network", networkJson(appContext, capabilities))
            put("device", deviceJson(appContext))
        }
    }

    private fun batteryJson(context: Context): JsonObject {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        var level = runCatching { manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 }.getOrDefault(-1)
        if (level !in 0..100) {
            val rawLevel = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            level = if (rawLevel >= 0 && scale > 0) rawLevel * 100 / scale else -1
        }
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = runCatching { manager?.isCharging == true }.getOrDefault(false) ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
            BatteryManager.BATTERY_STATUS_FULL -> "full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not_charging"
            else -> "unknown"
        }
        val temperatureRaw = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val voltage = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        return buildJsonObject {
            if (level in 0..100) put("level", level)
            put("charging", charging)
            put("status", statusText)
            if (temperatureRaw != Int.MIN_VALUE) put("temperature", temperatureRaw / 10.0)
            if (voltage > 0) put("voltage", voltage)
        }
    }

    @SuppressLint("MissingPermission")
    private fun wifiJson(context: Context, capabilities: NetworkCapabilities?): JsonObject {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val connectedByTransport = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val info = runCatching { wifiManager?.connectionInfo }.getOrNull()
        val rawSsid = info?.ssid?.replace("\"", "")?.trim()
        val ssid = rawSsid?.takeIf { it.isNotBlank() && !it.contains("unknown", true) && it != "0x" }
        val rawBssid = info?.bssid?.trim()
        val bssid = rawBssid?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
        val wifiEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
        return buildJsonObject {
            put("connected", connectedByTransport || (!ssid.isNullOrBlank() && info?.networkId != -1))
            put("enabled", wifiEnabled)
            if (!ssid.isNullOrBlank()) put("ssid", ssid)
            if (!bssid.isNullOrBlank()) put("bssid", bssid)
            if (info != null && info.rssi in -127..0) put("rssi", info.rssi)
            if (info != null && info.linkSpeed > 0) put("linkSpeed", info.linkSpeed)
            ipv4Of(info?.ipAddress)?.let { put("ip", it) }
        }
    }

    private fun networkJson(context: Context, capabilities: NetworkCapabilities?): JsonObject {
        val type = when {
            capabilities == null -> "none"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            else -> "other"
        }
        val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val airplaneMode = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        }.getOrDefault(false)
        return buildJsonObject {
            put("type", type)
            put("validated", validated)
            put("airplaneMode", airplaneMode)
        }
    }

    private fun deviceJson(context: Context): JsonObject {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val screenOn = runCatching { powerManager?.isInteractive == true }.getOrDefault(false)
        val locked = runCatching { keyguard?.isKeyguardLocked == true }.getOrDefault(false)
        val ringerMode = when (runCatching { audio?.ringerMode }.getOrNull()) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            AudioManager.RINGER_MODE_NORMAL -> "normal"
            else -> "unknown"
        }
        return buildJsonObject {
            put("brand", Build.BRAND.orEmpty())
            put("model", Build.MODEL.orEmpty())
            put("manufacturer", Build.MANUFACTURER.orEmpty())
            put("android", Build.VERSION.RELEASE.orEmpty())
            put("sdk", Build.VERSION.SDK_INT)
            put("screenOn", screenOn)
            put("locked", locked)
            put("ringerMode", ringerMode)
            put("appVersion", BuildConfig.APP_VERSION)
            put("deviceName", DeviceName.of())
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun reverseGeocode(context: Context, lat: Double, lng: Double): String? =
        withTimeoutOrNull(3_500) {
            runCatching {
                val geocoder = Geocoder(context, Locale.SIMPLIFIED_CHINESE)
                if (!Geocoder.isPresent()) return@runCatching null
                val addresses = geocoder.getFromLocation(lat, lng, 1)
                val first = addresses?.firstOrNull() ?: return@runCatching null
                first.getAddressLine(0)?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(first.adminArea, first.locality, first.subLocality, first.thoroughfare, first.featureName)
                        .joinToString("").takeIf { it.isNotBlank() }
            }.getOrNull()
        }

    private fun ipv4Of(ip: Int?): String? {
        if (ip == null || ip == 0) return null
        return String.format(
            Locale.US,
            "%d.%d.%d.%d",
            ip and 0xff,
            (ip shr 8) and 0xff,
            (ip shr 16) and 0xff,
            (ip shr 24) and 0xff,
        )
    }
}

package org.wepo2021.office.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 极简定位：只用于考勤打卡。优先用最后已知位置，拿不到再单次请求。
 * 没有权限时返回 null，由界面引导授权，不弹系统崩溃。
 */
object WeLocation {

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(context: Context, timeoutMs: Long = 8_000): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val last = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 5 * 60 * 1000) return last
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val provider = when {
                    manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                    manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                    else -> null
                } ?: run { cont.resume(last); return@suspendCancellableCoroutine }
                try {
                    manager.requestSingleUpdate(provider, { location -> if (cont.isActive) cont.resume(location) }, null)
                } catch (e: SecurityException) {
                    if (cont.isActive) cont.resume(null)
                }
                cont.invokeOnCancellation { }
            }
        } ?: last
    }

    /**
     * 远程定位用高精度定位：同时请求 GPS 与网络单次定位，取最先/最准结果，
     * 超时后回退到最后已知位置；无权限返回 null。
     */
    @SuppressLint("MissingPermission")
    suspend fun precise(context: Context, timeoutMs: Long = 12_000): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val last = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
        if (providers.isEmpty()) return last
        var best: Location? = null
        val channel = Channel<Location>(Channel.UNLIMITED)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                channel.trySend(location)
            }

            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        try {
            providers.forEach { provider ->
                runCatching { manager.requestSingleUpdate(provider, listener, Looper.getMainLooper()) }
            }
            withTimeoutOrNull(timeoutMs) {
                while (true) {
                    val loc = channel.receive()
                    if (best == null || (loc.accuracy < (best?.accuracy ?: Float.MAX_VALUE))) best = loc
                    // GPS 精度足够好时可提前结束，避免一直等待网络定位
                    if (best?.provider == LocationManager.GPS_PROVIDER && (best?.accuracy ?: 999f) <= 35f) break
                }
            }
        } catch (e: Exception) {
            // 超时/权限变化：使用已经拿到的结果或最后已知位置
        } finally {
            runCatching { manager.removeUpdates(listener) }
        }
        return best ?: last
    }
}

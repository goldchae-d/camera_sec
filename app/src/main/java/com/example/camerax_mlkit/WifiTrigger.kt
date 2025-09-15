package com.example.camerax_mlkit

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import java.lang.ref.WeakReference

object WifiTrigger {
    private const val TAG = "WifiTrigger"
    // ✔ 실제 값으로 교체하세요
    private val TRUSTED_SSIDS  = setOf("Duksung_Wifi", "\"Duksung_Wifi\"")
    private val TRUSTED_BSSIDS = setOf("aa:bb:cc:dd:ee:ff", "aa:bb:cc:dd:ee:ff") // 소문자 권장

    // ⚠️ Context를 강한 참조로 들고 있지 않도록 WeakReference 사용
    private var appCtxRef: WeakReference<Context>? = null
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var cm: ConnectivityManager? = null

    fun start(ctx: Context) {
        val app = ctx.applicationContext
        cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = evaluate(app, network)
            override fun onCapabilitiesChanged(network: Network, nc: NetworkCapabilities) =
                evaluate(app, network)
            override fun onLost(network: Network) = evaluate(app, null)
        }
        callback = cb
        cm!!.registerNetworkCallback(req, cb)

        // ─────────────────────────────────────────────────────────
        // [FIX] API 23+에서만 getActiveNetwork 사용, 그 이하는 WifiManager 경로로 평가
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            evaluate(app, cm!!.activeNetwork)  // API 23+
        } else {
            evaluate(app, null)                // API 21–22: evaluate()가 WifiManager.connectionInfo 사용
        }
        // ─────────────────────────────────────────────────────────
    }


    fun stop() {
        try { callback?.let { cm?.unregisterNetworkCallback(it) } } catch (_: Exception) {}
        callback = null
        cm = null
    }

    @SuppressLint("MissingPermission")
    private fun evaluate(ctx: Context, network: Network?) {
        var ssid: String? = null
        var bssid: String? = null

        try {
            // [FIX] Android 12L/13+에선 NetworkCapabilities.transportInfo로 WifiInfo 접근
            if (Build.VERSION.SDK_INT >= 31 && network != null) {
                val nc = cm?.getNetworkCapabilities(network)
                val info = nc?.transportInfo as? WifiInfo
                ssid = cleanSsid(info?.ssid)
                bssid = info?.bssid?.lowercase()
            } else {
                // [FIX] 구버전: WifiManager.connectionInfo 사용
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val info = wm.connectionInfo
                ssid = cleanSsid(info?.ssid)
                bssid = info?.bssid?.lowercase()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "evaluate() get ssid/bssid failed", t)
        }

        val trusted = (ssid != null && ssid in TRUSTED_SSIDS) ||
                (bssid != null && bssid in TRUSTED_BSSIDS)

        TriggerGate.setTrustedWifi(trusted)
        Log.d(TAG, "ssid=$ssid bssid=$bssid -> trusted=$trusted")

        if (trusted) {
            // [FIX] Wi-Fi만으로도 바로 선택창 띄우는 특례 경로
            TriggerGate.maybeShow(ctx, "WIFI")
        }
    }

    // [FIX] "<unknown ssid>" 처리 + 따옴표 제거
    private fun cleanSsid(raw: String?): String? {
        if (raw == null) return null
        if (raw == "<unknown ssid>") return null
        return raw.removePrefix("\"").removeSuffix("\"")
    }
}

// app/src/main/java/com/example/camerax_mlkit/BootCompletedReceiver.kt
package com.example.camerax_mlkit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.camerax_mlkit.geofence.GeofenceRegistrar

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.d("BootCompletedReceiver", "onReceive: ${intent.action}")

        // 1) 포그라운드 서비스 기동(비콘/Wi-Fi 감시)
        BeaconForegroundService.start(context)

        // 2) [중요] 부팅 후 지오펜스 재등록
        //    → 부팅하면 시스템이 기존 지오펜스를 잃기 때문에 항상 재등록해야 합니다.
        GeofenceRegistrar.registerDefaultZones(context)   // ← [ADD]
    }
}


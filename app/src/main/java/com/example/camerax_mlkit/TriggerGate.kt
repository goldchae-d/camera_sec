package com.example.camerax_mlkit

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner

object TriggerGate {

    // ── [1] 언제 뜰지 정책 선택 ─────────────────────────────────────────
    // 필요에 따라 바꿔쓰세요.
    enum class Policy { GEO_AND_BEACON, GEO_ONLY, BEACON_ONLY, GEO_OR_BEACON }

    private const val TAG = "TriggerGate"

    // 👇 현재 요구사항: "지오펜스 안 + 비콘 근접 시" 표시
    private val POLICY = Policy.GEO_AND_BEACON
    // 만약 "지오펜스 안이면 무조건" 원하면 -> Policy.GEO_ONLY 로 바꾸기

    // ── [2] 상태 플래그 ───────────────────────────────────────────────
    @Volatile
    private var onTrustedWifi: Boolean = false

    @Volatile
    private var inGeofence: Boolean = false

    @Volatile
    private var nearBeacon: Boolean = false

    // ── [3] 디바운스/타이머 ───────────────────────────────────────────
    private var lastShownAt = 0L
    private const val COOLDOWN_MS = 3_000L            // 연속 표시 방지
    private const val BEACON_NEAR_TIMEOUT_MS = 15_000L // 근접 유지 시간

    private val mainHandler = Handler(Looper.getMainLooper())
    private var beaconTimeout: Runnable? = null

    // ── [4] 외부에서 호출되는 엔트리 포인트들 ─────────────────────────
    fun onGeofenceChanged(context: Context, inside: Boolean) {
        inGeofence = inside
        if (!inside) nearBeacon = false // 영역 이탈 시 근접 플래그 리셋(선택)
        Log.d(TAG, "onGeofenceChanged → geo=$inGeofence, beacon=$nearBeacon")
        maybeShow(context)
    }

    fun onBeaconNear(context: Context) {
        nearBeacon = true
        beaconTimeout?.let { mainHandler.removeCallbacks(it) }
        beaconTimeout = Runnable {
            nearBeacon = false
            Log.d(TAG, "Beacon timeout -> false")
        }
        mainHandler.postDelayed(beaconTimeout!!, BEACON_NEAR_TIMEOUT_MS)

        Log.d(TAG, "onBeaconNear → geo=$inGeofence, beacon=$nearBeacon")
        maybeShow(context)
    }

    /**
     * 카메라 화면(앱)이 포그라운드로 돌아왔을 때 MainActivity.onResume() 등에서 호출.
     * 지오/비콘 조건이 이미 충족돼 있었다면 즉시 다시 평가해서 UI를 띄움.
     */
    fun onAppResumed(context: Context) {
        Log.d(TAG, "onAppResumed → geo=$inGeofence, beacon=$nearBeacon")
        maybeShow(context)
    }

    fun setTrustedWifi(on: Boolean) {
        onTrustedWifi = on
        Log.d("TriggerGate", "WiFi gate -> $on")
    }

    fun setGeofence(inZone: Boolean) {
        inGeofence = inZone
    }

    fun setBeacon(near: Boolean) {
        nearBeacon = near
    }

    fun maybeShow(ctx: Context, reason: String) {
        Log.d(
            "TriggerGate",
            "maybeShow: wifi=$onTrustedWifi geo=$inGeofence beacon=$nearBeacon reason=$reason"
        )
        val now = System.currentTimeMillis()
        if (now - lastShownAt < COOLDOWN_MS) return

        // ✅ Wi-Fi만으로도 동일 팝업 허용
        if (onTrustedWifi || (inGeofence && nearBeacon)) {
            lastShownAt = now
            val i = Intent(ctx, PaymentPromptActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("extra_title", "결제 안내")
                putExtra("extra_message", "결제 방법을 선택하세요")
                putExtra("extra_trigger", reason)
            }
            ctx.startActivity(i)

        }
    }



    // ── [5] 정책 평가 + 표시 ──────────────────────────────────────────
    @Synchronized
    private fun maybeShow(context: Context) {
        val now = SystemClock.elapsedRealtime()

        val allowByPolicy = when (POLICY) {
            Policy.GEO_AND_BEACON -> inGeofence && nearBeacon
            Policy.GEO_ONLY       -> inGeofence
            Policy.BEACON_ONLY    -> nearBeacon
            Policy.GEO_OR_BEACON  -> inGeofence || nearBeacon
        }

        if (!allowByPolicy) {
            Log.d(TAG, "NO popup (policy fail): policy=$POLICY geo=$inGeofence beacon=$nearBeacon")
            return
        }

        if (now - lastShownAt <= COOLDOWN_MS) {
            Log.d(TAG, "NO popup (cooldown): dt=${now - lastShownAt}ms")
            return
        }

        // 포그라운드에서만 직접 Activity 띄움(백그라운드는 서비스 알림 경로)
        val isForeground = ProcessLifecycleOwner.get()
            .lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

        // maybeShow(context, reason?) 내부의 백그라운드 분기
        if (!isForeground) {
            val reasonLabel = "POLICY"   // 필요하면 "GEO_AND_BEACON" 등으로 바꿔도 OK
            Log.d(TAG, "BG – full-screen prompt via service ($reasonLabel)")
            BeaconForegroundService.showFullScreenPrompt(context, reasonLabel)
            return
        }

        // 표시!
        lastShownAt = now
        Log.d(TAG, "SHOW PaymentPromptActivity (policy=$POLICY)")
        val i = Intent(context, PaymentPromptActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        context.startActivity(i)
    }



    // ── [6] (선택) 현재 상태 조회용 ─────────────────────────────────────
    fun isInGeofence() = inGeofence
    fun isNearBeacon() = nearBeacon
}
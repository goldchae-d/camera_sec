package com.example.camerax_mlkit

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.UUID                                  // [FIX] iBeacon UUID 사용 시 필요

class BeaconForegroundService : Service() {            // [FIX] Service 클래스 시작

    companion object {                                 // [OK] 정적 상수/함수만 둡니다
        private const val CH_SCAN = "beacon_scan"        // 진행중(LOW)
        private const val CH_FULL = "beacon_fullscreen"  // 풀스크린(HIGH)
        private const val FG_ID = 1000                   // startForeground() 알림 ID

        fun start(ctx: Context) {
            val i = Intent(ctx, BeaconForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, BeaconForegroundService::class.java))
        }

        // 백그라운드에서 풀스크린 알림으로 깨우는 진입점 (정적)
        fun showFullScreenPrompt(ctx: Context, reason: String) {
            val app = ctx.applicationContext

            val wake = Intent(app, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
                putExtra("EXTRA_AUTO_PROMPT", true)      // 메인에서 바텀시트 자동 호출
                putExtra("EXTRA_WAKE_REASON", reason)
            }

            val fullPi = PendingIntent.getActivity(
                app, 2001, wake,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val n = NotificationCompat.Builder(app, CH_FULL)     // [FIX] .build()까지 생성
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("안전 결제 안내")
                .setContentText("조건 충족: $reason")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(fullPi, true)
                .setAutoCancel(true)
                .build()

            // [FIX] Android 13+ 알림 권한 체크 + SecurityException 보호
            val nm = NotificationManagerCompat.from(app)
            if (Build.VERSION.SDK_INT < 33 || nm.areNotificationsEnabled()) {
                try { nm.notify(9001, n) } catch (_: SecurityException) {}
            }
        }
    }

    // ───────────────────────────────── 클래스(인스턴스) 영역 ─────────────────────────────────

    private lateinit var monitor: BeaconMonitor          // [FIX] 여기(클래스)로 이동

    // 블루투스 ON 이벤트에서 모니터 재시작
    private val btReceiver = object : BroadcastReceiver() {   // [FIX] onCreate/onDestroy 넣지 말 것!
        override fun onReceive(context: Context, intent: Intent) {
            if (BluetoothAdapter.ACTION_STATE_CHANGED == intent.action) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_ON) {
                    try {
                        if (::monitor.isInitialized) {
                            monitor.stop()
                            monitor.start()
                        }
                    } catch (_: Exception) { /* ignore */ }
                }
            }
        }
    }

    // [FIX] 반드시 Service 클래스 "안"에 있어야 하는 override 3종
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()

        ensureChannels()           // [FIX] 알림 채널 생성
        startAsForeground()        // [FIX] 포그라운드 고정

        registerReceiver(btReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))

        // 앱이 꺼져 있어도 Wi-Fi 감지 동작
        WifiTrigger.start(applicationContext)

        // [FIX] BeaconMonitor 생성자 파라미터 'onNear' 필수 → 람다 전달
        //  - iBeacon UUID / 임계값은 프로젝트 값에 맞게 조정
        monitor = BeaconMonitor(
            context = applicationContext,
            targetNamePrefix = null,
            targetServiceUuid = null,
            ibeaconUuid = UUID.fromString("74278BDA-B644-4520-8F0C-720EAF059935"), // 예시
            rssiThreshold = -90,
            minTriggerIntervalMs = 5_000L,
            exitTimeoutMs = 15_000L,
            onNear = { TriggerGate.onBeaconNear(applicationContext) },   // [중요]
            onFar  = { TriggerGate.setBeacon(false) }                    // [선택]
        )
        monitor.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(btReceiver) } catch (_: Exception) {}
        if (::monitor.isInitialized) {
            try { monitor.stop() } catch (_: Exception) {}
        }
        WifiTrigger.stop()
    }

    /** 진행중 포그라운드 알림으로 서비스 고정 */
    private fun startAsForeground() {
        val n = buildOngoingNotification()
        startForeground(FG_ID, n)
    }

    /** 알림 채널 생성 (LOW: 스캔 진행중, HIGH: 풀스크린) */
    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val scan = NotificationChannel(CH_SCAN, "Beacon scanning", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(scan)
            val full = NotificationChannel(CH_FULL, "Payment prompt", NotificationManager.IMPORTANCE_HIGH)
                .apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC }
            nm.createNotificationChannel(full)
        }
    }

    /** 진행중 알림 (클릭 시 바텀시트 Activity로 진입) */
    private fun buildOngoingNotification(): Notification {
        val contentPI = PendingIntent.getActivity(
            this, 1,
            Intent(this, PaymentPromptActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CH_SCAN)   // 진행중은 LOW 채널
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("비콘 감지 준비")
            .setContentText("근처 매장 감지 중…")
            .setOngoing(true)
            .setContentIntent(contentPI)
            .build()
    }

    // (옵션) 서비스가 직접 호출하고 싶을 때 사용 가능 — TriggerGate가 백그라운드면 자동으로 풀스크린 알림을 씁니다.
    private fun onTriggerFromBackground(reason: String) {
        showFullScreenPrompt(this, reason)
    }

    @SuppressLint("MissingPermission")
    private fun safeNotify(n: Notification) {              // [FIX] 파일에 '한 번만' 존재
        val nm = NotificationManagerCompat.from(this)
        if (Build.VERSION.SDK_INT < 33 || nm.areNotificationsEnabled()) {
            try { nm.notify(2001, n) } catch (_: SecurityException) {}
        }
    }
}

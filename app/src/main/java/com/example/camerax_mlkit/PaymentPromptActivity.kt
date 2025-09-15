package com.example.camerax_mlkit

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

class PaymentPromptActivity : AppCompatActivity() {

    companion object {
        // TriggerGate에서 넣어주는 키와 동일하게 유지
        const val EXTRA_TITLE   = "extra_title"
        const val EXTRA_MESSAGE = "extra_message"
        const val EXTRA_TRIGGER = "extra_trigger"
    }

    // 바텀시트 중복생성 방지용
    private var dialog: BottomSheetDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 잠금 화면 위 표시/화면 켜기 (매니페스트에도 넣었지만 코드에서도 보강)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        // 👇 TriggerGate에서 putExtra로 전달한 값 꺼내오기
        val title   = intent.getStringExtra(EXTRA_TITLE)   ?: "사장님 결제 안내"
        val message = intent.getStringExtra(EXTRA_MESSAGE) ?: "결제 방법을 선택하세요"
        val trigger = intent.getStringExtra(EXTRA_TRIGGER) ?: "UNKNOWN"

        Log.d("PaymentPromptActivity", "title=$title, message=$message, trigger=$trigger")

        // 액티비티 진입 시마다 즉시 바텀시트 표시
        showOrExpandPayChooser(title, message, trigger)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // SINGLE_TOP으로 재호출될 때도 최신 값으로 갱신
        val title   = intent?.getStringExtra(EXTRA_TITLE)   ?: "사장님 결제 안내"
        val message = intent?.getStringExtra(EXTRA_MESSAGE) ?: "결제 방법을 선택하세요"
        val trigger = intent?.getStringExtra(EXTRA_TRIGGER) ?: "UNKNOWN"
        showOrExpandPayChooser(title, message, trigger)
    }

    private fun showOrExpandPayChooser(title: String, message: String, trigger: String) {
        // 이미 떠있으면 텍스트만 갱신하고 확장
        dialog?.let { existing ->
            existing.findViewById<TextView>(R.id.tvTitle)?.text = title
            existing.findViewById<TextView>(R.id.tvMessage)?.text = message
            val sheet = existing.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (sheet != null) {
                BottomSheetBehavior.from(sheet).state = BottomSheetBehavior.STATE_EXPANDED
            }
            return
        }

        // 새로 생성
        val d = BottomSheetDialog(this)
        val v = layoutInflater.inflate(R.layout.dialog_pay_chooser, null, false)
        d.setContentView(v)
        d.setDismissWithAnimation(true)
        d.setOnShowListener {
            val sheet = d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.let { BottomSheetBehavior.from(it).state = BottomSheetBehavior.STATE_EXPANDED }
        }

        // 제목/메시지 표시 (dialog_pay_chooser.xml 안에 TextView 필요: tvTitle, tvMessage)
        v.findViewById<TextView>(R.id.tvTitle)?.text = title
        v.findViewById<TextView>(R.id.tvMessage)?.text = message
        Log.d("PaymentPromptActivity", "trigger=$trigger")

        // 버튼 액션
        v.findViewById<View>(R.id.btnAccountQr).setOnClickListener {
            d.dismiss(); openAccountQr(); finish()
        }
        v.findViewById<View>(R.id.btnInApp).setOnClickListener {
            d.dismiss(); openInAppScanner(); finish()
        }
        v.findViewById<View>(R.id.btnKakao).setOnClickListener {
            d.dismiss(); openKakaoPay(); finish()
        }
        v.findViewById<View>(R.id.btnNaver).setOnClickListener {
            d.dismiss(); openNaverPay(); finish()
        }

        d.setOnCancelListener { finish() }
        d.show()
        dialog = d
    }

    private fun openAccountQr() {
        startActivity(Intent(this, AccountQrActivity::class.java))
    }

    private fun openInAppScanner() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("openScanner", true)
        )
    }

    private fun openKakaoPay() {
        val pkgKakaoPay = "com.kakaopay.app"
        val pkgKakaoTalk = "com.kakao.talk"
        val tryUris = listOf(
            "kakaotalk://kakaopay/qr",
            "kakaotalk://kakaopay/home"
        )
        for (u in tryUris) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, u.toUri()))
                return
            } catch (_: Exception) {}
        }
        if (launchPackage(pkgKakaoPay)) return
        if (launchPackage(pkgKakaoTalk)) return
        openStoreOrWeb(pkgKakaoPay, "카카오페이")
    }

    private fun openNaverPay() {
        val qrScheme = "naversearchapp://search?qmenu=qrcode&version=1"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, qrScheme.toUri()))
            return
        } catch (_: Exception) {}

        val naverQrHome = "https%3A%2F%2Fm.pay.naver.com%2Fqr%2Fhome"
        val inApp = "naversearchapp://inappbrowser?url=$naverQrHome&target=inpage&version=6"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, inApp.toUri()))
            return
        } catch (_: Exception) {}

        val pkgNaver = "com.nhn.android.search"
        if (launchPackage(pkgNaver)) return
        openStoreOrWeb(pkgNaver, "네이버")
    }

    private fun launchPackage(packageName: String): Boolean {
        return try {
            val launch = packageManager.getLaunchIntentForPackage(packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                true
            } else false
        } catch (_: Exception) { false }
    }

    private fun openStoreOrWeb(packageName: String, storeQuery: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=$packageName".toUri()))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$packageName".toUri()))
            } catch (_: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, "market://search?q=$storeQuery".toUri()))
            }
        }
    }

    override fun onDestroy() {
        dialog?.setOnShowListener(null)
        dialog?.setOnCancelListener(null)
        dialog = null
        super.onDestroy()
    }
}

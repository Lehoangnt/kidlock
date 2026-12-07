package com.kidlock.parentchild

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat

class TimerForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "kidlock_timer_channel"
        const val NOTIF_ID = 1001
        const val ACTION_TICK = "com.kidlock.parentchild.ACTION_TICK"
        const val ACTION_LOCKED = "com.kidlock.parentchild.ACTION_LOCKED"
        const val ACTION_CYCLE_CHALLENGE = "com.kidlock.parentchild.ACTION_CYCLE_CHALLENGE"
        const val ACTION_SCREEN_WAKE_CHALLENGE = "com.kidlock.parentchild.ACTION_SCREEN_WAKE_CHALLENGE"
        const val ACTION_SYNC_OVERLAY = "com.kidlock.parentchild.ACTION_SYNC_OVERLAY"
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var syncManager: SyncStateManager
    private lateinit var overlayController: LockScreenOverlayController
    private var tickCounter = 0

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    if (syncManager.lockOnScreenWake) {
                        syncManager.overlayChallengeActive = true
                        syncManager.addEvent(
                            "Bật màn hình điện thoại -> Yêu cầu trả lời câu hỏi để mở khóa",
                            "SCREEN_WAKE_LOCK",
                            pushCloud = true
                        )
                        overlayController.showOrUpdate()
                        sendBroadcast(Intent(ACTION_SCREEN_WAKE_CHALLENGE).setPackage(packageName))
                    } else if (!syncManager.isUnlocked) {
                        overlayController.showOrUpdate()
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    syncManager.lastUpdatedEpochMs = System.currentTimeMillis()
                    if (syncManager.firebaseDbUrl.isNotBlank()) {
                        syncManager.pushToCloud()
                    }
                }
            }
        }
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            if (syncManager.remainingSeconds > 0 && !syncManager.awaitingCycleChallenge && !syncManager.overlayChallengeActive) {
                syncManager.remainingSeconds = syncManager.remainingSeconds - 1
                syncManager.usedTodaySeconds = syncManager.usedTodaySeconds + 1
                syncManager.cycleUsedSeconds = syncManager.cycleUsedSeconds + 1
                syncManager.lastUpdatedEpochMs = System.currentTimeMillis()
                tickCounter += 1

                val cycleLimitSec = syncManager.cycleIntervalMinutes * 60
                val rem = syncManager.remainingSeconds

                if (syncManager.cycleUsedSeconds >= cycleLimitSec && rem > 0) {
                    syncManager.awaitingCycleChallenge = true
                    syncManager.overlayChallengeActive = true
                    syncManager.addEvent(
                        "Đã dùng đủ ${syncManager.cycleIntervalMinutes} phút chu kỳ — Yêu cầu làm bài toán để chơi tiếp +${syncManager.extensionStepMinutes} phút",
                        "CYCLE_CHALLENGE",
                        pushCloud = true
                    )
                    updateNotification("Đã đủ ${syncManager.cycleIntervalMinutes} phút — Giải bài toán để chơi tiếp")
                    overlayController.showOrUpdate(forceQuestions = 1, forceRewardMinutes = syncManager.extensionStepMinutes)
                    sendBroadcast(Intent(ACTION_CYCLE_CHALLENGE).setPackage(packageName))
                } else if (rem == 0) {
                    syncManager.cycleUsedSeconds = 0
                    syncManager.awaitingCycleChallenge = false
                    syncManager.overlayChallengeActive = true
                    syncManager.addEvent("Hết giờ sử dụng — Máy Con đã tự động khóa lại", "LOCK", pushCloud = true)
                    updateNotification("Hết giờ! Máy đã tự động khóa lại")
                    overlayController.showOrUpdate()
                    sendBroadcast(Intent(ACTION_LOCKED).setPackage(packageName))
                } else {
                    updateNotification("Đang mở khóa — Còn ${formatMmSs(rem)} (Chu kỳ ${syncManager.cycleUsedSeconds / 60}/${syncManager.cycleIntervalMinutes}p)")
                    if (syncManager.firebaseDbUrl.isNotBlank() && tickCounter % 10 == 0) {
                        syncManager.pushToCloud()
                    }
                    sendBroadcast(Intent(ACTION_TICK).setPackage(packageName))
                }
            } else if (!syncManager.isUnlocked && overlayController.canShowOverlay()) {
                overlayController.showOrUpdate()
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        syncManager = SyncStateManager(this)
        overlayController = LockScreenOverlayController(this, syncManager) {
            sendBroadcast(Intent(ACTION_SYNC_OVERLAY).setPackage(packageName))
        }
        createChannel()
        startForeground(NOTIF_ID, buildNotification("KidLock đang giám sát màn hình & thời gian"))
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(screenReceiver, filter)
        handler.postDelayed(tickerRunnable, 1000L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SYNC_OVERLAY -> {
                if (syncManager.isUnlocked) {
                    overlayController.hide()
                } else {
                    overlayController.showOrUpdate()
                }
            }
        }
        val rem = syncManager.remainingSeconds
        updateNotification(
            when {
                syncManager.overlayChallengeActive -> "Đang khóa màn hình — Trả lời câu hỏi để mở"
                syncManager.awaitingCycleChallenge -> "Cần giải bài toán để tiếp tục sử dụng"
                rem > 0 -> "Đang mở khóa — Còn ${formatMmSs(rem)}"
                else -> "Đang khóa — Hoàn thành bài toán để mở khóa"
            }
        )
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickerRunnable)
        overlayController.hide()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "KidLock Giám Sát Thời Gian",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("KidLock")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    private fun formatMmSs(totalSec: Int): String {
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format("%02d:%02d", m, s)
    }
}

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
        const val ALERT_CHANNEL_ID = "kidlock_parent_alerts"
        const val NOTIF_ID = 1001
        private const val ALERT_NOTIF_BASE_ID = 2000
        private var alertSeq = 0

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
    private var isPollingCloud = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    if (syncManager.role == "CHILD" && syncManager.lockOnScreenWake) {
                        syncManager.overlayChallengeActive = true
                        syncManager.addEvent(
                            "Bật màn hình điện thoại -> Yêu cầu trả lời câu hỏi để mở khóa",
                            "SCREEN_WAKE_LOCK",
                            pushCloud = true
                        )
                        overlayController.showOrUpdate()
                        sendBroadcast(Intent(ACTION_SCREEN_WAKE_CHALLENGE).setPackage(packageName))
                    } else if (syncManager.role == "CHILD" && !syncManager.isUnlocked) {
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
            tickCounter += 1

            if (syncManager.role == "CHILD") {
                if (syncManager.remainingSeconds > 0 && !syncManager.awaitingCycleChallenge && !syncManager.overlayChallengeActive) {
                    syncManager.remainingSeconds = syncManager.remainingSeconds - 1
                    syncManager.usedTodaySeconds = syncManager.usedTodaySeconds + 1
                    syncManager.cycleUsedSeconds = syncManager.cycleUsedSeconds + 1
                    syncManager.lastUpdatedEpochMs = System.currentTimeMillis()

                    val cycleLimitSec = syncManager.cycleIntervalMinutes * 60
                    val rem = syncManager.remainingSeconds

                    if (syncManager.cycleUsedSeconds >= cycleLimitSec && rem > 0) {
                        syncManager.awaitingCycleChallenge = true
                        syncManager.overlayChallengeActive = true
                        syncManager.addEvent(
                            "Đã dùng đủ ${syncManager.cycleIntervalMinutes} phút chu kỳ — Yêu cầu làm bài để chơi tiếp +${syncManager.extensionStepMinutes} phút",
                            "CYCLE_CHALLENGE",
                            pushCloud = true
                        )
                        updateNotification("Đã đủ ${syncManager.cycleIntervalMinutes} phút — Giải bài để chơi tiếp")
                        overlayController.showOrUpdate(
                            forceQuestions = 1,
                            forceRewardMinutes = syncManager.extensionStepMinutes
                        )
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
            } else {
                // Vai trò PARENT: ẩn overlay nếu lỡ bật và cập nhật trạng thái giám sát
                overlayController.hide()
                val rem = syncManager.remainingSeconds
                updateNotification(
                    if (rem > 0) "Phụ huynh • Phòng ${syncManager.roomCode} • Máy Con còn ${formatMmSs(rem)}"
                    else "Phụ huynh • Phòng ${syncManager.roomCode} • Máy Con đang khóa"
                )
            }

            // Tự động kéo trạng thái chạy ngầm mỗi 10 giây khi có cấu hình Firebase
            if (syncManager.firebaseDbUrl.isNotBlank() && tickCounter % 10 == 0 && !isPollingCloud) {
                isPollingCloud = true
                syncManager.pullFromCloud { ok, changed, _ ->
                    isPollingCloud = false
                    if (ok) {
                        val pendingEvent = syncManager.consumeUnnotifiedRemoteEventForParent()
                        if (pendingEvent != null) {
                            showParentAlertNotification(pendingEvent)
                        }
                        if (changed) {
                            if (syncManager.role == "CHILD") {
                                if (syncManager.isUnlocked) overlayController.hide()
                                else overlayController.showOrUpdate()
                            }
                            sendBroadcast(Intent(ACTION_SYNC_OVERLAY).setPackage(packageName))
                        }
                    }
                }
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
        createChannels()
        startForeground(NOTIF_ID, buildForegroundNotification("KidLock đang giám sát màn hình & thời gian"))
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
                if (syncManager.role != "CHILD" || syncManager.isUnlocked) {
                    overlayController.hide()
                } else {
                    overlayController.showOrUpdate()
                }
            }
        }
        val rem = syncManager.remainingSeconds
        updateNotification(
            when {
                syncManager.role == "PARENT" -> "Phụ huynh • Phòng ${syncManager.roomCode} đang theo dõi"
                syncManager.overlayChallengeActive -> "Đang khóa màn hình — Trả lời câu hỏi để mở"
                syncManager.awaitingCycleChallenge -> "Cần giải bài để tiếp tục sử dụng"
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

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val fgChannel = NotificationChannel(
                CHANNEL_ID,
                "KidLock Giám Sát Thời Gian",
                NotificationManager.IMPORTANCE_LOW
            )
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "KidLock Thông Báo Phụ Huynh",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Thông báo trạng thái khóa/mở khóa và làm bài của máy Con"
                enableVibration(true)
            }
            nm.createNotificationChannel(fgChannel)
            nm.createNotificationChannel(alertChannel)
        }
    }

    private fun buildForegroundNotification(text: String): Notification {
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

    private fun showParentAlertNotification(event: EventLogItem) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = when (event.type) {
            "UNLOCK", "CYCLE_EXTEND" -> "KidLock • Máy Con đã mở khóa / gia hạn"
            "LOCK", "PARENT_LOCK", "SCREEN_WAKE_LOCK", "CYCLE_CHALLENGE" -> "KidLock • Máy Con đang khóa / chờ làm bài"
            "PENALTY" -> "KidLock • Máy Con làm sai bài"
            else -> "KidLock • Cập nhật từ máy Con"
        }
        val notif = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText("${event.timestamp} — ${event.message}")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${event.timestamp} — ${event.message}"))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        alertSeq = (alertSeq + 1) % 50
        nm.notify(ALERT_NOTIF_BASE_ID + alertSeq, notif)
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildForegroundNotification(text))
    }

    private fun formatMmSs(totalSec: Int): String {
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format("%02d:%02d", m, s)
    }
}
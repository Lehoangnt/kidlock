package com.kidlock.parentchild

import android.app.AppOpsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kidlock.parentchild.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var syncManager: SyncStateManager
    private lateinit var currentProblem: MathProblem

    private var questionsRemaining: Int = 10
    private var totalQuestionsInBatch: Int = 10
    private var rewardMinutes: Int = 15
    private val uiHandler = Handler(Looper.getMainLooper())
    private var pollTick = 0

    private val timerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshUi()
        }
    }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshUi()
            pollTick += 1
            if (syncManager.firebaseDbUrl.isNotBlank() && pollTick % 5 == 0) {
                syncManager.pullFromCloud { ok, changed, _ ->
                    if (ok && changed) {
                        runOnUiThread {
                            syncOverlayWithService()
                            refreshUi()
                        }
                    }
                }
            }
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        syncManager = SyncStateManager(this)
        totalQuestionsInBatch = syncManager.requiredQuestions.coerceAtLeast(10)
        questionsRemaining = totalQuestionsInBatch
        rewardMinutes = if (syncManager.awaitingCycleChallenge) syncManager.extensionStepMinutes else 15

        binding.etRoomCode.setText(syncManager.roomCode)
        binding.etFirebaseUrl.setText(syncManager.firebaseDbUrl)
        binding.etNewPin.setText(syncManager.parentPin)
        binding.etCycleMinutes.setText(syncManager.cycleIntervalMinutes.toString())
        binding.etStepMinutes.setText(syncManager.extensionStepMinutes.toString())
        binding.swLockOnWake.isChecked = syncManager.lockOnScreenWake
        binding.swLockOnExit.isChecked = syncManager.lockOnExit

        MathGrade7PlusEngine.resetSession()
        loadNextProblem()
        setupListeners()
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(TimerForegroundService.ACTION_TICK)
            addAction(TimerForegroundService.ACTION_LOCKED)
            addAction(TimerForegroundService.ACTION_CYCLE_CHALLENGE)
            addAction(TimerForegroundService.ACTION_SCREEN_WAKE_CHALLENGE)
            addAction(TimerForegroundService.ACTION_SYNC_OVERLAY)
        }
        ContextCompat.registerReceiver(
            this, timerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        startTimerServiceIfNeeded()
        if (syncManager.firebaseDbUrl.isNotBlank()) {
            syncManager.pullFromCloud { ok, changed, _ ->
                if (ok && changed) {
                    runOnUiThread {
                        syncOverlayWithService()
                        refreshUi()
                    }
                }
            }
        }
        uiHandler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(timerReceiver)
        uiHandler.removeCallbacks(refreshRunnable)
    }

    override fun onStop() {
        super.onStop()
        if (syncManager.lockOnExit && syncManager.role == "CHILD" && !syncManager.isUnlocked) {
            if (Settings.canDrawOverlays(this)) {
                syncManager.overlayChallengeActive = true
                syncOverlayWithService()
            }
        }
    }

    private fun startTimerServiceIfNeeded() {
        val intent = Intent(this, TimerForegroundService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun syncOverlayWithService() {
        val intent = Intent(this, TimerForegroundService::class.java).apply {
            action = TimerForegroundService.ACTION_SYNC_OVERLAY
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun loadNextProblem() {
        val stepIndex = (totalQuestionsInBatch - questionsRemaining).coerceAtLeast(0)
        currentProblem = MathGrade7PlusEngine.nextProblem(
            stepIndex = stepIndex,
            streakWrong = syncManager.wrongStreak,
            cycleIndex = syncManager.extensionCycleCount
        )
        binding.tvQuestion.text = currentProblem.question
        binding.etAnswer.text?.clear()
        val modeLabel = if (syncManager.awaitingCycleChallenge) {
            "Đủ ${syncManager.cycleIntervalMinutes}p chu kỳ — Còn $questionsRemaining câu (+$rewardMinutes phút)"
        } else {
            "Mở khóa — Còn $questionsRemaining câu (Toán 7 NC & Anh 7, không trùng)"
        }
        binding.tvProgressInfo.text = "$modeLabel • Sai: +1 câu & +5 phút"
    }

    private fun setupListeners() {
        binding.btnRoleChild.setOnClickListener {
            syncManager.role = "CHILD"
            refreshUi()
        }

        binding.btnRoleParent.setOnClickListener {
            showPinDialog {
                syncManager.role = "PARENT"
                refreshUi()
            }
        }

        binding.btnArmScreenLock.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Hãy cấp quyền Đè màn hình (Overlay) trước", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
                return@setOnClickListener
            }
            syncManager.role = "CHILD"
            syncManager.lockOnScreenWake = true
            syncManager.overlayChallengeActive = true
            totalQuestionsInBatch = syncManager.requiredQuestions.coerceAtLeast(10)
            questionsRemaining = totalQuestionsInBatch
            MathGrade7PlusEngine.resetSession()
            syncManager.addEvent(
                "Đã bật chế độ khóa màn hình — Cần giải $questionsRemaining câu Toán 7 NC & Anh 7",
                "ARM_SCREEN_LOCK",
                pushCloud = true
            )
            loadNextProblem()
            syncOverlayWithService()
            refreshUi()
            Toast.makeText(this, "Đã bật khóa màn hình. Tắt màn hình rồi bật lại để kiểm tra.", Toast.LENGTH_LONG).show()
        }

        binding.btnTriggerCycleNow.setOnClickListener {
            syncManager.awaitingCycleChallenge = true
            syncManager.overlayChallengeActive = true
            totalQuestionsInBatch = 10
            questionsRemaining = 10
            rewardMinutes = syncManager.extensionStepMinutes
            MathGrade7PlusEngine.resetSession()
            syncManager.addEvent(
                "Kích hoạt mốc chu kỳ ${syncManager.cycleIntervalMinutes}p — Cần làm 10 câu để chơi tiếp +${syncManager.extensionStepMinutes}p",
                "CYCLE_CHALLENGE",
                pushCloud = true
            )
            loadNextProblem()
            syncOverlayWithService()
            refreshUi()
        }

        binding.btnDeclineAndLock.setOnClickListener {
            syncManager.awaitingCycleChallenge = false
            syncManager.remainingSeconds = 0
            syncManager.cycleUsedSeconds = 0
            syncManager.overlayChallengeActive = true
            syncManager.addEvent(
                "Con không làm bài tập tiếp chu kỳ — Máy đã khóa lại hoàn toàn",
                "LOCK",
                pushCloud = true
            )
            totalQuestionsInBatch = syncManager.requiredQuestions.coerceAtLeast(10)
            questionsRemaining = totalQuestionsInBatch
            rewardMinutes = 15
            MathGrade7PlusEngine.resetSession()
            loadNextProblem()
            syncOverlayWithService()
            refreshUi()
        }

        binding.btnSubmitAnswer.setOnClickListener {
            val userAns = binding.etAnswer.text?.toString().orEmpty()
            if (userAns.isBlank()) {
                Toast.makeText(this, "Nhập đáp án trước khi kiểm tra", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            binding.tvAgentStatus.text = "Agent đang kiểm tra bài làm..."
            binding.btnSubmitAnswer.isEnabled = false

            uiHandler.postDelayed({
                binding.btnSubmitAnswer.isEnabled = true
                val isCorrect = MathGrade7PlusEngine.checkAnswer(currentProblem, userAns)
                if (isCorrect) {
                    syncManager.wrongStreak = 0
                    questionsRemaining -= 1
                    binding.tvAgentStatus.text = "Agent: Đáp án chính xác (${currentProblem.subject})!"
                    if (questionsRemaining <= 0) {
                        val wasCycle = syncManager.awaitingCycleChallenge
                        val addedSec = rewardMinutes * 60
                        syncManager.remainingSeconds = syncManager.remainingSeconds + addedSec
                        syncManager.overlayChallengeActive = false
                        if (wasCycle) {
                            syncManager.awaitingCycleChallenge = false
                            syncManager.cycleUsedSeconds = 0
                            syncManager.extensionCycleCount = syncManager.extensionCycleCount + 1
                            syncManager.addEvent(
                                "Con giải xong 10 câu chu kỳ & được chơi tiếp +$rewardMinutes phút (Lần ${syncManager.extensionCycleCount})",
                                "CYCLE_EXTEND",
                                pushCloud = true
                            )
                        } else {
                            syncManager.addEvent(
                                "Con hoàn thành đủ câu Toán 7 NC & Anh 7 & mở khóa +$rewardMinutes phút",
                                "UNLOCK",
                                pushCloud = true
                            )
                        }
                        totalQuestionsInBatch = syncManager.requiredQuestions.coerceAtLeast(10)
                        questionsRemaining = totalQuestionsInBatch
                        rewardMinutes = if (syncManager.awaitingCycleChallenge) syncManager.extensionStepMinutes else 15
                        MathGrade7PlusEngine.resetSession()
                        loadNextProblem()
                        syncOverlayWithService()
                    } else {
                        loadNextProblem()
                    }
                } else {
                    syncManager.wrongStreak = syncManager.wrongStreak + 1
                    questionsRemaining += 1
                    rewardMinutes += 5
                    binding.tvAgentStatus.text =
                        "Agent: Sai! Đáp án đúng là ${currentProblem.displayAnswer}. Cộng thêm 1 câu & +5 phút."
                    syncManager.addEvent(
                        "Con làm sai (${currentProblem.topic}) -> +1 câu, tổng thưởng +$rewardMinutes phút",
                        "PENALTY",
                        pushCloud = true
                    )
                    loadNextProblem()
                }
                refreshUi()
            }, 450L)
        }

        binding.btnFastForwardLock.setOnClickListener {
            syncManager.remainingSeconds = 0
            syncManager.cycleUsedSeconds = 0
            syncManager.awaitingCycleChallenge = false
            syncManager.overlayChallengeActive = true
            syncManager.addEvent("Tua hết giờ — Máy Con đã tự động khóa lại", "LOCK", pushCloud = true)
            syncOverlayWithService()
            refreshUi()
        }

        binding.btnGrant15m.setOnClickListener {
            syncManager.remainingSeconds = syncManager.remainingSeconds + 15 * 60
            syncManager.awaitingCycleChallenge = false
            syncManager.overlayChallengeActive = false
            syncManager.addEvent("Bố Mẹ duyệt thêm +15 phút cho máy Con", "PARENT_APPROVE", pushCloud = true)
            syncOverlayWithService()
            refreshUi()
        }

        binding.btnLockNow.setOnClickListener {
            syncManager.remainingSeconds = 0
            syncManager.cycleUsedSeconds = 0
            syncManager.awaitingCycleChallenge = false
            syncManager.overlayChallengeActive = true
            syncManager.addEvent("Bố Mẹ khóa máy Con ngay lập tức", "PARENT_LOCK", pushCloud = true)
            syncOverlayWithService()
            refreshUi()
        }

        binding.btnResetUsed.setOnClickListener {
            syncManager.usedTodaySeconds = 0
            syncManager.cycleUsedSeconds = 0
            syncManager.addEvent("Bố Mẹ đặt lại thời gian đã dùng hôm nay về 0 phút", "PARENT_RESET", pushCloud = true)
            refreshUi()
        }

        binding.btnSavePin.setOnClickListener {
            val pin = binding.etNewPin.text?.toString()?.trim().orEmpty()
            if (pin.length < 4) {
                Toast.makeText(this, "Mã PIN cần ít nhất 4 ký tự", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            syncManager.parentPin = pin
            syncManager.addEvent("Đã cập nhật mã PIN phụ huynh", "PIN_UPDATE", pushCloud = true)
            Toast.makeText(this, "Đã lưu mã PIN mới", Toast.LENGTH_SHORT).show()
            refreshUi()
        }

        binding.swLockOnWake.setOnCheckedChangeListener { _, checked ->
            syncManager.lockOnScreenWake = checked
            syncManager.addEvent(
                if (checked) "Bật khóa màn hình khi mở sáng điện thoại" else "Tắt khóa màn hình khi mở sáng điện thoại",
                "SCREEN_LOCK_CFG",
                pushCloud = true
            )
            syncOverlayWithService()
            refreshUi()
        }

        binding.swLockOnExit.setOnCheckedChangeListener { _, checked ->
            syncManager.lockOnExit = checked
            syncManager.addEvent(
                if (checked) "Bật tự khóa khi rời khỏi ứng dụng" else "Tắt tự khóa khi rời khỏi ứng dụng",
                "EXIT_LOCK_CFG",
                pushCloud = true
            )
            refreshUi()
        }

        binding.btnSaveCycleConfig.setOnClickListener {
            val cycleMin = binding.etCycleMinutes.text?.toString()?.toIntOrNull()
            val stepMin = binding.etStepMinutes.text?.toString()?.toIntOrNull()
            if (cycleMin == null || cycleMin < 1 || stepMin == null || stepMin < 1) {
                Toast.makeText(this, "Chu kỳ và số phút cộng thêm phải >= 1", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            syncManager.cycleIntervalMinutes = cycleMin
            syncManager.extensionStepMinutes = stepMin
            syncManager.addEvent(
                "Bố Mẹ đặt chu kỳ ${cycleMin}p — làm bài cộng thêm +${stepMin}p",
                "CYCLE_CONFIG",
                pushCloud = true
            )
            Toast.makeText(this, "Đã lưu chu kỳ ${cycleMin}p / +${stepMin}p", Toast.LENGTH_SHORT).show()
            refreshUi()
        }

        binding.btnPermissionOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Đã cấp quyền Đè màn hình (Overlay)", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnPermissionUsage.setOnClickListener {
            if (!hasUsageStatsPermission()) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } else {
                Toast.makeText(this, "Đã cấp quyền Theo dõi thời gian dùng (UsageStats)", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnSaveRoom.setOnClickListener {
            val code = binding.etRoomCode.text?.toString()?.trim().orEmpty()
            val dbUrl = binding.etFirebaseUrl.text?.toString()?.trim().orEmpty()
            if (code.length < 4) {
                Toast.makeText(this, "Mã phòng ít nhất 4 ký tự", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            syncManager.roomCode = code
            syncManager.firebaseDbUrl = dbUrl
            syncManager.addEvent("Liên kết phòng $code", "SYNC", pushCloud = true)
            if (dbUrl.isNotBlank()) {
                syncManager.pushToCloud { ok, msg ->
                    runOnUiThread {
                        Toast.makeText(this, if (ok) "Đã kết nối & đẩy phòng $code lên Firebase" else "Firebase: $msg", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                Toast.makeText(this, "Đã lưu mã phòng $code (chế độ cục bộ/JSON)", Toast.LENGTH_SHORT).show()
            }
            refreshUi()
        }

        binding.btnPullCloudNow.setOnClickListener {
            syncManager.pullFromCloud { ok, changed, msg ->
                runOnUiThread {
                    if (changed) {
                        syncOverlayWithService()
                        refreshUi()
                    }
                    Toast.makeText(this, if (ok) msg else "Lỗi: $msg", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnExportSync.setOnClickListener {
            binding.etSyncJson.setText(syncManager.exportSnapshotJson())
            Toast.makeText(this, "Đã xuất JSON trạng thái 2 máy", Toast.LENGTH_SHORT).show()
        }

        binding.btnImportSync.setOnClickListener {
            val raw = binding.etSyncJson.text?.toString().orEmpty()
            if (syncManager.importSnapshotJson(raw)) {
                Toast.makeText(this, "Đã nạp đồng bộ thành công", Toast.LENGTH_SHORT).show()
                syncOverlayWithService()
                refreshUi()
            } else {
                Toast.makeText(this, "JSON không hợp lệ", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showPinDialog(onSuccess: () -> Unit) {
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "Nhập mã PIN phụ huynh"
        }
        AlertDialog.Builder(this)
            .setTitle("Xác thực Phụ Huynh")
            .setView(input)
            .setPositiveButton("Vào") { _, _ ->
                if (input.text.toString().trim() == syncManager.parentPin) {
                    onSuccess()
                } else {
                    Toast.makeText(this, "Sai mã PIN", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun refreshUi() {
        val rem = syncManager.remainingSeconds
        val usedMin = syncManager.usedTodaySeconds / 60
        val quotaMin = syncManager.dailyQuotaMinutes
        val cycleUsedMin = syncManager.cycleUsedSeconds / 60
        val cycleLimitMin = syncManager.cycleIntervalMinutes
        val awaitingCycle = syncManager.awaitingCycleChallenge
        val unlocked = syncManager.isUnlocked
        val cloudMode = syncManager.firebaseDbUrl.isNotBlank()

        val stateLabel = when {
            syncManager.overlayChallengeActive -> "KHÓA MÀN HÌNH (CHỜ GIẢI BÀI)"
            awaitingCycle -> "CHỜ GIẢI BÀI ĐỂ CHƠI TIẾP"
            unlocked -> "ĐANG MỞ"
            else -> "ĐÃ KHÓA"
        }

        binding.tvRoomBadge.text =
            "Phòng: ${syncManager.roomCode} • $stateLabel • ${if (cloudMode) "Firebase Online" else "Cục bộ/JSON"}"
        binding.tvTimerLive.text =
            "Còn lại: ${formatMmSs(rem)} | Chu kỳ: ${cycleUsedMin}/${cycleLimitMin}p | Đã dùng: $usedMin/$quotaMin phút"

        val isParentView = syncManager.role == "PARENT"
        binding.panelParent.visibility = if (isParentView) View.VISIBLE else View.GONE
        binding.panelChildUnlocked.visibility = if (!isParentView && unlocked) View.VISIBLE else View.GONE
        binding.panelChildLocked.visibility = if (!isParentView && !unlocked) View.VISIBLE else View.GONE

        if (!isParentView && !unlocked) {
            binding.tvLockBanner.text = if (awaitingCycle) {
                "ĐÃ ĐỦ ${cycleLimitMin}p CHU KỲ — HOÀN THÀNH BÀI ĐỂ CHƠI TIẾP +${syncManager.extensionStepMinutes}p (HOẶC KHÓA MÁY)"
            } else {
                "MÀN HÌNH ĐANG KHÓA — GIẢI TOÁN 7 NC & ANH 7 ĐỂ MỞ KHÓA"
            }
            binding.btnDeclineAndLock.visibility = if (awaitingCycle) View.VISIBLE else View.GONE
        }

        val eventsText = syncManager.getEvents().joinToString("\n") {
            "• [${it.timestamp}] ${it.message}"
        }.ifEmpty { "Chưa có thông báo nào từ máy Con." }
        binding.tvEventsLog.text = eventsText
    }

    private fun formatMmSs(totalSec: Int): String {
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format("%02d:%02d", m, s)
    }
}
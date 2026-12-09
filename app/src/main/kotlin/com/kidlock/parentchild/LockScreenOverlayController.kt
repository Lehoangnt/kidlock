package com.kidlock.parentchild

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class LockScreenOverlayController(
    private val context: Context,
    private val syncManager: SyncStateManager,
    private val onStateChanged: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var currentProblem: MathProblem? = null
    private var questionsLeft: Int = MathGrade7PlusEngine.TOTAL_SESSION_QUESTIONS
    private var bonusMinutes: Int = 15
    private var sessionStep: Int = 0

    init {
        MathGrade7PlusEngine.init(context)
    }

    fun canShowOverlay(): Boolean = Settings.canDrawOverlays(context)

    fun showOrUpdate(forceQuestions: Int? = null, forceRewardMinutes: Int? = null) {
        mainHandler.post {
            if (!canShowOverlay()) return@post

            val isCycle = syncManager.awaitingCycleChallenge
            if (currentProblem == null) {
                MathGrade7PlusEngine.resetSession(context)
                sessionStep = 0
                questionsLeft = MathGrade7PlusEngine.TOTAL_SESSION_QUESTIONS
                bonusMinutes = forceRewardMinutes ?: if (isCycle) syncManager.extensionStepMinutes else 15
                currentProblem = createNextProblem()
            }

            if (overlayView == null) {
                overlayView = buildOverlayView()
                val typeFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    typeFlag,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.CENTER
                }
                try {
                    windowManager.addView(overlayView, params)
                } catch (_: Exception) {
                    overlayView = null
                }
            }
            bindOverlayContent()
        }
    }

    fun hide() {
        mainHandler.post {
            overlayView?.let { view ->
                try {
                    windowManager.removeView(view)
                } catch (_: Exception) {
                }
            }
            overlayView = null
            currentProblem = null
            sessionStep = 0
        }
    }

    private fun createNextProblem(): MathProblem {
        val problem = MathGrade7PlusEngine.nextProblem(
            stepIndex = sessionStep,
            streakWrong = syncManager.wrongStreak,
            cycleIndex = syncManager.extensionCycleCount,
            context = context
        )
        sessionStep += 1
        return problem
    }

    private fun buildOverlayView(): View {
        val scroll = ScrollView(context).apply {
            setBackgroundColor(Color.parseColor("#080D18"))
            isFillViewport = true
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 64)
            tag = "overlay_root"
        }

        val tvTitle = TextView(context).apply {
            tag = "tv_overlay_title"
            textSize = 20f
            setTextColor(Color.parseColor("#F87171"))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        val tvSub = TextView(context).apply {
            tag = "tv_overlay_sub"
            textSize = 14f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 12, 0, 20)
        }

        val tvQ = TextView(context).apply {
            tag = "tv_overlay_question"
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundColor(Color.parseColor("#131E33"))
            setPadding(32, 32, 32, 32)
        }

        val etAns = EditText(context).apply {
            tag = "et_overlay_answer"
            hint = "Nhập đáp án (Tiếng Anh hoặc Tiếng Việt)"
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0F172A"))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
            setPadding(32, 28, 32, 28)
        }

        val tvFeedback = TextView(context).apply {
            tag = "tv_overlay_feedback"
            textSize = 14f
            text = "Trả lời đúng đủ 20 câu (10 Anh + 10 Việt) để mở khóa. Sai không cộng thêm câu."
            setTextColor(Color.parseColor("#FBBF24"))
            setPadding(0, 16, 0, 16)
        }

        val btnSubmit = Button(context).apply {
            tag = "btn_overlay_submit"
            text = "Nộp đáp án mở khóa"
            setBackgroundColor(Color.parseColor("#0284C7"))
            setTextColor(Color.WHITE)
        }

        val btnLockFull = Button(context).apply {
            tag = "btn_overlay_lock_full"
            text = "Không làm bài tiếp -> Khóa máy"
            setBackgroundColor(Color.parseColor("#334155"))
            setTextColor(Color.WHITE)
        }

        val btnParentPin = Button(context).apply {
            tag = "btn_overlay_parent"
            text = "Phụ huynh mở bằng mã PIN"
            setBackgroundColor(Color.parseColor("#1E293B"))
            setTextColor(Color.parseColor("#38BDF8"))
        }

        val etPin = EditText(context).apply {
            tag = "et_overlay_pin"
            hint = "Nhập mã PIN phụ huynh"
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0F172A"))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            visibility = View.GONE
            setPadding(32, 24, 32, 24)
        }

        val btnConfirmPin = Button(context).apply {
            tag = "btn_overlay_confirm_pin"
            text = "Xác nhận PIN & Mở tạm 15 phút"
            setBackgroundColor(Color.parseColor("#059669"))
            setTextColor(Color.WHITE)
            visibility = View.GONE
        }

        btnSubmit.setOnClickListener {
            val submittedProblem = currentProblem ?: return@setOnClickListener
            val raw = etAns.text?.toString().orEmpty()
            if (MathGrade7PlusEngine.checkAnswer(submittedProblem, raw)) {
                syncManager.wrongStreak = 0
                questionsLeft = (questionsLeft - 1).coerceAtLeast(0)
                etAns.text?.clear()
                if (questionsLeft <= 0) {
                    val wasCycle = syncManager.awaitingCycleChallenge
                    syncManager.remainingSeconds = syncManager.remainingSeconds + bonusMinutes * 60
                    syncManager.awaitingCycleChallenge = false
                    syncManager.overlayChallengeActive = false
                    if (wasCycle) {
                        syncManager.cycleUsedSeconds = 0
                        syncManager.extensionCycleCount = syncManager.extensionCycleCount + 1
                        syncManager.addEvent(
                            "Giải xong 20 câu chu kỳ (10 Anh + 10 Việt) -> chơi tiếp +$bonusMinutes phút",
                            "CYCLE_EXTEND",
                            pushCloud = true
                        )
                    } else {
                        syncManager.addEvent(
                            "Giải xong 20 câu (10 Anh + 10 Việt) -> mở khóa màn hình +$bonusMinutes phút",
                            "UNLOCK",
                            pushCloud = true
                        )
                    }
                    MathGrade7PlusEngine.onSessionCompleted(context)
                    hide()
                    onStateChanged()
                } else {
                    currentProblem = createNextProblem()
                    tvFeedback.text = "Đúng 1 câu! Còn $questionsLeft câu nữa để mở."
                    bindOverlayContent()
                }
            } else {
                syncManager.wrongStreak = syncManager.wrongStreak + 1
                etAns.text?.clear()
                currentProblem = createNextProblem()
                tvFeedback.text =
                    "Sai rồi (Đáp án: ${submittedProblem.displayAnswer}). Không cộng thêm câu, còn $questionsLeft câu."
                syncManager.addEvent(
                    "Làm sai trên màn hình khóa -> giữ nguyên số câu còn lại ($questionsLeft câu)",
                    "PENALTY",
                    pushCloud = true
                )
                bindOverlayContent()
            }
        }

        btnLockFull.setOnClickListener {
            syncManager.remainingSeconds = 0
            syncManager.cycleUsedSeconds = 0
            syncManager.awaitingCycleChallenge = false
            syncManager.overlayChallengeActive = true
            syncManager.addEvent("Chọn không làm bài tiếp -> Giữ khóa màn hình", "LOCK", pushCloud = true)
            MathGrade7PlusEngine.resetSession(context)
            sessionStep = 0
            questionsLeft = MathGrade7PlusEngine.TOTAL_SESSION_QUESTIONS
            bonusMinutes = 15
            currentProblem = createNextProblem()
            tvFeedback.text = "Đã khóa lại. Trả lời đúng đủ 20 câu (10 Anh + 10 Việt) để mở."
            bindOverlayContent()
            onStateChanged()
        }

        btnParentPin.setOnClickListener {
            val visible = etPin.visibility == View.VISIBLE
            etPin.visibility = if (visible) View.GONE else View.VISIBLE
            btnConfirmPin.visibility = if (visible) View.GONE else View.VISIBLE
        }

        btnConfirmPin.setOnClickListener {
            if (etPin.text?.toString()?.trim() == syncManager.parentPin) {
                syncManager.remainingSeconds = syncManager.remainingSeconds + 15 * 60
                syncManager.awaitingCycleChallenge = false
                syncManager.overlayChallengeActive = false
                syncManager.addEvent("Phụ huynh nhập PIN mở khóa màn hình (+15 phút)", "PARENT_APPROVE", pushCloud = true)
                etPin.text?.clear()
                MathGrade7PlusEngine.onSessionCompleted(context)
                hide()
                onStateChanged()
            } else {
                tvFeedback.text = "Sai mã PIN phụ huynh."
            }
        }

        val spacer1 = View(context).apply { layoutParams = LinearLayout.LayoutParams(1, 18) }
        val spacer2 = View(context).apply { layoutParams = LinearLayout.LayoutParams(1, 18) }
        val spacer3 = View(context).apply { layoutParams = LinearLayout.LayoutParams(1, 24) }

        root.addView(tvTitle)
        root.addView(tvSub)
        root.addView(tvQ)
        root.addView(spacer1)
        root.addView(etAns)
        root.addView(tvFeedback)
        root.addView(btnSubmit)
        root.addView(spacer2)
        root.addView(btnLockFull)
        root.addView(spacer3)
        root.addView(btnParentPin)
        root.addView(etPin)
        root.addView(btnConfirmPin)

        scroll.addView(root)
        return scroll
    }

    private fun bindOverlayContent() {
        val view = overlayView ?: return
        val tvTitle = view.findViewWithTag<TextView>("tv_overlay_title")
        val tvSub = view.findViewWithTag<TextView>("tv_overlay_sub")
        val tvQ = view.findViewWithTag<TextView>("tv_overlay_question")
        val etAns = view.findViewWithTag<EditText>("et_overlay_answer")
        val btnLockFull = view.findViewWithTag<Button>("btn_overlay_lock_full")

        etAns?.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL

        val isCycle = syncManager.awaitingCycleChallenge
        tvTitle?.text = if (isCycle) {
            "HẾT CHU KỲ ${syncManager.cycleIntervalMinutes} PHÚT — GIẢI 20 CÂU ĐỂ CHƠI TIẾP"
        } else {
            "MÀN HÌNH ĐANG KHÓA — GIẢI 20 CÂU (10 ANH + 10 VIỆT) ĐỂ MỞ"
        }
        tvSub?.text =
            "Phòng ${syncManager.roomCode} • Còn $questionsLeft/20 câu • Thưởng +$bonusMinutes phút (Sai không cộng câu)"
        tvQ?.text = currentProblem?.question ?: ""
        btnLockFull?.visibility = if (isCycle) View.VISIBLE else View.GONE
    }
}

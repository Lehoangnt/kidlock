package com.kidlock.parentchild

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class EventLogItem(
    val id: String,
    val timestamp: String,
    val message: String,
    val type: String
)

class SyncStateManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("kidlock_prefs", Context.MODE_PRIVATE)

    var roomCode: String
        get() = prefs.getString("room_code", "482910") ?: "482910"
        set(value) = prefs.edit().putString("room_code", value.trim().ifEmpty { "482910" }).apply()

    var firebaseDbUrl: String
        get() = prefs.getString("firebase_db_url", "") ?: ""
        set(value) = prefs.edit().putString("firebase_db_url", value.trim()).apply()

    var role: String
        get() = prefs.getString("role", "CHILD") ?: "CHILD"
        set(value) = prefs.edit().putString("role", value).apply()

    var parentPin: String
        get() = prefs.getString("parent_pin", "1234") ?: "1234"
        set(value) = prefs.edit().putString("parent_pin", value.trim().ifEmpty { "1234" }).apply()

    var lockOnScreenWake: Boolean
        get() = prefs.getBoolean("lock_on_screen_wake", true)
        set(value) = prefs.edit().putBoolean("lock_on_screen_wake", value).apply()

    var lockOnExit: Boolean
        get() = prefs.getBoolean("lock_on_exit", true)
        set(value) = prefs.edit().putBoolean("lock_on_exit", value).apply()

    var overlayChallengeActive: Boolean
        get() = prefs.getBoolean("overlay_challenge_active", false)
        set(value) = prefs.edit().putBoolean("overlay_challenge_active", value).apply()

    var remainingSeconds: Int
        get() = prefs.getInt("remaining_seconds", 0)
        set(value) = prefs.edit().putInt("remaining_seconds", value.coerceAtLeast(0)).apply()

    var cycleUsedSeconds: Int
        get() = prefs.getInt("cycle_used_seconds", 0)
        set(value) = prefs.edit().putInt("cycle_used_seconds", value.coerceAtLeast(0)).apply()

    var cycleIntervalMinutes: Int
        get() = prefs.getInt("cycle_interval_minutes", 30)
        set(value) = prefs.edit().putInt("cycle_interval_minutes", value.coerceIn(1, 240)).apply()

    var extensionStepMinutes: Int
        get() = prefs.getInt("extension_step_minutes", 5)
        set(value) = prefs.edit().putInt("extension_step_minutes", value.coerceIn(1, 60)).apply()

    var awaitingCycleChallenge: Boolean
        get() = prefs.getBoolean("awaiting_cycle_challenge", false)
        set(value) = prefs.edit().putBoolean("awaiting_cycle_challenge", value).apply()

    var extensionCycleCount: Int
        get() = prefs.getInt("extension_cycle_count", 0)
        set(value) = prefs.edit().putInt("extension_cycle_count", value.coerceAtLeast(0)).apply()

    var usedTodaySeconds: Int
        get() = prefs.getInt("used_today_seconds", 120)
        set(value) = prefs.edit().putInt("used_today_seconds", value.coerceAtLeast(0)).apply()

    var dailyQuotaMinutes: Int
        get() = prefs.getInt("daily_quota_minutes", 195)
        set(value) = prefs.edit().putInt("daily_quota_minutes", value.coerceAtLeast(15)).apply()

    var startingGrade: Int
        get() = prefs.getInt("starting_grade", 7)
        set(value) = prefs.edit().putInt("starting_grade", value.coerceIn(7, 10)).apply()

    var requiredQuestions: Int
        get() = prefs.getInt("required_questions", 10)
        set(value) = prefs.edit().putInt("required_questions", value.coerceIn(1, 20)).apply()

    var wrongStreak: Int
        get() = prefs.getInt("wrong_streak", 0)
        set(value) = prefs.edit().putInt("wrong_streak", value.coerceAtLeast(0)).apply()

    var lastNotifiedEventId: String
        get() = prefs.getString("last_notified_event_id", "") ?: ""
        set(value) = prefs.edit().putString("last_notified_event_id", value).apply()

    var lastUpdatedEpochMs: Long
        get() = prefs.getLong("last_updated_ms", System.currentTimeMillis())
        set(value) = prefs.edit().putLong("last_updated_ms", value).apply()

    val isUnlocked: Boolean
        get() = remainingSeconds > 0 && !awaitingCycleChallenge && !overlayChallengeActive

    fun addEvent(message: String, type: String = "INFO", pushCloud: Boolean = true) {
        val now = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val eventId = "${System.currentTimeMillis()}_${System.nanoTime()}"
        val current = getEvents().toMutableList()
        current.add(
            0,
            EventLogItem(
                id = eventId,
                timestamp = now,
                message = "[$roomCode] $message",
                type = type
            )
        )
        // Đánh dấu sự kiện do chính máy này tạo là đã biết để tránh tự báo trùng
        lastNotifiedEventId = eventId

        val arr = JSONArray()
        current.take(60).forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("timestamp", item.timestamp)
                put("message", item.message)
                put("type", item.type)
            })
        }
        lastUpdatedEpochMs = System.currentTimeMillis()
        prefs.edit().putString("events_json", arr.toString()).apply()
        if (pushCloud && firebaseDbUrl.isNotBlank()) {
            pushToCloud()
        }
    }

    fun getEvents(): List<EventLogItem> {
        val raw = prefs.getString("events_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<EventLogItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    EventLogItem(
                        id = obj.optString("id", ""),
                        timestamp = obj.optString("timestamp", ""),
                        message = obj.optString("message", ""),
                        type = obj.optString("type", "INFO")
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun consumeUnnotifiedRemoteEventForParent(): EventLogItem? {
        if (role != "PARENT") return null
        val latest = getEvents().firstOrNull() ?: return null
        if (latest.id.isBlank() || latest.id == lastNotifiedEventId) return null
        lastNotifiedEventId = latest.id
        return latest
    }

    fun toCloudPayload(): JSONObject {
        return JSONObject().apply {
            put("roomCode", roomCode)
            put("parentPin", parentPin)
            put("lockOnScreenWake", lockOnScreenWake)
            put("lockOnExit", lockOnExit)
            put("overlayChallengeActive", overlayChallengeActive)
            put("remainingSeconds", remainingSeconds)
            put("cycleUsedSeconds", cycleUsedSeconds)
            put("cycleIntervalMinutes", cycleIntervalMinutes)
            put("extensionStepMinutes", extensionStepMinutes)
            put("awaitingCycleChallenge", awaitingCycleChallenge)
            put("extensionCycleCount", extensionCycleCount)
            put("usedTodaySeconds", usedTodaySeconds)
            put("dailyQuotaMinutes", dailyQuotaMinutes)
            put("startingGrade", startingGrade)
            put("requiredQuestions", requiredQuestions)
            put("wrongStreak", wrongStreak)
            put("updatedAtMs", lastUpdatedEpochMs)
            put("eventsJson", prefs.getString("events_json", "[]"))
        }
    }

    fun applyCloudPayload(obj: JSONObject, recordSyncEvent: Boolean = false): Boolean {
        return try {
            val remoteTs = obj.optLong("updatedAtMs", 0L)
            if (!recordSyncEvent && remoteTs <= lastUpdatedEpochMs) {
                return false
            }
            parentPin = obj.optString("parentPin", parentPin)
            lockOnScreenWake = obj.optBoolean("lockOnScreenWake", lockOnScreenWake)
            lockOnExit = obj.optBoolean("lockOnExit", lockOnExit)
            overlayChallengeActive = obj.optBoolean("overlayChallengeActive", overlayChallengeActive)
            remainingSeconds = obj.optInt("remainingSeconds", remainingSeconds)
            cycleUsedSeconds = obj.optInt("cycleUsedSeconds", cycleUsedSeconds)
            cycleIntervalMinutes = obj.optInt("cycleIntervalMinutes", cycleIntervalMinutes)
            extensionStepMinutes = obj.optInt("extensionStepMinutes", extensionStepMinutes)
            awaitingCycleChallenge = obj.optBoolean("awaitingCycleChallenge", awaitingCycleChallenge)
            extensionCycleCount = obj.optInt("extensionCycleCount", extensionCycleCount)
            usedTodaySeconds = obj.optInt("usedTodaySeconds", usedTodaySeconds)
            dailyQuotaMinutes = obj.optInt("dailyQuotaMinutes", dailyQuotaMinutes)
            startingGrade = obj.optInt("startingGrade", startingGrade)
            requiredQuestions = obj.optInt("requiredQuestions", requiredQuestions)
            wrongStreak = obj.optInt("wrongStreak", wrongStreak)
            if (obj.has("eventsJson")) {
                prefs.edit().putString("events_json", obj.getString("eventsJson")).apply()
            }
            if (remoteTs > 0L) {
                lastUpdatedEpochMs = remoteTs
            }
            if (recordSyncEvent) {
                addEvent("Đã đồng bộ trạng thái từ máy đối ứng", "SYNC", pushCloud = false)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun pushToCloud(onResult: ((Boolean, String) -> Unit)? = null) {
        FirebaseRealtimeClient.pushRoomState(firebaseDbUrl, roomCode, toCloudPayload(), onResult)
    }

    fun pullFromCloud(onResult: (Boolean, Boolean, String) -> Unit) {
        FirebaseRealtimeClient.pullRoomState(firebaseDbUrl, roomCode) { ok, jsonObj, msg ->
            if (!ok) {
                onResult(false, false, msg)
                return@pullRoomState
            }
            if (jsonObj == null) {
                onResult(true, false, msg)
                return@pullRoomState
            }
            val changed = applyCloudPayload(jsonObj, recordSyncEvent = false)
            onResult(true, changed, msg)
        }
    }

    fun exportSnapshotJson(): String = toCloudPayload().toString(2)

    fun importSnapshotJson(jsonStr: String): Boolean {
        return try {
            applyCloudPayload(JSONObject(jsonStr), recordSyncEvent = true)
        } catch (_: Exception) {
            false
        }
    }
}
package com.kidlock.parentchild

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object FirebaseRealtimeClient {
    private val executor = Executors.newSingleThreadExecutor()

    private fun normalizeDbUrl(rawUrl: String): String {
        return rawUrl.trim().trimEnd('/')
    }

    fun pushRoomState(
        dbUrl: String,
        roomCode: String,
        payload: JSONObject,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        val base = normalizeDbUrl(dbUrl)
        if (base.isEmpty()) {
            onResult?.invoke(false, "Chưa nhập Firebase Database URL")
            return
        }
        executor.execute {
            try {
                val endpoint = URL("$base/rooms/$roomCode.json")
                val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }
                val code = conn.responseCode
                conn.disconnect()
                val ok = code in 200..299
                onResult?.invoke(ok, if (ok) "Đã đẩy trạng thái lên Firebase" else "HTTP $code")
            } catch (e: Exception) {
                onResult?.invoke(false, e.message ?: "Lỗi kết nối Firebase")
            }
        }
    }

    fun pullRoomState(
        dbUrl: String,
        roomCode: String,
        onResult: (Boolean, JSONObject?, String) -> Unit
    ) {
        val base = normalizeDbUrl(dbUrl)
        if (base.isEmpty()) {
            onResult(false, null, "Chưa nhập Firebase Database URL")
            return
        }
        executor.execute {
            try {
                val endpoint = URL("$base/rooms/$roomCode.json")
                val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    onResult(false, null, "HTTP $code")
                    return@execute
                }
                val responseText = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                    it.readText()
                }
                conn.disconnect()
                if (responseText.isBlank() || responseText == "null") {
                    onResult(true, null, "Phòng chưa có dữ liệu trên mây")
                } else {
                    onResult(true, JSONObject(responseText), "Đã kéo dữ liệu từ Firebase")
                }
            } catch (e: Exception) {
                onResult(false, null, e.message ?: "Lỗi kéo dữ liệu Firebase")
            }
        }
    }
}

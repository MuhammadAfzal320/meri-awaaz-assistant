package com.meriawaaz.assistant.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class ActivityLogStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLogs(): List<VoiceAttemptLog> {
        val raw = prefs.getString(KEY_LOGS, "[]") ?: "[]"
        val result = mutableListOf<VoiceAttemptLog>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    VoiceAttemptLog(
                        timestamp = obj.optLong("timestamp", 0L),
                        commandText = obj.optString("commandText", ""),
                        scorePercent = obj.optInt("scorePercent", 0),
                        accepted = obj.optBoolean("accepted", false),
                        reason = obj.optString("reason", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun addLog(log: VoiceAttemptLog) {
        val current = getLogs().toMutableList()
        current.add(0, log)
        val trimmed = current.take(MAX_LOGS)
        val arr = JSONArray()
        trimmed.forEach {
            arr.put(JSONObject().apply {
                put("timestamp", it.timestamp)
                put("commandText", it.commandText)
                put("scorePercent", it.scorePercent)
                put("accepted", it.accepted)
                put("reason", it.reason)
            })
        }
        prefs.edit().putString(KEY_LOGS, arr.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_LOGS).apply()
    }

    companion object {
        private const val PREFS_NAME = "meri_awaaz_logs"
        private const val KEY_LOGS = "voice_logs_json"
        private const val MAX_LOGS = 40
    }
}

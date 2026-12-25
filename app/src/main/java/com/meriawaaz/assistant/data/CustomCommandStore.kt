package com.meriawaaz.assistant.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Dynamic storage for user-created commands, routines, webhooks, and deep links.
 * Persists as JSON so users can add new functions right inside the app, export, or import them!
 */
class CustomCommandStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getAll(): List<CustomCommand> {
        val raw = prefs.getString(KEY_COMMANDS, null)
        if (raw.isNullOrBlank()) {
            val defaults = createStarterCommands()
            saveAll(defaults)
            return defaults
        }
        return parseJson(raw)
    }

    fun add(command: CustomCommand) {
        val list = getAll().toMutableList()
        val withId = if (command.id.isBlank()) command.copy(id = UUID.randomUUID().toString()) else command
        list.add(0, withId)
        saveAll(list)
    }

    fun update(command: CustomCommand) {
        val list = getAll().toMutableList()
        val idx = list.indexOfFirst { it.id == command.id }
        if (idx >= 0) {
            list[idx] = command
            saveAll(list)
        }
    }

    fun delete(id: String) {
        val list = getAll().filterNot { it.id == id }
        saveAll(list)
    }

    fun exportJson(): String {
        val arr = JSONArray()
        getAll().forEach { cmd -> arr.put(toJson(cmd)) }
        return arr.toString(2)
    }

    fun importJson(json: String, replaceExisting: Boolean = false): Int {
        val incoming = parseJson(json)
        if (incoming.isEmpty()) return 0
        val current = if (replaceExisting) mutableListOf() else getAll().toMutableList()
        incoming.forEach { cmd ->
            val unique = cmd.copy(id = UUID.randomUUID().toString())
            current.add(unique)
        }
        saveAll(current)
        return incoming.size
    }

    private fun saveAll(list: List<CustomCommand>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY_COMMANDS, arr.toString()).apply()
    }

    private fun toJson(cmd: CustomCommand): JSONObject = JSONObject().apply {
        put("id", cmd.id)
        put("name", cmd.name)
        put("triggers", JSONArray(cmd.triggers))
        put("actionType", cmd.actionType.name)
        put("target", cmd.target)
        put("extra", cmd.extra)
        put("replyText", cmd.replyText)
        put("routineSteps", JSONArray(cmd.routineSteps))
        put("enabled", cmd.enabled)
    }

    private fun parseJson(raw: String): List<CustomCommand> {
        val list = mutableListOf<CustomCommand>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val triggersArr = obj.optJSONArray("triggers") ?: JSONArray()
                val triggers = mutableListOf<String>()
                for (j in 0 until triggersArr.length()) {
                    val t = triggersArr.optString(j).trim()
                    if (t.isNotEmpty()) triggers.add(t)
                }
                val stepsArr = obj.optJSONArray("routineSteps") ?: JSONArray()
                val steps = mutableListOf<String>()
                for (j in 0 until stepsArr.length()) {
                    val s = stepsArr.optString(j).trim()
                    if (s.isNotEmpty()) steps.add(s)
                }
                val typeName = obj.optString("actionType", CustomActionType.SPEAK_ONLY.name)
                val type = CustomActionType.values().firstOrNull { it.name == typeName }
                    ?: CustomActionType.SPEAK_ONLY
                list.add(
                    CustomCommand(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "Custom Command"),
                        triggers = triggers,
                        actionType = type,
                        target = obj.optString("target", ""),
                        extra = obj.optString("extra", ""),
                        replyText = obj.optString("replyText", ""),
                        routineSteps = steps,
                        enabled = obj.optBoolean("enabled", true)
                    )
                )
            }
        } catch (_: Exception) {
            // Ignore malformed JSON
        }
        return list
    }

    private fun createStarterCommands(): List<CustomCommand> = listOf(
        CustomCommand(
            id = UUID.randomUUID().toString(),
            name = "سونے کا وقت (Night Routine)",
            triggers = listOf("سونے کا وقت", "good night", "sone ka waqt", "night mode"),
            actionType = CustomActionType.MULTI_ROUTINE,
            target = "",
            replyText = "شب بخیر! میں نے ٹارچ بند، برائٹنس کم اور موبائل سائلنٹ کر دیا ہے۔",
            routineSteps = listOf("ٹارچ بند کرو", "برائٹنس 15", "موبائل سائلنٹ کرو")
        ),
        CustomCommand(
            id = UUID.randomUUID().toString(),
            name = "صبح کی شروعات (Morning Routine)",
            triggers = listOf("صبح بخیر", "good morning", "subah bakhair", "morning mode"),
            actionType = CustomActionType.MULTI_ROUTINE,
            target = "",
            replyText = "صبح بخیر! آواز نارمل اور برائٹنس زیادہ کر دی ہے۔",
            routineSteps = listOf("رنگ موڈ نارمل", "برائٹنس 80", "وقت کیا ہوا ہے")
        ),
        CustomCommand(
            id = UUID.randomUUID().toString(),
            name = "ایمرجنسی مثال (Custom Reply)",
            triggers = listOf("اپنا تعارف کراؤ", "who are you", "tum kon ho"),
            actionType = CustomActionType.SPEAK_ONLY,
            target = "میں آپ کی ذاتی اردو وائس اسسٹنٹ ہوں۔ صرف آپ کی آواز سن کر موبائل کنٹرول کرتی ہوں۔",
            replyText = "میں آپ کی ذاتی اردو وائس اسسٹنٹ ہوں۔ صرف آپ کی آواز سن کر موبائل کنٹرول کرتی ہوں۔"
        )
    )

    companion object {
        private const val PREFS_NAME = "meri_awaaz_custom_commands"
        private const val KEY_COMMANDS = "commands_json"
    }
}

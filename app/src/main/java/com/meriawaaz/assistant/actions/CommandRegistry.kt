package com.meriawaaz.assistant.actions

import android.content.Context
import com.meriawaaz.assistant.data.CommandExample
import com.meriawaaz.assistant.data.CommandPlugin
import com.meriawaaz.assistant.data.CommandResult
import com.meriawaaz.assistant.data.CustomActionType
import com.meriawaaz.assistant.data.CustomCommand
import com.meriawaaz.assistant.data.CustomCommandStore

/**
 * Central extensible hub combining:
 * 1. User-created dynamic Custom Commands & Multi-Step Routines (JSON stored, edited in UI).
 * 2. Registered Kotlin CommandPlugin modules (add any future plugin with 1 line!).
 */
class CommandRegistry(
    context: Context,
    private val customCommandStore: CustomCommandStore
) {
    private val plugins = mutableListOf<CommandPlugin>()

    init {
        BuiltInPlugins.all().forEach { registerPlugin(it) }
    }

    /**
     * Register a new feature plugin dynamically at runtime or startup.
     */
    fun registerPlugin(plugin: CommandPlugin) {
        if (plugins.none { it.id == plugin.id }) {
            plugins.add(plugin)
        }
    }

    fun getAllPlugins(): List<CommandPlugin> = plugins.toList()

    fun getAllExamples(): List<CommandExample> = plugins.flatMap { it.examples }

    fun dispatch(context: Context, rawText: String, depth: Int = 0): CommandResult {
        if (depth > 3) return CommandResult.fail("روٹین کی گہرائی حد سے زیادہ ہو گئی۔", "Routine recursion limit reached.")
        val normalized = IntentParser.normalize(rawText)
        if (normalized.isBlank()) {
            return CommandResult.fail("کوئی کمانڈ نہیں سنی گئی۔", "No command heard.")
        }

        // 1. Check user-added dynamic custom commands & routines first (highest priority!)
        val customMatch = customCommandStore.getAll()
            .filter { it.enabled }
            .firstOrNull { cmd ->
                cmd.triggers.any { trigger ->
                    val normT = IntentParser.normalize(trigger)
                    normT.isNotEmpty() && (normalized == normT || normalized.contains(normT))
                }
            }

        if (customMatch != null) {
            return executeCustomCommand(context, customMatch, depth)
        }

        // 2. Evaluate all registered Kotlin plugins
        for (plugin in plugins) {
            val result = plugin.tryExecute(context, rawText, normalized)
            if (result.handled) return result
        }

        // 3. Fallback hint
        return CommandResult.NOT_HANDLED
    }

    fun executeCustomCommand(context: Context, cmd: CustomCommand, depth: Int = 0): CommandResult {
        val result = when (cmd.actionType) {
            CustomActionType.OPEN_APP -> DeviceActions.openApp(context, cmd.target)
            CustomActionType.CALL_NUMBER -> DeviceActions.placeCall(context, cmd.target)
            CustomActionType.SEND_SMS -> DeviceActions.sendSms(context, cmd.target, cmd.extra)
            CustomActionType.OPEN_URL -> DeviceActions.openUrl(context, cmd.target)
            CustomActionType.WEBHOOK_GET -> DeviceActions.callWebhookGet(cmd.target, cmd.replyText)
            CustomActionType.SPEAK_ONLY -> {
                val msg = cmd.replyText.ifBlank { cmd.target }
                CommandResult.ok(msg, msg, "custom_speak")
            }
            CustomActionType.RUN_COMMAND -> dispatch(context, cmd.target, depth + 1)
            CustomActionType.MULTI_ROUTINE -> {
                var okCount = 0
                val summaries = mutableListOf<String>()
                for (step in cmd.routineSteps) {
                    val stepRes = dispatch(context, step, depth + 1)
                    if (stepRes.handled && stepRes.success) {
                        okCount++
                        summaries.add(stepRes.messageUr)
                    }
                }
                val finalMsg = cmd.replyText.ifBlank {
                    "روٹین \"${cmd.name}\" مکمل: $okCount/${cmd.routineSteps.size} کام ہو گئے۔"
                }
                CommandResult.ok(finalMsg, finalMsg, "routine")
            }
        }
        return if (cmd.replyText.isNotBlank() && result.success) {
            result.copy(messageUr = cmd.replyText, messageEn = cmd.replyText)
        } else {
            result
        }
    }
}

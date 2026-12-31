package de.kalle.silentcore

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import android.service.notification.ZenPolicy

class MediaRule(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val uri = Uri.parse("condition://de.kalle.silentcore/media")
    val allowed get() = Build.VERSION.SDK_INT >= 29 && manager.isNotificationPolicyAccessGranted

    private val label get() = "ForceMute · Media"

    fun migrateLabel() {
        if (!allowed) return
        manager.automaticZenRules.forEach { (id, rule) ->
            if (rule.conditionId == uri && rule.name in setOf("ForceMute · Media", "ForceMute · Medien", "SilentCore · Medien") && rule.name != label) {
                rule.name = label
                manager.updateAutomaticZenRule(id, rule)
            }
        }
    }

    fun start() {
        if (!allowed) return
        val current = manager.automaticZenRules.entries.firstOrNull { it.value.conditionId == uri }
        if (current != null && !current.value.isEnabled) return
        val id = current?.key ?: manager.addAutomaticZenRule(
            AutomaticZenRule(label, null, ComponentName(context, MainActivity::class.java),
                uri, ZenPolicy.Builder().allowAllSounds().allowMedia(false).build(),
                NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
        ) ?: error("Media rule unavailable")
        manager.setAutomaticZenRuleState(id, Condition(uri, "ForceMute", Condition.STATE_TRUE))
    }

    fun stop() {
        if (!allowed) return
        manager.automaticZenRules.filterValues { it.conditionId == uri }.keys.forEach {
            manager.setAutomaticZenRuleState(it, Condition(uri, "ForceMute", Condition.STATE_FALSE))
        }
    }
}

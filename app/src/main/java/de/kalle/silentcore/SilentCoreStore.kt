package de.kalle.silentcore

import android.content.Context
import org.json.JSONObject

class SilentCoreStore(context: Context) {
    private val prefs = context.getSharedPreferences("silentcore", Context.MODE_PRIVATE)

    fun selected(): Set<Int> = prefs.getStringSet("selected", null)?.mapNotNull { it.toIntOrNull() }?.toSet() ?: setOf(3)
    fun setSelected(ids: Set<Int>) { prefs.edit().putStringSet("selected", ids.map { it.toString() }.toSet()).apply() }
    fun isActive(): Boolean = prefs.getBoolean("active", false)
    fun setActive(active: Boolean) { prefs.edit().putBoolean("active", active).apply() }
    fun keyMode(): String = prefs.getString("key_mode", "locked") ?: "locked"
    fun setKeyMode(value: String) { prefs.edit().putString("key_mode", value).apply() }

    fun saveSnapshot(values: Map<Int, Int>) {
        val json = JSONObject()
        values.forEach { (id, value) -> json.put(id.toString(), value) }
        prefs.edit().putString("snapshot", json.toString()).putBoolean("active", true).commit().also { check(it) }
    }
    // Save the master-mute recovery record atomically, before a privileged audio write.
    fun saveMasterSnapshot(values: Map<Int, Int>, originalMaster: Int) {
        require(originalMaster in 0..1)
        val json = JSONObject()
        values.forEach { (id, value) -> json.put(id.toString(), value) }
        check(prefs.edit().putString("snapshot", json.toString())
            .putInt("masterBefore", originalMaster).remove("restorePending")
            .putBoolean("active", true).commit())
    }
    fun snapshot(): Map<Int, Int> {
        val json = JSONObject(prefs.getString("snapshot", "{}") ?: "{}")
        return json.keys().asSequence().associate { it.toInt() to json.getInt(it) }
    }
    fun pending() = prefs.getBoolean("restorePending", false)
    fun requestRestore() { check(prefs.edit().putBoolean("restorePending", true).commit()) }
    fun masterBefore() = prefs.getInt("masterBefore", -1)
    fun rememberMaster(value: Int) { check(prefs.edit().putInt("masterBefore", value).commit()) }
    fun clearSnapshot() { check(prefs.edit().remove("snapshot").remove("masterBefore").remove("restorePending").putBoolean("active", false).commit()) }
}

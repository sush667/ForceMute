package de.kalle.silentcore

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.*

enum class AudioStatus(val text: String) {
    NONE(""),
    RESTORED("Audio restored."),
    MASTER("Master mute via Shizuku"),
    CHANNELS("Controlling individual audio streams."),
    SELECT("Select audio streams first."),
    SHIZUKU_UNAVAILABLE("Start Shizuku, then try again."),
    SHIZUKU_REQUIRED("Open ForceMute and authorize Shizuku access."),
    SHIZUKU_GRANTED("Shizuku authorized. Tap Mute to continue."),
    PENDING("Audio still muted. Restart Shizuku to restore it automatically."),
    RESTORE_FAILED("Audio was not fully restored. Try again."),
    START_FAILED("Could not mute audio. Check permissions.");

}

object MuteControl {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val busy = mutableStateOf(false)
    val revision = mutableStateOf(0)
    val message = mutableStateOf(AudioStatus.NONE)
    // A saved record is a recovery obligation, not proof that this process
    // has successfully enabled master mute.
    @Volatile var masterSessionConfirmed = false
        private set

    private fun startMasterMute(app: Context, store: SilentCoreStore, before: Map<Int, Int>) {
        var lastFailure: Exception? = null
        for (attempt in 1..2) {
            val shell = ShizukuShell()
            try {
                shell.connected {
                    val old = shell.master()
                    if (!old) check(shell.prepareRestore(app.applicationInfo.sourceDir)) {
                        "Restore helper did not become ready"
                    }
                    store.saveMasterSnapshot(before, if (old) 1 else 0)
                    if (!old) {
                        val muted = runCatching { shell.master(1) }.getOrElse { shell.master() }
                        check(muted) { "Master mute was not enabled" }
                    }
                    masterSessionConfirmed = true
                }
                android.util.Log.i("ForceMute", "Master mute confirmed on attempt $attempt")
                return
            } catch (e: Exception) {
                lastFailure = e
                android.util.Log.w("ForceMute", "Master mute attempt $attempt failed", e)
                masterSessionConfirmed = false
                if (store.masterBefore() >= 0) {
                    // A privileged write might already have succeeded. Leave
                    // the recovery record intact unless rollback is verified.
                    store.requestRestore()
                    runCatching {
                        shell.restoreMaster(store.masterBefore())
                        store.clearSnapshot()
                    }.onFailure { android.util.Log.w("ForceMute", "Master rollback pending", it) }
                    throw e
                }
                shell.abortPreparation()
                if (attempt < 2) Thread.sleep(250)
            }
        }
        throw IllegalStateException("Could not verify master mute", lastFailure)
    }

    fun toggle(context: Context) {
        if (busy.value) return
        val app = context.applicationContext
        val store = SilentCoreStore(app)
        val guard = Intent(app, MuteGuard::class.java)
        val restoring = store.isActive()
        busy.value = true
        scope.launch {
            try {
                // Tile/widget launches cannot request a foreground permission dialog.
                // Do not change audio or create a recovery record without authorization.
                if (!restoring && AudioStream.all.all { it.id in store.selected() }) {
                    val shell = ShizukuShell()
                    val missing = when {
                        !shell.isAvailable() -> AudioStatus.SHIZUKU_UNAVAILABLE
                        !shell.isAuthorized() -> AudioStatus.SHIZUKU_REQUIRED
                        else -> null
                    }
                    if (missing != null) {
                        message.value = missing
                        Toast.makeText(app, missing.text, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                }
                // Keep foreground priority throughout both transitions, including a cold tile launch.
                if (!MuteGuard.ready) {
                    app.startForegroundService(Intent(guard).setAction(MuteGuard.PREPARE))
                    withTimeout(6000) { while (!MuteGuard.ready) delay(30) }
                }
                if (restoring) MuteGuard.pauseForRestore()
                withContext(Dispatchers.IO) {
                    val audio = app.getSystemService(AudioManager::class.java)
                    if (restoring) {
                        if (store.masterBefore() >= 0) {
                            store.requestRestore()
                            ShizukuShell().restoreMaster(store.masterBefore())
                            masterSessionConfirmed = false
                            store.clearSnapshot()
                            return@withContext
                        }
                        MediaRule(app).stop()
                        delay(350)
                        val before = store.snapshot()
                        check(before.isNotEmpty()) { "No saved volume levels" }
                        if ((before[0] ?: 0) > 0 && audio.isStreamMute(0)) {
                            val shell = ShizukuShell()
                            runCatching { shell.connected { shell.muteCall(false) } }
                        }
                        var failed = before
                        for (attempt in 1..3) {
                            failed.forEach { (id, value) ->
                                runCatching {
                                    if (!(id == 0 && value == 0) && audio.getStreamVolume(id) != value) audio.setStreamVolume(id, value, 0)
                                }
                            }
                            delay(350)
                            failed = before.filter { (id, value) ->
                                if (id == 0 && value == 0) !audio.isStreamMute(id)
                                else audio.getStreamVolume(id) != value || (id == 0 && audio.isStreamMute(id))
                            }
                            if (failed.isEmpty()) break
                        }
                        check(failed.isEmpty()) { "Restore pending for streams: " + failed.keys.joinToString() }
                        store.clearSnapshot()
                    } else {
                        val ids = store.selected()
                        check(ids.isNotEmpty()) { "Select audio streams first." }
                        val before = ids.associateWith { if (it == 0 && audio.isStreamMute(it)) 0 else audio.getStreamVolume(it) }
                        // A total-mute request must be a verified master mute.
                        // A silent fallback to volume minima can leave audible
                        // alarms/accessibility audio while falsely showing On.
                        if (AudioStream.all.all { it.id in ids }) {
                            check(android.os.Process.myUid() < 100000) { "Master mute is unavailable in this Android user profile" }
                            startMasterMute(app, store, before)
                            return@withContext
                        }
                        // A partial selection must never silence unselected streams.
                        store.saveSnapshot(before)
                        ids.filterNot { it == 0 && audio.isStreamMute(it) }.forEach { id -> runCatching { audio.setStreamVolume(id, 0, 0) } }
                    }
                }
                if (!restoring) {
                    app.startForegroundService(guard)
                    withTimeout(4500) { while (!MuteGuard.running.value) delay(50) }
                    val minutes = store.restoreAfterMinutes()
                    store.setRestoreAtMillis(if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L)
                    MuteGuard.refreshNotification()
                }
                message.value = if (restoring) AudioStatus.RESTORED else if (store.masterBefore() >= 0) AudioStatus.MASTER else AudioStatus.CHANNELS
            } catch (e: Exception) {
                if (store.isActive() && !MuteGuard.running.value) {
                    runCatching { app.startForegroundService(guard) }
                } else if (restoring && store.isActive()) {
                    if (store.masterBefore() < 0 && 3 in store.snapshot()) runCatching { MediaRule(app).start() }
                    MuteGuard.resumeGuard()
                }
                android.util.Log.w("ForceMute", "Audio transition failed", e)
                message.value = when {
                    store.pending() -> AudioStatus.PENDING
                    restoring -> AudioStatus.RESTORE_FAILED
                    store.selected().isEmpty() -> AudioStatus.SELECT
                    else -> AudioStatus.START_FAILED
                }
                Toast.makeText(app, message.value.text, Toast.LENGTH_LONG).show()
            } finally {
                busy.value = false
                revision.value++

                MuteTile.refresh(app)
                ForceWidget.refresh(app)
                if (!store.isActive()) app.stopService(guard)
            }
        }
    }
}

class MuteTile : TileService() {
    companion object {
        // Keep only the System UI tile handle, never a service or activity.
        // On some devices the click binding ends before Shizuku is ready.
        private var latest: Tile? = null

        fun refresh(context: Context) {
            if (MuteControl.busy.value) return
            latest?.let { render(context, it) }
            // Reacquire the handle after a System UI restart or tile replacement.
            runCatching { requestListeningState(context, ComponentName(context, MuteTile::class.java)) }
                .onFailure { android.util.Log.w("ForceMuteTile", "Refresh failed", it) }
        }

        private fun render(context: Context, tile: Tile) {
    
            val store = SilentCoreStore(context)
            val active = store.isActive()
            // The snapshot is written before the audio transition. Never publish
            // a transitional subtitle that System UI could keep after unbinding.
            if (MuteControl.busy.value && (!MuteGuard.running.value || !active)) return
            val confirmed = active && MuteGuard.running.value && !store.pending() &&
                (store.masterBefore() < 0 || MuteControl.masterSessionConfirmed)
            val restoreAt = store.restoreAtMillis()
            val detail = when {
                active && !confirmed -> "Restore audio"
                confirmed && store.masterBefore() < 0 && MuteGuard.blocked.value.isNotEmpty() -> "Limited"
                confirmed && restoreAt > 0 -> "Restore ${((restoreAt - System.currentTimeMillis()).coerceAtLeast(0) + 59_999) / 60_000}m"
                confirmed -> "On"
                else -> "Off"
            }
            tile.label = "ForceMute"
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = detail
            tile.contentDescription = "ForceMute · $detail"
            tile.state = if (confirmed) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        }
        }

    override fun onStartListening() {
        val current = qsTile ?: return
        latest = current
        render(this, current)
    }

    override fun onClick() {
        qsTile?.let { latest = it }
        if (isLocked) unlockAndRun { dispatch() } else dispatch()
    }

    private fun dispatch() {
        if (MuteControl.busy.value) return
        val target = !SilentCoreStore(this).isActive()
        try {
            startForegroundService(Intent(this, MuteGuard::class.java)
                .setAction(MuteGuard.TILE).putExtra("target", target))
            android.util.Log.i("ForceMuteTile", "Tap target=$target")
        } catch (e: RuntimeException) {
            android.util.Log.e("ForceMuteTile", "Service start failed", e)
            Toast.makeText(this, "Open ForceMute", Toast.LENGTH_LONG).show()
        }
    }

}

package de.kalle.silentcore

import android.app.*
import kotlinx.coroutines.*
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf

class MuteGuard : Service() {
    companion object {
        const val TILE = "de.kalle.silentcore.TILE"
        const val PREPARE = "de.kalle.silentcore.PREPARE"
        fun refreshNotification() { instance?.showNotification() }
        val ready get() = instance != null
        private var instance: MuteGuard? = null
        suspend fun pauseForRestore() {
            val service = checkNotNull(instance)
            service.handler.removeCallbacks(service.checkLevels)
            service.retry?.cancelAndJoin()
            service.retry = null
        }
        fun resumeGuard() {
            instance?.let { service ->
                service.handler.removeCallbacks(service.checkLevels)
                service.handler.post(service.checkLevels)
            }
        }
        val ruleError = mutableStateOf<String?>(null)
        val running = mutableStateOf(false)
        val blocked = mutableStateOf(emptySet<Int>())
    }
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var retry: Job? = null
    private val handler = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val store by lazy { SilentCoreStore(this) }
    private var streams = emptySet<Int>()
    private var nextAttempt = 0L
    private val checkLevels = object : Runnable {
        override fun run() {
            if (!store.isActive()) { stopSelf(); return }
            val restoreAt = store.restoreAtMillis()
            if (restoreAt > 0 && System.currentTimeMillis() >= restoreAt && !MuteControl.busy.value) {
                // Clear the deadline before attempting restore so an unavailable
                // Shizuku service does not trigger a tight retry loop.
                store.setRestoreAtMillis(0)
                MuteControl.toggle(this@MuteGuard)
                return
            }
            // Poll only for an outstanding request, including after process recreation.
            if (store.pending() && !MuteControl.busy.value &&
                android.os.SystemClock.elapsedRealtime() >= nextAttempt && ShizukuShell().isAvailable()) {
                nextAttempt = android.os.SystemClock.elapsedRealtime() + 5000
                MuteControl.toggle(this@MuteGuard)
                return
            }
            blocked.value = streams.filterNot { id ->
                runCatching {
                    if (audio.isStreamMute(id)) return@runCatching true
                    val min = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(id) else 0
                    if (audio.getStreamVolume(id) > min) audio.setStreamVolume(id, min, 0)
                    audio.getStreamVolume(id) == 0
                }.getOrDefault(false)
            }.toSet()
            val failed = blocked.value.filter { id ->
                id == 0 || runCatching { audio.getStreamVolume(id) > (if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(id) else 0) }.getOrDefault(false)
            }
            if (failed.isNotEmpty() && retry?.isActive != true) {
                retry = worker.launch {
                    val shell = ShizukuShell()
                    runCatching {
                        shell.connected {
                            for (id in failed) {
                                ensureActive()
                                if (id == 0 && store.isActive()) {
                                    shell.muteCall(true)
                                    continue
                                }
                                val state = shell.readVolume(id)
                                if (state.current > state.min && isActive && store.isActive()) shell.setVolume(id, state.min)
                            }
                        }
                    }
                    delay(2000)
                }
            }
            handler.postDelayed(this, 250)
        }
    }

    private fun showNotification() {
        val channel = "mute"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "ForceMute", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val content = if (store.restoreAtMillis() > 0) "Auto-restore scheduled · Open ForceMute to restore now"
            else "Open ForceMute to restore audio"
        val notification = Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.force_mask)
            .setContentTitle("ForceMute")
            .setContentText(content)
            .setContentIntent(open).setOngoing(true).build()
        startForeground(1, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        showNotification()
        instance = this
        if (intent?.action == TILE) {
            val target = intent.getBooleanExtra("target", true)
            if (target != store.isActive() && !MuteControl.busy.value) {
                MuteControl.toggle(this)
            } else if (!store.isActive() && !MuteControl.busy.value) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == PREPARE) return START_NOT_STICKY
        // After process loss a saved master record is not proof of an
        // active mute. The pipe helper may already have restored audio.
        // Recover to the saved state rather than silently re-enable mute.
        if (store.isActive() && store.masterBefore() >= 0 &&
            !MuteControl.masterSessionConfirmed && !MuteControl.busy.value) {
            runCatching { store.requestRestore() }
        }
        streams = if (store.masterBefore() >= 0) emptySet() else store.snapshot().keys
        ruleError.value = null
        if (3 in streams) runCatching { MediaRule(this).start() }.onFailure { ruleError.value = it.message }
        running.value = true
        MuteTile.refresh(this)
        handler.removeCallbacks(checkLevels)
        checkLevels.run()
        return if (store.isActive()) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(checkLevels)
        instance = null
        worker.cancel()
        running.value = false
        MuteTile.refresh(this)
        blocked.value = emptySet()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?) = null
}

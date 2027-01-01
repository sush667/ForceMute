package de.kalle.silentcore

import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    private lateinit var store: SilentCoreStore
    private val shell = ShizukuShell()
    private val requestCode = 4107
    private var shizukuReady by mutableStateOf(false)
    private var shizukuAuthorized by mutableStateOf(false)
    private var shizukuRequestPending by mutableStateOf(false)
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == requestCode) runOnUiThread {
            shizukuRequestPending = false
            refreshShizuku()
            MuteControl.message.value =
                if (result == PackageManager.PERMISSION_GRANTED && shizukuAuthorized)
                    AudioStatus.SHIZUKU_GRANTED
                else AudioStatus.SHIZUKU_REQUIRED
        }
    }

    private fun refreshShizuku() {
        shizukuReady = shell.isAvailable()
        shizukuAuthorized = shell.isAuthorized()
    }

    private fun requestShizukuAccess() {
        refreshShizuku()
        if (!shizukuReady) {
            MuteControl.message.value = AudioStatus.SHIZUKU_UNAVAILABLE
            return
        }
        if (shizukuAuthorized || shizukuRequestPending) return
        MuteControl.message.value = AudioStatus.SHIZUKU_REQUIRED
        runCatching {
            shizukuRequestPending = true
            Shizuku.requestPermission(requestCode)
        }.onFailure {
            shizukuRequestPending = false
            android.util.Log.w("ForceMute", "Could not request Shizuku permission", it)
        }
    }

    private var notificationsOff by mutableStateOf(false)
    private val permission = android.Manifest.permission.POST_NOTIFICATIONS
    private val requestNotifications = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { updateNotifications() }

    private fun updateNotifications() {
        val manager = getSystemService(android.app.NotificationManager::class.java)
        notificationsOff = !manager.areNotificationsEnabled() ||
            manager.getNotificationChannel("mute")?.importance == android.app.NotificationManager.IMPORTANCE_NONE
    }

    private fun enableNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
            (!getPreferences(MODE_PRIVATE).getBoolean("asked", false) || shouldShowRequestPermissionRationale(permission))) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestNotifications.launch(permission)
        } else {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private val policyAccess = mutableStateOf(false)
    override fun onResume() {
        super.onResume()
        updateNotifications()
        refreshShizuku()
        policyAccess.value = MediaRule(this).allowed
        if (!MuteControl.busy.value && policyAccess.value && store.isActive() && store.masterBefore() < 0 && 3 in store.snapshot()) {
            runCatching { MediaRule(this).start() }.onFailure { MuteGuard.ruleError.value = it.message }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xff111217.toInt()
        window.navigationBarColor = 0xff111217.toInt()
        window.decorView.systemUiVisibility = 0
        store = SilentCoreStore(this)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        if (!MuteControl.busy.value && store.isActive() && !MuteGuard.running.value) startForegroundService(android.content.Intent(this, MuteGuard::class.java))
        setContent { SilentCoreScreen() }
    }

    @Composable
    private fun SilentCoreScreen() {
        val revision by MuteControl.revision
        var selected by remember { mutableStateOf(store.selected()) }
        var iconTapCount by remember { mutableIntStateOf(0) }
        var lastIconTapAt by remember { mutableLongStateOf(0L) }
        var showDeveloperEgg by remember { mutableStateOf(false) }
        val active = remember(revision) { store.isActive() }
        val restoreAtMillis = remember(revision) { store.restoreAtMillis() }
        var restoreAfterMinutes by remember { mutableIntStateOf(store.restoreAfterMinutes()) }
        var durationMenuExpanded by remember { mutableStateOf(false) }
        var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
        val mediaProfile = setOf(3)
        val allProfile = AudioStream.all.map { it.id }.toSet()
        val profile = when (selected) {
            mediaProfile -> "Media & games"
            allProfile -> "Everything"
            else -> "Custom"
        }
        var showOnboarding by remember { mutableStateOf(!store.onboardingSeen()) }
        val status by MuteControl.message
        var streamVolumes by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

        LaunchedEffect(Unit) {
            ForceWidget.refresh(this@MainActivity)
            MuteTile.refresh(this@MainActivity)
            MuteGuard.refreshNotification()
            runCatching { MediaRule(this@MainActivity).migrateLabel() }
        }

        var expanded by remember { mutableStateOf(false) }
        val busy by MuteControl.busy
        LaunchedEffect(active, restoreAtMillis) {
            if (active && restoreAtMillis > 0) {
                while (true) {
                    nowMillis = System.currentTimeMillis()
                    delay(1_000)
                }
            }
        }
        LaunchedEffect(expanded, active, selected, busy) {
            if (!expanded) return@LaunchedEffect
            while (true) {
                val audio = getSystemService(android.media.AudioManager::class.java)
                streamVolumes = AudioStream.all.associate { stream ->
                    stream.id to runCatching {
                        val min = if (android.os.Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(stream.id) else 0
                        val max = audio.getStreamMaxVolume(stream.id)
                        val current = if (stream.id == 0 && audio.isStreamMute(stream.id)) 0 else audio.getStreamVolume(stream.id)
                        "$current / $max${if (min > 0) " (min $min)" else ""}"
                    }.getOrElse { "Unavailable" }
                }
                delay(1_000)
            }
        }
        DisposableEffect(Unit) {
            val received = Shizuku.OnBinderReceivedListener { runOnUiThread { refreshShizuku() } }
            val dead = Shizuku.OnBinderDeadListener { runOnUiThread {
                shizukuReady = false
                shizukuAuthorized = false
                shizukuRequestPending = false
            } }
            Shizuku.addBinderReceivedListenerSticky(received)
            Shizuku.addBinderDeadListener(dead)
            onDispose {
                Shizuku.removeBinderReceivedListener(received)
                Shizuku.removeBinderDeadListener(dead)
            }
        }

        MaterialTheme(colorScheme = darkColorScheme(
            primary = androidx.compose.ui.graphics.Color(0xFFFF80B8),
            onPrimary = androidx.compose.ui.graphics.Color(0xFF39001C),
            background = androidx.compose.ui.graphics.Color(0xFF111217),
            surface = androidx.compose.ui.graphics.Color(0xFF18191F),
            surfaceVariant = androidx.compose.ui.graphics.Color(0xFF292A32)
        )) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.foundation.Image(
                                    painter = painterResource(R.drawable.force_color),
                                    contentDescription = "ForceMute",
                                    modifier = Modifier.size(80.dp).pointerInput(Unit) {
                                        detectTapGestures(onTap = {
                                            val tappedAt = SystemClock.uptimeMillis()
                                            iconTapCount = if (tappedAt - lastIconTapAt <= 2_000L) iconTapCount + 1 else 1
                                            lastIconTapAt = tappedAt
                                            if (iconTapCount >= 7) {
                                                iconTapCount = 0
                                                lastIconTapAt = 0L
                                                showDeveloperEgg = true
                                            }
                                        })
                                    }
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("ForceMute", style = MaterialTheme.typography.headlineLarge)
                                    Text("Android Audio Control", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                    Text("v0.2.13 \"So you're a Developer now, right?\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                if (showDeveloperEgg) {
                    AlertDialog(
                        onDismissRequest = { showDeveloperEgg = false },
                        title = { Text("Developer options unlocked") },
                        text = { Text("What do you think this'll help you with? ;-)") },
                        confirmButton = {
                            TextButton(onClick = { showDeveloperEgg = false }) { Text("Got it") }
                        }
                    )
                }
                        }
                    }
                    if (showOnboarding) item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Quick start", style = MaterialTheme.typography.titleMedium)
                                Text("By default, Everything is selected, so Mute targets all listed streams. Choose Media & games to mute game and media audio only, or open Audio streams for a custom selection.", style = MaterialTheme.typography.bodyMedium)
                                Text("Everything also mutes calls, alarms and accessibility audio, and requires Shizuku authorization. Media & games may ask for Do Not Disturb access.", style = MaterialTheme.typography.bodyMedium)
                                Text("Optional: choose an Auto-restore timer. Tap Mute and wait for ON; tap Restore audio any time to bring back the saved levels.", style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = {
                                    store.markOnboardingSeen()
                                    showOnboarding = false
                                }) { Text("Got it") }
                            }
                        }
                    }
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(when { active && (store.pending() || (store.masterBefore() >= 0 && !MuteControl.masterSessionConfirmed) || !MuteGuard.running.value) -> "ForceMute · RESTORE"; active -> "ForceMute · ON"; else -> "ForceMute · OFF" }, style = MaterialTheme.typography.titleLarge)
                                if (active && store.masterBefore() >= 0) {
                                    Text(AudioStatus.MASTER.text)
                                    if (store.pending()) Text("Waiting for Shizuku to restore audio")
                                } else if (3 in selected) {
                                    Text("Media protection uses Do Not Disturb. Volume keys stay available.")
                                    if (!policyAccess.value) OutlinedButton(onClick = {
                                        startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                    }) { Text("Grant Do Not Disturb access") }
                                    if (MuteGuard.ruleError.value != null) Text("Media protection unavailable. Check Do Not Disturb access.")
                                }
                                if (active && restoreAtMillis > 0) {
                                    val seconds = ((restoreAtMillis - nowMillis).coerceAtLeast(0) + 999) / 1_000
                                    Text("Auto-restore in ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}")
                                }
                                if (active && !MuteGuard.running.value) Text("Monitoring stopped. Restore audio.")
                                if (MuteGuard.blocked.value.isNotEmpty()) Text(("Streams above zero or unavailable: ") + MuteGuard.blocked.value.joinToString())
                                val wantsMaster = !active && AudioStream.all.all { it.id in selected }
                                if (wantsMaster && !shizukuAuthorized) {
                                    Text(if (shizukuReady) "Shizuku authorization is required for master mute. Tap Mute or Authorize Shizuku."
                                        else "Start Shizuku before using master mute.")
                                }
                                if (selected.isNotEmpty() && !AudioStream.all.all { it.id in selected } && !shizukuAuthorized) {
                                    Text("Shizuku is only needed when all streams are selected for master mute.")
                                }
                                if (shizukuReady && !shizukuAuthorized) {
                                    OutlinedButton(onClick = { requestShizukuAccess() }, enabled = !shizukuRequestPending) {
                                        Text("Authorize Shizuku")
                                    }
                                }
                                Button(onClick = {
                                    if (wantsMaster && !shell.isAuthorized()) requestShizukuAccess()
                                    else MuteControl.toggle(this@MainActivity)
                                }, enabled = !busy && !shizukuRequestPending && (active || selected.isNotEmpty()), modifier = Modifier.fillMaxWidth().height(104.dp)) {
                                    Text(if (busy) ("Please wait …") else if (active) ("Restore audio") else ("Mute"), style = MaterialTheme.typography.titleLarge)
                                }
                                Text("Mute profile", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = profile == "Media & games",
                                        onClick = { selected = mediaProfile; store.setSelected(selected) },
                                        enabled = !active && !busy,
                                        label = { Text("Media & games") }
                                    )
                                    FilterChip(
                                        selected = profile == "Everything",
                                        onClick = { selected = allProfile; store.setSelected(selected) },
                                        enabled = !active && !busy,
                                        label = { Text("Everything") }
                                    )
                                }
                                Text(when (profile) {
                                    "Everything" -> "Includes calls, alarms and accessibility audio. Uses Shizuku master mute."
                                    "Custom" -> "Custom stream selection."
                                    else -> "Mutes media and game audio while leaving other streams alone."
                                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                if (!active) {
                                    Box {
                                        OutlinedButton(onClick = { durationMenuExpanded = true }, enabled = !busy) {
                                            Text("Auto-restore: ${if (restoreAfterMinutes == 0) "Off" else "$restoreAfterMinutes min"}")
                                        }
                                        DropdownMenu(expanded = durationMenuExpanded, onDismissRequest = { durationMenuExpanded = false }) {
                                            listOf(0, 5, 15, 30, 60).forEach { minutes ->
                                                DropdownMenuItem(
                                                    text = { Text(if (minutes == 0) "Off" else "$minutes minutes") },
                                                    onClick = {
                                                        restoreAfterMinutes = minutes
                                                        store.setRestoreAfterMinutes(minutes)
                                                        durationMenuExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        TextButton(onClick = { expanded = !expanded }) {
                            Text(("Audio streams") + " (" + selected.size + ") " + if (expanded) "−" else "+")
                        }
                    }
                    if (expanded) {
                    item {
                        Text("Selecting all streams also mutes alarms, calls and accessibility audio. Some devices enforce minimum levels.")
                        OutlinedButton(enabled = !active && !busy, onClick = {
                            selected = AudioStream.all.map { it.id }.toSet()
                            store.setSelected(selected)
                        }) { Text("Select all listed streams") }
                    }
                    items(AudioStream.all) { stream ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stream.title, style = MaterialTheme.typography.titleMedium)
                                Text(stream.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                Text("Stream ${stream.id}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                Text("Volume ${streamVolumes[stream.id] ?: "…"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            Switch(checked = stream.id in selected, onCheckedChange = { checked ->
                                if (!active) {
                                    selected = if (checked) selected + stream.id else selected - stream.id
                                    store.setSelected(selected)
                                }
                            }, enabled = !active && !busy, thumbContent = {
                                Spacer(Modifier.size(24.dp))
                            }, colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                uncheckedBorderColor = MaterialTheme.colorScheme.outline
                            ))
                        }
                        HorizontalDivider()
                    }
                    }
                    item {
                        if (notificationsOff) OutlinedButton(onClick = { enableNotifications() }) {
                            Text("Enable notifications")
                        }
                        Text("Status", style = MaterialTheme.typography.titleMedium)
                        Text(status.text, style = MaterialTheme.typography.bodyMedium)
                        Text("Shizuku: ${when {
                            !shizukuReady -> "unavailable"
                            shizukuAuthorized -> "authorized"
                            else -> "not authorized (master mute only)"
                        }}", style = MaterialTheme.typography.bodySmall)
                    }

                }
            }
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }
}

package de.kalle.silentcore

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import rikka.shizuku.Shizuku

class VolumeService : IVolumeService.Stub() {
    override fun prepareRestore(apk: String): Array<ParcelFileDescriptor> {
        val request = ParcelFileDescriptor.createPipe()
        val reply = ParcelFileDescriptor.createPipe()
        try {
            val child = ProcessBuilder("/system/bin/app_process", "/system/bin",
                "--nice-name=ForceMuteRestore", RestoreOnce::class.java.name)
            child.environment()["CLASSPATH"] = apk
            child.redirectInput(File("/proc/self/fd/"+request[0].fd))
            child.redirectOutput(File("/proc/self/fd/"+reply[1].fd))
            child.start()
            return arrayOf(request[1], reply[0])
        } catch (e: Exception) {
            request[1].close()
            reply[0].close()
            throw e
        } finally {
            request[0].close()
            reply[1].close()
        }
    }

    override fun destroy() = kotlin.system.exitProcess(0)

    // -1 reads only. Return the actual state after every write.
    override fun master(mode: Int): Boolean {
        require(mode in -1..1)
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "audio")
        val audio = Class.forName("android.media.IAudioService\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        val api = Class.forName("android.media.IAudioService")
        if (mode >= 0) api.getMethod("setMasterMute", java.lang.Boolean.TYPE, Integer.TYPE,
            String::class.java, Integer.TYPE, String::class.java)
            .invoke(audio, mode == 1, 0, "com.android.shell", 0, null)
        return api.getMethod("isMasterMute").invoke(audio) as Boolean
    }

    override fun volume(stream: Int, value: Int): String {
        // The shell user can mute call playback independently of its minimum volume.
        if (stream == 0 && value in -3..-2) {
            val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "audio")
            val service = Class.forName("android.media.IAudioService\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            Class.forName("android.media.IAudioService").getMethod("adjustStreamVolume",
                Integer.TYPE, Integer.TYPE, Integer.TYPE, String::class.java)
                .invoke(service, 0, if (value == -2) -100 else 100, 0, "com.android.shell")
            return "OK"
        }
        require(stream in listOf(0, 1, 2, 3, 4, 5, 8, 10) && value >= -1)
        val args = mutableListOf("/system/bin/cmd", "media_session", "volume", "--stream", stream.toString())
        if (value >= 0) args.addAll(listOf("--set", value.toString()))
        args.add("--get")
        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        try {
            check(process.waitFor(5, TimeUnit.SECONDS)) { "Audio command timed out." }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            check(process.exitValue() == 0) { output }
            return output
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
}

class ShizukuShell {
    fun isAvailable() = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun isAuthorized() = isAvailable() && runCatching {
        Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)
    private lateinit var service: IVolumeService

    companion object {
        private val lock = Any()
        private var recovery: Array<ParcelFileDescriptor>? = null
    }

    private fun receive(fd: ParcelFileDescriptor, expected: Int, timeoutMs: Int = 4000): Boolean {
        val poll = android.system.StructPollfd()
        poll.fd = fd.fileDescriptor
        poll.events = android.system.OsConstants.POLLIN.toShort()
        if (android.system.Os.poll(arrayOf(poll), timeoutMs) <= 0) return false
        val b = ByteArray(1)
        return android.system.Os.read(fd.fileDescriptor, b, 0, 1) == 1 && b[0].toInt() == expected
    }

    fun prepareRestore(apk: String): Boolean {
        val pair = service.prepareRestore(apk)
        if (!runCatching { receive(pair[1], 65, 8000) }.getOrDefault(false)) {
            pair.forEach { it.close() }
            return false
        }
        recovery = pair
        return true
    }

    // Only called before a master write was attempted. Closing the pipe releases
    // a partially prepared recovery helper instead of retaining a stale session.
    fun abortPreparation() = synchronized(lock) {
        val pair = recovery
        recovery = null
        pair?.forEach { runCatching { it.close() } }
        Unit
    }

    fun restoreMaster(original: Int) = synchronized(lock) {
        require(original in 0..1)
        val pair = recovery
        recovery = null
        if (pair != null) {
            val restored = runCatching {
                android.system.Os.write(pair[0].fileDescriptor, byteArrayOf(82), 0, 1)
                receive(pair[1], 89)
            }.getOrDefault(false)
            pair.forEach { runCatching { it.close() } }
            if (restored && original == 0) return@synchronized
        }
        connected {
            if (master() != (original == 1)) check(master(original) == (original == 1))
        }
    }
    fun connected(action: () -> Unit) = synchronized(lock) {
        check(isAvailable()) { "Shizuku unavailable." }
        check(isAuthorized()) { "Shizuku permission required." }
        val args = Shizuku.UserServiceArgs(ComponentName("de.kalle.silentcore", VolumeService::class.java.name))
            .daemon(false).processNameSuffix("volume").version(4)
        val ready = CompletableFuture<IVolumeService>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                ready.complete(IVolumeService.Stub.asInterface(binder))
            }
            override fun onServiceDisconnected(name: ComponentName) {
                ready.completeExceptionally(IllegalStateException("Shizuku getrennt."))
            }
        }
        Shizuku.bindUserService(args, connection)
        try {
            service = ready.get(12, TimeUnit.SECONDS)
            action()
        } finally {
            runCatching { Shizuku.unbindUserService(args, connection, true) }
        }
    }

    fun master(mode: Int = -1) = service.master(mode)

    fun muteCall(mute: Boolean) { service.volume(0, if (mute) -2 else -3) }

    fun readVolume(stream: Int): VolumeState = parse(service.volume(stream, -1))

    fun setVolume(stream: Int, value: Int) {
        check(parse(service.volume(stream, value)).current == value) {
            "Could not set stream $stream to $value."
        }
    }

    private fun parse(output: String): VolumeState {
        val match = Regex("""volume is\s+(\d+)\s+in range\s+\[(\d+)\.\.(\d+)\]""", RegexOption.IGNORE_CASE).find(output)
            ?: error("Cannot read volume: ${output.trim()}")
        return VolumeState(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt())
    }
}

data class VolumeState(val current: Int, val min: Int, val max: Int)

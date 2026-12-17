package de.mm20.launcher2.comms.recording

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import rikka.shizuku.Shizuku
import java.io.Closeable
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Manages binding to [ShizukuAudioCaptureService] (running as UID 2000 `com.android.shell`
 * or UID 0 `root`) so Telos Dialer can capture `VOICE_CALL` audio without root, including
 * when a call is routed over Bluetooth.
 */
internal object ShizukuAudioCaptureClient {
    private const val TAG = "ShizukuAudioCapture"
    private const val BIND_TIMEOUT_SECONDS = 6L

    private val monitor = Any()
    private var binderListenerRegistered = false

    private class Binding(
        val args: Shizuku.UserServiceArgs,
        val connection: ServiceConnection,
    ) {
        val ready = CountDownLatch(1)
        @Volatile var service: IAudioCaptureService? = null
    }

    private var binding: Binding? = null

    class CaptureStream(
        val audioSource: Int,
        val sampleRate: Int,
        val uid: Int,
        private val pfd: ParcelFileDescriptor,
        private val service: IAudioCaptureService,
    ) : Closeable {
        val inputStream: InputStream = ParcelFileDescriptor.AutoCloseInputStream(pfd)

        override fun close() {
            runCatching { service.stopCapture() }
            runCatching { inputStream.close() }
            runCatching { pfd.close() }
        }
    }

    fun isShizukuReady(): Boolean = runCatching {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /**
     * Opens a privileged PCM16LE mono capture stream from [ShizukuAudioCaptureService].
     * Must be called off the main thread.
     */
    fun openCaptureStream(
        context: Context,
        audioSource: Int,
        sampleRate: Int,
    ): CaptureStream? {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Shizuku audio capture must start off Main" }
        if (!isShizukuReady()) return null
        val service = getOrBindService(context.applicationContext) ?: return null
        return try {
            val pfd = service.startCapture(audioSource, sampleRate)
            if (pfd == null) {
                val err = runCatching { service.lastError }.getOrDefault("")
                Log.w(TAG, "Shizuku capture source=$audioSource rate=$sampleRate failed: $err")
                null
            } else {
                CaptureStream(
                    audioSource = audioSource,
                    sampleRate = sampleRate,
                    uid = runCatching { service.uid }.getOrDefault(2000),
                    pfd = pfd,
                    service = service,
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Shizuku capture Binder call failed", t)
            synchronized(monitor) { binding = null }
            null
        }
    }

    fun stopRemoteCapture() {
        val current = synchronized(monitor) { binding?.service } ?: return
        runCatching { current.stopCapture() }
    }

    private fun getOrBindService(appContext: Context): IAudioCaptureService? {
        ensureBinderDeathListener()
        val current = synchronized(monitor) {
            binding?.takeIf { it.ready.count > 0 || it.service?.asBinder()?.pingBinder() == true }
                ?: createBinding(appContext).also { binding = it }
        }
        if (!current.ready.await(BIND_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            Log.w(TAG, "Timed out waiting for ShizukuAudioCaptureService")
            synchronized(monitor) {
                if (binding === current) {
                    runCatching { Shizuku.unbindUserService(current.args, current.connection, false) }
                    binding = null
                }
            }
            return null
        }
        val svc = current.service
        if (svc == null || !svc.asBinder().pingBinder()) {
            synchronized(monitor) { if (binding === current) binding = null }
            return null
        }
        return svc
    }

    private fun createBinding(appContext: Context): Binding {
        val args = Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShizukuAudioCaptureService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("telos-audio")
            .version(userServiceVersion(appContext))
            .debuggable(appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)

        lateinit var state: Binding
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
                val svc = runCatching {
                    IAudioCaptureService.Stub.asInterface(binder)
                        ?.takeIf { it.uid == 0 || it.uid == 2000 }
                }.getOrNull()
                state.service = svc
                state.ready.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                state.service = null
                state.ready.countDown()
                synchronized(monitor) { if (binding === state) binding = null }
            }
        }
        state = Binding(args, connection)
        Handler(Looper.getMainLooper()).post {
            runCatching { Shizuku.bindUserService(args, connection) }.onFailure {
                Log.w(TAG, "bindUserService failed", it)
                state.ready.countDown()
            }
        }
        return state
    }

    private fun ensureBinderDeathListener() {
        synchronized(monitor) {
            if (binderListenerRegistered) return
            binderListenerRegistered = true
            runCatching {
                Shizuku.addBinderDeadListener {
                    synchronized(monitor) {
                        binding?.ready?.countDown()
                        binding = null
                    }
                }
            }
        }
    }

    private fun userServiceVersion(context: Context): Int {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        return (code and 0x7fffffffL).toInt().coerceAtLeast(1)
    }
}

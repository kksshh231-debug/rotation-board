package io.github.rotationboard.alarm

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import io.github.rotationboard.core.AlarmOutput
import io.github.rotationboard.core.AlarmSettings

/**
 * '소리+진동' 알람을 직접 재생한다. 알림 채널은 소리를 바꾸거나 점점 키울 수 없어서
 * 재생하는 동안 포그라운드 서비스로 둔다.
 */
class AlarmSoundService : Service() {
    private class Request(val settings: AlarmSettings, val text: String, val pill: Boolean)

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var unplug: BroadcastReceiver? = null
    private var buttons: Int? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val current = request
        if (current == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        stopRinging()
        val notification = AlarmNotifier.ringingNotification(this, current.settings, current.text, current.pill)
        val foreground = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(AlarmNotifier.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(AlarmNotifier.ID, notification)
            }
        }
        if (foreground.isFailure) {
            AlarmNotifier.showWithChannelSound(this, current.settings, current.text, current.pill)
            stopSelf()
            return START_NOT_STICKY
        }
        // 포그라운드 서비스가 도는 동안 함께 유지하고, 서비스가 끝나면 해제한다.
        buttons = HeadsetButtons.start(this, current.settings)
        play(current.settings)
        vibrate()
        if (current.settings.durationSec > 0) {
            handler.postDelayed({ AlarmNotifier.cancel(this) }, current.settings.durationSec * 1000L)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        buttons?.let(HeadsetButtons::stop)
        stopRinging()
        super.onDestroy()
    }

    /** 고른 알람음을 재생하지 못하면 기본 알람음으로 바꾼다. */
    private fun play(settings: AlarmSettings) {
        val default = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val chosen = settings.soundUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
        val outputs = getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        // '휴대폰만' 은 내장 스피커를 지정한다. 지원하지 않는 기기는 시스템 기본 출력을 따른다.
        var usage = AudioAttributes.USAGE_ALARM
        var device: AudioDeviceInfo? = null
        when (settings.outputMode) {
            AlarmOutput.BOTH -> Unit
            AlarmOutput.SPEAKER -> device = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            AlarmOutput.HEADSET -> {
                // 이어폰이 없으면 스피커로 새지 않게 소리를 내지 않는다.
                device = outputs.firstOrNull { it.type in HEADSETS } ?: return
                usage = AudioAttributes.USAGE_MEDIA
                watchUnplug()
            }
        }
        val started = listOfNotNull(chosen, default)
            .firstNotNullOfOrNull { start(it, settings.fadeInSec, usage, device) }
        player = started ?: return
        if (settings.fadeInSec > 0) fadeIn(settings.fadeInSec * 1000L)
    }

    /** 울리는 중에 이어폰이 빠지면 스피커로 넘어가기 전에 소리를 끈다. */
    private fun watchUnplug() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                player?.let { runCatching { it.release() } }
                player = null
            }
        }
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        unplug = receiver
    }

    private fun start(uri: Uri, fadeInSec: Int, usage: Int, device: AudioDeviceInfo?): MediaPlayer? {
        val next = MediaPlayer()
        return runCatching {
            next.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            next.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            next.setDataSource(applicationContext, uri)
            next.isLooping = true
            next.prepare()
            val volume = if (fadeInSec > 0) START_VOLUME else 1f
            next.setVolume(volume, volume)
            if (device != null && Build.VERSION.SDK_INT >= 28) next.setPreferredDevice(device)
            next.start()
            next
        }.onFailure { next.release() }.getOrNull()
    }

    private fun fadeIn(totalMillis: Long) {
        val begin = SystemClock.elapsedRealtime()
        val step = object : Runnable {
            override fun run() {
                val ratio = ((SystemClock.elapsedRealtime() - begin).toFloat() / totalMillis).coerceIn(0f, 1f)
                val volume = START_VOLUME + (1f - START_VOLUME) * ratio
                player?.setVolume(volume, volume)
                if (ratio < 1f) handler.postDelayed(this, 200)
            }
        }
        handler.post(step)
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val vibrator = getSystemService(Vibrator::class.java)
        val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400, 600, 400), 0), audio)
    }

    private fun stopRinging() {
        handler.removeCallbacksAndMessages(null)
        player?.let { runCatching { it.release() } }
        player = null
        unplug?.let { runCatching { unregisterReceiver(it) } }
        unplug = null
        getSystemService(Vibrator::class.java).cancel()
    }

    companion object {
        private const val START_VOLUME = 0.1f
        private val HEADSETS = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
        )
        private var request: Request? = null

        /** 서비스를 시작할 수 없으면 false (예: 정확하지 않은 알람으로 깨어난 경우) */
        fun start(context: Context, settings: AlarmSettings, text: String, pill: Boolean): Boolean {
            request = Request(settings, text, pill)
            context.getSystemService(NotificationManager::class.java).cancel(AlarmNotifier.ID)
            return runCatching {
                context.startForegroundService(Intent(context, AlarmSoundService::class.java))
            }.isSuccess
        }

        fun stop(context: Context) {
            request = null
            context.stopService(Intent(context, AlarmSoundService::class.java))
        }
    }
}

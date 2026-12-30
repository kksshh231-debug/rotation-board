package io.github.rotationboard.alarm

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import io.github.rotationboard.core.AlarmMode
import io.github.rotationboard.core.AlarmSettings
import io.github.rotationboard.core.HeadsetKeyJudge

/** 알람이 울리는 동안만 이어폰 버튼을 받아 끈다. 상태는 메인 스레드에서만 바꾼다. */
object HeadsetButtons {
    private val handler = Handler(Looper.getMainLooper())
    private var session: MediaSession? = null
    private var silence: AudioTrack? = null
    private var focus: AudioFocusRequest? = null
    private var appContext: Context? = null
    private var judge = HeadsetKeyJudge()

    /** 새로 시작할 때마다 늘어난다. 늦게 온 해제 요청이 새 세션을 끄지 않게 한다. */
    private var generation = 0
    private val timeout = Runnable { release() }

    /** 설정이 켜져 있고 울리는 알람일 때만 시작한다. 반환값은 [stop] 에 넘긴다. */
    fun start(context: Context, settings: AlarmSettings): Int {
        val token = ++generation
        // 무음 알림은 울리지 않으므로 음악 조작을 가로채지 않는다.
        if (!settings.headsetDoubleTapDismiss || settings.mode == AlarmMode.SILENT) return token
        val app = context.applicationContext
        handler.post { if (token == generation) open(app, settings.durationSec) }
        return token
    }

    /** [token] 을 주면 그 뒤에 새로 시작한 세션은 건드리지 않는다. */
    fun stop(token: Int? = null) {
        if (token != null && token != generation) return
        val current = ++generation
        handler.post { if (current == generation) release() }
    }

    private fun open(app: Context, durationSec: Int) {
        release()
        appContext = app
        judge = HeadsetKeyJudge()
        requestFocus(app)
        keepPlayingSilence()
        runCatching {
            session = MediaSession(app, "shift-alarm").apply {
                setCallback(callback(app), handler)
                setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(
                            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or
                                PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                                PlaybackState.ACTION_STOP,
                        )
                        .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                        .build(),
                )
                isActive = true
            }
        }
        // 알림이 시간 만료로 사라지는 경우에는 알려 주지 않으므로 직접 해제한다.
        if (durationSec > 0) handler.postDelayed(timeout, durationSec * 1000L)
    }

    private fun callback(app: Context) = object : MediaSession.Callback() {
        override fun onMediaButtonEvent(intent: Intent): Boolean {
            val event = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
            }
            if (event != null && onKey(app, event)) return true
            return super.onMediaButtonEvent(intent)
        }

        // 키 이벤트 없이 재생 제어만 보내는 기기를 위한 경로
        override fun onPlay() = press(app, HeadsetKeyJudge.MEDIA_PLAY)
        override fun onPause() = press(app, HeadsetKeyJudge.MEDIA_PAUSE)
        override fun onSkipToNext() = press(app, HeadsetKeyJudge.MEDIA_NEXT)
        override fun onStop() = press(app, HeadsetKeyJudge.MEDIA_STOP)
    }

    /** 처리한 버튼이면 true. 울리는 중이 아니면 항상 false */
    fun onKey(context: Context, event: KeyEvent): Boolean {
        if (session == null || !judge.handles(event.keyCode)) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) press(context, event.keyCode)
        return true
    }

    private fun press(context: Context, keyCode: Int) {
        if (session == null || !judge.press(keyCode, SystemClock.uptimeMillis())) return
        AlarmNotifier.cancel(context.applicationContext)
    }

    /** 듣던 음악은 알람이 끝날 때까지 잠시 멈춘다. */
    private fun requestFocus(app: Context) {
        runCatching {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(mediaAttributes())
                .setOnAudioFocusChangeListener({ }, handler)
                .build()
            app.getSystemService(AudioManager::class.java).requestAudioFocus(request)
            focus = request
        }
    }

    private fun mediaAttributes() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

    /** 시스템은 소리를 내는 앱에 버튼을 보낸다. 진동만 울릴 때도 받도록 무음을 반복 재생한다. */
    private fun keepPlayingSilence() {
        runCatching {
            val data = ShortArray(8000)
            val track = AudioTrack.Builder()
                .setAudioAttributes(mediaAttributes())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(8000)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(data.size * 2)
                .build()
            silence = track
            track.write(data, 0, data.size)
            track.setLoopPoints(0, data.size, -1)
            track.setVolume(0f)
            track.play()
        }
    }

    private fun release() {
        handler.removeCallbacks(timeout)
        session?.let {
            runCatching {
                it.isActive = false
                it.release()
            }
        }
        session = null
        silence?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        silence = null
        focus?.let { request ->
            runCatching { appContext?.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(request) }
        }
        focus = null
    }
}

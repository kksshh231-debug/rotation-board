package io.github.rotationboard.alarm

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import io.github.rotationboard.core.DoubleTapDetector

/** 알람이 울리는 동안만 이어폰 버튼을 받아 2번 누르면 끈다. 메인 스레드에서만 부른다. */
object HeadsetButtons {
    // 블루투스 기기는 재생 상태에 따라 '재생'이나 '일시정지'를 따로 보내기도 한다.
    private val KEYS = setOf(
        KeyEvent.KEYCODE_HEADSETHOOK,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
    )
    private val handler = Handler(Looper.getMainLooper())
    private var session: MediaSession? = null
    private var silence: AudioTrack? = null
    private var detector = DoubleTapDetector()

    fun start(context: Context, durationSec: Int) {
        stop()
        val app = context.applicationContext
        detector = DoubleTapDetector()
        runCatching {
            session = MediaSession(app, "shift-alarm").apply {
                setCallback(
                    object : MediaSession.Callback() {
                        override fun onMediaButtonEvent(intent: Intent): Boolean {
                            val event = if (Build.VERSION.SDK_INT >= 33) {
                                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                            }
                            return event != null && onKey(app, event)
                        }
                    },
                    handler,
                )
                setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(
                            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE,
                        )
                        .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                        .build(),
                )
                isActive = true
            }
        }
        claimButtons()
        // 알림이 시간 만료로 사라지는 경우에는 알려 주지 않으므로 직접 해제한다.
        if (durationSec > 0) handler.postDelayed(::stop, durationSec * 1000L)
    }

    /**
     * 시스템은 마지막으로 소리를 낸 앱에 버튼을 보낸다. 진동만 울릴 때도 받을 수 있게 짧은 무음을 재생한다.
     */
    private fun claimButtons() {
        runCatching {
            val data = ShortArray(1600)
            silence = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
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
                .apply {
                    write(data, 0, data.size)
                    play()
                }
        }
    }

    /** 처리한 버튼이면 true. 울리는 중이 아니면 항상 false */
    fun onKey(context: Context, event: KeyEvent): Boolean {
        if (session == null || event.keyCode !in KEYS) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            detector.tap(SystemClock.uptimeMillis())
        ) {
            handler.post { AlarmNotifier.cancel(context) }
        }
        return true
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        session?.let {
            runCatching {
                it.isActive = false
                it.release()
            }
        }
        session = null
        silence?.let { runCatching { it.release() } }
        silence = null
    }
}

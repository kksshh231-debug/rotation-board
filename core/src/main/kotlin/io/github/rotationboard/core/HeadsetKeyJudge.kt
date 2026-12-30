package io.github.rotationboard.core

/**
 * 이어폰 버튼 입력으로 알람을 끌지 판정한다. 값은 android.view.KeyEvent 의 키 코드와 같다.
 * 통화/재생 버튼은 2번, 기기가 '2번 탭' 을 다음 곡으로 바꿔 보내는 경우와 정지는 1번으로 끈다.
 */
class HeadsetKeyJudge(private val detector: DoubleTapDetector = DoubleTapDetector()) {
    fun handles(keyCode: Int) = keyCode in TWICE || keyCode in ONCE

    fun press(keyCode: Int, atMillis: Long): Boolean = when (keyCode) {
        in ONCE -> true
        in TWICE -> detector.tap(atMillis)
        else -> false
    }

    companion object {
        const val HEADSETHOOK = 79
        const val MEDIA_PLAY_PAUSE = 85
        const val MEDIA_STOP = 86
        const val MEDIA_NEXT = 87
        const val MEDIA_PLAY = 126
        const val MEDIA_PAUSE = 127

        private val TWICE = setOf(HEADSETHOOK, MEDIA_PLAY_PAUSE, MEDIA_PLAY, MEDIA_PAUSE)
        private val ONCE = setOf(MEDIA_NEXT, MEDIA_STOP)
    }
}

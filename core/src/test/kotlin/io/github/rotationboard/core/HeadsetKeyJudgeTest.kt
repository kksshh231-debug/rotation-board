package io.github.rotationboard.core

import io.github.rotationboard.core.HeadsetKeyJudge.Companion.HEADSETHOOK
import io.github.rotationboard.core.HeadsetKeyJudge.Companion.MEDIA_NEXT
import io.github.rotationboard.core.HeadsetKeyJudge.Companion.MEDIA_PAUSE
import io.github.rotationboard.core.HeadsetKeyJudge.Companion.MEDIA_PLAY
import io.github.rotationboard.core.HeadsetKeyJudge.Companion.MEDIA_PLAY_PAUSE
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadsetKeyJudgeTest {
    @Test fun nextDismissesOnFirstPress() {
        assertTrue(HeadsetKeyJudge().press(MEDIA_NEXT, 0))
    }

    @Test fun playPauseAndHookNeedTwoPressesWithinWindow() {
        listOf(HEADSETHOOK, MEDIA_PLAY_PAUSE, MEDIA_PLAY, MEDIA_PAUSE).forEach { key ->
            val judge = HeadsetKeyJudge()
            assertFalse(judge.press(key, 1_000))
            assertTrue(judge.press(key, 1_700))
        }
        val mixed = HeadsetKeyJudge()
        assertFalse(mixed.press(MEDIA_PAUSE, 0))
        assertTrue(mixed.press(MEDIA_PLAY, 300))
    }

    @Test fun singleOrSlowPressKeepsRinging() {
        val judge = HeadsetKeyJudge()
        assertFalse(judge.press(MEDIA_PLAY_PAUSE, 1_000))
        assertFalse(judge.press(MEDIA_PLAY_PAUSE, 1_701))
    }

    @Test fun otherKeysAreIgnored() {
        val judge = HeadsetKeyJudge()
        assertFalse(judge.handles(24))
        assertFalse(judge.press(24, 0))
        assertFalse(judge.press(24, 100))
    }
}

package io.github.rotationboard.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapDetectorTest {
    @Test fun twoTapsWithinWindowDismiss() {
        val d = DoubleTapDetector()
        assertFalse(d.tap(1_000))
        assertTrue(d.tap(1_700))
    }

    @Test fun singleOrSlowTapsKeepRinging() {
        val d = DoubleTapDetector()
        assertFalse(d.tap(1_000))
        assertFalse(d.tap(1_701))
        // 늦은 두 번째 입력은 새로운 첫 번째 입력이 된다.
        assertTrue(d.tap(2_000))
    }

    @Test fun countStartsOverAfterADoubleTap() {
        val d = DoubleTapDetector()
        d.tap(0)
        assertTrue(d.tap(100))
        assertFalse(d.tap(200))
    }
}

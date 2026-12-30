package io.github.rotationboard.core

/** [windowMillis] 이내에 두 번 눌리면 true. 판정한 뒤에는 처음부터 다시 센다. */
class DoubleTapDetector(private val windowMillis: Long = 700) {
    private var last: Long? = null

    fun tap(atMillis: Long): Boolean {
        val previous = last
        val double = previous != null && atMillis - previous in 0..windowMillis
        last = if (double) null else atMillis
        return double
    }
}

package ly.anoma.hex.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PieceCutterTest {
    private val rate = 16_000
    private val block = rate / 25

    /** Feeds [seconds] of blocks, voiced where [voiced] says (by time in ms), and returns the cuts. */
    private fun cuts(seconds: Int, voiced: (Int) -> Boolean, rms: (Int) -> Double = { if (voiced(it)) .05 else .001 }): List<Int> {
        val cutter = PieceCutter(rate)
        val found = ArrayList<Int>()
        var at = 0
        while (at < rate * seconds) {
            val ms = at / 16
            val cut = cutter.block(at, block, rms(ms), voiced(ms))
            if (cut >= 0) found += cut
            at += block
        }
        return found
    }

    @Test fun shortSpeechIsNeverCut() {
        assertEquals(emptyList<Int>(), cuts(19, { true }))
        assertEquals(emptyList<Int>(), cuts(19, { (it / 1000) % 3 != 2 }))
    }

    @Test fun aPauseBeforeTheMinimumDoesNotCut() {
        // A second of quiet at 10 s, then speech to 25 s: no cut before 20 s, and no pause after it.
        assertEquals(emptyList<Int>(), cuts(25, { it !in 10_000 until 11_000 }))
    }

    @Test fun cutsInThePauseAfterTheMinimum() {
        // Speech with a 1 s pause at 21–22 s: cut inside that pause, once it has lasted PIECE_PAUSE_MS.
        val found = cuts(27, { it !in 21_000 until 22_000 })
        assertEquals(1, found.size)
        assertTrue(found[0] in rate * 21 until rate * 22)
    }

    @Test fun nonstopSpeechIsCutAtTheMaximumAtTheQuietestBlock() {
        // Loud all along except one softer (still voiced) block at 27.5 s.
        val found = cuts(60, { true }, { if (it in 27_480 until 27_520) .01 else .05 })
        assertTrue(found.isNotEmpty())
        assertTrue(found[0] in rate * 27 until rate * 28)
        // Every piece is at most PIECE_MAX_MS long.
        var start = 0
        for (cut in found) { assertTrue(cut - start <= rate * PIECE_MAX_MS / 1000); start = cut }
    }

    @Test fun aTenMinuteMonologueBecomesPiecesWithinOneWhisperWindow() {
        val found = cuts(600, { (it / 500) % 13 != 0 })
        var start = 0
        for (cut in found) {
            assertTrue(cut > start)
            assertTrue(cut - start <= rate * 30)
            start = cut
        }
        assertTrue(found.size >= 20)
    }

    @Test fun joinsPiecesWithOneSpace() {
        assertEquals("I went home. Then I slept", joinPieces(listOf(" I went home. ", "", "Then I slept ")))
        assertEquals("", joinPieces(emptyList()))
    }
}

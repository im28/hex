package ly.anoma.hex.speech

/** Longer dictations (issue #3168): a recording runs up to [MAX_RECORDING_S] and is transcribed in pieces while the
 * person is still speaking, so ✓ only waits for the last piece. Pieces stay inside one Whisper window (30 s). */
internal const val MAX_RECORDING_S = 600

/** Said with the text when a recording reached [MAX_RECORDING_S]. */
internal const val MAX_RECORDING_NOTE = "Stopped at 10 minutes"

/** A piece holds at least this much audio before a pause can end it. */
internal const val PIECE_MIN_MS = 20_000

/** With no pause by then, a piece is cut at the quietest block of its last second. */
internal const val PIECE_MAX_MS = 28_000

/** A pause this long (quiet 40 ms blocks in a row) ends a piece that holds [PIECE_MIN_MS]. */
internal const val PIECE_PAUSE_MS = 300

/** A piece with less voice than this is not transcribed (a breath, a knock): it would only add stray words. */
internal const val PIECE_MIN_VOICE_MS = 100

/** Finds where a recording is cut into pieces, fed its 40 ms blocks in order: [block] returns the sample a piece ends
 * at (the next one starts there), or -1. Pure: no audio, only block positions, loudness and the voiced test. */
internal class PieceCutter(private val rate: Int = 16_000) {
    /** Where the piece being recorded starts. */
    var start = 0
        private set
    /** Voiced samples in the piece being recorded. */
    var voice = 0
        private set
    private var quietFrom = -1
    // The quietest block in the last second: where a piece with no pause is cut.
    private val recent = ArrayDeque<Triple<Int, Int, Double>>()

    private val minSamples = rate.toLong() * PIECE_MIN_MS / 1000
    private val maxSamples = rate.toLong() * PIECE_MAX_MS / 1000
    private val pauseSamples = rate.toLong() * PIECE_PAUSE_MS / 1000

    /** The block of [n] samples at [at] with loudness [rms], [voiced] by the recorder's test. */
    fun block(at: Int, n: Int, rms: Double, voiced: Boolean): Int {
        val end = at + n
        if (voiced) { voice += n; quietFrom = -1 } else if (quietFrom < 0) quietFrom = at
        recent.addLast(Triple(at, n, rms))
        while (recent.isNotEmpty() && recent.first().first < end - rate) recent.removeFirst()
        // A pause after the minimum: cut in its middle (so far), where nobody is speaking.
        if (quietFrom >= 0 && end - start >= minSamples && end - quietFrom >= pauseSamples) {
            return cut(quietFrom + (end - quietFrom) / 2, end)
        }
        // No pause: cut at the quietest block of the last second, at its middle.
        if (end - start >= maxSamples) {
            val (qAt, qN, _) = recent.minBy { it.third }
            return cut(qAt + qN / 2, end)
        }
        return -1
    }

    /** Voiced samples in the piece the last cut ended. */
    var cutVoice = 0
        private set

    private fun cut(at: Int, end: Int): Int {
        start = at
        cutVoice = voice
        // What's left after the cut is all quiet, or so short its voice hardly counts: the new piece starts with none.
        voice = 0
        quietFrom = if (quietFrom >= 0) maxOf(quietFrom, at) else -1
        recent.clear()
        return at.coerceAtMost(end)
    }
}

/** The raw texts of a dictation's pieces, joined as one: each piece's own spacing trimmed, one space between them. */
internal fun joinPieces(texts: List<String>): String =
    texts.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")

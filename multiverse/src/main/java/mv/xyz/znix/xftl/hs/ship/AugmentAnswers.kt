package mv.xyz.znix.xftl.hs.ship

/**
 * What the mods' GET_AUGMENTATION_VALUE / HAS_AUGMENTATION callbacks made of an augment's own value, kept for one frame.
 * Scripts and the engine ask the same few questions hundreds of times a frame, and with the full mod list one answer runs
 * some fifty callbacks. The engine's value is part of the question, so an augment gained or lost counts at once; only what
 * a script itself bases its answer on can be one frame old.
 */
class AugmentAnswers {
    private class Answer { @JvmField var frame = -1; @JvmField var asked = 0f; @JvmField var value = 0f }
    private val byName = HashMap<String, Answer>()

    /** The answer to [asked] this frame, or NaN when the callbacks have to run. */
    fun get(name: String, asked: Float): Float {
        val a = byName[name] ?: return Float.NaN
        return if (a.frame == frame && a.asked == asked) a.value else Float.NaN
    }

    fun put(name: String, asked: Float, value: Float) {
        val a = byName.getOrPut(name) { Answer() }
        a.frame = frame; a.asked = asked; a.value = value
    }

    companion object {
        private var frame = 0
        /** A new engine step: every answer is asked for again. */
        @JvmStatic fun newFrame() { frame++ }
    }
}

package fr.valkhes.motamot.core.rules

import fr.valkhes.motamot.core.model.Placement

/** A word created or extended by a move, with the points it earns. */
data class FormedWord(val text: String, val score: Int)

enum class InvalidReason {
    NO_TILES,
    SQUARE_TAKEN,
    NOT_ALIGNED,
    HAS_GAP,
    FIRST_MOVE_NOT_ON_CENTER,
    FIRST_MOVE_TOO_SHORT,
    NOT_CONNECTED,
    UNKNOWN_WORDS,
}

/** Result of checking a set of placements against the board and the dictionary. */
sealed class Evaluation {
    data class Valid(
        val placements: List<Placement>,
        val words: List<FormedWord>,
        val score: Int,
        val isBingo: Boolean,
    ) : Evaluation() {
        /** The word read along the direction of play (the longest one formed). */
        val mainWord: String get() = words.maxByOrNull { it.text.length }?.text ?: ""
    }

    data class Invalid(
        val reason: InvalidReason,
        /** Words missing from the dictionary, for [InvalidReason.UNKNOWN_WORDS]. */
        val unknownWords: List<String> = emptyList(),
    ) : Evaluation()
}

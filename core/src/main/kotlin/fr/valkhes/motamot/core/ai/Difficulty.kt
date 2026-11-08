package fr.valkhes.motamot.core.ai

enum class Difficulty {
    /** Follows the human's level and the score gap, so that the game stays winnable. */
    ADAPTIVE,
    EASY,
    MEDIUM,
    HARD,
}

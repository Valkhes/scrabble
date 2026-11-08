package fr.valkhes.motamot.core.rules

/** Constants of the classic game rules. */
object Rules {
    const val RACK_SIZE = 7
    /** Bonus for playing all seven tiles in one turn. */
    const val BINGO_BONUS = 50
    /** Exchanging is only allowed while the bag still holds at least this many tiles. */
    const val MIN_BAG_FOR_EXCHANGE = 7
    /** The game stops after this many consecutive turns without points (3 per player). */
    const val MAX_SCORELESS_TURNS = 6
}

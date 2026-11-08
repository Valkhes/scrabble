package fr.valkhes.motamot.core.model

/** One tile laid on the board during a turn. [letter] is the letter shown, even for a blank. */
data class Placement(val row: Int, val col: Int, val letter: Int, val isBlank: Boolean) {
    /** The rack tile consumed by this placement. */
    val rackTile: Int get() = if (isBlank) TileSet.BLANK else letter
}

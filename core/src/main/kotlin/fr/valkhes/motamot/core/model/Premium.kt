package fr.valkhes.motamot.core.model

/** Bonus squares of the standard 15x15 board. */
enum class Premium(val letterMultiplier: Int, val wordMultiplier: Int) {
    NONE(1, 1),
    DOUBLE_LETTER(2, 1),
    TRIPLE_LETTER(3, 1),
    DOUBLE_WORD(1, 2),
    TRIPLE_WORD(1, 3);

    companion object {
        // T = triple word, D = double word, t = triple letter, d = double letter.
        private val LAYOUT = arrayOf(
            "T..d...T...d..T",
            ".D...t...t...D.",
            "..D...d.d...D..",
            "d..D...d...D..d",
            "....D.....D....",
            ".t...t...t...t.",
            "..d...d.d...d..",
            "T..d...D...d..T",
            "..d...d.d...d..",
            ".t...t...t...t.",
            "....D.....D....",
            "d..D...d...D..d",
            "..D...d.d...D..",
            ".D...t...t...D.",
            "T..d...T...d..T",
        )

        fun at(row: Int, col: Int): Premium = when (LAYOUT[row][col]) {
            'T' -> TRIPLE_WORD
            'D' -> DOUBLE_WORD
            't' -> TRIPLE_LETTER
            'd' -> DOUBLE_LETTER
            else -> NONE
        }
    }
}

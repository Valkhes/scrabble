package fr.valkhes.motamot.core.model

/** The 15x15 grid of letters already played. */
class Board {
    private val letters = IntArray(SIZE * SIZE) { EMPTY }
    private val blanks = BooleanArray(SIZE * SIZE)

    var tileCount: Int = 0
        private set

    val isEmpty: Boolean get() = tileCount == 0

    /** Letter at a square (0..25), or [EMPTY]. Out-of-bounds squares are reported as empty. */
    fun letterAt(row: Int, col: Int): Int =
        if (inBounds(row, col)) letters[row * SIZE + col] else EMPTY

    fun isOccupied(row: Int, col: Int): Boolean = letterAt(row, col) != EMPTY

    fun isBlankAt(row: Int, col: Int): Boolean = inBounds(row, col) && blanks[row * SIZE + col]

    fun place(row: Int, col: Int, letter: Int, isBlank: Boolean) {
        require(inBounds(row, col) && !isOccupied(row, col)) { "Square $row,$col is not free" }
        letters[row * SIZE + col] = letter
        blanks[row * SIZE + col] = isBlank
        tileCount++
    }

    fun hasOccupiedNeighbor(row: Int, col: Int): Boolean =
        isOccupied(row - 1, col) || isOccupied(row + 1, col) ||
            isOccupied(row, col - 1) || isOccupied(row, col + 1)

    companion object {
        const val SIZE = 15
        const val CENTER = 7
        const val EMPTY = -1

        fun inBounds(row: Int, col: Int): Boolean = row in 0 until SIZE && col in 0 until SIZE
    }
}

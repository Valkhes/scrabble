package fr.valkhes.motamot.core.model

/**
 * French tile set (102 tiles). A tile is encoded as an Int: 0..25 for A..Z, [BLANK] for a joker.
 */
object TileSet {
    const val BLANK = 26
    const val ALPHABET_SIZE = 26

    private val VALUES = intArrayOf(
        // A  B  C  D  E  F  G  H  I  J  K   L  M  N  O  P  Q  R  S  T  U  V  W   X   Y   Z
        1, 3, 3, 2, 1, 4, 2, 4, 1, 8, 10, 1, 2, 1, 1, 3, 8, 1, 1, 1, 1, 4, 10, 10, 10, 10
    )

    private val COUNTS = intArrayOf(
        // A  B  C  D  E   F  G  H  I  J  K  L  M  N  O  P  Q  R  S  T  U  V  W  X  Y  Z
        9, 2, 2, 3, 15, 2, 2, 2, 8, 1, 1, 5, 3, 6, 6, 2, 1, 6, 6, 6, 6, 2, 1, 1, 1, 1
    )

    private const val BLANK_COUNT = 2

    /** Point value of a tile (0 for a blank). */
    fun value(tile: Int): Int = if (tile == BLANK) 0 else VALUES[tile]

    /** Point value of a letter as it sits on the board. */
    fun letterValue(letter: Int, isBlank: Boolean): Int = if (isBlank) 0 else VALUES[letter]

    fun letterChar(letter: Int): Char = 'A' + letter

    fun letterIndex(c: Char): Int = c.uppercaseChar() - 'A'

    /** Display character of a rack tile ('?' for a blank). */
    fun tileChar(tile: Int): Char = if (tile == BLANK) '?' else letterChar(tile)

    fun tileFromChar(c: Char): Int = if (c == '?') BLANK else letterIndex(c)

    /** All tiles of a fresh bag, unshuffled. */
    fun fullBag(): MutableList<Int> {
        val bag = ArrayList<Int>(102)
        for (letter in 0 until ALPHABET_SIZE) repeat(COUNTS[letter]) { bag.add(letter) }
        repeat(BLANK_COUNT) { bag.add(BLANK) }
        return bag
    }
}

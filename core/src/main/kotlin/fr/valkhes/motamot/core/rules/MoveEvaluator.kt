package fr.valkhes.motamot.core.rules

import fr.valkhes.motamot.core.dictionary.WordList
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.Placement
import fr.valkhes.motamot.core.model.Premium
import fr.valkhes.motamot.core.model.TileSet

/** Checks that a move follows the rules and computes its score. */
class MoveEvaluator(private val dictionary: WordList) {

    fun evaluate(board: Board, placements: List<Placement>): Evaluation {
        if (placements.isEmpty()) return Evaluation.Invalid(InvalidReason.NO_TILES)

        val newTiles = HashMap<Int, Placement>(placements.size * 2)
        for (p in placements) {
            if (!Board.inBounds(p.row, p.col) || board.isOccupied(p.row, p.col)) {
                return Evaluation.Invalid(InvalidReason.SQUARE_TAKEN)
            }
            if (newTiles.put(key(p.row, p.col), p) != null) {
                return Evaluation.Invalid(InvalidReason.SQUARE_TAKEN)
            }
        }

        val first = placements[0]
        val sameRow = placements.all { it.row == first.row }
        val sameCol = placements.all { it.col == first.col }
        if (!sameRow && !sameCol) return Evaluation.Invalid(InvalidReason.NOT_ALIGNED)
        // A single tile is read horizontally first; its vertical word is handled as a cross word.
        val horizontal = sameRow

        val grid = Overlay(board, newTiles)

        // Every square between the first and last new tile must be filled.
        if (horizontal) {
            val cols = placements.map { it.col }
            for (c in cols.minOrNull()!!..cols.maxOrNull()!!) {
                if (!grid.isFilled(first.row, c)) return Evaluation.Invalid(InvalidReason.HAS_GAP)
            }
        } else {
            val rows = placements.map { it.row }
            for (r in rows.minOrNull()!!..rows.maxOrNull()!!) {
                if (!grid.isFilled(r, first.col)) return Evaluation.Invalid(InvalidReason.HAS_GAP)
            }
        }

        if (board.isEmpty) {
            if (placements.none { it.row == Board.CENTER && it.col == Board.CENTER }) {
                return Evaluation.Invalid(InvalidReason.FIRST_MOVE_NOT_ON_CENTER)
            }
            if (placements.size < 2) return Evaluation.Invalid(InvalidReason.FIRST_MOVE_TOO_SHORT)
        }

        val words = ArrayList<ScannedWord>()
        grid.scanWord(first.row, first.col, horizontal)?.let { words.add(it) }
        for (p in placements) {
            grid.scanWord(p.row, p.col, !horizontal)?.let { words.add(it) }
        }

        if (!board.isEmpty && words.none { it.touchesExistingTile }) {
            return Evaluation.Invalid(InvalidReason.NOT_CONNECTED)
        }
        if (words.isEmpty()) return Evaluation.Invalid(InvalidReason.NOT_CONNECTED)

        val unknown = words.map { it.text }.filter { !dictionary.contains(it) }
        if (unknown.isNotEmpty()) {
            return Evaluation.Invalid(InvalidReason.UNKNOWN_WORDS, unknown.distinct())
        }

        val isBingo = placements.size == Rules.RACK_SIZE
        val formed = words.map { FormedWord(it.text, it.score) }
        val total = formed.sumOf { it.score } + if (isBingo) Rules.BINGO_BONUS else 0
        return Evaluation.Valid(placements, formed, total, isBingo)
    }

    private class ScannedWord(val text: String, val score: Int, val touchesExistingTile: Boolean)

    /** The board as it would look with the new tiles laid on it. */
    private class Overlay(private val board: Board, private val newTiles: Map<Int, Placement>) {

        fun isFilled(row: Int, col: Int): Boolean =
            Board.inBounds(row, col) &&
                (board.isOccupied(row, col) || newTiles.containsKey(key(row, col)))

        /** Reads the word through (row, col) in the given direction; null if it has a single letter. */
        fun scanWord(row: Int, col: Int, horizontal: Boolean): ScannedWord? {
            val dr = if (horizontal) 0 else 1
            val dc = if (horizontal) 1 else 0
            var r = row
            var c = col
            while (isFilled(r - dr, c - dc)) {
                r -= dr
                c -= dc
            }
            val text = StringBuilder()
            var letterSum = 0
            var wordMultiplier = 1
            var touchesExisting = false
            while (isFilled(r, c)) {
                val placed = newTiles[key(r, c)]
                if (placed != null) {
                    val premium = Premium.at(r, c)
                    text.append(TileSet.letterChar(placed.letter))
                    letterSum += TileSet.letterValue(placed.letter, placed.isBlank) * premium.letterMultiplier
                    wordMultiplier *= premium.wordMultiplier
                } else {
                    val letter = board.letterAt(r, c)
                    text.append(TileSet.letterChar(letter))
                    letterSum += TileSet.letterValue(letter, board.isBlankAt(r, c))
                    touchesExisting = true
                }
                r += dr
                c += dc
            }
            if (text.length < 2) return null
            return ScannedWord(text.toString(), letterSum * wordMultiplier, touchesExisting)
        }
    }

    private companion object {
        fun key(row: Int, col: Int): Int = row * Board.SIZE + col
    }
}

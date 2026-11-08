package fr.valkhes.motamot.core.engine

import fr.valkhes.motamot.core.dictionary.Dawg
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.Placement
import fr.valkhes.motamot.core.model.TileSet
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.MoveEvaluator

/**
 * Finds every legal move for a rack, using the Appel & Jacobson algorithm
 * ("The World's Fastest Scrabble Program", 1988) on top of a [Dawg].
 *
 * Rows are searched directly; columns are searched by reading the board transposed.
 */
class MoveGenerator(private val dawg: Dawg, private val evaluator: MoveEvaluator) {

    fun generate(board: Board, rack: List<Int>): List<Evaluation.Valid> {
        val counts = IntArray(TileSet.BLANK + 1)
        for (tile in rack) counts[tile]++

        val found = LinkedHashMap<String, List<Placement>>()
        LineSearch(board, transposed = false, counts, found).run()
        LineSearch(board, transposed = true, counts, found).run()

        val moves = ArrayList<Evaluation.Valid>(found.size)
        for (placements in found.values) {
            val evaluation = evaluator.evaluate(board, placements)
            if (evaluation is Evaluation.Valid) moves.add(evaluation)
        }
        return moves
    }

    /**
     * Searches all lines of the board in one direction. Coordinates are expressed as
     * (line, pos): for the transposed search, line is a column and pos a row.
     */
    private inner class LineSearch(
        private val board: Board,
        private val transposed: Boolean,
        private val counts: IntArray,
        private val found: MutableMap<String, List<Placement>>,
    ) {
        private val size = Board.SIZE
        private val crossChecks = IntArray(size)
        private val isAnchor = BooleanArray(size)

        // Tiles laid during the current search: left part then right part.
        private val leftLetters = IntArray(size)
        private val leftBlanks = BooleanArray(size)
        private var leftLength = 0
        private val rightPositions = IntArray(size)
        private val rightLetters = IntArray(size)
        private val rightBlanks = BooleanArray(size)
        private var rightLength = 0

        private var line = 0
        private var anchor = 0

        private fun letterAt(line: Int, pos: Int): Int =
            if (transposed) board.letterAt(pos, line) else board.letterAt(line, pos)

        private fun isOccupied(line: Int, pos: Int): Boolean = letterAt(line, pos) != Board.EMPTY

        fun run() {
            for (l in 0 until size) {
                line = l
                prepareLine()
                for (a in 0 until size) {
                    if (!isAnchor[a]) continue
                    anchor = a
                    leftLength = 0
                    rightLength = 0
                    if (a > 0 && isOccupied(line, a - 1)) {
                        extendFromBoardPrefix()
                    } else {
                        var limit = 0
                        var p = a - 1
                        while (p >= 0 && !isOccupied(line, p) && !isAnchor[p]) {
                            limit++
                            p--
                        }
                        leftPart(dawg.root, limit)
                    }
                }
            }
        }

        private fun prepareLine() {
            val boardEmpty = board.isEmpty
            for (pos in 0 until size) {
                if (isOccupied(line, pos)) {
                    isAnchor[pos] = false
                    crossChecks[pos] = 0
                    continue
                }
                isAnchor[pos] = if (boardEmpty) {
                    line == Board.CENTER && pos == Board.CENTER
                } else {
                    isOccupied(line - 1, pos) || isOccupied(line + 1, pos) ||
                        isOccupied(line, pos - 1) || isOccupied(line, pos + 1)
                }
                crossChecks[pos] = computeCrossCheck(pos)
            }
        }

        /** Bit mask of the letters that form a valid perpendicular word at (line, pos). */
        private fun computeCrossCheck(pos: Int): Int {
            val above = isOccupied(line - 1, pos)
            val below = isOccupied(line + 1, pos)
            if (!above && !below) return ALL_LETTERS

            var start = line
            while (isOccupied(start - 1, pos)) start--
            var node = dawg.root
            for (l in start until line) {
                val edge = dawg.findEdge(node, letterAt(l, pos))
                if (edge == Dawg.NO_EDGE) return 0
                node = dawg.target(edge)
            }
            var mask = 0
            dawg.forEachEdge(node) { edge ->
                if (suffixCompletesWord(edge, pos)) mask = mask or (1 shl dawg.letter(edge))
            }
            return mask
        }

        /** True if following [edge] then the tiles below (line, pos) spells a complete word. */
        private fun suffixCompletesWord(edge: Int, pos: Int): Boolean {
            var currentEdge = edge
            var l = line + 1
            while (isOccupied(l, pos)) {
                val next = dawg.findEdge(dawg.target(currentEdge), letterAt(l, pos))
                if (next == Dawg.NO_EDGE) return false
                currentEdge = next
                l++
            }
            return dawg.endsWord(currentEdge)
        }

        /** The anchor touches tiles on its left: they form a fixed prefix. */
        private fun extendFromBoardPrefix() {
            var start = anchor - 1
            while (start > 0 && isOccupied(line, start - 1)) start--
            var node = dawg.root
            for (p in start until anchor) {
                val edge = dawg.findEdge(node, letterAt(line, p))
                if (edge == Dawg.NO_EDGE) return
                node = dawg.target(edge)
            }
            extendRight(node, endsWord = false, pos = anchor)
        }

        private fun leftPart(node: Int, limit: Int) {
            extendRight(node, endsWord = false, pos = anchor)
            if (limit == 0) return
            dawg.forEachEdge(node) { edge ->
                val letter = dawg.letter(edge)
                if (counts[letter] > 0) {
                    counts[letter]--
                    pushLeft(letter, false)
                    leftPart(dawg.target(edge), limit - 1)
                    leftLength--
                    counts[letter]++
                }
                if (counts[TileSet.BLANK] > 0) {
                    counts[TileSet.BLANK]--
                    pushLeft(letter, true)
                    leftPart(dawg.target(edge), limit - 1)
                    leftLength--
                    counts[TileSet.BLANK]++
                }
            }
        }

        private fun pushLeft(letter: Int, isBlank: Boolean) {
            leftLetters[leftLength] = letter
            leftBlanks[leftLength] = isBlank
            leftLength++
        }

        private fun extendRight(node: Int, endsWord: Boolean, pos: Int) {
            if (pos >= size || !isOccupied(line, pos)) {
                if (endsWord && pos > anchor) record()
                if (pos >= size || node == 0) return
                val allowed = crossChecks[pos]
                dawg.forEachEdge(node) { edge ->
                    val letter = dawg.letter(edge)
                    if (allowed and (1 shl letter) != 0) {
                        if (counts[letter] > 0) {
                            counts[letter]--
                            pushRight(pos, letter, false)
                            extendRight(dawg.target(edge), dawg.endsWord(edge), pos + 1)
                            rightLength--
                            counts[letter]++
                        }
                        if (counts[TileSet.BLANK] > 0) {
                            counts[TileSet.BLANK]--
                            pushRight(pos, letter, true)
                            extendRight(dawg.target(edge), dawg.endsWord(edge), pos + 1)
                            rightLength--
                            counts[TileSet.BLANK]++
                        }
                    }
                }
            } else {
                val edge = dawg.findEdge(node, letterAt(line, pos))
                if (edge != Dawg.NO_EDGE) extendRight(dawg.target(edge), dawg.endsWord(edge), pos + 1)
            }
        }

        private fun pushRight(pos: Int, letter: Int, isBlank: Boolean) {
            rightPositions[rightLength] = pos
            rightLetters[rightLength] = letter
            rightBlanks[rightLength] = isBlank
            rightLength++
        }

        private fun record() {
            val placements = ArrayList<Placement>(leftLength + rightLength)
            for (i in 0 until leftLength) {
                placements.add(placementAt(anchor - leftLength + i, leftLetters[i], leftBlanks[i]))
            }
            for (i in 0 until rightLength) {
                placements.add(placementAt(rightPositions[i], rightLetters[i], rightBlanks[i]))
            }
            // A single tile can be found from both directions: keep one copy.
            val key = placements.sortedWith(compareBy({ it.row }, { it.col }))
                .joinToString(";") { "${it.row},${it.col},${it.letter},${it.isBlank}" }
            if (!found.containsKey(key)) found[key] = placements
        }

        private fun placementAt(pos: Int, letter: Int, isBlank: Boolean): Placement =
            if (transposed) Placement(pos, line, letter, isBlank) else Placement(line, pos, letter, isBlank)
    }

    private companion object {
        const val ALL_LETTERS = (1 shl 26) - 1
    }
}

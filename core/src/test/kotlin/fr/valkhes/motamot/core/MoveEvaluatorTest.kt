package fr.valkhes.motamot.core

import fr.valkhes.motamot.core.TestDictionary.word
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.Placement
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.InvalidReason
import fr.valkhes.motamot.core.rules.MoveEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveEvaluatorTest {
    private val evaluator = MoveEvaluator(TestDictionary.dawg)

    private fun Board.lay(placements: List<Placement>) =
        placements.forEach { place(it.row, it.col, it.letter, it.isBlank) }

    private fun reasonOf(board: Board, placements: List<Placement>): InvalidReason =
        (evaluator.evaluate(board, placements) as Evaluation.Invalid).reason

    @Test
    fun firstMoveDoublesAndUsesLetterBonus() {
        // M on (7,3) double letter: 2*2=4, A I S O N = 5, centre doubles the word: 18.
        val result = evaluator.evaluate(Board(), word("MAISON", 7, 3)) as Evaluation.Valid
        assertEquals(18, result.score)
        assertEquals("MAISON", result.mainWord)
    }

    @Test
    fun blankScoresZero() {
        // Blank M: A I S O N = 5, doubled: 10.
        val result = evaluator.evaluate(Board(), word("mAISON", 7, 3)) as Evaluation.Valid
        assertEquals(10, result.score)
    }

    @Test
    fun bingoAddsFiftyPoints() {
        // MAISONS from (7,7): centre double word, (7,11) double letter on O.
        // M2 A1 I1 S1 O1*2 N1 S1 = 9, x2 = 18, +50 = 68.
        val result = evaluator.evaluate(Board(), word("MAISONS", 7, 7)) as Evaluation.Valid
        assertTrue(result.isBingo)
        assertEquals(68, result.score)
    }

    @Test
    fun extendingAWordCountsExistingTilesWithoutTheirBonus() {
        val board = Board()
        board.lay(word("MAISON", 7, 3))
        // Adding S at (7,9): MAISONS = 2+1+1+1+1+1+1 = 8, no bonus on (7,9).
        val result = evaluator.evaluate(board, word("S", 7, 9)) as Evaluation.Valid
        assertEquals(listOf("MAISONS"), result.words.map { it.text })
        assertEquals(8, result.score)
    }

    @Test
    fun countsCrossWords() {
        val board = Board()
        board.lay(word("MAISON", 7, 3))
        // "OS" down from the O at (7,7): only S is new, on (8,7) with no bonus -> 2.
        val result = evaluator.evaluate(board, word("S", 8, 7)) as Evaluation.Valid
        assertEquals(listOf("OS"), result.words.map { it.text })
        assertEquals(2, result.score)
    }

    @Test
    fun rejectsIllegalMoves() {
        val empty = Board()
        assertEquals(InvalidReason.FIRST_MOVE_NOT_ON_CENTER, reasonOf(empty, word("MAISON", 0, 0)))
        assertEquals(InvalidReason.NO_TILES, reasonOf(empty, emptyList()))
        assertEquals(
            InvalidReason.NOT_ALIGNED,
            reasonOf(empty, listOf(Placement(7, 7, 0, false), Placement(8, 8, 0, false)))
        )
        assertEquals(
            InvalidReason.HAS_GAP,
            reasonOf(empty, listOf(Placement(7, 7, 0, false), Placement(7, 9, 0, false)))
        )

        val board = Board()
        board.lay(word("MAISON", 7, 3))
        assertEquals(InvalidReason.NOT_CONNECTED, reasonOf(board, word("OS", 0, 0)))
        assertEquals(InvalidReason.SQUARE_TAKEN, reasonOf(board, word("S", 7, 3)))
        val unknown = evaluator.evaluate(board, word("X", 7, 9)) as Evaluation.Invalid
        assertEquals(InvalidReason.UNKNOWN_WORDS, unknown.reason)
        assertEquals(listOf("MAISONX"), unknown.unknownWords)
    }
}

package fr.valkhes.motamot.core

import fr.valkhes.motamot.core.TestDictionary.word
import fr.valkhes.motamot.core.engine.MoveGenerator
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.TileSet
import fr.valkhes.motamot.core.rules.MoveEvaluator
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveGeneratorTest {
    private val evaluator = MoveEvaluator(TestDictionary.dawg)
    private val generator = MoveGenerator(TestDictionary.dawg, evaluator)

    private fun rack(letters: String) = letters.map { TileSet.tileFromChar(it) }

    @Test
    fun findsBingoOnEmptyBoard() {
        val moves = generator.generate(Board(), rack("MAISONS"))
        assertTrue(moves.any { it.isBingo && it.mainWord == "MAISONS" })
        assertTrue(moves.all { m -> m.placements.any { it.row == 7 && it.col == 7 } })
    }

    @Test
    fun findsHooksAndCrossWords() {
        val board = Board()
        word("MAISON", 7, 3).forEach { board.place(it.row, it.col, it.letter, it.isBlank) }
        val moves = generator.generate(board, rack("SEXTANT"))
        assertTrue(moves.any { it.words.any { w -> w.text == "MAISONS" } })
        assertTrue(moves.size > 50)
    }

    @Test
    fun handlesBlanks() {
        val moves = generator.generate(Board(), rack("??"))
        // Every two-letter word can be made with two blanks, for 0 points.
        assertTrue(moves.any { it.mainWord == "QI" && it.score == 0 })
    }
}

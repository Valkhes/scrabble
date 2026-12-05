package fr.valkhes.motamot.core

import fr.valkhes.motamot.core.ai.AiContext
import fr.valkhes.motamot.core.ai.AiDecision
import fr.valkhes.motamot.core.ai.AiPlayer
import fr.valkhes.motamot.core.ai.Difficulty
import fr.valkhes.motamot.core.ai.SkillProfile
import fr.valkhes.motamot.core.engine.MoveGenerator
import fr.valkhes.motamot.core.game.Game
import fr.valkhes.motamot.core.game.GameSerializer
import fr.valkhes.motamot.core.game.Player
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.MoveEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Plays complete computer-vs-computer games and checks the rules hold all along. */
class GameSimulationTest {
    private val evaluator = MoveEvaluator(TestDictionary.dawg)
    private val generator = MoveGenerator(TestDictionary.dawg, evaluator)

    /** Largest lead the computer had at any point of the last game played out. */
    private var maxComputerLead = 0

    private fun playOut(seed: Int, difficulties: Map<Player, Difficulty>): Game {
        maxComputerLead = 0
        val random = Random(seed)
        val game = Game.newGame(random)
        val ai = AiPlayer(generator, random)
        val skill = SkillProfile()
        var turns = 0
        while (!game.isOver) {
            val player = game.currentPlayer
            val context = AiContext(
                game.board, game.rack(player), game.bagSize,
                game.score(player), game.score(player.opponent),
                difficulties.getValue(player), skill, game.pacingSeed,
            )
            when (val decision = ai.decide(context)) {
                is AiDecision.Play -> {
                    val result = game.play(player, decision.move.placements, evaluator)
                    assertTrue("Generated move rejected: $result", result is Evaluation.Valid)
                    assertEquals(decision.move.score, (result as Evaluation.Valid).score)
                    if (player == Player.HUMAN) skill.recordTurn(result.score)
                }
                is AiDecision.Exchange -> {
                    assertTrue(game.exchange(player, decision.tiles))
                    if (player == Player.HUMAN) skill.recordTurn(0)
                }
                AiDecision.Pass -> {
                    game.pass(player)
                    if (player == Player.HUMAN) skill.recordTurn(0)
                }
            }
            assertEquals("Tiles must be conserved", 102, tileCount(game))
            maxComputerLead = maxOf(maxComputerLead, game.score(Player.COMPUTER) - game.score(Player.HUMAN))
            turns++
            assertTrue("Game does not end", turns < 200)

            if (turns % 7 == 0) {
                val text = GameSerializer.write(game)
                val copy = GameSerializer.read(text)
                assertNotNull(copy)
                assertEquals(text, GameSerializer.write(copy!!))
            }
        }
        return game
    }

    private fun tileCount(game: Game): Int =
        game.board.tileCount + game.bagSize + game.rack(Player.HUMAN).size + game.rack(Player.COMPUTER).size

    @Test
    fun hardGamesFinishAndFollowTheRules() {
        repeat(20) { seed ->
            val game = playOut(seed, mapOf(Player.HUMAN to Difficulty.HARD, Player.COMPUTER to Difficulty.HARD))
            assertEquals(game.result!!.humanScore, game.score(Player.HUMAN))
            assertTrue(game.board.tileCount > 40)
        }
    }

    /** Human win count and average absolute final gap of the adaptive computer against [humanLevel]. */
    private fun adaptiveStats(humanLevel: Difficulty, games: Int): Pair<Int, Int> {
        var humanWins = 0
        var totalGap = 0
        var computerLedGames = 0
        repeat(games) { seed ->
            val result = playOut(
                1000 + seed,
                mapOf(Player.HUMAN to humanLevel, Player.COMPUTER to Difficulty.ADAPTIVE)
            ).result!!
            if (result.winner == Player.HUMAN) humanWins++
            if (maxComputerLead >= 15) computerLedGames++
            totalGap += kotlin.math.abs(result.computerScore - result.humanScore)
        }
        println(
            "Adaptive vs $humanLevel human: human wins $humanWins/$games, average gap ${totalGap / games}, " +
                "computer led by 15+ in $computerLedGames/$games games"
        )
        lastComputerLedGames = computerLedGames
        return humanWins to totalGap / games
    }

    private var lastComputerLedGames = 0

    @Test
    fun adaptiveOpponentKeepsGamesCloseAndBeatable() {
        val games = 30
        // A weak player should win about two games out of three, and games should stay close.
        val (weakWins, weakGap) = adaptiveStats(Difficulty.EASY, games)
        assertTrue("Weak player won only $weakWins/$games", weakWins >= games * 6 / 10)
        assertTrue("Games against a weak player are not close (gap $weakGap)", weakGap <= 40)
        // ...but the computer should not always trail: it takes the lead at some point in most games.
        assertTrue("Computer led in only $lastComputerLedGames/$games games", lastComputerLedGames >= games / 2)

        val (mediumWins, mediumGap) = adaptiveStats(Difficulty.MEDIUM, games)
        assertTrue("Medium player won only $mediumWins/$games", mediumWins >= games * 6 / 10)
        assertTrue("Games against a medium player are not close (gap $mediumGap)", mediumGap <= 40)

        // Against the strongest play the computer simply gives its best; it must not freeze or crash.
        adaptiveStats(Difficulty.HARD, 10)
    }

    @Test
    fun timesMoveGenerationOnABusyBoard() {
        val game = playOut(42, mapOf(Player.HUMAN to Difficulty.HARD, Player.COMPUTER to Difficulty.HARD))
        val start = System.nanoTime()
        val moves = generator.generate(game.board, listOf(0, 4, 8, 18, 19, 26, 26))
        val ms = (System.nanoTime() - start) / 1_000_000
        println("Two-blank rack on a full board: ${moves.size} moves in $ms ms")
    }
}

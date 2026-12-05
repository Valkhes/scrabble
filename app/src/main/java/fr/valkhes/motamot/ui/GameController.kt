package fr.valkhes.motamot.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import fr.valkhes.motamot.core.ai.AiContext
import fr.valkhes.motamot.core.ai.AiDecision
import fr.valkhes.motamot.core.ai.AiPlayer
import fr.valkhes.motamot.core.ai.Difficulty
import fr.valkhes.motamot.core.dictionary.Dawg
import fr.valkhes.motamot.core.engine.MoveGenerator
import fr.valkhes.motamot.core.game.Game
import fr.valkhes.motamot.core.game.Player
import fr.valkhes.motamot.core.game.TurnRecord
import fr.valkhes.motamot.core.model.Placement
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.MoveEvaluator
import fr.valkhes.motamot.data.GameStorage
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Runs the game for the screen: applies the human's actions, plays the computer's turns
 * on a background thread, and saves after every change. All callbacks arrive on the main thread.
 */
class GameController(
    dawg: Dawg,
    private val storage: GameStorage,
    private val listener: Listener,
) {
    interface Listener {
        /** The game changed (new turn, new game, scores...). */
        fun onGameChanged(game: Game)
        fun onComputerThinking()
        fun onComputerPlayed(turn: TurnRecord)
        fun onGameOver(game: Game)
    }

    private val evaluator = MoveEvaluator(dawg)
    private val generator = MoveGenerator(dawg, evaluator)
    private val ai = AiPlayer(generator)
    private val skill = storage.loadSkill()
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var released = false
    /** Incremented on each new game so that a late computer move is never applied to the wrong game. */
    private var generation = 0

    var game: Game = Game.newGame()
        private set

    var isComputerThinking = false
        private set

    var difficulty: Difficulty
        get() = storage.difficulty
        set(value) {
            storage.difficulty = value
        }

    val isHumanTurn: Boolean get() = !game.isOver && game.currentPlayer == Player.HUMAN && !isComputerThinking

    /** Resumes the saved game, or starts a new one. */
    fun start() {
        val saved = storage.loadGame()
        if (saved != null && !saved.isOver) {
            game = saved
            listener.onGameChanged(game)
            if (game.currentPlayer == Player.COMPUTER) playComputerTurn()
        } else {
            newGame()
        }
    }

    fun newGame() {
        generation++
        isComputerThinking = false
        game = Game.newGame()
        save()
        listener.onGameChanged(game)
        if (game.currentPlayer == Player.COMPUTER) playComputerTurn()
    }

    /** Checks the tiles the human has laid, without playing them. */
    fun preview(placements: List<Placement>): Evaluation = evaluator.evaluate(game.board, placements)

    /** Plays the human's tiles. Returns the evaluation (the game is unchanged if it is invalid). */
    fun submit(placements: List<Placement>, usedHint: Boolean): Evaluation {
        if (!isHumanTurn) return evaluator.evaluate(game.board, placements)
        val result = game.play(Player.HUMAN, placements, evaluator)
        if (result is Evaluation.Valid) {
            // A suggested move says little about the player's own level.
            skill.recordTurn(if (usedHint) result.score / 2 else result.score)
            afterHumanTurn()
        }
        return result
    }

    fun exchange(tiles: List<Int>): Boolean {
        if (!isHumanTurn || !game.exchange(Player.HUMAN, tiles)) return false
        skill.recordTurn(0)
        afterHumanTurn()
        return true
    }

    fun pass() {
        if (!isHumanTurn) return
        game.pass(Player.HUMAN)
        skill.recordTurn(0)
        afterHumanTurn()
    }

    /** Finds the best move for the human's rack, on a background thread. */
    fun findHint(callback: (Evaluation.Valid?) -> Unit) {
        val board = game.board
        val rack = game.rack(Player.HUMAN).toList()
        val gen = generation
        val turn = game.history.size
        worker.execute {
            val best = generator.generate(board, rack).maxByOrNull { it.score }
            mainHandler.post {
                if (!released && gen == generation && turn == game.history.size) callback(best)
            }
        }
    }

    fun save() {
        storage.saveGame(game)
        storage.saveSkill(skill)
    }

    /** Stops background work; call when the screen is destroyed. */
    fun release() {
        released = true
        worker.shutdownNow()
    }

    private fun afterHumanTurn() {
        save()
        listener.onGameChanged(game)
        if (game.isOver) {
            listener.onGameOver(game)
        } else if (game.currentPlayer == Player.COMPUTER) {
            playComputerTurn()
        }
    }

    private fun playComputerTurn() {
        isComputerThinking = true
        listener.onComputerThinking()
        val gen = generation
        val context = AiContext(
            board = game.board,
            rack = game.rack(Player.COMPUTER).toList(),
            bagSize = game.bagSize,
            ownScore = game.score(Player.COMPUTER),
            opponentScore = game.score(Player.HUMAN),
            difficulty = difficulty,
            opponentSkill = skill,
            pacingSeed = game.pacingSeed,
        )
        val startedAt = SystemClock.uptimeMillis()
        worker.execute {
            val decision = ai.decide(context)
            // A human-like pause, a little different each turn, so the move does not feel instantaneous.
            val thinkingTime = MIN_THINKING_MS + Random.nextLong(EXTRA_THINKING_MS + 1)
            val delay = (thinkingTime - (SystemClock.uptimeMillis() - startedAt)).coerceAtLeast(0)
            mainHandler.postDelayed({ applyComputerDecision(decision, gen) }, delay)
        }
    }

    private fun applyComputerDecision(decision: AiDecision, gen: Int) {
        if (released || gen != generation) return
        isComputerThinking = false
        when (decision) {
            is AiDecision.Play -> game.play(Player.COMPUTER, decision.move.placements, evaluator)
            is AiDecision.Exchange -> if (!game.exchange(Player.COMPUTER, decision.tiles)) game.pass(Player.COMPUTER)
            AiDecision.Pass -> game.pass(Player.COMPUTER)
        }
        save()
        game.lastTurn?.let { listener.onComputerPlayed(it) }
        listener.onGameChanged(game)
        if (game.isOver) listener.onGameOver(game)
    }

    private companion object {
        const val MIN_THINKING_MS = 2000L
        const val EXTRA_THINKING_MS = 2000L
    }
}

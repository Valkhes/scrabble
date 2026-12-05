package fr.valkhes.motamot.core.ai

import fr.valkhes.motamot.core.engine.MoveGenerator
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.TileSet
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.Rules
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** What the computer decides to do on its turn. */
sealed class AiDecision {
    data class Play(val move: Evaluation.Valid) : AiDecision()
    data class Exchange(val tiles: List<Int>) : AiDecision()
    object Pass : AiDecision()
}

/** Everything the computer needs to know to pick a move. */
class AiContext(
    val board: Board,
    val rack: List<Int>,
    val bagSize: Int,
    val ownScore: Int,
    val opponentScore: Int,
    val difficulty: Difficulty,
    val opponentSkill: SkillProfile,
    /** [fr.valkhes.motamot.core.game.Game.pacingSeed] of the current game. */
    val pacingSeed: Int = 0,
)

/**
 * Picks a move whose score is close to a target that depends on the difficulty.
 * It never tries to block or to keep good tiles: it plays like a casual player.
 */
class AiPlayer(private val generator: MoveGenerator, private val random: Random = Random.Default) {

    fun decide(context: AiContext): AiDecision {
        val moves = generator.generate(context.board, context.rack)
        if (moves.isEmpty()) return fallback(context)

        if (context.difficulty == Difficulty.HARD) {
            return AiDecision.Play(moves.maxByOrNull { it.score }!!)
        }

        val target = targetScore(context)
        // Small penalty for using blanks on modest moves: a casual player keeps them.
        val ranked = moves.sortedBy { move ->
            abs(move.score - target) + 4.0 * move.placements.count { it.isBlank }
        }
        val pick = ranked[random.nextInt(minOf(CANDIDATES, ranked.size))]
        return AiDecision.Play(pick)
    }

    /** Points the computer aims for this turn. */
    fun targetScore(context: AiContext): Double = when (context.difficulty) {
        Difficulty.EASY -> 8.0 + random.nextInt(6)
        Difficulty.MEDIUM -> 16.0 + random.nextInt(8)
        Difficulty.HARD -> Double.MAX_VALUE
        Difficulty.ADAPTIVE -> adaptiveTarget(context)
    }

    /**
     * Rubber band on the current score: start from what the human scores per turn, then add or
     * remove points to steer the gap towards [desiredLead].
     * Ahead of that, the computer plays small words; behind it, it looks for big ones.
     */
    private fun adaptiveTarget(context: AiContext): Double {
        val lead = context.ownScore - context.opponentScore
        val correction = CATCH_UP_RATE * (desiredLead(context) - lead)
        return (context.opponentSkill.averageTurnScore + correction).coerceIn(MIN_TARGET, MAX_TARGET)
    }

    /**
     * The gap the adaptive computer aims for, which changes during the game so it is not always
     * behind: a slow wave between +[SWING] and -[SWING] points (its timing differs from game to
     * game), then a steady return to [FINAL_LEAD] as the bag empties, so the human usually wins.
     */
    fun desiredLead(context: AiContext): Double {
        val progress = (1.0 - context.bagSize / BAG_AFTER_DEAL).coerceIn(0.0, 1.0)
        val phase = (context.pacingSeed % 1000) / 1000.0
        val wave = SWING * sin(2 * PI * (progress * WAVES_PER_GAME + phase))
        val ending = ((progress - ENDING_START) / (1.0 - ENDING_START)).coerceIn(0.0, 1.0)
        return wave * (1.0 - ending) + FINAL_LEAD * ending
    }

    private fun fallback(context: AiContext): AiDecision {
        if (context.bagSize < Rules.MIN_BAG_FOR_EXCHANGE) return AiDecision.Pass
        // Keep at most one blank and the most common letters, swap the rest.
        val keep = context.rack.filter { it == TileSet.BLANK || it in COMMON_LETTERS }.take(3)
        val toSwap = context.rack.toMutableList()
        keep.forEach { toSwap.remove(it) }
        return AiDecision.Exchange(if (toSwap.isEmpty()) context.rack else toSwap)
    }

    private companion object {
        const val CANDIDATES = 3

        // Adaptive pacing (see desiredLead). Leads are computer minus human: negative means it trails.
        const val SWING = 25.0
        const val WAVES_PER_GAME = 1.2
        /** Share of the game (by tiles drawn) after which the computer drifts back to [FINAL_LEAD]. */
        const val ENDING_START = 0.7
        const val FINAL_LEAD = -20.0
        /** Tiles left in the bag once both racks are filled. */
        const val BAG_AFTER_DEAL = 88.0
        /** Share of the gap the adaptive computer tries to close in one turn. */
        const val CATCH_UP_RATE = 0.5
        const val MIN_TARGET = 2.0
        /** Above any real move: when far behind, the computer simply plays its best moves. */
        const val MAX_TARGET = 200.0
        val COMMON_LETTERS = setOf(0, 4, 8, 13, 14, 17, 18, 19, 20) // A E I N O R S T U
    }
}

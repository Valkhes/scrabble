package fr.valkhes.motamot.core.ai

import fr.valkhes.motamot.core.engine.MoveGenerator
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.TileSet
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.Rules
import kotlin.math.abs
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
     * remove points to steer the gap towards [ADAPTIVE_TARGET_LEAD] (slightly behind the human).
     * Ahead, the computer plays small words; behind, it looks for big ones.
     */
    private fun adaptiveTarget(context: AiContext): Double {
        val lead = context.ownScore - context.opponentScore
        val correction = CATCH_UP_RATE * (ADAPTIVE_TARGET_LEAD - lead)
        return (context.opponentSkill.averageTurnScore + correction).coerceIn(MIN_TARGET, MAX_TARGET)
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

        /** Gap the adaptive computer steers towards: negative means it trails the human. */
        const val ADAPTIVE_TARGET_LEAD = -20
        /** Share of the gap the adaptive computer tries to close in one turn. */
        const val CATCH_UP_RATE = 0.5
        const val MIN_TARGET = 2.0
        /** Above any real move: when far behind, the computer simply plays its best moves. */
        const val MAX_TARGET = 200.0
        val COMMON_LETTERS = setOf(0, 4, 8, 13, 14, 17, 18, 19, 20) // A E I N O R S T U
    }
}

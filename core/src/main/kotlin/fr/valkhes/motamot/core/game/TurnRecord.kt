package fr.valkhes.motamot.core.game

import fr.valkhes.motamot.core.model.Placement

enum class TurnKind { PLAY, EXCHANGE, PASS }

/** What happened during one turn, for display and for saving. */
data class TurnRecord(
    val player: Player,
    val kind: TurnKind,
    val score: Int = 0,
    val words: List<String> = emptyList(),
    val placements: List<Placement> = emptyList(),
    /** Number of tiles swapped, for an exchange. */
    val exchangedCount: Int = 0,
)

/** Final standings once the game is over. */
data class GameResult(
    val humanScore: Int,
    val computerScore: Int,
    /** Points removed from each player for tiles left on their rack. */
    val humanRackPenalty: Int,
    val computerRackPenalty: Int,
    /** The player who emptied their rack, or null if the game ended on scoreless turns. */
    val finisher: Player?,
) {
    val winner: Player?
        get() = when {
            humanScore > computerScore -> Player.HUMAN
            computerScore > humanScore -> Player.COMPUTER
            else -> null
        }
}

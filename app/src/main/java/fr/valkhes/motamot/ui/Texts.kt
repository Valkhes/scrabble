package fr.valkhes.motamot.ui

import android.content.res.Resources
import fr.valkhes.motamot.R
import fr.valkhes.motamot.core.ai.Difficulty
import fr.valkhes.motamot.core.game.TurnKind
import fr.valkhes.motamot.core.game.TurnRecord
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.InvalidReason

/** Turns game events into the French sentences shown to the player. */
class Texts(private val res: Resources) {

    fun points(count: Int): String = res.getQuantityString(R.plurals.points, count, count)

    fun preview(move: Evaluation.Valid): String {
        val others = move.words.size - 1
        val text = if (others <= 0) {
            res.getString(R.string.preview_valid, move.mainWord, points(move.score))
        } else {
            val otherWords = res.getQuantityString(R.plurals.other_words, others, others)
            res.getString(R.string.preview_valid_more, move.mainWord, otherWords, points(move.score))
        }
        return if (move.isBingo) text + "\n" + res.getString(R.string.msg_bingo) else text
    }

    fun hint(move: Evaluation.Valid): String = res.getString(R.string.hint_found, move.mainWord, points(move.score))

    fun invalid(evaluation: Evaluation.Invalid): String = when (evaluation.reason) {
        InvalidReason.NO_TILES -> res.getString(R.string.msg_your_turn)
        InvalidReason.SQUARE_TAKEN -> res.getString(R.string.invalid_square_taken)
        InvalidReason.NOT_ALIGNED -> res.getString(R.string.invalid_not_aligned)
        InvalidReason.HAS_GAP -> res.getString(R.string.invalid_has_gap)
        InvalidReason.FIRST_MOVE_NOT_ON_CENTER -> res.getString(R.string.invalid_first_move_center)
        InvalidReason.FIRST_MOVE_TOO_SHORT -> res.getString(R.string.invalid_first_move_short)
        InvalidReason.NOT_CONNECTED -> res.getString(R.string.invalid_not_connected)
        InvalidReason.UNKNOWN_WORDS ->
            if (evaluation.unknownWords.size == 1) {
                res.getString(R.string.invalid_unknown_word, evaluation.unknownWords[0])
            } else {
                res.getString(R.string.invalid_unknown_words, evaluation.unknownWords.joinToString(", ") { "« $it »" })
            }
    }

    fun humanPlayed(move: Evaluation.Valid): String =
        res.getString(R.string.msg_you_played, move.mainWord, points(move.score))

    fun computerTurn(turn: TurnRecord): String = when (turn.kind) {
        TurnKind.PLAY -> {
            val word = turn.words.maxByOrNull { it.length } ?: ""
            val text = res.getString(R.string.msg_computer_played, word, points(turn.score))
            if (turn.placements.size == 7) text + " " + res.getString(R.string.msg_bingo) else text
        }
        TurnKind.EXCHANGE -> res.getQuantityString(R.plurals.computer_exchanged, turn.exchangedCount, turn.exchangedCount)
        TurnKind.PASS -> res.getString(R.string.msg_computer_passed)
    }

    fun levelName(difficulty: Difficulty): String = res.getString(
        when (difficulty) {
            Difficulty.ADAPTIVE -> R.string.level_short_adaptive
            Difficulty.EASY -> R.string.level_short_easy
            Difficulty.MEDIUM -> R.string.level_short_medium
            Difficulty.HARD -> R.string.level_short_hard
        }
    )
}

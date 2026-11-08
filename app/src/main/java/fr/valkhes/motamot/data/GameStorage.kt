package fr.valkhes.motamot.data

import android.content.Context
import fr.valkhes.motamot.core.ai.Difficulty
import fr.valkhes.motamot.core.ai.SkillProfile
import fr.valkhes.motamot.core.game.Game
import fr.valkhes.motamot.core.game.GameSerializer

/** Persists the current game, the chosen difficulty and the player's skill estimate. */
class GameStorage(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadGame(): Game? = prefs.getString(KEY_GAME, null)?.let { GameSerializer.read(it) }

    fun saveGame(game: Game) {
        prefs.edit().putString(KEY_GAME, GameSerializer.write(game)).apply()
    }

    var difficulty: Difficulty
        get() = prefs.getString(KEY_DIFFICULTY, null)
            ?.let { name -> Difficulty.values().firstOrNull { it.name == name } }
            ?: Difficulty.ADAPTIVE
        set(value) {
            prefs.edit().putString(KEY_DIFFICULTY, value.name).apply()
        }

    fun loadSkill(): SkillProfile = SkillProfile(
        averageTurnScore = prefs.getFloat(KEY_SKILL_AVERAGE, SkillProfile.DEFAULT_AVERAGE.toFloat()).toDouble(),
        turnsObserved = prefs.getInt(KEY_SKILL_TURNS, 0),
    )

    fun saveSkill(skill: SkillProfile) {
        prefs.edit()
            .putFloat(KEY_SKILL_AVERAGE, skill.averageTurnScore.toFloat())
            .putInt(KEY_SKILL_TURNS, skill.turnsObserved)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "mot_a_mot"
        const val KEY_GAME = "current_game"
        const val KEY_DIFFICULTY = "difficulty"
        const val KEY_SKILL_AVERAGE = "skill_average"
        const val KEY_SKILL_TURNS = "skill_turns"
    }
}

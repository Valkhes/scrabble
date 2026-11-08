package fr.valkhes.motamot.core.ai

/**
 * Running estimate of the human's strength: an exponential moving average of the points
 * scored per turn. It is kept across games so the opponent starts at the right level.
 */
class SkillProfile(averageTurnScore: Double = DEFAULT_AVERAGE, turnsObserved: Int = 0) {

    var averageTurnScore: Double = averageTurnScore
        private set

    var turnsObserved: Int = turnsObserved
        private set

    /** Records one human turn (a pass or an exchange counts as 0 points). */
    fun recordTurn(points: Int) {
        // Learn quickly at first, then smooth out.
        val weight = if (turnsObserved < 10) 0.3 else SMOOTHING
        averageTurnScore += weight * (points - averageTurnScore)
        turnsObserved++
    }

    companion object {
        const val DEFAULT_AVERAGE = 12.0
        private const val SMOOTHING = 0.15
    }
}

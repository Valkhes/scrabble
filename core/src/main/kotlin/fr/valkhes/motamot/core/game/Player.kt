package fr.valkhes.motamot.core.game

enum class Player {
    HUMAN,
    COMPUTER;

    val opponent: Player get() = if (this == HUMAN) COMPUTER else HUMAN
}

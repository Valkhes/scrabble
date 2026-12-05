package fr.valkhes.motamot.core.game

import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.Placement
import fr.valkhes.motamot.core.model.TileSet
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.core.rules.MoveEvaluator
import fr.valkhes.motamot.core.rules.Rules
import kotlin.random.Random

/** State and turn flow of a two-player game (human against computer). */
class Game internal constructor(
    val board: Board,
    internal val bag: MutableList<Int>,
    internal val racks: Map<Player, MutableList<Int>>,
    internal val scores: MutableMap<Player, Int>,
    currentPlayer: Player,
    scorelessTurns: Int,
    internal val turns: MutableList<TurnRecord>,
    result: GameResult?,
    /** Random value drawn once per game; the computer uses it to vary how the game unfolds. */
    val pacingSeed: Int = 0,
) {
    var random: Random = Random.Default

    var currentPlayer: Player = currentPlayer
        private set

    var scorelessTurns: Int = scorelessTurns
        private set

    var result: GameResult? = result
        private set

    val isOver: Boolean get() = result != null
    val bagSize: Int get() = bag.size
    val history: List<TurnRecord> get() = turns
    val lastTurn: TurnRecord? get() = turns.lastOrNull()

    fun rack(player: Player): List<Int> = racks.getValue(player)
    fun score(player: Player): Int = scores.getValue(player)
    fun canExchange(): Boolean = bag.size >= Rules.MIN_BAG_FOR_EXCHANGE

    /**
     * Plays tiles for [player]. Returns the evaluation; the game only changes when it is valid.
     * The tiles must come from the player's rack.
     */
    fun play(player: Player, placements: List<Placement>, evaluator: MoveEvaluator): Evaluation {
        checkTurn(player)
        val rack = racks.getValue(player)
        val remaining = rack.toMutableList()
        for (p in placements) {
            require(remaining.remove(p.rackTile)) { "Tile ${TileSet.tileChar(p.rackTile)} is not on the rack" }
        }
        val evaluation = evaluator.evaluate(board, placements)
        if (evaluation !is Evaluation.Valid) return evaluation

        for (p in placements) {
            board.place(p.row, p.col, p.letter, p.isBlank)
            rack.remove(p.rackTile)
        }
        scores[player] = score(player) + evaluation.score
        refill(rack)
        turns.add(
            TurnRecord(
                player, TurnKind.PLAY, evaluation.score,
                evaluation.words.map { it.text }, placements,
            )
        )
        scorelessTurns = if (evaluation.score == 0) scorelessTurns + 1 else 0

        if (bag.isEmpty() && rack.isEmpty()) finish(finisher = player) else endTurn()
        return evaluation
    }

    /** Swaps tiles with the bag. Only allowed while the bag holds at least seven tiles. */
    fun exchange(player: Player, tiles: List<Int>): Boolean {
        checkTurn(player)
        if (!canExchange() || tiles.isEmpty()) return false
        val rack = racks.getValue(player)
        val remaining = rack.toMutableList()
        if (!tiles.all { remaining.remove(it) }) return false

        tiles.forEach { rack.remove(it) }
        refill(rack)
        bag.addAll(tiles)
        bag.shuffle(random)
        turns.add(TurnRecord(player, TurnKind.EXCHANGE, exchangedCount = tiles.size))
        scorelessTurns++
        endTurn()
        return true
    }

    fun pass(player: Player) {
        checkTurn(player)
        turns.add(TurnRecord(player, TurnKind.PASS))
        scorelessTurns++
        endTurn()
    }

    private fun checkTurn(player: Player) {
        check(!isOver) { "The game is over" }
        check(player == currentPlayer) { "Not $player's turn" }
    }

    private fun refill(rack: MutableList<Int>) {
        while (rack.size < Rules.RACK_SIZE && bag.isNotEmpty()) rack.add(bag.removeAt(bag.size - 1))
    }

    private fun endTurn() {
        if (scorelessTurns >= Rules.MAX_SCORELESS_TURNS) {
            finish(finisher = null)
        } else {
            currentPlayer = currentPlayer.opponent
        }
    }

    /** Applies the end-of-game rack penalties. */
    private fun finish(finisher: Player?) {
        val humanLeft = racks.getValue(Player.HUMAN).sumOf { TileSet.value(it) }
        val computerLeft = racks.getValue(Player.COMPUTER).sumOf { TileSet.value(it) }
        var human = score(Player.HUMAN) - humanLeft
        var computer = score(Player.COMPUTER) - computerLeft
        when (finisher) {
            Player.HUMAN -> human += computerLeft
            Player.COMPUTER -> computer += humanLeft
            null -> Unit
        }
        scores[Player.HUMAN] = human
        scores[Player.COMPUTER] = computer
        result = GameResult(human, computer, humanLeft, computerLeft, finisher)
    }

    companion object {
        const val PACING_SEED_RANGE = 1_000_000

        fun newGame(random: Random = Random.Default, firstPlayer: Player? = null): Game {
            val bag = TileSet.fullBag()
            bag.shuffle(random)
            val racks = mapOf(Player.HUMAN to ArrayList<Int>(), Player.COMPUTER to ArrayList<Int>())
            val game = Game(
                board = Board(),
                bag = bag,
                racks = racks,
                scores = mutableMapOf(Player.HUMAN to 0, Player.COMPUTER to 0),
                currentPlayer = firstPlayer ?: if (random.nextBoolean()) Player.HUMAN else Player.COMPUTER,
                scorelessTurns = 0,
                turns = ArrayList(),
                result = null,
                pacingSeed = random.nextInt(PACING_SEED_RANGE),
            )
            game.random = random
            racks.values.forEach { game.refill(it) }
            return game
        }
    }
}

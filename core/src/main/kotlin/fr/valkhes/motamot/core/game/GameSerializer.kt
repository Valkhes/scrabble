package fr.valkhes.motamot.core.game

import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.Placement
import fr.valkhes.motamot.core.model.TileSet

/**
 * Plain-text save format, one "key=value" per line.
 * Board: 225 characters, '.' for empty, upper case letter, lower case for a blank.
 * Tiles (bag, racks): one character per tile, '?' for a blank.
 */
object GameSerializer {
    private const val VERSION = 1

    fun write(game: Game): String = buildString {
        line("version", VERSION.toString())
        line("board", boardToText(game.board))
        line("bag", tilesToText(game.bag))
        Player.values().forEach { line("rack.${it.name}", tilesToText(game.rack(it))) }
        Player.values().forEach { line("score.${it.name}", game.score(it).toString()) }
        line("current", game.currentPlayer.name)
        line("scoreless", game.scorelessTurns.toString())
        line("seed", game.pacingSeed.toString())
        game.result?.let {
            line(
                "result",
                listOf(
                    it.humanScore, it.computerScore, it.humanRackPenalty, it.computerRackPenalty,
                    it.finisher?.name ?: "-",
                ).joinToString(",")
            )
        }
        game.history.forEach { line("turn", turnToText(it)) }
    }

    /** Restores a game, or returns null if the text is not a valid save. */
    fun read(text: String): Game? = try {
        parse(text)
    } catch (e: RuntimeException) {
        null
    }

    private fun parse(text: String): Game? {
        val values = HashMap<String, String>()
        val turns = ArrayList<TurnRecord>()
        for (raw in text.lineSequence()) {
            val sep = raw.indexOf('=')
            if (sep < 0) continue
            val key = raw.substring(0, sep)
            val value = raw.substring(sep + 1)
            if (key == "turn") turns.add(turnFromText(value)) else values[key] = value
        }
        if (values["version"]?.toIntOrNull() != VERSION) return null

        val board = boardFromText(values.getValue("board"))
        val racks = Player.values().associateWith { tilesFromText(values.getValue("rack.${it.name}")) }
        val scores = Player.values().associateWith { values.getValue("score.${it.name}").toInt() }.toMutableMap()
        val result = values["result"]?.split(",")?.let {
            GameResult(
                it[0].toInt(), it[1].toInt(), it[2].toInt(), it[3].toInt(),
                if (it[4] == "-") null else Player.valueOf(it[4]),
            )
        }
        return Game(
            board = board,
            bag = tilesFromText(values.getValue("bag")),
            racks = racks,
            scores = scores,
            currentPlayer = Player.valueOf(values.getValue("current")),
            scorelessTurns = values.getValue("scoreless").toInt(),
            turns = turns,
            result = result,
            // Saves made before the seed existed simply use 0.
            pacingSeed = values["seed"]?.toIntOrNull() ?: 0,
        )
    }

    private fun StringBuilder.line(key: String, value: String) {
        append(key).append('=').append(value).append('\n')
    }

    private fun boardToText(board: Board): String = buildString {
        for (r in 0 until Board.SIZE) for (c in 0 until Board.SIZE) {
            val letter = board.letterAt(r, c)
            append(
                when {
                    letter == Board.EMPTY -> '.'
                    board.isBlankAt(r, c) -> TileSet.letterChar(letter).lowercaseChar()
                    else -> TileSet.letterChar(letter)
                }
            )
        }
    }

    private fun boardFromText(text: String): Board {
        require(text.length == Board.SIZE * Board.SIZE)
        val board = Board()
        text.forEachIndexed { i, ch ->
            if (ch != '.') board.place(i / Board.SIZE, i % Board.SIZE, TileSet.letterIndex(ch), ch.isLowerCase())
        }
        return board
    }

    private fun tilesToText(tiles: List<Int>): String = tiles.joinToString("") { TileSet.tileChar(it).toString() }

    private fun tilesFromText(text: String): MutableList<Int> = text.map { TileSet.tileFromChar(it) }.toMutableList()

    // Turn: PLAYER|KIND|score|WORD,WORD|row.col.letter.blank;...|exchangedCount
    private fun turnToText(turn: TurnRecord): String = listOf(
        turn.player.name,
        turn.kind.name,
        turn.score.toString(),
        turn.words.joinToString(","),
        turn.placements.joinToString(";") { "${it.row}.${it.col}.${it.letter}.${if (it.isBlank) 1 else 0}" },
        turn.exchangedCount.toString(),
    ).joinToString("|")

    private fun turnFromText(text: String): TurnRecord {
        val parts = text.split("|")
        val placements = if (parts[4].isEmpty()) emptyList() else parts[4].split(";").map {
            val f = it.split(".")
            Placement(f[0].toInt(), f[1].toInt(), f[2].toInt(), f[3] == "1")
        }
        return TurnRecord(
            player = Player.valueOf(parts[0]),
            kind = TurnKind.valueOf(parts[1]),
            score = parts[2].toInt(),
            words = if (parts[3].isEmpty()) emptyList() else parts[3].split(","),
            placements = placements,
            exchangedCount = parts[5].toInt(),
        )
    }
}

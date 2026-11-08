package fr.valkhes.motamot.ui

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import fr.valkhes.motamot.R
import fr.valkhes.motamot.core.game.Game
import fr.valkhes.motamot.core.game.Player
import fr.valkhes.motamot.core.game.TurnKind
import fr.valkhes.motamot.core.game.TurnRecord
import fr.valkhes.motamot.core.rules.Evaluation
import fr.valkhes.motamot.data.DictionaryLoader
import fr.valkhes.motamot.data.GameStorage
import fr.valkhes.motamot.ui.board.GameBoardView
import fr.valkhes.motamot.ui.dialogs.GameDialogs

/**
 * The single game screen: board and rack on one side, scores, guidance and big buttons on the other
 * (side by side on a tablet in landscape, stacked on a phone in portrait).
 */
class MainActivity : Activity(), GameController.Listener, GameBoardView.Listener {

    private lateinit var boardView: GameBoardView
    private lateinit var dialogs: GameDialogs
    private lateinit var texts: Texts
    private var controller: GameController? = null

    /** Exposed for UI tests. */
    internal val gameController: GameController? get() = controller
    internal val board: GameBoardView get() = boardView

    // Panel widgets, rebuilt when the orientation changes.
    private lateinit var humanCard: LinearLayout
    private lateinit var humanScore: TextView
    private lateinit var computerCard: LinearLayout
    private lateinit var computerScore: TextView
    private lateinit var infoText: TextView
    private lateinit var messageText: TextView
    private lateinit var playButton: Button
    private lateinit var recallButton: Button
    private lateinit var shuffleButton: Button
    private lateinit var hintButton: Button
    private lateinit var exchangeButton: Button
    private lateinit var passButton: Button
    private lateinit var menuButton: Button

    /** Last thing that happened (computer move, exchange...), shown until the player lays tiles. */
    private var eventMessage = ""
    private var loadingMessage: String? = null
    private var hintInProgress = false
    private var hintUsed = false
    private var compactLayout = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        texts = Texts(resources)
        dialogs = GameDialogs(this)
        boardView = GameBoardView(this).also { it.listener = this }
        loadingMessage = getString(R.string.loading)
        buildLayout()
        render()
        loadDictionary()
    }

    private fun loadDictionary() {
        Thread {
            val dawg = try {
                DictionaryLoader.load(applicationContext)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (dawg == null) {
                    loadingMessage = getString(R.string.loading_failed)
                    render()
                    return@runOnUiThread
                }
                loadingMessage = null
                // Assign before starting: start() may already call back into this screen.
                val gameController = GameController(dawg, GameStorage(this), this)
                controller = gameController
                gameController.start()
            }
        }.start()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildLayout()
        render()
    }

    override fun onPause() {
        super.onPause()
        controller?.save()
    }

    override fun onDestroy() {
        controller?.release()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- Layout

    private fun dp(value: Float) = Widgets.dp(this, value)

    private fun buildLayout() {
        val config = resources.configuration
        val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        val isTablet = config.smallestScreenWidthDp >= 600
        // Narrow portrait screens (phones) get a compact panel with short button labels.
        val compact = !landscape && config.screenWidthDp < 480
        compactLayout = compact
        val buttonText = if (isTablet) Widgets.TEXT_NORMAL_SP else Widgets.TEXT_SMALL_SP
        fun label(full: Int, short: Int) = getString(if (compact) short else full)

        (boardView.parent as? ViewGroup)?.removeView(boardView)
        val root = LinearLayout(this).apply {
            orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#ECE7DC"))
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(8f)
            setPadding(pad, pad, pad, pad)
        }
        panel.addView(buildScoreRow(isTablet, compact))

        infoText = Widgets.text(this, Widgets.TEXT_SMALL_SP, color = Color.parseColor("#455A64")).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4f), 0, dp(4f))
        }
        panel.addView(infoText, matchWrap())

        messageText = Widgets.text(
            this,
            when {
                isTablet -> Widgets.TEXT_LARGE_SP
                compact -> Widgets.TEXT_SMALL_SP
                else -> Widgets.TEXT_NORMAL_SP
            },
        ).apply {
            val pad = dp(if (compact) 8f else 12f)
            setPadding(pad, pad, pad, pad)
            minLines = if (landscape) 4 else 2
            setLineSpacing(0f, 1.1f)
            Widgets.setBackground(this, Widgets.rounded(this@MainActivity, Color.WHITE))
        }
        panel.addView(messageText, matchWrap(bottom = 8f))

        playButton = Widgets.button(this, label(R.string.action_play, R.string.action_play_short), ButtonStyle.PRIMARY, buttonText + 2) { onPlay() }
        recallButton = Widgets.button(this, label(R.string.action_recall, R.string.action_recall_short), textSizeSp = buttonText) { onRecall() }
        shuffleButton = Widgets.button(this, getString(R.string.action_shuffle), textSizeSp = buttonText) { boardView.shuffleRack() }
        hintButton = Widgets.button(this, getString(R.string.action_hint), ButtonStyle.ACCENT, buttonText) { onHint() }
        exchangeButton = Widgets.button(this, label(R.string.action_exchange, R.string.action_exchange_short), textSizeSp = buttonText) { onExchange() }
        passButton = Widgets.button(this, label(R.string.action_pass, R.string.action_pass_short), textSizeSp = buttonText) { onPass() }
        menuButton = Widgets.button(this, getString(R.string.action_menu), textSizeSp = buttonText) { onMenu() }
        if (compact) {
            listOf(playButton, recallButton, shuffleButton, hintButton, exchangeButton, passButton, menuButton).forEach {
                it.minHeight = dp(48f)
                it.minimumHeight = dp(48f)
            }
            // On a phone every pixel goes to the board; the bag count is less important.
            infoText.visibility = View.GONE
        }

        if (landscape) {
            panel.addView(buttonRow(playButton to 1f))
            panel.addView(buttonRow(recallButton to 1f, shuffleButton to 1f))
            panel.addView(buttonRow(hintButton to 1f))
            panel.addView(buttonRow(exchangeButton to 1f, passButton to 1f))
            panel.addView(buttonRow(menuButton to 1f))
            val scroll = ScrollView(this).apply { addView(panel) }
            val panelWidth = (resources.displayMetrics.widthPixels * 0.34f).toInt().coerceAtLeast(dp(260f))
            root.addView(boardView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            root.addView(scroll, LinearLayout.LayoutParams(panelWidth, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            panel.addView(buttonRow(playButton to 1f, recallButton to 1f))
            panel.addView(buttonRow(shuffleButton to 1f, hintButton to 1f, menuButton to 1f))
            panel.addView(buttonRow(exchangeButton to 1f, passButton to 1f))
            root.addView(boardView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            root.addView(panel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        setContentView(root)
    }

    private fun buildScoreRow(isTablet: Boolean, compact: Boolean): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val nameSize = if (isTablet) Widgets.TEXT_NORMAL_SP else Widgets.TEXT_SMALL_SP
        val scoreSize = when {
            isTablet -> 34f
            compact -> 24f
            else -> 28f
        }

        // Compact: name and score on one line, to leave room for the board.
        fun card(name: String): Pair<LinearLayout, TextView> {
            val card = LinearLayout(this).apply {
                orientation = if (compact) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val pad = dp(if (compact) 2f else 6f)
                setPadding(pad, pad, pad, pad)
            }
            card.addView(Widgets.text(this, nameSize, bold = true).apply {
                text = name
                gravity = Gravity.CENTER
                if (compact) setPadding(0, 0, dp(10f), 0)
            })
            val score = Widgets.text(this, scoreSize, bold = true).apply { gravity = Gravity.CENTER }
            card.addView(score)
            return card to score
        }

        val (human, humanValue) = card(getString(R.string.player_human))
        val (computer, computerValue) = card(getString(R.string.player_computer))
        humanCard = human
        humanScore = humanValue
        computerCard = computer
        computerScore = computerValue
        row.addView(human, weighted())
        row.addView(computer, weighted())
        return row
    }

    private fun buttonRow(vararg buttons: Pair<Button, Float>): LinearLayout {
        // Not baseline-aligned, and every button as tall as the tallest: rows stay tidy when a label wraps.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        for ((button, weight) in buttons) {
            row.addView(button, weighted(weight).apply { height = ViewGroup.LayoutParams.MATCH_PARENT })
        }
        return row
    }

    private fun weighted(weight: Float = 1f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
            val m = dp(4f)
            setMargins(m, m, m, m)
        }

    private fun matchWrap(bottom: Float = 0f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            val m = dp(4f)
            setMargins(m, m, m, m + dp(bottom))
        }

    // ---------------------------------------------------------------- Rendering

    private fun render() {
        val c = controller
        if (c == null) {
            humanScore.text = "–"
            computerScore.text = "–"
            infoText.text = ""
            messageText.text = loadingMessage ?: ""
            listOf(playButton, recallButton, shuffleButton, hintButton, exchangeButton, passButton, menuButton)
                .forEach { it.isEnabled = false }
            boardView.inputEnabled = false
            return
        }
        val game = c.game
        humanScore.text = game.score(Player.HUMAN).toString()
        computerScore.text = game.score(Player.COMPUTER).toString()
        highlightCard(humanCard, !game.isOver && game.currentPlayer == Player.HUMAN)
        highlightCard(computerCard, !game.isOver && game.currentPlayer == Player.COMPUTER)
        infoText.text = getString(R.string.info_line, game.bagSize, texts.levelName(c.difficulty))

        val canAct = c.isHumanTurn && !hintInProgress
        val preview = if (canAct && boardView.hasPendingTiles) c.preview(boardView.placements()) else null
        playButton.isEnabled = preview is Evaluation.Valid
        recallButton.isEnabled = canAct && boardView.hasPendingTiles
        shuffleButton.isEnabled = canAct
        hintButton.isEnabled = canAct
        exchangeButton.isEnabled = canAct && game.canExchange()
        passButton.isEnabled = canAct
        menuButton.isEnabled = true
        boardView.inputEnabled = canAct

        messageText.text = when {
            game.isOver -> getString(R.string.msg_game_over)
            c.isComputerThinking -> joinLines(eventMessage, getString(R.string.msg_computer_thinking))
            hintInProgress -> getString(R.string.hint_searching)
            preview is Evaluation.Valid -> if (hintUsed && !compactLayout) texts.hint(preview) else texts.preview(preview)
            preview is Evaluation.Invalid -> texts.invalid(preview)
            game.board.isEmpty -> getString(R.string.msg_first_move)
            else -> joinLines(eventMessage, getString(R.string.msg_your_turn))
        }
    }

    private fun joinLines(first: String, second: String): String =
        if (first.isEmpty()) second else first + "\n" + second

    private fun highlightCard(card: LinearLayout, active: Boolean) {
        val background = if (active) Color.parseColor("#C8E6C9") else Color.WHITE
        val border = if (active) Color.parseColor("#2E7D32") else Color.parseColor("#B0BEC5")
        Widgets.setBackground(card, Widgets.rounded(this, background, border))
    }

    // ---------------------------------------------------------------- Player actions

    private fun onPlay() {
        val c = controller ?: return
        val placements = boardView.placements()
        val preview = c.preview(placements)
        if (preview is Evaluation.Valid) eventMessage = texts.humanPlayed(preview)
        c.submit(placements, hintUsed)
        render()
    }

    private fun onRecall() {
        hintUsed = false
        boardView.recallTiles()
    }

    private fun onHint() {
        val c = controller ?: return
        boardView.recallTiles()
        hintInProgress = true
        render()
        c.findHint { best ->
            hintInProgress = false
            if (best == null) {
                eventMessage = getString(R.string.hint_none)
                render()
            } else {
                hintUsed = true
                boardView.showSuggestion(best.placements)
            }
        }
    }

    private fun onExchange() {
        val c = controller ?: return
        if (!c.game.canExchange()) {
            dialogs.message(getString(R.string.action_exchange), getString(R.string.exchange_not_allowed))
            return
        }
        boardView.recallTiles()
        dialogs.chooseTilesToExchange(c.game.rack(Player.HUMAN).toList()) { tiles ->
            eventMessage = getString(R.string.msg_you_exchanged)
            c.exchange(tiles)
            render()
        }
    }

    private fun onPass() {
        val c = controller ?: return
        dialogs.confirm(getString(R.string.pass_confirm)) {
            boardView.recallTiles()
            eventMessage = getString(R.string.msg_you_passed)
            c.pass()
            render()
        }
    }

    private fun onMenu() {
        val c = controller ?: return
        dialogs.choices(
            getString(R.string.menu_title),
            listOf(
                getString(R.string.menu_new_game) to {
                    if (c.game.isOver) startNewGame() else dialogs.confirm(getString(R.string.new_game_confirm)) { startNewGame() }
                },
                getString(R.string.menu_level) to {
                    dialogs.chooseDifficulty(c.difficulty) { level ->
                        c.difficulty = level
                        render()
                    }
                },
                getString(R.string.menu_rules) to {
                    dialogs.message(getString(R.string.rules_title), getString(R.string.rules_text))
                },
            ),
        )
    }

    private fun startNewGame() {
        eventMessage = ""
        hintUsed = false
        hintInProgress = false
        controller?.newGame()
    }

    // ---------------------------------------------------------------- GameController.Listener

    override fun onGameChanged(game: Game) {
        val last = game.lastTurn
        val highlight = if (last != null && last.kind == TurnKind.PLAY) last.placements else emptyList()
        hintUsed = false
        boardView.showGame(game.board, game.rack(Player.HUMAN), highlight)
        render()
    }

    override fun onComputerThinking() = render()

    override fun onComputerPlayed(turn: TurnRecord) {
        eventMessage = texts.computerTurn(turn)
    }

    override fun onGameOver(game: Game) {
        render()
        val result = game.result ?: return
        dialogs.gameOver(result) { startNewGame() }
    }

    // ---------------------------------------------------------------- GameBoardView.Listener

    override fun onPendingTilesChanged() {
        if (!boardView.hasPendingTiles) hintUsed = false
        render()
    }

    override fun onBlankNeedsLetter(onChosen: (letter: Int?) -> Unit) {
        dialogs.chooseBlankLetter(onChosen)
    }
}

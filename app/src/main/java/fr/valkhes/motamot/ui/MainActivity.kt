package fr.valkhes.motamot.ui

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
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
 * The single game screen, in full screen. Only three buttons stay visible (play, take back tiles,
 * menu); everything else lives in the menu.
 *
 * Landscape: the board uses the full height, the rack stands to its right, the panel fills the rest.
 * Portrait: board and rack on top, panel below.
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
    private lateinit var menuButton: Button
    private lateinit var shuffleButton: Button
    private lateinit var exchangeButton: Button
    private lateinit var passButton: Button
    private lateinit var hintButton: Button

    /** Last thing that happened (computer move, exchange...), shown until the player lays tiles. */
    private var eventMessage = ""
    private var loadingMessage: String? = null
    private var hintInProgress = false
    private var hintUsed = false
    private var compactLayout = false

    // Turn animations.
    private lateinit var banner: TurnBanner
    private val uiHandler = Handler(Looper.getMainLooper())
    private var moveToReveal: TurnRecord? = null
    private var pendingGameOver = false
    private var announcedTurn = -1
    private var thinkingDots = 0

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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterFullScreen()
    }

    /** Hides the status and navigation bars; a swipe from the edge shows them for a moment. */
    @Suppress("DEPRECATION")
    private fun enterFullScreen() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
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
        uiHandler.removeCallbacksAndMessages(null)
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
        val buttonText = if (isTablet) Widgets.TEXT_LARGE_SP else Widgets.TEXT_NORMAL_SP
        fun label(full: Int, short: Int) = getString(if (compact) short else full)

        (boardView.parent as? ViewGroup)?.removeView(boardView)
        // The turn banner floats over the middle of the board, without catching touches.
        banner = TurnBanner(this)
        val boardFrame = FrameLayout(this)
        boardFrame.addView(boardView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        boardFrame.addView(banner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val root = LinearLayout(this).apply {
            orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#ECE7DC"))
        }

        // Components, then arranged per orientation.
        val scoreRow = buildScoreRow(isTablet, compact)
        infoText = Widgets.text(this, Widgets.TEXT_SMALL_SP, color = Color.parseColor("#455A64")).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2f), 0, dp(2f))
            // On a phone in portrait every pixel goes to the board; the bag count is less important.
            if (compact) visibility = View.GONE
        }
        messageText = Widgets.text(
            this,
            when {
                isTablet -> Widgets.TEXT_LARGE_SP
                compact -> Widgets.TEXT_SMALL_SP
                else -> Widgets.TEXT_NORMAL_SP
            },
        ).apply {
            val pad = dp(if (landscape) 12f else 8f)
            setPadding(pad, pad / 2, pad, pad / 2)
            minLines = if (landscape) 4 else 2
            setLineSpacing(0f, 1.05f)
            Widgets.setBackground(this, Widgets.rounded(this@MainActivity, Color.WHITE))
        }
        playButton = Widgets.button(this, label(R.string.action_play, R.string.action_play_short), ButtonStyle.PRIMARY, buttonText) { onPlay() }
        recallButton = Widgets.button(this, label(R.string.action_recall, R.string.action_recall_short), textSizeSp = buttonText) { onRecall() }
        menuButton = Widgets.button(this, getString(R.string.action_menu), ButtonStyle.NORMAL, buttonText) { onMenu() }
        // Everyday actions, always in sight: smaller than the play buttons, but clearly labelled.
        val actionText = if (isTablet) Widgets.TEXT_NORMAL_SP else Widgets.TEXT_SMALL_SP
        shuffleButton = Widgets.button(this, label(R.string.action_shuffle, R.string.action_shuffle_short), textSizeSp = actionText) { boardView.shuffleRack() }
        exchangeButton = Widgets.button(this, label(R.string.action_exchange, R.string.action_exchange_short), textSizeSp = actionText) { onExchange() }
        passButton = Widgets.button(this, label(R.string.action_pass, R.string.action_pass_short), textSizeSp = actionText) { onPass() }
        hintButton = Widgets.button(this, label(R.string.action_hint, R.string.action_hint_short), ButtonStyle.ACCENT, actionText) { onHint() }
        val actionButtons = listOf(shuffleButton, exchangeButton, passButton, hintButton)
        if (compact) actionButtons.forEach {
            val pad = dp(4f)
            it.setPadding(pad, it.paddingTop, pad, it.paddingBottom)
            it.minHeight = dp(48f)
            it.minimumHeight = dp(48f)
        }

        // Scores and the menu share the top line in every orientation.
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        topRow.addView(scoreRow, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        menuButton.minHeight = 0
        menuButton.minimumHeight = 0
        topRow.addView(menuButton, weighted(0f).apply {
            width = ViewGroup.LayoutParams.WRAP_CONTENT
            height = ViewGroup.LayoutParams.MATCH_PARENT
        })

        if (landscape) {
            // Board on the full height at the left; the right column holds scores, message and play buttons.
            val boardWidth = landscapeBoardWidth()
            val panelWidthDp = (screenSize().x - boardWidth) / resources.displayMetrics.density
            val panel = verticalPanel()
            panel.addView(topRow)
            panel.addView(infoText, matchWrap())
            messageText.minLines = 3
            panel.addView(messageText, matchWrap(bottom = 4f))
            listOf(playButton, recallButton).forEach {
                it.minHeight = dp(60f)
                it.minimumHeight = dp(60f)
            }
            if (panelWidthDp >= SIDE_BY_SIDE_MIN_DP) {
                panel.addView(buttonRow(playButton to 1f, recallButton to 1f))
            } else {
                panel.addView(buttonRow(playButton to 1f))
                panel.addView(buttonRow(recallButton to 1f))
            }
            panel.addView(buttonRow(shuffleButton to 1f, exchangeButton to 1f))
            panel.addView(buttonRow(passButton to 1f, hintButton to 1f))
            val scroll = ScrollView(this).apply { addView(panel) }
            root.addView(boardFrame, LinearLayout.LayoutParams(boardWidth, ViewGroup.LayoutParams.MATCH_PARENT))
            root.addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        } else {
            // Scores and menu on one line at the top, a short message, the big board, then the two play buttons.
            val top = verticalPanel()
            top.addView(topRow)
            top.addView(infoText, matchWrap())
            top.addView(messageText, matchWrap())
            val bottom = verticalPanel()
            bottom.addView(buttonRow(playButton to 1f, recallButton to 1f))
            bottom.addView(buttonRow(shuffleButton to 1f, exchangeButton to 1f, passButton to 1f, hintButton to 1f))
            val spacerAbove = View(this)
            val spacerBelow = View(this)
            root.addView(spacerAbove, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0f))
            root.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(boardFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            root.addView(bottom, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(spacerBelow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0f))
            boardView.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (boardView.width == 0) return
                    boardView.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    tightenPortraitBoard(boardFrame, spacerAbove, spacerBelow)
                }
            })
        }
        setContentView(root)
    }

    /**
     * On tall screens the board area is higher than the board needs: shrink it to fit and center the
     * whole screen content vertically, so the message, board and buttons stay close together.
     * Done after the first layout, when the space left for the board is known.
     */
    private fun tightenPortraitBoard(boardFrame: View, spacerAbove: View, spacerBelow: View) {
        val needed = GameBoardView.heightForWidth(boardView.width, resources.displayMetrics.density)
        if (boardView.height <= needed) return
        boardFrame.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, needed, 0f)
        spacerAbove.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        spacerBelow.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }

    private fun verticalPanel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val pad = dp(4f)
        setPadding(pad, pad, pad, pad)
    }

    /** Width that lets the board use the full screen height with the rack beside it, leaving room for the panel. */
    private fun landscapeBoardWidth(): Int {
        val screen = screenSize()
        val height = screen.y
        val width = screen.x
        val wanted = GameBoardView.widthForFullHeight(height, resources.displayMetrics.density)
        return wanted.coerceAtMost(width - dp(MIN_PANEL_WIDTH_DP))
    }

    /** Real screen size in the current orientation: the system bars are hidden in full screen. */
    private fun screenSize(): Point {
        val screen = Point()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealSize(screen)
        return screen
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

    private val canAct: Boolean
        get() = controller?.isHumanTurn == true && !hintInProgress && !boardView.isRevealing

    /** Exposed for UI tests: the player can act now (no computer turn or animation in progress). */
    internal val isWaitingForPlayer: Boolean get() = canAct

    private fun render() {
        val c = controller
        if (c == null) {
            humanScore.text = "–"
            computerScore.text = "–"
            infoText.text = ""
            messageText.text = loadingMessage ?: ""
            listOf(playButton, recallButton, menuButton, shuffleButton, exchangeButton, passButton, hintButton)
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

        val preview = if (canAct && boardView.hasPendingTiles) c.preview(boardView.placements()) else null
        playButton.isEnabled = preview is Evaluation.Valid
        recallButton.isEnabled = canAct && boardView.hasPendingTiles
        menuButton.isEnabled = true
        shuffleButton.isEnabled = canAct
        exchangeButton.isEnabled = canAct && game.canExchange()
        passButton.isEnabled = canAct
        hintButton.isEnabled = canAct
        boardView.inputEnabled = canAct

        messageText.text = when {
            game.isOver -> getString(R.string.msg_game_over)
            c.isComputerThinking ->
                joinLines(eventMessage, getString(R.string.msg_computer_thinking) + ".".repeat(thinkingDots))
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

    /** Game settings only: the actions of a turn have their own buttons. */
    private fun onMenu() {
        val c = controller ?: return
        val options = ArrayList<Pair<String, () -> Unit>>()
        options.add(getString(R.string.menu_new_game) to {
            if (c.game.isOver) startNewGame() else dialogs.confirm(getString(R.string.new_game_confirm)) { startNewGame() }
        })
        options.add(getString(R.string.menu_level) to {
            dialogs.chooseDifficulty(c.difficulty) { level ->
                c.difficulty = level
                render()
            }
        })
        options.add(getString(R.string.menu_rules) to {
            dialogs.rules()
        })
        dialogs.choices(getString(R.string.menu_title), options)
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

    private fun startNewGame() {
        eventMessage = ""
        moveToReveal = null
        pendingGameOver = false
        announcedTurn = -1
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

        val computerMove = moveToReveal
        moveToReveal = null
        if (computerMove != null && computerMove.kind == TurnKind.PLAY) {
            // Lay the computer's tiles one by one; the player's turn starts once they are all down.
            boardView.revealMove(computerMove.placements) { onRevealFinished() }
        } else {
            announceTurnIfNeeded()
        }
        render()
    }

    override fun onComputerThinking() {
        banner.show(getString(R.string.banner_computer_turn), BANNER_COMPUTER_COLOR)
        thinkingDots = 0
        uiHandler.removeCallbacks(animateThinkingDots)
        uiHandler.postDelayed(animateThinkingDots, DOTS_INTERVAL_MS)
        render()
    }

    override fun onComputerPlayed(turn: TurnRecord) {
        eventMessage = texts.computerTurn(turn)
        moveToReveal = turn
    }

    override fun onGameOver(game: Game) {
        render()
        // Let the last tiles land before announcing the result.
        if (boardView.isRevealing) pendingGameOver = true else showGameOver()
    }

    private fun showGameOver() {
        val result = controller?.game?.result ?: return
        dialogs.gameOver(result) { startNewGame() }
    }

    private fun onRevealFinished() {
        render()
        if (pendingGameOver) {
            pendingGameOver = false
            showGameOver()
        } else {
            announceTurnIfNeeded()
        }
    }

    /** Pops "À vous de jouer !" once per player turn. */
    private fun announceTurnIfNeeded() {
        val c = controller ?: return
        val turn = c.game.history.size
        if (canAct && turn != announcedTurn) {
            announcedTurn = turn
            banner.show(getString(R.string.banner_your_turn), BANNER_HUMAN_COLOR)
        }
    }

    private val animateThinkingDots: Runnable = object : Runnable {
        override fun run() {
            if (controller?.isComputerThinking != true) return
            thinkingDots = (thinkingDots + 1) % 4
            render()
            uiHandler.postDelayed(this, DOTS_INTERVAL_MS)
        }
    }

    // ---------------------------------------------------------------- GameBoardView.Listener

    override fun onPendingTilesChanged() {
        if (!boardView.hasPendingTiles) hintUsed = false
        render()
    }

    override fun onBlankNeedsLetter(onChosen: (letter: Int?) -> Unit) {
        dialogs.chooseBlankLetter(onChosen)
    }

    private companion object {
        const val MIN_PANEL_WIDTH_DP = 260f
        val BANNER_HUMAN_COLOR = Color.parseColor("#E62E7D32")
        val BANNER_COMPUTER_COLOR = Color.parseColor("#E637474F")
        const val DOTS_INTERVAL_MS = 450L
        /** Below this panel width, the play buttons are stacked instead of side by side. */
        const val SIDE_BY_SIDE_MIN_DP = 420f
    }
}

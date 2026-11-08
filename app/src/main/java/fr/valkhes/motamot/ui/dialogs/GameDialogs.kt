package fr.valkhes.motamot.ui.dialogs

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import fr.valkhes.motamot.R
import fr.valkhes.motamot.core.ai.Difficulty
import fr.valkhes.motamot.core.game.GameResult
import fr.valkhes.motamot.core.game.Player
import fr.valkhes.motamot.core.model.Premium
import fr.valkhes.motamot.core.model.TileSet
import fr.valkhes.motamot.ui.ButtonStyle
import fr.valkhes.motamot.ui.Widgets
import fr.valkhes.motamot.ui.board.BoardTheme

/** All pop-up windows of the game screen, built with large touch targets. */
class GameDialogs(private val context: Context) {

    private fun dp(value: Float) = Widgets.dp(context, value)

    private fun column(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = dp(16f)
        setPadding(pad, pad, pad, pad)
    }

    private fun row(): LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

    private fun spaced(view: View, weight: Float = 0f): LinearLayout.LayoutParams {
        val params = if (weight > 0f) {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
        } else {
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val m = dp(4f)
        params.setMargins(m, m, m, m)
        view.layoutParams = params
        return params
    }

    private fun title(text: String): TextView = Widgets.text(context, Widgets.TEXT_LARGE_SP, bold = true).apply {
        this.text = text
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(12f))
    }

    private fun show(content: View, cancelable: Boolean = true, onCancel: (() -> Unit)? = null): AlertDialog {
        val scroll = ScrollView(context).apply { addView(content) }
        val dialog = Widgets.dialog(context).setView(scroll).setCancelable(cancelable).create()
        if (onCancel != null) dialog.setOnCancelListener { onCancel() }
        dialog.show()
        return dialog
    }

    /** Grid of the 26 letters to choose what a blank stands for. */
    fun chooseBlankLetter(onChosen: (Int?) -> Unit) {
        val content = column()
        content.addView(title(context.getString(R.string.blank_title)))
        var dialog: AlertDialog? = null
        var answered = false
        val perRow = 6
        var line: LinearLayout? = null
        for (letter in 0 until TileSet.ALPHABET_SIZE) {
            if (letter % perRow == 0) {
                line = row()
                content.addView(line)
            }
            val button = Widgets.button(context, TileSet.letterChar(letter).toString(), ButtonStyle.NORMAL, Widgets.TEXT_LARGE_SP) {
                answered = true
                dialog?.dismiss()
                onChosen(letter)
            }
            spaced(button, 1f)
            line!!.addView(button)
        }
        // Keep the last row's buttons the same width as the others.
        repeat((perRow - TileSet.ALPHABET_SIZE % perRow) % perRow) {
            val filler = View(context)
            spaced(filler, 1f)
            line!!.addView(filler)
        }
        val cancel = Widgets.button(context, context.getString(R.string.action_cancel)) {
            answered = true
            dialog?.dismiss()
            onChosen(null)
        }
        spaced(cancel)
        content.addView(cancel)
        dialog = show(content) { if (!answered) onChosen(null) }
    }

    /** Lets the player pick rack tiles to send back to the bag. */
    fun chooseTilesToExchange(rack: List<Int>, onConfirm: (List<Int>) -> Unit) {
        val content = column()
        content.addView(title(context.getString(R.string.exchange_title)))
        val selected = BooleanArray(rack.size)
        val tiles = row()
        content.addView(tiles)
        var dialog: AlertDialog? = null
        lateinit var confirm: Button
        rack.forEachIndexed { i, tile ->
            val label = if (tile == TileSet.BLANK) "?" else TileSet.letterChar(tile).toString()
            lateinit var button: Button
            button = Widgets.button(context, label, ButtonStyle.NORMAL, Widgets.TEXT_LARGE_SP) {
                selected[i] = !selected[i]
                Widgets.applyStyle(button, if (selected[i]) ButtonStyle.SELECTED else ButtonStyle.NORMAL)
                confirm.isEnabled = selected.any { it }
            }
            spaced(button, 1f)
            tiles.addView(button)
        }
        confirm = Widgets.button(context, context.getString(R.string.exchange_confirm), ButtonStyle.PRIMARY) {
            dialog?.dismiss()
            onConfirm(rack.filterIndexed { i, _ -> selected[i] })
        }
        confirm.isEnabled = false
        spaced(confirm)
        content.addView(confirm)
        val cancel = Widgets.button(context, context.getString(R.string.action_cancel)) { dialog?.dismiss() }
        spaced(cancel)
        content.addView(cancel)
        dialog = show(content)
    }

    fun confirm(message: String, onYes: () -> Unit) {
        val content = column()
        content.addView(title(message))
        var dialog: AlertDialog? = null
        val buttons = row()
        val no = Widgets.button(context, context.getString(R.string.action_no)) { dialog?.dismiss() }
        val yes = Widgets.button(context, context.getString(R.string.action_yes), ButtonStyle.PRIMARY) {
            dialog?.dismiss()
            onYes()
        }
        spaced(no, 1f)
        spaced(yes, 1f)
        buttons.addView(no)
        buttons.addView(yes)
        content.addView(buttons)
        dialog = show(content)
    }

    fun message(titleText: String, body: String) {
        val content = column()
        content.addView(title(titleText))
        content.addView(Widgets.text(context, Widgets.TEXT_NORMAL_SP).apply {
            text = body
            setLineSpacing(0f, 1.15f)
        })
        var dialog: AlertDialog? = null
        val close = Widgets.button(context, context.getString(R.string.action_close), ButtonStyle.PRIMARY) { dialog?.dismiss() }
        spaced(close)
        content.addView(close)
        dialog = show(content)
    }

    /**
     * The rules, split into short titled sections, with a legend of the coloured squares
     * drawn in the board's own colours.
     */
    fun rules() {
        val content = column()
        content.addView(title(context.getString(R.string.rules_title)))
        context.resources.getStringArray(R.array.rules_sections).forEach { addRuleSection(content, it) }

        addRuleHeading(content, context.getString(R.string.rules_premium_title))
        listOf(
            Premium.TRIPLE_WORD to R.string.rules_premium_tw,
            Premium.DOUBLE_WORD to R.string.rules_premium_dw,
            Premium.TRIPLE_LETTER to R.string.rules_premium_tl,
            Premium.DOUBLE_LETTER to R.string.rules_premium_dl,
        ).forEach { (premium, label) -> content.addView(premiumLegendRow(premium, context.getString(label))) }
        content.addView(ruleBody(context.getString(R.string.rules_premium_note)))

        context.resources.getStringArray(R.array.rules_sections_end).forEach { addRuleSection(content, it) }

        var dialog: AlertDialog? = null
        val close = Widgets.button(context, context.getString(R.string.action_close), ButtonStyle.PRIMARY) { dialog?.dismiss() }
        spaced(close)
        content.addView(close)
        dialog = show(content)
    }

    /** One "Title|Body" entry of the rules. */
    private fun addRuleSection(content: LinearLayout, entry: String) {
        val parts = entry.split("|", limit = 2)
        addRuleHeading(content, parts[0])
        if (parts.size > 1) content.addView(ruleBody(parts[1]))
    }

    private fun addRuleHeading(content: LinearLayout, text: String) {
        content.addView(Widgets.text(context, Widgets.TEXT_NORMAL_SP + 2, bold = true, color = Color.parseColor("#2E7D32")).apply {
            this.text = text
            setPadding(0, dp(16f), 0, dp(4f))
        })
    }

    private fun ruleBody(text: String): TextView = Widgets.text(context, Widgets.TEXT_NORMAL_SP).apply {
        this.text = text
        setLineSpacing(0f, 1.2f)
    }

    private fun premiumLegendRow(premium: Premium, label: String): View {
        val row = row().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4f), 0, dp(4f))
        }
        val kind = context.getString(if (premium.wordMultiplier > 1) R.string.premium_word else R.string.premium_letter)
        val multiplier = maxOf(premium.letterMultiplier, premium.wordMultiplier)
        val swatch = Widgets.text(context, Widgets.TEXT_SMALL_SP, bold = true, color = BoardTheme.premiumTextColor(premium)).apply {
            text = "×$multiplier\n$kind"
            gravity = Gravity.CENTER
            Widgets.setBackground(this, Widgets.rounded(context, BoardTheme.premiumColor(premium), BoardTheme.GRID_LINE, radiusDp = 6f))
        }
        row.addView(swatch, LinearLayout.LayoutParams(dp(64f), dp(64f)))
        row.addView(Widgets.text(context, Widgets.TEXT_NORMAL_SP).apply {
            text = label
            setPadding(dp(14f), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    /** A list of large buttons, one per choice. */
    fun choices(titleText: String, options: List<Pair<String, () -> Unit>>, highlighted: Int = -1) {
        val content = column()
        content.addView(title(titleText))
        var dialog: AlertDialog? = null
        options.forEachIndexed { i, (label, action) ->
            val style = if (i == highlighted) ButtonStyle.PRIMARY else ButtonStyle.NORMAL
            val button = Widgets.button(context, label, style) {
                dialog?.dismiss()
                action()
            }
            spaced(button)
            content.addView(button)
        }
        val close = Widgets.button(context, context.getString(R.string.action_close), ButtonStyle.ACCENT) { dialog?.dismiss() }
        spaced(close)
        content.addView(close)
        dialog = show(content)
    }

    fun chooseDifficulty(current: Difficulty, onChosen: (Difficulty) -> Unit) {
        val levels = listOf(
            Difficulty.ADAPTIVE to R.string.level_adaptive,
            Difficulty.EASY to R.string.level_easy,
            Difficulty.MEDIUM to R.string.level_medium,
            Difficulty.HARD to R.string.level_hard,
        )
        choices(
            context.getString(R.string.level_title),
            levels.map { (level, label) -> context.getString(label) to { onChosen(level) } },
            highlighted = levels.indexOfFirst { it.first == current },
        )
    }

    fun gameOver(result: GameResult, onNewGame: () -> Unit) {
        val content = column()
        val headline = when (result.winner) {
            Player.HUMAN -> R.string.game_over_won
            Player.COMPUTER -> R.string.game_over_lost
            null -> R.string.game_over_draw
        }
        content.addView(title(context.getString(headline)).apply {
            if (result.winner == Player.HUMAN) setTextColor(Color.parseColor("#2E7D32"))
        })
        content.addView(Widgets.text(context, Widgets.TEXT_LARGE_SP).apply {
            text = context.getString(R.string.game_over_scores, result.humanScore, result.computerScore)
            gravity = Gravity.CENTER
        })
        if (result.humanRackPenalty > 0 || result.computerRackPenalty > 0) {
            content.addView(Widgets.text(context, Widgets.TEXT_SMALL_SP).apply {
                text = context.getString(R.string.game_over_penalties, result.humanRackPenalty, result.computerRackPenalty)
                gravity = Gravity.CENTER
                setPadding(0, dp(8f), 0, dp(8f))
            })
        }
        var dialog: AlertDialog? = null
        val newGame = Widgets.button(context, context.getString(R.string.menu_new_game), ButtonStyle.PRIMARY) {
            dialog?.dismiss()
            onNewGame()
        }
        spaced(newGame)
        content.addView(newGame)
        val viewBoard = Widgets.button(context, context.getString(R.string.game_over_view_board)) { dialog?.dismiss() }
        spaced(viewBoard)
        content.addView(viewBoard)
        dialog = show(content)
    }
}

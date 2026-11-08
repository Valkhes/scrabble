package fr.valkhes.motamot.ui.board

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import fr.valkhes.motamot.R
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.Placement
import fr.valkhes.motamot.core.model.Premium
import fr.valkhes.motamot.core.model.TileSet
import fr.valkhes.motamot.core.rules.Rules
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the board and the player's rack, and lets the player lay tiles.
 *
 * Two ways to move a tile, both always available:
 *  - tap a rack tile, then tap a square (easiest on a tablet);
 *  - drag a tile onto the board or back onto the rack.
 * Tapping a tile laid this turn sends it back to the rack.
 */
class GameBoardView(context: Context) : View(context) {

    interface Listener {
        fun onPendingTilesChanged()

        /** A blank was laid: the screen must ask which letter it stands for. */
        fun onBlankNeedsLetter(onChosen: (letter: Int?) -> Unit)
    }

    /** A tile laid this turn but not yet played. [letter] is -1 for a blank still waiting for its letter. */
    private class PendingTile(var row: Int, var col: Int, val tile: Int, var letter: Int)

    private enum class TouchTarget { NONE, RACK_TILE, PENDING_TILE, SQUARE }

    var listener: Listener? = null

    var inputEnabled: Boolean = true
        set(value) {
            field = value
            if (!value) cancelDrag()
            selectedRackIndex = -1
            invalidate()
        }

    private var board = Board()
    private var lastMoveSquares: Set<Int> = emptySet()
    private val rack = ArrayList<Int>()
    private val pending = ArrayList<PendingTile>()
    private var selectedRackIndex = -1

    // Geometry, computed in onSizeChanged.
    private var cell = 0f
    private var boardLeft = 0f
    private var boardTop = 0f
    private var boardSize = 0f
    private var tileSize = 0f
    private var rackSlot = 0f
    private var rackStartX = 0f
    private var rackTop = 0f

    // Touch state.
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var touchTarget = TouchTarget.NONE
    private var touchRackIndex = -1
    private var touchPending: PendingTile? = null
    private var touchSquare = -1
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var dragTile = -1
    private var dragLetter = -1
    private var dragOriginRackIndex = -1
    private var dragX = 0f
    private var dragY = 0f

    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()
    private val wordLabel = context.getString(R.string.premium_word)
    private val letterLabel = context.getString(R.string.premium_letter)

    // ---------------------------------------------------------------- Public API

    /**
     * Shows a new game state. The rack keeps the order the player arranged, with new tiles at the end.
     */
    fun showGame(board: Board, rackTiles: List<Int>, lastMove: List<Placement>) {
        cancelDrag()
        val incoming = rackTiles.toMutableList()
        val ordered = ArrayList<Int>(Rules.RACK_SIZE)
        for (tile in rack + pending.map { it.tile }) {
            if (incoming.remove(tile)) ordered.add(tile)
        }
        ordered.addAll(incoming)

        this.board = board
        lastMoveSquares = lastMove.map { it.row * Board.SIZE + it.col }.toSet()
        rack.clear()
        rack.addAll(ordered)
        pending.clear()
        selectedRackIndex = -1
        invalidate()
    }

    val hasPendingTiles: Boolean get() = pending.isNotEmpty()

    /** Tiles laid this turn, ready to be evaluated. */
    fun placements(): List<Placement> =
        pending.filter { it.letter >= 0 }.map { Placement(it.row, it.col, it.letter, it.tile == TileSet.BLANK) }

    /** Tiles currently on the rack (not laid on the board). */
    fun rackTiles(): List<Int> = rack.toList()

    fun recallTiles() {
        if (pending.isEmpty()) return
        pending.forEach { rack.add(it.tile) }
        pending.clear()
        selectedRackIndex = -1
        changed()
    }

    fun shuffleRack() {
        rack.shuffle()
        selectedRackIndex = -1
        invalidate()
    }

    /** Lays a suggested move on the board as pending tiles. */
    fun showSuggestion(placements: List<Placement>) {
        recallTiles()
        for (p in placements) {
            val index = rack.indexOf(p.rackTile)
            if (index < 0) continue
            rack.removeAt(index)
            pending.add(PendingTile(p.row, p.col, p.rackTile, p.letter))
        }
        changed()
    }

    /** Screen position of a square's center (used by UI tests to simulate taps). */
    internal fun squareCenter(row: Int, col: Int): PointF =
        PointF(boardLeft + (col + 0.5f) * cell, boardTop + (row + 0.5f) * cell)

    /** Screen position of a rack tile's center (used by UI tests to simulate taps). */
    internal fun rackTileCenter(index: Int): PointF =
        PointF(rackTileX(index) + tileSize / 2, rackTop + tileSize / 2)

    // ---------------------------------------------------------------- Layout

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val pad = 8 * density
        val gap = 8 * density
        val availW = w - 2 * pad
        val availH = h - 2 * pad

        // The rack is exactly as wide as the board; its frame adds RACK_FRAME * tile above and below.
        val tileRatio = 1f / (Rules.RACK_SIZE * SLOT_RATIO)
        val rackHeightRatio = tileRatio * (1f + 2 * RACK_FRAME)
        val side = min(availW, (availH - gap) / (1f + rackHeightRatio))

        cell = floor(side / Board.SIZE)
        boardSize = cell * Board.SIZE
        tileSize = boardSize * tileRatio
        rackSlot = tileSize * SLOT_RATIO

        val total = boardSize + gap + boardSize * rackHeightRatio
        boardTop = max(pad, (h - total) / 2f)
        boardLeft = (w - boardSize) / 2f
        rackTop = boardTop + boardSize + gap + tileSize * RACK_FRAME
        rackStartX = boardLeft
    }

    // ---------------------------------------------------------------- Drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cell <= 0f) return
        drawBoard(canvas)
        drawRack(canvas)
        if (dragging) {
            val size = max(tileSize, cell * 1.4f)
            // Drawn above the finger so the letter stays visible.
            drawTile(
                canvas, dragX - size / 2, dragY - size * 1.2f, size, dragLetterForDisplay(),
                dragTile == TileSet.BLANK, BoardTheme.PENDING_TILE, BoardTheme.PENDING_EDGE, 3 * density,
            )
        }
    }

    private fun drawBoard(canvas: Canvas) {
        val frame = 4 * density
        fillPaint.color = BoardTheme.FRAME
        rect.set(boardLeft - frame, boardTop - frame, boardLeft + boardSize + frame, boardTop + boardSize + frame)
        canvas.drawRoundRect(rect, frame, frame, fillPaint)

        val inset = max(1f, density * 0.6f)
        for (r in 0 until Board.SIZE) for (c in 0 until Board.SIZE) {
            val x = boardLeft + c * cell
            val y = boardTop + r * cell
            val letter = board.letterAt(r, c)
            if (letter != Board.EMPTY) {
                val fill = if (r * Board.SIZE + c in lastMoveSquares) BoardTheme.LAST_MOVE_TILE else BoardTheme.TILE
                drawTile(canvas, x + inset, y + inset, cell - 2 * inset, letter, board.isBlankAt(r, c), fill, BoardTheme.TILE_EDGE, density)
                continue
            }
            val premium = Premium.at(r, c)
            fillPaint.color = BoardTheme.premiumColor(premium)
            rect.set(x + inset, y + inset, x + cell - inset, y + cell - inset)
            canvas.drawRect(rect, fillPaint)
            if (r == Board.CENTER && c == Board.CENTER) {
                drawCenteredText(canvas, "★", x + cell / 2, y + cell / 2, cell * 0.7f, BoardTheme.PREMIUM_TEXT_DARK)
            } else if (premium != Premium.NONE) {
                drawPremiumLabel(canvas, premium, x, y)
            }
        }
        for (p in pending) {
            drawTile(
                canvas, boardLeft + p.col * cell + inset, boardTop + p.row * cell + inset, cell - 2 * inset,
                p.letter, p.tile == TileSet.BLANK, BoardTheme.PENDING_TILE, BoardTheme.PENDING_EDGE, 2 * density,
            )
        }
    }

    private fun drawPremiumLabel(canvas: Canvas, premium: Premium, x: Float, y: Float) {
        val multiplier = "×" + max(premium.letterMultiplier, premium.wordMultiplier)
        val kind = if (premium.wordMultiplier > 1) wordLabel else letterLabel
        val color = BoardTheme.premiumTextColor(premium)
        drawCenteredText(canvas, multiplier, x + cell / 2, y + cell * 0.36f, cell * 0.34f, color)
        drawCenteredText(canvas, kind, x + cell / 2, y + cell * 0.72f, cell * 0.26f, color)
    }

    private fun drawRack(canvas: Canvas) {
        val pad = tileSize * RACK_FRAME
        fillPaint.color = BoardTheme.RACK
        rect.set(rackStartX - pad, rackTop - pad, rackStartX + Rules.RACK_SIZE * rackSlot + pad, rackTop + tileSize + pad)
        canvas.drawRoundRect(rect, pad, pad, fillPaint)

        for (i in 0 until Rules.RACK_SIZE) {
            val x = rackTileX(i)
            if (i >= rack.size) {
                fillPaint.color = BoardTheme.RACK_SLOT
                rect.set(x, rackTop, x + tileSize, rackTop + tileSize)
                canvas.drawRoundRect(rect, tileSize * 0.12f, tileSize * 0.12f, fillPaint)
                continue
            }
            val tile = rack[i]
            val selected = i == selectedRackIndex
            val lift = if (selected) tileSize * 0.18f else 0f
            drawTile(
                canvas, x, rackTop - lift, tileSize,
                if (tile == TileSet.BLANK) -1 else tile, tile == TileSet.BLANK, BoardTheme.TILE,
                if (selected) BoardTheme.SELECTED_EDGE else BoardTheme.TILE_EDGE,
                if (selected) 4 * density else 1.5f * density,
            )
        }
    }

    /** Draws one tile. [letter] -1 shows a blank as "?". */
    private fun drawTile(
        canvas: Canvas, x: Float, y: Float, size: Float, letter: Int, isBlank: Boolean,
        fill: Int, edge: Int, edgeWidth: Float,
    ) {
        val radius = size * 0.12f
        rect.set(x, y, x + size, y + size)
        fillPaint.color = fill
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        strokePaint.color = edge
        strokePaint.strokeWidth = edgeWidth
        rect.inset(edgeWidth / 2, edgeWidth / 2)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        val text = if (letter < 0) "?" else TileSet.letterChar(letter).toString()
        val color = if (isBlank) BoardTheme.BLANK_TEXT else BoardTheme.TILE_TEXT
        drawCenteredText(canvas, text, x + size * 0.46f, y + size * 0.47f, size * 0.62f, color)
        if (!isBlank && letter >= 0) {
            drawCenteredText(
                canvas, TileSet.value(letter).toString(), x + size * 0.82f, y + size * 0.8f, size * 0.26f, BoardTheme.TILE_TEXT,
            )
        }
    }

    private fun drawCenteredText(canvas: Canvas, text: String, cx: Float, cy: Float, size: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2
        canvas.drawText(text, cx, baseline, textPaint)
    }

    private fun dragLetterForDisplay(): Int = when {
        dragTile != TileSet.BLANK -> dragTile
        else -> dragLetter
    }

    private fun rackTileX(index: Int): Float = rackStartX + index * rackSlot + (rackSlot - tileSize) / 2

    // ---------------------------------------------------------------- Hit testing

    private fun squareAt(x: Float, y: Float): Int {
        if (x < boardLeft || y < boardTop || x >= boardLeft + boardSize || y >= boardTop + boardSize) return -1
        val c = ((x - boardLeft) / cell).toInt()
        val r = ((y - boardTop) / cell).toInt()
        return r * Board.SIZE + c
    }

    private fun isInRackArea(x: Float, y: Float): Boolean =
        y >= rackTop - tileSize * 0.4f && y <= rackTop + tileSize * 1.4f &&
            x >= rackStartX - tileSize * 0.3f && x <= rackStartX + Rules.RACK_SIZE * rackSlot + tileSize * 0.3f

    private fun rackIndexAt(x: Float, y: Float): Int {
        if (!isInRackArea(x, y)) return -1
        val index = ((x - rackStartX) / rackSlot).toInt()
        return if (index in rack.indices) index else -1
    }

    private fun rackInsertIndexAt(x: Float): Int =
        ((x - rackStartX) / rackSlot + 0.5f).toInt().coerceIn(0, rack.size)

    private fun pendingAt(square: Int): PendingTile? =
        pending.firstOrNull { it.row * Board.SIZE + it.col == square }

    private fun isSquareFree(square: Int): Boolean =
        square >= 0 && !board.isOccupied(square / Board.SIZE, square % Board.SIZE) && pendingAt(square) == null

    // ---------------------------------------------------------------- Touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!inputEnabled) return false
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                dragging = false
                touchTarget = TouchTarget.NONE
                val rackIndex = rackIndexAt(x, y)
                val square = squareAt(x, y)
                if (rackIndex >= 0) {
                    touchTarget = TouchTarget.RACK_TILE
                    touchRackIndex = rackIndex
                } else if (square >= 0) {
                    val p = pendingAt(square)
                    if (p != null) {
                        touchTarget = TouchTarget.PENDING_TILE
                        touchPending = p
                    } else {
                        touchTarget = TouchTarget.SQUARE
                        touchSquare = square
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val canDrag = touchTarget == TouchTarget.RACK_TILE || touchTarget == TouchTarget.PENDING_TILE
                if (!dragging && canDrag && (abs(x - downX) > touchSlop || abs(y - downY) > touchSlop)) {
                    startDrag()
                }
                if (dragging) {
                    dragX = x
                    dragY = y
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) drop(x, y) else tap()
                touchTarget = TouchTarget.NONE
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelDrag()
                touchTarget = TouchTarget.NONE
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun startDrag() {
        when (touchTarget) {
            TouchTarget.RACK_TILE -> {
                dragTile = rack.removeAt(touchRackIndex)
                dragLetter = -1
                dragOriginRackIndex = touchRackIndex
            }
            TouchTarget.PENDING_TILE -> {
                val p = touchPending ?: return
                pending.remove(p)
                dragTile = p.tile
                dragLetter = p.letter
                dragOriginRackIndex = -1
            }
            else -> return
        }
        selectedRackIndex = -1
        dragging = true
        dragX = downX
        dragY = downY
        invalidate()
    }

    private fun drop(x: Float, y: Float) {
        dragging = false
        // The tile is drawn above the finger: aim with the tile, not the finger.
        val size = max(tileSize, cell * 1.4f)
        val square = squareAt(x, y - size * 0.7f).takeIf { it >= 0 } ?: squareAt(x, y)
        when {
            isInRackArea(x, y) -> rack.add(rackInsertIndexAt(x), dragTile)
            isSquareFree(square) -> addPending(square, dragTile, dragLetter)
            dragOriginRackIndex >= 0 -> rack.add(dragOriginRackIndex.coerceAtMost(rack.size), dragTile)
            else -> rack.add(dragTile)
        }
        dragTile = -1
        changed()
    }

    private fun cancelDrag() {
        if (!dragging) return
        dragging = false
        if (dragOriginRackIndex >= 0) rack.add(dragOriginRackIndex.coerceAtMost(rack.size), dragTile) else rack.add(dragTile)
        dragTile = -1
        changed()
    }

    private fun tap() {
        when (touchTarget) {
            TouchTarget.RACK_TILE -> {
                selectedRackIndex = if (selectedRackIndex == touchRackIndex) -1 else touchRackIndex
                invalidate()
            }
            TouchTarget.PENDING_TILE -> {
                val p = touchPending ?: return
                pending.remove(p)
                rack.add(p.tile)
                changed()
            }
            TouchTarget.SQUARE -> {
                if (selectedRackIndex in rack.indices && isSquareFree(touchSquare)) {
                    val tile = rack.removeAt(selectedRackIndex)
                    selectedRackIndex = -1
                    addPending(touchSquare, tile, -1)
                    changed()
                }
            }
            TouchTarget.NONE -> {
                if (selectedRackIndex >= 0) {
                    selectedRackIndex = -1
                    invalidate()
                }
            }
        }
    }

    private fun addPending(square: Int, tile: Int, knownLetter: Int) {
        val letter = if (tile == TileSet.BLANK) knownLetter else tile
        val p = PendingTile(square / Board.SIZE, square % Board.SIZE, tile, letter)
        pending.add(p)
        if (tile == TileSet.BLANK && letter < 0) {
            val callback = listener
            if (callback == null) {
                pending.remove(p)
                rack.add(tile)
                return
            }
            callback.onBlankNeedsLetter { chosen ->
                if (chosen == null) {
                    pending.remove(p)
                    rack.add(tile)
                } else {
                    p.letter = chosen
                }
                changed()
            }
        }
    }

    private fun changed() {
        invalidate()
        listener?.onPendingTilesChanged()
    }

    private companion object {
        /** Width of a rack slot relative to a tile (leaves a small gap between tiles). */
        const val SLOT_RATIO = 1.08f
        /** Rack frame thickness relative to a tile. */
        const val RACK_FRAME = 0.12f
    }
}

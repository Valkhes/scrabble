package fr.valkhes.motamot.ui.board

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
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
import kotlin.math.PI
import kotlin.math.sin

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
    // Horizontal rack: first slot starts at rackStartX, tiles at rackTop.
    // Vertical rack (wide screens, right of the board): tiles at rackStartX, first slot starts at rackTop.
    private var rackStartX = 0f
    private var rackTop = 0f
    private var rackVertical = false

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
    private var dragWithFinger = true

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
        stopReveal()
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
        PointF(rackTileX(index) + tileSize / 2, rackTileY(index) + tileSize / 2)

    // ---------------------------------------------------------------- Layout

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val pad = PADDING_DP * density
        val gap = GAP_DP * density
        val availW = w - 2 * pad
        val availH = h - 2 * pad

        // The rack is exactly as long as the board side; its frame adds RACK_FRAME * tile on each side.
        // On wide areas it stands vertically to the right of the board, so the board can use the full height.
        val tileRatio = 1f / (Rules.RACK_SIZE * SLOT_RATIO)
        val rackThicknessRatio = tileRatio * (1f + 2 * RACK_FRAME)
        rackVertical = w > h * 1.1f
        val side = if (rackVertical) {
            min(availH, (availW - gap) / (1f + rackThicknessRatio))
        } else {
            min(availW, (availH - gap) / (1f + rackThicknessRatio))
        }

        cell = floor(side / Board.SIZE)
        boardSize = cell * Board.SIZE
        tileSize = boardSize * tileRatio
        rackSlot = tileSize * SLOT_RATIO

        val total = boardSize + gap + boardSize * rackThicknessRatio
        if (rackVertical) {
            boardLeft = max(pad, (w - total) / 2f)
            boardTop = (h - boardSize) / 2f
            rackStartX = boardLeft + boardSize + gap + tileSize * RACK_FRAME
            rackTop = boardTop
        } else {
            boardTop = max(pad, (h - total) / 2f)
            boardLeft = (w - boardSize) / 2f
            rackTop = boardTop + boardSize + gap + tileSize * RACK_FRAME
            rackStartX = boardLeft
        }
    }

    // ---------------------------------------------------------------- Drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cell <= 0f) return
        drawBoard(canvas)
        drawRack(canvas)
        if (dragging) {
            // Over the board the tile is shown already laid, faded, in the square it will land on,
            // and follows the finger square by square. Elsewhere it floats freely.
            val target = dropSquare()
            if (target >= 0) {
                val x = boardLeft + (target % Board.SIZE) * cell
                val y = boardTop + (target / Board.SIZE) * cell
                val layer = canvas.saveLayerAlpha(x - cell, y - cell, x + 2 * cell, y + 2 * cell, GHOST_ALPHA)
                drawTile(
                    canvas, x, y, cell, dragLetterForDisplay(), dragTile == TileSet.BLANK,
                    BoardTheme.PENDING_TILE, BoardTheme.SELECTED_EDGE, 3 * density,
                )
                canvas.restoreToCount(layer)
                return
            }
            val size = dragTileSize()
            drawTile(
                canvas, dragTileCenterX() - size / 2, dragTileCenterY() - size / 2, size, dragLetterForDisplay(),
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
        val now = SystemClock.uptimeMillis()
        val popping = ArrayList<Int>()
        for (r in 0 until Board.SIZE) for (c in 0 until Board.SIZE) {
            val x = boardLeft + c * cell
            val y = boardTop + r * cell
            val square = r * Board.SIZE + c
            val letter = if (square in hiddenSquares) Board.EMPTY else board.letterAt(r, c)
            if (letter != Board.EMPTY) {
                val popStart = revealTimes[square]
                if (popStart != null && now - popStart < POP_MS) {
                    // The tile is drawn after the grid, on top of its neighbours; draw the square under it.
                    popping.add(square)
                } else {
                    val fill = if (square in lastMoveSquares) BoardTheme.LAST_MOVE_TILE else BoardTheme.TILE
                    drawTile(canvas, x + inset, y + inset, cell - 2 * inset, letter, board.isBlankAt(r, c), fill, BoardTheme.TILE_EDGE, density)
                    continue
                }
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
        // Tiles of the opponent's move landing one by one: they grow past their square, then settle.
        for (square in popping) {
            val r = square / Board.SIZE
            val c = square % Board.SIZE
            val progress = (now - revealTimes.getValue(square)).toFloat() / POP_MS
            val size = (cell - 2 * inset) * (1f + POP_GROWTH * sin(PI * progress).toFloat())
            val cx = boardLeft + (c + 0.5f) * cell
            val cy = boardTop + (r + 0.5f) * cell
            drawTile(
                canvas, cx - size / 2, cy - size / 2, size, board.letterAt(r, c), board.isBlankAt(r, c),
                BoardTheme.LAST_MOVE_TILE, BoardTheme.SELECTED_EDGE, 2 * density,
            )
        }
        if (popping.isNotEmpty()) postInvalidateOnAnimation()
    }

    // ---------------------------------------------------------------- Opponent move animation

    private val hiddenSquares = HashSet<Int>()
    private val revealTimes = HashMap<Int, Long>()
    private var revealGeneration = 0

    /** True while the tiles of the opponent's move are still being laid. */
    var isRevealing: Boolean = false
        private set

    /**
     * Lays the tiles of a move (already on the board) one by one, with a small bounce,
     * then calls [onDone]. Calling [showGame] cancels it.
     */
    fun revealMove(placements: List<Placement>, onDone: () -> Unit) {
        stopReveal()
        val generation = revealGeneration
        val squares = placements.sortedWith(compareBy({ it.row }, { it.col })).map { it.row * Board.SIZE + it.col }
        hiddenSquares.addAll(squares)
        isRevealing = true
        squares.forEachIndexed { i, square ->
            postDelayed({
                if (generation == revealGeneration) {
                    hiddenSquares.remove(square)
                    revealTimes[square] = SystemClock.uptimeMillis()
                    invalidate()
                }
            }, REVEAL_START_MS + i * REVEAL_INTERVAL_MS)
        }
        postDelayed({
            if (generation == revealGeneration) {
                isRevealing = false
                revealTimes.clear()
                invalidate()
                onDone()
            }
        }, REVEAL_START_MS + squares.size * REVEAL_INTERVAL_MS + POP_MS)
        invalidate()
    }

    private fun stopReveal() {
        revealGeneration++
        hiddenSquares.clear()
        revealTimes.clear()
        isRevealing = false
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
        val length = Rules.RACK_SIZE * rackSlot
        if (rackVertical) {
            rect.set(rackStartX - pad, rackTop - pad, rackStartX + tileSize + pad, rackTop + length + pad)
        } else {
            rect.set(rackStartX - pad, rackTop - pad, rackStartX + length + pad, rackTop + tileSize + pad)
        }
        canvas.drawRoundRect(rect, pad, pad, fillPaint)

        for (i in 0 until Rules.RACK_SIZE) {
            val x = rackTileX(i)
            val y = rackTileY(i)
            if (i >= rack.size) {
                fillPaint.color = BoardTheme.RACK_SLOT
                rect.set(x, y, x + tileSize, y + tileSize)
                canvas.drawRoundRect(rect, tileSize * 0.12f, tileSize * 0.12f, fillPaint)
                continue
            }
            val tile = rack[i]
            val selected = i == selectedRackIndex
            // A selected tile pops out towards the board.
            val lift = if (selected) tileSize * 0.18f else 0f
            drawTile(
                canvas, if (rackVertical) x - lift else x, if (rackVertical) y else y - lift, tileSize,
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

    private fun rackTileX(index: Int): Float =
        if (rackVertical) rackStartX else rackStartX + index * rackSlot + (rackSlot - tileSize) / 2

    private fun rackTileY(index: Int): Float =
        if (rackVertical) rackTop + index * rackSlot + (rackSlot - tileSize) / 2 else rackTop

    /** Distance along the rack from its first slot. */
    private fun rackOffset(x: Float, y: Float): Float = if (rackVertical) y - rackTop else x - rackStartX

    // ---------------------------------------------------------------- Hit testing

    private fun squareAt(x: Float, y: Float): Int {
        if (x < boardLeft || y < boardTop || x >= boardLeft + boardSize || y >= boardTop + boardSize) return -1
        val c = ((x - boardLeft) / cell).toInt()
        val r = ((y - boardTop) / cell).toInt()
        return r * Board.SIZE + c
    }

    private fun isInRackArea(x: Float, y: Float): Boolean {
        val along = rackOffset(x, y)
        val across = if (rackVertical) x - rackStartX else y - rackTop
        return across >= -tileSize * 0.4f && across <= tileSize * 1.4f &&
            along >= -tileSize * 0.3f && along <= Rules.RACK_SIZE * rackSlot + tileSize * 0.3f
    }

    private fun rackIndexAt(x: Float, y: Float): Int {
        if (!isInRackArea(x, y)) return -1
        val index = (rackOffset(x, y) / rackSlot).toInt()
        return if (index in rack.indices) index else -1
    }

    private fun rackInsertIndexAt(x: Float, y: Float): Int =
        (rackOffset(x, y) / rackSlot + 0.5f).toInt().coerceIn(0, rack.size)

    private fun pendingAt(square: Int): PendingTile? =
        pending.firstOrNull { it.row * Board.SIZE + it.col == square }

    private fun isSquareFree(square: Int): Boolean =
        square >= 0 && !board.isOccupied(square / Board.SIZE, square % Board.SIZE) && pendingAt(square) == null

    // ---------------------------------------------------------------- Dragged tile

    private fun dragTileSize(): Float = max(tileSize, cell * 1.4f)

    private fun dragTileCenterX(): Float = dragX

    /** With a finger the tile floats above it so the letter stays visible; a mouse hides nothing. */
    private fun dragTileCenterY(): Float = if (dragWithFinger) dragY - dragTileSize() * 0.7f else dragY

    /**
     * The square the dragged tile would land on: the free square closest to the tile's centre
     * (not the finger), within reach, so a slightly imprecise gesture still lands where expected.
     * -1 when the tile is not over the board.
     */
    private fun dropSquare(): Int {
        val cx = dragTileCenterX()
        val cy = dragTileCenterY()
        val under = squareAt(cx, cy)
        if (under < 0) return -1
        if (isSquareFree(under)) return under
        var best = -1
        var bestDistance = Float.MAX_VALUE
        val row = under / Board.SIZE
        val col = under % Board.SIZE
        for (r in row - 1..row + 1) for (c in col - 1..col + 1) {
            if (r !in 0 until Board.SIZE || c !in 0 until Board.SIZE) continue
            val square = r * Board.SIZE + c
            if (!isSquareFree(square)) continue
            val dx = boardLeft + (c + 0.5f) * cell - cx
            val dy = boardTop + (r + 0.5f) * cell - cy
            val distance = dx * dx + dy * dy
            if (distance < bestDistance) {
                bestDistance = distance
                best = square
            }
        }
        val reach = cell * DROP_REACH
        return if (bestDistance <= reach * reach) best else -1
    }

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
                dragWithFinger = event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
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
        dragX = x
        dragY = y
        dragging = false
        // Always the square previewed while dragging.
        val square = dropSquare()
        val overBoard = squareAt(dragTileCenterX(), dragTileCenterY()) >= 0
        when {
            square >= 0 -> addPending(square, dragTile, dragLetter)
            !overBoard && isInRackArea(x, y) -> rack.add(rackInsertIndexAt(x, y), dragTile)
            !overBoard && isInRackArea(dragTileCenterX(), dragTileCenterY()) ->
                rack.add(rackInsertIndexAt(dragTileCenterX(), dragTileCenterY()), dragTile)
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

    companion object {
        /** Width of a rack slot relative to a tile (leaves a small gap between tiles). */
        private const val SLOT_RATIO = 1.08f
        /** Rack frame thickness relative to a tile. */
        private const val RACK_FRAME = 0.12f
        private const val PADDING_DP = 8f
        private const val GAP_DP = 8f

        /** Opacity (0-255) of the preview drawn in the square a dragged tile will land on. */
        private const val GHOST_ALPHA = 170
        /** How far (in squares) from the dragged tile's centre a free square still catches it. */
        private const val DROP_REACH = 0.9f

        // Opponent move animation: one tile every REVEAL_INTERVAL_MS, each growing by POP_GROWTH for POP_MS.
        private const val REVEAL_START_MS = 150L
        private const val REVEAL_INTERVAL_MS = 300L
        private const val POP_MS = 350L
        private const val POP_GROWTH = 0.35f

        /** View height needed for a board as wide as [width], with the horizontal rack below it. */
        fun heightForWidth(width: Int, density: Float): Int {
            val pad = PADDING_DP * density
            val side = width - 2 * pad
            val rackThickness = side / (Rules.RACK_SIZE * SLOT_RATIO) * (1f + 2 * RACK_FRAME)
            return (side + GAP_DP * density + rackThickness + 2 * pad).toInt() + 1
        }

        /** View width needed for a board as tall as [height], with the vertical rack beside it. */
        fun widthForFullHeight(height: Int, density: Float): Int {
            val pad = PADDING_DP * density
            val side = height - 2 * pad
            val rackThickness = side / (Rules.RACK_SIZE * SLOT_RATIO) * (1f + 2 * RACK_FRAME)
            return (side + GAP_DP * density + rackThickness + 2 * pad).toInt() + 1
        }
    }
}

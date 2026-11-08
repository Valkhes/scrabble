package fr.valkhes.motamot.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import fr.valkhes.motamot.core.game.Player
import fr.valkhes.motamot.core.model.Board
import fr.valkhes.motamot.core.model.TileSet
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * Drives the real game screen on the JVM: loads the dictionary, lays tiles by tapping,
 * asks for a hint, plays it, lets the computer answer, and saves screenshots to build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityUiTest {

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletLandscape() = playOneRound("tablet")

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun phonePortrait() = playOneRound("phone")

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-mdpi")
    fun tabletPortrait() = playOneRound("tablet-portrait")

    @Test
    @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun phoneLandscape() = playOneRound("phone-landscape")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun rulesAreReadable() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        waitFor { activity.gameController != null }
        click(activity, "Menu")
        val menu = ShadowDialog.getLatestDialog()
        findButton(menu.window!!.decorView, "Règles")!!.performClick()
        idle()
        val rules = ShadowDialog.getLatestDialog()
        assertTrue(rules !== menu && rules.isShowing)
        val view = rules.window!!.decorView
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        // Render the whole scrollable content, not just the visible part.
        val content = (view as ViewGroup).findTextView("Règles du jeu")!!.parent as View
        // Dialog windows are not laid out by Robolectric: measure the content at a typical dialog width.
        val width = 600
        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        content.layout(0, 0, width, content.measuredHeight)
        val bitmap = Bitmap.createBitmap(width, content.measuredHeight, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        content.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "rules.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun ViewGroup.findTextView(text: String): android.widget.TextView? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child is android.widget.TextView && child.text.toString() == text) return child
            if (child is ViewGroup) child.findTextView(text)?.let { return it }
        }
        return null
    }

    private fun playOneRound(device: String) {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        waitFor { activity.gameController != null }
        val controller = activity.gameController!!
        waitFor { activity.isWaitingForPlayer }
        screenshot(activity, "$device-1-start")

        // Tap a rack tile, then a free square: the tile must land on the board.
        val board = activity.board
        val game = controller.game
        val (row, col) = freeSquareNextToTiles(game.board)
        // Avoid a blank here: it would open the letter dialog.
        val tileIndex = board.rackTiles().indexOfFirst { it != TileSet.BLANK }
        tap(board, board.rackTileCenter(tileIndex).x, board.rackTileCenter(tileIndex).y)
        tap(board, board.squareCenter(row, col).x, board.squareCenter(row, col).y)
        assertTrue("Tile should be on the board", board.placements().size == 1)
        screenshot(activity, "$device-2-tile-laid")
        click(activity, "Reprendre")
        assertFalse(board.hasPendingTiles)

        // Ask for an idea and play it.
        val turnsBefore = game.history.size
        // Full label on tablets, short one on phones.
        click(activity, if (findButton(activity.window.decorView, "Une idée") != null) "Une idée" else "Idée")
        waitFor { board.hasPendingTiles }
        screenshot(activity, "$device-3-hint")
        click(activity, "Valider")
        assertTrue(game.history.size > turnsBefore)
        assertTrue(game.score(Player.HUMAN) > 0)
        screenshot(activity, "$device-4-computer-thinking")

        waitFor { activity.isWaitingForPlayer || game.isOver }
        assertTrue(game.history.size >= turnsBefore + 2)
        screenshot(activity, "$device-5-computer-played")
    }

    private fun freeSquareNextToTiles(board: Board): Pair<Int, Int> {
        if (board.isEmpty) return Board.CENTER to Board.CENTER
        for (r in 0 until Board.SIZE) for (c in 0 until Board.SIZE) {
            if (!board.isOccupied(r, c) && board.hasOccupiedNeighbor(r, c)) return r to c
        }
        error("No free square")
    }

    private fun waitFor(timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "Timed out" }
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun tap(view: View, x: Float, y: Float) {
        view.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(0, 50, MotionEvent.ACTION_UP, x, y, 0))
        idle()
    }

    private fun click(activity: MainActivity, label: String) {
        val button = findButton(activity.window.decorView, label) ?: error("No button '$label'")
        assertTrue("Button '$label' is disabled", button.isEnabled)
        button.performClick()
        idle()
    }

    private fun findButton(view: View, label: String): Button? {
        if (view is Button && view.text.toString().startsWith(label)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findButton(view.getChildAt(i), label)?.let { return it }
        }
        return null
    }

    private fun screenshot(activity: MainActivity, name: String) {
        // Let pending layout passes run (they are scheduled on animation frames).
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        val root = activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

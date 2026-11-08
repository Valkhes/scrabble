package fr.valkhes.motamot.ui.board

import android.graphics.Color
import fr.valkhes.motamot.core.model.Premium

/** Colors of the board and tiles: high contrast, readable for older eyes. */
object BoardTheme {
    val FRAME = Color.parseColor("#37474F")
    val GRID_LINE = Color.parseColor("#90A4AE")
    val SQUARE = Color.parseColor("#F7F4EC")
    val TRIPLE_WORD = Color.parseColor("#E8743B")
    val DOUBLE_WORD = Color.parseColor("#F6C28B")
    val TRIPLE_LETTER = Color.parseColor("#3F8F72")
    val DOUBLE_LETTER = Color.parseColor("#A7D7C5")
    val PREMIUM_TEXT_DARK = Color.parseColor("#4E342E")
    val PREMIUM_TEXT_LIGHT = Color.WHITE

    val TILE = Color.parseColor("#FFF3D6")
    val TILE_EDGE = Color.parseColor("#B8925A")
    val TILE_TEXT = Color.parseColor("#2B1D10")
    val BLANK_TEXT = Color.parseColor("#1565C0")
    val LAST_MOVE_TILE = Color.parseColor("#FFE97A")
    val PENDING_TILE = Color.parseColor("#C8E6C9")
    val PENDING_EDGE = Color.parseColor("#2E7D32")
    val SELECTED_EDGE = Color.parseColor("#F57C00")

    val RACK = Color.parseColor("#5D4037")
    val RACK_SLOT = Color.parseColor("#795548")

    fun premiumColor(premium: Premium): Int = when (premium) {
        Premium.TRIPLE_WORD -> TRIPLE_WORD
        Premium.DOUBLE_WORD -> DOUBLE_WORD
        Premium.TRIPLE_LETTER -> TRIPLE_LETTER
        Premium.DOUBLE_LETTER -> DOUBLE_LETTER
        Premium.NONE -> SQUARE
    }

    fun premiumTextColor(premium: Premium): Int =
        if (premium == Premium.TRIPLE_WORD || premium == Premium.TRIPLE_LETTER) PREMIUM_TEXT_LIGHT else PREMIUM_TEXT_DARK
}

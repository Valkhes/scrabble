package fr.valkhes.motamot.core

import fr.valkhes.motamot.core.dictionary.Dawg
import fr.valkhes.motamot.core.model.Placement
import java.io.File

/** Shared access to the real ODS8 dictionary for tests. */
object TestDictionary {
    val dawg: Dawg by lazy {
        val path = System.getProperty("dawg.path") ?: error("dawg.path system property missing")
        File(path).inputStream().use { Dawg.read(it) }
    }

    /** Placements spelling [word] from (row, col); a lower case letter is a blank. */
    fun word(word: String, row: Int, col: Int, horizontal: Boolean = true): List<Placement> =
        word.mapIndexed { i, ch ->
            Placement(
                if (horizontal) row else row + i,
                if (horizontal) col + i else col,
                ch.uppercaseChar() - 'A',
                isBlank = ch.isLowerCase(),
            )
        }
}

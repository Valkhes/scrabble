package fr.valkhes.motamot.data

import android.content.Context
import fr.valkhes.motamot.core.dictionary.Dawg

/** Loads the official French word list (ODS8) bundled in the assets, once per process. */
object DictionaryLoader {
    private const val ASSET_NAME = "ods8.dawg"

    @Volatile
    private var cached: Dawg? = null

    /** Blocking: call from a background thread. */
    fun load(context: Context): Dawg {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val dawg = context.assets.open(ASSET_NAME).use { Dawg.read(it) }
            cached = dawg
            return dawg
        }
    }
}

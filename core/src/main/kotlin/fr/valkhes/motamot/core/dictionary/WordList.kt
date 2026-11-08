package fr.valkhes.motamot.core.dictionary

/** A set of valid words, all in upper case A-Z. */
interface WordList {
    fun contains(word: String): Boolean
}

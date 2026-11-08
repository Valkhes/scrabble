package fr.valkhes.motamot.core.dictionary

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Directed acyclic word graph, as produced by tools/dawg-builder/BuildDawg.java.
 *
 * A node is identified by the index of its first outgoing edge; node 0 has no children.
 * Edge bits: 0-4 letter, 5 target ends a word, 6 last edge of the node, 7-31 target node.
 */
class Dawg private constructor(private val edges: IntArray, val root: Int) : WordList {

    /** Index of the edge leaving [node] with [letter], or [NO_EDGE]. */
    fun findEdge(node: Int, letter: Int): Int {
        if (node == 0) return NO_EDGE
        var i = node
        while (true) {
            val e = edges[i]
            if (e and LETTER_MASK == letter) return i
            if (e and LAST_FLAG != 0) return NO_EDGE
            i++
        }
    }

    fun letter(edge: Int): Int = edges[edge] and LETTER_MASK
    fun target(edge: Int): Int = edges[edge] ushr 7
    fun endsWord(edge: Int): Boolean = edges[edge] and TERMINAL_FLAG != 0
    fun isLastEdge(edge: Int): Boolean = edges[edge] and LAST_FLAG != 0

    /** Calls [action] with every edge leaving [node]. */
    inline fun forEachEdge(node: Int, action: (edge: Int) -> Unit) {
        if (node == 0) return
        var i = node
        while (true) {
            action(i)
            if (isLastEdge(i)) return
            i++
        }
    }

    override fun contains(word: String): Boolean {
        if (word.isEmpty()) return false
        var node = root
        var edge = NO_EDGE
        for (c in word) {
            val letter = c - 'A'
            if (letter !in 0..25) return false
            edge = findEdge(node, letter)
            if (edge == NO_EDGE) return false
            node = target(edge)
        }
        return endsWord(edge)
    }

    companion object {
        const val NO_EDGE = -1
        private const val MAGIC = 0x44415747
        private const val LETTER_MASK = 31
        private const val TERMINAL_FLAG = 32
        private const val LAST_FLAG = 64

        @Throws(IOException::class)
        fun read(input: InputStream): Dawg {
            val buffer = ByteBuffer.wrap(input.readBytes())
            if (buffer.getInt() != MAGIC) throw IOException("Not a DAWG file")
            val count = buffer.getInt()
            val root = buffer.getInt()
            val edges = IntArray(count)
            buffer.asIntBuffer().get(edges)
            return Dawg(edges, root)
        }
    }
}

package fr.valkhes.motamot.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DawgTest {
    private val dawg = TestDictionary.dawg

    @Test
    fun knowsCommonAndOfficialWords() {
        listOf("MAISON", "MAISONS", "QI", "KA", "ZYTHUMS", "AA", "JOUER", "OXYDE").forEach {
            assertTrue(it, dawg.contains(it))
        }
    }

    @Test
    fun rejectsNonWords() {
        listOf("", "A", "MAISO", "XQZ", "maison", "MAISONSS", "ÉTÉ").forEach {
            assertFalse(it, dawg.contains(it))
        }
    }
}

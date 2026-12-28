package org.schabi.newpipe.util.text

import org.junit.Assert.assertEquals
import org.junit.Test

class DescriptionChaptersTest {
    private fun find(text: String, duration: Long = 5000) = DescriptionChapters.find(text, duration).map { it.startTimeSeconds to it.title }

    @Test
    fun `chapters are found with the title on either side`() {
        assertEquals(
            listOf(0 to "Intro", 75 to "La suite : partie 1", 3725 to "Fin"),
            find("Bonjour !\n\n00:00 - 01:15 Intro\n(1:15) La suite : partie 1\nFin 1:02:05\n\nMerci à tous")
        )
    }

    @Test
    fun `unrelated timestamps are not chapters`() {
        assertEquals(emptyList<Any>(), find("Regardez à 3:20 !\nEt aussi 4:10 ici\nou 5:30 là"))
        assertEquals(emptyList<Any>(), find("0:00 Intro\n1:00 Fin"))
        assertEquals(emptyList<Any>(), find("0:00 a\n0:02 b\n0:04 c"))
        assertEquals(emptyList<Any>(), find("0:00 a\n1:00 b\n9:00 c", duration = 100))
    }

    @Test
    fun `the list ends when the times go back`() {
        assertEquals(
            listOf(0 to "a", 60 to "b", 120 to "c"),
            find("0:00 a\n1:00 b\n2:00 c\nAutre vidéo :\n0:00 x\n3:00 y")
        )
    }
}

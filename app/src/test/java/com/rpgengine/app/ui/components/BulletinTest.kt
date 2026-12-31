package com.rpgengine.app.ui.components

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class BulletinTest {
    private val first = LocalDate.of(2027,1,1)
    @Test fun newYearUsesLocalDateAndIndependentReceipts() {
        val card = Bulletins.entries.single { it.id=="new-year-2027" }
        assertFalse(card in Bulletins.published(first.minusDays(1), emptySet()))
        assertEquals(card, Bulletins.pending(first,setOf("older")))
        assertEquals(card, Bulletins.pending(first.plusMonths(3), emptySet()))
        val seen = setOf(card.id)
        assertNull(Bulletins.pending(first.plusDays(3),seen))
        assertTrue(card in Bulletins.published(first.plusYears(1),seen))
        assertTrue(card in Bulletins.published(first.minusDays(1),seen))
        assertEquals(Bulletins.entries.size,Bulletins.entries.distinctBy { it.id }.size)
    }
}

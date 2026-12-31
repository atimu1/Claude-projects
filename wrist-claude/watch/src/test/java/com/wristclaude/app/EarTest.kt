package com.wristclaude.app

import org.junit.Assert.*
import org.junit.Test

class EarTest {
    @Test fun keepsTheLastMoments() {
        val t = Tail(5)
        t.add(shortArrayOf(1, 2, 3), 3); assertArrayEquals(shortArrayOf(1, 2, 3), t.all())
        t.add(shortArrayOf(4, 5, 6, 7), 4); assertArrayEquals(shortArrayOf(3, 4, 5, 6, 7), t.all())
        assertArrayEquals(shortArrayOf(6, 7), t.last(2))
    }

    @Test fun endsAfterAPause() {
        val t = Take(7000)
        repeat(20) { assertFalse(t.step(100, false)) }
        repeat(10) { assertFalse(t.step(100, true)) }
        repeat(9) { assertFalse(t.step(100, false)) }
        assertTrue(t.step(100, false)); assertTrue(t.spoke)
    }

    @Test fun givesUpWhenNobodySpeaks() {
        val t = Take(3000)
        repeat(29) { assertFalse(t.step(100, false)) }
        assertTrue(t.step(100, false)); assertFalse(t.spoke)
    }

    @Test fun oldSoundIsKeptButNotJudged() {
        val t = Take(3000); var seen = 0
        t.before(ShortArray(8000)); t.add(ShortArray(1600), 1600); t.windows { seen += it.size }
        assertEquals(1536, seen); assertEquals(9600, t.all().size)
    }

    @Test fun gateSleepsInQuietAndSteadyNoise() {
        val g = Gate()
        repeat(100) { g.hear(0.002f) }
        assertFalse(g.hear(0.002f)); assertTrue(g.hear(0.02f))
        repeat(1200) { g.hear(0.02f) }
        assertFalse(g.hear(0.02f)); assertTrue(g.hear(0.05f))
    }
}

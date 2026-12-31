package com.wristclaude.app

import org.junit.Assert.*
import org.junit.Test

class WordsTest {
    @Test fun takesTheCallOff() {
        assertEquals("what's 5 times 6?", Words.withoutCall("Hey Claude, what's 5 times 6?"))
        assertEquals("how long do I boil eggs?", Words.withoutCall(" Hey, Cloud. how long do I boil eggs?"))
        assertEquals("", Words.withoutCall("Hey Claude."))
        assertEquals("Hey there, who was Claude Monet?", Words.withoutCall("Hey there, who was Claude Monet?"))
    }

    @Test fun checksItWasCalled() {
        assertTrue(Words.wasCalled("Hey Claude, what time is it?"))
        assertTrue(Words.wasCalled("so yeah. Hey, Clod."))
        assertFalse(Words.wasCalled("I think we should leave around nine tomorrow."))
    }

    @Test fun knowsStop() {
        assertTrue(Words.isStop("Never mind."))
        assertTrue(Words.isStop("That’s all!"))
        assertFalse(Words.isStop("Stop the timer at what temperature?"))
        assertTrue(Words.isFresh("New conversation."))
    }

    @Test fun readsPlainly() {
        assertEquals("Boil eggs for 10 minutes. See the guide.", Words.speakable("**Boil** eggs for `10` minutes.\n- See [the guide](https://a.b/c)."))
    }

    @Test fun splitsSentences() {
        assertEquals("About ten minutes. ".length, Words.ready("About ten minutes. Then"))
        assertEquals(0, Words.ready("Ask for Dr. Smith at the"))
        assertEquals(0, Words.ready("It costs about 3.50 at the"))
        assertEquals(0, Words.ready("Yes. It"))
        assertEquals("Yes. It really is that simple. ".length, Words.ready("Yes. It really is that simple. And"))
        assertEquals("The answer is 5. ".length, Words.ready("The answer is 5. Then"))
    }
}

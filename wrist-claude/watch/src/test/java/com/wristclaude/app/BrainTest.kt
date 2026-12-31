package com.wristclaude.app

import org.junit.Assert.*
import org.junit.Test

class BrainTest {
    private fun run(s: String): Pair<String, Int> {
        val out = StringBuilder(); var looks = 0
        Brain.read(s.trimIndent().byteInputStream(), { true }, { looks++ }, { out.append(it) })
        return out.toString() to looks
    }

    @Test fun readsAnAnswerWithASearch() {
        val (text, looks) = run("""
            event: message_start
            data: {"type":"message_start","message":{"id":"m","content":[]}}

            data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}
            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"hmm"}}
            data: {"type":"content_block_start","index":1,"content_block":{"type":"server_tool_use","id":"s","name":"web_search","input":{}}}
            data: {"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"q"}}
            data: {"type":"content_block_start","index":2,"content_block":{"type":"web_search_tool_result","content":[]}}
            data: {"type":"content_block_start","index":3,"content_block":{"type":"text","text":""}}
            data: {"type":"content_block_delta","index":3,"delta":{"type":"text_delta","text":"It's 40 "}}
            data: {"type":"ping"}
            data: {"type":"content_block_delta","index":3,"delta":{"type":"text_delta","text":"degrees."}}
            data: {"type":"message_stop"}
        """)
        assertEquals("It's 40 degrees.", text)
        assertEquals(1, looks)
    }

    @Test(expected = Told::class) fun saysWhenItBreaks() { run("""data: {"type":"error","error":{"type":"overloaded_error","message":"x"}}""") }

    @Test fun explainsProblems() {
        assertTrue(Brain.problem(401, "").contains("key"))
        assertTrue(Brain.problem(400, """{"error":{"message":"Your credit balance is too low"}}""").contains("credit"))
        assertTrue(Brain.problem(502, "<html>").contains("busy"))
    }

    @Test fun asksProperly() {
        val b = Brain.body(Brain.HAIKU, "I sell houses", "Friday", false, listOf(Brain.Turn("user", "hi")))
        assertFalse(b.has("tools"))
        assertTrue(b.getString("system").contains("I sell houses"))
        assertEquals("user", b.getJSONArray("messages").getJSONObject(0).getString("role"))
    }
}

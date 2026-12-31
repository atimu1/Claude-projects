package com.wristclaude.app

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** A message the person can read as it is. */
class Told(msg: String) : IOException(msg)

/** Watches often lose their connection for a moment. Tries once more when the first try never got through. */
fun <T> twice(f: () -> T): T = try { f() } catch (e: IOException) {
    if (e is java.net.ConnectException || e is java.net.UnknownHostException || e is java.net.NoRouteToHostException) { Thread.sleep(2000); f() } else throw e
}

/** Groq's Whisper turns the recording into text. */
object Groq {
    fun transcribe(audio: ByteArray, name: String, key: String, words: String): String {
        val b = "----wc" + System.nanoTime()
        val h = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
        try {
            h.requestMethod = "POST"
            h.doOutput = true
            h.connectTimeout = 12000
            h.readTimeout = 25000
            h.setRequestProperty("Authorization", "Bearer $key")
            h.setRequestProperty("Content-Type", "multipart/form-data; boundary=$b")
            h.outputStream.use { o ->
                fun field(k: String, v: String) = o.write("--$b\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n".toByteArray())
                field("model", "whisper-large-v3-turbo")
                field("response_format", "json")
                field("temperature", "0")
                field("language", "en")
                field("prompt", ("Hey Claude, " + words).take(600))
                o.write("--$b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray())
                o.write(audio)
                o.write("\r\n--$b--\r\n".toByteArray())
            }
            val code = h.responseCode
            if (code == 401) throw Told("Groq didn't accept its key. Check it in the phone app.")
            if (code == 429) throw Told("Groq's free limit is used up for now. Try again in a bit.")
            if (code >= 400) throw Told("Groq had a problem ($code). Try again.")
            return JSONObject(h.inputStream.bufferedReader().readText()).optString("text").trim()
        } finally {
            h.disconnect()
        }
    }
}

/** Asks Claude and hands over the answer as it arrives. */
object Brain {
    const val HAIKU = "claude-haiku-5-5"

    class Turn(val who: String, val text: String)

    fun body(model: String, about: String, now: String, search: Boolean, turns: List<Turn>): JSONObject {
        val sys = StringBuilder("You are Claude, answering out loud on someone's wristwatch while their hands are busy. "
            + "Your words are read by a text-to-speech voice, so write plain spoken sentences: no lists, headings, symbols, links or emoji. "
            + "Give the answer first, usually in one to three sentences; go longer only when asked or when steps are needed, and then give a few steps at a time. "
            + "The question came through speech recognition, so read past small mishearings. "
            + "If you aren't sure of something, say so briefly. You can't set timers, send messages or control devices from here; say so if asked. "
            + "It is now $now.")
        if (search) sys.append(" Search the web only when the answer depends on current information.")
        if (about.isNotBlank()) sys.append("\n\nWhat the person told you about themselves:\n").append(about.trim())
        val o = JSONObject()
            .put("model", model).put("max_tokens", 3000).put("stream", true)
            .put("system", sys.toString())
            .put("output_config", JSONObject().put("effort", "low"))
            .put("messages", JSONArray().also { a -> turns.forEach { a.put(JSONObject().put("role", it.who).put("content", it.text)) } })
        if (search) o.put("tools", JSONArray().put(JSONObject()
            .put("type", "web_search_20250305").put("name", "web_search").put("max_uses", 2)))
        return o
    }

    /** Blocking. go() is asked now and then whether the person still wants this. */
    fun ask(key: String, body: JSONObject, go: () -> Boolean, onSearch: () -> Unit, onText: (String) -> Unit) {
        val h = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        try {
            h.requestMethod = "POST"
            h.doOutput = true
            h.connectTimeout = 12000
            h.readTimeout = 60000
            h.setRequestProperty("x-api-key", key)
            h.setRequestProperty("anthropic-version", "2023-06-01")
            h.setRequestProperty("content-type", "application/json")
            h.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = h.responseCode
            if (code >= 400) throw Told(problem(code, h.errorStream?.bufferedReader()?.readText() ?: ""))
            read(h.inputStream, go, onSearch, onText)
        } finally {
            h.disconnect()
        }
    }

    fun problem(code: Int, body: String): String {
        val said = try { JSONObject(body).getJSONObject("error").getString("message") } catch (e: Exception) { "" }
        return when {
            code == 401 -> "Claude didn't accept the key. Check it in the phone app."
            said.contains("credit balance", true) -> "Your Claude API account is out of credit."
            code == 429 -> "Too many questions at once. Try again in a minute."
            code == 529 || code >= 500 -> "Claude is busy right now. Try again."
            else -> "Claude had a problem ($code). ${said.take(120)}".trim()
        }
    }

    /** The answer arrives as lines of "data: {json}". */
    fun read(input: InputStream, go: () -> Boolean, onSearch: () -> Unit, onText: (String) -> Unit) {
        input.bufferedReader().use { r ->
            while (go()) {
                val line = r.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val e = JSONObject(line.substring(5))
                when (e.optString("type")) {
                    "content_block_delta" -> e.getJSONObject("delta").let { if (it.optString("type") == "text_delta") onText(it.getString("text")) }
                    "content_block_start" -> if (e.getJSONObject("content_block").optString("type") == "server_tool_use") onSearch()
                    "error" -> throw Told("Claude stopped partway. Try again.")
                    "message_stop" -> return
                }
            }
        }
    }
}

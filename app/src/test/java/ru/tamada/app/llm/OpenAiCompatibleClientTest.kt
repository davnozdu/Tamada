package ru.tamada.app.llm

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

class OpenAiCompatibleClientTest {
    private val server = ServerSocket(0)
    private val requests = mutableListOf<JSONObject>()

    @After
    fun tearDown() = server.close()

    /** Answers each request with the next (code, body) pair. */
    private fun serve(vararg replies: Pair<Int, String>) = thread {
        for ((code, body) in replies) {
            val s = runCatching { server.accept() }.getOrNull() ?: return@thread
            s.use {
                val input = it.getInputStream().buffered()
                val head = ByteArrayOutputStream()
                while (!head.toString().endsWith("\r\n\r\n")) head.write(input.read())
                val length = Regex("Content-Length: (\\d+)", RegexOption.IGNORE_CASE).find(head.toString())!!.groupValues[1].toInt()
                val buf = ByteArray(length)
                var n = 0
                while (n < length) n += input.read(buf, n, length - n)
                requests += JSONObject(String(buf, Charsets.UTF_8))
                val bytes = body.toByteArray()
                it.getOutputStream().write("HTTP/1.1 $code X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray() + bytes)
            }
        }
    }

    private fun ask(
        provider: LlmProviderType = LlmProviderType.CUSTOM_OPENAI,
        image: String? = null,
        model: String = "m",
        imageRequired: Boolean = false
    ) = runBlocking {
        OpenAiCompatibleClient().generate(
            LlmConfig(provider, "http://127.0.0.1:${server.localPort}/v1", model, "k"), "sys", "usr",
            imageBase64Jpeg = image, imageRequired = imageRequired
        )
    }

    private fun answer(text: String?, finish: String = "stop") =
        """{"choices":[{"finish_reason":"$finish","message":{"role":"assistant","content":${text?.let { JSONObject.quote(it) } ?: "null"}}}]}"""

    private fun refusal(message: String) = JSONObject().put("error", JSONObject().put("message", message)).toString()

    @Test
    fun nullContentIsNotSpokenAsNull() {
        serve(200 to answer(null))
        assertTrue(ask() is LlmResult.Error)
    }

    @Test
    fun reasoningModelsAreAskedTheirWay() {
        serve(
            400 to refusal("Unsupported parameter: 'max_tokens' is not supported with this model. Use 'max_completion_tokens' instead."),
            400 to refusal("Unsupported value: 'temperature' does not support 0.85 with this model."),
            200 to answer("За вас!")
        )
        assertEquals("За вас!", (ask() as LlmResult.Success).text)
        assertTrue(requests[2].has("max_completion_tokens"))
        assertFalse(requests[2].has("max_tokens") || requests[2].has("temperature"))
    }

    @Test
    fun textOnlyModelStillAnswersWhenCameraIsOn() {
        serve(400 to refusal("this model does not support image input"), 200 to answer("Привет"))
        assertTrue(ask(image = "AAAA") is LlmResult.Success)
        assertEquals("usr", requests[1].getJSONArray("messages").getJSONObject(1).get("content"))
    }

    @Test
    fun answerLostToThinkingIsAskedAgainWithMoreRoom() {
        serve(200 to answer(null, "length"), 200 to answer("<think>хм</think>Готово"))
        assertEquals("Готово", (ask(LlmProviderType.GEMINI, model = "gemini-2.5-pro") as LlmResult.Success).text)
        assertEquals("none", requests[0].getString("reasoning_effort"))
        assertTrue(requests[1].getInt("max_tokens") > requests[0].getInt("max_tokens"))
    }

    @Test
    fun wrongKeyIsReportedAtOnce() {
        serve(401 to refusal("Incorrect API key"))
        assertEquals("Incorrect API key", (ask() as LlmResult.Error).message)
        assertEquals(1, requests.size)
    }

    @Test
    fun defaultModelsAreAskedToAnswerWithoutLongThinking() {
        serve(200 to answer("1"), 200 to answer("2"), 200 to answer("3"), 200 to answer("4"))
        val asked = listOf(LlmProviderType.OPENAI_CHATGPT, LlmProviderType.DEEPSEEK, LlmProviderType.GEMINI)
            .onEach { assertTrue(ask(it, model = it.defaultModel) is LlmResult.Success) }
        ask(LlmProviderType.OPENAI_CHATGPT, model = "gpt-4.1")
        val (openAi, deepSeek, gemini) = requests
        assertEquals(3, asked.size)

        assertEquals("none", openAi.getString("reasoning_effort"))
        assertEquals(220, openAi.getInt("max_completion_tokens"))

        assertEquals("disabled", deepSeek.getJSONObject("thinking").getString("type"))
        assertFalse(deepSeek.has("reasoning_effort"))
        assertEquals(220, deepSeek.getInt("max_tokens"))

        assertEquals("minimal", gemini.getString("reasoning_effort"))
        assertFalse("Gemini 3 no longer takes sampling parameters", gemini.has("temperature"))

        assertFalse(requests[3].has("reasoning_effort"))
        assertTrue(requests[3].has("max_tokens") && requests[3].has("temperature"))
    }

    @Test
    fun modelThatCannotStopThinkingIsAskedToThinkLittle() {
        serve(
            400 to refusal("Unsupported value: 'reasoning_effort' does not support 'none' with this model."),
            200 to answer("За вас!")
        )
        assertEquals("За вас!", (ask(LlmProviderType.OPENAI_CHATGPT, model = "gpt-6-astra") as LlmResult.Success).text)
        assertEquals("low", requests[1].getString("reasoning_effort"))
        assertFalse(requests[1].has("temperature"))
        assertTrue(requests[1].getInt("max_completion_tokens") > 1_000)
    }

    @Test
    fun blindModelDoesNotInventWhatIsOnThePicture() {
        serve(400 to refusal("this model does not support image input"), 200 to answer("Все веселятся!"))
        assertTrue(ask(image = "AAAA", imageRequired = true) is LlmResult.Error)
    }
}

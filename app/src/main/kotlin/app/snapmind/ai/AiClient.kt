package app.snapmind.ai

import app.snapmind.core.AiReading
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** [retry] is true when trying the same request later may work (busy service, no network). */
class AiException(message: String, val retry: Boolean) : IOException(message)

fun interface AiTransport {
    /** Sends recognised text and returns the model's reply. */
    fun ask(config: AiConfig, key: String, text: String): String
}

/** One chat-completions request. Only recognised text is sent, never an image or a file name. */
object HttpAiTransport : AiTransport {
    override fun ask(config: AiConfig, key: String, text: String): String {
        val body = JSONObject()
            .put("model", config.model)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", AiReading.instructions))
                .put(JSONObject().put("role", "user").put("content", AiReading.input(text))))
        val connection = URL(config.baseUrl + "chat/completions").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 45_000
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("User-Agent", "SnapMind (https://github.com/manishn1877/SnapMind)")
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = connection.responseCode
            if (code !in 200..299) throw AiException(
                when (code) {
                    401, 403 -> "The service refused the API key ($code)"
                    404 -> "Model or address not found (404)"
                    429 -> "The service's usage limit was reached (429)"
                    else -> "The service answered with error $code"
                },
                retry = code == 429 || code >= 500,
            )
            val reply = connection.inputStream.use { it.readNBytesCompat(200_000) }.toString(Charsets.UTF_8)
            return JSONObject(reply).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        } catch (e: JSONException) {
            throw AiException("The service sent a reply SnapMind cannot read", retry = false)
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}

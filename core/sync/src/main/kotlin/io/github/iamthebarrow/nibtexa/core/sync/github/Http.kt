package io.github.iamthebarrow.nibtexa.core.sync.github

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** A server's answer. Header names are lower case. */
class HttpAnswer(val code: Int, val body: String, val headers: Map<String, String> = emptyMap())

/** Sends one request and waits for the answer. Tests on a computer use another one: Java's own `HttpURLConnection` has no PATCH there. */
interface Http {
    /** @throws IOException if there was no answer. */
    fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpAnswer

    /** Stops a request that is running, from any thread. */
    fun cancel()
}

/** [Http] with the platform's own client, so there is nothing to add to the app. */
class UrlHttp(private val timeoutMs: Int = 30_000) : Http {
    @Volatile
    private var current: HttpURLConnection? = null

    override fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpAnswer {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        current = connection
        try {
            connection.requestMethod = method
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            // The token goes to GitHub only, never on to wherever an answer points.
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            headers.forEach(connection::setRequestProperty)
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            if (code < 0) throw IOException("No valid answer")
            val stream = if (code >= HttpURLConnection.HTTP_BAD_REQUEST) connection.errorStream else connection.inputStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val names = connection.headerFields.entries.mapNotNull { (k, v) -> k?.lowercase()?.let { it to v.joinToString(",") } }.toMap()
            return HttpAnswer(code, text, names)
        } finally {
            current = null
            connection.disconnect()
        }
    }

    override fun cancel() {
        current?.disconnect()
    }
}

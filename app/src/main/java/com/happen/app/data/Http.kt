package com.happen.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpReply(val status: Int, val body: String)

/**
 * Throws [IOException] when there is no usable connection. HTTP errors are returned, not thrown.
 * [followRedirects] must stay off for requests with an API key, which would be sent on to the new address.
 */
suspend fun http(url: String, headers: Map<String, String>, json: String? = null, readTimeoutMs: Int = 20_000, followRedirects: Boolean = false): HttpReply =
    withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = followRedirects
            connection.connectTimeout = 10_000
            connection.readTimeout = readTimeoutMs
            headers.forEach(connection::setRequestProperty)
            if (json != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(json.toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            HttpReply(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

package com.happen.app.data

import org.junit.Assert.*
import org.junit.Test

class ErrorLogTest {
    @Test fun leavesOutWhatExceptionsQuote() {
        val inner = IllegalArgumentException("Unexpected char 0x2026 in x-api-key value: sk-ant-secret")
        val text = ErrorLog.trace(IllegalStateException("""JSON input: {"nameDe":"Reis gekocht"}""", inner))
        listOf("sk-ant", "Reis", "JSON input").forEach { assertFalse(it in text) }
        listOf("IllegalStateException", "IllegalArgumentException", "ErrorLogTest").forEach { assertTrue(it in text) }
        assertEquals("a [key] b", ErrorLog.clean("a sk-ant-api03-xyz\nb"))
    }

    @Test fun keepsOnlyCodeWordsFromAnErrorReply() {
        val reply = HttpReply(401, """{"error":{"type":"invalid_request_error","code":"sk-proj-12ab","message":"Incorrect API key provided: sk-proj-12ab"}}""")
        val error = assertThrows(EstimateException::class.java) { Estimator.checked(reply) }
        assertEquals("status=401 json=true codes=[invalid_request_error]", error.detail)
    }
}

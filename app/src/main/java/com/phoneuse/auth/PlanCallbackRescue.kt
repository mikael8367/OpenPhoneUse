package com.phoneuse.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI

/** The UI can submit a pasted address while the sign-in is waiting for its loopback callback. */
typealias PlanManualCallbackSubmitter = suspend (String) -> Boolean

/** Delivers a browser callback pasted by the user directly to the in-process loopback listener. */
object PlanCallbackRescue {
    /**
     * Accepts the full callback URL or just its query string, checks that it targets this attempt's exact loopback
     * address, then forwards it with Proxy.NO_PROXY. The listener remains responsible for validating state, duplicate
     * parameters, provider errors, and the authorization code.
     */
    suspend fun deliver(pasted: String, redirectUri: String): Boolean = withContext(Dispatchers.IO) {
        val target = callbackUrl(pasted, redirectUri) ?: return@withContext false
        var connection: HttpURLConnection? = null
        try {
            connection = URI(target.toString()).toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.responseCode in 200..299
        } catch (_: IOException) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    internal fun callbackUrl(pasted: String, redirectUri: String): HttpUrl? {
        val expected = redirectUri.toHttpUrlOrNull() ?: return null
        if (expected.scheme != "http" || expected.host != LOOPBACK_HOST) return null
        val input = pasted.trim()
        if (input.isEmpty()) return null
        val candidate = if (input.startsWith("http://", ignoreCase = true) || input.startsWith("https://", ignoreCase = true)) {
            input.toHttpUrlOrNull() ?: return null
        } else {
            val query = input.removePrefix("?").takeIf { it.isNotBlank() } ?: return null
            expected.newBuilder().encodedQuery(query).build()
        }
        if (
            candidate.scheme != "http" || candidate.host != LOOPBACK_HOST || candidate.port != expected.port ||
            candidate.encodedPath != expected.encodedPath || candidate.username.isNotEmpty() || candidate.password.isNotEmpty() ||
            candidate.fragment != null
        ) return null
        val stateValues = candidate.queryParameterValues("state")
        val codeValues = candidate.queryParameterValues("code")
        val errorValues = candidate.queryParameterValues("error")
        if (stateValues.size != 1 || stateValues.singleOrNull().isNullOrBlank()) return null
        val hasCode = codeValues.size == 1 && !codeValues.singleOrNull().isNullOrBlank()
        val hasError = errorValues.size == 1 && !errorValues.singleOrNull().isNullOrBlank()
        if (!hasCode && !hasError) return null
        return candidate
    }

    private const val LOOPBACK_HOST = "127.0.0.1"
    private const val CONNECT_TIMEOUT_MS = 3_000
    private const val READ_TIMEOUT_MS = 3_000
}

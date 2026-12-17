package com.phoneuse.auth

import com.phoneuse.i18n.Lang
import com.phoneuse.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/** Non-sensitive checkpoints from the local OAuth callback listener. Never includes URL queries or OAuth values. */
enum class LoopbackServerEvent {
    LISTENING,
    BIND_FAILED,
    CONNECTION_RECEIVED,
    REQUEST_RECEIVED,
    REQUEST_LINE_UNAVAILABLE,
    INVALID_REQUEST,
    NON_GET_REQUEST,
    UNEXPECTED_PATH,
    STATE_MISMATCH,
    DUPLICATE_PARAMETERS,
    PROVIDER_ERROR,
    MISSING_CODE,
    CALLBACK_ACCEPTED,
    TIMED_OUT,
}

/**
 * One-shot HTTP server on 127.0.0.1 that waits for the OAuth redirect to [path] (default `/auth/callback`).
 * Unrelated requests without the one-time OAuth state are ignored. The state check permits browser path normalization.
 * [port] 0 picks a free port; read it from [localPort]
 * after [open]. [onEvent] receives sanitized checkpoints only; request URLs, state, codes and tokens are never sent.
 */
class LoopbackServer(
    private val port: Int,
    private val timeoutMs: Long = 300_000,
    private val path: String = "/auth/callback",
    private val onEvent: (LoopbackServerEvent) -> Unit = {},
) {
    @Volatile private var socket: ServerSocket? = null

    /** The bound port once [open] ran (the chosen one for port 0), else the requested port. */
    val localPort: Int
        get() = socket?.localPort ?: port

    /** Binds the port now so the browser can be opened afterwards. Called by [awaitCode] if needed. */
    fun open() {
        if (socket != null) return
        socket = try {
            ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).also {
                report(LoopbackServerEvent.LISTENING)
            }
        } catch (e: IOException) {
            report(LoopbackServerEvent.BIND_FAILED)
            throw AuthException(tr("Couldn't open the sign-in server", "로그인 서버를 열 수 없어요"))
        }
    }

    private fun report(event: LoopbackServerEvent) {
        // Diagnostics must never interfere with the authentication flow.
        runCatching { onEvent(event) }
    }

    fun close() {
        socket?.close()
        socket = null
    }

    /** Returns the authorization code. The socket is always closed afterwards (also on cancel). */
    suspend fun awaitCode(expectedState: String): String = awaitCallback(expectedState).getValue("code")

    /**
     * Returns the valid callback's query parameters (`code` always present; e.g. an issued `client_id`). The socket
     * is always closed afterwards (also on cancel).
     */
    suspend fun awaitCallback(expectedState: String): Map<String, String> {
        open()
        val server = socket!!
        try {
            return withContext(Dispatchers.IO) { acceptLoop(server, expectedState) }
        } finally {
            close()
        }
    }

    private data class CallbackDiagnostics(
        var connections: Int = 0,
        var requestLines: Int = 0,
        var rejectedRequests: Int = 0,
    )

    private suspend fun acceptLoop(server: ServerSocket, expectedState: String): Map<String, String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        val diagnostics = CallbackDiagnostics()
        while (true) {
            currentCoroutineContext().ensureActive()
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) {
                report(LoopbackServerEvent.TIMED_OUT)
                val detail = when {
                    diagnostics.connections == 0 ->
                        tr(
                            "The browser never reached the local callback server. A VPN, proxy or network filter may be blocking access to this phone's loopback address.",
                            "브라우저가 로컬 로그인 반환 서버에 도달하지 못했어요. VPN, 프록시 또는 네트워크 필터가 기기의 로컬 주소 접근을 차단하고 있을 수 있어요.",
                        )
                    diagnostics.requestLines == 0 ->
                        tr(
                            "A connection reached the local server, but no complete HTTP request was received.",
                            "로컬 서버에 연결되었지만 완전한 HTTP 요청을 받지 못했어요.",
                        )
                    diagnostics.rejectedRequests > 0 ->
                        tr(
                            "The local server received a request, but it did not match the expected OAuth callback. The request was not accepted.",
                            "로컬 서버가 요청을 받았지만 예상한 OAuth 콜백과 일치하지 않아 수락하지 않았어요.",
                        )
                    else ->
                        tr(
                            "The local server received browser traffic but no valid OAuth callback.",
                            "로컬 서버가 브라우저 트래픽을 받았지만 유효한 OAuth 콜백은 받지 못했어요.",
                        )
                }
                throw AuthException(
                    tr(
                        "Sign-in timed out waiting for the browser. $detail Start again on this phone and return to the app after approval.",
                        "브라우저 응답을 기다리다 로그인 시간이 초과되었어요. $detail 이 기기에서 다시 로그인하고 승인 후 앱으로 돌아와 주세요.",
                    ),
                )
            }
            // Short accept slices so cancellation is noticed promptly.
            server.soTimeout = remaining.coerceAtMost(POLL_MS).toInt().coerceAtLeast(1)
            val client = try {
                server.accept()
            } catch (e: SocketTimeoutException) {
                continue
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive() // A failure here would outrank the cancel and hide the real error.
                throw AuthException(tr("The sign-in server ran into a problem", "로그인 서버에 문제가 생겼어요"))
            }
            diagnostics.connections++
            report(LoopbackServerEvent.CONNECTION_RECEIVED)
            client.use { handle(it, expectedState, diagnostics)?.let { params -> return params } }
        }
    }

    /** Returns the parameters of a valid callback, null for unrelated requests; throws on a bad callback. */
    private fun handle(client: Socket, expectedState: String, diagnostics: CallbackDiagnostics): Map<String, String>? {
        client.soTimeout = READ_TIMEOUT_MS
        val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val requestLine = try { input.readLine() } catch (e: IOException) { null }
        if (requestLine == null) {
            report(LoopbackServerEvent.REQUEST_LINE_UNAVAILABLE)
            return null
        }
        diagnostics.requestLines++
        report(LoopbackServerEvent.REQUEST_RECEIVED)
        // Drain headers so the browser sees a clean response.
        try {
            while (true) { val l = input.readLine(); if (l.isNullOrEmpty()) break }
        } catch (e: IOException) { /* ignore */ }

        val requestParts = requestLine.split(' ')
        if (requestParts.size != 3 || requestParts[2] !in setOf("HTTP/1.0", "HTTP/1.1")) {
            diagnostics.rejectedRequests++
            report(LoopbackServerEvent.INVALID_REQUEST)
            respond(client, 400, "Bad request")
            return null
        }
        if (requestParts[0] != "GET") {
            diagnostics.rejectedRequests++
            report(LoopbackServerEvent.NON_GET_REQUEST)
            respond(client, 405, "Only GET is allowed")
            return null
        }
        val target = requestParts[1]
        val url = "http://127.0.0.1$target".toHttpUrlOrNull()
        if (url == null) {
            diagnostics.rejectedRequests++
            report(LoopbackServerEvent.INVALID_REQUEST)
            respond(client, 400, "Bad request")
            return null
        }
        // The OAuth state is the authoritative correlation check. Some embedded/system browsers normalize
        // or rewrite the loopback path while returning to the app, so do not reject a callback solely because
        // its path differs. Unrelated local traffic still cannot complete sign-in without this one-time state.
        if (url.queryParameter("state") != expectedState) {
            diagnostics.rejectedRequests++
            report(LoopbackServerEvent.STATE_MISMATCH)
            respond(client, 404, "Not found")
            return null
        }
        // Reject OAuth parameter pollution instead of silently choosing the first duplicate value.
        if (listOf("state", "code", "error", "client_id", "scope").any { url.queryParameterValues(it).size > 1 }) {
            diagnostics.rejectedRequests++
            report(LoopbackServerEvent.DUPLICATE_PARAMETERS)
            respond(client, 400, page(tr("The sign-in callback contains duplicate parameters. Start again in the app.", "로그인 콜백에 중복된 매개변수가 있어요. 앱에서 다시 시작해 주세요.")))
            throw AuthException(tr("The sign-in callback contains duplicate parameters", "로그인 콜백에 중복된 매개변수가 있어요"))
        }
        val error = url.queryParameter("error")
        if (error != null) {
            report(LoopbackServerEvent.PROVIDER_ERROR)
            respond(client, 400, page(tr("Sign-in failed. Please try again in the app", "로그인에 실패했어요. 앱에서 다시 시도해 주세요")))
            if (error == "3p_login_workspace_scope_denied") {
                throw AuthException(tr(
                    "The sign-in provider denied workspace access. Check which account and workspace you selected. The app cannot grant access.",
                    "로그인 제공자가 워크스페이스 접근을 거부했어요. 선택한 계정과 워크스페이스를 확인해 주세요. 앱에서 권한을 부여할 수 없어요.",
                ), code = error)
            }
            val reason = error.lowercase().filter { it in 'a'..'z' || it == '_' }.take(40)
            throw AuthException(tr("Sign-in was cancelled or failed ($reason)", "로그인이 취소되었거나 실패했어요 ($reason)"), code = reason)
        }
        val code = url.queryParameter("code")
        if (code.isNullOrEmpty()) {
            report(LoopbackServerEvent.MISSING_CODE)
            respond(client, 400, page(tr("No sign-in code received. Please try again in the app", "로그인 코드가 없어요. 앱에서 다시 시도해 주세요")))
            throw AuthException(tr("Didn't receive a sign-in code", "로그인 코드를 받지 못했어요"))
        }
        respond(client, 200, page(tr("Code received. Return to OpenPhoneUse to finish signing in and check the result.", "로그인 코드를 받았어요. OpenPhoneUse로 돌아가 로그인을 마치고 결과를 확인해 주세요.")))
        report(LoopbackServerEvent.CALLBACK_ACCEPTED)
        return url.queryParameterNames.associateWith { url.queryParameter(it).orEmpty() }
    }

    private fun page(message: String) =
        "<!doctype html><html lang=\"${Lang.tag}\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>OpenPhoneUse</title></head>" +
            "<body style=\"font-family:sans-serif;text-align:center;padding:48px 16px\"><h2>$message</h2></body></html>"

    private fun respond(client: Socket, status: Int, html: String) {
        val body = html.toByteArray(Charsets.UTF_8)
        val reason = when (status) { 200 -> "OK"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; else -> "Bad Request" }
        val head = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        try {
            client.getOutputStream().apply {
                write(head.toByteArray(Charsets.ISO_8859_1))
                write(body)
                flush()
            }
        } catch (e: IOException) { /* browser went away; nothing to do */ }
    }

    private companion object {
        const val POLL_MS = 250L
        const val READ_TIMEOUT_MS = 5_000
    }
}

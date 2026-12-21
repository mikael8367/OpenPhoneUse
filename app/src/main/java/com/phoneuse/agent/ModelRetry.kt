package com.phoneuse.agent

import com.phoneuse.i18n.tr
import com.phoneuse.model.ModelException
import com.phoneuse.model.ModelFailure
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * When and how long to retry a failed model call; shared by the main loop and the delegate helper.
 *
 * - A network error (no status) is retried [NETWORK_RETRIES] times, but only once when the stream had already sent
 *   output (a long turn that broke midway would run, and bill, all over again).
 * - A 429 or 5xx is retried [RATE_RETRIES] times with exponential backoff and jitter, waiting at least what the server
 *   asked for (Retry-After or a rate-limit reset header), never more than [MAX_WAIT_MS] at a time.
 * - A usage cap (the subscription is exhausted for hours), any other 4xx, a context overflow and a response the
 *   model ended early are never retried: the same request cannot succeed now.
 */
internal object ModelRetry {
    const val NETWORK_RETRIES = 2
    const val RATE_RETRIES = 4
    const val BASE_MS = 1000L
    const val MAX_WAIT_MS = 30_000L

    fun usageLimit(e: ModelException): Boolean {
        if (e.code in USAGE_CODES) return true
        val m = e.message.orEmpty()
        return e.status == 429 && (USAGE_CODES.any { m.contains(it) } || m.contains("usage limit", ignoreCase = true))
    }

    fun contextOverflow(e: ModelException): Boolean =
        e.code == "context_length_exceeded" || e.message.orEmpty().contains("context_length_exceeded") ||
            e.message.orEmpty().contains("maximum context length", ignoreCase = true) ||
            e.message.orEmpty().contains("exceeds the context window", ignoreCase = true)

    /** Rate-limit errors can arrive as SSE events without an HTTP status (status == null). */
    fun rateLimit(e: ModelException): Boolean {
        if (e.status == 429 || e.code in RATE_CODES) return true
        val message = e.message.orEmpty()
        return message.contains("rate limit reached", ignoreCase = true) ||
            message.contains("rate limit exceeded", ignoreCase = true) ||
            message.contains("tokens per min", ignoreCase = true) ||
            message.contains("tokens per minute", ignoreCase = true) ||
            Regex("\\bTPM\\b", RegexOption.IGNORE_CASE).containsMatchIn(message)
    }

    /** Uses the response header first, then the human-readable reset duration in the provider error body. */
    fun retryWaitMs(e: ModelException): Long? = e.retryAfterMs ?: parseRetryWait(e.message.orEmpty())

    private fun parseRetryWait(message: String): Long? {
        val match = Regex(
            """(?i)try\\s+again\\s+in\\s+((?:\\d+(?:\\.\\d+)?h)?(?:\\d+(?:\\.\\d+)?m)?(?:\\d+(?:\\.\\d+)?s)?)"""
        ).find(message) ?: return null
        val duration = match.groupValues[1]
        val parts = Regex("""(\\d+(?:\\.\\d+)?)([hms])""", RegexOption.IGNORE_CASE)
            .findAll(duration).associate { it.groupValues[2].lowercase() to it.groupValues[1].toDouble() }
        if (parts.isEmpty()) return null
        val millis = ((parts["h"] ?: 0.0) * 3_600_000.0 +
            (parts["m"] ?: 0.0) * 60_000.0 + (parts["s"] ?: 0.0) * 1_000.0)
        return millis.toLong().coerceAtLeast(0L)
    }

    private fun formatWait(ms: Long): String {
        val totalSeconds = (ms + 999L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return buildList {
            if (hours > 0) add("${hours}h")
            if (minutes > 0) add("${minutes}m")
            if (seconds > 0 || isEmpty()) add("${seconds}s")
        }.joinToString(" ")
    }

    /** Whether attempt number [attempt] (0 = the first retry) may go after [e]. */
    fun shouldRetry(e: ModelException, attempt: Int): Boolean {
        if (!e.retryable || usageLimit(e) || contextOverflow(e)) return false
        // Never hammer the endpoint when it explicitly says the token window will not reset for a long time.
        if (rateLimit(e) && (retryWaitMs(e) ?: 0L) > MAX_WAIT_MS) return false
        val status = e.status
        return when {
            rateLimit(e) -> attempt < RATE_RETRIES
            status == null -> attempt < (if (e.afterOutput) 1 else NETWORK_RETRIES)
            status >= 500 -> attempt < RATE_RETRIES
            else -> false
        }
    }

    /** The wait before retry [attempt]: 1 s, 2 s, 4 s, ... plus up to 50% jitter, at least Retry-After, capped. */
    fun delayMs(e: ModelException, attempt: Int, random: Random = Random.Default): Long {
        val backoff = BASE_MS shl attempt.coerceAtMost(5)
        val jittered = backoff + (backoff * 0.5 * random.nextDouble()).toLong()
        return maxOf(jittered, retryWaitMs(e) ?: 0L).coerceAtMost(MAX_WAIT_MS)
    }

    /** Calls [block], retrying as above; [onRetry] runs before each wait. Throws the last [ModelException]. */
    suspend fun <T> call(onRetry: () -> Unit = {}, random: Random = Random.Default, block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: ModelException) {
                if (!shouldRetry(e, attempt)) throw e
                onRetry()
                delay(delayMs(e, attempt, random))
                attempt++
            }
        }
    }

    /** What the user is told when a model call finally failed with [e]. */
    fun message(e: ModelException): String = when {
        // Already said in full by the plan route (planFailure), and it must not promise a reset or a quick retry.
        e.code == ModelException.PLAN_USAGE_LIMIT -> e.message.orEmpty()
        usageLimit(e) -> tr(
            "You've reached your model usage limit. Try again after it resets, or switch the model or sign-in in Settings.",
            "모델 사용 한도에 도달했어요. 한도가 초기화된 뒤 다시 시도하거나 설정에서 모델이나 로그인 방식을 바꿔 주세요.",
        )
        rateLimit(e) -> {
            val wait = retryWaitMs(e)
            if (wait != null && wait > 0L) {
                val duration = formatWait(wait)
                tr(
                    "The model's token rate limit was reached. Try again in $duration, or switch models. The conversation context is now kept smaller to reduce token use.",
                    "모델 토큰 속도 제한에 도달했어요. $duration 후 다시 시도하거나 모델을 바꿔 주세요. 토큰 사용을 줄이도록 대화 문맥도 더 작게 유지합니다.",
                )
            } else tr("The model is busy (rate limited). Please try again in a moment.", "모델 요청이 너무 많아요(속도 제한). 잠시 후 다시 시도해 주세요.")
        }
        contextOverflow(e) -> tr("This conversation got too long for the model. Please start a new chat.", "대화가 너무 길어져 모델이 처리할 수 없어요. 새 대화에서 다시 시도해 주세요.")
        e.failure == ModelFailure.NETWORK -> tr("Couldn't reach the model. Check your internet connection and try again.", "모델에 연결하지 못했어요. 인터넷 연결을 확인하고 다시 시도해 주세요.")
        e.failure == ModelFailure.STREAM_ENDED -> tr("The model's answer was cut off. Please try again.", "모델 응답이 중간에 끊겼어요. 다시 시도해 주세요.")
        e.failure == ModelFailure.STOPPED_EARLY -> {
            val why = e.code?.removePrefix("incomplete:")?.let { " ($it)" }.orEmpty()
            tr("The model stopped before finishing its answer$why. Please try again.", "모델이 답을 끝내기 전에 멈췄어요$why. 다시 시도해 주세요.")
        }
        e.failure == ModelFailure.BAD_RESPONSE -> tr("The model's answer couldn't be read. Please try again.", "모델 응답을 읽지 못했어요. 다시 시도해 주세요.")
        else -> tr("Model call failed: ${e.message}", "모델 호출 실패: ${e.message}")
    }

    private val USAGE_CODES = setOf("usage_limit_reached", "usage_not_included", "insufficient_quota")
    private val RATE_CODES = setOf("rate_limit_exceeded", "rate_limit_reached", "tokens_per_minute", "tpm_limit")
}

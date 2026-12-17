package com.phoneuse.memory

import com.phoneuse.i18n.tr

/** A memory refused because it holds a secret; the message says why (the model relays it to the user). */
class SecretInMemoryException(message: String) : IllegalArgumentException(message)

/**
 * Secrets never go into memory: memories are stored as plain text in the chat database and are sent to the model
 * with every request they match, and the model must never type a credential. Refused: passwords, PINs, passcodes,
 * one-time codes and API credentials given with their value, Luhn-valid card numbers, and resident registration numbers.
 * A fact that only mentions such a thing ("uses a password manager") is fine.
 */
object MemorySecrets {
    private val secretWord = Regex(
        """(?iu)비밀\s*번호|비밀번호|비번|암호|패스워드|핀\s*번호|인증\s*번호|보안\s*코드|일회용|비밀\s*키|액세스\s*토큰|API\s*키|(?<![\p{L}\p{N}_])(?:passwords?|passwd|pwd|passcodes?|pin(?:\s+number)?|otp|cvc|cvv|verification code|security code|one[- ]time code|senha|senhas|palavras?[- ]passe|contraseñas?|contrasena|clave|api[- ]?(?:key|token)|access token|refresh token|bearer token|secret key|client secret|private key|recovery code|backup code|token(?:\s+(?:de\s+)?(?:acesso|api))|chave(?:\s+(?:de\s+)?(?:api|acesso|secreta))|c[oó]digo(?:\s+de)?\s+(?:acesso|acceso|seguran[cç]a|seguridad|verifica[cç][aã]o|autentica[cç][aã]o)|c[oó]digo\s+(?:tempor[aá]rio|[uú]nico))(?=[^\p{L}\p{N}_]|$)""",
    )

    /** A credential label must be followed by a value, not merely mentioned in a fact. */
    private val directValueWithDigits = Regex(
        """(?iu)^\s*(?:(?:[:=]\s*)?(?:는|은|이|가)\s*)?\S*\d\S*""",
    )
    private val assignedValue = Regex(
        """(?iu)^\s*(?:(?:do|da|de|dos|das)\s+[\p{L}\p{N}_-]+\s*){0,3}(?:[:=]\s*|(?:is|are|equals?|é|eh|e)\s+|(?:는|은|이|가)\s*)[\"']?\S+""",
    )

    private val cardLike = Regex("""(?<!\d)(?:\d[\s-]?){12,18}\d(?!\d)""")
    private val rrn = Regex("""(?<!\d)(\d{2})(\d{2})(\d{2})\s*-?\s*([1-8])\d{6}(?!\d)""")
    private val knownApiToken = Regex(
        """(?i)(?<![\p{L}\p{N}_])(?:sk-(?:proj-)?[A-Za-z0-9_-]{20,}|github_pat_[A-Za-z0-9_]{20,}|gh[pousr]_[A-Za-z0-9]{20,}|xox[baprs]-[A-Za-z0-9-]{20,})(?![\p{L}\p{N}_])""",
    )

    /** Why [text] may not be remembered, or null when it may. */
    fun refusal(text: String): String? = when {
        rrn.findAll(text.replace(Regex("[\\s-]"), "")).any { m -> plausibleBirth(m.groupValues[2], m.groupValues[3]) } ->
            tr(
                "Not remembered: it contains a resident registration number. Memories are plain text sent to the model, so ID numbers are never kept",
                "기억하지 않았어요: 주민등록번호가 들어 있어요. 기억은 암호화되지 않고 모델에게 보내지므로 주민등록번호는 저장하지 않아요",
            )
        cardLike.findAll(text).any { luhn(it.value.filter(Char::isDigit)) } ->
            tr(
                "Not remembered: it contains a card number. Memories are plain text sent to the model, so card numbers are never kept",
                "기억하지 않았어요: 카드 번호가 들어 있어요. 기억은 암호화되지 않고 모델에게 보내지므로 카드 번호는 저장하지 않아요",
            )
        knownApiToken.containsMatchIn(text) || containsSecretWithValue(text) ->
            tr(
                "Not remembered: it looks like a password, PIN, verification code or API credential. Memories are plain text sent to the model, and the app never types passwords, so secrets are never kept",
                "기억하지 않았어요: 비밀번호·PIN·인증번호·API 키로 보여요. 기억은 암호화되지 않고 모델에게 보내지며, 앱은 비밀번호를 직접 입력하지 않으므로 비밀 정보는 저장하지 않아요",
            )
        else -> null
    }

    /** Checks every persisted free-text field; a secret may be in origin/date/due, not only the main fact. */
    fun check(text: String, vararg additionalText: String?) {
        (sequenceOf(text) + additionalText.asSequence().filterNotNull()).forEach { candidate ->
            refusal(candidate)?.let { throw SecretInMemoryException(it) }
        }
    }

    private fun containsSecretWithValue(text: String): Boolean = secretWord.findAll(text).any { word ->
        val start = word.range.last + 1
        val end = minOf(text.length, start + 64)
        val following = text.substring(start, end)
        directValueWithDigits.containsMatchIn(following) || assignedValue.containsMatchIn(following)
    }

    private fun plausibleBirth(month: String, day: String): Boolean =
        month.toInt() in 1..12 && day.toInt() in 1..31

    private fun luhn(digits: String): Boolean {
        if (digits.length !in 13..19) return false
        var sum = 0
        for ((i, ch) in digits.reversed().withIndex()) {
            var d = ch - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return sum % 10 == 0
    }
}

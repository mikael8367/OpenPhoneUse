package com.phoneuse.connectors

import com.phoneuse.mcp.callCancellable
import com.phoneuse.mcp.readCapped
import kotlinx.serialization.json.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64

data class GithubProfile(val login: String, val name: String?)
data class GithubRepository(val fullName: String, val defaultBranch: String, val isPrivate: Boolean, val htmlUrl: String, val description: String?)
data class GithubTreeEntry(val path: String, val type: String, val size: Long?)
data class GithubFile(val path: String, val sha: String, val content: String, val htmlUrl: String?)
data class GithubCommit(val sha: String, val htmlUrl: String?)
class GithubApiException(message: String, val status: Int? = null) : Exception(message)

/** GitHub REST client. The token is supplied per request and is never logged or included in toString(). */
class GithubApi(
    private val http: OkHttpClient,
    private val token: suspend () -> String?,
    private val baseUrl: HttpUrl = "https://api.github.com".toHttpUrl(),
) {
    suspend fun profile(): GithubProfile {
        val o = getObject(url("user"))
        return GithubProfile(o.required("login"), o.string("name"))
    }

    suspend fun repositories(): List<GithubRepository> {
        val result = ArrayList<GithubRepository>()
        for (page in 1..5) {
            val values = getArray(url("user", "repos", query = mapOf(
                "per_page" to "100", "page" to page.toString(), "sort" to "updated",
                "direction" to "desc", "affiliation" to "owner,collaborator,organization_member",
            )))
            values.forEach { el ->
                val o = el as? JsonObject ?: return@forEach
                result += GithubRepository(
                    o.required("full_name"), o.string("default_branch") ?: "main", o.bool("private"),
                    o.string("html_url").orEmpty(), o.string("description"),
                )
            }
            if (values.size < 100) break
        }
        return result
    }

    suspend fun tree(repository: String, branch: String, prefix: String? = null): Pair<List<GithubTreeEntry>, Boolean> {
        val (owner, repo) = splitRepo(repository)
        validateBranch(branch)
        // Resolve a branch/ref to the Git tree SHA; the Git Trees endpoint does not accept a branch name.
        val commit = getObject(refUrl(listOf("repos", owner, repo, "commits"), branch))
        val commitData = commit["commit"] as? JsonObject ?: throw GithubApiException("O GitHub não retornou os dados do commit.")
        val treeData = commitData["tree"] as? JsonObject ?: throw GithubApiException("O GitHub não retornou o SHA da árvore.")
        val treeSha = treeData.required("sha")
        val o = getObject(url("repos", owner, repo, "git", "trees", treeSha, query = mapOf("recursive" to "1")))
        val entries = (o["tree"] as? JsonArray).orEmpty().mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val path = item.string("path") ?: return@mapNotNull null
            val type = item.string("type") ?: return@mapNotNull null
            if (prefix.isNullOrBlank() || path == prefix.trim('/') || path.startsWith(prefix.trim('/') + "/"))
                GithubTreeEntry(path, type, item.long("size")) else null
        }
        return entries to o.bool("truncated")
    }

    suspend fun readFile(repository: String, path: String, branch: String?): GithubFile {
        val (owner, repo) = splitRepo(repository)
        val safePath = validatePath(path)
        val query = branch?.let { validateBranch(it); mapOf("ref" to it) } ?: emptyMap()
        val o = getObject(url("repos", owner, repo, "contents", safePath, query = query))
        if (o.string("type") != "file") throw GithubApiException("O caminho informado não é um arquivo.")
        if (o.string("encoding") != "base64") throw GithubApiException("O GitHub não retornou o conteúdo em base64; talvez o arquivo seja grande demais.")
        val bytes = try { Base64.getDecoder().decode(o.required("content").filterNot(Char::isWhitespace)) }
        catch (_: IllegalArgumentException) { throw GithubApiException("Conteúdo base64 inválido retornado pelo GitHub.") }
        if (bytes.size > MAX_FILE_BYTES) throw GithubApiException("Arquivo grande demais para leitura no app.")
        return GithubFile(safePath, o.required("sha"), bytes.toString(Charsets.UTF_8), o.string("html_url"))
    }

    suspend fun writeFile(repository: String, path: String, content: String, message: String, branch: String?, sha: String?): GithubCommit {
        val (owner, repo) = splitRepo(repository)
        val safePath = validatePath(path)
        require(message.isNotBlank()) { "A mensagem do commit é obrigatória." }
        branch?.let(::validateBranch)
        val bytes = content.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_FILE_BYTES) { "O arquivo excede o limite de tamanho permitido." }
        val json = buildJsonObject {
            put("message", message.trim())
            put("content", Base64.getEncoder().encodeToString(bytes))
            if (!branch.isNullOrBlank()) put("branch", branch)
            if (!sha.isNullOrBlank()) put("sha", sha)
        }
        val obj = executeObject(Request.Builder().url(url("repos", owner, repo, "contents", safePath))
            .put(json.toString().toRequestBody(JSON)).build())
        val commit = obj["commit"] as? JsonObject ?: throw GithubApiException("O GitHub não retornou os dados do commit.")
        return GithubCommit(commit.required("sha"), commit.string("html_url"))
    }

    private suspend fun getObject(url: HttpUrl) = executeObject(Request.Builder().url(url).get().build())
    private suspend fun getArray(url: HttpUrl): JsonArray {
        val raw = execute(Request.Builder().url(url).get().build())
        return try { Json.parseToJsonElement(raw) as? JsonArray ?: throw GithubApiException("Resposta inesperada do GitHub.") }
        catch (e: GithubApiException) { throw e }
        catch (_: Exception) { throw GithubApiException("Não foi possível interpretar a resposta do GitHub.") }
    }
    private suspend fun executeObject(request: Request): JsonObject {
        val raw = execute(request)
        return try { Json.parseToJsonElement(raw).jsonObject }
        catch (e: Exception) { if (e is GithubApiException) throw e else throw GithubApiException("Não foi possível interpretar a resposta do GitHub.") }
    }
    private suspend fun execute(request: Request): String {
        val bearer = token()?.takeIf(String::isNotBlank)
            ?: throw GithubApiException("Conecte o GitHub em Configurações → Conectores.")
        val authed = request.newBuilder()
            .header("Authorization", "Bearer $bearer")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", API_VERSION)
            .header("User-Agent", "OpenPhoneUse").build()
        val (status, body) = try {
            http.callCancellable(authed) { response, _ -> response.code to response.readCapped(MAX_RESPONSE_BYTES) }
        } catch (e: GithubApiException) { throw e }
        catch (e: Exception) { throw GithubApiException("Falha de rede no GitHub: ${e.message ?: e.javaClass.simpleName}") }
        if (status !in 200..299) {
            val detail = runCatching { Json.parseToJsonElement(body).jsonObject.string("message") }.getOrNull()
            val message = when (status) {
                401 -> "Token inválido ou expirado. Reconecte o GitHub."
                403 -> "GitHub negou a operação. Verifique permissões do token e limite de API."
                404 -> "Repositório, branch ou arquivo não encontrado (ou sem permissão)."
                409 -> "O repositório mudou durante a operação. Leia o arquivo novamente."
                422 -> "GitHub recusou a alteração. O arquivo pode existir ou o SHA estar desatualizado."
                429 -> "Limite de requisições atingido. Tente mais tarde."
                else -> "GitHub HTTP $status" + detail?.let { ": ${it.take(160)}" }.orEmpty()
            }
            throw GithubApiException(message, status)
        }
        return body
    }
    private fun builder() = HttpUrl.Builder().scheme(baseUrl.scheme).host(baseUrl.host).port(baseUrl.port)

    private fun url(vararg parts: String, query: Map<String, String> = emptyMap()): HttpUrl {
        val b = builder()
        parts.forEach { part -> part.split('/').filter(String::isNotEmpty).forEach(b::addPathSegment) }
        query.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return b.build()
    }

    /** Keep a Git ref with slashes encoded as one path parameter. */
    private fun refUrl(prefix: List<String>, ref: String): HttpUrl {
        val b = builder()
        prefix.forEach(b::addPathSegment)
        b.addPathSegment(ref)
        return b.build()
    }
    private fun splitRepo(value: String): Pair<String, String> {
        val p = value.trim().split('/')
        require(p.size == 2 && p.all { it.matches(Regex("[A-Za-z0-9_.-]{1,100}")) }) {
            "Informe o repositório no formato dono/nome."
        }
        return p[0] to p[1]
    }
    private fun validatePath(value: String): String {
        val p = value.trim()
        require(p.isNotEmpty() && !p.startsWith('/') && !p.contains('\\') &&
            p.split('/').all { it.isNotBlank() && it != "." && it != ".." && it.none(Char::isISOControl) }) {
            "Caminho de arquivo inválido."
        }
        return p
    }
    private fun validateBranch(value: String) {
        require(value.isNotBlank() && value.length <= 250 && !value.startsWith('-') &&
            !value.contains("..") && !value.contains("@{") && value.none(Char::isISOControl)) { "Nome de branch inválido." }
    }
    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.required(key: String): String = string(key)?.takeIf(String::isNotBlank)
        ?: throw GithubApiException("Resposta do GitHub sem o campo $key.")
    private fun JsonObject.bool(key: String) = string(key) == "true"
    private fun JsonObject.long(key: String) = string(key)?.toLongOrNull()

    companion object {
        const val API_VERSION = "2022-11-28"
        const val MAX_FILE_BYTES = 900_000
        private const val MAX_RESPONSE_BYTES = 2L * 1024 * 1024
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

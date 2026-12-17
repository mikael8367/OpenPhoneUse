package com.phoneuse.connectors

import com.phoneuse.i18n.tr
import com.phoneuse.agent.ActionFact
import com.phoneuse.agent.ConfirmPolicyGate
import com.phoneuse.agent.ToolResult
import com.phoneuse.agent.UserGate
import com.phoneuse.model.ToolSpec
import com.phoneuse.risk.RiskCategory
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** GitHub tools offered to whichever model is selected for the current OpenPhoneUse run. */
class GithubTools(private val api: GithubApi) {
    val specs: List<ToolSpec> = listOf(
        spec("github_account", "Show the connected GitHub account login and display name."),
        spec("github_list_repositories", "List repositories available to the connected token (up to 500)."),
        spec("github_list_files", "List repository files and folders. Returns paths, sizes and whether GitHub truncated the tree.",
            "repository" to "Repository in owner/name format.", "branch" to "Branch name; omit for the default branch.",
            "path" to "Optional folder path prefix."),
        spec("github_read_file", "Read a UTF-8 text file. The returned blob SHA is required when updating an existing file.",
            "repository" to "Repository in owner/name format.", "path" to "File path inside the repository.",
            "branch" to "Optional branch; omit for the default branch."),
        spec("github_write_file", "Create a new file or update an existing file and commit it. Existing files require the current sha from github_read_file. The app asks for confirmation before every write. No delete tool exists.",
            "repository" to "Repository in owner/name format.", "path" to "File path inside the repository.",
            "content" to "Complete UTF-8 file content.", "message" to "Commit message.",
            "branch" to "Optional existing branch; omit for the default branch.",
            "sha" to "Required to update an existing file; use the latest SHA from github_read_file. Omit only for a new file."),
    )
    val names = specs.mapTo(HashSet()) { it.name }

    suspend fun call(name: String, args: JsonObject, gate: UserGate): ToolResult = try {
        when (name) {
            "github_account" -> api.profile().let { ok("GitHub account: @${it.login}" + it.name?.let { n -> " ($n)" }.orEmpty()) }
            "github_list_repositories" -> {
                val repos = api.repositories()
                ok(if (repos.isEmpty()) "No repositories are available to this token." else repos.joinToString("\n") {
                    "${it.fullName} · default branch: ${it.defaultBranch} · ${if (it.isPrivate) "private" else "public"}" +
                        it.description?.takeIf(String::isNotBlank)?.let { d -> " · ${d.take(160)}" }.orEmpty()
                })
            }
            "github_list_files" -> {
                val repo = args.need("repository")
                val branch = args.str("branch") ?: api.repositories().firstOrNull { it.fullName.equals(repo, true) }?.defaultBranch
                    ?: throw IllegalArgumentException("Repositório não encontrado para descobrir a branch padrão.")
                val (entries, truncated) = api.tree(repo, branch, args.str("path"))
                val shown = entries.take(MAX_TREE_ENTRIES)
                val lines = shown.joinToString("\n") {
                    "${if (it.type == "tree") "DIR " else "FILE"} ${it.path}" + it.size?.let { s -> " ($s bytes)" }.orEmpty()
                }
                ok("Repository: $repo\nBranch: $branch\n${lines.ifBlank { "No entries found." }}\nReturned ${shown.size} of ${entries.size} matching entries." +
                    if (truncated || entries.size > shown.size) " Tree truncated; narrow the path." else "")
            }
            "github_read_file" -> {
                val f = api.readFile(args.need("repository"), args.need("path"), args.str("branch"))
                ok("File: ${f.path}\nBlob SHA: ${f.sha}\nURL: ${f.htmlUrl.orEmpty()}\n\n" + cap(f.content))
            }
            "github_write_file" -> {
                val repo = args.need("repository")
                val path = args.need("path")
                val content = args.need("content")
                val message = args.need("message")
                val branch = args.str("branch")
                val sha = args.str("sha")
                val operation = if (sha.isNullOrBlank()) "CREATE" else "UPDATE"
                val preview = if (content.length <= CONFIRM_CHARS) content else
                    content.take(CONFIRM_CHARS) + tr("… (${content.length - CONFIRM_CHARS} more characters)", "… (${content.length - CONFIRM_CHARS}자 더 있음)")
                val summary = "GitHub $operation\n$repo\nBranch: ${branch ?: "(default)"}\nPath: $path\nCommit: $message\nContent:\n$preview"
                val confirmed = if (gate is ConfirmPolicyGate) gate.confirmRequired(RiskCategory.CHANGE, summary)
                    else gate.confirm(RiskCategory.CHANGE, summary)
                if (!confirmed) {
                    ToolResult("CANCELLED by user; no GitHub change was made.", null, null, null, fact = ActionFact.Declined)
                } else {
                    val commit = api.writeFile(repo, path, content, message, branch, sha)
                    ok("Committed ${operation.lowercase()} file $repo/$path\nCommit: ${commit.sha}\nURL: ${commit.htmlUrl.orEmpty()}")
                }
            }
            else -> fail("unknown tool $name")
        }
    } catch (e: CancellationException) { throw e }
    catch (e: IllegalArgumentException) { fail("invalid arguments: ${e.message}") }
    catch (e: Exception) { fail(e.message ?: e.javaClass.simpleName) }

    private fun ok(text: String) = ToolResult(text, null, null, null, fact = ActionFact.Returned)
    private fun fail(text: String) = ToolResult("ERROR: $text", null, null, null, fact = ActionFact.Failed)
    private fun cap(text: String) = if (text.length <= MAX_FILE_CHARS) text else
        text.take(MAX_FILE_CHARS) + "\n… (${text.length - MAX_FILE_CHARS} characters omitted)"
    private fun JsonObject.str(key: String): String? = when (val v = this[key]) {
        null, is JsonNull -> null
        is JsonPrimitive -> v.contentOrNull
        else -> throw IllegalArgumentException("$key must be a string")
    }
    private fun JsonObject.need(key: String) = str(key)?.takeIf(String::isNotBlank)
        ?: throw IllegalArgumentException("$key is required")

    private companion object {
        const val MAX_TREE_ENTRIES = 100
        const val MAX_FILE_CHARS = 60_000
        const val CONFIRM_CHARS = 4_000
        fun spec(name: String, description: String, vararg props: Pair<String, String>) = ToolSpec(
            name, "[GitHub connector] $description",
            buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    props.forEach { (key, help) -> putJsonObject(key) { put("type", "string"); put("description", help) } }
                }
                putJsonArray("required") {
                    props.filter { it.first in setOf("repository", "path", "content", "message") }
                        .forEach { add(JsonPrimitive(it.first)) }
                }
            },
        )
    }
}

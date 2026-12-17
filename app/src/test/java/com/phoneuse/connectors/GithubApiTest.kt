package com.phoneuse.connectors

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class GithubApiTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun api(token: String = "github_pat_test") =
        GithubApi(OkHttpClient(), { token }, server.url("/"))

    @Test fun profileSendsBearerTokenAndParsesAccount() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"login":"mikael","name":"Mikael"}"""))
        val profile = api().profile()
        val request = server.takeRequest()
        assertEquals("/user", request.path)
        assertEquals("Bearer github_pat_test", request.getHeader("Authorization"))
        assertEquals(GithubProfile("mikael", "Mikael"), profile)
    }

    @Test fun readsBase64FileAndReturnsBlobSha() = runBlocking {
        val content = "hello from GitHub\n"
        val encoded = Base64.getEncoder().encodeToString(content.toByteArray())
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"type":"file","encoding":"base64","content":"$encoded","sha":"blob123","html_url":"https://github.com/acme/app/blob/main/README.md"}""",
        ))
        val file = api().readFile("acme/app", "README.md", "main")
        val request = server.takeRequest()
        assertEquals("/repos/acme/app/contents/README.md?ref=main", request.path)
        assertEquals(content, file.content)
        assertEquals("blob123", file.sha)
    }

    @Test fun resolvesBranchToTreeShaBeforeListingPaths() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"commit":{"tree":{"sha":"tree123"}}}""",
        ))
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"truncated":false,"tree":[{"path":"src","type":"tree"},{"path":"src/Main.kt","type":"blob","size":20},{"path":"README.md","type":"blob","size":10}]}""",
        ))
        val (entries, truncated) = api().tree("acme/app", "feature/test", "src")
        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("/repos/acme/app/commits/feature%2Ftest", first.requestUrl!!.encodedPath)
        assertEquals("/repos/acme/app/git/trees/tree123", second.requestUrl!!.encodedPath)
        assertEquals("1", second.requestUrl!!.queryParameter("recursive"))
        assertEquals(listOf("src", "src/Main.kt"), entries.map { it.path })
        assertTrue(!truncated)
    }

    @Test fun writeIncludesCommitMessageContentBranchAndExistingSha() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"commit":{"sha":"commit123","html_url":"https://github.com/acme/app/commit/commit123"}}""",
        ))
        val commit = api().writeFile("acme/app", "src/Main.kt", "class Main", "Update main", "main", "blob123")
        val request = server.takeRequest()
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("PUT", request.method)
        assertEquals("/repos/acme/app/contents/src/Main.kt", request.path)
        assertEquals("Update main", body["message"]!!.jsonPrimitive.content)
        assertEquals("main", body["branch"]!!.jsonPrimitive.content)
        assertEquals("blob123", body["sha"]!!.jsonPrimitive.content)
        assertEquals("class Main", String(Base64.getDecoder().decode(body["content"]!!.jsonPrimitive.content)))
        assertEquals("commit123", commit.sha)
    }

    @Test fun rejectsTraversalAndMalformedRepositoryBeforeNetworkRequest() = runBlocking {
        assertTrue(runCatching { api().readFile("acme/app", "../secrets", null) }.isFailure)
        assertTrue(runCatching { api().tree("acme/app/extra", "main") }.isFailure)
        assertEquals(0, server.requestCount)
    }
}

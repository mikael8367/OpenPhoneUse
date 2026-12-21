package com.phoneuse.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanCallbackRescueTest {
    @Test fun forwardsPastedCallbackDirectlyToTheLoopbackListener() = runBlocking {
        val server = LoopbackServer(0, timeoutMs = 5_000).also { it.open() }
        val redirect = "http://127.0.0.1:${server.localPort}/auth/callback"
        val callback = async(Dispatchers.IO) { server.awaitCode("expected-state") }
        try {
            assertTrue(PlanCallbackRescue.deliver("$redirect?code=accepted&state=expected-state", redirect))
            assertEquals("accepted", callback.await())
        } finally {
            server.close()
        }
    }

    @Test fun acceptsJustTheCallbackQueryString() = runBlocking {
        val server = LoopbackServer(0, timeoutMs = 5_000).also { it.open() }
        val redirect = "http://127.0.0.1:${server.localPort}/auth/callback"
        val callback = async(Dispatchers.IO) { server.awaitCode("s") }
        try {
            assertTrue(PlanCallbackRescue.deliver("?code=from-query&state=s", redirect))
            assertEquals("from-query", callback.await())
        } finally {
            server.close()
        }
    }

    @Test fun aWrongStateIsRejectedAndTheListenerCanStillAcceptTheCorrectPaste() = runBlocking {
        val server = LoopbackServer(0, timeoutMs = 5_000).also { it.open() }
        val redirect = "http://127.0.0.1:${server.localPort}/auth/callback"
        val callback = async(Dispatchers.IO) { server.awaitCode("right-state") }
        try {
            assertFalse(PlanCallbackRescue.deliver("$redirect?code=wrong&state=wrong-state", redirect))
            assertTrue(PlanCallbackRescue.deliver("$redirect?code=right&state=right-state", redirect))
            assertEquals("right", callback.await())
        } finally {
            server.close()
        }
    }

    @Test fun onlyTheExpectedLoopbackHostPortAndPathAreAccepted() {
        val redirect = "http://127.0.0.1:1455/auth/callback"
        assertNull(PlanCallbackRescue.callbackUrl("http://localhost:1455/auth/callback?code=c&state=s", redirect))
        assertNull(PlanCallbackRescue.callbackUrl("https://127.0.0.1:1455/auth/callback?code=c&state=s", redirect))
        assertNull(PlanCallbackRescue.callbackUrl("http://user@127.0.0.1:1455/auth/callback?code=c&state=s", redirect))
        assertNull(PlanCallbackRescue.callbackUrl("http://127.0.0.1:1456/auth/callback?code=c&state=s", redirect))
        assertNull(PlanCallbackRescue.callbackUrl("http://127.0.0.1:1455/callback?code=c&state=s", redirect))
        assertNull(PlanCallbackRescue.callbackUrl("http://127.0.0.1:1455/auth/callback?code=c&state=s#fragment", redirect))
        assertNull(PlanCallbackRescue.callbackUrl("http://127.0.0.1:1455/auth/callback?code=c", redirect))
        assertNull(PlanCallbackRescue.callbackUrl("code=c&state=s&state=s", redirect))
    }
}

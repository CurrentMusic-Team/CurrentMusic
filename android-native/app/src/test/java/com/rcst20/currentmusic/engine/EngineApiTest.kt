package com.rcst20.currentmusic.engine

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test

class EngineApiTest {
    @Test
    fun challengeIsNotASessionAndSupportsBothKinds() {
        val totp = EngineApi.parseLogin(json("requires2FA" to true, "challengeToken" to "test-challenge"))
        assertNull((totp as LoginOutcome.Verify).challenge.question)
        val security = EngineApi.parseLogin(json("requiresSecurityQuestion" to true,
            "challengeToken" to "test-challenge", "securityQuestion" to "问题"))
        assertEquals("问题", (security as LoginOutcome.Verify).challenge.question)
        assertThrows(ApiError::class.java) { EngineApi.parseLogin(json("requires2FA" to true)) }
        assertThrows(ApiError::class.java) { EngineApi.parseLogin(json("challengeToken" to "test-challenge")) }
    }

    @Test
    fun mediaResolutionPreservesActualSourceAndRejectsUnreadableTickets() {
        val base = EngineApi.ROOT
        val ticket = "a".repeat(32)
        val link = "$base/bilibili/media/$ticket"
        val stream = EngineApi.parseStream(base, Provider.NETEASE, json(
            "provider" to "bilibili", "quality" to "dolby", "url" to link, "format" to "dash", "codecs" to "ec-3"
        ))
        assertEquals(Provider.BILIBILI, stream.source)
        assertEquals("dolby", stream.tier)
        assertTrue(stream.dash)
        for (candidate in listOf("http://localhost/audio", "https://other.test/cm/bilibili/media/$ticket", "$link?extra=1")) {
            assertThrows(ApiError::class.java) {
                EngineApi.parseStream(base, Provider.BILIBILI, json("url" to candidate))
            }
        }
        assertThrows(ApiError::class.java) {
            EngineApi.parseStream(base, Provider.QQ, json("url" to "https://media.test/track", "preview" to true))
        }
    }

    @Test
    fun httpContractsSendCredentialsOnlyForTheMatchingApiRequest() = runBlocking {
        withServer { server, api ->
            server.enqueue(MockResponse().setBody("""{"songs":[{"id":"42","name":"测试单曲"}],"hasMore":{"song":true}}"""))
            val page = api.search(Provider.NETEASE, "周杰伦 & 小提琴", 0, null, null)
            assertEquals("42", page.tracks.single().id)
            assertEquals(1, page.nextOffset)
            val search = server.takeRequest()
            assertEquals("周杰伦 & 小提琴", search.requestUrl?.queryParameter("keywords"))
            assertNull(search.getHeader("Authorization"))

            server.enqueue(MockResponse().setBody("""{"url":"https://media.test/audio","level":"higher"}"""))
            val stream = api.resolve(page.tracks.single(), "higher", "ci-session", null, true, false, refresh = true)
            assertEquals("higher", stream.tier)
            val resolve = server.takeRequest()
            assertEquals("/cm/ncm/song/url", resolve.requestUrl?.encodedPath)
            assertEquals("higher", resolve.requestUrl?.queryParameter("level"))
            assertEquals("1", resolve.requestUrl?.queryParameter("allowBilibili"))
            assertEquals("0", resolve.requestUrl?.queryParameter("supportsVivid"))
            assertEquals("1", resolve.requestUrl?.queryParameter("refresh"))
            assertEquals("Bearer ci-session", resolve.getHeader("Authorization"))

            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/unexpected")))
            val error = try {
                api.request("/auth/me", token = "ci-session")
                throw AssertionError("API redirect should produce an error")
            } catch (e: ApiError) { e }
            assertEquals(302, error.status)
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun challengesRegistrationAndAllProviderRoutesUseTheirOwnContracts() = runBlocking {
        withServer { server, api ->
            server.enqueue(response("""{"token":"fixture-session","user":{"username":"fixture"}}"""))
            val login = api.login("register", json("username" to "fixture", "email" to "fixture@example.test", "emailCode" to "123456"))
            assertTrue(login is LoginOutcome.Authorized)
            val register = server.takeRequest()
            assertEquals("/cm/auth/register", register.path)
            assertTrue(register.body.readUtf8().contains("emailCode"))
            assertNull(register.getHeader("Authorization"))

            server.enqueue(response("""{"requires2FA":true,"challengeToken":"fixture-totp","expiresIn":60}"""))
            val pending = api.login("login/email", json("email" to "fixture@example.test", "code" to "123456"))
            assertEquals("/cm/auth/login/email", server.takeRequest().path)
            assertEquals(60, (pending as LoginOutcome.Verify).challenge.expiresInSeconds)

            server.enqueue(response("""{"error":"rate limited"}""").setResponseCode(429).setHeader("Retry-After", "30"))
            val error = try {
                api.verify(pending.challenge, "345678")
                throw AssertionError("challenge should be rate limited")
            } catch (e: ApiError) { e }
            assertEquals(429, error.status)
            assertEquals(30L, error.retryAfter)
            assertEquals("/cm/auth/2fa/login", server.takeRequest().path)

            val ids = mapOf(Provider.QQ to "qqSongMID", Provider.KUGOU to "b".repeat(32) + "-1",
                Provider.BILIBILI to "BV1AB2CD3EF4:8")
            ids.forEach { (provider, id) ->
                val list = if (provider == Provider.QQ) "songs" else "items"
                server.enqueue(response("""{"$list":[{"id":"$id","name":"CI 曲目"}]}"""))
                assertEquals(id, api.search(provider, "音质", 0, null, null).tracks.single().id)
                val req = server.takeRequest()
                val path = when (provider) {
                    Provider.QQ -> "/cm/qqmusic/search"
                    Provider.KUGOU -> "/cm/kugou/v1/catalog.search"
                    Provider.BILIBILI -> "/cm/bilibili/v1/catalog.search"
                    else -> error("unexpected provider")
                }
                assertEquals(path, req.requestUrl?.encodedPath)
                assertNull(req.getHeader("Authorization"))
            }

            val song = Track(Provider.QQ, ids.getValue(Provider.QQ), "CI 曲目", "")
            server.enqueue(response("""{"url":"https://media.test/qq","level":"lossless"}"""))
            assertEquals("lossless", api.resolve(song, "lossless", "fixture-session", "fixture-qq", false, false).tier)
            val qq = server.takeRequest()
            assertEquals("/cm/qqmusic/song/url", qq.requestUrl?.encodedPath)
            assertEquals("fixture-qq", qq.getHeader("X-QQ-Session"))
        }
    }

    private suspend fun withServer(block: suspend (MockWebServer, EngineApi) -> Unit) {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.start()
            val client = OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager).build()
            val api = EngineApi(server.url("/cm"), client)
            block(server, api)
        }
    }

    private fun response(body: String): MockResponse = MockResponse().setBody(body)

    @Test
    fun tiersIncludeTheFullEngineContract() {
        assertEquals(listOf("dolby", "vivid", "jymaster", "sky", "jyeffect", "hires", "lossless", "exhigh", "higher", "standard"),
            Provider.NETEASE.tiers)
        assertEquals(Provider.KUGOU.tiers, Provider.QQ.tiers)
        assertEquals(listOf("dolby", "standard"), Provider.BILIBILI.tiers)
    }
}

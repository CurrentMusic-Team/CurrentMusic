package com.rcst20.currentmusic.engine

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EngineJourneyTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun registerSearchAndPlayOverHttpsWithoutSendingCredentialsToMedia() {
        val certificate = HeldCertificate.Builder().rsa2048().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager).build()
        val originalSsl = HttpsURLConnection.getDefaultSSLSocketFactory()
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val user = "ci_fixture"
        val token = "ci-fixture-session"
        val store = ViewModelStore()
        val vault = SessionVault(app)
        val mediaReceived = AtomicBoolean()
        val unauthorizedMedia = AtomicBoolean()
        val registration = AtomicBoolean()
        vault.clear()

        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            server.start(InetAddress.getLoopbackAddress(), 0)
            val media = server.url("/media/track.wav")
            val audio = testWave()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.requestUrl?.encodedPath) {
                        "/cm/auth/sms" -> response("""{"mode":"disabled"}""")
                        "/cm/auth/email/code" -> response("""{"ok":true}""")
                        "/cm/auth/register" -> {
                            val body = request.body.readUtf8()
                            registration.set(body.contains(user) && body.contains("emailCode") &&
                                request.getHeader("Authorization") == null)
                            response("""{"token":"$token","user":{"username":"$user"}}""")
                        }
                        "/cm/ncm/search" -> response("""{"songs":[{"id":"41","name":"CI 测试曲目","artists":"CI"}]}""")
                        "/cm/ncm/song/url" -> if (request.getHeader("Authorization") == "Bearer $token")
                            response("""{"url":"$media","level":"standard"}""") else MockResponse().setResponseCode(401)
                        "/media/track.wav" -> {
                            mediaReceived.set(true)
                            if (request.getHeader("Authorization") != null || request.getHeader("X-QQ-Session") != null) {
                                unauthorizedMedia.set(true)
                            }
                            val start = request.getHeader("Range")?.substringAfter("bytes=")?.substringBefore("-")?.toIntOrNull()
                            val buffer = Buffer().write(audio, start ?: 0, audio.size - (start ?: 0))
                            MockResponse().setHeader("Content-Type", "audio/wav").setBody(buffer).apply {
                                if (start != null) setResponseCode(206)
                                    .setHeader("Content-Range", "bytes $start-${audio.lastIndex}/${audio.size}")
                            }
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            // This test process trusts only the fixture media certificate until the journey completes.
            HttpsURLConnection.setDefaultSSLSocketFactory(clientTls.sslSocketFactory())
            try {
                val model = compose.runOnUiThread {
                    ViewModelProvider(store, object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T =
                            EngineViewModel(app, EngineApi(server.url("/cm"), client), vault) as T
                    })[EngineViewModel::class.java]
                }
                compose.setContent { EngineScreen(model) }
                compose.onNodeWithText("登录 / 注册").performClick()
                waitFor("注册")
                compose.onNodeWithText("注册").performClick()
                compose.onNodeWithTag("auth-用户名").performScrollTo().performTextReplacement(user)
                compose.onNodeWithTag("auth-密码").performScrollTo().performTextReplacement("ci-fixture-password")
                compose.onNodeWithTag("auth-邮箱地址").performScrollTo().performTextReplacement("fixture@example.test")
                compose.onNodeWithText("发送验证码").performScrollTo().performClick()
                waitFor("验证码已发送")
                compose.onNodeWithTag("auth-验证码").performScrollTo().performTextReplacement("123456")
                compose.onNodeWithTag("submit-auth").performScrollTo().performClick()
                waitFor(user)
                assertTrue("The fake service should receive a registration using email verification", registration.get())
                compose.onNodeWithText("返回搜索").performClick()
                compose.onNodeWithTag("search-input").performTextReplacement("测试")
                compose.onNodeWithText("搜索").performClick()
                waitFor("CI 测试曲目")
                compose.onNodeWithText("播放").performClick()
                waitFor("网易云音乐 · 标准", 25_000)
                compose.onNodeWithText("网易云音乐 · 标准").assertIsDisplayed()
                assertTrue(mediaReceived.get() && !unauthorizedMedia.get())
            } finally {
                compose.runOnUiThread { store.clear() }
                vault.clear()
                HttpsURLConnection.setDefaultSSLSocketFactory(originalSsl)
            }
        }
    }

    private fun waitFor(text: String, timeout: Long = 12_000) {
        compose.waitUntil(timeout) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun response(payload: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(payload)
}

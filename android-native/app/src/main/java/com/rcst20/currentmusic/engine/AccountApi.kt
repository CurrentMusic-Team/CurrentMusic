package com.rcst20.currentmusic.engine

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** Bound to one authenticated-session revision; a suspended operation never follows a later login. */
internal class AccountClient(private val runtime: EngineRuntime, val revision: Long) {
    private suspend fun call(path: String, body: JSONObject? = null, method: String = if (body == null) "GET" else "POST",
        query: Map<String, String> = emptyMap(), origin: String? = null): JSONObject =
        runtime.accountRequest(revision, path, body, method, query, origin)
    suspend fun biliBangumi(operation: String, input: JSONObject): JSONObject {
        require(operation in setOf("qualities", "resolve"))
        return call("/bilibili/v1/playback.bangumi.$operation", input)
    }
    suspend fun profile() = call("/profile").also { runtime.updateAccount(it, revision) }
    suspend fun saveProfile(nickname: String, bio: String, publicSquare: Boolean) =
        call("/profile", json("nickname" to nickname.trim(), "bio" to bio, "publicSquare" to publicSquare), "PUT")
            .also { runtime.updateAccount(it, revision) }
    suspend fun avatar(base64: String) { call("/profile/avatar", json("data" to base64), "PUT"); profile() }
    suspend fun emailCode(email: String) = call("/profile/email/code", json("email" to email.trim()))
    suspend fun bindEmail(email: String, code: String) = call("/profile/email", json("email" to email.trim(), "code" to code.trim()), "PUT")
        .also { runtime.updateAccount(it, revision) }
    suspend fun passwordCode() = call("/profile/password/code", json())
    suspend fun password(old: String, code: String, new: String) = call("/profile/password",
        if (code.isNotBlank()) json("emailCode" to code.trim(), "newPassword" to new)
        else json("oldPassword" to old, "newPassword" to new), "PUT")
    suspend fun security() = call("/auth/2fa/status")
    suspend fun setupTotp(password: String) = call("/auth/2fa/setup", json("password" to password))
    suspend fun enableTotp(code: String) = call("/auth/2fa/enable", json("code" to code.trim()))
    suspend fun disableTotp(password: String, code: String) = call("/auth/2fa/disable", json("password" to password, "code" to code.trim()))
    suspend fun question(enable: Boolean, password: String, question: String, answer: String) = call("/auth/security-question",
        json("password" to password, "question" to question.trim(), "answer" to answer), if (enable) "POST" else "DELETE")
    suspend fun sessions() = call("/auth/sessions")
    suspend fun revokeSession(id: String) = call("/auth/sessions/${safe(id, 8, 64)}", json(), "DELETE")
    suspend fun revokeOthers() = call("/auth/sessions/others", json(), "DELETE")
    suspend fun grants() = call("/passport/grants")
    suspend fun revokeGrant(id: String) = call("/passport/grants/${safe(id, 4, 64)}", json(), "DELETE")
    suspend fun passkeys() = call("/auth/passkeys")
    suspend fun beginPasskey(password: String, factor: String, origin: String) =
        call("/auth/passkeys/register/options", json("password" to password, "factor" to factor), origin = origin)
    suspend fun finishPasskey(challenge: String, credential: JSONObject, name: String, origin: String) =
        call("/auth/passkeys/register/verify", json("challengeToken" to challenge, "credential" to credential, "name" to name.take(64)), origin = origin)
    suspend fun deletePasskey(id: String, password: String, factor: String, origin: String) =
        call("/auth/passkeys/delete", json("id" to safe(id, 1, 2048), "password" to password, "factor" to factor), origin = origin)
    suspend fun authorize(request: AuthorizationRequest) = call("/passport/authorize", query = request.params).also { info ->
        if (info.optJSONObject("app")?.value("clientId") != request.params["client_id"] ||
            info.value("redirectUri") != request.params["redirect_uri"]?.trim() || info.value("scope").isBlank() ||
            (info.optJSONArray("scopes")?.length() ?: 0) == 0)
            throw ApiError(502, "authorization_info", null, "授权信息不完整，请从应用重新发起")
    }
    suspend fun approve(request: AuthorizationRequest, approve: Boolean) = call("/passport/authorize",
        JSONObject(request.params).put("approve", approve))
    companion object {
        private fun safe(value: String, min: Int, max: Int): String {
            require(value.length in min..max && value.all { it.isLetterOrDigit() && it.code < 128 || it in "_-" })
            return value
        }
    }
}

internal data class AuthorizationRequest(val params: Map<String, String>) {
    companion object {
        private val fields = setOf("response_type", "client_id", "redirect_uri", "scope", "state", "code_challenge", "code_challenge_method")
        fun parse(value: String): AuthorizationRequest {
            require(value.length in 1..8192)
            val uri = android.net.Uri.parse(value.trim())
            val query = when {
                uri.scheme == "currentmusic-engine" && uri.host == "authorize" -> uri.encodedQuery.orEmpty()
                uri.scheme == "https" && uri.host == "music.20110208.xyz" && uri.userInfo == null && uri.port in listOf(-1, 443) -> {
                    val fragment = uri.encodedFragment.orEmpty()
                    when {
                        uri.path == "/cm/passport/authorize" -> uri.encodedQuery.orEmpty()
                        uri.path in listOf("/app", "/app/") && android.net.Uri.decode(fragment.substringBefore('?')) == "/passport/authorize" -> fragment.substringAfter('?', "")
                        else -> error("authorization path")
                    }
                }
                else -> error("authorization host")
            }
            val parsed = android.net.Uri.parse("https://music.20110208.xyz/?$query")
            val params = fields.mapNotNull { name ->
                val values = parsed.getQueryParameters(name)
                require(values.size <= 1)
                values.firstOrNull()?.let { name to it }
            }.toMap()
            require(!params["client_id"].isNullOrBlank() && !params["redirect_uri"].isNullOrBlank())
            return AuthorizationRequest(params)
        }
    }
    fun verifiedReturn(serverBase: String, value: String): String {
        val base = serverBase.toHttpUrlOrNull() ?: error("redirect")
        val target = value.toHttpUrlOrNull() ?: error("redirect")
        require(base.isHttps && target.isHttps && base.username.isBlank() && base.password.isBlank() &&
            target.username.isBlank() && target.password.isBlank() && base.host == target.host && base.port == target.port &&
            base.encodedPath == target.encodedPath && base.fragment == target.fragment)
        base.queryParameterNames.forEach { name -> require(target.queryParameterValues(name).containsAll(base.queryParameterValues(name))) }
        return target.toString()
    }
}

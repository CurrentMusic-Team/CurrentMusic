package com.rcst20.currentmusic.engine

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import org.json.JSONObject
import java.security.MessageDigest

/** The origin is derived from the installed APK; no web-origin override or software private key. */
internal class PasskeyBridge(private val context: Context) {
    val origin: String
    init {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName,
            if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
        val cert = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.singleOrNull() else info.signatures?.singleOrNull())?.toByteArray()
            ?: throw ApiError(0, "passkey_signing", null, "无法确认应用签名，请使用正式安装包")
        origin = "android:apk-key-hash:" + Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(cert),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
    private fun requireDevice() { if (Build.VERSION.SDK_INT < 28) throw ApiError(0, "passkey_unavailable", null, "此设备暂不支持通行密钥，请使用密码或邮箱登录") }
    private fun options(value: JSONObject, registering: Boolean): JSONObject {
        val rp = if (registering) value.optJSONObject("rp")?.optString("id") else value.optString("rpId")
        val verification = if (registering) value.optJSONObject("authenticatorSelection")?.optString("userVerification")
            else value.optString("userVerification")
        if (rp != EngineApi.ROOT.host || verification != "required" || value.optString("challenge").isBlank())
            throw ApiError(502, "passkey_options", null, "通行密钥选项不匹配，请重新开始")
        if (registering && value.optJSONObject("authenticatorSelection")?.optString("residentKey") != "required")
            throw ApiError(502, "passkey_options", null, "服务未提供可发现凭据选项")
        return JSONObject(value.toString())
    }
    private fun credential(value: String): JSONObject {
        if (value.length > 128 * 1024) throw ApiError(502, "passkey_response", null, "通行密钥响应过大")
        return JSONObject(value).also {
            if (it.optString("type") != "public-key" || it.optString("id").isBlank() || it.optJSONObject("response") == null)
                throw ApiError(502, "passkey_response", null, "通行密钥响应无效")
        }
    }
    suspend fun signIn(value: JSONObject): JSONObject = try {
        requireDevice()
        val result = CredentialManager.create(context).getCredential(context,
            GetCredentialRequest(listOf(GetPublicKeyCredentialOption(options(value, false).toString()))))
        val response = result.credential as? PublicKeyCredential
            ?: throw ApiError(400, "passkey_type", null, "请使用通行密钥登录")
        credential(response.authenticationResponseJson)
    } catch (_: GetCredentialCancellationException) { throw ApiError(499, "cancelled", null, "已取消通行密钥登录") }
      catch (_: GetCredentialException) { throw ApiError(400, "passkey_unavailable", null, "此设备暂无可用通行密钥，请使用密码或邮箱登录，或在系统中配置凭据服务") }

    suspend fun create(value: JSONObject): JSONObject = try {
        requireDevice()
        val result = CredentialManager.create(context).createCredential(context, CreatePublicKeyCredentialRequest(options(value, true).toString()))
        val response = result as? CreatePublicKeyCredentialResponse
            ?: throw ApiError(400, "passkey_type", null, "未能创建通行密钥")
        credential(response.registrationResponseJson)
    } catch (_: CreateCredentialCancellationException) { throw ApiError(499, "cancelled", null, "已取消通行密钥绑定") }
      catch (_: CreateCredentialException) { throw ApiError(400, "passkey_unavailable", null, "通行密钥未能创建，请检查设备凭据服务或稍后重试") }
}

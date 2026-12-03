package com.stroks.admin.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.stroks.admin.api.GitHubApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Guarda el token de GitHub CIFRADO con EncryptedSharedPreferences
 * (MasterKey AES256_GCM). Nunca se guarda en texto plano.
 *
 * Dos formas de login:
 *  (a) Personal Access Token (clásico o fine-grained) con scope `repo`
 *      (contents:write). Se valida con GET /user.
 *  (b) OAuth Device Flow: POST https://github.com/login/device/code con
 *      client_id -> el usuario abre github.com/device e introduce el
 *      user_code -> polling a /login/device/token hasta obtener el token.
 *      Requiere una GitHub OAuth App propia: pon su client_id en
 *      [DEVICE_FLOW_CLIENT_ID] (o deja el valor por defecto y usa PAT).
 */
class AuthManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "admin_auth_encrypted"
        private const val KEY_TOKEN = "github_token"
        private const val KEY_LOGIN = "github_login"
        // TODO: crea una OAuth App en GitHub (Settings > Developer settings >
        // OAuth Apps) y pon aquí su Client ID para activar el Device Flow.
        // Sin él, el login por PAT funciona igual.
        const val DEVICE_FLOW_CLIENT_ID = "Ov23liPLACEHOLDER_CLIENT_ID"
        const val DEVICE_CODE_URL = "https://github.com/login/device/code"
        const val DEVICE_TOKEN_URL = "https://github.com/login/device/token"
        const val DEVICE_VERIFICATION_URL = "https://github.com/login/device"
    }

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val _isLoggedIn = MutableStateFlow(prefs.contains(KEY_TOKEN))
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _login = MutableStateFlow(prefs.getString(KEY_LOGIN, null))
    val login: StateFlow<String?> = _login.asStateFlow()

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)

    fun saveToken(token: String, login: String? = null) {
        prefs.edit().putString(KEY_TOKEN, token).apply()
        if (login != null) {
            prefs.edit().putString(KEY_LOGIN, login).apply()
            _login.value = login
        }
        _isLoggedIn.value = true
    }

    fun logout() {
        prefs.edit().clear().apply()
        _login.value = null
        _isLoggedIn.value = false
    }

    /** (a) Valida un PAT con GET /user y lo guarda si es válido. */
    suspend fun loginWithPat(token: String, api: GitHubApi): Result<String> {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("El token está vacío."))
        // Validación temporal sin guardar: se usa una API con este token.
        val probe = GitHubApi.create { trimmed }
        return try {
            val resp = probe.getUser()
            if (!resp.isSuccessful) {
                return Result.failure(Exception("Token rechazado por GitHub (${resp.code()}). Revisa que tenga scope 'repo'."))
            }
            val userLogin = resp.body()?.login ?: "github"
            saveToken(trimmed, userLogin)
            Result.success(userLogin)
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo validar el token: ${e.message}"))
        }
    }

    // ---- (b) OAuth Device Flow ----

    @Serializable
    data class DeviceCodeResponse(
        val device_code: String,
        val user_code: String,
        val verification_uri: String,
        val expires_in: Int,
        val interval: Int,
    )

    suspend fun requestDeviceCode(clientId: String = DEVICE_FLOW_CLIENT_ID): Result<DeviceCodeResponse> {
        if (clientId.contains("PLACEHOLDER")) {
            return Result.failure(IllegalStateException("Device Flow no configurado: falta el Client ID de tu OAuth App. Usa el login con Personal Access Token."))
        }
        return try {
            val client = OkHttpClient()
            val body = FormBody.Builder()
                .add("client_id", clientId)
                .add("scope", "repo")
                .build()
            val req = Request.Builder().url(DEVICE_CODE_URL)
                .header("Accept", "application/json").post(body).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return Result.failure(Exception("GitHub devolvió ${resp.code} al pedir el código de dispositivo."))
                val json = JSONObject(resp.body?.string() ?: "{}")
                Result.success(
                    DeviceCodeResponse(
                        device_code = json.getString("device_code"),
                        user_code = json.getString("user_code"),
                        verification_uri = json.optString("verification_uri", DEVICE_VERIFICATION_URL),
                        expires_in = json.optInt("expires_in", 900),
                        interval = json.optInt("interval", 5),
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(Exception("Sin conexión al pedir el código: ${e.message}"))
        }
    }

    /** Hace polling a /login/device/token hasta que el usuario autoriza (o caduca).
     *  Devuelve el access_token. Respetar `interval` entre intentos. */
    suspend fun pollDeviceToken(
        deviceCode: String,
        intervalSeconds: Int,
        clientId: String = DEVICE_FLOW_CLIENT_ID,
        maxAttempts: Int = 120,
        onPending: () -> Unit = {},
    ): Result<String> {
        val client = OkHttpClient()
        var interval = (intervalSeconds.coerceAtLeast(5) * 1000L)
        repeat(maxAttempts) {
            try {
                val body = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("device_code", deviceCode)
                    .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                    .build()
                val req = Request.Builder().url(DEVICE_TOKEN_URL)
                    .header("Accept", "application/json").post(body).build()
                client.newCall(req).execute().use { resp ->
                    val json = JSONObject(resp.body?.string() ?: "{}")
                    val token = json.optString("access_token", "")
                    if (token.isNotEmpty()) return Result.success(token)
                    when (json.optString("error", "")) {
                        "authorization_pending" -> onPending()
                        "slow_down" -> interval += 5_000L
                        "expired_token" -> return Result.failure(Exception("El código caducó. Pide uno nuevo."))
                        "access_denied" -> return Result.failure(Exception("Autorización denegada en GitHub."))
                        else -> onPending()
                    }
                }
            } catch (e: Exception) {
                // Sin internet en un intento: seguir intentando.
                onPending()
            }
            kotlinx.coroutines.delay(interval)
        }
        return Result.failure(Exception("Tiempo de espera agotado. Pide un código nuevo."))
    }
}

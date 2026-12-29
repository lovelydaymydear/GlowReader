package com.example.data.remote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.engine.LocalBackupEngine
import com.example.engine.LocalBackupPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class WebDavConfig(
    val serverUrl: String,
    val username: String,
    val password: String,
    val remoteFileName: String = DEFAULT_FILE_NAME
) {
    companion object {
        const val DEFAULT_FILE_NAME = "glowreader-sync.json"
    }
}

data class WebDavUiState(
    val configured: Boolean = false,
    val serverUrl: String = "",
    val username: String = "",
    val remoteFileName: String = WebDavConfig.DEFAULT_FILE_NAME,
    val isSyncing: Boolean = false,
    val lastSyncAtMillis: Long? = null,
    val lastError: String? = null,
    val lastSuccessMessage: String? = null
)

object WebDavUrlValidator {

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace('\\', '_')
            .replace('/', '_')
            .replace("..", "")
            .trim()
        val withName = cleaned.ifBlank { WebDavConfig.DEFAULT_FILE_NAME }
        return if (withName.endsWith(".json", ignoreCase = true)) withName else "$withName.json"
    }

    fun isLocalLanHost(host: String): Boolean {
        val lower = host.lowercase()
        if (lower == "localhost" || lower == "127.0.0.1" || lower.endsWith(".local")) return true
        if (lower.startsWith("192.168.") || lower.startsWith("10.")) return true
        val match172 = Regex("""^172\.(\d{1,3})\.\d{1,3}\.\d{1,3}$""").matchEntire(lower)
        if (match172 != null) {
            val second = match172.groupValues[1].toIntOrNull() ?: return false
            return second in 16..31
        }
        return false
    }

    fun buildTargetFileUrl(serverUrl: String, fileName: String): Result<String> = runCatching {
        val trimmed = serverUrl.trim().trimEnd('/')
        require(trimmed.isNotBlank()) { "Informe o endereço (URL) do servidor WebDAV." }
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host.orEmpty()
        require(host.isNotBlank()) { "Endereço WebDAV inválido. Exemplo: https://app.koofr.net/dav/Koofr" }
        require(scheme == "https" || (scheme == "http" && isLocalLanHost(host))) {
            "Use https:// para servidores na Internet (http:// só é permitido na rede local)."
        }
        val safeFile = sanitizeFileName(fileName)
        if (trimmed.endsWith(".json", ignoreCase = true)) trimmed else "$trimmed/$safeFile"
    }
}

class WebDavConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): WebDavConfig? {
        val url = prefs.getString(KEY_SERVER_URL, "").orEmpty().trim()
        val user = prefs.getString(KEY_USERNAME, "").orEmpty().trim()
        val encPw = prefs.getString(KEY_PASSWORD_ENC, "").orEmpty()
        val fileName = prefs.getString(KEY_REMOTE_FILE, WebDavConfig.DEFAULT_FILE_NAME)
            .orEmpty()
            .ifBlank { WebDavConfig.DEFAULT_FILE_NAME }
        if (url.isBlank() || user.isBlank() || encPw.isBlank()) return null
        val password = decryptPassword(encPw) ?: return null
        return WebDavConfig(
            serverUrl = url,
            username = user,
            password = password,
            remoteFileName = fileName
        )
    }

    fun save(config: WebDavConfig) {
        val encrypted = encryptPassword(config.password)
        prefs.edit()
            .putString(KEY_SERVER_URL, config.serverUrl.trim().trimEnd('/'))
            .putString(KEY_USERNAME, config.username.trim())
            .putString(KEY_PASSWORD_ENC, encrypted)
            .putString(KEY_REMOTE_FILE, WebDavUrlValidator.sanitizeFileName(config.remoteFileName))
            .apply()
    }

    fun saveLastSyncAt(timestampMillis: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_AT, timestampMillis).apply()
    }

    fun loadLastSyncAt(): Long? {
        val value = prefs.getLong(KEY_LAST_SYNC_AT, 0L)
        return value.takeIf { it > 0L }
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private fun encryptPassword(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ct, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun decryptPassword(encoded: String): String? = runCatching {
        val parts = encoded.split(':', limit = 2)
        if (parts.size != 2) return null
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ct = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val PREFS_NAME = "glowreader_webdav_sync"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD_ENC = "password_enc"
        private const val KEY_REMOTE_FILE = "remote_file"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "glowreader_webdav_pw_key"
    }
}

class WebDavSyncClient(
    private val client: OkHttpClient = defaultHttpClient()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(config: WebDavConfig): Result<Unit> = withContext(Dispatchers.IO) {
        val targetUrl = WebDavUrlValidator.buildTargetFileUrl(config.serverUrl, config.remoteFileName)
            .getOrElse { return@withContext Result.failure(it) }
        val auth = Credentials.basic(config.username.trim(), config.password, Charsets.UTF_8)
        runCatching {
            val req = Request.Builder()
                .url(targetUrl)
                .header("Authorization", auth)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    in 200..299, 404 -> Unit
                    401, 403 -> throw IOException("Utilizador ou palavra-passe WebDAV recusados (HTTP ${resp.code}).")
                    else -> throw IOException("Servidor WebDAV respondeu HTTP ${resp.code}.")
                }
            }
        }.recoverCatching { throw mapNetworkError(it) }
    }

    suspend fun downloadBackup(config: WebDavConfig): Result<LocalBackupPayload?> = withContext(Dispatchers.IO) {
        val targetUrl = WebDavUrlValidator.buildTargetFileUrl(config.serverUrl, config.remoteFileName)
            .getOrElse { return@withContext Result.failure(it) }
        val auth = Credentials.basic(config.username.trim(), config.password, Charsets.UTF_8)
        runCatching {
            val req = Request.Builder()
                .url(targetUrl)
                .header("Authorization", auth)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    404 -> null
                    in 200..299 -> {
                        val raw = resp.body?.string().orEmpty()
                        if (raw.isBlank()) null
                        else LocalBackupEngine.decodeFromJson(raw).getOrThrow()
                    }
                    401, 403 -> throw IOException("Utilizador ou palavra-passe WebDAV recusados (HTTP ${resp.code}).")
                    else -> throw IOException("Falha ao ler backup WebDAV (HTTP ${resp.code}).")
                }
            }
        }.recoverCatching { throw mapNetworkError(it) }
    }

    suspend fun uploadBackup(config: WebDavConfig, payload: LocalBackupPayload): Result<Unit> =
        withContext(Dispatchers.IO) {
            val targetUrl = WebDavUrlValidator.buildTargetFileUrl(config.serverUrl, config.remoteFileName)
                .getOrElse { return@withContext Result.failure(it) }
            val auth = Credentials.basic(config.username.trim(), config.password, Charsets.UTF_8)
            val body = LocalBackupEngine.encodeToJson(payload).toRequestBody(jsonMediaType)
            runCatching {
                val req = Request.Builder()
                    .url(targetUrl)
                    .header("Authorization", auth)
                    .put(body)
                    .build()
                client.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        in 200..299 -> Unit
                        401, 403 -> throw IOException("Sem permissão para gravar no WebDAV (HTTP ${resp.code}).")
                        409 -> throw IOException("Pasta remota não existe no servidor WebDAV (HTTP 409).")
                        507 -> throw IOException("Sem espaço disponível no servidor WebDAV (HTTP 507).")
                        else -> throw IOException("Falha ao enviar backup WebDAV (HTTP ${resp.code}).")
                    }
                }
            }.recoverCatching { throw mapNetworkError(it) }
        }

    private fun mapNetworkError(err: Throwable): Throwable = when (err) {
        is UnknownHostException -> IOException("Servidor WebDAV não encontrado. Verifique o endereço URL.")
        is ConnectException -> IOException("Não foi possível ligar ao servidor WebDAV.")
        is SocketTimeoutException -> IOException("O servidor WebDAV demorou demasiado a responder.")
        else -> err
    }

    companion object {
        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

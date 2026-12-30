package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.HighlightEntity
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudAppSettings
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudBook
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudBookReadingMeta
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudBookmark
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudHighlight
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudReadingReminder
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudReadingSession
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed class DeleteAccountResult {
    data object Success : DeleteAccountResult()
    data object RequiresRecentLogin : DeleteAccountResult()
    data class Failure(val message: String, val cause: Throwable? = null) : DeleteAccountResult()
}

internal fun isFirestoreTransportFailure(error: Throwable?): Boolean {
    if (error == null) return false
    val causes = generateSequence(error) { it.cause }.toList()
    val fsErr = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (fsErr?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
        fsErr?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
    ) {
        return true
    }
    val restErr = causes.filterIsInstance<FirestoreRestException>().firstOrNull()
    if (restErr != null) {
        return restErr.httpCode == 503 ||
            restErr.httpCode == 504 ||
            restErr.grpcStatus == "UNAVAILABLE" ||
            restErr.grpcStatus == "DEADLINE_EXCEEDED"
    }
    if (causes.any {
            it is SocketTimeoutException ||
                it is UnknownHostException ||
                it is ConnectException ||
                it is NoRouteToHostException ||
                it is IOException
        }
    ) {
        return true
    }
    val rawMsg = (fsErr?.message ?: error.localizedMessage ?: error.message).orEmpty().lowercase()
    return rawMsg.contains("offline") ||
        rawMsg.contains("unavailable") ||
        rawMsg.contains("deadline") ||
        rawMsg.contains("timeout") ||
        rawMsg.contains("timed out") ||
        rawMsg.contains("demorou demasiado") ||
        rawMsg.contains("unable to resolve host")
}

internal fun shouldTryRestFallback(error: Throwable?): Boolean {
    if (error == null) return false
    if (isFirestoreTransportFailure(error)) return true
    val causes = generateSequence(error) { it.cause }.toList()
    // Never loop REST -> REST.
    if (causes.any { it is FirestoreRestException }) return false
    val fsErr = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) return true
    val rawMsg = (fsErr?.message ?: error.localizedMessage ?: error.message).orEmpty().lowercase()
    return rawMsg.contains("permission denied on the service")
}

internal fun friendlyFirestoreSyncMessage(error: Throwable?): String {
    if (error == null) return "Falha temporária ao sincronizar com a nuvem."
    val causes = generateSequence(error) { it.cause }.toList()
    val fsErr = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    val restErr = causes.filterIsInstance<FirestoreRestException>().firstOrNull()
    val rawDisplayMsg = (restErr?.message ?: fsErr?.message ?: error.localizedMessage ?: error.message)
        .orEmpty()
        .trim()
    val rawMsg = rawDisplayMsg.lowercase()
    val reasonUpper = restErr?.reason?.uppercase().orEmpty()
    val sourceTag = when {
        restErr != null && !restErr.detailSummary.isNullOrBlank() -> "REST ${restErr.httpCode}: ${restErr.detailSummary}"
        restErr != null && !reasonUpper.isBlank() -> "REST ${restErr.httpCode}: $reasonUpper"
        restErr != null -> "REST ${restErr.httpCode}"
        fsErr != null -> "SDK ${fsErr.code.name}"
        else -> ""
    }
    val isAppCheckIssue = rawMsg.contains("app check") ||
        rawMsg.contains("appcheck") ||
        rawMsg.contains("app_check") ||
        rawMsg.contains("attestation") ||
        reasonUpper.contains("APP_CHECK") ||
        reasonUpper.contains("APPCHECK") ||
        (
            rawMsg.contains("token is invalid") &&
                restErr?.httpCode != 401 &&
                fsErr?.code != FirebaseFirestoreException.Code.UNAUTHENTICATED &&
                !rawMsg.contains("unauthenticated")
            )
    val isServiceDeniedIssue = rawMsg.contains("permission denied on the service") ||
        reasonUpper in setOf(
            "SERVICE_DISABLED",
            "CONSUMER_INVALID",
            "CONSUMER_SUSPENDED",
            "API_KEY_INVALID",
            "API_KEY_ANDROID_APP_BLOCKED",
            "ACCESS_TOKEN_SCOPE_INSUFFICIENT",
            "IAM_PERMISSION_DENIED"
        )
    return when {
        isAppCheckIssue ->
            "A verificação de segurança da app (App Check) bloqueou a ligação nesta versão de teste."
        isServiceDeniedIssue -> {
            val detail = listOfNotNull(
                rawDisplayMsg.takeIf { it.isNotBlank() }?.replace(Regex("\\s+"), " ")?.take(70),
                sourceTag.takeIf { it.isNotBlank() }
            ).joinToString(" | ")
            "O servidor da nuvem bloqueou o acesso ao serviço ($detail)."
        }
        restErr?.httpCode == 401 ||
            restErr?.grpcStatus == "UNAUTHENTICATED" ||
            fsErr?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
            rawMsg.contains("unauthenticated") ||
            rawMsg.contains("sessão expirada") ->
            "Sessão expirada. Saia e entre novamente com o Google para sincronizar."
        restErr?.httpCode == 403 ||
            restErr?.grpcStatus == "PERMISSION_DENIED" ||
            fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            rawMsg.contains("permission_denied") ||
            rawMsg.contains("insufficient permissions") -> {
            val isGeneric = rawMsg.isBlank() ||
                rawMsg == "missing or insufficient permissions." ||
                rawMsg == "missing or insufficient permissions" ||
                rawMsg.contains("permission_denied") && rawMsg.length < 40
            if (isGeneric) {
                val suffix = if (sourceTag.isNotBlank()) " [$sourceTag]" else ""
                "Sem permissão para sincronizar esta conta na nuvem$suffix. Saia e entre novamente com o Google."
            } else {
                val hint = rawDisplayMsg.replace(Regex("\\s+"), " ").take(80)
                val suffix = if (sourceTag.isNotBlank()) " | $sourceTag" else ""
                "Sem permissão para sincronizar esta conta na nuvem ($hint$suffix). Saia e entre novamente com o Google."
            }
        }
        restErr?.httpCode == 429 ||
            restErr?.grpcStatus == "RESOURCE_EXHAUSTED" ||
            fsErr?.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ||
            rawMsg.contains("quota") ->
            "Limite diário da nuvem atingido. Tente novamente amanhã."
        restErr?.httpCode == 404 ||
            restErr?.grpcStatus == "NOT_FOUND" ||
            fsErr?.code == FirebaseFirestoreException.Code.NOT_FOUND ->
            "Base de dados na nuvem temporariamente indisponível."
        causes.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException } ->
            "Sem ligação ao servidor da nuvem. Verifique a Internet e tente novamente."
        causes.any { it is SocketTimeoutException } ||
            fsErr?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
            restErr?.httpCode == 504 ||
            restErr?.grpcStatus == "DEADLINE_EXCEEDED" ||
            rawMsg.contains("deadline") ||
            rawMsg.contains("timeout") ||
            rawMsg.contains("timed out") ->
            "O servidor da nuvem demorou demasiado a responder. Tente novamente em instantes."
        fsErr?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
            restErr?.httpCode == 503 ||
            restErr?.grpcStatus == "UNAVAILABLE" ||
            rawMsg.contains("client is offline") ||
            rawMsg.contains("offline") ||
            rawMsg.contains("unable to resolve host") ||
            rawMsg.contains("unavailable") ->
            "Não foi possível ligar ao servidor da nuvem agora (o cliente ficou offline). Os seus dados locais estão guardados; tente novamente em instantes."
        else -> restErr?.message ?: fsErr?.localizedMessage ?: error.localizedMessage ?: "Falha temporária ao sincronizar com a nuvem."
    }
}

class CloudSyncRepository internal constructor(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull(),
    private val databaseId: String? = null,
    private val projectId: String? = null,
    private val restClientOverride: FirestoreRestFallback? = null
) {
    constructor(
        db: FirebaseFirestore?,
        auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull(),
        databaseId: String? = null,
        projectId: String? = null
    ) : this(
        db = db,
        auth = auth,
        databaseId = databaseId,
        projectId = projectId,
        restClientOverride = null
    )

    constructor(context: Context) : this(
        db = runCatching {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        }.getOrNull(),
        databaseId = runCatching {
            context.applicationContext.getString(R.string.firestore_database_id)
        }.getOrNull()
    )

    private val resolvedProjectId: String? by lazy {
        projectId?.takeIf { it.isNotBlank() }
            ?: runCatching { db?.app?.options?.projectId }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private val resolvedDatabaseId: String? by lazy {
        databaseId?.takeIf { it.isNotBlank() }
    }

    private val restFallback: FirestoreRestFallback? by lazy {
        restClientOverride ?: run {
            val pid = resolvedProjectId
            val dbId = resolvedDatabaseId
            if (!pid.isNullOrBlank() && !dbId.isNullOrBlank()) {
                FirestoreRestFallback(projectId = pid, databaseId = dbId)
            } else {
                null
            }
        }
    }

    @Volatile
    private var restPreferredUntilMillis: Long = 0L

    val isUsingRestFallback: Boolean
        get() = restFallback != null && System.currentTimeMillis() < restPreferredUntilMillis

    private fun markRestPreferred() {
        restPreferredUntilMillis = System.currentTimeMillis() + REST_FALLBACK_WINDOW_MS
    }

    private fun clearRestPreferred() {
        restPreferredUntilMillis = 0L
    }

    private fun requireDb(): FirebaseFirestore =
        db ?: throw IllegalStateException("Sincronização em nuvem indisponível neste dispositivo.")

    private fun requireUserId(): String {
        return auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar.")
    }

    private fun sanitizeDocId(rawId: String): String {
        val cleaned = rawId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        return cleaned.ifBlank { "item_${System.currentTimeMillis()}" }
    }

    private suspend fun getAuthIdToken(expectedUid: String, forceRefresh: Boolean = false): String? {
        val user = auth?.currentUser ?: return null
        if (user.uid != expectedUid) return null
        return runCatching {
            withTimeoutOrNull(AUTH_TOKEN_TIMEOUT_MS) {
                user.getIdToken(forceRefresh).await()?.token
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private suspend fun <T> withRestAuth(
        userId: String,
        restCall: suspend (FirestoreRestFallback, String) -> Result<T>
    ): Result<T> {
        val rest = restFallback
            ?: return Result.failure(IllegalStateException("Canal alternativo HTTPS indisponível."))
        val token = getAuthIdToken(userId, forceRefresh = false)
            ?: return Result.failure(
                FirestoreRestException(
                    httpCode = 401,
                    grpcStatus = "UNAUTHENTICATED",
                    message = "Sessão expirada. Saia e entre novamente com o Google para sincronizar."
                )
            )
        val firstRes = restCall(rest, token)
        val err = firstRes.exceptionOrNull()
        if (firstRes.isFailure && err is FirestoreRestException && (err.httpCode == 401 || err.httpCode == 403)) {
            val refreshed = getAuthIdToken(userId, forceRefresh = true)
            if (!refreshed.isNullOrBlank() && refreshed != token) {
                return restCall(rest, refreshed)
            }
        }
        return firstRes
    }

    private suspend fun <T> executeSdkOrRest(
        operationType: OperationType,
        docPath: String,
        userId: String,
        sdkBlock: suspend () -> T,
        restBlock: suspend (FirestoreRestFallback, String) -> Result<T>
    ): Result<T> {
        if (isUsingRestFallback) {
            val restRes = withRestAuth(userId, restBlock)
            if (restRes.isFailure) {
                val err = restRes.exceptionOrNull()
                if (err != null) handleFirestoreError(err, operationType, docPath)
            }
            return restRes
        }

        val firestore = db
        if (firestore == null) {
            val restRes = withRestAuth(userId, restBlock)
            if (restRes.isFailure) {
                val err = restRes.exceptionOrNull()
                if (err != null) handleFirestoreError(err, operationType, docPath)
            }
            return restRes
        }

        return try {
            val sdkResult = withTimeoutOrNull(SDK_OP_TIMEOUT_MS) {
                sdkBlock()
            }
            if (sdkResult != null) {
                clearRestPreferred()
                Result.success(sdkResult)
            } else if (restFallback != null) {
                val restRes = withRestAuth(userId, restBlock)
                if (restRes.isSuccess) {
                    markRestPreferred()
                } else {
                    restRes.exceptionOrNull()?.let { handleFirestoreError(it, operationType, docPath) }
                }
                restRes
            } else {
                val timeoutErr = IllegalStateException(
                    "O servidor da nuvem demorou demasiado a responder. Tente novamente em instantes."
                )
                handleFirestoreError(timeoutErr, operationType, docPath)
                Result.failure(timeoutErr)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (shouldTryRestFallback(e) && restFallback != null) {
                val restRes = withRestAuth(userId, restBlock)
                if (restRes.isSuccess) {
                    markRestPreferred()
                    return restRes
                }
                val restErr = restRes.exceptionOrNull() ?: e
                handleFirestoreError(restErr, operationType, docPath)
                return Result.failure(restErr)
            }
            handleFirestoreError(e, operationType, docPath)
            Result.failure(e)
        }
    }

    suspend fun ensureNetworkOnline() {
        val firestore = db ?: return
        runCatching {
            withTimeoutOrNull(3_000L) {
                firestore.enableNetwork().await()
            }
        }
    }

    private suspend fun resetFirestoreNetwork() {
        val firestore = db ?: return
        runCatching {
            withTimeoutOrNull(2_000L) {
                firestore.disableNetwork().await()
            }
            withTimeoutOrNull(3_000L) {
                firestore.enableNetwork().await()
            }
        }
    }

    suspend fun pingCloudConnection(userId: String): Result<Unit> {
        if (userId.isBlank()) {
            return Result.failure(IllegalStateException("Conecte sua conta Google para sincronizar."))
        }
        if (db == null && restFallback == null) {
            return Result.failure(IllegalStateException("Sincronização em nuvem indisponível neste dispositivo."))
        }
        val path = "users/$userId/books"

        // Verify the user session/token isn't stalled or expired before hitting Firestore.
        if (auth != null) {
            val currentUid = auth.currentUser?.uid
            if (currentUid.isNullOrBlank() || currentUid != userId) {
                return Result.failure(
                    FirestoreRestException(
                        httpCode = 401,
                        grpcStatus = "UNAUTHENTICATED",
                        message = "Sessão expirada. Saia e entre novamente com o Google para sincronizar."
                    )
                )
            }
        }

        // Fast path: if gRPC recently stalled on this network, go straight to HTTPS/1.1 REST.
        if (isUsingRestFallback) {
            val restRes = withRestAuth(userId) { rest, token -> rest.ping(userId, token) }
            if (restRes.isSuccess) {
                markRestPreferred()
                return restRes
            }
            val restErr = restRes.exceptionOrNull()
            if (restErr != null && !isFirestoreTransportFailure(restErr)) {
                handleFirestoreError(restErr, OperationType.LIST, path)
                return restRes
            }
            // If REST also hit a transport hiccup, try resetting gRPC below.
            clearRestPreferred()
        }

        val firestore = db
        if (firestore == null) {
            val restRes = withRestAuth(userId) { rest, token -> rest.ping(userId, token) }
            if (restRes.isFailure) {
                restRes.exceptionOrNull()?.let { handleFirestoreError(it, OperationType.LIST, path) }
            }
            return restRes
        }

        ensureNetworkOnline()
        return try {
            val completed = withTimeoutOrNull(PING_SDK_TIMEOUT_MS) {
                firestore.collection("users").document(userId).collection("books")
                    .limit(1)
                    .get(Source.SERVER)
                    .await()
                true
            }
            if (completed == true) {
                clearRestPreferred()
                return Result.success(Unit)
            }

            // SDK timed out on gRPC (common on 4G NAT/backoff). Probe HTTPS/1.1 REST immediately.
            if (restFallback != null) {
                val restRes = withRestAuth(userId) { rest, token -> rest.ping(userId, token) }
                if (restRes.isSuccess) {
                    markRestPreferred()
                    resetFirestoreNetwork()
                    return Result.success(Unit)
                }
                val restErr = restRes.exceptionOrNull()
                if (restErr != null) {
                    handleFirestoreError(restErr, OperationType.LIST, path)
                    return Result.failure(restErr)
                }
            }

            resetFirestoreNetwork()
            Result.failure(
                IllegalStateException(
                    "O servidor da nuvem demorou demasiado a responder. Tente novamente em instantes."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (shouldTryRestFallback(e) && restFallback != null) {
                val restRes = withRestAuth(userId) { rest, token -> rest.ping(userId, token) }
                if (restRes.isSuccess) {
                    markRestPreferred()
                    resetFirestoreNetwork()
                    return Result.success(Unit)
                }
                val restErr = restRes.exceptionOrNull() ?: e
                handleFirestoreError(restErr, OperationType.LIST, path)
                return Result.failure(restErr)
            }
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudBooksRest(userId: String): Result<List<CloudBook>> {
        if (userId.isBlank()) return Result.success(emptyList())
        return withRestAuth(userId) { rest, token ->
            rest.listDocuments(userId, "books", token).map { docs -> docs.map { it.toCloudBook() } }
        }.onSuccess { markRestPreferred() }
    }

    suspend fun fetchCloudHighlightsRest(userId: String): Result<List<CloudHighlight>> {
        if (userId.isBlank()) return Result.success(emptyList())
        return withRestAuth(userId) { rest, token ->
            rest.listDocuments(userId, "highlights", token).map { docs -> docs.map { it.toCloudHighlight() } }
        }.onSuccess { markRestPreferred() }
    }

    suspend fun fetchCloudBookmarksRest(userId: String): Result<List<CloudBookmark>> {
        if (userId.isBlank()) return Result.success(emptyList())
        return withRestAuth(userId) { rest, token ->
            rest.listDocuments(userId, "bookmarks", token).map { docs -> docs.map { it.toCloudBookmark() } }
        }.onSuccess { markRestPreferred() }
    }

    suspend fun fetchCloudReadingSessionsRest(userId: String): Result<List<CloudReadingSession>> {
        if (userId.isBlank()) return Result.success(emptyList())
        return withRestAuth(userId) { rest, token ->
            rest.listDocuments(userId, "reading_sessions", token).map { docs -> docs.map { it.toCloudReadingSession() } }
        }
    }

    suspend fun fetchCloudReadingMetaRest(userId: String): Result<List<CloudBookReadingMeta>> {
        if (userId.isBlank()) return Result.success(emptyList())
        return withRestAuth(userId) { rest, token ->
            rest.listDocuments(userId, "reading_meta", token).map { docs -> docs.map { it.toCloudBookReadingMeta() } }
        }
    }

    suspend fun fetchCloudReadingRemindersRest(userId: String): Result<List<CloudReadingReminder>> {
        if (userId.isBlank()) return Result.success(emptyList())
        return withRestAuth(userId) { rest, token ->
            rest.listDocuments(userId, "reading_reminders", token).map { docs -> docs.map { it.toCloudReadingReminder() } }
        }
    }

    suspend fun fetchCloudAppSettingsRest(userId: String): Result<CloudAppSettings?> {
        if (userId.isBlank()) return Result.success(null)
        return withRestAuth(userId) { rest, token ->
            rest.listDocuments(userId, "app_settings", token).map { docs ->
                docs.firstOrNull { it.id == "default" }?.toCloudAppSettings()
                    ?: docs.firstOrNull()?.toCloudAppSettings()
            }
        }
    }

    companion object {
        private const val AUTH_TOKEN_TIMEOUT_MS = 8_000L
        private const val PING_SDK_TIMEOUT_MS = 9_000L
        private const val SDK_OP_TIMEOUT_MS = 10_000L
        private const val REST_FALLBACK_WINDOW_MS = 5 * 60_000L
    }

    /**
     * Upserts a Firestore document without calling `docRef.get(Source.DEFAULT)` first,
     * avoiding immediate `UNAVAILABLE: Failed to get document because the client is offline.`
     * errors when the watch stream is still reconnecting on mobile networks.
     */
    private suspend fun upsertWithoutOfflineGet(
        docRef: DocumentReference,
        createPayload: Map<String, Any>,
        updatePayload: Map<String, Any>
    ) {
        val cachedExists = runCatching {
            docRef.get(Source.CACHE).await().exists()
        }.getOrNull()

        if (cachedExists == false) {
            // Confirm via update-first only if the server might already have the document.
            try {
                docRef.update(updatePayload).await()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    docRef.set(createPayload).await()
                    return
                }
                throw e
            }
        }

        try {
            docRef.update(updatePayload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                docRef.set(createPayload).await()
            } else {
                throw e
            }
        }
    }

    fun observeCloudBooks(userId: String): Flow<List<CloudBook>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/books"
        emitAll(
            firestore.collection("users").document(userId).collection("books")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBook::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudHighlights(userId: String): Flow<List<CloudHighlight>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/highlights"
        emitAll(
            firestore.collection("users").document(userId).collection("highlights")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudHighlight::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudBookmarks(userId: String): Flow<List<CloudBookmark>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/bookmarks"
        emitAll(
            firestore.collection("users").document(userId).collection("bookmarks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBookmark::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncNewBook(book: BookEntity): Result<Unit> {
        val docId = sanitizeDocId(book.id)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/books/$docId"
        val safeFormat = book.format.uppercase().let {
            if (it in setOf("EPUB", "PDF", "MOBI", "TXT", "WEB")) it else "TXT"
        }
        val safeTitle = book.title.take(240).ifBlank { "Livro sem título" }
        val safeAuthor = book.author.take(160)
        val safeTotalChapters = book.totalChapters.coerceIn(1, 2000)
        val safeChapterIndex = book.currentChapterIndex.coerceAtLeast(0)
        val safeCharOffset = book.currentCharOffset.coerceAtLeast(0)
        val safeProgress = book.progressPercent.coerceIn(0.0, 1.0)
        val safeCoverHex = book.coverColorHex.take(16).ifBlank { "#1B2238" }
        val safeSourceUrl = book.sourceUrl?.take(1000)
        val safeCollectionTag = book.collectionTag.take(60).ifBlank { "Todos" }

        return executeSdkOrRest(
            operationType = OperationType.WRITE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("books").document(docId)
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "title" to safeTitle,
                    "author" to safeAuthor,
                    "format" to safeFormat,
                    "totalChapters" to safeTotalChapters,
                    "currentChapterIndex" to safeChapterIndex,
                    "currentCharOffset" to safeCharOffset,
                    "progressPercent" to safeProgress,
                    "coverColorHex" to safeCoverHex,
                    "sourceUrl" to safeSourceUrl,
                    "collectionTag" to safeCollectionTag,
                    "lastReadAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                val updatePayload = mapOf<String, Any>(
                    "currentChapterIndex" to safeChapterIndex,
                    "currentCharOffset" to safeCharOffset,
                    "progressPercent" to safeProgress,
                    "collectionTag" to safeCollectionTag,
                    "lastReadAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertWithoutOfflineGet(docRef, payload, updatePayload)
            },
            restBlock = { rest, token ->
                val createFields = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "title" to safeTitle,
                    "author" to safeAuthor,
                    "format" to safeFormat,
                    "totalChapters" to safeTotalChapters,
                    "currentChapterIndex" to safeChapterIndex,
                    "currentCharOffset" to safeCharOffset,
                    "progressPercent" to safeProgress,
                    "coverColorHex" to safeCoverHex,
                    "sourceUrl" to safeSourceUrl,
                    "collectionTag" to safeCollectionTag
                )
                val updateFields = linkedMapOf<String, Any?>(
                    "currentChapterIndex" to safeChapterIndex,
                    "currentCharOffset" to safeCharOffset,
                    "progressPercent" to safeProgress,
                    "collectionTag" to safeCollectionTag
                )
                rest.upsertDocument(
                    userId = uid,
                    collection = "books",
                    docId = docId,
                    createFields = createFields,
                    updateFields = updateFields,
                    updateMaskPaths = updateFields.keys.toList(),
                    createServerTimestamps = listOf("lastReadAt", "createdAt", "updatedAt"),
                    updateServerTimestamps = listOf("lastReadAt", "updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun updateReadingProgress(
        bookId: String,
        chapterIndex: Int,
        charOffset: Int,
        progressPercent: Double
    ): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/books/$docId"
        val safeChapterIndex = chapterIndex.coerceAtLeast(0)
        val safeCharOffset = charOffset.coerceAtLeast(0)
        val safeProgress = progressPercent.coerceIn(0.0, 1.0)
        return executeSdkOrRest(
            operationType = OperationType.UPDATE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("books").document(docId)
                docRef.update(
                    mapOf(
                        "currentChapterIndex" to safeChapterIndex,
                        "currentCharOffset" to safeCharOffset,
                        "progressPercent" to safeProgress,
                        "lastReadAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            },
            restBlock = { rest, token ->
                val updateFields = linkedMapOf<String, Any?>(
                    "currentChapterIndex" to safeChapterIndex,
                    "currentCharOffset" to safeCharOffset,
                    "progressPercent" to safeProgress
                )
                rest.updateDocument(
                    userId = uid,
                    collection = "books",
                    docId = docId,
                    updateFields = updateFields,
                    updateMaskPaths = updateFields.keys.toList(),
                    updateServerTimestamps = listOf("lastReadAt", "updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun updateBookCollection(bookId: String, collectionTag: String): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/books/$docId"
        val safeTag = collectionTag.take(60).ifBlank { "Todos" }
        return executeSdkOrRest(
            operationType = OperationType.UPDATE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("books").document(docId)
                docRef.update(
                    mapOf(
                        "collectionTag" to safeTag,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            },
            restBlock = { rest, token ->
                rest.updateDocument(
                    userId = uid,
                    collection = "books",
                    docId = docId,
                    updateFields = mapOf("collectionTag" to safeTag),
                    updateMaskPaths = listOf("collectionTag"),
                    updateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun updateBookDetails(
        bookId: String,
        title: String,
        author: String,
        collectionTag: String,
        coverColorHex: String
    ): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/books/$docId"
        val safeTitle = title.take(240).ifBlank { "Livro sem título" }
        val safeAuthor = author.take(160)
        val safeTag = collectionTag.take(60).ifBlank { "Todos" }
        val safeCover = coverColorHex.take(16).ifBlank { "#1B2238" }
        return executeSdkOrRest(
            operationType = OperationType.UPDATE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("books").document(docId)
                docRef.update(
                    mapOf(
                        "title" to safeTitle,
                        "author" to safeAuthor,
                        "collectionTag" to safeTag,
                        "coverColorHex" to safeCover,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            },
            restBlock = { rest, token ->
                val updateFields = linkedMapOf<String, Any?>(
                    "title" to safeTitle,
                    "author" to safeAuthor,
                    "collectionTag" to safeTag,
                    "coverColorHex" to safeCover
                )
                rest.updateDocument(
                    userId = uid,
                    collection = "books",
                    docId = docId,
                    updateFields = updateFields,
                    updateMaskPaths = updateFields.keys.toList(),
                    updateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun deleteBook(bookId: String): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/books/$docId"
        return executeSdkOrRest(
            operationType = OperationType.DELETE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("books").document(docId)
                docRef.delete().await()
            },
            restBlock = { rest, token -> rest.deleteDocument(uid, "books", docId, token) }
        )
    }

    suspend fun saveHighlight(highlight: HighlightEntity): Result<Unit> {
        val docId = sanitizeDocId(highlight.id)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/highlights/$docId"
        val start = highlight.startOffset.coerceAtLeast(0)
        val end = highlight.endOffset.coerceAtLeast(start)
        val safeColor = highlight.colorKey.trim().uppercase().let { raw ->
            if (raw.matches(Regex("^[A-Z0-9_]{1,32}$"))) raw else "AMBER"
        }
        val safeBookId = sanitizeDocId(highlight.bookId)
        val safeBookTitle = highlight.bookTitle.take(240).ifBlank { "Livro" }
        val safeChapterIndex = highlight.chapterIndex.coerceAtLeast(0)
        val safeChapterTitle = highlight.chapterTitle.take(240)
        val safeSelectedText = highlight.selectedText.take(2000).ifBlank { "..." }
        val safeNoteText = highlight.noteText.take(4000)
        return executeSdkOrRest(
            operationType = OperationType.CREATE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("highlights").document(docId)
                val payload = mapOf(
                    "userId" to uid,
                    "bookId" to safeBookId,
                    "bookTitle" to safeBookTitle,
                    "chapterIndex" to safeChapterIndex,
                    "chapterTitle" to safeChapterTitle,
                    "startOffset" to start,
                    "endOffset" to end,
                    "selectedText" to safeSelectedText,
                    "noteText" to safeNoteText,
                    "colorKey" to safeColor,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            },
            restBlock = { rest, token ->
                val createFields = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to safeBookId,
                    "bookTitle" to safeBookTitle,
                    "chapterIndex" to safeChapterIndex,
                    "chapterTitle" to safeChapterTitle,
                    "startOffset" to start,
                    "endOffset" to end,
                    "selectedText" to safeSelectedText,
                    "noteText" to safeNoteText,
                    "colorKey" to safeColor
                )
                val fallbackUpdate = linkedMapOf<String, Any?>(
                    "noteText" to safeNoteText,
                    "colorKey" to safeColor
                )
                rest.createOrUpdateDocument(
                    userId = uid,
                    collection = "highlights",
                    docId = docId,
                    createFields = createFields,
                    createServerTimestamps = listOf("createdAt", "updatedAt"),
                    fallbackUpdateFields = fallbackUpdate,
                    fallbackUpdateMaskPaths = fallbackUpdate.keys.toList(),
                    fallbackUpdateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun updateHighlight(
        highlightId: String,
        noteText: String,
        colorKey: String,
        startOffset: Int? = null,
        endOffset: Int? = null,
        selectedText: String? = null
    ): Result<Unit> {
        val docId = sanitizeDocId(highlightId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/highlights/$docId"
        val safeColor = colorKey.trim().uppercase().let { raw ->
            if (raw.matches(Regex("^[A-Z0-9_]{1,32}$"))) raw else "AMBER"
        }
        val safeNoteText = noteText.take(4000)
        return executeSdkOrRest(
            operationType = OperationType.UPDATE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("highlights").document(docId)
                val payload = mutableMapOf<String, Any>(
                    "noteText" to safeNoteText,
                    "colorKey" to safeColor,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (startOffset != null && endOffset != null) {
                    val safeStart = startOffset.coerceAtLeast(0)
                    val safeEnd = endOffset.coerceAtLeast(safeStart)
                    payload["startOffset"] = safeStart
                    payload["endOffset"] = safeEnd
                }
                if (selectedText != null) {
                    payload["selectedText"] = selectedText.take(2000).ifBlank { "..." }
                }
                docRef.update(payload).await()
            },
            restBlock = { rest, token ->
                val updateFields = linkedMapOf<String, Any?>(
                    "noteText" to safeNoteText,
                    "colorKey" to safeColor
                )
                rest.updateDocument(
                    userId = uid,
                    collection = "highlights",
                    docId = docId,
                    updateFields = updateFields,
                    updateMaskPaths = updateFields.keys.toList(),
                    updateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun deleteHighlight(highlightId: String): Result<Unit> {
        val docId = sanitizeDocId(highlightId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/highlights/$docId"
        return executeSdkOrRest(
            operationType = OperationType.DELETE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("highlights").document(docId)
                docRef.delete().await()
            },
            restBlock = { rest, token -> rest.deleteDocument(uid, "highlights", docId, token) }
        )
    }

    suspend fun saveBookmark(bookmark: BookmarkEntity): Result<Unit> {
        val docId = sanitizeDocId(bookmark.id)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/bookmarks/$docId"
        val safeBookId = sanitizeDocId(bookmark.bookId)
        val safeChapterIndex = bookmark.chapterIndex.coerceAtLeast(0)
        val safeCharOffset = bookmark.charOffset.coerceAtLeast(0)
        val safeTitle = bookmark.title.take(200).ifBlank { "Marcação" }
        val safeSnippet = bookmark.snippet.take(600)
        val safeSmart = bookmark.smart
        return executeSdkOrRest(
            operationType = OperationType.CREATE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("bookmarks").document(docId)
                val payload = mapOf(
                    "userId" to uid,
                    "bookId" to safeBookId,
                    "chapterIndex" to safeChapterIndex,
                    "charOffset" to safeCharOffset,
                    "title" to safeTitle,
                    "snippet" to safeSnippet,
                    "smart" to safeSmart,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            },
            restBlock = { rest, token ->
                val createFields = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to safeBookId,
                    "chapterIndex" to safeChapterIndex,
                    "charOffset" to safeCharOffset,
                    "title" to safeTitle,
                    "snippet" to safeSnippet,
                    "smart" to safeSmart
                )
                val fallbackUpdate = linkedMapOf<String, Any?>(
                    "title" to safeTitle,
                    "snippet" to safeSnippet
                )
                rest.createOrUpdateDocument(
                    userId = uid,
                    collection = "bookmarks",
                    docId = docId,
                    createFields = createFields,
                    createServerTimestamps = listOf("createdAt", "updatedAt"),
                    fallbackUpdateFields = fallbackUpdate,
                    fallbackUpdateMaskPaths = fallbackUpdate.keys.toList(),
                    fallbackUpdateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun deleteBookmark(bookmarkId: String): Result<Unit> {
        val docId = sanitizeDocId(bookmarkId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/bookmarks/$docId"
        return executeSdkOrRest(
            operationType = OperationType.DELETE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("bookmarks").document(docId)
                docRef.delete().await()
            },
            restBlock = { rest, token -> rest.deleteDocument(uid, "bookmarks", docId, token) }
        )
    }

    // --- Reading Sessions, Book Meta & Reminders Sync ---

    fun observeCloudReadingSessions(userId: String): Flow<List<CloudReadingSession>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/reading_sessions"
        emitAll(
            firestore.collection("users").document(userId).collection("reading_sessions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudReadingSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveReadingSession(session: com.example.data.local.ReadingSessionEntity): Result<Unit> {
        val docId = sanitizeDocId(session.id)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/reading_sessions/$docId"
        val safeMode = if (session.mode == "AUDIO") "AUDIO" else "READ"
        val safeBookId = sanitizeDocId(session.bookId)
        val safeBookTitle = session.bookTitle.take(240).ifBlank { "Livro" }
        val safeChapterIndex = session.chapterIndex.coerceAtLeast(0)
        val safeChapterTitle = session.chapterTitle.take(240)
        val safeDayKey = session.dayKey.take(10)
        val safeStart = session.startedAtMillis.coerceAtLeast(0L)
        val safeEnd = session.endedAtMillis.coerceAtLeast(safeStart)
        val safeDuration = session.durationSeconds.coerceIn(0, 86400)
        val safeRate = session.speechRate.toDouble().coerceIn(0.5, 3.0)
        val safeChaptersDelta = session.chaptersCompletedDelta.coerceIn(0, 500)
        return executeSdkOrRest(
            operationType = OperationType.WRITE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("reading_sessions").document(docId)
                val payload = mapOf(
                    "userId" to uid,
                    "bookId" to safeBookId,
                    "bookTitle" to safeBookTitle,
                    "chapterIndex" to safeChapterIndex,
                    "chapterTitle" to safeChapterTitle,
                    "mode" to safeMode,
                    "dayKey" to safeDayKey,
                    "startedAtMillis" to safeStart,
                    "endedAtMillis" to safeEnd,
                    "durationSeconds" to safeDuration,
                    "speechRate" to safeRate,
                    "chaptersCompletedDelta" to safeChaptersDelta,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val updatePayload = mapOf<String, Any>(
                    "endedAtMillis" to safeEnd,
                    "durationSeconds" to safeDuration,
                    "speechRate" to safeRate,
                    "chaptersCompletedDelta" to safeChaptersDelta,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertWithoutOfflineGet(docRef, payload, updatePayload)
            },
            restBlock = { rest, token ->
                val createFields = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to safeBookId,
                    "bookTitle" to safeBookTitle,
                    "chapterIndex" to safeChapterIndex,
                    "chapterTitle" to safeChapterTitle,
                    "mode" to safeMode,
                    "dayKey" to safeDayKey,
                    "startedAtMillis" to safeStart,
                    "endedAtMillis" to safeEnd,
                    "durationSeconds" to safeDuration,
                    "speechRate" to safeRate,
                    "chaptersCompletedDelta" to safeChaptersDelta
                )
                val updateFields = linkedMapOf<String, Any?>(
                    "endedAtMillis" to safeEnd,
                    "durationSeconds" to safeDuration,
                    "speechRate" to safeRate,
                    "chaptersCompletedDelta" to safeChaptersDelta
                )
                rest.upsertDocument(
                    userId = uid,
                    collection = "reading_sessions",
                    docId = docId,
                    createFields = createFields,
                    updateFields = updateFields,
                    updateMaskPaths = updateFields.keys.toList(),
                    createServerTimestamps = listOf("createdAt", "updatedAt"),
                    updateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun deleteReadingSession(sessionId: String): Result<Unit> {
        val docId = sanitizeDocId(sessionId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/reading_sessions/$docId"
        return executeSdkOrRest(
            operationType = OperationType.DELETE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("reading_sessions").document(docId)
                docRef.delete().await()
            },
            restBlock = { rest, token -> rest.deleteDocument(uid, "reading_sessions", docId, token) }
        )
    }

    fun observeCloudReadingMeta(userId: String): Flow<List<CloudBookReadingMeta>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/reading_meta"
        emitAll(
            firestore.collection("users").document(userId).collection("reading_meta")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBookReadingMeta::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveBookReadingMeta(meta: com.example.data.local.BookReadingMetaEntity): Result<Unit> {
        val docId = sanitizeDocId(meta.bookId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/reading_meta/$docId"
        val safeStatus = meta.status.uppercase().let {
            if (it in setOf("WANT_TO_READ", "READING", "PAUSED", "COMPLETED")) it else "READING"
        }
        val safeStarted = meta.startedDateKey?.take(10)?.ifBlank { null }
        val safeFinished = meta.finishedDateKey?.take(10)?.ifBlank { null }
        val safeTarget = meta.targetFinishDateKey?.take(10)?.ifBlank { null }
        val safeAvg = meta.avgMinutesPerChapter.coerceIn(3, 180)
        return executeSdkOrRest(
            operationType = OperationType.WRITE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("reading_meta").document(docId)
                val baseFields = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to docId,
                    "status" to safeStatus,
                    "startedDateKey" to safeStarted,
                    "finishedDateKey" to safeFinished,
                    "targetFinishDateKey" to safeTarget,
                    "avgMinutesPerChapter" to safeAvg,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                val updatePayload = mutableMapOf<String, Any>(
                    "status" to safeStatus,
                    "avgMinutesPerChapter" to safeAvg,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                updatePayload["startedDateKey"] = safeStarted ?: FieldValue.delete()
                updatePayload["finishedDateKey"] = safeFinished ?: FieldValue.delete()
                updatePayload["targetFinishDateKey"] = safeTarget ?: FieldValue.delete()
                @Suppress("UNCHECKED_CAST")
                val createPayload = baseFields.filterValues { it != null } as Map<String, Any>
                upsertWithoutOfflineGet(docRef, createPayload, updatePayload)
            },
            restBlock = { rest, token ->
                val createFields = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "bookId" to docId,
                    "status" to safeStatus,
                    "startedDateKey" to safeStarted,
                    "finishedDateKey" to safeFinished,
                    "targetFinishDateKey" to safeTarget,
                    "avgMinutesPerChapter" to safeAvg
                )
                val updateFields = linkedMapOf<String, Any?>(
                    "status" to safeStatus,
                    "startedDateKey" to safeStarted,
                    "finishedDateKey" to safeFinished,
                    "targetFinishDateKey" to safeTarget,
                    "avgMinutesPerChapter" to safeAvg
                )
                rest.upsertDocument(
                    userId = uid,
                    collection = "reading_meta",
                    docId = docId,
                    createFields = createFields,
                    updateFields = updateFields,
                    updateMaskPaths = listOf(
                        "status",
                        "startedDateKey",
                        "finishedDateKey",
                        "targetFinishDateKey",
                        "avgMinutesPerChapter"
                    ),
                    createServerTimestamps = listOf("createdAt", "updatedAt"),
                    updateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    fun observeCloudReadingReminders(userId: String): Flow<List<CloudReadingReminder>> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/reading_reminders"
        emitAll(
            firestore.collection("users").document(userId).collection("reading_reminders")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudReadingReminder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveReadingReminder(reminder: com.example.data.local.ReadingReminderEntity): Result<Unit> {
        val docId = sanitizeDocId(reminder.id)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/reading_reminders/$docId"
        val safeTitle = reminder.title.take(160).ifBlank { "Hora de ler" }
        val safeBookId = reminder.bookId?.let { sanitizeDocId(it) }
        val safeBookTitle = reminder.bookTitle?.take(240)?.ifBlank { null }
        val safeHour = reminder.hour.coerceIn(0, 23)
        val safeMinute = reminder.minute.coerceIn(0, 59)
        val safeDaysMask = reminder.daysMask and 0b1111111
        val safeOneTime = reminder.oneTimeDateKey?.take(10)?.ifBlank { null }
        val safeAutoStart = reminder.autoStartAudio
        val safeEnabled = reminder.enabled
        return executeSdkOrRest(
            operationType = OperationType.WRITE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("reading_reminders").document(docId)
                val baseFields = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "title" to safeTitle,
                    "bookId" to safeBookId,
                    "bookTitle" to safeBookTitle,
                    "hour" to safeHour,
                    "minute" to safeMinute,
                    "daysMask" to safeDaysMask,
                    "oneTimeDateKey" to safeOneTime,
                    "autoStartAudio" to safeAutoStart,
                    "enabled" to safeEnabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                val updatePayload = mutableMapOf<String, Any>(
                    "title" to safeTitle,
                    "hour" to safeHour,
                    "minute" to safeMinute,
                    "daysMask" to safeDaysMask,
                    "autoStartAudio" to safeAutoStart,
                    "enabled" to safeEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                updatePayload["bookId"] = safeBookId ?: FieldValue.delete()
                updatePayload["bookTitle"] = safeBookTitle ?: FieldValue.delete()
                updatePayload["oneTimeDateKey"] = safeOneTime ?: FieldValue.delete()
                @Suppress("UNCHECKED_CAST")
                val createPayload = baseFields.filterValues { it != null } as Map<String, Any>
                upsertWithoutOfflineGet(docRef, createPayload, updatePayload)
            },
            restBlock = { rest, token ->
                val createFields = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "title" to safeTitle,
                    "bookId" to safeBookId,
                    "bookTitle" to safeBookTitle,
                    "hour" to safeHour,
                    "minute" to safeMinute,
                    "daysMask" to safeDaysMask,
                    "oneTimeDateKey" to safeOneTime,
                    "autoStartAudio" to safeAutoStart,
                    "enabled" to safeEnabled
                )
                val updateFields = linkedMapOf<String, Any?>(
                    "title" to safeTitle,
                    "bookId" to safeBookId,
                    "bookTitle" to safeBookTitle,
                    "hour" to safeHour,
                    "minute" to safeMinute,
                    "daysMask" to safeDaysMask,
                    "oneTimeDateKey" to safeOneTime,
                    "autoStartAudio" to safeAutoStart,
                    "enabled" to safeEnabled
                )
                rest.upsertDocument(
                    userId = uid,
                    collection = "reading_reminders",
                    docId = docId,
                    createFields = createFields,
                    updateFields = updateFields,
                    updateMaskPaths = listOf(
                        "title",
                        "bookId",
                        "bookTitle",
                        "hour",
                        "minute",
                        "daysMask",
                        "oneTimeDateKey",
                        "autoStartAudio",
                        "enabled"
                    ),
                    createServerTimestamps = listOf("createdAt", "updatedAt"),
                    updateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun deleteReadingReminder(reminderId: String): Result<Unit> {
        val docId = sanitizeDocId(reminderId)
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val docPath = "users/$uid/reading_reminders/$docId"
        return executeSdkOrRest(
            operationType = OperationType.DELETE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("reading_reminders").document(docId)
                docRef.delete().await()
            },
            restBlock = { rest, token -> rest.deleteDocument(uid, "reading_reminders", docId, token) }
        )
    }

    // --- App Settings Sync (excludes API keys & device-local credentials) ---

    fun observeCloudAppSettings(userId: String): Flow<CloudAppSettings?> = flow {
        val firestore = db
        if (userId.isBlank() || firestore == null) {
            emit(null)
            return@flow
        }
        val path = "users/$userId/app_settings/default"
        emitAll(
            firestore.collection("users").document(userId).collection("app_settings").document("default")
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        CloudAppSettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth?.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveAppSettings(
        payloadJson: String,
        schemaVersion: Int = 1,
        clientUpdatedAtMillis: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Usuário precisa estar conectado com o Google para sincronizar."))
        val safeJson = payloadJson.trim()
        if (safeJson.length !in 2..65536) {
            return Result.failure(IllegalArgumentException("Tamanho de definições inválido para sincronização."))
        }
        val safeSchema = schemaVersion.coerceIn(1, 10)
        val safeTs = clientUpdatedAtMillis.coerceAtLeast(0L)
        val docPath = "users/$uid/app_settings/default"
        return executeSdkOrRest(
            operationType = OperationType.WRITE,
            docPath = docPath,
            userId = uid,
            sdkBlock = {
                val docRef = requireDb().collection("users").document(uid).collection("app_settings").document("default")
                val payload = mapOf(
                    "userId" to uid,
                    "payloadJson" to safeJson,
                    "schemaVersion" to safeSchema,
                    "clientUpdatedAtMillis" to safeTs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val updatePayload = mapOf<String, Any>(
                    "payloadJson" to safeJson,
                    "schemaVersion" to safeSchema,
                    "clientUpdatedAtMillis" to safeTs,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertWithoutOfflineGet(docRef, payload, updatePayload)
            },
            restBlock = { rest, token ->
                val createFields = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "payloadJson" to safeJson,
                    "schemaVersion" to safeSchema,
                    "clientUpdatedAtMillis" to safeTs
                )
                val updateFields = linkedMapOf<String, Any?>(
                    "payloadJson" to safeJson,
                    "schemaVersion" to safeSchema,
                    "clientUpdatedAtMillis" to safeTs
                )
                rest.upsertDocument(
                    userId = uid,
                    collection = "app_settings",
                    docId = "default",
                    createFields = createFields,
                    updateFields = updateFields,
                    updateMaskPaths = listOf(
                        "payloadJson",
                        "schemaVersion",
                        "clientUpdatedAtMillis"
                    ),
                    createServerTimestamps = listOf("createdAt", "updatedAt"),
                    updateServerTimestamps = listOf("updatedAt"),
                    idToken = token
                )
            }
        )
    }

    suspend fun reauthenticateWithGoogle(idToken: String): Result<Unit> {
        val user = auth?.currentUser
            ?: return Result.failure(IllegalStateException("Nenhuma conta Google conectada no momento."))
        return try {
            user.reauthenticate(GoogleAuthProvider.getCredential(idToken, null)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteUserCloudDataAndAccount(): DeleteAccountResult {
        val user = auth?.currentUser
            ?: return DeleteAccountResult.Failure("Nenhuma conta Google conectada no momento.")
        val uid = user.uid

        // Attempt cloud data cleanup as best-effort so an offline Firestore channel
        // never blocks or stalls the user from deleting their Firebase Auth account.
        val subcollections = listOf(
            "books",
            "highlights",
            "bookmarks",
            "reading_sessions",
            "reading_meta",
            "reading_reminders",
            "app_settings"
        )
        var cloudReachable = false
        val firestore = db
        if (firestore != null && !isUsingRestFallback) {
            ensureNetworkOnline()
            val userDoc = firestore.collection("users").document(uid)
            cloudReachable = true
            for (col in subcollections) {
                if (!cloudReachable) break
                try {
                    val snap = withTimeoutOrNull(4_500L) {
                        userDoc.collection(col).get(Source.SERVER).await()
                    }
                    if (snap == null) {
                        cloudReachable = false
                        break
                    }
                    val docs = snap.documents
                    for (chunk in docs.chunked(400)) {
                        val batch = firestore.batch()
                        chunk.forEach { d -> batch.delete(d.reference) }
                        val committed = withTimeoutOrNull(4_500L) {
                            batch.commit().await()
                            true
                        }
                        if (committed != true) {
                            cloudReachable = false
                            break
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.DELETE, "users/$uid/$col")
                    if (shouldTryRestFallback(e)) {
                        cloudReachable = false
                    }
                }
            }
            if (cloudReachable) {
                runCatching {
                    withTimeoutOrNull(4_000L) { userDoc.delete().await() }
                }
            }
        }
        // If gRPC stalled or timed out, finish deleting cloud records via HTTPS/1.1 REST.
        if (!cloudReachable && restFallback != null) {
            val restRes = withRestAuth(uid) { rest, token ->
                rest.deleteUserSubcollections(uid, subcollections, token)
            }
            if (restRes.isFailure) {
                restRes.exceptionOrNull()?.let {
                    handleFirestoreError(it, OperationType.DELETE, "users/$uid")
                }
            } else {
                markRestPreferred()
            }
        }

        return try {
            user.delete().await()
            DeleteAccountResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isRecentLogin = e is FirebaseAuthRecentLoginRequiredException ||
                generateSequence<Throwable>(e) { it.cause }
                    .any { it is FirebaseAuthRecentLoginRequiredException }
            if (isRecentLogin) {
                DeleteAccountResult.RequiresRecentLogin
            } else {
                DeleteAccountResult.Failure(
                    message = e.localizedMessage ?: "Não foi possível eliminar a conta Google.",
                    cause = e
                )
            }
        }
    }
}

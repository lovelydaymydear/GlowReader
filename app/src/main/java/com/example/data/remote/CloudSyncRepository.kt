package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.HighlightEntity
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

sealed class DeleteAccountResult {
    data object Success : DeleteAccountResult()
    data object RequiresRecentLogin : DeleteAccountResult()
    data class Failure(val message: String, val cause: Throwable? = null) : DeleteAccountResult()
}

internal fun friendlyFirestoreSyncMessage(error: Throwable?): String {
    if (error == null) return "Falha temporária ao sincronizar com a nuvem."
    val fsErr = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    val rawMsg = (fsErr?.message ?: error.localizedMessage ?: error.message).orEmpty().lowercase()
    return when {
        fsErr?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
            rawMsg.contains("client is offline") ||
            rawMsg.contains("offline") ||
            rawMsg.contains("unable to resolve host") ||
            rawMsg.contains("unavailable") ->
            "Não foi possível ligar ao servidor da nuvem agora (o cliente ficou offline). Os seus dados locais estão guardados; tente novamente em instantes."
        fsErr?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
            rawMsg.contains("deadline") ||
            rawMsg.contains("timeout") ->
            "O servidor da nuvem demorou demasiado a responder. Tente novamente em instantes."
        fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
            rawMsg.contains("permission_denied") ||
            rawMsg.contains("insufficient permissions") ->
            "Sem permissão para sincronizar esta conta na nuvem. Saia e entre novamente com o Google."
        fsErr?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
            rawMsg.contains("unauthenticated") ->
            "Sessão expirada. Entre novamente com o Google para sincronizar."
        fsErr?.code == FirebaseFirestoreException.Code.NOT_FOUND ->
            "Base de dados na nuvem temporariamente indisponível."
        else -> fsErr?.localizedMessage ?: error.localizedMessage ?: "Falha temporária ao sincronizar com a nuvem."
    }
}

class CloudSyncRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull()
) {
    constructor(context: Context) : this(
        runCatching {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        }.getOrNull()
    )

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

    suspend fun ensureNetworkOnline() {
        val firestore = db ?: return
        runCatching {
            withTimeoutOrNull(4_000L) {
                firestore.enableNetwork().await()
            }
        }
    }

    suspend fun pingCloudConnection(userId: String): Result<Unit> {
        val firestore = db
            ?: return Result.failure(IllegalStateException("Sincronização em nuvem indisponível neste dispositivo."))
        if (userId.isBlank()) {
            return Result.failure(IllegalStateException("Conecte sua conta Google para sincronizar."))
        }
        val path = "users/$userId/books"
        ensureNetworkOnline()
        return try {
            val completed = withTimeoutOrNull(8_000L) {
                firestore.collection("users").document(userId).collection("books")
                    .limit(1)
                    .get(Source.SERVER)
                    .await()
                true
            }
            if (completed == true) {
                Result.success(Unit)
            } else {
                Result.failure(
                    IllegalStateException(
                        "O servidor da nuvem demorou demasiado a responder. Tente novamente em instantes."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/books/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("books").document(docId)
            docPath = docRef.path

            val safeFormat = book.format.uppercase().let {
                if (it in setOf("EPUB", "PDF", "MOBI", "TXT", "WEB")) it else "TXT"
            }
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "title" to book.title.take(240).ifBlank { "Livro sem título" },
                "author" to book.author.take(160),
                "format" to safeFormat,
                "totalChapters" to book.totalChapters.coerceIn(1, 2000),
                "currentChapterIndex" to book.currentChapterIndex.coerceAtLeast(0),
                "currentCharOffset" to book.currentCharOffset.coerceAtLeast(0),
                "progressPercent" to book.progressPercent.coerceIn(0.0, 1.0),
                "coverColorHex" to book.coverColorHex.take(16).ifBlank { "#1B2238" },
                "sourceUrl" to book.sourceUrl?.take(1000),
                "collectionTag" to book.collectionTag.take(60).ifBlank { "Todos" },
                "lastReadAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            val updatePayload = mapOf<String, Any>(
                "currentChapterIndex" to book.currentChapterIndex.coerceAtLeast(0),
                "currentCharOffset" to book.currentCharOffset.coerceAtLeast(0),
                "progressPercent" to book.progressPercent.coerceIn(0.0, 1.0),
                "collectionTag" to book.collectionTag.take(60).ifBlank { "Todos" },
                "lastReadAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            upsertWithoutOfflineGet(docRef, payload, updatePayload)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateReadingProgress(
        bookId: String,
        chapterIndex: Int,
        charOffset: Int,
        progressPercent: Double
    ): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/books/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("books").document(docId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "currentChapterIndex" to chapterIndex.coerceAtLeast(0),
                    "currentCharOffset" to charOffset.coerceAtLeast(0),
                    "progressPercent" to progressPercent.coerceIn(0.0, 1.0),
                    "lastReadAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBookCollection(bookId: String, collectionTag: String): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/books/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("books").document(docId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "collectionTag" to collectionTag.take(60).ifBlank { "Todos" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBookDetails(
        bookId: String,
        title: String,
        author: String,
        collectionTag: String,
        coverColorHex: String
    ): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/books/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("books").document(docId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "title" to title.take(240).ifBlank { "Livro sem título" },
                    "author" to author.take(160),
                    "collectionTag" to collectionTag.take(60).ifBlank { "Todos" },
                    "coverColorHex" to coverColorHex.take(16).ifBlank { "#1B2238" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBook(bookId: String): Result<Unit> {
        val docId = sanitizeDocId(bookId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/books/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("books").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveHighlight(highlight: HighlightEntity): Result<Unit> {
        val docId = sanitizeDocId(highlight.id)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/highlights/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("highlights").document(docId)
            docPath = docRef.path
            val start = highlight.startOffset.coerceAtLeast(0)
            val end = highlight.endOffset.coerceAtLeast(start)
            val safeColor = highlight.colorKey.trim().uppercase().let { raw ->
                if (raw.matches(Regex("^[A-Z0-9_]{1,32}$"))) raw else "AMBER"
            }
            val payload = mapOf(
                "userId" to uid,
                "bookId" to sanitizeDocId(highlight.bookId),
                "bookTitle" to highlight.bookTitle.take(240).ifBlank { "Livro" },
                "chapterIndex" to highlight.chapterIndex.coerceAtLeast(0),
                "chapterTitle" to highlight.chapterTitle.take(240),
                "startOffset" to start,
                "endOffset" to end,
                "selectedText" to highlight.selectedText.take(2000).ifBlank { "..." },
                "noteText" to highlight.noteText.take(4000),
                "colorKey" to safeColor,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/highlights/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("highlights").document(docId)
            docPath = docRef.path
            val safeColor = colorKey.trim().uppercase().let { raw ->
                if (raw.matches(Regex("^[A-Z0-9_]{1,32}$"))) raw else "AMBER"
            }
            val payload = mutableMapOf<String, Any>(
                "noteText" to noteText.take(4000),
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteHighlight(highlightId: String): Result<Unit> {
        val docId = sanitizeDocId(highlightId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/highlights/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("highlights").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveBookmark(bookmark: BookmarkEntity): Result<Unit> {
        val docId = sanitizeDocId(bookmark.id)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/bookmarks/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("bookmarks").document(docId)
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "bookId" to sanitizeDocId(bookmark.bookId),
                "chapterIndex" to bookmark.chapterIndex.coerceAtLeast(0),
                "charOffset" to bookmark.charOffset.coerceAtLeast(0),
                "title" to bookmark.title.take(200).ifBlank { "Marcação" },
                "snippet" to bookmark.snippet.take(600),
                "smart" to bookmark.smart,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBookmark(bookmarkId: String): Result<Unit> {
        val docId = sanitizeDocId(bookmarkId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/bookmarks/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("bookmarks").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/reading_sessions/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("reading_sessions").document(docId)
            docPath = docRef.path
            val safeMode = if (session.mode == "AUDIO") "AUDIO" else "READ"
            val payload = mapOf(
                "userId" to uid,
                "bookId" to sanitizeDocId(session.bookId),
                "bookTitle" to session.bookTitle.take(240).ifBlank { "Livro" },
                "chapterIndex" to session.chapterIndex.coerceAtLeast(0),
                "chapterTitle" to session.chapterTitle.take(240),
                "mode" to safeMode,
                "dayKey" to session.dayKey.take(10),
                "startedAtMillis" to session.startedAtMillis.coerceAtLeast(0L),
                "endedAtMillis" to session.endedAtMillis.coerceAtLeast(session.startedAtMillis.coerceAtLeast(0L)),
                "durationSeconds" to session.durationSeconds.coerceIn(0, 86400),
                "speechRate" to session.speechRate.toDouble().coerceIn(0.5, 3.0),
                "chaptersCompletedDelta" to session.chaptersCompletedDelta.coerceIn(0, 500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val updatePayload = mapOf<String, Any>(
                "endedAtMillis" to session.endedAtMillis.coerceAtLeast(session.startedAtMillis.coerceAtLeast(0L)),
                "durationSeconds" to session.durationSeconds.coerceIn(0, 86400),
                "speechRate" to session.speechRate.toDouble().coerceIn(0.5, 3.0),
                "chaptersCompletedDelta" to session.chaptersCompletedDelta.coerceIn(0, 500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            upsertWithoutOfflineGet(docRef, payload, updatePayload)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReadingSession(sessionId: String): Result<Unit> {
        val docId = sanitizeDocId(sessionId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/reading_sessions/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("reading_sessions").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/reading_meta/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("reading_meta").document(docId)
            docPath = docRef.path
            val safeStatus = meta.status.uppercase().let {
                if (it in setOf("WANT_TO_READ", "READING", "PAUSED", "COMPLETED")) it else "READING"
            }
            val baseFields = mutableMapOf<String, Any?>(
                "userId" to uid,
                "bookId" to docId,
                "status" to safeStatus,
                "startedDateKey" to meta.startedDateKey?.take(10)?.ifBlank { null },
                "finishedDateKey" to meta.finishedDateKey?.take(10)?.ifBlank { null },
                "targetFinishDateKey" to meta.targetFinishDateKey?.take(10)?.ifBlank { null },
                "avgMinutesPerChapter" to meta.avgMinutesPerChapter.coerceIn(3, 180),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val updatePayload = mutableMapOf<String, Any>(
                "status" to safeStatus,
                "avgMinutesPerChapter" to meta.avgMinutesPerChapter.coerceIn(3, 180),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            updatePayload["startedDateKey"] = meta.startedDateKey?.take(10)?.ifBlank { null } ?: FieldValue.delete()
            updatePayload["finishedDateKey"] = meta.finishedDateKey?.take(10)?.ifBlank { null } ?: FieldValue.delete()
            updatePayload["targetFinishDateKey"] = meta.targetFinishDateKey?.take(10)?.ifBlank { null } ?: FieldValue.delete()
            baseFields["createdAt"] = FieldValue.serverTimestamp()
            @Suppress("UNCHECKED_CAST")
            val createPayload = baseFields.filterValues { it != null } as Map<String, Any>
            upsertWithoutOfflineGet(docRef, createPayload, updatePayload)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/reading_reminders/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("reading_reminders").document(docId)
            docPath = docRef.path
            val baseFields = mutableMapOf<String, Any?>(
                "userId" to uid,
                "title" to reminder.title.take(160).ifBlank { "Hora de ler" },
                "bookId" to reminder.bookId?.let { sanitizeDocId(it) },
                "bookTitle" to reminder.bookTitle?.take(240)?.ifBlank { null },
                "hour" to reminder.hour.coerceIn(0, 23),
                "minute" to reminder.minute.coerceIn(0, 59),
                "daysMask" to (reminder.daysMask and 0b1111111),
                "oneTimeDateKey" to reminder.oneTimeDateKey?.take(10)?.ifBlank { null },
                "autoStartAudio" to reminder.autoStartAudio,
                "enabled" to reminder.enabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val updatePayload = mutableMapOf<String, Any>(
                "title" to reminder.title.take(160).ifBlank { "Hora de ler" },
                "hour" to reminder.hour.coerceIn(0, 23),
                "minute" to reminder.minute.coerceIn(0, 59),
                "daysMask" to (reminder.daysMask and 0b1111111),
                "autoStartAudio" to reminder.autoStartAudio,
                "enabled" to reminder.enabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            updatePayload["bookId"] = reminder.bookId?.let { sanitizeDocId(it) } ?: FieldValue.delete()
            updatePayload["bookTitle"] = reminder.bookTitle?.take(240)?.ifBlank { null } ?: FieldValue.delete()
            updatePayload["oneTimeDateKey"] = reminder.oneTimeDateKey?.take(10)?.ifBlank { null } ?: FieldValue.delete()
            baseFields["createdAt"] = FieldValue.serverTimestamp()
            @Suppress("UNCHECKED_CAST")
            val createPayload = baseFields.filterValues { it != null } as Map<String, Any>
            upsertWithoutOfflineGet(docRef, createPayload, updatePayload)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReadingReminder(reminderId: String): Result<Unit> {
        val docId = sanitizeDocId(reminderId)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/reading_reminders/$docId"
        return try {
            val firestore = requireDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid).collection("reading_reminders").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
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
        val firestore = db
        if (firestore != null) {
            ensureNetworkOnline()
            val userDoc = firestore.collection("users").document(uid)
            val subcollections = listOf(
                "books",
                "highlights",
                "bookmarks",
                "reading_sessions",
                "reading_meta",
                "reading_reminders"
            )
            var cloudReachable = true
            for (col in subcollections) {
                if (!cloudReachable) break
                try {
                    val snap = withTimeoutOrNull(5_000L) {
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
                        val committed = withTimeoutOrNull(5_000L) {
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
                    val fsErr = generateSequence<Throwable>(e) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                        fsErr?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
                    ) {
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

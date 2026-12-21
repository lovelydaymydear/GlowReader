package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.HighlightEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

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

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "currentChapterIndex" to book.currentChapterIndex.coerceAtLeast(0),
                        "currentCharOffset" to book.currentCharOffset.coerceAtLeast(0),
                        "progressPercent" to book.progressPercent.coerceIn(0.0, 1.0),
                        "collectionTag" to book.collectionTag.take(60).ifBlank { "Todos" },
                        "lastReadAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(payload).await()
            }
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

    suspend fun deleteUserCloudDataAndAccount(): Result<Unit> {
        val user = auth?.currentUser
            ?: return Result.failure(IllegalStateException("Nenhuma conta Google conectada no momento."))
        val uid = user.uid
        return try {
            val firestore = db
            if (firestore != null) {
                val userDoc = firestore.collection("users").document(uid)
                val subcollections = listOf("books", "highlights", "bookmarks")
                for (col in subcollections) {
                    val snap = userDoc.collection(col).get().await()
                    val docs = snap.documents
                    for (chunk in docs.chunked(400)) {
                        val batch = firestore.batch()
                        chunk.forEach { d -> batch.delete(d.reference) }
                        batch.commit().await()
                    }
                }
                runCatching { userDoc.delete().await() }
            }
            user.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isRecentLogin = e is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException ||
                generateSequence<Throwable>(e) { it.cause }
                    .any { it is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException }
            if (isRecentLogin) {
                Result.failure(
                    IllegalStateException(
                        "Por segurança, saia e entre novamente com o Google antes de eliminar sua conta."
                    )
                )
            } else {
                Result.failure(e)
            }
        }
    }
}

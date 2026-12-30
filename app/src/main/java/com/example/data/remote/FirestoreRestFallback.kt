package com.example.data.remote

import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class FirestoreRestException(
    val httpCode: Int,
    val grpcStatus: String?,
    override val message: String,
    val reason: String? = null,
    val detailSummary: String? = null
) : IOException(message)

internal data class RestFirestoreDoc(
    val id: String,
    val fields: JSONObject
)

/**
 * Lightweight HTTPS/1.1 Firestore REST v1 client used automatically when the
 * Firestore Android SDK's gRPC/HTTP2 channel stalls or times out (for example,
 * behind strict 4G carrier NAT/middleboxes or after idle socket backoff).
 *
 * Every request authenticates with the user's real Firebase Auth ID token so
 * server-side `firestore.rules` are enforced identically to the SDK.
 */
internal class FirestoreRestFallback(
    val projectId: String,
    val databaseId: String,
    private val client: OkHttpClient = defaultHttpClient()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val baseDocumentsUrl: String =
        "https://firestore.googleapis.com/v1/projects/${enc(projectId)}/databases/${enc(databaseId)}/documents"
    private val commitUrl: String = "$baseDocumentsUrl:commit"
    private val documentNamePrefix: String =
        "projects/$projectId/databases/$databaseId/documents"

    fun docName(userId: String, collection: String, docId: String): String =
        "$documentNamePrefix/users/$userId/$collection/$docId"

    suspend fun ping(userId: String, idToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        val url = "$baseDocumentsUrl/users/${enc(userId)}/books?pageSize=1"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $idToken")
            .get()
            .build()
        executeJsonRequest(req).map { Unit }
    }

    suspend fun listDocuments(
        userId: String,
        collection: String,
        idToken: String,
        maxPages: Int = 25
    ): Result<List<RestFirestoreDoc>> = withContext(Dispatchers.IO) {
        val results = mutableListOf<RestFirestoreDoc>()
        var pageToken: String? = null
        var pagesFetched = 0
        do {
            val tokenQuery = if (!pageToken.isNullOrBlank()) "&pageToken=${enc(pageToken)}" else ""
            val url = "$baseDocumentsUrl/users/${enc(userId)}/$collection?pageSize=100$tokenQuery"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $idToken")
                .get()
                .build()
            val res = executeJsonRequest(req)
            if (res.isFailure) return@withContext Result.failure(res.exceptionOrNull()!!)
            val body = res.getOrThrow()
            val docs = body.optJSONArray("documents")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val obj = docs.optJSONObject(i) ?: continue
                    val id = obj.optString("name").substringAfterLast('/')
                    if (id.isBlank()) continue
                    results.add(RestFirestoreDoc(id = id, fields = obj.optJSONObject("fields") ?: JSONObject()))
                }
            }
            pageToken = body.optString("nextPageToken").takeIf { it.isNotBlank() }
            pagesFetched++
        } while (pageToken != null && pagesFetched < maxPages)
        Result.success(results)
    }

    suspend fun documentExists(
        userId: String,
        collection: String,
        docId: String,
        idToken: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val url = "$baseDocumentsUrl/users/${enc(userId)}/$collection/${enc(docId)}"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $idToken")
            .get()
            .build()
        val res = executeJsonRequest(req)
        if (res.isSuccess) {
            Result.success(true)
        } else {
            val err = res.exceptionOrNull()
            if (isNotFoundError(err)) {
                Result.success(false)
            } else {
                Result.failure(err ?: IOException("Falha ao verificar documento na nuvem."))
            }
        }
    }

    suspend fun upsertDocument(
        userId: String,
        collection: String,
        docId: String,
        createFields: Map<String, Any?>,
        updateFields: Map<String, Any?>,
        updateMaskPaths: List<String>,
        createServerTimestamps: List<String>,
        updateServerTimestamps: List<String>,
        idToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val existsRes = documentExists(userId, collection, docId, idToken)
        if (existsRes.isFailure) return@withContext Result.failure(existsRes.exceptionOrNull()!!)

        val name = docName(userId, collection, docId)
        val createWrite = buildCreateWrite(
            name = name,
            fields = createFields,
            serverTimestamps = createServerTimestamps
        )
        val updateWrite = buildUpdateWrite(
            name = name,
            fields = updateFields,
            maskPaths = updateMaskPaths,
            serverTimestamps = updateServerTimestamps,
            mustExist = true
        )

        if (existsRes.getOrThrow()) {
            val updateRes = commitWrites(listOf(updateWrite), idToken)
            if (updateRes.isSuccess) return@withContext updateRes
            val err = updateRes.exceptionOrNull()
            if (isNotFoundError(err) || isFailedPreconditionError(err)) {
                return@withContext commitWrites(listOf(createWrite), idToken)
            }
            updateRes
        } else {
            val createRes = commitWrites(listOf(createWrite), idToken)
            if (createRes.isSuccess) return@withContext createRes
            val err = createRes.exceptionOrNull()
            if (isAlreadyExistsError(err) || isFailedPreconditionError(err)) {
                return@withContext commitWrites(listOf(updateWrite), idToken)
            }
            createRes
        }
    }

    suspend fun updateDocument(
        userId: String,
        collection: String,
        docId: String,
        updateFields: Map<String, Any?>,
        updateMaskPaths: List<String>,
        updateServerTimestamps: List<String>,
        idToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val name = docName(userId, collection, docId)
        val write = buildUpdateWrite(
            name = name,
            fields = updateFields,
            maskPaths = updateMaskPaths,
            serverTimestamps = updateServerTimestamps,
            mustExist = true
        )
        commitWrites(listOf(write), idToken)
    }

    suspend fun createOrUpdateDocument(
        userId: String,
        collection: String,
        docId: String,
        createFields: Map<String, Any?>,
        createServerTimestamps: List<String>,
        fallbackUpdateFields: Map<String, Any?>? = null,
        fallbackUpdateMaskPaths: List<String> = emptyList(),
        fallbackUpdateServerTimestamps: List<String> = emptyList(),
        idToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val name = docName(userId, collection, docId)
        val createWrite = buildCreateWrite(
            name = name,
            fields = createFields,
            serverTimestamps = createServerTimestamps
        )
        if (fallbackUpdateFields == null) {
            return@withContext commitWrites(listOf(createWrite), idToken)
        }

        val existsRes = documentExists(userId, collection, docId, idToken)
        if (existsRes.isFailure) return@withContext Result.failure(existsRes.exceptionOrNull()!!)

        val updateWrite = buildUpdateWrite(
            name = name,
            fields = fallbackUpdateFields,
            maskPaths = fallbackUpdateMaskPaths,
            serverTimestamps = fallbackUpdateServerTimestamps,
            mustExist = true
        )

        if (existsRes.getOrThrow()) {
            val updateRes = commitWrites(listOf(updateWrite), idToken)
            if (updateRes.isSuccess) return@withContext updateRes
            val err = updateRes.exceptionOrNull()
            if (isNotFoundError(err) || isFailedPreconditionError(err)) {
                return@withContext commitWrites(listOf(createWrite), idToken)
            }
            updateRes
        } else {
            val createRes = commitWrites(listOf(createWrite), idToken)
            if (createRes.isSuccess) return@withContext createRes
            val err = createRes.exceptionOrNull()
            if (isAlreadyExistsError(err) || isFailedPreconditionError(err)) {
                return@withContext commitWrites(listOf(updateWrite), idToken)
            }
            createRes
        }
    }

    suspend fun deleteDocument(
        userId: String,
        collection: String,
        docId: String,
        idToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val url = "$baseDocumentsUrl/users/${enc(userId)}/$collection/${enc(docId)}"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $idToken")
            .delete()
            .build()
        val res = executeJsonRequest(req)
        if (res.isFailure && isNotFoundError(res.exceptionOrNull())) {
            Result.success(Unit)
        } else {
            res.map { Unit }
        }
    }

    suspend fun deleteUserSubcollections(
        userId: String,
        subcollections: List<String>,
        idToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        for (col in subcollections) {
            val listRes = listDocuments(userId, col, idToken)
            if (listRes.isFailure) return@withContext Result.failure(listRes.exceptionOrNull()!!)
            val docs = listRes.getOrThrow()
            for (chunk in docs.chunked(400)) {
                val deletes = chunk.map { doc ->
                    JSONObject().put("delete", docName(userId, col, doc.id))
                }
                val delRes = commitWrites(deletes, idToken)
                if (delRes.isFailure) return@withContext delRes
            }
        }
        Result.success(Unit)
    }

    private fun commitWrites(writes: List<JSONObject>, idToken: String): Result<Unit> {
        if (writes.isEmpty()) return Result.success(Unit)
        for (chunk in writes.chunked(400)) {
            val payload = JSONObject().put("writes", JSONArray(chunk))
            val req = Request.Builder()
                .url(commitUrl)
                .header("Authorization", "Bearer $idToken")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            val res = executeJsonRequest(req)
            if (res.isFailure) return Result.failure(res.exceptionOrNull()!!)
        }
        return Result.success(Unit)
    }

    private fun executeJsonRequest(request: Request): Result<JSONObject> {
        return try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val json = if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
                    Result.success(json)
                } else {
                    Result.failure(parseFirestoreErrorResponse(response.code, rawBody))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            // Force HTTP/1.1 to bypass broken HTTP/2 / gRPC middleboxes on mobile 4G networks.
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

        internal fun parseFirestoreErrorResponse(httpCode: Int, rawBody: String): FirestoreRestException {
            val errorObj = runCatching { JSONObject(rawBody).optJSONObject("error") }.getOrNull()
            val status = errorObj?.optString("status")?.takeIf { it.isNotBlank() }
            val message = errorObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "HTTP $httpCode ao contactar o servidor da nuvem."
            var reason: String? = null
            var detailSummary: String? = null
            val details = errorObj?.optJSONArray("details")
            if (details != null) {
                for (i in 0 until details.length()) {
                    val d = details.optJSONObject(i) ?: continue
                    val r = d.optString("reason").takeIf { it.isNotBlank() }
                    val meta = d.optJSONObject("metadata")
                    val service = meta?.optString("service")?.takeIf { it.isNotBlank() }
                    val consumer = meta?.optString("consumer")?.takeIf { it.isNotBlank() }
                    if (r != null && reason == null) {
                        reason = r
                        detailSummary = listOfNotNull(
                            r,
                            service?.let { "svc=$it" },
                            consumer?.let { "consumer=$it" }
                        ).joinToString(", ")
                    }
                    if (reason != null && detailSummary != null) break
                }
            }
            return FirestoreRestException(
                httpCode = httpCode,
                grpcStatus = status,
                message = message,
                reason = reason,
                detailSummary = detailSummary
            )
        }

        private fun isNotFoundError(err: Throwable?): Boolean {
            val rest = err as? FirestoreRestException ?: return false
            return rest.httpCode == 404 || rest.grpcStatus == "NOT_FOUND"
        }

        private fun isAlreadyExistsError(err: Throwable?): Boolean {
            val rest = err as? FirestoreRestException ?: return false
            return rest.httpCode == 409 || rest.grpcStatus == "ALREADY_EXISTS"
        }

        internal fun isFailedPreconditionError(err: Throwable?): Boolean {
            val rest = err as? FirestoreRestException ?: return false
            return rest.httpCode == 400 || rest.grpcStatus == "FAILED_PRECONDITION"
        }

        internal fun encodeFields(fields: Map<String, Any?>): JSONObject {
            val obj = JSONObject()
            fields.forEach { (key, value) ->
                val encoded = encodeValue(value)
                if (encoded != null) {
                    obj.put(key, encoded)
                }
            }
            return obj
        }

        internal fun encodeValue(value: Any?): JSONObject? = when (value) {
            null -> null
            is String -> JSONObject().put("stringValue", value)
            is Boolean -> JSONObject().put("booleanValue", value)
            is Int -> JSONObject().put("integerValue", value.toString())
            is Long -> JSONObject().put("integerValue", value.toString())
            is Float -> JSONObject().put(
                "doubleValue",
                if (value.isNaN() || value.isInfinite()) 0.0 else value.toDouble()
            )
            is Double -> JSONObject().put(
                "doubleValue",
                if (value.isNaN() || value.isInfinite()) 0.0 else value
            )
            else -> JSONObject().put("stringValue", value.toString())
        }

        private fun buildCreateWrite(
            name: String,
            fields: Map<String, Any?>,
            serverTimestamps: List<String>
        ): JSONObject {
            return JSONObject()
                .put(
                    "update",
                    JSONObject()
                        .put("name", name)
                        .put("fields", encodeFields(fields))
                )
                .put("updateTransforms", buildServerTimestampTransforms(serverTimestamps))
                .put("currentDocument", JSONObject().put("exists", false))
        }

        private fun buildUpdateWrite(
            name: String,
            fields: Map<String, Any?>,
            maskPaths: List<String>,
            serverTimestamps: List<String>,
            mustExist: Boolean
        ): JSONObject {
            val write = JSONObject()
                .put(
                    "update",
                    JSONObject()
                        .put("name", name)
                        .put("fields", encodeFields(fields))
                )
                .put("updateMask", JSONObject().put("fieldPaths", JSONArray(maskPaths)))
                .put("updateTransforms", buildServerTimestampTransforms(serverTimestamps))
            if (mustExist) {
                write.put("currentDocument", JSONObject().put("exists", true))
            }
            return write
        }

        private fun buildServerTimestampTransforms(paths: List<String>): JSONArray {
            val arr = JSONArray()
            paths.forEach { path ->
                arr.put(
                    JSONObject()
                        .put("fieldPath", path)
                        .put("setToServerValue", "REQUEST_TIME")
                )
            }
            return arr
        }

        internal fun JSONObject.optFirestoreString(key: String): String? {
            val valueObj = optJSONObject(key) ?: return null
            if (!valueObj.has("stringValue")) return null
            return valueObj.optString("stringValue")
        }

        internal fun JSONObject.optFirestoreLong(key: String, default: Long = 0L): Long {
            val valueObj = optJSONObject(key) ?: return default
            return when {
                valueObj.has("integerValue") -> valueObj.optString("integerValue").toLongOrNull() ?: default
                valueObj.has("doubleValue") -> valueObj.optDouble("doubleValue", default.toDouble()).toLong()
                else -> default
            }
        }

        internal fun JSONObject.optFirestoreDouble(key: String, default: Double = 0.0): Double {
            val valueObj = optJSONObject(key) ?: return default
            return when {
                valueObj.has("doubleValue") -> valueObj.optDouble("doubleValue", default)
                valueObj.has("integerValue") -> valueObj.optString("integerValue").toDoubleOrNull() ?: default
                else -> default
            }
        }

        internal fun JSONObject.optFirestoreBoolean(key: String, default: Boolean = false): Boolean {
            val valueObj = optJSONObject(key) ?: return default
            return if (valueObj.has("booleanValue")) valueObj.optBoolean("booleanValue", default) else default
        }

        internal fun JSONObject.optFirestoreTimestamp(key: String): Timestamp? {
            val iso = optJSONObject(key)?.optString("timestampValue")?.takeIf { it.isNotBlank() } ?: return null
            return parseRfc3339Timestamp(iso)
        }

        internal fun parseRfc3339Timestamp(iso: String): Timestamp? {
            val match = Regex("""^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?Z$""")
                .matchEntire(iso.trim()) ?: return null
            val datePart = match.groupValues[1]
            val fraction = match.groupValues[2]
            val nanos = if (fraction.isNotEmpty()) {
                fraction.padEnd(9, '0').toIntOrNull() ?: 0
            } else {
                0
            }
            return runCatching {
                val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }
                val seconds = (sdf.parse(datePart)?.time ?: return null) / 1000L
                Timestamp(seconds, nanos)
            }.getOrNull()
        }

        internal fun RestFirestoreDoc.toCloudBook(): CloudBook = CloudBook(
            id = id,
            userId = fields.optFirestoreString("userId").orEmpty(),
            title = fields.optFirestoreString("title").orEmpty(),
            author = fields.optFirestoreString("author").orEmpty(),
            format = fields.optFirestoreString("format") ?: "EPUB",
            totalChapters = fields.optFirestoreLong("totalChapters", 1L),
            currentChapterIndex = fields.optFirestoreLong("currentChapterIndex", 0L),
            currentCharOffset = fields.optFirestoreLong("currentCharOffset", 0L),
            progressPercent = fields.optFirestoreDouble("progressPercent", 0.0),
            coverColorHex = fields.optFirestoreString("coverColorHex") ?: "#1B2238",
            sourceUrl = fields.optFirestoreString("sourceUrl"),
            collectionTag = fields.optFirestoreString("collectionTag") ?: "Todos",
            lastReadAt = fields.optFirestoreTimestamp("lastReadAt"),
            createdAt = fields.optFirestoreTimestamp("createdAt"),
            updatedAt = fields.optFirestoreTimestamp("updatedAt")
        )

        internal fun RestFirestoreDoc.toCloudHighlight(): CloudHighlight = CloudHighlight(
            id = id,
            userId = fields.optFirestoreString("userId").orEmpty(),
            bookId = fields.optFirestoreString("bookId").orEmpty(),
            bookTitle = fields.optFirestoreString("bookTitle").orEmpty(),
            chapterIndex = fields.optFirestoreLong("chapterIndex", 0L),
            chapterTitle = fields.optFirestoreString("chapterTitle").orEmpty(),
            startOffset = fields.optFirestoreLong("startOffset", 0L),
            endOffset = fields.optFirestoreLong("endOffset", 0L),
            selectedText = fields.optFirestoreString("selectedText").orEmpty(),
            noteText = fields.optFirestoreString("noteText").orEmpty(),
            colorKey = fields.optFirestoreString("colorKey") ?: "AMBER",
            createdAt = fields.optFirestoreTimestamp("createdAt"),
            updatedAt = fields.optFirestoreTimestamp("updatedAt")
        )

        internal fun RestFirestoreDoc.toCloudBookmark(): CloudBookmark = CloudBookmark(
            id = id,
            userId = fields.optFirestoreString("userId").orEmpty(),
            bookId = fields.optFirestoreString("bookId").orEmpty(),
            chapterIndex = fields.optFirestoreLong("chapterIndex", 0L),
            charOffset = fields.optFirestoreLong("charOffset", 0L),
            title = fields.optFirestoreString("title").orEmpty(),
            snippet = fields.optFirestoreString("snippet").orEmpty(),
            smart = fields.optFirestoreBoolean("smart", false),
            createdAt = fields.optFirestoreTimestamp("createdAt"),
            updatedAt = fields.optFirestoreTimestamp("updatedAt")
        )

        internal fun RestFirestoreDoc.toCloudReadingSession(): CloudReadingSession = CloudReadingSession(
            id = id,
            userId = fields.optFirestoreString("userId").orEmpty(),
            bookId = fields.optFirestoreString("bookId").orEmpty(),
            bookTitle = fields.optFirestoreString("bookTitle").orEmpty(),
            chapterIndex = fields.optFirestoreLong("chapterIndex", 0L),
            chapterTitle = fields.optFirestoreString("chapterTitle").orEmpty(),
            mode = fields.optFirestoreString("mode") ?: "READ",
            dayKey = fields.optFirestoreString("dayKey").orEmpty(),
            startedAtMillis = fields.optFirestoreLong("startedAtMillis", 0L),
            endedAtMillis = fields.optFirestoreLong("endedAtMillis", 0L),
            durationSeconds = fields.optFirestoreLong("durationSeconds", 0L),
            speechRate = fields.optFirestoreDouble("speechRate", 1.0),
            chaptersCompletedDelta = fields.optFirestoreLong("chaptersCompletedDelta", 0L),
            createdAt = fields.optFirestoreTimestamp("createdAt"),
            updatedAt = fields.optFirestoreTimestamp("updatedAt")
        )

        internal fun RestFirestoreDoc.toCloudBookReadingMeta(): CloudBookReadingMeta = CloudBookReadingMeta(
            id = id,
            userId = fields.optFirestoreString("userId").orEmpty(),
            bookId = fields.optFirestoreString("bookId") ?: id,
            status = fields.optFirestoreString("status") ?: "READING",
            startedDateKey = fields.optFirestoreString("startedDateKey"),
            finishedDateKey = fields.optFirestoreString("finishedDateKey"),
            targetFinishDateKey = fields.optFirestoreString("targetFinishDateKey"),
            avgMinutesPerChapter = fields.optFirestoreLong("avgMinutesPerChapter", 12L),
            createdAt = fields.optFirestoreTimestamp("createdAt"),
            updatedAt = fields.optFirestoreTimestamp("updatedAt")
        )

        internal fun RestFirestoreDoc.toCloudReadingReminder(): CloudReadingReminder = CloudReadingReminder(
            id = id,
            userId = fields.optFirestoreString("userId").orEmpty(),
            title = fields.optFirestoreString("title").orEmpty(),
            bookId = fields.optFirestoreString("bookId"),
            bookTitle = fields.optFirestoreString("bookTitle"),
            hour = fields.optFirestoreLong("hour", 20L),
            minute = fields.optFirestoreLong("minute", 0L),
            daysMask = fields.optFirestoreLong("daysMask", 127L),
            oneTimeDateKey = fields.optFirestoreString("oneTimeDateKey"),
            autoStartAudio = fields.optFirestoreBoolean("autoStartAudio", true),
            enabled = fields.optFirestoreBoolean("enabled", true),
            createdAt = fields.optFirestoreTimestamp("createdAt"),
            updatedAt = fields.optFirestoreTimestamp("updatedAt")
        )

        internal fun RestFirestoreDoc.toCloudAppSettings(): CloudAppSettings = CloudAppSettings(
            id = id,
            userId = fields.optFirestoreString("userId").orEmpty(),
            payloadJson = fields.optFirestoreString("payloadJson").orEmpty(),
            schemaVersion = fields.optFirestoreLong("schemaVersion", 1L),
            clientUpdatedAtMillis = fields.optFirestoreLong("clientUpdatedAtMillis", 0L),
            createdAt = fields.optFirestoreTimestamp("createdAt"),
            updatedAt = fields.optFirestoreTimestamp("updatedAt")
        )
    }
}

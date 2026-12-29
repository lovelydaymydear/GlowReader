package com.example

import com.example.data.remote.FirestoreRestException
import com.example.data.remote.FirestoreRestFallback
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudBook
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudBookReadingMeta
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudBookmark
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudHighlight
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudReadingReminder
import com.example.data.remote.FirestoreRestFallback.Companion.toCloudReadingSession
import com.example.data.remote.RestFirestoreDoc
import com.example.data.remote.friendlyFirestoreSyncMessage
import com.example.data.remote.isFirestoreTransportFailure
import com.example.data.remote.shouldTryRestFallback
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CloudSyncFallbackTest {

    @Test
    fun parseFirestoreErrorResponse_extractsStatusAndMessage() {
        val raw = """
            {
              "error": {
                "code": 403,
                "message": "Missing or insufficient permissions.",
                "status": "PERMISSION_DENIED"
              }
            }
        """.trimIndent()
        val ex = FirestoreRestFallback.parseFirestoreErrorResponse(403, raw)
        assertEquals(403, ex.httpCode)
        assertEquals("PERMISSION_DENIED", ex.grpcStatus)
        assertEquals("Missing or insufficient permissions.", ex.message)

        val detailedRaw = """
            {
              "error": {
                "code": 403,
                "message": "Permission denied on the service.",
                "status": "PERMISSION_DENIED",
                "details": [
                  {
                    "@type": "type.googleapis.com/google.rpc.ErrorInfo",
                    "reason": "SERVICE_DISABLED",
                    "metadata": {
                      "service": "firestore.googleapis.com",
                      "consumer": "projects/123"
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val detailedEx = FirestoreRestFallback.parseFirestoreErrorResponse(403, detailedRaw)
        assertEquals("SERVICE_DISABLED", detailedEx.reason)
        assertTrue(detailedEx.detailSummary.orEmpty().contains("firestore.googleapis.com"))
    }

    @Test
    fun friendlyFirestoreSyncMessage_classifiesSpecificCauses() {
        val appCheckErr = FirestoreRestException(403, "PERMISSION_DENIED", "Firebase App Check token is invalid.")
        assertTrue(friendlyFirestoreSyncMessage(appCheckErr).contains("App Check"))

        val authErr = FirestoreRestException(401, "UNAUTHENTICATED", "Request had invalid authentication credentials.")
        assertTrue(friendlyFirestoreSyncMessage(authErr).contains("Sessão expirada"))

        val permErr = FirestoreRestException(403, "PERMISSION_DENIED", "Missing or insufficient permissions.")
        assertTrue(friendlyFirestoreSyncMessage(permErr).contains("Sem permissão"))

        val detailedPermErr = FirestoreRestException(403, "PERMISSION_DENIED", "Caller does not have access to resource.")
        val detailedMsg = friendlyFirestoreSyncMessage(detailedPermErr)
        assertTrue(detailedMsg.contains("Sem permissão"))
        assertTrue(detailedMsg.contains("Caller does not have access"))

        val invalidTokenErr = FirestoreRestException(403, "PERMISSION_DENIED", "Provided token is invalid.")
        assertTrue(friendlyFirestoreSyncMessage(invalidTokenErr).contains("App Check"))

        val serviceDeniedErr = FirestoreRestException(
            403,
            "PERMISSION_DENIED",
            "Permission denied on the service.",
            reason = "SERVICE_DISABLED",
            detailSummary = "SERVICE_DISABLED, svc=firestore.googleapis.com"
        )
        val serviceDeniedMsg = friendlyFirestoreSyncMessage(serviceDeniedErr)
        assertTrue(serviceDeniedMsg.contains("bloqueou o acesso ao serviço"))
        assertTrue(serviceDeniedMsg.contains("SERVICE_DISABLED"))

        assertTrue(
            shouldTryRestFallback(
                FirebaseFirestoreException(
                    "Permission denied on the service.",
                    FirebaseFirestoreException.Code.PERMISSION_DENIED
                )
            )
        )
        assertFalse(
            shouldTryRestFallback(
                FirestoreRestException(403, "PERMISSION_DENIED", "Permission denied on the service.")
            )
        )

        assertTrue(
            FirestoreRestFallback.isFailedPreconditionError(
                FirestoreRestException(400, "FAILED_PRECONDITION", "Document already exists")
            )
        )
        assertFalse(
            FirestoreRestFallback.isFailedPreconditionError(
                FirestoreRestException(403, "PERMISSION_DENIED", "Denied")
            )
        )

        val quotaErr = FirestoreRestException(429, "RESOURCE_EXHAUSTED", "Quota exceeded.")
        assertTrue(friendlyFirestoreSyncMessage(quotaErr).contains("Limite diário"))

        val notFoundErr = FirestoreRestException(404, "NOT_FOUND", "Database not found.")
        assertTrue(friendlyFirestoreSyncMessage(notFoundErr).contains("indisponível"))

        val dnsErr = UnknownHostException("firestore.googleapis.com")
        assertTrue(friendlyFirestoreSyncMessage(dnsErr).contains("Sem ligação"))

        val timeoutErr = SocketTimeoutException("timeout")
        assertTrue(friendlyFirestoreSyncMessage(timeoutErr).contains("demorou demasiado"))
    }

    @Test
    fun isFirestoreTransportFailure_distinguishesTransportFromAuth() {
        assertTrue(
            isFirestoreTransportFailure(
                FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
            )
        )
        assertTrue(
            isFirestoreTransportFailure(
                FirebaseFirestoreException("slow", FirebaseFirestoreException.Code.DEADLINE_EXCEEDED)
            )
        )
        assertTrue(isFirestoreTransportFailure(SocketTimeoutException("read timed out")))
        assertTrue(isFirestoreTransportFailure(UnknownHostException("no host")))
        assertTrue(isFirestoreTransportFailure(FirestoreRestException(503, "UNAVAILABLE", "down")))
        assertTrue(isFirestoreTransportFailure(FirestoreRestException(504, "DEADLINE_EXCEEDED", "timeout")))

        assertFalse(
            isFirestoreTransportFailure(
                FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
            )
        )
        assertFalse(
            isFirestoreTransportFailure(
                FirestoreRestException(403, "PERMISSION_DENIED", "Missing or insufficient permissions.")
            )
        )
        assertFalse(
            isFirestoreTransportFailure(
                FirestoreRestException(401, "UNAUTHENTICATED", "invalid token")
            )
        )
    }

    @Test
    fun encodeFields_and_parseTimestamp_matchFirestoreRestSchema() {
        val encoded = FirestoreRestFallback.encodeFields(
            linkedMapOf(
                "userId" to "u1",
                "totalChapters" to 12,
                "startedAtMillis" to 1700000000000L,
                "progressPercent" to 0.42,
                "smart" to true,
                "optionalNull" to null
            )
        )
        assertEquals("u1", encoded.getJSONObject("userId").getString("stringValue"))
        assertEquals("12", encoded.getJSONObject("totalChapters").getString("integerValue"))
        assertEquals("1700000000000", encoded.getJSONObject("startedAtMillis").getString("integerValue"))
        assertEquals(0.42, encoded.getJSONObject("progressPercent").getDouble("doubleValue"), 0.0001)
        assertEquals(true, encoded.getJSONObject("smart").getBoolean("booleanValue"))
        assertFalse(encoded.has("optionalNull"))

        val tsWhole = FirestoreRestFallback.parseRfc3339Timestamp("2026-12-26T18:51:45Z")
        assertNotNull(tsWhole)
        assertEquals(0, tsWhole!!.nanoseconds)

        val tsFrac = FirestoreRestFallback.parseRfc3339Timestamp("2026-12-26T18:51:45.123456Z")
        assertNotNull(tsFrac)
        assertEquals(123456000, tsFrac!!.nanoseconds)

        assertNull(FirestoreRestFallback.parseRfc3339Timestamp("not-a-timestamp"))
    }

    @Test
    fun restDocMappers_convertAllCloudModelsCorrectly() {
        val bookDoc = RestFirestoreDoc(
            id = "book_1",
            fields = JSONObject(
                """
                {
                  "userId": {"stringValue": "u1"},
                  "title": {"stringValue": "Dom Casmurro"},
                  "author": {"stringValue": "Machado"},
                  "format": {"stringValue": "EPUB"},
                  "totalChapters": {"integerValue": "10"},
                  "currentChapterIndex": {"integerValue": "3"},
                  "currentCharOffset": {"integerValue": "250"},
                  "progressPercent": {"doubleValue": 0.35},
                  "coverColorHex": {"stringValue": "#223344"},
                  "collectionTag": {"stringValue": "Favoritos"},
                  "updatedAt": {"timestampValue": "2026-12-26T18:51:45Z"}
                }
                """.trimIndent()
            )
        )
        val book = bookDoc.toCloudBook()
        assertEquals("book_1", book.id)
        assertEquals("Dom Casmurro", book.title)
        assertEquals(10L, book.totalChapters)
        assertEquals(3L, book.currentChapterIndex)
        assertEquals(0.35, book.progressPercent, 0.0001)
        assertNotNull(book.updatedAt)

        val hlDoc = RestFirestoreDoc(
            id = "hl_1",
            fields = JSONObject(
                """
                {
                  "userId": {"stringValue": "u1"},
                  "bookId": {"stringValue": "book_1"},
                  "selectedText": {"stringValue": "Capitu"},
                  "noteText": {"stringValue": "Nota"},
                  "colorKey": {"stringValue": "TEAL"}
                }
                """.trimIndent()
            )
        )
        assertEquals("Capitu", hlDoc.toCloudHighlight().selectedText)
        assertEquals("TEAL", hlDoc.toCloudHighlight().colorKey)

        val bmDoc = RestFirestoreDoc(
            id = "bm_1",
            fields = JSONObject(
                """
                {
                  "userId": {"stringValue": "u1"},
                  "bookId": {"stringValue": "book_1"},
                  "chapterIndex": {"integerValue": "2"},
                  "charOffset": {"integerValue": "88"},
                  "smart": {"booleanValue": true}
                }
                """.trimIndent()
            )
        )
        assertTrue(bmDoc.toCloudBookmark().smart)

        val sessionDoc = RestFirestoreDoc(
            id = "s_1",
            fields = JSONObject(
                """
                {
                  "userId": {"stringValue": "u1"},
                  "bookId": {"stringValue": "book_1"},
                  "mode": {"stringValue": "AUDIO"},
                  "durationSeconds": {"integerValue": "600"},
                  "speechRate": {"doubleValue": 1.25}
                }
                """.trimIndent()
            )
        )
        assertEquals("AUDIO", sessionDoc.toCloudReadingSession().mode)
        assertEquals(600L, sessionDoc.toCloudReadingSession().durationSeconds)

        val metaDoc = RestFirestoreDoc(
            id = "book_1",
            fields = JSONObject(
                """
                {
                  "userId": {"stringValue": "u1"},
                  "bookId": {"stringValue": "book_1"},
                  "status": {"stringValue": "COMPLETED"},
                  "avgMinutesPerChapter": {"integerValue": "15"}
                }
                """.trimIndent()
            )
        )
        assertEquals("COMPLETED", metaDoc.toCloudBookReadingMeta().status)

        val remDoc = RestFirestoreDoc(
            id = "rem_1",
            fields = JSONObject(
                """
                {
                  "userId": {"stringValue": "u1"},
                  "title": {"stringValue": "Ler à noite"},
                  "hour": {"integerValue": "21"},
                  "minute": {"integerValue": "30"},
                  "daysMask": {"integerValue": "127"},
                  "enabled": {"booleanValue": true}
                }
                """.trimIndent()
            )
        )
        assertEquals(21L, remDoc.toCloudReadingReminder().hour)
        assertTrue(remDoc.toCloudReadingReminder().enabled)
    }
}

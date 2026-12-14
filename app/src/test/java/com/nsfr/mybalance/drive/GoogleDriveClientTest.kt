package com.nsfr.mybalance.drive

import java.nio.charset.StandardCharsets
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Клиент Drive на подменённом HTTP: ответы задаёт тест, сеть не используется. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleDriveClientTest {
    @Test
    fun `account email is read from the about response`() {
        assertEquals("me@example.com", GoogleDriveClient.parseAccountEmail("""{"user":{"emailAddress":"me@example.com"}}"""))
    }

    @Test
    fun `about response without an email gives no account email`() {
        assertNull(GoogleDriveClient.parseAccountEmail("""{"user":{}}"""))
        assertNull(GoogleDriveClient.parseAccountEmail("""{"user":{"emailAddress":""}}"""))
        assertNull(GoogleDriveClient.parseAccountEmail("{}"))
    }

    @Test
    fun `query literal wraps the name in quotes`() {
        assertEquals("'Мои финансы'", GoogleDriveClient.quote("Мои финансы"))
    }

    @Test
    fun `query literal escapes quotes and backslashes`() {
        assertEquals("'it\\'s'", GoogleDriveClient.quote("it's"))
        assertEquals("'a\\\\b'", GoogleDriveClient.quote("a\\b"))
    }

    @Test
    fun `multipart body carries metadata and csv content as related parts`() {
        val body = GoogleDriveClient.multipartRelatedBody(
            boundary = "B",
            metadataJson = "{\"name\":\"x.csv\"}",
            content = "\"id\"\n".toByteArray(StandardCharsets.UTF_8),
            mimeType = "text/csv",
        )

        assertEquals(
            "--B\r\n" +
                "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
                "{\"name\":\"x.csv\"}\r\n" +
                "--B\r\n" +
                "Content-Type: text/csv\r\n\r\n" +
                "\"id\"\n\r\n" +
                "--B--\r\n",
            String(body, StandardCharsets.UTF_8),
        )
    }

    @Test
    fun `401 keeps the status code and the message from google`() {
        val error = fails(401, """{"error":{"code":401,"message":"Invalid Credentials"}}""")

        assertEquals(401, error.code)
        assertEquals("Invalid Credentials", error.message)
        assertNull(error.reason)
    }

    @Test
    fun `403 keeps the reason so that rate limits can be told apart from revoked access`() {
        val error = fails(
            403,
            """{"error":{"code":403,"message":"Rate limit","errors":[{"reason":"userRateLimitExceeded"}]}}""",
        )

        assertEquals(403, error.code)
        assertEquals("userRateLimitExceeded", error.reason)
    }

    @Test
    fun `429 without a json body still produces an api error`() {
        val error = fails(429, "<html>Too many</html>")

        assertEquals(429, error.code)
        assertEquals("HTTP 429", error.message)
        assertNull(error.reason)
    }

    @Test
    fun `server error with an empty error list keeps the code`() {
        val error = fails(500, """{"error":{"code":500,"message":"Backend Error","errors":[]}}""")

        assertEquals(500, error.code)
        assertEquals("Backend Error", error.message)
        assertNull(error.reason)
    }

    @Test
    fun `unexpected json from drive is a json exception, not an io error`() {
        val client = clientReplying("{}")

        // Такой ответ не IOException: раннер ловит его отдельной веткой и пишет в статус.
        assertThrows(JSONException::class.java) { client.ensureFolderPath("token", listOf("Мои финансы")) }
    }

    @Test
    fun `existing file is updated in place and not duplicated`() {
        val calls = mutableListOf<String>()
        val client = clientRecording(calls) { request ->
            if (request.method == "GET") """{"files":[{"id":"file-1","name":"x.csv"}]}""" else """{"id":"file-1"}"""
        }

        val id = client.upsertFile("token", "folder-1", "x.csv", "\"id\"\n".toByteArray())

        assertEquals("file-1", id)
        assertEquals(listOf("GET /drive/v3/files", "PATCH /upload/drive/v3/files/file-1"), calls)
    }

    @Test
    fun `missing file is created with a single multipart request`() {
        val calls = mutableListOf<String>()
        val client = clientRecording(calls) { request ->
            if (request.method == "GET") """{"files":[]}""" else """{"id":"file-new","parents":["folder-1"]}"""
        }

        val id = client.upsertFile("token", "folder-1", "x.csv", "\"id\"\n".toByteArray())

        assertEquals("file-new", id)
        assertEquals(listOf("GET /drive/v3/files", "POST /upload/drive/v3/files"), calls)
    }

    @Test
    fun `folder search is scoped to the parent and ignores trashed folders and files`() {
        val calls = mutableListOf<Call>()
        val client = clientCapturing(calls) { call ->
            if (call.method == "GET") """{"files":[]}""" else """{"id":"folder-1"}"""
        }

        client.ensureFolderPath("token", listOf("Мои финансы"))

        val search = calls.first()
        assertEquals("GET", search.method)
        assertEquals(
            "mimeType = 'application/vnd.google-apps.folder' and name = 'Мои финансы' and 'root' in parents and trashed = false",
            search.url.queryParameter("q"),
        )
        assertEquals("createdTime", search.url.queryParameter("orderBy"))
    }

    @Test
    fun `a deleted folder is not reused and a new folder is created in its place`() {
        val calls = mutableListOf<Call>()
        var created = 0
        val client = clientCapturing(calls) { call ->
            if (call.method == "GET") """{"files":[]}""" else """{"id":"folder-${++created}"}"""
        }

        val id = client.ensureFolderPath("token", listOf("Мои финансы", "exports"))

        assertEquals("folder-2", id)
        assertEquals(listOf("GET", "POST", "GET", "POST"), calls.map { it.method })
        // Папка «Мои финансы» не найдена (в корзине или удалена), поэтому создаётся заново в корне.
        assertTrue(calls[1].body.contains("\"parents\":[\"root\"]"))
        // «exports» ищется уже внутри новой папки, а не в старой.
        assertEquals(
            "mimeType = 'application/vnd.google-apps.folder' and name = 'exports' and 'folder-1' in parents and trashed = false",
            calls[2].url.queryParameter("q"),
        )
        assertTrue(calls[3].body.contains("\"parents\":[\"folder-1\"]"))
    }

    @Test
    fun `file lookup stays inside its folder and skips folders`() {
        val calls = mutableListOf<Call>()
        val client = clientCapturing(calls) { call ->
            if (call.method == "GET") """{"files":[]}""" else """{"id":"file-new","parents":["folder-1"]}"""
        }

        client.upsertFile("token", "folder-1", "x.csv", "\"id\"\n".toByteArray())

        assertEquals(
            "name = 'x.csv' and 'folder-1' in parents and mimeType != 'application/vnd.google-apps.folder' and trashed = false",
            calls.first().url.queryParameter("q"),
        )
    }

    @Test
    fun `upload names the target folder as parent in its metadata`() {
        val calls = mutableListOf<Call>()
        val client = clientCapturing(calls) { call ->
            if (call.method == "GET") """{"files":[]}""" else """{"id":"file-new","parents":["folder-1"]}"""
        }

        client.upsertFile("token", "folder-1", "x.csv", "\"id\"\n".toByteArray())

        val upload = calls.last()
        assertEquals("multipart", upload.url.queryParameter("uploadType"))
        // Поля проверяются по отдельности: org.json экранирует «/» в text/csv, точная строка с ним не совпадёт.
        assertTrue(upload.body.contains("\"name\":\"x.csv\""))
        assertTrue(upload.body.contains("\"parents\":[\"folder-1\"]"))
        assertEquals(1, calls.count { it.method == "POST" })
    }

    @Test
    fun `a file Drive created outside the folder is moved into it`() {
        val calls = mutableListOf<Call>()
        val client = clientCapturing(calls) { call ->
            when (call.method) {
                "GET" -> """{"files":[]}"""
                "POST" -> """{"id":"file-new","parents":["root"]}"""
                else -> """{"id":"file-new","parents":["folder-1"]}"""
            }
        }

        val id = client.upsertFile("token", "folder-1", "x.csv", "\"id\"\n".toByteArray())

        assertEquals("file-new", id)
        val move = calls.last()
        assertEquals("PATCH", move.method)
        assertEquals("/drive/v3/files/file-new", move.url.encodedPath)
        assertEquals("folder-1", move.url.queryParameter("addParents"))
        assertEquals("root", move.url.queryParameter("removeParents"))
    }

    @Test
    fun `a file already in the folder is not moved again`() {
        val calls = mutableListOf<Call>()
        val client = clientCapturing(calls) { call ->
            if (call.method == "GET") """{"files":[]}""" else """{"id":"file-new","parents":["folder-1"]}"""
        }

        client.upsertFile("token", "folder-1", "x.csv", "\"id\"\n".toByteArray())

        assertEquals(listOf("GET", "POST"), calls.map { it.method })
    }

    @Test
    fun `missing folders are created one level at a time from the root`() {
        val calls = mutableListOf<String>()
        var created = 0
        val client = clientRecording(calls) { request ->
            if (request.method == "GET") """{"files":[]}""" else """{"id":"folder-${++created}"}"""
        }

        val id = client.ensureFolderPath("token", listOf("Мои финансы", "exports"))

        assertEquals("folder-2", id)
        assertEquals(
            listOf("GET /drive/v3/files", "POST /drive/v3/files", "GET /drive/v3/files", "POST /drive/v3/files"),
            calls,
        )
    }

    @Test
    fun `existing folders are reused`() {
        val calls = mutableListOf<String>()
        val client = clientRecording(calls) { """{"files":[{"id":"existing","name":"x"}]}""" }

        assertEquals("existing", client.ensureFolderPath("token", listOf("Мои финансы")))
        assertEquals(listOf("GET /drive/v3/files"), calls)
    }

    private fun fails(code: Int, body: String): DriveApiException {
        val client = GoogleDriveClient(http { request -> response(request, code, body) })
        return assertThrows(DriveApiException::class.java) {
            client.ensureFolderPath("token", listOf("Мои финансы"))
        }
    }

    private fun clientReplying(body: String) = GoogleDriveClient(http { request -> response(request, 200, body) })

    /** Записывает «метод путь» каждого запроса и отдаёт тело, которое вернул [reply]. */
    private fun clientRecording(calls: MutableList<String>, reply: (Request) -> String) =
        GoogleDriveClient(http { request ->
            calls += "${request.method} ${request.url.encodedPath}"
            response(request, 200, reply(request))
        })

    /** Один запрос целиком: метод, URL с параметрами и тело, чтобы проверять q, parents и addParents. */
    private class Call(val method: String, val url: HttpUrl, val body: String)

    private fun clientCapturing(calls: MutableList<Call>, reply: (Call) -> String) =
        GoogleDriveClient(http { request ->
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            val call = Call(request.method, request.url, buffer.readUtf8())
            calls += call
            response(request, 200, reply(call))
        })

    private fun http(handler: (Request) -> Response): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(object : Interceptor {
            override fun intercept(chain: Interceptor.Chain): Response = handler(chain.request())
        })
        .build()

    private fun response(request: Request, code: Int, body: String): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("test")
        .body(body.toResponseBody("application/json".toMediaType()))
        .build()
}

package com.nsfr.mybalance.drive

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Ошибка ответа Drive API: HTTP-код и причина из поля `error.errors[0].reason`, если Drive её вернул. */
class DriveApiException(val code: Int, message: String, val reason: String? = null) : IOException(message)

/**
 * Минимальный клиент Drive REST v3 поверх OkHttp.
 * Работает с scope `drive.file`: видны только файлы и папки, созданные этим приложением.
 */
class GoogleDriveClient(private val http: OkHttpClient = defaultHttpClient()) : DriveFiles, DriveAccountLookup {

    /** E-mail владельца Drive через about.get: работает с тем же scope drive.file, отдельный scope не нужен. */
    override fun fetchAccountEmail(accessToken: String): String? {
        val url = "$API/about".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "user(emailAddress)")
            .build()
        return parseAccountEmail(execute(Request.Builder().url(url).header(AUTHORIZATION, bearer(accessToken)).get().build()))
    }

    /**
     * Возвращает id вложенной папки по цепочке имён от корня Drive, создавая недостающие.
     * Id не кэшируется: каждый запуск ищет папку заново, поэтому удалённая в корзину папка пересоздаётся сама.
     */
    override fun ensureFolderPath(accessToken: String, names: List<String>): String {
        var parentId = ROOT
        for (name in names) {
            parentId = findFolder(accessToken, parentId, name) ?: createFolder(accessToken, parentId, name)
        }
        return parentId
    }

    /** Создаёт файл или перезаписывает содержимое файла с тем же именем в папке. Возвращает id файла. */
    override fun upsertFile(accessToken: String, folderId: String, name: String, content: ByteArray): String {
        val existingId = findFile(accessToken, folderId, name)
        return if (existingId != null) {
            updateContent(accessToken, existingId, content)
            existingId
        } else {
            createFile(accessToken, folderId, name, content)
        }
    }

    private fun findFolder(accessToken: String, parentId: String, name: String): String? = findFirstId(
        accessToken,
        "mimeType = '$FOLDER_MIME' and name = ${quote(name)} and ${quote(parentId)} in parents and trashed = false",
    )

    private fun findFile(accessToken: String, folderId: String, name: String): String? = findFirstId(
        accessToken,
        "name = ${quote(name)} and ${quote(folderId)} in parents and mimeType != '$FOLDER_MIME' and trashed = false",
    )

    private fun findFirstId(accessToken: String, query: String): String? {
        // Самый старый совпадающий файл: при дублях выбор не меняется от запуска к запуску.
        val url = "$API/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("spaces", "drive")
            .addQueryParameter("orderBy", "createdTime")
            .build()
        val body = execute(Request.Builder().url(url).header(AUTHORIZATION, bearer(accessToken)).get().build())
        val files = JSONObject(body).getJSONArray("files")
        return if (files.length() == 0) null else files.getJSONObject(0).getString("id")
    }

    private fun createFolder(accessToken: String, parentId: String, name: String): String {
        val metadata = JSONObject()
            .put("name", name)
            .put("mimeType", FOLDER_MIME)
            .put("parents", JSONArray().put(parentId))
        val url = "$API/files".toHttpUrl()
        val request = Request.Builder()
            .url(url)
            .header(AUTHORIZATION, bearer(accessToken))
            .post(metadata.toString().toRequestBody(JSON_TYPE))
            .build()
        return JSONObject(execute(request)).getString("id")
    }

    private fun createFile(accessToken: String, folderId: String, name: String, content: ByteArray): String {
        val metadata = JSONObject()
            .put("name", name)
            .put("mimeType", CSV_MIME)
            .put("parents", JSONArray().put(folderId))
            .toString()
        val boundary = "mybalance-${UUID.randomUUID()}"
        val body = multipartRelatedBody(boundary, metadata, content, CSV_MIME)
        val url = "$UPLOAD/files".toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", "id,parents")
            .build()
        val request = Request.Builder()
            .url(url)
            .header(AUTHORIZATION, bearer(accessToken))
            .post(body.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        val created = JSONObject(execute(request))
        val id = created.getString("id")
        ensureInFolder(accessToken, id, folderId, created.optJSONArray("parents"))
        return id
    }

    /**
     * Проверяет, что созданный файл лежит в нужной папке. Если Drive вернул другого родителя (например, корень «Мой диск»),
     * переносим файл в папку. Без этого файл молча остался бы в корне.
     */
    private fun ensureInFolder(accessToken: String, fileId: String, folderId: String, parents: JSONArray?) {
        val current = parents?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()
        if (folderId in current) return
        val url = "$API/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("addParents", folderId)
            .apply { if (current.isNotEmpty()) addQueryParameter("removeParents", current.joinToString(",")) }
            .addQueryParameter("fields", "id,parents")
            .build()
        val request = Request.Builder()
            .url(url)
            .header(AUTHORIZATION, bearer(accessToken))
            .patch("{}".toRequestBody(JSON_TYPE))
            .build()
        execute(request)
    }

    private fun updateContent(accessToken: String, fileId: String, content: ByteArray) {
        val url = "$UPLOAD/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "media")
            .addQueryParameter("fields", "id")
            .build()
        val request = Request.Builder()
            .url(url)
            .header(AUTHORIZATION, bearer(accessToken))
            .patch(content.toRequestBody(CSV_TYPE))
            .build()
        execute(request)
    }

    private fun execute(request: Request): String {
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val (message, reason) = parseError(text, response.code)
                throw DriveApiException(response.code, message, reason)
            }
            return text
        }
    }

    private fun parseError(text: String, code: Int): Pair<String, String?> = runCatching {
        val error = JSONObject(text).getJSONObject("error")
        val reason = error.optJSONArray("errors")?.optJSONObject(0)?.optString("reason")?.takeIf { it.isNotEmpty() }
        error.getString("message") to reason
    }.getOrDefault("HTTP $code" to null)

    companion object {
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        private const val ROOT = "root"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        const val CSV_MIME = "text/csv"
        private const val AUTHORIZATION = "Authorization"
        private val JSON_TYPE = "application/json; charset=UTF-8".toMediaType()
        private val CSV_TYPE = CSV_MIME.toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

        private fun bearer(token: String) = "Bearer $token"

        /** Достаёт `user.emailAddress` из ответа about.get; пустой или отсутствующий e-mail даёт null. */
        internal fun parseAccountEmail(body: String): String? =
            JSONObject(body).optJSONObject("user")?.optString("emailAddress")?.takeIf { it.isNotEmpty() }

        /** Литерал для параметра `q` Drive: экранирует кавычки и обратную косую черту. */
        internal fun quote(value: String): String =
            "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"

        /** Тело multipart/related для files.create: JSON-метаданные и содержимое файла. */
        internal fun multipartRelatedBody(
            boundary: String,
            metadataJson: String,
            content: ByteArray,
            mimeType: String,
        ): ByteArray {
            val out = ByteArrayOutputStream()
            fun write(text: String) = out.write(text.toByteArray(Charsets.UTF_8))
            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadataJson\r\n")
            write("--$boundary\r\nContent-Type: $mimeType\r\n\r\n")
            out.write(content)
            write("\r\n--$boundary--\r\n")
            return out.toByteArray()
        }
    }
}

package app.fen.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class WebDavSyncStore(
    private val config: WebDavConfig,
    private val fileName: String = "fen-sync.json",
) : SyncStore {

    private val baseUrl: String = config.endpoint.trim().trimEnd('/').also {
        require(it.startsWith("https://") || (config.allowInsecure && it.startsWith("http://"))) {
            "WebDAV 需要 HTTPS 地址"
        }
    }

    private val isDirectory = !baseUrl.endsWith(".json", ignoreCase = true)

    private val fileUrl: String = if (isDirectory) "$baseUrl/$fileName" else baseUrl

    private val client = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val authorization: String? =
        if (config.username.isNotEmpty()) {
            Credentials.basic(config.username, config.password)
        } else {
            null
        }

    override suspend fun stat(): RemoteStat = withContext(Dispatchers.IO) {
        val dav = propfind(fileUrl, "0")
        if (dav.code in 200..299) {
            if (isMissingInMultistatus(dav)) return@withContext RemoteStat(false, null)
            return@withContext RemoteStat(true, dav.etag ?: parseEtag(dav.body))
        }
        if (dav.code == HTTP_NOT_FOUND) {
            return@withContext RemoteStat(false, null)
        }
        headStat()
    }

    override suspend fun checkWritable(): Writability = withContext(Dispatchers.IO) {
        if (!isDirectory) return@withContext Writability.UNKNOWN
        val dav = propfind(baseUrl, "0")
        if (dav.code == 404) return@withContext Writability.MISSING
        if (dav.code !in 200..299) return@withContext Writability.UNKNOWN
        if (isMissingInMultistatus(dav)) return@withContext Writability.MISSING

        val xml = dav.body
        writabilityFrom(xml)
    }

    internal fun writabilityFrom(xml: String): Writability {
        val writable = Regex("<(?:\\w+:)?(write|write-content|write-properties)\\s*/>")
            .containsMatchIn(xml)
        if (writable) return Writability.WRITABLE
        val hasPrivilegeInfo =
            Regex("<(?:\\w+:)?privilege(?:\\s[^>]*)?>").containsMatchIn(xml)
        return if (hasPrivilegeInfo) Writability.READ_ONLY else Writability.UNKNOWN
    }

    override suspend fun download(): String? = withContext(Dispatchers.IO) {
        val request = requestBuilder(fileUrl).get().build()
        client.newCall(request).execute().use { response ->
            when {
                response.code == HTTP_NOT_FOUND -> null
                response.isSuccessful -> trimToJson(response.body?.string().orEmpty())
                else -> throw httpError(response.code)
            }
        }
    }

    override suspend fun upload(
        text: String,
        ifMatch: String?,
        createOnly: Boolean,
    ): UploadResult = withContext(Dispatchers.IO) {
        val body = text.toRequestBody(JSON_MEDIA_TYPE)
        val builder = requestBuilder(fileUrl).put(body)
        if (ifMatch != null) builder.header("If-Match", ifMatch)
        if (createOnly) builder.header("If-None-Match", "*")
        client.newCall(builder.build()).execute().use { response ->
            when {
                response.isSuccessful -> UploadResult.Success(etagOf(response))
                response.code == HTTP_PRECONDITION_FAILED || response.code == HTTP_CONFLICT ->
                    UploadResult.Conflict
                else -> throw httpError(response.code)
            }
        }
    }

    override suspend fun ensureDirectory(): Boolean = withContext(Dispatchers.IO) {
        if (!isDirectory) return@withContext false
        val levels = directoryLevels()
        if (levels.isEmpty()) return@withContext false
        levels.forEach { ensureCollection(it) }
        true
    }

    internal fun directoryLevels(): List<String> {
        val url = baseUrl.toHttpUrlOrNull() ?: return emptyList()
        val root = url.newBuilder()
            .query(null)
            .fragment(null)
            .encodedPath("/")
            .build()
            .toString()
        var parent = root
        return url.encodedPathSegments.filter { it.isNotEmpty() }.map { segment ->
            parent = "$parent$segment/"
            parent
        }
    }

    private fun ensureCollection(url: String) {
        val dav = propfind(url, "0")
        when {
            dav.code == 0 -> throw IOException("连不上 WebDAV 服务器")
            dav.code in 200..299 && !isMissingInMultistatus(dav) -> {
                if (dav.code == 207 && !dav.body.contains("collection", ignoreCase = true)) {
                    throw IOException("这个地址已经有一个同名文件，没法建成目录")
                }
            }
            dav.code == HTTP_METHOD_NOT_ALLOWED -> Unit
            else -> mkcol(url)
        }
    }

    private fun mkcol(url: String) {
        val request = requestBuilder(url)
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .build()
        client.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> Unit
                response.code == HTTP_METHOD_NOT_ALLOWED -> Unit
                response.code == HTTP_CONFLICT ->
                    throw IOException("上一层目录不存在，没法创建这一层")
                else -> throw httpError(response.code)
            }
        }
    }

    private data class DavResponse(
        val code: Int,
        val body: String,
        val etag: String?,
    )

    private fun propfind(url: String, depth: String): DavResponse {
        val body = PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE)
        val request = requestBuilder(url)
            .method("PROPFIND", body)
            .header("Depth", depth)
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                DavResponse(
                    code = response.code,
                    body = response.body?.string().orEmpty(),
                    etag = response.header("ETag"),
                )
            }
        } catch (_: IOException) {
            DavResponse(0, "", null)
        }
    }

    private fun headStat(): RemoteStat {
        val request = requestBuilder(fileUrl).head().build()
        return client.newCall(request).execute().use { response ->
            when {
                response.code == HTTP_NOT_FOUND -> RemoteStat(false, null)
                response.isSuccessful -> RemoteStat(true, etagOf(response))
                else -> throw httpError(response.code)
            }
        }
    }

    private fun requestBuilder(url: String): Request.Builder =
        Request.Builder().url(url).apply {
            authorization?.let { header("Authorization", it) }
        }

    private fun parseEtag(xml: String): String? =
        Regex("<(?:\\w+:)?getetag>([^<]+)</(?:\\w+:)?getetag>")
            .find(xml)
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun isMissingInMultistatus(response: DavResponse): Boolean =
        response.code == 207 &&
            response.body.contains("404") &&
            !response.body.contains("getetag", ignoreCase = true)

    private fun etagOf(response: Response): String? {
        val etag = response.header("ETag")?.trim().orEmpty()
        if (etag.isEmpty()) return null
        if (etag.startsWith("W/")) return null
        return etag
    }

    private fun httpError(code: Int): IOException = when (code) {
        HTTP_UNAUTHORIZED, HTTP_FORBIDDEN ->
            IOException("WebDAV 账号或密码不对，或没有权限")
        HTTP_NOT_FOUND ->
            IOException("目录不存在或不可写，请换一个可写的子文件夹")
        else -> IOException("WebDAV 返回 $code")
    }

    private fun trimToJson(raw: String): String? {
        var text = raw.trimEnd('\u0000', ' ', '\n', '\r', '\t')
        if (text.isEmpty()) return null
        if (!text.endsWith("}")) {
            val end = text.lastIndexOf('}')
            if (end < 0) return null
            text = text.substring(0, end + 1)
        }
        return text
    }

    private companion object {
        const val TIMEOUT_SECONDS = 30L
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        const val HTTP_CONFLICT = 409
        const val HTTP_PRECONDITION_FAILED = 412
        const val HTTP_METHOD_NOT_ALLOWED = 405

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()

        const val PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<d:propfind xmlns:d=\"DAV:\"><d:prop>" +
                "<d:getetag/><d:resourcetype/><d:current-user-privilege-set/>" +
                "</d:prop></d:propfind>"
    }
}

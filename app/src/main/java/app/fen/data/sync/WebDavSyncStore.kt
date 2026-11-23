package app.fen.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * 一个 WebDAV 目录 + 一个固定文件名。只做下载、上传、读版本标记。
 *
 * 服务器不给 ETag（或只给弱 ETag）时，[RemoteStat.etag] 为 null，
 * 同步过程会退化成每次都先下载再合并。
 */
class WebDavSyncStore(
    private val config: WebDavConfig,
    private val fileName: String = "fen-sync.json",
) : SyncStore {

    private val fileUrl: String = run {
        val base = config.endpoint.trim().trimEnd('/')
        require(base.startsWith("https://") || (config.allowInsecure && base.startsWith("http://"))) {
            "WebDAV 需要 HTTPS 地址"
        }
        // 允许用户直接填完整文件地址；填目录时补上固定文件名。
        if (base.endsWith(".json", ignoreCase = true)) base else "$base/$fileName"
    }

    override suspend fun stat(): RemoteStat = withContext(Dispatchers.IO) {
        val connection = open("HEAD")
        try {
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> RemoteStat(false, null)
                in 200..299 -> RemoteStat(true, etagOf(connection))
                HttpURLConnection.HTTP_BAD_METHOD, 501 -> statByGet()
                else -> throw IOException("WebDAV 返回 $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun download(): String? = withContext(Dispatchers.IO) {
        val connection = open("GET")
        try {
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> null
                in 200..299 -> {
                    val raw = connection.inputStream.use { it.readBytes() }
                    trimToJson(String(raw, Charsets.UTF_8))
                }
                else -> throw IOException("WebDAV 返回 $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun upload(
        text: String,
        ifMatch: String?,
        createOnly: Boolean,
    ): UploadResult =
        withContext(Dispatchers.IO) {
            val connection = open("PUT")
            try {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (ifMatch != null) connection.setRequestProperty("If-Match", ifMatch)
                if (createOnly) connection.setRequestProperty("If-None-Match", "*")
                connection.outputStream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                when (val code = connection.responseCode) {
                    in 200..299 -> UploadResult.Success(etagOf(connection))
                    HttpURLConnection.HTTP_PRECON_FAILED, HttpURLConnection.HTTP_CONFLICT ->
                        UploadResult.Conflict
                    else -> throw IOException("WebDAV 返回 $code")
                }
            } finally {
                connection.disconnect()
            }
        }

    private fun statByGet(): RemoteStat {
        val connection = open("GET")
        return try {
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> RemoteStat(false, null)
                in 200..299 -> RemoteStat(true, etagOf(connection))
                else -> throw IOException("WebDAV 返回 $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(method: String): HttpURLConnection =
        (URL(fileUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            if (config.username.isNotEmpty()) {
                val token = Base64.getEncoder()
                    .encodeToString("${config.username}:${config.password}".toByteArray(Charsets.UTF_8))
                setRequestProperty("Authorization", "Basic $token")
            }
        }

    private fun etagOf(connection: HttpURLConnection): String? {
        val etag = connection.getHeaderField("ETag")?.trim().orEmpty()
        if (etag.isEmpty()) return null
        // If-Match 不接受弱校验标记，退回下面的完整下载合并流程。
        if (etag.startsWith("W/")) return null
        return etag
    }

    /**
     * 有的 WebDAV 会在 JSON 后面补 NUL 或空白。截到最后一个 `}`，
     * 否则解析会失败。
     */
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
        const val TIMEOUT_MS = 30_000
    }
}

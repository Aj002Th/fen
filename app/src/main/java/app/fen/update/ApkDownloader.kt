package app.fen.update

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class DownloadedApk(val file: File, val sha256: String)

fun cleanUpdatesDir(dir: File) {
    val files = dir.listFiles() ?: return
    files.forEach { if (it.isFile) it.delete() }
}

class ApkDownloader(
    private val updatesDir: File,
    private val userAgent: String,
) {

    suspend fun download(
        url: String,
        fileName: String,
        onProgress: (downloaded: Long, total: Long?) -> Unit,
    ): Result<DownloadedApk> = withContext(Dispatchers.IO) {
        cleanUpdatesDir(updatesDir)
        updatesDir.mkdirs()
        val target = File(updatesDir, fileName)
        var succeeded = false
        try {
            val connection = openConnection(url)
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    return@withContext Result.failure(IOException("下载失败（HTTP $code）"))
                }
                val total = connection.contentLengthLong.takeIf { it > 0 }
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                    }
                }
                succeeded = true
                Result.success(DownloadedApk(target, digestHex(digest.digest())))
            } finally {
                connection.disconnect()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            Result.failure(IOException("下载失败，请检查网络", error))
        } finally {
            if (!succeeded) target.delete()
        }
    }

    suspend fun fetchExpectedSha256(url: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val connection = openConnection(url)
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    return@withContext Result.failure(
                        IOException("无法获取安装包校验值，请稍后重试"),
                    )
                }
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                val hash = parseSha256Text(text)
                    ?: return@withContext Result.failure(
                        IOException("无法获取安装包校验值，请稍后重试"),
                    )
                Result.success(hash)
            } finally {
                connection.disconnect()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            Result.failure(IOException("无法获取安装包校验值，请稍后重试", error))
        }
    }

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", userAgent)
        }
}

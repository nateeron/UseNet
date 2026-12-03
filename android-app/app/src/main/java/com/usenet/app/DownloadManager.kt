package com.usenet.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.min

data class DownloadProgress(
    val downloadedBytes: Long,
    val targetBytes: Long,
    val speedMbps: Double,
    val percent: Double,
    val etaSeconds: Double,
    val activeUrl: String,
    val statusMessage: String
)

class DownloadManager {

    private val chunkSize = 64 * 1024

    suspend fun downloadUntil(
        targetBytes: Long,
        urls: List<String>,
        onProgress: (DownloadProgress) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (urls.isEmpty() || targetBytes <= 0L) return@withContext

        var totalDownloaded = 0L
        val startTimeNs = System.nanoTime()
        var lastEmitNs = 0L
        var urlIndex = 0
        val buffer = ByteArray(chunkSize)

        while (currentCoroutineContext().isActive && totalDownloaded < targetBytes) {
            val urlStr = urls[urlIndex % urls.size]
            urlIndex++

            var connection: HttpURLConnection? = null
            try {
                emitProgress(
                    totalDownloaded, targetBytes, startTimeNs, urlStr,
                    "Connecting...", onProgress
                )

                connection = openConnection(urlStr)
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }

                connection.inputStream.use { input ->
                    while (currentCoroutineContext().isActive && totalDownloaded < targetBytes) {
                        val remaining = targetBytes - totalDownloaded
                        val toRead = min(buffer.size.toLong(), remaining).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read == -1) break

                        totalDownloaded += read

                        val nowNs = System.nanoTime()
                        if (nowNs - lastEmitNs >= 200_000_000L || totalDownloaded >= targetBytes) {
                            lastEmitNs = nowNs
                            emitProgress(
                                totalDownloaded, targetBytes, startTimeNs, urlStr,
                                "Downloading...", onProgress
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitProgress(
                    totalDownloaded, targetBytes, startTimeNs, urlStr,
                    "Error: ${e.message ?: e.javaClass.simpleName}, switching URL...",
                    onProgress
                )
                delay(500)
            } finally {
                connection?.disconnect()
            }
        }

        if (totalDownloaded >= targetBytes) {
            emitProgress(
                totalDownloaded, targetBytes, startTimeNs,
                urls[(urlIndex - 1).coerceAtLeast(0) % urls.size],
                "Completed", onProgress
            )
        }
    }

    private fun emitProgress(
        downloaded: Long,
        target: Long,
        startTimeNs: Long,
        url: String,
        status: String,
        onProgress: (DownloadProgress) -> Unit
    ) {
        val elapsedSec = ((System.nanoTime() - startTimeNs) / 1_000_000_000.0).coerceAtLeast(0.001)
        val speedMbps = (downloaded / elapsedSec) * 8.0 / (1024.0 * 1024.0)
        val pct = (downloaded.toDouble() / target.toDouble() * 100.0).coerceIn(0.0, 100.0)
        val bytesPerSec = (speedMbps * 1024.0 * 1024.0) / 8.0
        val etaSec = if (bytesPerSec > 0.0) (target - downloaded).coerceAtLeast(0L) / bytesPerSec else 0.0

        onProgress(
            DownloadProgress(
                downloadedBytes = downloaded,
                targetBytes = target,
                speedMbps = speedMbps,
                percent = pct,
                etaSeconds = etaSec,
                activeUrl = url,
                statusMessage = status
            )
        )
    }

    private fun openConnection(urlStr: String): HttpURLConnection {
        return (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 30_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            useCaches = false
        }
    }
}

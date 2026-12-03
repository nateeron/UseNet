package com.usenet.app

import android.net.TrafficStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

data class DownloadProgress(
    val downloadedBytes: Long,
    val targetBytes: Long,
    val speedMbps: Double,
    val liveSpeedMbps: Double,
    val percent: Double,
    val etaSeconds: Double,
    val activeUrl: String,
    val statusMessage: String,
    val round: Int = 1
)

class DownloadManager {

    private val chunkSize = 64 * 1024

    private fun readSystemTotalBytes(): Long {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
            return -1L
        }
        return rx + tx
    }

    suspend fun downloadUntil(
        targetBytes: Long,
        urls: List<String>,
        concurrency: Int = 4,
        onProgress: (DownloadProgress) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (urls.isEmpty() || targetBytes <= 0L) return@withContext

        val workerCount = concurrency.coerceIn(1, 5)
        val appDownloaded = AtomicLong(0L)
        val sysStartBytes = readSystemTotalBytes()
        val useSystemStats = sysStartBytes >= 0L

        val startTimeNs = System.nanoTime()
        val activeUrlRef = AtomicReference(urls[0])
        val statusRef = AtomicReference("Starting $workerCount channels...")
        val roundCounter = AtomicInteger(0)
        val urlIndexCounter = AtomicInteger(0)
        val activeWorkers = AtomicInteger(0)

        fun currentUsedBytes(): Long {
            val appBytes = appDownloaded.get()
            if (!useSystemStats) return appBytes
            val nowSys = readSystemTotalBytes()
            val sysUsed = if (nowSys >= sysStartBytes) nowSys - sysStartBytes else 0L
            return kotlin.math.max(sysUsed, appBytes)
        }

        coroutineScope {
            // 1-second system-wide speed & ETA monitor using Android TrafficStats
            val monitorJob = launch {
                var prevTimeNs = System.nanoTime()
                var prevUsedBytes = currentUsedBytes()
                var smoothedBytesPerSec = 0.0

                while (isActive) {
                    delay(1000L)
                    val nowNs = System.nanoTime()
                    val nowUsed = currentUsedBytes().coerceAtMost(targetBytes)
                    val deltaSec = ((nowNs - prevTimeNs) / 1_000_000_000.0).coerceAtLeast(0.001)
                    val deltaBytes = (nowUsed - prevUsedBytes).coerceAtLeast(0L)
                    val liveBytesPerSec = deltaBytes / deltaSec

                    prevTimeNs = nowNs
                    prevUsedBytes = nowUsed

                    val elapsedSec = ((nowNs - startTimeNs) / 1_000_000_000.0).coerceAtLeast(0.001)
                    val avgBytesPerSec = nowUsed / elapsedSec

                    smoothedBytesPerSec = when {
                        smoothedBytesPerSec <= 0.0 -> liveBytesPerSec
                        liveBytesPerSec > 0.0 -> (0.35 * liveBytesPerSec) + (0.65 * smoothedBytesPerSec)
                        else -> smoothedBytesPerSec * 0.85
                    }

                    val effectiveBytesPerSec = if (smoothedBytesPerSec > 0.0) smoothedBytesPerSec else avgBytesPerSec
                    val remainingBytes = (targetBytes - nowUsed).coerceAtLeast(0L)
                    val etaSec = if (effectiveBytesPerSec > 0.0) remainingBytes / effectiveBytesPerSec else 0.0

                    val avgMbps = (avgBytesPerSec * 8.0) / 1_000_000.0
                    val liveMbps = (liveBytesPerSec * 8.0) / 1_000_000.0
                    val pct = (nowUsed.toDouble() / targetBytes.toDouble() * 100.0).coerceIn(0.0, 100.0)

                    val runningCh = activeWorkers.get()
                    val msg = if (runningCh > 0) {
                        "Downloading ($runningCh/$workerCount ch, Round #${roundCounter.get()})"
                    } else {
                        statusRef.get()
                    }

                    onProgress(
                        DownloadProgress(
                            downloadedBytes = nowUsed,
                            targetBytes = targetBytes,
                            speedMbps = avgMbps,
                            liveSpeedMbps = liveMbps,
                            percent = pct,
                            etaSeconds = etaSec,
                            activeUrl = activeUrlRef.get(),
                            statusMessage = msg,
                            round = roundCounter.get().coerceAtLeast(1)
                        )
                    )
                }
            }

            try {
                // Launch parallel download channels for steady, uninterrupted throughput
                val workers = (1..workerCount).map { chId ->
                    launch(Dispatchers.IO) {
                        val buffer = ByteArray(chunkSize)
                        while (currentCoroutineContext().isActive && currentUsedBytes() < targetBytes) {
                            val round = roundCounter.incrementAndGet()
                            val idx = urlIndexCounter.getAndIncrement()
                            val urlStr = urls[(idx % urls.size + urls.size) % urls.size]
                            activeUrlRef.set(urlStr)
                            var roundBytes = 0L

                            var connection: HttpURLConnection? = null
                            try {
                                connection = openConnection(urlStr)
                                val code = connection.responseCode
                                if (code !in 200..299) {
                                    throw IllegalStateException("HTTP $code")
                                }

                                activeWorkers.incrementAndGet()
                                try {
                                    statusRef.set("Ch#$chId Round #$round: HTTP $code connected")
                                    connection.inputStream.use { input ->
                                        while (currentCoroutineContext().isActive) {
                                            val usedNow = currentUsedBytes()
                                            if (usedNow >= targetBytes) break
                                            val remaining = (targetBytes - usedNow).coerceAtLeast(1L)
                                            val toRead = min(buffer.size.toLong(), remaining).toInt()
                                            val read = input.read(buffer, 0, toRead)
                                            if (read == -1) break

                                            appDownloaded.addAndGet(read.toLong())
                                            roundBytes += read
                                        }
                                    }
                                } finally {
                                    activeWorkers.decrementAndGet()
                                }

                                if (currentCoroutineContext().isActive && currentUsedBytes() < targetBytes) {
                                    statusRef.set("Ch#$chId Round #$round done (+${FormatUtils.humanReadable(roundBytes)}), looping...")
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                statusRef.set("Ch#$chId error: ${e.message ?: e.javaClass.simpleName}, switching URL...")
                                delay(400)
                            } finally {
                                connection?.disconnect()
                            }
                        }
                    }
                }

                workers.joinAll()

                val finalUsed = currentUsedBytes().coerceAtMost(targetBytes)
                if (finalUsed >= targetBytes) {
                    val doneMsg = "Completed (${FormatUtils.humanReadable(finalUsed)} in ${roundCounter.get()} rounds)"
                    statusRef.set(doneMsg)
                    emitImmediate(finalUsed, targetBytes, startTimeNs, activeUrlRef.get(), doneMsg, roundCounter.get(), onProgress)
                }
            } finally {
                monitorJob.cancel()
            }
        }
    }

    private fun emitImmediate(
        usedBytes: Long,
        target: Long,
        startTimeNs: Long,
        url: String,
        status: String,
        round: Int,
        onProgress: (DownloadProgress) -> Unit
    ) {
        val clamped = usedBytes.coerceAtMost(target)
        val elapsedSec = ((System.nanoTime() - startTimeNs) / 1_000_000_000.0).coerceAtLeast(0.001)
        val avgBytesPerSec = clamped / elapsedSec
        val avgMbps = (avgBytesPerSec * 8.0) / 1_000_000.0
        val pct = (clamped.toDouble() / target.toDouble() * 100.0).coerceIn(0.0, 100.0)
        val remaining = (target - clamped).coerceAtLeast(0L)
        val etaSec = if (avgBytesPerSec > 0.0) remaining / avgBytesPerSec else 0.0

        onProgress(
            DownloadProgress(
                downloadedBytes = clamped,
                targetBytes = target,
                speedMbps = avgMbps,
                liveSpeedMbps = avgMbps,
                percent = pct,
                etaSeconds = etaSec,
                activeUrl = url,
                statusMessage = status,
                round = round
            )
        )
    }

    private fun openConnection(urlStr: String): HttpURLConnection {
        return (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Cache-Control", "no-cache, no-store")
            setRequestProperty("Pragma", "no-cache")
        }
    }
}

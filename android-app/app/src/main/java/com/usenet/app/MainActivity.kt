package com.usenet.app

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.usenet.app.databinding.ActivityMainBinding
import com.usenet.app.databinding.DialogUrlCrudBinding
import com.usenet.app.databinding.ItemUrlRowBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var urlStore: UrlStore
    private val downloadManager = DownloadManager()

    private var downloadJob: Job? = null
    private var isRunning = false

    // ---- Terminal / process log ----
    private val logLines = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var logLastUrl = ""
    private var logLastStatus = ""
    private var logLastStep = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        urlStore = UrlStore(this)

        restoreConfig()
        setupListeners()
        refreshSelectedUrlUi()
        resetMonitorUi(parseTargetBytes())
        log("App ready. Targets: ${urlStore.getUrls().size} URL(s)")
    }

    private fun log(message: String) {
        val line = "[${timeFormat.format(Date())}] $message"
        logLines.addLast(line)
        while (logLines.size > MAX_LOG_LINES) logLines.removeFirst()
        binding.tvTerminal.text = logLines.joinToString("\n")
        binding.scrollTerminal.post { binding.scrollTerminal.fullScroll(android.view.View.FOCUS_DOWN) }
    }

    private fun clearLog() {
        logLines.clear()
        binding.tvTerminal.text = ""
        log("Terminal cleared")
    }

    private fun restoreConfig() {
        binding.etTargetSize.setText(urlStore.getTargetValue())
        if (urlStore.isUnitGb()) {
            binding.toggleUnit.check(R.id.btnUnitGb)
        } else {
            binding.toggleUnit.check(R.id.btnUnitMb)
        }
        val threadBtnId = when (urlStore.getThreads()) {
            1 -> R.id.btnThread1
            2 -> R.id.btnThread2
            3 -> R.id.btnThread3
            5 -> R.id.btnThread5
            else -> R.id.btnThread4
        }
        binding.toggleThreads.check(threadBtnId)
    }

    private fun selectedThreads(): Int {
        return when (binding.toggleThreads.checkedButtonId) {
            R.id.btnThread1 -> 1
            R.id.btnThread2 -> 2
            R.id.btnThread3 -> 3
            R.id.btnThread5 -> 5
            else -> 4
        }
    }

    private fun setupListeners() {
        binding.btnCrudUrls.setOnClickListener {
            showUrlCrudDialog()
        }

        binding.btnSelectUrl.setOnClickListener {
            showSelectUrlDialog()
        }

        binding.btnClearLog.setOnClickListener {
            clearLog()
        }

        binding.btnStartStop.setOnClickListener {
            if (isRunning) {
                stopDownload()
            } else {
                startDownload()
            }
        }
    }

    private fun parseTargetBytes(): Long {
        val raw = binding.etTargetSize.text?.toString()?.trim().orEmpty()
        val value = raw.toDoubleOrNull() ?: return 0L
        if (value <= 0.0) return 0L
        val isGb = binding.toggleUnit.checkedButtonId == R.id.btnUnitGb
        val multiplier = if (isGb) 1024.0 * 1024.0 * 1024.0 else 1024.0 * 1024.0
        return (value * multiplier).toLong()
    }

    private fun startDownload() {
        val targetBytes = parseTargetBytes()
        if (targetBytes <= 0L) {
            Toast.makeText(this, "Please enter a valid target size > 0", Toast.LENGTH_SHORT).show()
            return
        }

        val allUrls = urlStore.getUrls()
        if (allUrls.isEmpty()) {
            Toast.makeText(this, "Please add at least one URL first", Toast.LENGTH_SHORT).show()
            return
        }

        val selectedIndex = urlStore.getSelectedUrlIndex()
        val targetUrls = if (selectedIndex in allUrls.indices) {
            listOf(allUrls[selectedIndex])
        } else {
            allUrls
        }

        val threads = selectedThreads()
        urlStore.setTargetValue(binding.etTargetSize.text?.toString()?.trim() ?: "10")
        urlStore.setUnitGb(binding.toggleUnit.checkedButtonId == R.id.btnUnitGb)
        urlStore.setThreads(threads)

        setRunningState(true)
        resetMonitorUi(targetBytes)

        logLastUrl = ""
        logLastStatus = ""
        logLastStep = -1
        log("START target=${FormatUtils.humanReadable(targetBytes)} ch=$threads mode=${if (targetUrls.size == 1) "single URL" else "auto-rotate ${targetUrls.size} URLs"}")

        downloadJob = lifecycleScope.launch {
            try {
                downloadManager.downloadUntil(
                    targetBytes = targetBytes,
                    urls = targetUrls,
                    concurrency = threads
                ) { progress ->
                    runOnUiThread {
                        updateMonitorUi(progress)
                        logProgress(progress)
                    }
                }
                binding.tvStatus.text = getString(R.string.status_done)
                log("DONE: target reached")
            } catch (_: CancellationException) {
                binding.tvStatus.text = getString(R.string.status_stopped)
                log("CANCELLED: job stopped")
            } finally {
                setRunningState(false)
                log("PROCESS EXIT: download worker finished")
            }
        }
    }

    private fun logProgress(p: DownloadProgress) {
        if (p.activeUrl != logLastUrl) {
            logLastUrl = p.activeUrl
            log("URL -> ${p.activeUrl}")
        }
        // Log on status change or every 5% step to avoid flooding the terminal
        val step = (p.percent / 5.0).toInt()
        if (p.statusMessage != logLastStatus || step != logLastStep) {
            logLastStatus = p.statusMessage
            logLastStep = step
            log(
                String.format(
                    Locale.US,
                    "%s | %s / %s | %.2f Mbps | %.2f%% | ETA %s",
                    p.statusMessage,
                    FormatUtils.humanReadable(p.downloadedBytes),
                    FormatUtils.humanReadable(p.targetBytes),
                    p.speedMbps,
                    p.percent,
                    FormatUtils.formatEta(p.etaSeconds)
                )
            )
        }
    }

    private fun stopDownload() {
        log("STOP requested by user")
        downloadJob?.cancel()
        downloadJob = null
        setRunningState(false)
        binding.tvStatus.text = getString(R.string.status_stopped)
    }

    private fun setRunningState(running: Boolean) {
        isRunning = running
        binding.etTargetSize.isEnabled = !running
        binding.btnUnitMb.isEnabled = !running
        binding.btnUnitGb.isEnabled = !running
        binding.btnThread1.isEnabled = !running
        binding.btnThread2.isEnabled = !running
        binding.btnThread3.isEnabled = !running
        binding.btnThread4.isEnabled = !running
        binding.btnThread5.isEnabled = !running
        binding.btnSelectUrl.isEnabled = !running
        binding.btnCrudUrls.isEnabled = !running

        if (running) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            binding.btnStartStop.text = getString(R.string.btn_stop)
            binding.btnStartStop.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.stop_red))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            binding.btnStartStop.text = getString(R.string.btn_start)
            binding.btnStartStop.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.start_green))
        }
    }

    private fun resetMonitorUi(targetBytes: Long) {
        binding.tvSpeed.text = "0.00 Mbps (0.00 MB/s)"
        binding.tvSpeedLive.text = "Avg System: 0.00 Mbps (0.00 MB/s)"
        binding.tvUsage.text = "0.00 B (0.0000 GB) / ${FormatUtils.humanReadable(targetBytes)}"
        binding.tvRemaining.text = "Remaining: ${FormatUtils.humanReadable(targetBytes)} (${FormatUtils.humanReadableGB(targetBytes)})"
        binding.progressBar.progress = 0
        binding.tvPercent.text = "0.00%"
        binding.tvEta.text = "ETA: --"
        binding.monitorChart.clearData()
    }

    private fun updateMonitorUi(p: DownloadProgress) {
        binding.tvStatus.text = p.statusMessage
        val liveMBs = (p.liveSpeedMbps * 1_000_000.0 / 8.0) / (1024.0 * 1024.0)
        val avgMBs = (p.speedMbps * 1_000_000.0 / 8.0) / (1024.0 * 1024.0)
        binding.tvSpeed.text = String.format(Locale.US, "%.2f Mbps (%.2f MB/s)", p.liveSpeedMbps, liveMBs)
        binding.tvSpeedLive.text = String.format(Locale.US, "Avg System: %.2f Mbps (%.2f MB/s)", p.speedMbps, avgMBs)
        binding.tvUsage.text = "${FormatUtils.humanReadable(p.downloadedBytes)} " +
            "(${FormatUtils.humanReadableGB(p.downloadedBytes)}) / " +
            FormatUtils.humanReadable(p.targetBytes)
        val remainingBytes = (p.targetBytes - p.downloadedBytes).coerceAtLeast(0L)
        binding.tvRemaining.text = "Remaining: ${FormatUtils.humanReadable(remainingBytes)} (${FormatUtils.humanReadableGB(remainingBytes)})"
        binding.progressBar.progress = (p.percent * 100.0).toInt().coerceIn(0, 10000)
        binding.tvPercent.text = String.format(Locale.US, "%.2f%%", p.percent)
        binding.tvEta.text = "ETA: ${FormatUtils.formatEta(p.etaSeconds)}"
        binding.tvActiveUrl.text = "URL: ${p.activeUrl}"
        val remainingPct = (100.0 - p.percent).coerceIn(0.0, 100.0)
        binding.monitorChart.addPoint(p.liveSpeedMbps, remainingPct)
    }

    private fun refreshSelectedUrlUi() {
        val urls = urlStore.getUrls()
        val idx = urlStore.getSelectedUrlIndex()
        val label = if (idx in urls.indices) {
            urls[idx]
        } else {
            getString(R.string.all_urls_auto)
        }
        binding.tvSelectedUrl.text = label
        binding.tvActiveUrl.text = "URL: $label"
    }

    private fun showSelectUrlDialog() {
        val urls = urlStore.getUrls()
        val options = mutableListOf(getString(R.string.all_urls_auto))
        options.addAll(urls)

        val currentIdx = urlStore.getSelectedUrlIndex()
        val checkedItem = if (currentIdx in urls.indices) currentIdx + 1 else 0

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.btn_select_url)
            .setSingleChoiceItems(options.toTypedArray(), checkedItem) { dialog, which ->
                val newIdx = if (which == 0) UrlStore.AUTO_ROTATE_INDEX else which - 1
                urlStore.setSelectedUrlIndex(newIdx)
                refreshSelectedUrlUi()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showUrlCrudDialog() {
        val dialogBinding = DialogUrlCrudBinding.inflate(layoutInflater)
        val urls = urlStore.getUrls()

        lateinit var adapter: UrlCrudAdapter
        adapter = UrlCrudAdapter(
            items = urls,
            onEdit = { position ->
                showEditUrlPrompt(urls[position]) { updated ->
                    if (urlStore.updateUrl(position, updated)) {
                        urls[position] = updated.trim()
                        adapter.notifyItemChanged(position)
                        refreshSelectedUrlUi()
                    }
                }
            },
            onDelete = { position ->
                if (urlStore.deleteUrl(position)) {
                    urls.removeAt(position)
                    adapter.notifyItemRemoved(position)
                    adapter.notifyItemRangeChanged(position, urls.size)
                    refreshSelectedUrlUi()
                }
            }
        )

        dialogBinding.rvUrls.layoutManager = LinearLayoutManager(this)
        dialogBinding.rvUrls.adapter = adapter

        dialogBinding.btnAddUrl.setOnClickListener {
            val newUrl = dialogBinding.etNewUrl.text?.toString()?.trim().orEmpty()
            if (!isValidHttpUrl(newUrl)) {
                Toast.makeText(this, "Invalid URL (must be http:// or https:// with host)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (urlStore.addUrl(newUrl)) {
                urls.add(newUrl)
                adapter.notifyItemInserted(urls.size - 1)
                dialogBinding.etNewUrl.text?.clear()
                refreshSelectedUrlUi()
            }
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.btn_manage_urls)
            .setView(dialogBinding.root)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showEditUrlPrompt(currentUrl: String, onSave: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(currentUrl)
            setSelection(currentUrl.length)
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Edit URL")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val text = input.text.toString().trim()
                if (isValidHttpUrl(text)) {
                    onSave(text)
                } else {
                    Toast.makeText(this, "Invalid URL (must be http:// or https:// with host)", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun isValidHttpUrl(url: String): Boolean {
        return try {
            val uri = java.net.URI(url)
            val scheme = uri.scheme?.lowercase(Locale.US)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    override fun onDestroy() {
        downloadJob?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val MAX_LOG_LINES = 500
    }

    private class UrlCrudAdapter(
        private val items: List<String>,
        private val onEdit: (Int) -> Unit,
        private val onDelete: (Int) -> Unit
    ) : RecyclerView.Adapter<UrlCrudAdapter.VH>() {

        class VH(val binding: ItemUrlRowBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemUrlRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.binding.tvUrlItem.text = items[position]
            holder.binding.btnEditUrl.setOnClickListener {
                @Suppress("DEPRECATION")
                val pos = holder.adapterPosition
                if (pos != RecyclerView.NO_POSITION) onEdit(pos)
            }
            holder.binding.btnDeleteUrl.setOnClickListener {
                @Suppress("DEPRECATION")
                val pos = holder.adapterPosition
                if (pos != RecyclerView.NO_POSITION) onDelete(pos)
            }
        }

        override fun getItemCount(): Int = items.size
    }
}

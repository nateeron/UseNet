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
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var urlStore: UrlStore
    private val downloadManager = DownloadManager()

    private var downloadJob: Job? = null
    private var isRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        urlStore = UrlStore(this)

        restoreConfig()
        setupListeners()
        refreshSelectedUrlUi()
        resetMonitorUi(parseTargetBytes())
    }

    private fun restoreConfig() {
        binding.etTargetSize.setText(urlStore.getTargetValue())
        if (urlStore.isUnitGb()) {
            binding.toggleUnit.check(R.id.btnUnitGb)
        } else {
            binding.toggleUnit.check(R.id.btnUnitMb)
        }
    }

    private fun setupListeners() {
        binding.btnCrudUrls.setOnClickListener {
            showUrlCrudDialog()
        }

        binding.btnSelectUrl.setOnClickListener {
            showSelectUrlDialog()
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

        urlStore.setTargetValue(binding.etTargetSize.text?.toString()?.trim() ?: "10")
        urlStore.setUnitGb(binding.toggleUnit.checkedButtonId == R.id.btnUnitGb)

        setRunningState(true)
        resetMonitorUi(targetBytes)

        downloadJob = lifecycleScope.launch {
            try {
                downloadManager.downloadUntil(
                    targetBytes = targetBytes,
                    urls = targetUrls
                ) { progress ->
                    runOnUiThread {
                        updateMonitorUi(progress)
                    }
                }
                binding.tvStatus.text = getString(R.string.status_done)
            } catch (_: CancellationException) {
                binding.tvStatus.text = getString(R.string.status_stopped)
            } finally {
                setRunningState(false)
            }
        }
    }

    private fun stopDownload() {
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
        binding.tvSpeed.text = "0.00 Mbps"
        binding.tvUsage.text = "0.00 B (0.0000 GB) / ${FormatUtils.humanReadable(targetBytes)}"
        binding.progressBar.progress = 0
        binding.tvPercent.text = "0.00%"
        binding.tvEta.text = "ETA: --"
    }

    private fun updateMonitorUi(p: DownloadProgress) {
        binding.tvStatus.text = p.statusMessage
        binding.tvSpeed.text = String.format(Locale.US, "%.2f Mbps", p.speedMbps)
        binding.tvUsage.text = "${FormatUtils.humanReadable(p.downloadedBytes)} " +
            "(${FormatUtils.humanReadableGB(p.downloadedBytes)}) / " +
            FormatUtils.humanReadable(p.targetBytes)
        binding.progressBar.progress = (p.percent * 100.0).toInt().coerceIn(0, 10000)
        binding.tvPercent.text = String.format(Locale.US, "%.2f%%", p.percent)
        binding.tvEta.text = "ETA: ${FormatUtils.formatEta(p.etaSeconds)}"
        binding.tvActiveUrl.text = "URL: ${p.activeUrl}"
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
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onEdit(pos)
            }
            holder.binding.btnDeleteUrl.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onDelete(pos)
            }
        }

        override fun getItemCount(): Int = items.size
    }
}

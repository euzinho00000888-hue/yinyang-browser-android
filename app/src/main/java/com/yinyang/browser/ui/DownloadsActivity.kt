package com.yinyang.browser.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.yinyang.browser.R
import com.yinyang.browser.databinding.ActivityDownloadsBinding
import com.yinyang.browser.databinding.ItemDownloadBinding
import com.yinyang.browser.downloads.DownloadItem
import com.yinyang.browser.downloads.DownloadState
import com.yinyang.browser.downloads.Downloader

class DownloadsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityDownloadsBinding
    private val adapter = DlAdapter()
    private val listener: () -> Unit = { refresh() }
    private var pendingSave: DownloadItem? = null

    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val item = pendingSave
        pendingSave = null
        if (ok && item != null) saveToPublic(item) else if (!ok) toast(R.string.dl_storage_denied)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.inflateMenu(R.menu.menu_downloads)
        binding.toolbar.setOnMenuItemClickListener { Downloader.clearFinished(); refresh(); true }
        binding.dlList.layoutManager = LinearLayoutManager(this)
        binding.dlList.adapter = adapter
        refresh()
    }

    override fun onStart() {
        super.onStart()
        Downloader.listeners.add(listener)
        refresh()
    }

    override fun onStop() {
        Downloader.listeners.remove(listener)
        super.onStop()
    }

    private fun refresh() {
        val list = Downloader.all()
        adapter.submit(list)
        binding.dlEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()

    private fun saveToPublic(item: DownloadItem) {
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSave = item
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        toast(if (Downloader.saveToPublic(this, item)) R.string.dl_saved else R.string.dl_save_failed)
    }

    private fun open(item: DownloadItem) {
        try { startActivity(Downloader.openIntent(this, item)) }
        catch (_: ActivityNotFoundException) { toast(R.string.dl_no_app) }
    }

    private fun showMore(anchor: View, item: DownloadItem) {
        val pm = PopupMenu(this, anchor)
        if (item.state == DownloadState.DONE) {
            pm.menu.add(0, 1, 0, R.string.dl_share)
            pm.menu.add(0, 2, 1, R.string.dl_save_public)
        }
        pm.menu.add(0, 3, 2, R.string.dl_remove_list)
        pm.menu.add(0, 4, 3, R.string.dl_delete_file)
        pm.setOnMenuItemClickListener { m ->
            when (m.itemId) {
                1 -> startActivity(Intent.createChooser(Downloader.shareIntent(this, item), getString(R.string.dl_share)))
                2 -> saveToPublic(item)
                3 -> { Downloader.remove(item.id, false); refresh() }
                4 -> AlertDialog.Builder(this)
                    .setMessage(R.string.dl_confirm_delete)
                    .setPositiveButton(R.string.remove) { _, _ -> Downloader.remove(item.id, true); refresh() }
                    .setNegativeButton(android.R.string.cancel, null).show()
            }
            true
        }
        pm.show()
    }

    private fun statusText(i: DownloadItem): String {
        val done = Formatter.formatShortFileSize(this, i.downloaded)
        val total = if (i.total > 0) Formatter.formatShortFileSize(this, i.total) else "?"
        return when (i.state) {
            DownloadState.RUNNING -> {
                val speed = if (i.speed > 0) " · " + Formatter.formatShortFileSize(this, i.speed) + "/s" else ""
                "$done de $total$speed"
            }
            DownloadState.QUEUED -> getString(R.string.dl_waiting)
            DownloadState.PAUSED -> getString(R.string.dl_paused) + " · $done de $total"
            DownloadState.DONE -> getString(R.string.dl_done) + " · $done"
            DownloadState.FAILED -> getString(R.string.dl_failed) + (i.error?.let { ": $it" } ?: "")
        }
    }

    private inner class DlAdapter : RecyclerView.Adapter<DlAdapter.VH>() {
        private var items: List<DownloadItem> = emptyList()
        inner class VH(val b: ItemDownloadBinding) : RecyclerView.ViewHolder(b.root)

        fun submit(list: List<DownloadItem>) { items = list; notifyDataSetChanged() }
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(ItemDownloadBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            val b = holder.b
            b.dlName.text = item.fileName
            b.dlStatus.text = statusText(item)
            b.dlMore.setOnClickListener { showMore(it, item) }
            val pct = item.percent
            when {
                item.state == DownloadState.DONE -> b.dlProgress.visibility = View.GONE
                else -> {
                    b.dlProgress.visibility = View.VISIBLE
                    if (pct >= 0) { b.dlProgress.isIndeterminate = false; b.dlProgress.setProgressCompat(pct, false) }
                    else b.dlProgress.isIndeterminate = item.state == DownloadState.RUNNING
                }
            }
            when (item.state) {
                DownloadState.RUNNING, DownloadState.QUEUED -> {
                    b.dlAction.setText(R.string.dl_pause)
                    b.dlAction.setOnClickListener { Downloader.pause(item.id); refresh() }
                }
                DownloadState.PAUSED -> {
                    b.dlAction.setText(R.string.dl_resume)
                    b.dlAction.setOnClickListener { Downloader.resume(item.id); refresh() }
                }
                DownloadState.FAILED -> {
                    b.dlAction.setText(R.string.dl_retry)
                    b.dlAction.setOnClickListener { Downloader.resume(item.id); refresh() }
                }
                DownloadState.DONE -> {
                    b.dlAction.setText(R.string.dl_open)
                    b.dlAction.setOnClickListener { open(item) }
                }
            }
        }
    }
}

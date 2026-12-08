package com.yinyang.browser.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.yinyang.browser.data.Library
import com.yinyang.browser.data.SiteStore
import com.yinyang.browser.databinding.ActivityLibraryBinding
import com.yinyang.browser.R

/** Favoritos e histórico (mesma tela, modo escolhido por extra). */
class LibraryActivity : AppCompatActivity() {
    private lateinit var binding: ActivityLibraryBinding
    private lateinit var store: SiteStore
    private lateinit var adapter: SiteAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLibraryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val history = intent.getBooleanExtra(EXTRA_HISTORY, false)
        store = if (history) Library.history else Library.bookmarks
        binding.toolbar.title = getString(if (history) R.string.history_title else R.string.bookmarks_title)
        binding.txtEmpty.text = getString(if (history) R.string.history_empty else R.string.bookmarks_empty)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.inflateMenu(R.menu.menu_library)
        binding.toolbar.setOnMenuItemClickListener {
            AlertDialog.Builder(this)
                .setMessage(R.string.confirm_clear_list)
                .setPositiveButton(R.string.clear_all) { _, _ -> store.clear(); refresh() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }
        adapter = SiteAdapter(
            onClick = { site ->
                setResult(RESULT_OK, Intent().putExtra(EXTRA_URL, site.url))
                finish()
            },
            onDelete = { site -> store.remove(site.url); refresh() }
        )
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })
        refresh()
    }

    private fun refresh() {
        val q = binding.searchInput.text.toString().trim().lowercase()
        val list = store.all().filter { q.isEmpty() || it.title.lowercase().contains(q) || it.url.lowercase().contains(q) }
        adapter.submit(list)
        binding.txtEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    companion object {
        const val EXTRA_HISTORY = "history"
        const val EXTRA_URL = "url"
    }
}

package com.yinyang.browser.ui

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.yinyang.browser.R
import com.yinyang.browser.databinding.ActivityExtensionsBinding
import com.yinyang.browser.databinding.DialogNewExtensionBinding
import com.yinyang.browser.databinding.ItemExtensionBinding
import com.yinyang.browser.ext.Extension
import com.yinyang.browser.ext.ExtensionManager

class ExtensionsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityExtensionsBinding
    private val adapter = ExtAdapter()

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFile(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityExtensionsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.inflateMenu(R.menu.menu_extensions)
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_create -> showCreateDialog()
                R.id.action_import -> picker.launch(arrayOf("*/*"))
            }
            true
        }
        binding.extList.layoutManager = LinearLayoutManager(this)
        binding.extList.adapter = adapter
        refresh()
    }

    private fun refresh() { adapter.submit(ExtensionManager.all()) }

    private fun importFile(uri: Uri) {
        try {
            val name = queryName(uri)
            val ext = if (name.endsWith(".zip") || name.endsWith(".yyext")) {
                ExtensionManager.installFromZip(uri)
            } else {
                val text = contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                ExtensionManager.installUserScript(text, name.removeSuffix(".user.js").removeSuffix(".js"))
            }
            Toast.makeText(this, "Extensão instalada: ${ext.name}", Toast.LENGTH_SHORT).show()
            refresh()
        } catch (e: Exception) {
            Toast.makeText(this, "Não foi possível instalar: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) return c.getString(idx).orEmpty().lowercase()
        }
        return uri.lastPathSegment.orEmpty().lowercase()
    }

    private fun showCreateDialog() {
        val d = DialogNewExtensionBinding.inflate(LayoutInflater.from(this))
        AlertDialog.Builder(this)
            .setTitle(R.string.ext_create)
            .setView(d.root)
            .setPositiveButton(R.string.ext_save) { _, _ ->
                val css = d.extFieldCss.text.toString()
                val js = d.extFieldJs.text.toString()
                if (css.isBlank() && js.isBlank()) {
                    Toast.makeText(this, R.string.ext_empty, Toast.LENGTH_SHORT).show()
                } else {
                    ExtensionManager.installFromFields(
                        d.extFieldName.text.toString(), d.extFieldMatches.text.toString(), css, js
                    )
                    refresh()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private inner class ExtAdapter : RecyclerView.Adapter<ExtAdapter.VH>() {
        private var items: List<Extension> = emptyList()
        inner class VH(val b: ItemExtensionBinding) : RecyclerView.ViewHolder(b.root)

        fun submit(list: List<Extension>) { items = list; notifyDataSetChanged() }
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(ItemExtensionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: VH, position: Int) {
            val e = items[position]
            val b = holder.b
            b.extName.text = e.name
            b.extDesc.text = e.description
            b.extMeta.text = "v${e.version} · ${e.author} · ${if (e.builtIn) "embutida" else if (e.userScript) "userscript" else "instalada"}"
            b.extSwitch.setOnCheckedChangeListener(null)
            b.extSwitch.isChecked = ExtensionManager.isEnabled(e)
            b.extSwitch.setOnCheckedChangeListener { _, on -> ExtensionManager.setEnabled(e, on) }
            b.extDelete.visibility = if (e.builtIn) View.GONE else View.VISIBLE
            b.extDelete.setOnClickListener {
                AlertDialog.Builder(this@ExtensionsActivity)
                    .setMessage("Remover \"${e.name}\"?")
                    .setPositiveButton(R.string.remove) { _, _ -> ExtensionManager.remove(e); refresh() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }
}

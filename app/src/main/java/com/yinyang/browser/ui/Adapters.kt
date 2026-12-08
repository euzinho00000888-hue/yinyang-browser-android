package com.yinyang.browser.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.RecyclerView
import com.yinyang.browser.data.Site
import com.yinyang.browser.databinding.ItemActionBinding
import com.yinyang.browser.databinding.ItemShortcutBinding
import com.yinyang.browser.databinding.ItemSiteBinding
import com.yinyang.browser.databinding.ItemSuggestionBinding
import com.yinyang.browser.databinding.ItemTabBinding
import com.yinyang.browser.security.UrlUtils
import com.yinyang.browser.web.BrowserTab

class ShortcutAdapter(private val onClick: (Site) -> Unit) : RecyclerView.Adapter<ShortcutAdapter.VH>() {
    private var items: List<Site> = emptyList()
    class VH(val b: ItemShortcutBinding) : RecyclerView.ViewHolder(b.root)

    fun submit(list: List<Site>) { items = list; notifyDataSetChanged() }
    override fun getItemCount() = items.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemShortcutBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val s = items[position]
        holder.b.txtLetter.text = UrlUtils.firstLetter(s.title, s.url)
        holder.b.txtLabel.text = s.title.ifBlank { UrlUtils.displayHost(s.url) }
        holder.b.root.setOnClickListener { onClick(s) }
    }
}

class SuggestionAdapter(private val onClick: (String) -> Unit) : RecyclerView.Adapter<SuggestionAdapter.VH>() {
    data class Item(val text: String, val isUrl: Boolean)
    private var items: List<Item> = emptyList()
    class VH(val b: ItemSuggestionBinding) : RecyclerView.ViewHolder(b.root)

    fun submit(list: List<Item>) { items = list; notifyDataSetChanged() }
    override fun getItemCount() = items.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemSuggestionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val it = items[position]
        holder.b.txtSuggestion.text = it.text
        holder.b.imgKind.setImageResource(if (it.isUrl) com.yinyang.browser.R.drawable.ic_history else com.yinyang.browser.R.drawable.ic_search)
        holder.b.root.setOnClickListener { _ -> onClick(it.text) }
    }
}

class TabAdapter(
    private val tabs: List<BrowserTab>,
    private val currentId: () -> Long?,
    private val onSelect: (BrowserTab) -> Unit,
    private val onClose: (BrowserTab) -> Unit
) : RecyclerView.Adapter<TabAdapter.VH>() {
    class VH(val b: ItemTabBinding) : RecyclerView.ViewHolder(b.root)

    override fun getItemCount() = tabs.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemTabBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val t = tabs[position]
        val b = holder.b
        b.txtTitle.text = t.title.ifBlank { if (t.isHome) "Nova aba" else UrlUtils.displayHost(t.url) }
        b.txtUrl.text = if (t.isHome) (if (t.isPrivate) "Aba Yang (privada)" else "Início") else UrlUtils.displayHost(t.url)
        b.txtLetter.text = if (t.isHome) "☯" else UrlUtils.firstLetter(t.title, t.url)
        b.imgPriv.visibility = if (t.isPrivate) View.VISIBLE else View.GONE
        val dp = b.root.resources.displayMetrics.density
        b.cardTab.strokeWidth = if (t.id == currentId()) (3 * dp).toInt() else dp.toInt()
        b.cardTab.setOnClickListener { onSelect(t) }
        b.btnCloseTab.setOnClickListener { onClose(t) }
    }
}

data class ActionItem(
    val label: String,
    @DrawableRes val icon: Int,
    val active: Boolean = false,
    val onClick: () -> Unit
)

class ActionAdapter(private val items: List<ActionItem>, private val afterClick: () -> Unit) :
    RecyclerView.Adapter<ActionAdapter.VH>() {
    class VH(val b: ItemActionBinding) : RecyclerView.ViewHolder(b.root)

    override fun getItemCount() = items.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemActionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val a = items[position]
        holder.b.imgAction.setImageResource(a.icon)
        holder.b.txtAction.text = a.label
        holder.b.root.isActivated = a.active
        holder.b.root.setOnClickListener { afterClick(); a.onClick() }
    }
}

class SiteAdapter(
    private val onClick: (Site) -> Unit,
    private val onDelete: (Site) -> Unit
) : RecyclerView.Adapter<SiteAdapter.VH>() {
    private var items: List<Site> = emptyList()
    class VH(val b: ItemSiteBinding) : RecyclerView.ViewHolder(b.root)

    fun submit(list: List<Site>) { items = list; notifyDataSetChanged() }
    override fun getItemCount() = items.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemSiteBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val s = items[position]
        holder.b.txtLetter.text = UrlUtils.firstLetter(s.title, s.url)
        holder.b.txtTitle.text = s.title.ifBlank { UrlUtils.displayHost(s.url) }
        holder.b.txtUrl.text = s.url
        holder.b.root.setOnClickListener { onClick(s) }
        holder.b.btnDelete.setOnClickListener { onDelete(s) }
    }
}

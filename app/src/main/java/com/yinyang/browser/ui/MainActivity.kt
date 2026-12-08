package com.yinyang.browser.ui

import android.Manifest
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import androidx.webkit.JavaScriptReplyProxy
import android.hardware.Sensor
import android.hardware.SensorManager
import android.view.GestureDetector
import android.view.MotionEvent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.snackbar.Snackbar
import com.yinyang.browser.R
import com.yinyang.browser.Tao
import com.yinyang.browser.ThemeManager
import com.yinyang.browser.data.Library
import com.yinyang.browser.data.Prefs
import com.yinyang.browser.data.SearchEngines
import com.yinyang.browser.data.Site
import com.yinyang.browser.databinding.ActivityMainBinding
import com.yinyang.browser.databinding.SheetMenuBinding
import com.yinyang.browser.databinding.SheetShieldBinding
import com.yinyang.browser.databinding.SheetTabsBinding
import com.yinyang.browser.ext.ExtensionManager
import com.yinyang.browser.security.AdBlocker
import com.yinyang.browser.security.AppLock
import com.yinyang.browser.security.SitePolicy
import com.yinyang.browser.share.ScreenCaptureService
import com.yinyang.browser.share.ScreenShare
import com.yinyang.browser.downloads.Downloader
import com.yinyang.browser.security.UrlUtils
import com.yinyang.browser.web.BrowserHost
import com.yinyang.browser.web.BrowserTab
import com.yinyang.browser.web.InternalPages
import com.yinyang.browser.web.TabManager
import com.yinyang.browser.web.WebViewFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

class MainActivity : AppCompatActivity(), BrowserHost {

    private lateinit var b: ActivityMainBinding
    private lateinit var tabs: TabManager
    private val handler = Handler(Looper.getMainLooper())

    private val suggestionAdapter = SuggestionAdapter { submit(it) }
    private val shortcutAdapter = ShortcutAdapter { loadInCurrent(it.url) }
    private var suggestJob: Job? = null
    private var suppressWatcher = false
    private var homeWasVisible = false

    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var permissionContinuation: ((Boolean) -> Unit)? = null
    private var zen = false
    private var shake: ShakeDetector? = null

    private class PendingShare(val tab: BrowserTab, val reply: JavaScriptReplyProxy, val fps: Int)
    private var pendingShare: PendingShare? = null

    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val ps = pendingShare
        pendingShare = null
        ScreenShare.pending = false
        if (ps == null) return@registerForActivityResult
        val data = r.data
        if (r.resultCode != RESULT_OK || data == null || !tabs.tabs.contains(ps.tab)) {
            ScreenShare.deny(ps.reply)
            return@registerForActivityResult
        }
        ScreenShare.begin(ps.tab.id, ps.reply)
        val intent = Intent(this, ScreenCaptureService::class.java)
            .putExtra(ScreenCaptureService.EXTRA_CODE, r.resultCode)
            .putExtra(ScreenCaptureService.EXTRA_DATA, data)
            .putExtra(ScreenCaptureService.EXTRA_FPS, ps.fps)
        ContextCompat.startForegroundService(this, intent)
    }

    // ---------- Activity result launchers ----------
    private val libraryLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringExtra(LibraryActivity.EXTRA_URL)?.let { loadInCurrent(it) }
    }
    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        fileCallback = null
    }
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val cont = permissionContinuation
        permissionContinuation = null
        cont?.invoke(result.values.all { it })
    }

    private val breakRunnable = object : Runnable {
        override fun run() {
            Snackbar.make(b.root, Tao.breakReminder(), Snackbar.LENGTH_LONG).show()
            scheduleBreak()
        }
    }

    // ---------- Ciclo de vida ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        tabs = TabManager(this, this)

        setupBars()
        setupUrlBar()
        setupHome()
        setupFindBar()
        b.suggestions.layoutManager = LinearLayoutManager(this)
        b.suggestions.adapter = suggestionAdapter
        b.btnUnlock.setOnClickListener { requestUnlock() }
        b.webContainer.canRefresh = { tabs.current?.isHome == false }
        b.webContainer.onRefresh = { tabs.current?.webView?.reload() }
        b.zenExit.setOnClickListener { setZen(false) }
        b.sharingBar.setOnClickListener { ScreenShare.stop(true) }
        ScreenShare.onChanged = { runOnUiThread { if (!isDestroyed) updateUi() } }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })

        val intentUrl = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString
        val saved = if (Prefs.restoreTabs) tabs.restoreSaved() else null
        if (saved != null) {
            saved.first.forEach { url -> newTab(url, false, select = false) }
            val active = tabs.tabs.firstOrNull { it.url == saved.second } ?: tabs.tabs.first()
            selectTab(active)
        } else {
            newTab(null, false)
        }
        if (intentUrl != null && (intentUrl.startsWith("http://") || intentUrl.startsWith("https://"))) {
            newTab(intentUrl, false)
        }
        if (intent?.action == ACTION_PANIC) panic()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_PANIC) { panic(); return }
        val url = intent.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        if (url.startsWith("http://") || url.startsWith("https://")) newTab(url, false)
    }

    override fun onStart() {
        super.onStart()
        val now = System.currentTimeMillis()
        if (Prefs.appLock && (!unlocked || now - lastStop > LOCK_GRACE_MS)) {
            unlocked = false
            b.lockOverlay.visibility = View.VISIBLE
            requestUnlock()
        } else {
            b.lockOverlay.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        ThemeManager.apply()
        tabs.current?.webView?.onResume()
        scheduleBreak()
        if (Prefs.panicShake) {
            val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val det = ShakeDetector { panic() }
            shake = det
            sm.registerListener(det, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_UI)
        }
        updateUi()
    }

    override fun onPause() {
        shake?.let { (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(it) }
        shake = null
        tabs.saveState()
        AdBlocker.persistStats()
        // Compartilhando a tela, a página precisa continuar rodando mesmo com o app em segundo plano.
        if (!ScreenShare.active) tabs.current?.webView?.onPause()
        handler.removeCallbacks(breakRunnable)
        super.onPause()
    }

    override fun onStop() {
        lastStop = System.currentTimeMillis()
        super.onStop()
    }

    override fun onDestroy() {
        suggestJob?.cancel()
        ScreenShare.onChanged = null
        ScreenShare.stop(false)
        if (isFinishing) {
            if (Prefs.clearOnExit) clearBrowsingData()
            tabs.destroyAll()
        } else {
            tabs.destroyAll()
        }
        super.onDestroy()
    }

    private fun scheduleBreak() {
        handler.removeCallbacks(breakRunnable)
        val min = Prefs.breakReminderMinutes
        if (min > 0) handler.postDelayed(breakRunnable, min * 60_000L)
    }

    private fun requestUnlock() {
        AppLock.authenticate(this, "Desbloquear Yin&Yang",
            onSuccess = { unlocked = true; b.lockOverlay.visibility = View.GONE },
            onFail = { /* continua bloqueado; o botão tenta de novo */ })
    }

    private fun handleBack() {
        val tab = tabs.current
        when {
            fullscreenView != null -> hideFullscreen()
            b.findBar.visibility == View.VISIBLE -> closeFind()
            b.urlInput.hasFocus() -> { b.urlInput.clearFocus() }
            zen -> setZen(false)
            tab != null && !tab.isHome && tab.webView.canGoBack() -> tab.webView.goBack()
            tabs.tabs.size > 1 && tab != null -> closeTabAndSelect(tab)
            else -> finish()
        }
    }

    // ---------- Barras ----------
    private fun setupBars() {
        b.btnBack.setOnClickListener { tabs.current?.let { if (it.webView.canGoBack()) it.webView.goBack() } }
        b.btnForward.setOnClickListener { tabs.current?.let { if (it.webView.canGoForward()) it.webView.goForward() } }
        b.btnHome.setOnClickListener { goHome() }
        b.btnTabs.setOnClickListener { showTabs() }
        b.btnMenu.setOnClickListener { showMenu() }
        b.btnReload.setOnClickListener {
            val tab = tabs.current ?: return@setOnClickListener
            if (tab.loading) tab.webView.stopLoading() else if (!tab.isHome) tab.webView.reload()
        }
        val logoGestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { showShield(); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean { toggleYinYang(); return true }
        })
        b.logo.setOnTouchListener { _, ev -> logoGestures.onTouchEvent(ev) }
        b.logo.setOnClickListener { showShield() } // acessibilidade
        b.txtBlocked.setOnClickListener { showShield() }
    }

    private fun setupUrlBar() {
        b.urlInput.setOnFocusChangeListener { _, focused ->
            val tab = tabs.current
            if (focused) {
                setUrlText(tab?.url.orEmpty())
                b.urlInput.post { b.urlInput.selectAll() }
                b.btnClearUrl.visibility = View.VISIBLE
                onTyped(b.urlInput.text.toString())
            } else {
                b.btnClearUrl.visibility = View.GONE
                b.suggestions.visibility = View.GONE
                hideKeyboard()
                updateUi()
            }
        }
        b.urlInput.setOnEditorActionListener { v, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO || (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {
                submit(v.text.toString()); true
            } else false
        }
        b.urlInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (!suppressWatcher && b.urlInput.hasFocus()) onTyped(s.toString())
            }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, bf: Int, c: Int) {}
        })
        b.btnClearUrl.setOnClickListener { setUrlText(""); onTyped("") }
    }

    private fun setupHome() {
        val home = b.homeView
        home.quickGrid.layoutManager = GridLayoutManager(this, 4)
        home.quickGrid.adapter = shortcutAdapter
        home.homeSearch.setOnClickListener { focusUrlBar() }
        home.homeLogo.spinDuration = 20_000L
        home.homeLogo.setOnClickListener { home.homeQuote.text = Tao.random() }
    }

    private fun setUrlText(text: String) {
        suppressWatcher = true
        b.urlInput.setText(text)
        b.urlInput.setSelection(b.urlInput.text.length)
        suppressWatcher = false
    }

    private fun focusUrlBar() {
        b.urlInput.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(b.urlInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(b.urlInput.windowToken, 0)
    }

    private fun submit(text: String) {
        val url = UrlUtils.fromInput(text)
        if (url == null) {
            if (text.isNotBlank()) toast("Endereço bloqueado por segurança")
            return
        }
        b.urlInput.clearFocus()
        loadInCurrent(url)
    }

    private fun loadInCurrent(url: String) {
        val tab = tabs.current ?: newTab(null, false)
        b.urlInput.clearFocus()
        tabs.load(tab, url)
        updateUi()
    }

    private fun goHome() {
        val tab = tabs.current ?: return
        tab.url = ""
        tab.host = ""
        tab.title = ""
        tab.webView.loadUrl("about:blank")
        updateUi()
    }

    // ---------- Sugestões ----------
    private fun onTyped(query: String) {
        suggestJob?.cancel()
        val q = query.trim()
        val tab = tabs.current
        val local = (Library.bookmarks.all() + Library.history.all())
            .filter { q.isNotEmpty() && (it.url.contains(q, true) || it.title.contains(q, true)) }
            .distinctBy { it.url }.take(4)
            .map { SuggestionAdapter.Item(it.url, true) }
        val recent = if (q.isEmpty()) Library.history.all().take(6).map { SuggestionAdapter.Item(it.url, true) } else emptyList()
        suggestionAdapter.submit(local + recent)
        b.suggestions.visibility = if (b.urlInput.hasFocus()) View.VISIBLE else View.GONE
        if (q.length >= 2 && Prefs.suggestions && tab?.isPrivate != true && !q.contains("://")) {
            suggestJob = lifecycleScope.launch {
                delay(250)
                val remote = withContext(Dispatchers.IO) { SuggestionClient.fetch(q) }
                if (b.urlInput.hasFocus()) {
                    suggestionAdapter.submit(local + remote.map { SuggestionAdapter.Item(it, false) })
                }
            }
        }
    }

    // ---------- Abas ----------
    private fun newTab(url: String?, isPrivate: Boolean, select: Boolean = true): BrowserTab {
        val tab = tabs.create(null, isPrivate)
        attach(tab)
        if (!url.isNullOrEmpty()) tabs.load(tab, url)
        if (select) selectTab(tab)
        return tab
    }

    private fun attach(tab: BrowserTab) {
        tab.webView.visibility = View.GONE
        b.webContainer.addView(
            tab.webView,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
    }

    private fun selectTab(tab: BrowserTab) {
        tabs.select(tab)
        b.urlInput.clearFocus()
        homeWasVisible = false
        updateUi()
    }

    private fun closeTabAndSelect(tab: BrowserTab) {
        val next = tabs.close(tab)
        if (next == null) newTab(null, false) else selectTab(next)
    }

    // ---------- Atualização da interface ----------
    private fun updateUi() {
        b.sharingBar.visibility = if (ScreenShare.active) View.VISIBLE else View.GONE
        val tab = tabs.current ?: return
        val home = tab.isHome
        tab.webView.visibility = if (home) View.GONE else View.VISIBLE
        b.homeView.root.visibility = if (home) View.VISIBLE else View.GONE
        if (home && !homeWasVisible) refreshHome(tab)
        homeWasVisible = home
        b.homeView.homeLogo.setSpinning(home && !zen)

        if (!b.urlInput.hasFocus()) {
            setUrlText(if (home) "" else UrlUtils.displayHost(tab.url))
        }
        b.imgLock.visibility = if (home) View.GONE else View.VISIBLE
        b.imgLock.setImageResource(if (UrlUtils.isHttps(tab.url)) R.drawable.ic_lock else R.drawable.ic_lock_open)
        b.imgPrivate.visibility = if (tab.isPrivate) View.VISIBLE else View.GONE
        b.logo.inverted = tab.isPrivate

        val busy = tab.loading && tab.progress < 100
        b.progress.visibility = if (busy) View.VISIBLE else View.INVISIBLE
        b.progress.setProgressCompat(tab.progress, true)
        b.logo.setSpinning(busy)
        b.btnReload.setImageResource(if (tab.loading) R.drawable.ic_close else R.drawable.ic_refresh)

        val blocked = tab.blocked.get() + tab.popupsBlocked
        b.txtBlocked.visibility = if (blocked > 0 && !home) View.VISIBLE else View.GONE
        b.txtBlocked.text = blocked.toString()

        b.btnBack.alpha = if (tab.webView.canGoBack() && !home) 1f else 0.35f
        b.btnForward.alpha = if (tab.webView.canGoForward()) 1f else 0.35f
        b.txtTabCount.text = tabs.tabs.size.toString()
        updateSecureFlag(tab)
    }

    private fun updateSecureFlag(tab: BrowserTab) {
        if (Prefs.appLock || tab.isPrivate) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun refreshHome(tab: BrowserTab) {
        val h = b.homeView
        h.homeLogo.inverted = tab.isPrivate
        h.homeSearchHint.text = "Pesquisar com ${SearchEngines.current().name}"
        h.homeQuote.visibility = if (Prefs.showQuote) View.VISIBLE else View.GONE
        h.homeQuote.text = if (tab.isPrivate) "Aba Yang: nada fica guardado." else Tao.random()

        val blocked = AdBlocker.blockedTotal.get()
        val allowed = AdBlocker.allowedTotal.get()
        val total = blocked + allowed
        val yang = if (total == 0L) 1f else (blocked.toFloat() / total).coerceIn(0.03f, 0.97f)
        val yin = if (total == 0L) 1f else 1f - yang
        (h.balanceYang.layoutParams as LinearLayout.LayoutParams).weight = yang
        (h.balanceYin.layoutParams as LinearLayout.LayoutParams).weight = yin
        h.balanceYang.requestLayout()
        h.txtBalanceStats.text = "☯ Yang bloqueou $blocked · Yin permitiu $allowed"

        h.quickGrid.visibility = if (tab.isPrivate) View.GONE else View.VISIBLE
        h.txtPrivateInfo.visibility = if (tab.isPrivate) View.VISIBLE else View.GONE
        shortcutAdapter.submit(
            Library.bookmarks.all().take(8).ifEmpty {
                listOf(
                    Site("Fóruns", InternalPages.FORUM_URL, 0),
                    Site("DuckDuckGo", "https://duckduckgo.com", 0),
                    Site("Wikipédia", "https://pt.wikipedia.org", 0),
                    Site("OpenStreetMap", "https://www.openstreetmap.org", 0),
                    Site("GitHub", "https://github.com", 0),
                    Site("Hacker News", "https://news.ycombinator.com", 0),
                    Site("Archive.org", "https://archive.org", 0),
                    Site("Proton", "https://proton.me", 0),
                )
            }
        )
    }

    // ---------- Busca na página ----------
    private fun setupFindBar() {
        b.findInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val wv = tabs.current?.webView ?: return
                val q = s.toString()
                if (q.isEmpty()) { wv.clearMatches(); b.findCount.text = "" } else wv.findAllAsync(q)
            }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, bf: Int, c: Int) {}
        })
        b.findNext.setOnClickListener { tabs.current?.webView?.findNext(true) }
        b.findPrev.setOnClickListener { tabs.current?.webView?.findNext(false) }
        b.findClose.setOnClickListener { closeFind() }
    }

    private fun openFind() {
        val tab = tabs.current ?: return
        if (tab.isHome) return
        tab.webView.setFindListener { active, count, _ ->
            b.findCount.text = if (count == 0) "0" else "${active + 1}/$count"
        }
        b.findBar.visibility = View.VISIBLE
        b.findInput.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(b.findInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeFind() {
        tabs.current?.webView?.clearMatches()
        b.findBar.visibility = View.GONE
        b.findInput.setText("")
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(b.findInput.windowToken, 0)
    }

    companion object {
        const val ACTION_PANIC = "com.yinyang.browser.PANIC"
        private const val LOCK_GRACE_MS = 20_000L
        private var lastStop = 0L
        private var unlocked = false
    }

    // ---------- Folhas (bottom sheets) ----------
    private fun showTabs() {
        val dialog = BottomSheetDialog(this)
        val s = SheetTabsBinding.inflate(layoutInflater)
        dialog.setContentView(s.root)
        lateinit var adapter: TabAdapter
        fun title() { s.txtTabsTitle.text = "Abas (${tabs.tabs.size})" }
        adapter = TabAdapter(
            tabs.tabs,
            { tabs.current?.id },
            { tab -> selectTab(tab); dialog.dismiss() },
            { tab ->
                closeTabAndSelect(tab)
                title()
                adapter.notifyDataSetChanged()
                if (tabs.tabs.size <= 1 && tab.isHome) dialog.dismiss()
            }
        )
        title()
        s.tabsList.layoutManager = GridLayoutManager(this, 2)
        s.tabsList.adapter = adapter
        s.btnNewTab.setOnClickListener { dialog.dismiss(); newTab(null, false); focusUrlBar() }
        s.btnNewPrivate.setOnClickListener { dialog.dismiss(); newTab(null, true); focusUrlBar() }
        s.btnCloseAll.setOnClickListener {
            dialog.dismiss()
            tabs.tabs.toList().forEach { tabs.close(it) }
            newTab(null, false)
        }
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun showMenu() {
        val tab = tabs.current ?: return
        val dialog = BottomSheetDialog(this)
        val s = SheetMenuBinding.inflate(layoutInflater)
        dialog.setContentView(s.root)
        val page = !tab.isHome
        val bookmarked = page && Library.bookmarks.contains(tab.url)
        val items = ArrayList<ActionItem>()
        items += ActionItem("Nova aba", R.drawable.ic_add) { newTab(null, false); focusUrlBar() }
        items += ActionItem("Aba Yang (privada)", R.drawable.ic_tab_private) { newTab(null, true); focusUrlBar() }
        if (page) items += ActionItem(if (bookmarked) "Remover favorito" else "Favoritar",
            if (bookmarked) R.drawable.ic_star else R.drawable.ic_star_border, bookmarked) { toggleBookmark(tab) }
        items += ActionItem("Favoritos", R.drawable.ic_bookmark) { openLibrary(false) }
        items += ActionItem("Histórico", R.drawable.ic_history) { openLibrary(true) }
        items += ActionItem("Downloads", R.drawable.ic_download) { openDownloads() }
        items += ActionItem("Fóruns", R.drawable.ic_forum) { loadInCurrent(InternalPages.FORUM_URL) }
        items += ActionItem("Extensões", R.drawable.ic_extension) { startActivity(Intent(this, ExtensionsActivity::class.java)) }
        if (page) {
            items += ActionItem("Compartilhar", R.drawable.ic_share) { shareUrl(tab) }
            items += ActionItem("Copiar link", R.drawable.ic_copy) { copyUrl(tab) }
            items += ActionItem("Buscar na página", R.drawable.ic_search) { openFind() }
            items += ActionItem("Modo leitura", R.drawable.ic_reader) { runAssetScript("scripts/reader.js") }
            items += ActionItem("Site desktop", R.drawable.ic_desktop, tab.desktop) {
                WebViewFactory.applyDesktop(this, tab, !tab.desktop); tab.webView.reload()
            }
            items += ActionItem("Escurecer (Yang)", R.drawable.ic_dark_mode, "dark" in tab.quickStyles) {
                toggleQuickStyle(tab, "dark", DARK_CSS)
            }
            items += ActionItem("Monocromo", R.drawable.ic_contrast, "mono" in tab.quickStyles) {
                toggleQuickStyle(tab, "mono", "html{filter:grayscale(1)!important}")
            }
            items += ActionItem("Imprimir / PDF", R.drawable.ic_print) { printPage(tab) }
        }
        items += ActionItem("Modo paranoico", R.drawable.ic_shield, Prefs.paranoid) { toggleParanoid() }
        items += ActionItem("Modo Zen", R.drawable.ic_zen) { setZen(true) }
        items += ActionItem("Pânico", R.drawable.ic_panic) { confirmPanic() }
        items += ActionItem("Limpar dados", R.drawable.ic_delete) { confirmClearData() }
        items += ActionItem("Configurações", R.drawable.ic_settings) { startActivity(Intent(this, SettingsActivity::class.java)) }
        s.menuGrid.layoutManager = GridLayoutManager(this, 4)
        s.menuGrid.adapter = ActionAdapter(items) { dialog.dismiss() }
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun showShield() {
        val tab = tabs.current ?: return
        val dialog = BottomSheetDialog(this)
        val s = SheetShieldBinding.inflate(layoutInflater)
        dialog.setContentView(s.root)
        if (tab.isHome) {
            s.shieldHost.text = "Escudo Yang"
            s.shieldConnection.text = "Proteção geral do navegador"
            s.shieldCounts.text = "Total bloqueado: ${AdBlocker.blockedTotal.get()} rastreadores e anúncios."
            s.switchProtect.visibility = View.GONE
            s.shieldExtensions.text = ""
        } else {
            val host = tab.host
            s.shieldHost.text = UrlUtils.displayHost(tab.url)
            s.shieldConnection.text = when {
                UrlUtils.isHttps(tab.url) -> "🔒 Conexão segura (HTTPS)"
                UrlUtils.isHttp(tab.url) -> "⚠ Conexão não segura (HTTP)"
                else -> "Página interna"
            }
            s.shieldCounts.text = "Nesta página: ${tab.blocked.get()} rastreadores/anúncios bloqueados" +
                if (tab.popupsBlocked > 0) " e ${tab.popupsBlocked} pop-up(s)." else "."
            if (Prefs.paranoid) {
                s.shieldConnection.text = s.shieldConnection.text.toString() + " · modo paranoico"
                s.switchJs.visibility = View.VISIBLE
                s.switchJs.isChecked = SitePolicy.jsAllowed(host)
                s.switchJs.setOnCheckedChangeListener { _, on ->
                    SitePolicy.setJsAllowed(host, on)
                    dialog.dismiss()
                    SitePolicy.applyJs(tab, host)
                    tab.webView.reload()
                }
            }
            s.switchProtect.isChecked = !AdBlocker.isSiteAllowed(host)
            s.switchProtect.setOnCheckedChangeListener { _, on ->
                AdBlocker.setSiteAllowed(host, !on)
                dialog.dismiss()
                tab.webView.reload()
            }
            val active = ExtensionManager.activeFor(tab.url).map { it.name }
            s.shieldExtensions.text = if (active.isEmpty()) "Nenhuma extensão ativa nesta página."
            else "Extensões ativas: " + active.joinToString(", ")
        }
        dialog.show()
    }

    // ---------- Ações do menu ----------
    private fun toggleBookmark(tab: BrowserTab) {
        if (Library.bookmarks.contains(tab.url)) {
            Library.bookmarks.remove(tab.url); toast("Favorito removido")
        } else {
            Library.bookmarks.add(Site(tab.title.ifBlank { UrlUtils.displayHost(tab.url) }, tab.url, System.currentTimeMillis()))
            toast("Adicionado aos favoritos")
        }
        homeWasVisible = false
    }

    private fun openLibrary(history: Boolean) {
        libraryLauncher.launch(Intent(this, LibraryActivity::class.java).putExtra(LibraryActivity.EXTRA_HISTORY, history))
    }

    private fun openDownloads() {
        startActivity(Intent(this, DownloadsActivity::class.java))
    }

    private fun shareUrl(tab: BrowserTab) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, UrlUtils.stripTracking(tab.url)).putExtra(Intent.EXTRA_SUBJECT, tab.title)
        startActivity(Intent.createChooser(send, "Compartilhar"))
    }

    private fun copyUrl(tab: BrowserTab) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("url", UrlUtils.stripTracking(tab.url)))
        toast("Link copiado")
    }

    private fun runAssetScript(path: String) {
        val tab = tabs.current ?: return
        try {
            val js = assets.open(path).bufferedReader().use { it.readText() }
            tab.webView.evaluateJavascript(js, null)
        } catch (_: Exception) { toast("Não foi possível executar o script") }
    }

    private fun toggleQuickStyle(tab: BrowserTab, key: String, css: String) {
        val on = key !in tab.quickStyles
        if (on) tab.quickStyles.add(key) else tab.quickStyles.remove(key)
        val id = "yy-qs-$key"
        val js = if (on)
            "(function(){if(document.getElementById('$id'))return;var s=document.createElement('style');s.id='$id';" +
                "s.textContent=${org.json.JSONObject.quote(css)};document.documentElement.appendChild(s);})();"
        else "(function(){var e=document.getElementById('$id');if(e)e.remove();})();"
        tab.webView.evaluateJavascript(js, null)
    }

    private fun printPage(tab: BrowserTab) {
        val pm = getSystemService(Context.PRINT_SERVICE) as PrintManager
        val name = "YinYang_" + tab.title.ifBlank { UrlUtils.displayHost(tab.url) }
        pm.print(name, tab.webView.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
    }

    private fun setZen(on: Boolean) {
        zen = on
        b.topBar.visibility = if (on) View.GONE else View.VISIBLE
        b.bottomBar.visibility = if (on) View.GONE else View.VISIBLE
        b.zenExit.visibility = if (on) View.VISIBLE else View.GONE
        val controller = WindowCompat.getInsetsController(window, b.root)
        if (on) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
        if (on) toast("Modo Zen: toque no ☯ para sair")
        updateUi()
    }

    private fun confirmClearData() {
        AlertDialog.Builder(this)
            .setTitle("Limpar dados de navegação")
            .setMessage("Remove histórico, cookies, cache e dados de sites. Favoritos e extensões são mantidos.")
            .setPositiveButton("Limpar") { _, _ -> clearBrowsingData(); toast("Equilíbrio restaurado ☯") }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun clearBrowsingData() {
        Library.history.clear()
        if (::tabs.isInitialized) tabs.tabs.forEach { it.webView.clearCache(true); it.webView.clearHistory() }
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
    }

    // ---------- Modo paranoico, pânico e tema ----------
    private fun toggleParanoid() {
        val on = !Prefs.paranoid
        Prefs.raw.edit().putBoolean(Prefs.PARANOID, on).apply()
        tabs.current?.let { tab ->
            SitePolicy.applyJs(tab, tab.host)
            if (!tab.isHome) tab.webView.reload()
        }
        toast(if (on) "Modo paranoico ligado: JavaScript só nos sites liberados e sem conteúdo de terceiros"
              else "Modo paranoico desligado")
    }

    private fun confirmPanic() {
        AlertDialog.Builder(this)
            .setTitle("Pânico")
            .setMessage("Fecha todas as abas, apaga histórico, cookies, cache e dados de sites" +
                (if (Prefs.panicExit) " e fecha o app" else "") + ". Favoritos e extensões são mantidos.")
            .setPositiveButton("Apagar tudo") { _, _ -> panic() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Apaga o rastro da navegação na hora, sem confirmação (atalho do ícone e agitar o celular). */
    private fun panic() {
        tabs.tabs.toList().forEach { it.webView.clearCache(true); it.webView.clearHistory() }
        tabs.tabs.toList().forEach { tabs.close(it) }
        Library.history.clear()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        Prefs.putString(Prefs.SAVED_TABS, null)
        Downloader.all().filter { it.isPrivate }.forEach { Downloader.remove(it.id, true) }
        if (Build.VERSION.SDK_INT >= 28) {
            try { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).clearPrimaryClip() } catch (_: Exception) { }
        }
        setUrlText("")
        if (b.findBar.visibility == View.VISIBLE) closeFind()
        if (Prefs.panicExit) finishAndRemoveTask() else newTab(null, false)
    }

    private fun toggleYinYang() {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val doApply = {
            Prefs.raw.edit().putString(Prefs.THEME, if (night) "yin" else "yang").apply()
            ThemeManager.apply()
        }
        if (tabs.privateCount() > 0) {
            AlertDialog.Builder(this)
                .setMessage("Trocar o tema fecha as abas Yang abertas. Continuar?")
                .setPositiveButton("Trocar") { _, _ -> doApply() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else doApply()
    }

    // ---------- BrowserHost ----------
    override fun onTabUpdated(tab: BrowserTab) {
        if (tab === tabs.current) updateUi() else b.txtTabCount.text = tabs.tabs.size.toString()
    }

    override fun createChildTab(parent: BrowserTab): BrowserTab {
        val tab = tabs.createFor(parent)
        attach(tab)
        selectTab(tab)
        return tab
    }

    override fun closeTab(tab: BrowserTab) {
        if (tabs.tabs.contains(tab)) closeTabAndSelect(tab)
    }

    override fun showFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreenView != null) { callback.onCustomViewHidden(); return }
        fullscreenView = view
        fullscreenCallback = callback
        b.fullscreenContainer.addView(view)
        b.fullscreenContainer.visibility = View.VISIBLE
        WindowCompat.getInsetsController(window, b.root).hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun hideFullscreen() {
        val v = fullscreenView ?: return
        b.fullscreenContainer.removeView(v)
        b.fullscreenContainer.visibility = View.GONE
        fullscreenView = null
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
        if (!zen) WindowCompat.getInsetsController(window, b.root).show(WindowInsetsCompat.Type.systemBars())
    }

    private fun ensureAndroidPermissions(perms: List<String>, then: (Boolean) -> Unit) {
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) { then(true); return }
        permissionContinuation = then
        permissionLauncher.launch(missing.toTypedArray())
    }

    override fun onPermissionRequested(tab: BrowserTab, request: PermissionRequest) {
        val wants = ArrayList<String>()
        val androidPerms = ArrayList<String>()
        val labels = ArrayList<String>()
        for (r in request.resources) {
            when (r) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> { wants += r; androidPerms += Manifest.permission.CAMERA; labels += "a câmera" }
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> { wants += r; androidPerms += Manifest.permission.RECORD_AUDIO; labels += "o microfone" }
            }
        }
        if (wants.isEmpty()) { request.deny(); return }
        val origin = request.origin.host ?: request.origin.toString()
        AlertDialog.Builder(this)
            .setTitle("Permissão solicitada")
            .setMessage("$origin quer usar ${labels.joinToString(" e ")}. Permitir?")
            .setPositiveButton("Permitir") { _, _ ->
                ensureAndroidPermissions(androidPerms) { ok ->
                    if (ok) request.grant(wants.toTypedArray()) else request.deny()
                }
            }
            .setNegativeButton("Bloquear") { _, _ -> request.deny() }
            .setOnCancelListener { request.deny() }
            .show()
    }

    override fun onGeolocationRequested(tab: BrowserTab, origin: String, callback: GeolocationPermissions.Callback) {
        val name = UrlUtils.host(origin) ?: origin
        AlertDialog.Builder(this)
            .setTitle("Localização")
            .setMessage("$name quer saber sua localização. Permitir?")
            .setPositiveButton("Permitir") { _, _ ->
                ensureAndroidPermissions(listOf(Manifest.permission.ACCESS_FINE_LOCATION)) { ok ->
                    callback.invoke(origin, ok, false)
                }
            }
            .setNegativeButton("Bloquear") { _, _ -> callback.invoke(origin, false, false) }
            .setOnCancelListener { callback.invoke(origin, false, false) }
            .show()
    }

    override fun chooseFiles(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        fileCallback?.onReceiveValue(null)
        fileCallback = callback
        return try {
            fileLauncher.launch(params.createIntent())
            true
        } catch (_: Exception) {
            fileCallback?.onReceiveValue(null)
            fileCallback = null
            false
        }
    }

    override fun onDownload(tab: BrowserTab, url: String, userAgent: String?, contentDisposition: String?, mime: String?) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            toast("Este tipo de download (blob/data) não é suportado"); return
        }
        val name = URLUtil.guessFileName(url, contentDisposition, mime)
        AlertDialog.Builder(this)
            .setTitle("Baixar arquivo")
            .setMessage("$name\nde ${UrlUtils.displayHost(url)}")
            .setPositiveButton("Baixar") { _, _ ->
                val start = {
                    Downloader.enqueue(url, name, mime, userAgent, tab.isPrivate)
                    Snackbar.make(b.root, "Baixando $name…", Snackbar.LENGTH_LONG)
                        .setAction("Ver") { openDownloads() }.show()
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    ensureAndroidPermissions(listOf(Manifest.permission.POST_NOTIFICATIONS)) { start() }
                } else start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun openExternal(uri: Uri) {
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: ActivityNotFoundException) { toast("Nenhum app para abrir este link") }
    }

    override fun onScreenShareRequested(tab: BrowserTab, origin: String, fps: Int, reply: JavaScriptReplyProxy) {
        if (tab !== tabs.current || ScreenShare.pending) { ScreenShare.deny(reply); return }
        ScreenShare.pending = true
        AlertDialog.Builder(this)
            .setTitle(R.string.share_title)
            .setMessage(getString(R.string.share_message, origin))
            .setPositiveButton(R.string.share_continue) { _, _ ->
                if (ScreenShare.active) ScreenShare.stop(true)
                pendingShare = PendingShare(tab, reply, fps)
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projectionLauncher.launch(mpm.createScreenCaptureIntent())
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> ScreenShare.pending = false; ScreenShare.deny(reply) }
            .setOnCancelListener { ScreenShare.pending = false; ScreenShare.deny(reply) }
            .show()
    }

    override fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private val DARK_CSS =
        "html{filter:invert(1) hue-rotate(180deg)!important;background:#fff!important}" +
        "img,video,picture,canvas,svg image,[style*=\"background-image\"]{filter:invert(1) hue-rotate(180deg)!important}"
}

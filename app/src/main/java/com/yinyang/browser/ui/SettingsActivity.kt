package com.yinyang.browser.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import com.yinyang.browser.data.Backup
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.yinyang.browser.R
import com.yinyang.browser.ThemeManager
import com.yinyang.browser.data.Library
import com.yinyang.browser.data.Prefs
import com.yinyang.browser.data.SearchEngines
import com.yinyang.browser.databinding.ActivitySettingsBinding
import com.yinyang.browser.security.AdBlocker
import com.yinyang.browser.security.AppLock

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settingsContainer, SettingsFragment())
                .commit()
        }
    }

    class SettingsFragment : PreferenceFragmentCompat() {

        private val exportBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            uri?.let { writeText(it, Backup.exportJson(), R.string.backup_exported) }
        }
        private val importBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { doImportBackup(it) }
        }
        private val exportBookmarks = registerForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
            uri?.let { writeText(it, Backup.exportBookmarksHtml(), R.string.bookmarks_exported) }
        }
        private val importBookmarks = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { doImportBookmarks(it) }
        }

        private fun writeText(uri: Uri, text: String, doneMessage: Int) {
            try {
                requireContext().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                Toast.makeText(requireContext(), doneMessage, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), getString(R.string.file_error, e.message), Toast.LENGTH_LONG).show()
            }
        }

        private fun readText(uri: Uri): String {
            val bytes = requireContext().contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            require(bytes.size <= 8_000_000) { "Arquivo grande demais" }
            return String(bytes)
        }

        private fun doImportBackup(uri: Uri) {
            try {
                val r = Backup.importJson(readText(uri))
                ThemeManager.apply()
                AdBlocker.reloadUserList()
                Toast.makeText(requireContext(),
                    getString(R.string.backup_imported, r.settings, r.bookmarks, r.extensions), Toast.LENGTH_LONG).show()
                requireActivity().recreate()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), getString(R.string.file_error, e.message), Toast.LENGTH_LONG).show()
            }
        }

        private fun doImportBookmarks(uri: Uri) {
            try {
                val n = Backup.importBookmarksHtml(readText(uri))
                Toast.makeText(requireContext(), getString(R.string.bookmarks_imported, n), Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), getString(R.string.file_error, e.message), Toast.LENGTH_LONG).show()
            }
        }
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.preferences, rootKey)
            setupSearchEngines()
            setupCustomSearch()
            setupTheme()
            setupPrivacy()
            setupData()
        }

        private fun fillEngineList() {
            val list = findPreference<ListPreference>(Prefs.SEARCH_ENGINE) ?: return
            val engines = SearchEngines.options()
            list.entries = engines.map { it.name }.toTypedArray()
            list.entryValues = engines.map { it.id }.toTypedArray()
            if (engines.none { it.id == list.value }) list.value = "ddg"
        }

        private fun setupSearchEngines() { fillEngineList() }

        private fun setupCustomSearch() {
            val custom = findPreference<EditTextPreference>(Prefs.CUSTOM_SEARCH) ?: return
            custom.summaryProvider = Preference.SummaryProvider<EditTextPreference> {
                if (it.text.isNullOrBlank()) getString(R.string.pref_custom_search_empty) else it.text
            }
            custom.setOnPreferenceChangeListener { _, newValue ->
                val value = (newValue as String).trim()
                when {
                    value.isEmpty() -> {
                        // Removeu o motor personalizado: volta ao padrão se ele estava selecionado.
                        if (Prefs.searchEngine == "custom") findPreference<ListPreference>(Prefs.SEARCH_ENGINE)?.value = "ddg"
                        Prefs.raw.edit().putString(Prefs.CUSTOM_SEARCH, "").apply()
                        fillEngineList()
                        true
                    }
                    SearchEngines.isValidTemplate(value) -> {
                        Prefs.raw.edit().putString(Prefs.CUSTOM_SEARCH, value).apply()
                        fillEngineList()
                        findPreference<ListPreference>(Prefs.SEARCH_ENGINE)?.value = "custom"
                        Toast.makeText(requireContext(), R.string.custom_search_saved, Toast.LENGTH_SHORT).show()
                        true
                    }
                    else -> {
                        Toast.makeText(requireContext(), R.string.custom_search_invalid, Toast.LENGTH_LONG).show()
                        false
                    }
                }
            }
        }

        private fun setupTheme() {
            findPreference<ListPreference>(Prefs.THEME)?.setOnPreferenceChangeListener { _, newValue ->
                Prefs.raw.edit().putString(Prefs.THEME, newValue as String).apply()
                ThemeManager.apply()
                true
            }
        }

        private fun setupPrivacy() {
            findPreference<EditTextPreference>(Prefs.USER_BLOCKLIST)?.setOnPreferenceChangeListener { _, newValue ->
                Prefs.raw.edit().putString(Prefs.USER_BLOCKLIST, newValue as String).apply()
                AdBlocker.reloadUserList()
                true
            }
            findPreference<Preference>("pref_clear_allowlist")?.setOnPreferenceClickListener {
                Prefs.putStringSet(Prefs.ALLOWLIST, emptySet())
                Toast.makeText(requireContext(), R.string.allowlist_cleared, Toast.LENGTH_SHORT).show()
                true
            }
            findPreference<Preference>(Prefs.APP_LOCK)?.setOnPreferenceChangeListener { _, newValue ->
                if (newValue == true && !AppLock.isAvailable(requireActivity())) {
                    Toast.makeText(requireContext(), R.string.lock_unavailable, Toast.LENGTH_LONG).show()
                    false
                } else true
            }
        }

        private fun setupData() {
            findPreference<Preference>("pref_open_extensions")?.setOnPreferenceClickListener {
                startActivity(Intent(requireContext(), ExtensionsActivity::class.java)); true
            }
            findPreference<Preference>("pref_clear_history")?.setOnPreferenceClickListener {
                confirm(R.string.confirm_clear_history) { Library.history.clear(); toast(R.string.done) }; true
            }
            findPreference<Preference>("pref_clear_site_data")?.setOnPreferenceClickListener {
                confirm(R.string.confirm_clear_site_data) {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    WebStorage.getInstance().deleteAllData()
                    toast(R.string.done)
                }; true
            }
            findPreference<Preference>("pref_backup_export")?.setOnPreferenceClickListener {
                exportBackup.launch("yinyang-backup.json"); true
            }
            findPreference<Preference>("pref_backup_import")?.setOnPreferenceClickListener {
                importBackup.launch(arrayOf("application/json", "text/plain", "*/*")); true
            }
            findPreference<Preference>("pref_bookmarks_export")?.setOnPreferenceClickListener {
                exportBookmarks.launch("yinyang-favoritos.html"); true
            }
            findPreference<Preference>("pref_bookmarks_import")?.setOnPreferenceClickListener {
                importBookmarks.launch(arrayOf("text/html", "*/*")); true
            }
            findPreference<Preference>("pref_reset_stats")?.setOnPreferenceClickListener {
                AdBlocker.resetStats(); toast(R.string.done); true
            }
        }

        private fun toast(res: Int) = Toast.makeText(requireContext(), res, Toast.LENGTH_SHORT).show()

        private fun confirm(message: Int, action: () -> Unit) {
            AlertDialog.Builder(requireContext())
                .setMessage(message)
                .setPositiveButton(android.R.string.ok) { _, _ -> action() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }
}

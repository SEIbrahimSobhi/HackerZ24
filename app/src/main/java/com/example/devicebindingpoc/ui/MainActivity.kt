package com.example.devicebindingpoc.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.example.devicebindingpoc.R
import com.example.devicebindingpoc.capture.BookmarkletFactory
import com.example.devicebindingpoc.capture.CaptureParser
import com.example.devicebindingpoc.capture.DeepLinkHandler
import com.example.devicebindingpoc.capture.LocalBridgeServer
import com.example.devicebindingpoc.capture.WebViewCapture
import com.example.devicebindingpoc.data.ProfileRepository
import com.example.devicebindingpoc.model.AccountTabItem
import com.example.devicebindingpoc.model.DeviceProfile
import com.example.devicebindingpoc.session.CredentialInjector
import com.example.devicebindingpoc.session.SessionController
import com.example.devicebindingpoc.vpn.CaptureVpnController
import com.google.android.material.chip.Chip
import com.google.android.material.tabs.TabLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    // ---- state (all UI-thread; guarded capture) ----
    private val profiles = java.util.Collections.synchronizedList(mutableListOf<DeviceProfile>())
    private val activityLogs = mutableListOf<String>()
    private val autoCaptureArmed = AtomicBoolean(false)
    private var autoSavedThisCycle = false
    private var updatingTabsProgrammatically = false
    private var lastProcessedClipboardText = ""

    // ---- components ----
    private lateinit var repo: ProfileRepository
    private lateinit var session: SessionController
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var spinner: Spinner
    private lateinit var btnToggleActivate: Button
    private lateinit var tvStateBadge: Chip
    private lateinit var tvSubInfo: TextView
    private lateinit var tvDrawerProfileInfo: TextView
    private lateinit var captureBanner: View
    private lateinit var tvCaptureTitle: TextView
    private lateinit var tvCaptureStatus: TextView
    private lateinit var accountTabLayout: TabLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var webView: android.webkit.WebView
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var clipboardManager: ClipboardManager
    private var bridge: LocalBridgeServer? = null
    private var clipboardListenerRegistered = false
    private val bridgeToken: String = UUID.randomUUID().toString()
    private lateinit var vpnController: CaptureVpnController

    private val homeUrl = SessionController.HOME_URL
    private val loginUrl = SessionController.LOGIN_URL
    private val localBridgePort = 2424

    private val importFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { importProfileFromUri(it) }
    }

    private val vpnPrepareLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { vpnController.start() }

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!autoCaptureArmed.get()) return@OnPrimaryClipChangedListener
        val text = readClipboardText()
        if (text.isNotBlank() && text != lastProcessedClipboardText) {
            lastProcessedClipboardText = text
            CaptureParser.parseSmartProfileText(text, currentUserAgent(), profiles.size + 1, homeUrl, "clipboard")?.let { p ->
                runOnUiThread { saveAndActivateImportedProfile(p, "تم السحب والحفظ والتفعيل تلقائياً من الحافظة (${p.name})") }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = ProfileRepository(this)
        vpnController = CaptureVpnController(applicationContext)
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        drawerLayout = findViewById(R.id.drawerLayout)
        spinner = findViewById(R.id.profileSpinner)
        btnToggleActivate = findViewById(R.id.btnToggleActivate)
        tvStateBadge = findViewById(R.id.tvStateBadge)
        tvSubInfo = findViewById(R.id.tvSubInfo)
        tvDrawerProfileInfo = findViewById(R.id.tvDrawerProfileInfo)
        captureBanner = findViewById(R.id.captureBanner)
        tvCaptureTitle = findViewById(R.id.tvCaptureTitle)
        tvCaptureStatus = findViewById(R.id.tvCaptureStatus)
        accountTabLayout = findViewById(R.id.accountTabLayout)
        progressBar = findViewById(R.id.progressBar)
        webView = findViewById(R.id.webView)
        session = SessionController(webView)

        profiles.addAll(repo.load())
        val hadSavedProfiles = profiles.isNotEmpty()

        adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, profiles.map { formatProfileLabel(it) }.toMutableList())
        spinner.adapter = adapter
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selected = profiles.getOrNull(position)
                tvDrawerProfileInfo.text = "البروفايل المحدد: ${selected?.name ?: "-"}"
                if (session.isSessionActive && session.activeProfile != selected) session.setInactive(clearWebView = false); updateActivationUi()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        session.configureWebView(
            onPageFinished = { url -> onPageFinished(url) },
            onProgress = { p -> progressBar.visibility = if (p in 1..99) View.VISIBLE else View.GONE; progressBar.progress = p }
        )

        setupButtons()
        setupAccountTabsListener()
        startLocalBridgeServer()
        updateActivationUi()

        if (!hadSavedProfiles) activateAutoCaptureMode(openLoginNow = true, showBrowserHelper = false)
        else { captureBanner.visibility = View.GONE; tvDrawerProfileInfo.text = "البروفايل المحدد: ${profiles[0].name}"; addLog("تم تحميل ${profiles.size} بروفايل محفوظ") }

        handleIncomingIntent(intent)
    }

    private fun onPageFinished(url: String) {
        if (session.isSessionActive && url.contains("/login")) session.activeProfile?.let { CredentialInjector.inject(webView, it) }
        if (autoCaptureArmed.get() && !autoSavedThisCycle) {
            if (url.contains("/home") || url.contains("/student/") || url.contains("/mail")) {
                autoSavedThisCycle = true
                WebViewCapture.capture(webView, profiles.size + 1, homeUrl) { p ->
                    runOnUiThread { saveAndActivateImportedProfile(p, "تم الالتقاط والحفظ والتفعيل تلقائياً (${p.name})") }   // v2 FIX: activate
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        registerClipboardWatch()
        if (autoCaptureArmed.get()) {
            val currentClip = readClipboardText()
            if (currentClip.isNotBlank() && currentClip != lastProcessedClipboardText) {
                lastProcessedClipboardText = currentClip
                CaptureParser.parseSmartProfileText(currentClip, currentUserAgent(), profiles.size + 1, homeUrl, "clipboard")?.let {
                    saveAndActivateImportedProfile(it, "تم السحب والحفظ والتفعيل تلقائياً (${it.name})")
                }
            }
        }
    }

    override fun onDestroy() { unregisterClipboardWatch(); bridge?.stop(); super.onDestroy() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleIncomingIntent(intent) }

    // ---------------- capture ----------------
    private fun saveAndActivateImportedProfile(profile: DeviceProfile, toastMsg: String) {
        runOnUiThread {
            synchronized(profiles) { profiles.add(profile) }
            persist()
            refreshSpinner(profiles.lastIndex)
            autoCaptureArmed.set(false); captureBanner.visibility = View.GONE
            addLog(toastMsg); Toast.makeText(this, toastMsg, Toast.LENGTH_LONG).show()
            session.activate(profile, onLoaded = { updateActivationUi() })
        }
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        when (val r = DeepLinkHandler.handle(incoming, currentUserAgent(), profiles.size + 1, homeUrl)) {
            null -> return
            else -> {
                r.profile?.let { saveAndActivateImportedProfile(it, "تم السحب والحفظ والتفعيل تلقائياً (${it.name})"); return }
                if (r.isProfileFile) incoming?.data?.let { importProfileFromUri(it) }
            }
        }
    }

    private fun importProfileFromUri(uri: Uri) {
        try {
            val content = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (content.isNullOrBlank()) return
            val imported = repo.parseSingleProfile(content) ?: run { Toast.makeText(this, "تعذر قراءة الملف", Toast.LENGTH_SHORT).show(); return }
            saveAndActivateImportedProfile(imported, "تم استيراد وحفظ وتفعيل البروفايل: ${imported.name}")
        } catch (_: Exception) { Toast.makeText(this, "تعذر قراءة الملف", Toast.LENGTH_SHORT).show() }
    }

    private fun startBrowserAutoCaptureFlow() {
        val currentClip = readClipboardText()
        if (currentClip.isNotBlank() && currentClip != lastProcessedClipboardText) {
            CaptureParser.parseSmartProfileText(currentClip, currentUserAgent(), profiles.size + 1, homeUrl, "clipboard")?.let {
                lastProcessedClipboardText = currentClip; saveAndActivateImportedProfile(it, "تم السحب والحفظ والتفعيل تلقائياً (${it.name})"); return
            }
        }
        activateAutoCaptureMode(openLoginNow = false, showBrowserHelper = true)
        val snippet = BookmarkletFactory.extractorSnippet(localBridgePort, bridgeToken, homeUrl)
        AlertDialog.Builder(this)
            .setTitle("سحب تلقائي من المتصفح داخل ${getString(R.string.app_name)}")
            .setMessage("التطبيق في وضع الاستقبال التلقائي. 1) نسخ الكود وفتح المتصفح. 2) شغّل الكود داخل المتصفح بحسابك. 3) يُسحب ويُحفظ ويُفعّل تلقائيًا.")
            .setPositiveButton("نسخ الكود وفتح المتصفح") { _, _ ->
                clipboardManager.setPrimaryClip(ClipData.newPlainText(BookmarkletFactory.NAME, snippet))
                addLog("نسخ كود السحب التلقائي وفتح المتصفح")
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(homeUrl)))
            }.setNegativeButton("إغلاق", null).show()
    }

    private fun activateAutoCaptureMode(openLoginNow: Boolean, showBrowserHelper: Boolean) {
        session.setInactive(clearWebView = false)
        autoCaptureArmed.set(true); autoSavedThisCycle = false
        updateActivationUi()
        captureBanner.visibility = View.VISIBLE
        tvCaptureTitle.text = getString(R.string.capture_title)
        tvCaptureStatus.text = if (showBrowserHelper) "في انتظار السحب التلقائي من المتصفح / الحافظة / المنفذ المحلي 127.0.0.1:$localBridgePort / VPN"
        else "سجّل دخولك أو أرسل بيانات الالتقاط وسيتم الحفظ والتفعيل تلقائيًا"
        addLog("وضع الالتقاط التلقائي مفعّل")
        if (openLoginNow) { android.webkit.CookieManager.getInstance().setAcceptCookie(true); webView.loadUrl(loginUrl) }
    }

    // ---------------- built-in VPN capture (NEW) ----------------
    private fun startVpnCapture() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.vpn_title))
            .setMessage(getString(R.string.vpn_prepare_explanation) + "\n\n" + getString(R.string.cert_install_help))
            .setPositiveButton("متابعة") { _, _ ->
                activateAutoCaptureMode(openLoginNow = false, showBrowserHelper = true)
                CaptureVpnController.onPrepareResult(vpnPrepareLauncher, vpnController.prepareIntent(), vpnController)
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun downloadCaCertificate() {
        try {
            val file = vpnController.exportCaCertificate()
            val uri = FileProvider.getUriForFile(this, "${applicationContext.packageName}.fileprovider", file)
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.cert_install))
                .setMessage(getString(R.string.cert_install_help))
                .setPositiveButton(getString(R.string.cert_install)) { _, _ ->
                    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/x-x509-ca-cert").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(i, getString(R.string.cert_install)))
                }.setNeutralButton("مشاركة") { _, _ ->
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/x-pem-file").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), getString(R.string.cert_download)))
                }.setNegativeButton("إغلاق", null).show()
        } catch (e: Exception) { Toast.makeText(this, "تعذر تجهيز الشهادة", Toast.LENGTH_SHORT).show() }
    }

    // ---------------- local bridge ----------------
    private fun startLocalBridgeServer() {
        bridge = LocalBridgeServer(
            port = localBridgePort, token = bridgeToken,
            currentUserAgent = { currentUserAgent() },
            nextIndex = { profiles.size + 1 }, defaultUrl = homeUrl,
            onCaptured = { p -> runOnUiThread { saveAndActivateImportedProfile(p, "تم الالتقاط والحفظ والتفعيل تلقائياً عبر المنفذ المحلي (${p.name})") } }
        ).also { it.start(); addLog("تشغيل مستقبل الالتقاط المحلي على 127.0.0.1:$localBridgePort") }
    }

    // ---------------- profile CRUD (parity) ----------------
    private fun confirmDeleteProfile(index: Int, profile: DeviceProfile) {
        AlertDialog.Builder(this).setTitle("مسح البروفايل").setMessage("هل تريد مسح البروفايل (${profile.name}) نهائياً؟")
            .setPositiveButton("مسح") { _, _ ->
                if (session.activeProfile == profile) session.setInactive(clearWebView = true)
                synchronized(profiles) { profiles.removeAt(index) }; persist()
                refreshSpinner(if (profiles.isNotEmpty()) 0 else null)
                if (profiles.isEmpty()) { tvDrawerProfileInfo.text = getString(R.string.no_profile_selected); activateAutoCaptureMode(true, false) }
                addLog("تم مسح البروفايل: ${profile.name}"); Toast.makeText(this, "تم مسح البروفايل: ${profile.name}", Toast.LENGTH_SHORT).show(); updateActivationUi()
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun showProfileEditorDialog(existing: DeviceProfile?) {
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 12) }
        val etName = EditText(this).apply { hint = "اسم الحساب"; setText(existing?.name ?: "account_${profiles.size + 1}") }
        val etNumId = EditText(this).apply { hint = "الرقم القومي (للملء التلقائي)"; setText(existing?.numId ?: "") }
        val etPassword = EditText(this).apply { hint = "كلمة المرور (للملء التلقائي)"; setText(existing?.password ?: "") }
        val etDeviceId = EditText(this).apply { hint = "device_id"; setText(existing?.deviceId ?: "") }
        val etDeviceKey = EditText(this).apply { hint = "device_key / mdk"; setText(existing?.deviceKey ?: "") }
        val etUserAgent = EditText(this).apply { hint = "User-Agent"; setText(existing?.userAgent ?: webView.settings.userAgentString) }
        listOf(etName, etNumId, etPassword, etDeviceId, etDeviceKey, etUserAgent).forEach { container.addView(it) }
        val scroll = ScrollView(this).apply { addView(container) }
        AlertDialog.Builder(this).setTitle(if (existing == null) "إضافة بروفايل جديد" else "تعديل البروفايل").setView(scroll)
            .setPositiveButton("حفظ") { _, _ ->
                val updated = DeviceProfile(
                    name = etName.text.toString().trim().ifEmpty { "account_${profiles.size + 1}" },
                    deviceId = etDeviceId.text.toString().trim(), deviceKey = etDeviceKey.text.toString().trim(),
                    userAgent = etUserAgent.text.toString().trim(), numId = etNumId.text.toString().trim(),
                    password = etPassword.text.toString(), isOwnAccount = existing?.isOwnAccount ?: false,
                    tabs = existing?.tabs ?: mutableListOf(AccountTabItem(AccountTabItem.DEFAULT_TITLE, homeUrl)),
                    cookies = existing?.cookies ?: emptyList(), source = existing?.source ?: "manual"
                )
                synchronized(profiles) { val idx = profiles.indexOf(existing); if (idx >= 0) profiles[idx] = updated else profiles.add(updated) }
                persist(); refreshSpinner(profiles.indexOf(updated).coerceAtLeast(0))
                if (session.activeProfile == existing) { session.activate(updated, onLoaded = { updateActivationUi() }) }
                captureBanner.visibility = View.GONE; addLog("حفظ البروفايل: ${updated.name}")
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun showAddTabDialog(profile: DeviceProfile) {
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 12) }
        val etTitle = EditText(this).apply { hint = "اسم الـ Tab" }
        val etUrl = EditText(this).apply { hint = "الرابط الكامل أو المسار"; setText(webView.url ?: homeUrl) }
        container.addView(etTitle); container.addView(etUrl)
        AlertDialog.Builder(this).setTitle("إضافة Tab لحساب ${profile.name}").setView(container)
            .setPositiveButton("إضافة") { _, _ ->
                val title = etTitle.text.toString().trim().ifEmpty { "Tab ${profile.tabs.size + 1}" }
                var rawUrl = etUrl.text.toString().trim().ifBlank { homeUrl }
                if (rawUrl.startsWith("/")) rawUrl = "https://student.metmans.edu.eg$rawUrl"
                profile.tabs.add(AccountTabItem(title, rawUrl)); persist(); refreshSpinner(profiles.indexOf(profile).coerceAtLeast(0))
                if (session.isSessionActive && session.activeProfile == profile) renderAccountTabs(profile)
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun showManageTabsDialog(profile: DeviceProfile) {
        if (profile.tabs.isEmpty()) { Toast.makeText(this, "لا توجد Tabs مضافة لهذا الحساب بعد", Toast.LENGTH_SHORT).show(); return }
        val labels = profile.tabs.mapIndexed { i, t -> "${i + 1}. ${t.title} (${t.url})" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("اضغط على Tab لحذفه (${profile.name})").setItems(labels) { _, which ->
            profile.tabs.removeAt(which); persist(); refreshSpinner(profiles.indexOf(profile).coerceAtLeast(0))
            if (session.isSessionActive && session.activeProfile == profile) renderAccountTabs(profile)
        }.setNegativeButton("إغلاق", null).show()
    }

    // ---------------- sharing (parity + security) ----------------
    private fun shareProfileFile(profile: DeviceProfile) {
        AlertDialog.Builder(this).setTitle(getString(R.string.warning_secrets_title)).setMessage(getString(R.string.warning_secrets))
            .setPositiveButton("شارك بدون أسرار") { _, _ -> doShare(profile, includeSecrets = false) }
            .setNegativeButton("شارك بالكامل (خطر)") { _, _ -> doShare(profile, includeSecrets = true) }
            .setNeutralButton("إلغاء", null).show()
    }

    private fun doShare(profile: DeviceProfile, includeSecrets: Boolean) {
        val file = repo.writeShareFile(profile, includeSecrets)
        val uri = FileProvider.getUriForFile(this, "${applicationContext.packageName}.fileprovider", file)
        addLog("مشاركة ملف بروفايل: ${profile.name}")
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "إرسال بروفايل ${getString(R.string.app_name)}"))
    }

    // ---------------- tabs ----------------
    private fun setupAccountTabsListener() {
        accountTabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) { if (updatingTabsProgrammatically) return; (tab?.tag as? String)?.takeIf { it.isNotBlank() }?.let { webView.loadUrl(it); addLog("فتح Tab: ${tab.text}") } }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) { (tab?.tag as? String)?.takeIf { it.isNotBlank() }?.let { webView.loadUrl(it) } }
        })
    }

    private fun renderAccountTabs(profile: DeviceProfile?) {
        updatingTabsProgrammatically = true; accountTabLayout.removeAllTabs()
        val tabs = profile?.tabs ?: emptyList()
        if (tabs.isEmpty()) accountTabLayout.visibility = View.GONE
        else { accountTabLayout.visibility = View.VISIBLE; tabs.forEach { item -> val tab = accountTabLayout.newTab().setText(item.title); tab.tag = item.url; accountTabLayout.addTab(tab) } }
        updatingTabsProgrammatically = false
    }

    // ---------------- UI ----------------
    private fun setupButtons() {
        findViewById<Button>(R.id.btnMenu).setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }
        btnToggleActivate.setOnClickListener {
            if (session.isSessionActive) { session.setInactive(clearWebView = true); updateActivationUi(); Toast.makeText(this, "تم إغلاق الجلسة (مغلق)", Toast.LENGTH_SHORT).show() }
            else { val selected = profiles.getOrNull(spinner.selectedItemPosition); if (selected == null) { Toast.makeText(this, "لا يوجد بروفايل محدد للتفعيل", Toast.LENGTH_SHORT).show(); return@setOnClickListener }; session.activate(selected, onLoaded = { updateActivationUi() }); addLog("تم تفعيل وفتح بروفايل: ${selected.name}") }
        }
        findViewById<Button>(R.id.drawerSmartPaste).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); startBrowserAutoCaptureFlow() }
        findViewById<Button>(R.id.drawerRecapture).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); activateAutoCaptureMode(true, false) }
        findViewById<Button>(R.id.drawerVpnStart).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); startVpnCapture() }
        findViewById<Button>(R.id.drawerCertDownload).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); downloadCaCertificate() }
        findViewById<Button>(R.id.drawerNewProfile).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); showProfileEditorDialog(null) }
        findViewById<Button>(R.id.drawerEditProfile).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); profiles.getOrNull(spinner.selectedItemPosition)?.let { showProfileEditorDialog(it) } ?: Toast.makeText(this, "لا يوجد بروفايل محدد للتعديل", Toast.LENGTH_SHORT).show() }
        findViewById<Button>(R.id.drawerDeleteProfile).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); val idx = spinner.selectedItemPosition; profiles.getOrNull(idx)?.let { confirmDeleteProfile(idx, it) } ?: Toast.makeText(this, "لا يوجد بروفايل محدد للمسح", Toast.LENGTH_SHORT).show() }
        findViewById<Button>(R.id.drawerFillCreds).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); val prof = session.activeProfile ?: profiles.getOrNull(spinner.selectedItemPosition); if (prof != null) { if (!CredentialInjector.inject(webView, prof)) Toast.makeText(this, "أضف الرقم القومي أو كلمة المرور أولاً", Toast.LENGTH_SHORT).show() else Toast.makeText(this, "تم ملء البيانات لحساب ${prof.name}", Toast.LENGTH_SHORT).show() } }
        findViewById<Button>(R.id.drawerAddTab).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); profiles.getOrNull(spinner.selectedItemPosition)?.let { showAddTabDialog(it) } }
        findViewById<Button>(R.id.drawerManageTabs).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); profiles.getOrNull(spinner.selectedItemPosition)?.let { showManageTabsDialog(it) } }
        findViewById<Button>(R.id.drawerShareProfile).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); profiles.getOrNull(spinner.selectedItemPosition)?.let { shareProfileFile(it) } }
        findViewById<Button>(R.id.drawerImportProfile).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
        findViewById<Button>(R.id.drawerClearSession).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); session.setInactive(clearWebView = true); updateActivationUi(); Toast.makeText(this, "تم مسح الجلسة وإغلاقها", Toast.LENGTH_SHORT).show() }
        findViewById<Button>(R.id.drawerShowLogs).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); val msg = if (activityLogs.isEmpty()) "لا توجد عمليات مسجلة بعد" else activityLogs.takeLast(20).joinToString("\n• ", prefix = "• "); AlertDialog.Builder(this).setTitle("سجل العمليات").setMessage(msg).setPositiveButton("إغلاق", null).show() }
    }

    private fun updateActivationUi() {
        if (session.isSessionActive && session.activeProfile != null) {
            btnToggleActivate.text = getString(R.string.close_active); tvStateBadge.text = getString(R.string.state_active)
            tvSubInfo.text = "نشط الآن: ${session.activeProfile!!.name}"; renderAccountTabs(session.activeProfile)
        } else {
            btnToggleActivate.text = getString(R.string.activate_open); tvStateBadge.text = getString(R.string.state_closed)
            tvSubInfo.text = "الحالة: مغلق"; renderAccountTabs(null)
        }
    }

    private fun formatProfileLabel(p: DeviceProfile): String {
        val tag = if (p.isOwnAccount) "[حسابي]" else "[بروفايل]"
        val fillTag = if (p.numId.isNotBlank() && p.password.isNotBlank()) " • AutoFill" else ""
        val tabTag = if (p.tabs.isNotEmpty()) " • ${p.tabs.size} Tabs" else ""
        val vpnTag = if (p.source == "vpn") " • VPN" else ""
        return "$tag ${p.name}$fillTag$tabTag$vpnTag"
    }

    private fun refreshSpinner(selectIndex: Int? = null) {
        adapter.clear(); adapter.addAll(profiles.map { formatProfileLabel(it) }); adapter.notifyDataSetChanged()
        if (selectIndex != null && selectIndex in profiles.indices) { spinner.setSelection(selectIndex); tvDrawerProfileInfo.text = "البروفايل المحدد: ${profiles[selectIndex].name}" }
    }

    // ---------------- clipboard ----------------
    private fun registerClipboardWatch() { if (!clipboardListenerRegistered) { clipboardManager.addPrimaryClipChangedListener(clipboardListener); clipboardListenerRegistered = true } }
    private fun unregisterClipboardWatch() { if (clipboardListenerRegistered) { clipboardManager.removePrimaryClipChangedListener(clipboardListener); clipboardListenerRegistered = false } }
    private fun readClipboardText(): String = clipboardManager.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
    private fun currentUserAgent(): String = webView.settings.userAgentString ?: DeviceProfile.DEFAULT_USER_AGENT

    // ---------------- persistence ----------------
    private fun persist() { synchronized(profiles) { repo.save(profiles.toList()) } }
    private fun addLog(entry: String) { activityLogs.add("[${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())}] $entry") }
}

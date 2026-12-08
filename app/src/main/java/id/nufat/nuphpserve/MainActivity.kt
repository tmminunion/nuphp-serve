package id.nufat.nuphpserve

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File

class MainActivity : AppCompatActivity() {

    private var activeTab = 0 // 0=Home, 1=Projects, 2=Code, 3=Settings
    private var pendingExportSlug: String? = null

    private lateinit var topStatusPill: TextView
    private lateinit var contentContainer: FrameLayout
    private lateinit var navButtons: List<TextView>

    private var tvHomeProject: TextView? = null
    private var tvHomeUrl: TextView? = null
    private var btnMasterToggle: Button? = null
    private var tvSrvHttpBadge: TextView? = null
    private var tvSrvDbBadge: TextView? = null
    private var tvSrvWsBadge: TextView? = null

    private var projectsListBox: LinearLayout? = null
    private var codeListBox: LinearLayout? = null
    private var tvCliOutput: TextView? = null

    private var btnSetAutoStart: Button? = null
    private var btnSetWakeLock: Button? = null
    private var tvPhpInfo: TextView? = null
    private var tvLogs: TextView? = null

    private val exportZipLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val slug = pendingExportSlug
        pendingExportSlug = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && slug != null) {
            Thread {
                try {
                    val dir = ProjectManager.getProjectDir(this, slug)
                    contentResolver.openOutputStream(uri)?.use { ProjectManager.exportProjectToZip(dir, it) }
                    runOnUiThread { Toast.makeText(this, "Exported: $slug.zip", Toast.LENGTH_SHORT).show() }
                } catch (t: Throwable) {
                    runOnUiThread { Toast.makeText(this, "Export gagal: ${t.message}", Toast.LENGTH_LONG).show() }
                }
            }.start()
        }
    }

    private val importZipLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val slug = "import-${System.currentTimeMillis() % 10000}"
            Toast.makeText(this, "Mengimpor ZIP...", Toast.LENGTH_SHORT).show()
            Thread {
                try {
                    val target = ProjectManager.getProjectDir(this, slug).apply { mkdirs() }
                    contentResolver.openInputStream(uri)?.use { ProjectManager.unzipStream(it, target) }
                    ServerPrefs.setActiveProject(this, slug)
                    ServerLog.add("Import ZIP selesai: $slug")
                    runOnUiThread {
                        Toast.makeText(this, "Imported & aktif: $slug", Toast.LENGTH_SHORT).show()
                        refreshAll()
                    }
                } catch (t: Throwable) {
                    runOnUiThread { Toast.makeText(this, "Import gagal: ${t.message}", Toast.LENGTH_LONG).show() }
                }
            }.start()
        }
    }

    private val logListener: () -> Unit = {
        runOnUiThread {
            tvLogs?.text = ServerLog.snapshot().ifEmpty { "No logs yet." }
            refreshHeaderAndStats()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        Thread {
            ProjectManager.ensureDefaultProject(this)
            runOnUiThread { refreshAll() }
        }.start()

        val rootView = buildRootUi()
        // Safe WindowInsets for Android 15/16 Edge-to-Edge (anti-overlap jam, baterai, & gesture bar)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(rootView)
        selectTab(0)
    }

    override fun onResume() {
        super.onResume()
        ServerLog.subscribe(logListener)
        refreshAll()
    }

    override fun onPause() {
        ServerLog.unsubscribe(logListener)
        super.onPause()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun roundedBg(fillHex: String, strokeHex: String? = null, radiusDp: Int = 14): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
        }

    private fun buildRootUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1120"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Clean Top Bar (Laragon-style minimal)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        topBar.addView(TextView(this).apply {
            text = "NuPHP Serve"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        topStatusPill = TextView(this).apply {
            text = "● STOPPED"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = roundedBg("#3F1418", "#991B1B", 20)
            setTextColor(Color.parseColor("#FCA5A5"))
        }
        topBar.addView(topStatusPill)
        root.addView(topBar)

        root.addView(divider())

        contentContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(contentContainer)

        root.addView(divider())

        // Clean Bottom Nav (4 crisp menus)
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val tabs = listOf("Home", "Projects", "Code", "Settings")
        val icons = listOf("⚡", "📦", "💻", "⚙️")
        navButtons = tabs.mapIndexed { idx, label ->
            TextView(this).apply {
                text = "${icons[idx]}\n$label"
                gravity = Gravity.CENTER
                textSize = 11f
                setPadding(dp(4), dp(6), dp(4), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { selectTab(idx) }
            }.also { bottomBar.addView(it) }
        }
        root.addView(bottomBar)
        return root
    }

    private fun selectTab(idx: Int) {
        activeTab = idx
        navButtons.forEachIndexed { i, tv ->
            if (i == idx) {
                tv.setTextColor(Color.parseColor("#38BDF8"))
                tv.setTypeface(null, Typeface.BOLD)
                tv.background = roundedBg("#1E293B", null, 10)
            } else {
                tv.setTextColor(Color.parseColor("#64748B"))
                tv.setTypeface(null, Typeface.NORMAL)
                tv.background = null
            }
        }
        contentContainer.removeAllViews()
        contentContainer.addView(
            when (idx) {
                0 -> buildHomePage()
                1 -> buildProjectsPage()
                2 -> buildCodePage()
                else -> buildSettingsPage()
            }
        )
        refreshAll()
    }

    // =========================================================================
    // TAB 0: HOME (Clean Laragon / XAMPP Control Panel)
    // =========================================================================
    private fun buildHomePage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        // Master Control Card
        val ctrl = makeCard()
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvHomeProject = TextView(this).apply {
            text = "starter"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headRow.addView(tvHomeProject)
        headRow.addView(makeSmallBtn("Switch", "#1E293B", "#38BDF8") { selectTab(1) })
        ctrl.addView(headRow)

        tvHomeUrl = TextView(this).apply {
            text = "http://127.0.0.1:8080"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, dp(4), 0, dp(14))
            setOnClickListener {
                val url = "http://${NuHttpServerService.getLocalIpAddress()}:${ServerPrefs.getPort(this@MainActivity)}/"
                copyText("Server URL", url)
            }
        }
        ctrl.addView(tvHomeUrl)

        btnMasterToggle = makeButton("▶  Start All", "#10B981", "#052E16").apply {
            setOnClickListener {
                if (NuHttpServerService.isRunning) {
                    NuHttpServerService.stop(this@MainActivity)
                } else {
                    NuHttpServerService.start(this@MainActivity)
                }
                window.decorView.postDelayed({ refreshAll() }, 300)
            }
        }
        ctrl.addView(btnMasterToggle)
        ctrl.addView(spaceV(10))

        // 4 Compact Action Pills (Laragon-style: Web | Auth | DB | WS)
        val pillRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pillRow.addView(makePillBtn("🌐 Web") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
        })
        pillRow.addView(spaceH(8))
        pillRow.addView(makePillBtn("🔐 Auth") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/login")
        })
        pillRow.addView(spaceH(8))
        pillRow.addView(makePillBtn("🗄️ DB") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/db")
        })
        pillRow.addView(spaceH(8))
        pillRow.addView(makePillBtn("⚡ WS") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/ws")
        })
        ctrl.addView(pillRow)
        col.addView(ctrl)

        // XAMPP-style Modules Table
        val srvCard = makeCard()
        srvCard.addView(sectionTitle("Services"))

        val rowHttp = makeServiceRow("HTTP · PHP 8.3", ":8080", "Open") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
        }
        tvSrvHttpBadge = rowHttp.second
        srvCard.addView(rowHttp.first)

        val rowDb = makeServiceRow("SQLite 3", "database.sqlite", "Admin") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/db")
        }
        tvSrvDbBadge = rowDb.second
        srvCard.addView(rowDb.first)

        val rowWs = makeServiceRow("WebSocket", "/ws/lobby", "Test") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/ws")
        }
        tvSrvWsBadge = rowWs.second
        srvCard.addView(rowWs.first)

        col.addView(srvCard)
        scroll.addView(col)
        return scroll
    }

    // =========================================================================
    // TAB 1: PROJECTS (Clean + New / Import / Export)
    // =========================================================================
    private fun buildProjectsPage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(12)
            layoutParams = lp
        }
        bar.addView(makeButton("+ New Project", "#10B981", "#052E16").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showCreateProjectDialog() }
        })
        bar.addView(spaceH(8))
        bar.addView(makeButton("Import ZIP", "#1E293B", "#38BDF8").apply {
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                }
                importZipLauncher.launch(intent)
            }
        })
        col.addView(bar)

        projectsListBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(projectsListBox)

        scroll.addView(col)
        return scroll
    }

    private fun refreshProjectsList() {
        val box = projectsListBox ?: return
        box.removeAllViews()
        val active = ServerPrefs.getActiveProject(this)
        val projects = ProjectManager.listProjects(this)

        for (dir in projects) {
            val isAct = dir.name == active
            val card = makeCard().apply {
                background = roundedBg("#111C33", if (isAct) "#38BDF8" else "#1E293B", 12)
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(10))
            }
            val fw = ProjectManager.detectFramework(dir)
            top.addView(TextView(this).apply {
                text = "${dir.name}  ·  $fw"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (isAct) {
                top.addView(TextView(this).apply {
                    text = "ACTIVE"
                    textSize = 10f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor("#38BDF8"))
                    background = roundedBg("#0B1120", "#0284C7", 8)
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                })
            }
            card.addView(top)

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (!isAct) {
                row.addView(makeSmallBtn("Use", "#10B981", "#052E16") {
                    ServerPrefs.setActiveProject(this, dir.name)
                    refreshAll()
                })
                row.addView(spaceH(6))
            }
            row.addView(makeSmallBtn("Open", "#0284C7", "#FFFFFF") {
                ServerPrefs.setActiveProject(this, dir.name)
                if (!NuHttpServerService.isRunning) NuHttpServerService.start(this)
                openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
            })
            row.addView(spaceH(6))
            row.addView(makeSmallBtn("Export", "#334155", "#E2E8F0") {
                pendingExportSlug = dir.name
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                    putExtra(Intent.EXTRA_TITLE, "${dir.name}.zip")
                }
                exportZipLauncher.launch(intent)
            })
            if (projects.size > 1) {
                row.addView(spaceH(6))
                row.addView(makeSmallBtn("Delete", "#7F1D1D", "#FCA5A5") {
                    ProjectManager.deleteProject(this, dir.name)
                    refreshAll()
                })
            }
            card.addView(row)
            box.addView(card)
        }
    }

    private fun showCreateProjectDialog() {
        val options = arrayOf(
            "NuPHP v3.1 (Offline · Auth + SQLite)",
            "Native PHP (Offline · Blank + SQLite)",
            "WordPress + SQLite (Online 1-Klik)"
        )
        AlertDialog.Builder(this)
            .setTitle("New Project")
            .setItems(options) { _, which ->
                val defaultName = when (which) {
                    0 -> "nuphp-app"
                    1 -> "native-app"
                    else -> "my-wordpress"
                }
                val et = EditText(this).apply {
                    hint = "project-name"
                    setText(defaultName)
                }
                val wrap = LinearLayout(this).apply {
                    setPadding(dp(18), dp(12), dp(18), dp(4))
                    addView(et, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
                AlertDialog.Builder(this)
                    .setTitle(options[which])
                    .setView(wrap)
                    .setPositiveButton("Create") { _, _ ->
                        val raw = et.text.toString().trim()
                        if (raw.isEmpty()) return@setPositiveButton
                        Toast.makeText(this, if (which == 2) "Downloading WordPress + SQLite..." else "Creating...", Toast.LENGTH_LONG).show()
                        Thread {
                            val (ok, msg) = when (which) {
                                0 -> ProjectManager.createNuPhpProject(this, raw)
                                1 -> ProjectManager.createNativePhpProject(this, raw)
                                else -> ProjectManager.createWordPressSqliteProject(this, raw) { step ->
                                    runOnUiThread { Toast.makeText(this, step, Toast.LENGTH_SHORT).show() }
                                }
                            }
                            runOnUiThread {
                                Toast.makeText(this, if (ok) "Ready: $msg" else "Error: $msg", Toast.LENGTH_LONG).show()
                                refreshAll()
                            }
                        }.start()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            .show()
    }

    // =========================================================================
    // TAB 2: CODE & CLI
    // =========================================================================
    private fun buildCodePage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        val cliCard = makeCard()
        cliCard.addView(sectionTitle("CLI · php nu"))
        val cmdRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val etCmd = EditText(this).apply {
            hint = "nu"
            setText("nu")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            background = roundedBg("#0B1120", "#334155", 10)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        cmdRow.addView(etCmd)
        cmdRow.addView(spaceH(8))
        cmdRow.addView(makeButton("Run", "#38BDF8", "#0B1120").apply {
            setOnClickListener {
                val cmd = etCmd.text.toString().trim()
                tvCliOutput?.text = "$ php $cmd ..."
                Thread {
                    val out = PhpRuntime.runCli(this@MainActivity, ProjectManager.getActiveProjectDir(this@MainActivity), cmd)
                    runOnUiThread { tvCliOutput?.text = out }
                }.start()
            }
        })
        cliCard.addView(cmdRow)
        cliCard.addView(spaceV(8))

        tvCliOutput = TextView(this).apply {
            text = "$ php nu"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            background = roundedBg("#0B1120", "#1E293B", 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        cliCard.addView(tvCliOutput)
        col.addView(cliCard)

        val filesCard = makeCard()
        filesCard.addView(sectionTitle("Files · ${ServerPrefs.getActiveProject(this)}"))
        codeListBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        filesCard.addView(codeListBox)
        col.addView(filesCard)

        scroll.addView(col)
        return scroll
    }

    private fun refreshCodeFiles() {
        val box = codeListBox ?: return
        box.removeAllViews()
        val projDir = ProjectManager.getActiveProjectDir(this)
        val base = projDir.canonicalPath
        for (file in ProjectManager.listEditableFiles(projDir)) {
            val rel = file.canonicalPath.removePrefix(base).trimStart(File.separatorChar)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBg("#0B1120", "#1E293B", 10)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = dp(6)
                layoutParams = lp
            }
            row.addView(TextView(this).apply {
                text = rel
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#E2E8F0"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(makeSmallBtn("Edit", "#1E293B", "#38BDF8") { showCodeEditor(file, rel) })
            box.addView(row)
        }
    }

    private fun showCodeEditor(file: File, relName: String) {
        val et = EditText(this).apply {
            setText(try { file.readText() } catch (_: Throwable) { "" })
            minLines = 12
            maxLines = 18
            gravity = Gravity.TOP or Gravity.START
            typeface = Typeface.MONOSPACE
            textSize = 11f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(12), dp(8), dp(12), dp(4))
            addView(et, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(this)
            .setTitle(relName)
            .setView(wrap)
            .setPositiveButton("Save") { _, _ ->
                try {
                    file.writeText(et.text.toString())
                    Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
                } catch (t: Throwable) {
                    Toast.makeText(this, "Error: ${t.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // =========================================================================
    // TAB 3: SETTINGS
    // =========================================================================
    private fun buildSettingsPage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        val cfg = makeCard()
        cfg.addView(sectionTitle("Server"))
        val portRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val etPort = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(ServerPrefs.getPort(this@MainActivity).toString())
            setTextColor(Color.WHITE)
            background = roundedBg("#0B1120", "#334155", 10)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        portRow.addView(etPort)
        portRow.addView(spaceH(8))
        portRow.addView(makeButton("Set Port", "#0284C7", "#FFFFFF").apply {
            setOnClickListener {
                val p = etPort.text.toString().toIntOrNull() ?: 8080
                ServerPrefs.setPort(this@MainActivity, p)
                if (NuHttpServerService.isRunning) {
                    NuHttpServerService.stop(this@MainActivity)
                    window.decorView.postDelayed({ NuHttpServerService.start(this@MainActivity) }, 350)
                }
                Toast.makeText(this@MainActivity, "Port $p", Toast.LENGTH_SHORT).show()
            }
        })
        cfg.addView(portRow)
        cfg.addView(spaceV(8))

        btnSetAutoStart = makeButton("Auto-Start Boot: OFF", "#1E293B", "#E2E8F0").apply {
            setOnClickListener {
                ServerPrefs.setAutoStartEnabled(this@MainActivity, !ServerPrefs.isAutoStartEnabled(this@MainActivity))
                refreshAll()
            }
        }
        cfg.addView(btnSetAutoStart)
        cfg.addView(spaceV(8))

        btnSetWakeLock = makeButton("WakeLock: ON", "#1E293B", "#4ADE80").apply {
            setOnClickListener {
                ServerPrefs.setWakeLockEnabled(this@MainActivity, !ServerPrefs.isWakeLockEnabled(this@MainActivity))
                if (NuHttpServerService.isRunning) NuHttpServerService.start(this@MainActivity)
                refreshAll()
            }
        }
        cfg.addView(btnSetWakeLock)
        col.addView(cfg)

        val phpCard = makeCard()
        phpCard.addView(sectionTitle("PHP Runtime"))
        tvPhpInfo = TextView(this).apply {
            text = "Tap Check to inspect PHP 8.3"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, 0, 0, dp(8))
        }
        phpCard.addView(tvPhpInfo)
        phpCard.addView(makeButton("Check PHP", "#1E293B", "#38BDF8").apply {
            setOnClickListener {
                tvPhpInfo?.text = "Checking..."
                Thread {
                    val v = PhpRuntime.getVersion(this@MainActivity)
                    val m = PhpRuntime.getLoadedModules(this@MainActivity)
                    runOnUiThread { tvPhpInfo?.text = "$v\n$m" }
                }.start()
            }
        })
        col.addView(phpCard)

        val logCard = makeCard()
        val lh = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        lh.addView(sectionTitle("Logs").apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        lh.addView(makeSmallBtn("Clear", "#1E293B", "#94A3B8") { ServerLog.clear() })
        logCard.addView(lh)
        tvLogs = TextView(this).apply {
            text = ServerLog.snapshot().ifEmpty { "No logs yet." }
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            background = roundedBg("#0B1120", "#1E293B", 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        logCard.addView(tvLogs)
        col.addView(logCard)

        scroll.addView(col)
        return scroll
    }

    // =========================================================================
    // REFRESH & COMPACT UI HELPERS
    // =========================================================================
    private fun refreshAll() {
        refreshHeaderAndStats()
        when (activeTab) {
            1 -> refreshProjectsList()
            2 -> refreshCodeFiles()
            3 -> {
                val auto = ServerPrefs.isAutoStartEnabled(this)
                btnSetAutoStart?.text = if (auto) "Auto-Start Boot: ON" else "Auto-Start Boot: OFF"
                val wake = ServerPrefs.isWakeLockEnabled(this)
                btnSetWakeLock?.text = if (wake) "WakeLock: ON" else "WakeLock: OFF"
                tvLogs?.text = ServerLog.snapshot().ifEmpty { "No logs yet." }
            }
        }
    }

    private fun refreshHeaderAndStats() {
        val on = NuHttpServerService.isRunning
        val port = ServerPrefs.getPort(this)
        val ip = NuHttpServerService.getLocalIpAddress()
        val proj = ServerPrefs.getActiveProject(this)

        topStatusPill.text = if (on) "● RUNNING" else "● STOPPED"
        topStatusPill.background = roundedBg(if (on) "#052E16" else "#3F1418", if (on) "#166534" else "#991B1B", 20)
        topStatusPill.setTextColor(Color.parseColor(if (on) "#4ADE80" else "#FCA5A5"))

        tvHomeProject?.text = proj
        tvHomeUrl?.text = "http://$ip:$port  (tap to copy)"
        btnMasterToggle?.apply {
            text = if (on) "■  Stop Server" else "▶  Start All"
            background = roundedBg(if (on) "#EF4444" else "#10B981", null, 12)
            setTextColor(Color.parseColor(if (on) "#FFFFFF" else "#052E16"))
        }

        tvSrvHttpBadge?.apply {
            text = if (on) ":$port" else "OFF"
            setTextColor(Color.parseColor(if (on) "#4ADE80" else "#64748B"))
        }
        tvSrvDbBadge?.apply {
            text = "READY"
            setTextColor(Color.parseColor("#4ADE80"))
        }
        tvSrvWsBadge?.apply {
            text = if (on) "${WebSocketHub.clientCount()} conn" else "OFF"
            setTextColor(Color.parseColor(if (on) "#38BDF8" else "#64748B"))
        }
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(Color.parseColor("#1E293B"))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun makePageColumn() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(18))
    }

    private fun makeCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBg("#111C33", "#1E293B", 14)
        setPadding(dp(14), dp(14), dp(14), dp(14))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(12)
        layoutParams = lp
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#94A3B8"))
        setPadding(0, 0, 0, dp(10))
    }

    private fun makePillBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#E2E8F0"))
        background = roundedBg("#1E293B", "#334155", 10)
        setPadding(dp(6), dp(10), dp(6), dp(10))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { onClick() }
    }

    private fun makeServiceRow(name: String, sub: String, actionLabel: String, onAction: () -> Unit): Pair<LinearLayout, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg("#0B1120", "#1E293B", 10)
            setPadding(dp(12), dp(10), dp(10), dp(10))
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(8)
            layoutParams = lp
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(TextView(this).apply {
            text = name; textSize = 13f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        })
        left.addView(TextView(this).apply {
            text = sub; textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(Color.parseColor("#64748B"))
        })
        row.addView(left)

        val badge = TextView(this).apply {
            text = "OFF"; textSize = 11f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#64748B")); setPadding(dp(8), 0, dp(10), 0)
        }
        row.addView(badge)
        row.addView(makeSmallBtn(actionLabel, "#1E293B", "#38BDF8", onAction))
        return row to badge
    }

    private fun makeButton(label: String, bgHex: String, textHex: String) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f; setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex)); background = roundedBg(bgHex, null, 10)
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    private fun makeSmallBtn(label: String, bgHex: String, textHex: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 11f; setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex)); background = roundedBg(bgHex, null, 8)
        setPadding(dp(10), dp(6), dp(10), dp(6)); setOnClickListener { onClick() }
    }

    private fun spaceH(w: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(w), 1) }
    private fun spaceV(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }

    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (t: Throwable) { Toast.makeText(this, "Error: ${t.message}", Toast.LENGTH_SHORT).show() }
    }

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "$label copied", Toast.LENGTH_SHORT).show()
    }
}

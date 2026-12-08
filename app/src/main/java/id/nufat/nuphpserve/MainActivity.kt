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
import java.io.File

class MainActivity : AppCompatActivity() {

    private var activeTab = 0 // 0=Home, 1=Projects, 2=Code&CLI, 3=Settings
    private var pendingExportSlug: String? = null

    private lateinit var topStatusPill: TextView
    private lateinit var contentContainer: FrameLayout
    private lateinit var navButtons: List<TextView>

    private var tvHomeTitle: TextView? = null
    private var tvHomeUrl: TextView? = null
    private var btnHomeToggle: Button? = null
    private var tvStatHttp: TextView? = null
    private var tvStatPhp: TextView? = null
    private var tvStatDb: TextView? = null
    private var tvStatWs: TextView? = null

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
                    contentResolver.openOutputStream(uri)?.use { os ->
                        ProjectManager.exportProjectToZip(dir, os)
                    }
                    runOnUiThread {
                        Toast.makeText(this, "Project $slug berhasil di-export ke ZIP!", Toast.LENGTH_LONG).show()
                    }
                } catch (t: Throwable) {
                    runOnUiThread {
                        Toast.makeText(this, "Gagal export: ${t.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
    }

    private val logListener: () -> Unit = {
        runOnUiThread {
            tvLogs?.text = ServerLog.snapshot().ifEmpty { "(Belum ada log)" }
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

        // Seed default NuPHP starter project on background thread
        Thread {
            ProjectManager.ensureDefaultProject(this)
            runOnUiThread { refreshAll() }
        }.start()

        setContentView(buildRootUi())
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
            setBackgroundColor(Color.parseColor("#090D16"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleBox.addView(TextView(this).apply {
            text = "NuPHP Serve"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00F2FE"))
        })
        titleBox.addView(TextView(this).apply {
            text = "PHP 8.3 • NuPHP v3.1 • SQLite • WebSocket"
            textSize = 11f
            setTextColor(Color.parseColor("#94A3B8"))
        })
        topBar.addView(titleBox)

        topStatusPill = TextView(this).apply {
            text = "● OFFLINE"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = roundedBg("#450A0A", "#991B1B", 20)
            setTextColor(Color.parseColor("#FCA5A5"))
        }
        topBar.addView(topStatusPill)
        root.addView(topBar)

        root.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#1E293B"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        contentContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(contentContainer)

        root.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#1E293B"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        // Bottom 4-Menu Navigation Bar
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(6), dp(8), dp(6), dp(10))
        }
        val tabs = listOf("🏠\nHome", "📦\nProjects", "💻\nCode/CLI", "⚙️\nSettings")
        navButtons = tabs.mapIndexed { idx, label ->
            TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 12f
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
                tv.setTextColor(Color.parseColor("#00F2FE"))
                tv.setTypeface(null, Typeface.BOLD)
                tv.background = roundedBg("#1E293B", "#0284C7", 10)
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
                2 -> buildCodeCliPage()
                else -> buildSettingsPage()
            }
        )
        refreshAll()
    }

    // =========================================================================
    // TAB 0: HOME
    // =========================================================================
    private fun buildHomePage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        val hero = makeCard()
        tvHomeTitle = TextView(this).apply {
            text = "Project Aktif: starter"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
        }
        hero.addView(tvHomeTitle)

        tvHomeUrl = TextView(this).apply {
            text = "http://127.0.0.1:8080/"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#00F2FE"))
            setPadding(0, dp(6), 0, dp(12))
        }
        hero.addView(tvHomeUrl)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnHomeToggle = makeButton("Start Server", "#10B981", "#052E16").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (NuHttpServerService.isRunning) {
                    NuHttpServerService.stop(this@MainActivity)
                } else {
                    NuHttpServerService.start(this@MainActivity)
                }
                window.decorView.postDelayed({ refreshAll() }, 350)
            }
        }
        btnRow.addView(btnHomeToggle)
        btnRow.addView(spaceH(8))
        btnRow.addView(makeButton("Buka Web", "#0284C7", "#FFFFFF").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { openUrl("http://127.0.0.1:${ServerPrefs.getPort(this@MainActivity)}/") }
        })
        btnRow.addView(spaceH(8))
        btnRow.addView(makeButton("Salin", "#334155", "#FFFFFF").apply {
            setOnClickListener {
                val url = "http://${NuHttpServerService.getLocalIpAddress()}:${ServerPrefs.getPort(this@MainActivity)}/"
                copyText("NuPHP URL", url)
            }
        })
        hero.addView(btnRow)
        col.addView(hero)

        // 2x2 Stats
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        val sHttp = makeStatTile("🌐 HTTP Server", "Port 8080")
        tvStatHttp = sHttp.second
        row1.addView(sHttp.first.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        row1.addView(spaceH(10))
        val sPhp = makeStatTile("🐘 PHP Engine", "Checking...")
        tvStatPhp = sPhp.second
        row1.addView(sPhp.first.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        col.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }
        val sDb = makeStatTile("🗄️ SQLite DB", "Ready")
        tvStatDb = sDb.second
        row2.addView(sDb.first.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        row2.addView(spaceH(10))
        val sWs = makeStatTile("⚡ WebSocket", "0 clients")
        tvStatWs = sWs.second
        row2.addView(sWs.first.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        col.addView(row2)

        // Quick Launch Menu
        val menu = makeCard()
        menu.addView(sectionTitle("Menu Cepat NuPHP"))
        menu.addView(makeMenuItem("🌐 Buka Website NuPHP", "Preview langsung halaman utama project aktif") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
        })
        menu.addView(makeMenuItem("🔐 Demo Login & Auth NuPHP", "Coba /login (admin@nuphp.local / password123)") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/login")
        })
        menu.addView(makeMenuItem("🗄️ SQLite DB Manager", "Kelola tabel & jalankan query SQL di /_admin/db") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/db")
        })
        menu.addView(makeMenuItem("⚡ WebSocket Server Demo", "Tes chat & broadcast realtime di /_admin/ws") {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/ws")
        })
        menu.addView(makeMenuItem("📦 Buat Project NuPHP Baru", "1 klik ekstrak starter NuPHP + vendor offline") {
            selectTab(1)
        })
        col.addView(menu)

        scroll.addView(col)
        return scroll
    }

    // =========================================================================
    // TAB 1: PROJECTS
    // =========================================================================
    private fun buildProjectsPage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        val topCard = makeCard()
        topCard.addView(sectionTitle("📦 NuPHP Project Manager"))
        topCard.addView(TextView(this).apply {
            text = "Setiap project baru otomatis berisi NuPHP v3.1.1 + vendor/ (Eloquent, Blade, Guzzle, JWT, PHPMailer, Monolog) + Basic Auth + SQLite siap pakai!"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, 0, 0, dp(10))
        })
        topCard.addView(makeButton("+ Buat Project NuPHP Baru (Offline)", "#10B981", "#052E16").apply {
            setOnClickListener { showCreateProjectDialog() }
        })
        col.addView(topCard)

        val listCard = makeCard()
        listCard.addView(sectionTitle("Daftar Project"))
        projectsListBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listCard.addView(projectsListBox)
        col.addView(listCard)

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
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg("#090D16", if (isAct) "#00F2FE" else "#1E293B", 12)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = dp(8)
                layoutParams = lp
            }
            card.addView(TextView(this).apply {
                text = if (isAct) "● ${dir.name}  (AKTIF)" else "📁 ${dir.name}"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (isAct) "#00F2FE" else "#F1F5F9"))
            })
            card.addView(TextView(this).apply {
                text = dir.absolutePath
                textSize = 10f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#64748B"))
                setPadding(0, dp(2), 0, dp(8))
            })

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (!isAct) {
                row.addView(makeSmallBtn("Aktifkan", "#10B981") {
                    ServerPrefs.setActiveProject(this, dir.name)
                    ServerLog.add("Project aktif diganti ke: ${dir.name}")
                    refreshAll()
                })
                row.addView(spaceH(6))
            }
            row.addView(makeSmallBtn("Buka", "#0284C7") {
                ServerPrefs.setActiveProject(this, dir.name)
                if (!NuHttpServerService.isRunning) NuHttpServerService.start(this)
                openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
            })
            row.addView(spaceH(6))
            row.addView(makeSmallBtn("Export ZIP", "#475569") {
                pendingExportSlug = dir.name
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                    putExtra(Intent.EXTRA_TITLE, "${dir.name}-nuphp.zip")
                }
                exportZipLauncher.launch(intent)
            })
            if (projects.size > 1) {
                row.addView(spaceH(6))
                row.addView(makeSmallBtn("Hapus", "#991B1B") {
                    ProjectManager.deleteProject(this, dir.name)
                    refreshAll()
                })
            }
            card.addView(row)
            box.addView(card)
        }
    }

    private fun showCreateProjectDialog() {
        val et = EditText(this).apply {
            hint = "Nama project (mis. toko-online)"
            setText("app-baru")
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(18), dp(12), dp(18), dp(4))
            addView(et, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(this)
            .setTitle("Buat Project NuPHP Baru")
            .setView(wrap)
            .setPositiveButton("Buat") { _, _ ->
                val raw = et.text.toString().trim()
                if (raw.isEmpty()) return@setPositiveButton
                Toast.makeText(this, "Mengekstrak NuPHP Starter...", Toast.LENGTH_SHORT).show()
                Thread {
                    val (ok, msg) = ProjectManager.createNuPhpProject(this, raw)
                    runOnUiThread {
                        Toast.makeText(this, if (ok) "Project '$msg' siap dipakai!" else "Gagal: $msg", Toast.LENGTH_LONG).show()
                        refreshAll()
                    }
                }.start()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // =========================================================================
    // TAB 2: CODE & CLI (php nu)
    // =========================================================================
    private fun buildCodeCliPage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        // php nu CLI runner
        val cliCard = makeCard()
        cliCard.addView(sectionTitle("⌨️ NuPHP CLI Runner (php nu)"))
        val etCmd = EditText(this).apply {
            hint = "Perintah (contoh: nu atau -v)"
            setText("nu")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            background = roundedBg("#090D16", "#334155", 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        cliCard.addView(etCmd)
        cliCard.addView(spaceV(8))
        cliCard.addView(makeButton("▶ Jalankan php ...", "#00F2FE", "#090D16").apply {
            setOnClickListener {
                val cmd = etCmd.text.toString().trim()
                tvCliOutput?.text = "Menjalankan: php $cmd ..."
                Thread {
                    val out = PhpRuntime.runCli(this@MainActivity, ProjectManager.getActiveProjectDir(this@MainActivity), cmd)
                    runOnUiThread { tvCliOutput?.text = out }
                }.start()
            }
        })
        cliCard.addView(spaceV(8))
        tvCliOutput = TextView(this).apply {
            text = "Siap menjalankan CLI `php nu` di project aktif."
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            background = roundedBg("#090D16", "#1E293B", 10)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        cliCard.addView(tvCliOutput)
        col.addView(cliCard)

        // File explorer & code editor
        val filesCard = makeCard()
        filesCard.addView(sectionTitle("📝 Editor File Project (${ServerPrefs.getActiveProject(this)})"))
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
        val files = ProjectManager.listEditableFiles(projDir)

        for (file in files) {
            val rel = file.canonicalPath.removePrefix(base).trimStart(File.separatorChar)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBg("#090D16", "#1E293B", 10)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = dp(6)
                layoutParams = lp
            }
            row.addView(TextView(this).apply {
                text = "📄 $rel"
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#E2E8F0"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(makeSmallBtn("Edit", "#0284C7") { showCodeEditor(file, rel) })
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
            .setTitle("Edit $relName")
            .setView(wrap)
            .setPositiveButton("Simpan") { _, _ ->
                try {
                    file.writeText(et.text.toString())
                    ServerLog.add("Disimpan: $relName")
                    Toast.makeText(this, "Tersimpan: $relName", Toast.LENGTH_SHORT).show()
                } catch (t: Throwable) {
                    Toast.makeText(this, "Gagal simpan: ${t.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // =========================================================================
    // TAB 3: SETTINGS & LOGS
    // =========================================================================
    private fun buildSettingsPage(): View {
        val scroll = ScrollView(this)
        val col = makePageColumn()

        val cfgCard = makeCard()
        cfgCard.addView(sectionTitle("⚙️ Pengaturan Server"))
        val etPort = EditText(this).apply {
            hint = "Port HTTP (default 8080)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(ServerPrefs.getPort(this@MainActivity).toString())
            setTextColor(Color.WHITE)
            background = roundedBg("#090D16", "#334155", 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        cfgCard.addView(etPort)
        cfgCard.addView(spaceV(8))
        cfgCard.addView(makeButton("Simpan Port & Restart Server", "#0284C7", "#FFFFFF").apply {
            setOnClickListener {
                val p = etPort.text.toString().toIntOrNull() ?: 8080
                ServerPrefs.setPort(this@MainActivity, p)
                if (NuHttpServerService.isRunning) {
                    NuHttpServerService.stop(this@MainActivity)
                    window.decorView.postDelayed({ NuHttpServerService.start(this@MainActivity) }, 400)
                }
                Toast.makeText(this@MainActivity, "Port disimpan: $p", Toast.LENGTH_SHORT).show()
            }
        })
        cfgCard.addView(spaceV(8))

        btnSetAutoStart = makeButton("Auto-Start Boot: OFF", "#1E293B", "#00F2FE").apply {
            setOnClickListener {
                val next = !ServerPrefs.isAutoStartEnabled(this@MainActivity)
                ServerPrefs.setAutoStartEnabled(this@MainActivity, next)
                refreshAll()
            }
        }
        cfgCard.addView(btnSetAutoStart)
        cfgCard.addView(spaceV(8))

        btnSetWakeLock = makeButton("WakeLock + WifiLock: ON", "#1E293B", "#4ADE80").apply {
            setOnClickListener {
                val next = !ServerPrefs.isWakeLockEnabled(this@MainActivity)
                ServerPrefs.setWakeLockEnabled(this@MainActivity, next)
                if (NuHttpServerService.isRunning) NuHttpServerService.start(this@MainActivity)
                refreshAll()
            }
        }
        cfgCard.addView(btnSetWakeLock)
        col.addView(cfgCard)

        // PHP Engine Info
        val phpCard = makeCard()
        phpCard.addView(sectionTitle("🐘 Embedded PHP Runtime"))
        tvPhpInfo = TextView(this).apply {
            text = "Klik tombol di bawah untuk memeriksa versi & ekstensi PHP."
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(2), 0, dp(8))
        }
        phpCard.addView(tvPhpInfo)
        phpCard.addView(makeButton("Cek Versi & Modul PHP", "#00F2FE", "#090D16").apply {
            setOnClickListener {
                tvPhpInfo?.text = "Memeriksa libphp.so..."
                Thread {
                    val v = PhpRuntime.getVersion(this@MainActivity)
                    val m = PhpRuntime.getLoadedModules(this@MainActivity)
                    runOnUiThread { tvPhpInfo?.text = "$v\n\nEkstensi:\n$m" }
                }.start()
            }
        })
        col.addView(phpCard)

        // Live Logs
        val logCard = makeCard()
        val lh = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        lh.addView(sectionTitle("📜 Live Server Logs").apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        lh.addView(makeSmallBtn("Clear", "#475569") { ServerLog.clear() })
        logCard.addView(lh)
        tvLogs = TextView(this).apply {
            text = ServerLog.snapshot().ifEmpty { "(Belum ada log)" }
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            background = roundedBg("#090D16", "#1E293B", 10)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        logCard.addView(tvLogs)
        col.addView(logCard)

        scroll.addView(col)
        return scroll
    }

    // =========================================================================
    // REFRESH & HELPERS
    // =========================================================================
    private fun refreshAll() {
        refreshHeaderAndStats()
        when (activeTab) {
            1 -> refreshProjectsList()
            2 -> refreshCodeFiles()
            3 -> {
                val auto = ServerPrefs.isAutoStartEnabled(this)
                btnSetAutoStart?.text = if (auto) "Auto-Start saat Restart: ON ✓" else "Auto-Start saat Restart: OFF"
                val wake = ServerPrefs.isWakeLockEnabled(this)
                btnSetWakeLock?.text = if (wake) "WakeLock + WifiLock: ON ✓" else "WakeLock + WifiLock: OFF"
                tvLogs?.text = ServerLog.snapshot().ifEmpty { "(Belum ada log)" }
            }
        }
    }

    private fun refreshHeaderAndStats() {
        val srvOn = NuHttpServerService.isRunning
        val port = ServerPrefs.getPort(this)
        val ip = NuHttpServerService.getLocalIpAddress()
        val proj = ServerPrefs.getActiveProject(this)
        val phpOk = PhpRuntime.isAvailable(this)

        if (srvOn) {
            topStatusPill.text = "● ONLINE"
            topStatusPill.background = roundedBg("#052E16", "#166534", 20)
            topStatusPill.setTextColor(Color.parseColor("#4ADE80"))
        } else {
            topStatusPill.text = "● OFFLINE"
            topStatusPill.background = roundedBg("#450A0A", "#991B1B", 20)
            topStatusPill.setTextColor(Color.parseColor("#FCA5A5"))
        }

        tvHomeTitle?.text = "Project Aktif: $proj"
        tvHomeUrl?.text = "LAN: http://$ip:$port/\nLocal: http://127.0.0.1:$port/"
        btnHomeToggle?.apply {
            text = if (srvOn) "Stop Server" else "Start Server"
            background = roundedBg(if (srvOn) "#EF4444" else "#10B981", null, 10)
            setTextColor(Color.parseColor(if (srvOn) "#FFFFFF" else "#052E16"))
        }

        tvStatHttp?.apply {
            text = if (srvOn) "ONLINE • ${NuHttpServerService.totalRequests} req" else "OFFLINE (:$port)"
            setTextColor(Color.parseColor(if (srvOn) "#4ADE80" else "#F87171"))
        }
        tvStatPhp?.apply {
            text = if (phpOk) "PHP 8.3 READY" else "NOT FOUND"
            setTextColor(Color.parseColor(if (phpOk) "#4ADE80" else "#F87171"))
        }
        tvStatDb?.apply {
            text = "SQLite 3 • Aktif"
            setTextColor(Color.parseColor("#4ADE80"))
        }
        tvStatWs?.apply {
            text = if (srvOn) "READY • ${WebSocketHub.clientCount()} client" else "OFFLINE"
            setTextColor(Color.parseColor(if (srvOn) "#00F2FE" else "#94A3B8"))
        }
    }

    private fun makePageColumn(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(18))
    }

    private fun makeCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBg("#111C33", "#1E293B", 14)
        setPadding(dp(14), dp(14), dp(14), dp(14))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(12)
        layoutParams = lp
    }

    private fun makeStatTile(title: String, value: String): Pair<LinearLayout, TextView> {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#111C33", "#1E293B", 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        tile.addView(TextView(this).apply { text = title; textSize = 11f; setTextColor(Color.parseColor("#94A3B8")) })
        val tv = TextView(this).apply {
            text = value; textSize = 13f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); setPadding(0, dp(4), 0, 0)
        }
        tile.addView(tv)
        return tile to tv
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text; textSize = 14f; setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#00F2FE")); setPadding(0, 0, 0, dp(8))
    }

    private fun makeMenuItem(title: String, subtitle: String, onClick: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#090D16", "#1E293B", 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(8)
            layoutParams = lp
            setOnClickListener { onClick() }
            addView(TextView(this@MainActivity).apply {
                text = title; textSize = 14f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#F1F5F9"))
            })
            addView(TextView(this@MainActivity).apply {
                text = subtitle; textSize = 11f; setTextColor(Color.parseColor("#94A3B8")); setPadding(0, dp(2), 0, 0)
            })
        }

    private fun makeButton(label: String, bgHex: String, textHex: String): Button = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f; setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex)); background = roundedBg(bgHex, null, 10)
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }

    private fun makeSmallBtn(label: String, bgHex: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        background = roundedBg(bgHex, null, 8); setPadding(dp(10), dp(6), dp(10), dp(6))
        setOnClickListener { onClick() }
    }

    private fun spaceH(w: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(w), 1) }
    private fun spaceV(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }

    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (t: Throwable) { Toast.makeText(this, "Gagal buka browser: ${t.message}", Toast.LENGTH_SHORT).show() }
    }

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "$label disalin!", Toast.LENGTH_SHORT).show()
    }
}

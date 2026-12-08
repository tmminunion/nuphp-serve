package id.nufat.nuphpserve

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.Spannable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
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

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private class NavItem(val box: LinearLayout, val icon: ImageView, val label: TextView)

class MainActivity : AppCompatActivity() {

    private var activeTab = 0 // 0=Home, 1=Projects, 2=Code, 3=Settings
    private var pendingExportSlug: String? = null

    private lateinit var topStatusPill: LinearLayout
    private lateinit var statusDot: View
    private lateinit var statusLabel: TextView
    private lateinit var contentContainer: FrameLayout
    private lateinit var navItems: List<NavItem>
    private var pulse: ObjectAnimator? = null

    private var tvHomeProject: TextView? = null
    private var tvHomeUrl: TextView? = null
    private var btnMasterToggle: Button? = null
    private var tvSrvHttpBadge: TextView? = null
    private var tvSrvDbBadge: TextView? = null
    private var tvSrvWsBadge: TextView? = null

    private var projectsListBox: LinearLayout? = null
    private var codeListBox: LinearLayout? = null
    private var tvCliOutput: TextView? = null

    private var swAutoStart: NeonToggle? = null
    private var swWakeLock: NeonToggle? = null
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

    override fun onDestroy() {
        stopPulse()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

    // =========================================================================
    // ROOT: top bar + content + floating nav
    // =========================================================================
    private fun buildRootUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GridBackground(resources.displayMetrics.density)
            layoutParams = lp(MATCH, MATCH)
        }

        // ---- Top bar: logo mark + title + live status pill
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
        }
        topBar.addView(ImageView(this).apply {
            setImageDrawable(NeonLogoDrawable())
            layoutParams = lp(dp(48), dp(48)).apply { rightMargin = dp(12) }
        })

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = lp(0, WRAP, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = SpannableString("NuPHP Serve").apply {
                setSpan(ForegroundColorSpan(Neon.CYAN), 6, 11, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            textSize = 23f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            setTextColor(Neon.TEXT)
        })
        titleCol.addView(TextView(this).apply {
            text = "Powerful  •  Fast  •  Secure"
            textSize = 11.5f
            letterSpacing = 0.03f
            setTextColor(Neon.MUTED)
        })
        topBar.addView(titleCol)

        statusDot = View(this).apply {
            background = Neon.oval(Neon.RED)
            layoutParams = lp(dp(8), dp(8)).apply { rightMargin = dp(8) }
        }
        statusLabel = TextView(this).apply {
            text = "STOPPED"
            textSize = 10.5f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
            setTextColor(Neon.RED)
        }
        topStatusPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Neon.chamferGhost(this@MainActivity, Neon.RED, 9f, true, 24, 170, 60)
            setPadding(dp(14), dp(8), dp(15), dp(8))
            addView(statusDot)
            addView(statusLabel)
        }
        topBar.addView(topStatusPill)
        root.addView(topBar)

        root.addView(View(this).apply {
            background = Neon.hairline()
            layoutParams = lp(MATCH, dp(1))
        })

        contentContainer = FrameLayout(this).apply {
            layoutParams = lp(MATCH, 0, 1f)
        }
        root.addView(contentContainer)

        // ---- Floating glass nav
        val navWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ChamferDrawable(
                this@MainActivity, 18f, false, Neon.alpha(Neon.CYAN, 130), Neon.alpha(Neon.VIOLET, 90),
                Neon.alpha(Neon.SURFACE, 246), glow = Neon.BLUE, glowAlpha = 45
            )
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = lp(MATCH, WRAP).apply { setMargins(dp(16), dp(6), dp(16), dp(10)) }
        }
        val labels = listOf("Home", "Projects", "Code", "Settings")
        val icons = listOf(
            R.drawable.ic_nav_home, R.drawable.ic_nav_projects,
            R.drawable.ic_nav_code, R.drawable.ic_nav_settings
        )
        navItems = labels.mapIndexed { idx, label ->
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(9), dp(4), dp(8))
                layoutParams = lp(0, WRAP, 1f)
                setOnClickListener { selectTab(idx) }
            }
            val icon = ImageView(this).apply {
                setImageResource(icons[idx])
                layoutParams = lp(dp(22), dp(22))
            }
            val tv = TextView(this).apply {
                text = label.uppercase()
                textSize = 9.5f
                letterSpacing = 0.12f
                gravity = Gravity.CENTER
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(4), 0, 0)
            }
            box.addView(icon)
            box.addView(tv)
            navWrap.addView(box)
            NavItem(box, icon, tv)
        }
        root.addView(navWrap)
        return root
    }

    private fun selectTab(idx: Int) {
        activeTab = idx
        navItems.forEachIndexed { i, n ->
            val on = i == idx
            val col = if (on) Neon.CYAN else Neon.DIM
            n.icon.imageTintList = ColorStateList.valueOf(col)
            n.label.setTextColor(col)
            n.label.setTypeface(Typeface.MONOSPACE, if (on) Typeface.BOLD else Typeface.NORMAL)
            n.box.background = if (on) {
                ChamferDrawable(
                    this, 14f, true, Neon.alpha(Neon.CYAN, 230), Neon.alpha(Neon.VIOLET, 170),
                    Color.parseColor("#0A2A44"), Color.parseColor("#0C1E3E"),
                    glow = Neon.CYAN, glowAlpha = 90
                )
            } else null
        }
        val page = when (idx) {
            0 -> buildHomePage()
            1 -> buildProjectsPage()
            2 -> buildCodePage()
            else -> buildSettingsPage()
        }
        contentContainer.removeAllViews()
        contentContainer.addView(page)
        page.alpha = 0f
        page.translationY = dp(10).toFloat()
        page.animate().alpha(1f).translationY(0f).setDuration(220).start()
        refreshAll()
    }

    // =========================================================================
    // TAB 0: HOME (control panel)
    // =========================================================================
    private fun buildHomePage(): View {
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = makePageColumn()

        // Master control card
        val ctrl = makeCard(active = true)
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
            layoutParams = lp(MATCH, WRAP).apply { rightMargin = dp(62) }
        }
        headRow.addView(ImageView(this).apply {
            setImageDrawable(HexIconDrawable())
            layoutParams = lp(dp(42), dp(42)).apply { rightMargin = dp(14) }
        })
        tvHomeProject = TextView(this).apply {
            text = "starter"
            textSize = 22f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = lp(0, WRAP, 1f)
        }
        headRow.addView(tvHomeProject)
        headRow.addView(makeSmallBtn("Switch", Kind.SECONDARY) { selectTab(1) })
        ctrl.addView(headRow)

        tvHomeUrl = TextView(this).apply {
            text = "http://127.0.0.1:8080"
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Neon.CYAN)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(14); rightMargin = dp(62) }
            setOnClickListener {
                val url = "http://${NuHttpServerService.getLocalIpAddress()}:${ServerPrefs.getPort(this@MainActivity)}/"
                copyText("Server URL", url)
            }
        }
        ctrl.addView(tvHomeUrl)

        btnMasterToggle = makeButton("▶  Start All", Kind.PRIMARY).apply {
            layoutParams = lp(MATCH, dp(58))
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
        ctrl.addView(spaceV(12))

        // 4 quick pills: Web | Auth | DB | WS
        val pillRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pillRow.addView(makePillBtn("Web", Neon.CYAN, Ico.GLOBE) {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
        })
        pillRow.addView(spaceH(8))
        pillRow.addView(makePillBtn("Auth", Neon.AMBER, Ico.SHIELD) {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/login")
        })
        pillRow.addView(spaceH(8))
        pillRow.addView(makePillBtn("DB", Neon.VIOLET, Ico.DB) {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/db")
        })
        pillRow.addView(spaceH(8))
        pillRow.addView(makePillBtn("WS", Neon.GREEN, Ico.BOLT) {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/ws")
        })
        ctrl.addView(pillRow)
        ctrl.layoutParams = FrameLayout.LayoutParams(MATCH, WRAP)
        val ctrlWrap = FrameLayout(this).apply { layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(14) } }
        ctrlWrap.addView(ctrl)
        ctrlWrap.addView(ImageView(this).apply {
            setImageDrawable(RackDrawable(this@MainActivity))
            layoutParams = FrameLayout.LayoutParams(dp(46), dp(84), Gravity.END or Gravity.TOP).apply {
                topMargin = dp(20); rightMargin = dp(20)
            }
        })
        col.addView(ctrlWrap)

        // Services
        val srvCard = makeCard()
        srvCard.addView(bigTitle("Services"))

        val rowHttp = makeServiceRow("HTTP - PHP 8.3", ":8080", "Open", Ico.CODE, Neon.VIOLET) {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
        }
        tvSrvHttpBadge = rowHttp.second
        srvCard.addView(rowHttp.first)

        val rowDb = makeServiceRow("SQLite 3", "database.sqlite", "Admin", Ico.DB, Neon.CYAN) {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/db")
        }
        tvSrvDbBadge = rowDb.second
        srvCard.addView(rowDb.first)

        val rowWs = makeServiceRow("WebSocket", "/ws/lobby", "Test", Ico.WIFI, Neon.VIOLET) {
            openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/_admin/ws")
        }
        tvSrvWsBadge = rowWs.second
        srvCard.addView(rowWs.first)

        col.addView(srvCard)
        scroll.addView(col)
        return scroll
    }

    // =========================================================================
    // TAB 1: PROJECTS
    // =========================================================================
    private fun buildProjectsPage(): View {
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = makePageColumn()

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(18) }
        }
        bar.addView(makeButton("+  New Project", Kind.PRIMARY).apply {
            layoutParams = lp(0, dp(50), 1f)
            setOnClickListener { showCreateProjectDialog() }
        })
        bar.addView(spaceH(10))
        bar.addView(makeButton("Import ZIP", Kind.SECONDARY).apply {
            layoutParams = lp(WRAP, dp(50))
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                }
                importZipLauncher.launch(intent)
            }
        })
        col.addView(bar)

        col.addView(sectionTitle("Projects"))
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
        val running = NuHttpServerService.isRunning
        val port = ServerPrefs.getPort(this)

        for (dir in projects) {
            val isAct = dir.name == active
            val fw = ProjectManager.detectFramework(dir).toString()

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = Neon.card(this@MainActivity, isAct)
                layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(12) }
            }

            // Accent strip (neon when active)
            card.addView(View(this).apply {
                background = if (isAct) {
                    GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Neon.CYAN, Neon.VIOLET)
                    ).apply { cornerRadius = dp(2).toFloat() }
                } else {
                    GradientDrawable().apply {
                        setColor(Neon.alpha(Neon.BLUE, 60))
                        cornerRadius = dp(2).toFloat()
                    }
                }
                layoutParams = lp(dp(3), MATCH).apply { setMargins(dp(12), dp(14), 0, dp(14)) }
            })

            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = lp(0, WRAP, 1f)
            }

            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(this).apply {
                text = dir.name
                textSize = 16f
                setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
                setTextColor(Color.WHITE)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
            })
            top.addView(makeChip(fw, frameworkColor(fw)).apply {
                (layoutParams as? LinearLayout.LayoutParams)?.leftMargin = dp(8)
            })
            top.addView(View(this).apply { layoutParams = lp(0, 1, 1f) })
            if (isAct) {
                top.addView(makeChip("● ACTIVE", Neon.GREEN))
            }
            body.addView(top)

            body.addView(TextView(this).apply {
                text = when {
                    isAct && running -> "serving on :$port"
                    isAct -> "selected · server stopped"
                    else -> "idle"
                }
                textSize = 10.5f
                typeface = Typeface.MONOSPACE
                setTextColor(if (isAct && running) Neon.GREEN else Neon.MUTED)
                setPadding(0, dp(5), 0, dp(12))
            })

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (!isAct) {
                row.addView(makeSmallBtn("Use", Kind.SUCCESS) {
                    ServerPrefs.setActiveProject(this, dir.name)
                    refreshAll()
                })
                row.addView(spaceH(8))
            }
            row.addView(makeSmallBtn("Open", Kind.SECONDARY) {
                ServerPrefs.setActiveProject(this, dir.name)
                if (!NuHttpServerService.isRunning) NuHttpServerService.start(this)
                openUrl("http://127.0.0.1:${ServerPrefs.getPort(this)}/")
            })
            row.addView(spaceH(8))
            row.addView(makeSmallBtn("Export", Kind.NEUTRAL) {
                pendingExportSlug = dir.name
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                    putExtra(Intent.EXTRA_TITLE, "${dir.name}.zip")
                }
                exportZipLauncher.launch(intent)
            })
            if (projects.size > 1) {
                row.addView(spaceH(8))
                row.addView(makeSmallBtn("Delete", Kind.DANGER) { confirmDelete(dir.name) })
            }
            body.addView(row)

            card.addView(body)
            box.addView(card)
        }
    }

    private fun confirmDelete(slug: String) {
        AlertDialog.Builder(this, R.style.NuDialog)
            .setTitle("Delete project?")
            .setMessage("\"$slug\" akan dihapus permanen dari perangkat.")
            .setPositiveButton("Delete") { _, _ ->
                ProjectManager.deleteProject(this, slug)
                refreshAll()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCreateProjectDialog() {
        val options = arrayOf(
            "NuPHP v3.1 (Offline · Auth + SQLite)",
            "Native PHP (Offline · Blank + SQLite)",
            "WordPress + SQLite (Online 1-Klik)"
        )
        AlertDialog.Builder(this, R.style.NuDialog)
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
                    styleInput(this)
                }
                val wrap = LinearLayout(this).apply {
                    setPadding(dp(18), dp(12), dp(18), dp(4))
                    addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
                }
                AlertDialog.Builder(this, R.style.NuDialog)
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
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = makePageColumn()

        val cliCard = makeCard()
        cliCard.addView(sectionTitle("CLI · php nu"))
        val cmdRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val etCmd = EditText(this).apply {
            hint = "nu"
            setText("nu")
            setSingleLine(true)
            styleInput(this)
            layoutParams = lp(0, WRAP, 1f)
        }
        cmdRow.addView(etCmd)
        cmdRow.addView(spaceH(10))
        cmdRow.addView(makeButton("Run", Kind.PRIMARY).apply {
            layoutParams = lp(WRAP, dp(46))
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
        cliCard.addView(spaceV(10))

        tvCliOutput = TextView(this).apply {
            text = "$ php nu"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#9BE7EF"))
            background = Neon.panel(this@MainActivity, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        cliCard.addView(tvCliOutput)
        col.addView(cliCard)

        val filesCard = makeCard()
        filesCard.addView(sectionTitle("Files · ${ServerPrefs.getActiveProject(this)}"))
        codeListBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        filesCard.addView(makeButton("Buka Editor", Kind.PRIMARY).apply {
            layoutParams = lp(MATCH, dp(50))
            setOnClickListener { openEditor(null) }
        })
        filesCard.addView(spaceV(12))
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
            val ext = file.extension.lowercase()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Neon.panel(this@MainActivity, 12)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(8) }
            }
            row.addView(makeChip(if (ext.isEmpty()) "FILE" else ext.take(4), extColor(ext)).apply {
                minWidth = dp(46)
                gravity = Gravity.CENTER
                (layoutParams as? LinearLayout.LayoutParams)?.rightMargin = dp(10)
            })
            row.addView(TextView(this).apply {
                text = rel
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(Neon.TEXT)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.MIDDLE
                layoutParams = lp(0, WRAP, 1f)
            })
            row.addView(makeSmallBtn("Edit", Kind.SECONDARY) { openEditor(rel) })
            box.addView(row)
        }
    }

    private fun openEditor(relName: String?) {
        startActivity(Intent(this, EditorActivity::class.java).putExtra("open", relName))
    }

    // =========================================================================
    // TAB 3: SETTINGS
    // =========================================================================
    private fun buildSettingsPage(): View {
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = makePageColumn()

        val cfg = makeCard()
        cfg.addView(sectionTitle("Server"))
        val portRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(14) }
        }
        val etPort = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(ServerPrefs.getPort(this@MainActivity).toString())
            setSingleLine(true)
            styleInput(this)
            layoutParams = lp(0, WRAP, 1f)
        }
        portRow.addView(etPort)
        portRow.addView(spaceH(10))
        portRow.addView(makeButton("Apply Port", Kind.SECONDARY).apply {
            layoutParams = lp(WRAP, dp(46))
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

        val autoRow = makeToggleRow("Auto-Start on Boot", "Jalankan server otomatis setelah HP menyala") { on ->
            ServerPrefs.setAutoStartEnabled(this, on)
            refreshAll()
        }
        swAutoStart = autoRow.second
        cfg.addView(autoRow.first)

        val wakeRow = makeToggleRow("WakeLock", "Tahan CPU & Wi-Fi tetap aktif saat layar mati") { on ->
            ServerPrefs.setWakeLockEnabled(this, on)
            if (NuHttpServerService.isRunning) NuHttpServerService.start(this)
            refreshAll()
        }
        swWakeLock = wakeRow.second
        cfg.addView(wakeRow.first)
        col.addView(cfg)

        val phpCard = makeCard()
        phpCard.addView(sectionTitle("PHP Runtime"))
        tvPhpInfo = TextView(this).apply {
            text = "Tap Check to inspect PHP 8.3"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Neon.MUTED)
            background = Neon.panel(this@MainActivity, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(12) }
        }
        phpCard.addView(tvPhpInfo)
        phpCard.addView(makeButton("Check PHP", Kind.SECONDARY).apply {
            layoutParams = lp(MATCH, dp(48))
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
        lh.addView(sectionTitle("Logs").apply { layoutParams = lp(0, WRAP, 1f) })
        lh.addView(makeSmallBtn("Clear", Kind.NEUTRAL) { ServerLog.clear() })
        logCard.addView(lh)
        tvLogs = TextView(this).apply {
            text = ServerLog.snapshot().ifEmpty { "No logs yet." }
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#9BE7EF"))
            background = Neon.panel(this@MainActivity, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        logCard.addView(tvLogs)
        col.addView(logCard)

        scroll.addView(col)
        return scroll
    }

    // =========================================================================
    // REFRESH
    // =========================================================================
    private fun refreshAll() {
        refreshHeaderAndStats()
        when (activeTab) {
            1 -> refreshProjectsList()
            2 -> refreshCodeFiles()
            3 -> {
                swAutoStart?.setChecked(ServerPrefs.isAutoStartEnabled(this))
                swWakeLock?.setChecked(ServerPrefs.isWakeLockEnabled(this))
                tvLogs?.text = ServerLog.snapshot().ifEmpty { "No logs yet." }
            }
        }
    }

    private fun refreshHeaderAndStats() {
        val on = NuHttpServerService.isRunning
        val port = ServerPrefs.getPort(this)
        val ip = NuHttpServerService.getLocalIpAddress()
        val proj = ServerPrefs.getActiveProject(this)

        val c = if (on) Neon.GREEN else Neon.RED
        statusLabel.text = if (on) "RUNNING" else "STOPPED"
        statusLabel.setTextColor(c)
        statusDot.background = Neon.oval(c)
        topStatusPill.background = Neon.chamferGhost(this, c, 9f, true, 24, 170, 60)
        if (on) startPulse() else stopPulse()

        tvHomeProject?.text = proj
        tvHomeUrl?.text = SpannableString("http://$ip:$port\ntap to copy").apply {
            val i = indexOf('\n') + 1
            setSpan(RelativeSizeSpan(0.82f), i, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(Neon.MUTED), i, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        btnMasterToggle?.let {
            it.text = if (on) "■  Stop Server" else "▶  Start All"
            styleKind(it, if (on) Kind.STOP else Kind.PRIMARY, 14)
        }

        tvSrvHttpBadge?.let { setStatusBadge(it, if (on) ":$port" else "OFF", if (on) Neon.GREEN else Neon.DIM) }
        tvSrvDbBadge?.let { setStatusBadge(it, "READY", Neon.GREEN) }
        tvSrvWsBadge?.let {
            setStatusBadge(it, if (on) "${WebSocketHub.clientCount()} conn" else "OFF", if (on) Neon.CYAN else Neon.DIM)
        }
    }

    private fun startPulse() {
        if (pulse?.isRunning == true) return
        pulse = ObjectAnimator.ofFloat(statusDot, "alpha", 1f, 0.2f).apply {
            duration = 900
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun stopPulse() {
        pulse?.cancel()
        pulse = null
        if (::statusDot.isInitialized) statusDot.alpha = 1f
    }

    // =========================================================================
    // UI HELPERS (neon theme)
    // =========================================================================
    private fun makePageColumn() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(20))
    }

    private fun makeCard(active: Boolean = false) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = Neon.card(this@MainActivity, active)
        setPadding(dp(19), dp(19), dp(19), dp(19))
        layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(14) }
    }

    private fun sectionTitle(title: String): TextView {
        val full = "// ${title.uppercase()}"
        return TextView(this).apply {
            text = SpannableString(full).apply {
                setSpan(ForegroundColorSpan(Neon.CYAN), 0, 2, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            textSize = 11f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
            setTextColor(Neon.MUTED)
            setPadding(0, 0, 0, dp(12))
        }
    }

    private fun styleKind(v: TextView, kind: Kind, radiusDp: Int) {
        val l = v.paddingLeft
        val t = v.paddingTop
        val r = v.paddingRight
        val b = v.paddingBottom
        val (bg, fg) = Neon.button(this, kind, radiusDp)
        v.background = bg
        v.setTextColor(fg)
        v.setPadding(l, t, r, b)
    }

    private fun makeButton(label: String, kind: Kind): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13.5f
        setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
        letterSpacing = 0.03f
        stateListAnimator = null
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(18), dp(12), dp(18), dp(12))
        styleKind(this, kind, 14)
    }

    private fun makeSmallBtn(label: String, kind: Kind, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 12f
        setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        styleKind(this, kind, 10)
        setOnClickListener { onClick() }
    }

    private fun makePillBtn(label: String, accent: Int, icon: Int, onClick: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Neon.ripple(
                this@MainActivity,
                Neon.chamferGhost(this@MainActivity, accent, 9f, false, 20, 150, 38),
                12, Neon.alpha(accent, 70), 9f
            )
            setPadding(dp(4), dp(12), dp(4), dp(12))
            layoutParams = lp(0, WRAP, 1f)
            addView(ImageView(this@MainActivity).apply {
                setImageDrawable(IconDrawable(this@MainActivity, icon, accent, 20))
                layoutParams = lp(dp(20), dp(20)).apply { rightMargin = dp(7) }
            })
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 13.5f
                setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
                setTextColor(accent)
            })
            setOnClickListener { onClick() }
        }

    private fun bigTitle(title: String): TextView = TextView(this).apply {
        text = SpannableString("///  $title").apply {
            setSpan(ForegroundColorSpan(Neon.CYAN), 0, 3, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        textSize = 19f
        setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
        setTextColor(Neon.TEXT)
        setPadding(0, 0, 0, dp(14))
    }

    private fun setStatusBadge(tv: TextView, label: String, color: Int) {
        tv.text = label
        tv.setTextColor(color)
        tv.background = null
        tv.setPadding(0, 0, 0, 0)
        tv.compoundDrawablePadding = dp(6)
        tv.setCompoundDrawablesWithIntrinsicBounds(DotDrawable(this, color), null, null, null)
    }

    private fun makeChip(label: String, color: Int): TextView = TextView(this).apply {
        text = label.uppercase()
        textSize = 9.5f
        setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.1f
        setTextColor(color)
        background = Neon.ghost(this@MainActivity, color, 20, 28, 110)
        setPadding(dp(9), dp(3), dp(9), dp(3))
        layoutParams = lp(WRAP, WRAP)
    }

    private fun setBadge(tv: TextView, label: String, color: Int) {
        tv.text = label
        tv.setTextColor(color)
        tv.background = Neon.ghost(this, color, 20, 24, 90)
        tv.setPadding(dp(9), dp(3), dp(9), dp(3))
    }

    private fun styleInput(et: EditText) {
        et.setTextColor(Neon.TEXT)
        et.setHintTextColor(Neon.DIM)
        et.typeface = Typeface.MONOSPACE
        et.textSize = 13.5f
        et.background = Neon.ghost(this, Neon.CYAN, 12, 10, 90)
        et.setPadding(dp(14), dp(11), dp(14), dp(11))
    }

    private fun frameworkColor(fw: String): Int {
        val s = fw.lowercase()
        return when {
            "wordpress" in s -> Neon.BLUE
            "nuphp" in s -> Neon.CYAN
            "laravel" in s -> Neon.RED
            "codeigniter" in s -> Neon.AMBER
            "native" in s -> Neon.VIOLET
            else -> Neon.MUTED
        }
    }

    private fun extColor(ext: String): Int = when (ext) {
        "php" -> Neon.VIOLET
        "js", "mjs", "ts" -> Neon.AMBER
        "json" -> Neon.GREEN
        "html", "htm" -> Neon.RED
        "css", "scss" -> Neon.BLUE
        "env", "ini", "yml", "yaml" -> Neon.AMBER
        else -> Neon.MUTED
    }

    private fun makeServiceRow(name: String, sub: String, actionLabel: String, iconType: Int, iconColor: Int, onAction: () -> Unit): Pair<LinearLayout, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ChamferDrawable(
                this@MainActivity, 12f, false, Neon.alpha(Neon.BLUE, 110), Neon.alpha(Neon.VIOLET, 50),
                Neon.alpha(Neon.SURFACE_DEEP, 245)
            )
            setPadding(dp(14), dp(12), dp(13), dp(12))
            layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(10) }
        }
        row.addView(ImageView(this).apply {
            setImageDrawable(IconDrawable(this@MainActivity, iconType, iconColor, 24))
            background = Neon.chamferGhost(this@MainActivity, iconColor, 8f, false, 22, 120, 0)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = lp(dp(46), dp(46)).apply { rightMargin = dp(14) }
        })
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = lp(0, WRAP, 1f)
        }
        left.addView(TextView(this).apply {
            text = name
            textSize = 13.5f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            setTextColor(Neon.TEXT)
        })
        left.addView(TextView(this).apply {
            text = sub
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Neon.MUTED)
        })
        row.addView(left)

        val badge = TextView(this).apply {
            textSize = 13f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            layoutParams = lp(WRAP, WRAP).apply { rightMargin = dp(12) }
        }
        setStatusBadge(badge, "OFF", Neon.DIM)
        row.addView(badge)
        row.addView(makeSmallBtn(actionLabel, Kind.SECONDARY, onAction))
        return row to badge
    }

    private fun makeToggleRow(title: String, sub: String, onChange: (Boolean) -> Unit): Pair<LinearLayout, NeonToggle> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Neon.panel(this@MainActivity, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(8) }
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = lp(0, WRAP, 1f).apply { rightMargin = dp(12) }
        }
        left.addView(TextView(this).apply {
            text = title
            textSize = 13.5f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            setTextColor(Neon.TEXT)
        })
        left.addView(TextView(this).apply {
            text = sub
            textSize = 11f
            setTextColor(Neon.MUTED)
        })
        row.addView(left)
        val toggle = NeonToggle(this).apply { this.onChange = onChange }
        row.addView(toggle)
        return row to toggle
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

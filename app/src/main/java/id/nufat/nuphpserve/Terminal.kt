package id.nufat.nuphpserve

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/** Satu sesi terminal yang bertahan selama proses app hidup (tidak hilang saat pindah tab / rotasi). */
object TerminalHub {
    private var session: TerminalSession? = null

    fun get(context: Context): TerminalSession =
        session ?: TerminalSession(context.applicationContext).also { session = it }

    fun detach() {
        session?.onChange = null
        session?.onState = null
    }
}

/**
 * Logika terminal: perintah bawaan (cd, ls, cat, ...) yang dikunci di dalam folder project,
 * plus menjalankan `php`, `nu`, `artisan`, `spark`, `composer.phar` dengan output streaming
 * (warna ANSI didukung) dan stdin interaktif. Ctrl+C mematikan proses.
 */
class TerminalSession(private val ctx: Context) {

    private val ui = Handler(Looper.getMainLooper())
    val out = SpannableStringBuilder()
    val history = ArrayList<String>()
    private var histIdx = 0
    private var draft = ""
    private var slug = ""
    private var cwd: File? = null

    @Volatile private var proc: Process? = null
    @Volatile private var busy = false

    private var carry = ""
    private var curFg = 0
    private var curBold = false

    var onChange: (() -> Unit)? = null
    var onState: (() -> Unit)? = null

    val isRunning: Boolean get() = busy

    companion object {
        private val ESC_SEQ = Regex("\u001B\\[([0-9;?]*)([A-Za-z])")
        private val ESC_TAIL = Regex("\u001B(\\[[0-9;?]*)?\\z")
        private const val MAX_CHARS = 60000
        private const val KEEP_CHARS = 45000
        private val PALETTE = intArrayOf(
            Color.parseColor("#6B7A99"), Color.parseColor("#FF5370"), Color.parseColor("#34F599"),
            Color.parseColor("#FBBF24"), Color.parseColor("#5AB0FF"), Color.parseColor("#D946EF"),
            Color.parseColor("#00F0FF"), Color.parseColor("#E6EDFF"),
            Color.parseColor("#8A9BBE"), Color.parseColor("#FF7A90"), Color.parseColor("#6BFFB8"),
            Color.parseColor("#FFD66B"), Color.parseColor("#8CC8FF"), Color.parseColor("#E88BFA"),
            Color.parseColor("#6BF7FF"), Color.parseColor("#FFFFFF")
        )
        val COMMANDS = listOf(
            "help", "clear", "pwd", "cd", "ls", "ll", "cat", "mkdir", "touch", "rm", "echo",
            "history", "php", "nu", "artisan", "spark", "composer", "version"
        )
    }

    init {
        feed("\u001B[1;36mNuPHP Serve Terminal\u001B[0m  \u00B7  ketik \u001B[33mhelp\u001B[0m untuk daftar perintah\n")
        Thread {
            val v = PhpRuntime.getVersion(ctx)
            ui.post { feed(v + " (CLI)\n\n") }
        }.start()
    }

    // ------------------------------------------------------------------ output

    /** Harus dipanggil dari main thread. */
    fun feed(raw: String) {
        var text = carry + raw
        carry = ""
        val tail = ESC_TAIL.find(text)
        if (tail != null) {
            carry = tail.value
            text = text.substring(0, tail.range.first)
        }
        var last = 0
        for (m in ESC_SEQ.findAll(text)) {
            if (m.range.first > last) emit(text.substring(last, m.range.first))
            if (m.groupValues[2] == "m") applySgr(m.groupValues[1])
            last = m.range.last + 1
        }
        if (last < text.length) emit(text.substring(last))
        trimOut()
        onChange?.invoke()
    }

    private fun applySgr(p: String) {
        val codes = if (p.isEmpty()) listOf(0) else p.split(';').map { it.toIntOrNull() ?: 0 }
        for (c in codes) {
            if (c == 38 || c == 48) break
            when (c) {
                0 -> { curFg = 0; curBold = false }
                1 -> curBold = true
                22 -> curBold = false
                39 -> curFg = 0
                in 30..37 -> curFg = PALETTE[c - 30]
                in 90..97 -> curFg = PALETTE[c - 90 + 8]
            }
        }
    }

    private fun emit(s0: String) {
        val s = s0.replace("\u001B", "").replace("\r\n", "\n")
        val sb = StringBuilder()
        for (ch in s) {
            if (ch == '\r') {
                appendStyled(sb.toString())
                sb.setLength(0)
                val i = out.lastIndexOf('\n')
                if (i + 1 < out.length) out.delete(i + 1, out.length)
            } else {
                sb.append(ch)
            }
        }
        appendStyled(sb.toString())
    }

    private fun appendStyled(t: String) {
        if (t.isEmpty()) return
        val start = out.length
        out.append(t)
        val end = out.length
        if (curFg != 0) out.setSpan(ForegroundColorSpan(curFg), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (curBold) out.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun trimOut() {
        if (out.length > MAX_CHARS) {
            var cut = out.length - KEEP_CHARS
            val nl = out.indexOf("\n", cut)
            if (nl >= 0) cut = nl + 1
            out.delete(0, cut)
        }
    }

    private fun say(s: String) { feed(s + "\n") }
    private fun warn(s: String) { feed("\u001B[31m" + s + "\u001B[0m\n") }
    private fun note(s: String) { feed("\u001B[90m" + s + "\u001B[0m\n") }

    fun clearScreen() {
        out.clear()
        out.clearSpans()
        carry = ""
        curFg = 0
        curBold = false
        onChange?.invoke()
    }

    // ------------------------------------------------------------------ project / path

    private fun root(): File {
        val d = ProjectManager.getActiveProjectDir(ctx)
        return try { d.canonicalFile } catch (e: Throwable) { d }
    }

    private fun cwdDir(): File {
        val s = ServerPrefs.getActiveProject(ctx)
        val first = cwd == null
        if (first || s != slug) {
            slug = s
            cwd = root()
            if (!first) note("[project aktif berubah ke '" + s + "'; folder kerja kembali ke root project]")
        }
        return cwd ?: root()
    }

    fun prompt(): String {
        val dir = cwdDir()
        val rel = dir.path.removePrefix(root().path).trimStart('/')
        return if (rel.isEmpty()) slug + " \$" else slug + "/" + rel + " \$"
    }

    /** Semua path dikunci di dalam folder project aktif ("/" dan "~" = root project). */
    private fun resolve(p: String): File? {
        val r = root()
        val base = when {
            p == "~" || p.isEmpty() -> r
            p.startsWith("~/") -> File(r, p.substring(2))
            p.startsWith("/") -> File(r, p.substring(1))
            else -> File(cwdDir(), p)
        }
        val f = try { base.canonicalFile } catch (e: Throwable) { return null }
        return if (f == r || f.path.startsWith(r.path + File.separator)) f else null
    }

    // ------------------------------------------------------------------ input

    fun submit(line: String) {
        if (busy) {
            val p = proc
            feed(line + "\n")
            if (p != null) {
                Thread {
                    try {
                        p.outputStream.write((line + "\n").toByteArray())
                        p.outputStream.flush()
                    } catch (e: Throwable) {
                        // proses sudah selesai
                    }
                }.start()
            }
            return
        }
        val l = line.trim()
        feed("\u001B[32m" + prompt() + "\u001B[0m " + line + "\n")
        if (l.isEmpty()) return
        if (history.isEmpty() || history[history.size - 1] != l) history.add(l)
        histIdx = history.size
        execute(l)
    }

    fun interrupt() {
        val p = proc
        if (!busy || p == null) return
        feed("^C\n")
        p.destroy()
        Thread {
            try {
                if (!p.waitFor(1500, TimeUnit.MILLISECONDS)) p.destroyForcibly()
            } catch (e: Throwable) {
                // abaikan
            }
        }.start()
    }

    fun histPrev(cur: String): String? {
        if (history.isEmpty()) return null
        if (histIdx >= history.size) draft = cur
        if (histIdx > 0) histIdx--
        return history[histIdx]
    }

    fun histNext(): String? {
        if (histIdx >= history.size) return null
        histIdx++
        return if (histIdx >= history.size) draft else history[histIdx]
    }

    /** Tab-completion: nama perintah (kata pertama) atau nama file/folder. Mengembalikan baris baru. */
    fun tabComplete(line: String): String {
        val idx = line.lastIndexOf(' ')
        val head = line.substring(0, idx + 1)
        val word = line.substring(idx + 1)
        val cands: List<String>
        if (idx < 0) {
            cands = COMMANDS.filter { it.startsWith(word) }
        } else {
            val slash = word.lastIndexOf('/')
            val dirPart = if (slash >= 0) word.substring(0, slash + 1) else ""
            val namePart = word.substring(slash + 1)
            val dir = resolve(if (dirPart.isEmpty()) "." else dirPart)
            if (dir == null || !dir.isDirectory) return line
            val files = dir.listFiles() ?: return line
            cands = files
                .filter { it.name.startsWith(namePart) && (namePart.startsWith(".") || !it.name.startsWith(".")) }
                .sortedBy { it.name.lowercase() }
                .map { dirPart + it.name + (if (it.isDirectory) "/" else "") }
        }
        if (cands.isEmpty()) return line
        if (cands.size == 1) {
            val c = cands[0]
            return head + c + (if (c.endsWith("/")) "" else " ")
        }
        var cp = cands[0]
        for (c in cands) {
            var n = 0
            while (n < cp.length && n < c.length && cp[n] == c[n]) n++
            cp = cp.substring(0, n)
        }
        if (cp.length > word.length) return head + cp
        feed("\u001B[32m" + prompt() + "\u001B[0m " + line + "\n" + cands.joinToString("  ") + "\n")
        return line
    }

    private fun tokenize(s: String): List<String> {
        val res = ArrayList<String>()
        val sb = StringBuilder()
        var q: Char? = null
        var has = false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (q != null) {
                if (c == q) {
                    q = null
                } else if (c == '\\' && q == '"' && i + 1 < s.length && (s[i + 1] == '"' || s[i + 1] == '\\')) {
                    sb.append(s[i + 1])
                    i++
                } else {
                    sb.append(c)
                }
            } else if (c == '"' || c == '\'') {
                q = c
                has = true
            } else if (c.isWhitespace()) {
                if (has || sb.isNotEmpty()) {
                    res.add(sb.toString())
                    sb.setLength(0)
                    has = false
                }
            } else {
                sb.append(c)
            }
            i++
        }
        if (has || sb.isNotEmpty()) res.add(sb.toString())
        return res
    }

    // ------------------------------------------------------------------ perintah

    private fun execute(line: String) {
        cwdDir()
        val t = tokenize(line)
        if (t.isEmpty()) return
        val args = t.drop(1)
        when (t[0]) {
            "help", "?" -> help()
            "clear", "cls" -> clearScreen()
            "pwd" -> say("/" + cwdDir().path.removePrefix(root().path).trimStart('/'))
            "cd" -> cmdCd(args)
            "ls", "dir" -> cmdLs(args)
            "ll" -> cmdLs(listOf("-l") + args)
            "cat" -> cmdCat(args)
            "mkdir" -> cmdMkdir(args)
            "touch" -> cmdTouch(args)
            "rm" -> cmdRm(args)
            "echo" -> say(args.joinToString(" "))
            "history" -> history.forEachIndexed { i, h -> say(String.format("%4d  %s", i + 1, h)) }
            "php" -> runPhp(args, cwdDir())
            "version" -> runPhp(listOf("-v"), cwdDir())
            "nu", "artisan", "spark" -> {
                val d = cwdDir()
                val dir = if (File(d, t[0]).isFile) d else root()
                if (!File(dir, t[0]).isFile) {
                    warn(t[0] + ": file tidak ditemukan di project ini")
                } else {
                    runPhp(listOf(t[0]) + args, dir)
                }
            }
            "composer" -> {
                val d = cwdDir()
                val phar = listOf(File(d, "composer.phar"), File(root(), "composer.phar")).firstOrNull { it.isFile }
                if (phar == null) {
                    warn("composer.phar tidak ada di project.")
                    note("Unduh: php -r \"copy('https://getcomposer.org/installer','composer-setup.php');\" lalu: php composer-setup.php")
                } else {
                    runPhp(listOf(phar.absolutePath) + args, d)
                }
            }
            "exit", "logout" -> note("Terminal ini tetap aktif; pindah tab untuk keluar.")
            else -> warn(t[0] + ": perintah tidak dikenal. Ketik 'help'.")
        }
    }

    private fun help() {
        say("\u001B[1;36mPerintah bawaan\u001B[0m (dikunci di folder project)")
        say("  ls [-la] [path]   cd [path]   pwd   cat <file>")
        say("  mkdir <dir>   touch <file>   rm [-r] <path>   echo <teks>")
        say("  clear   history   help")
        say("\u001B[1;36mPHP\u001B[0m")
        say("  php <args>        contoh: php -v | php -r \"echo 1+1;\"")
        say("  nu <cmd>          = php nu <cmd>      (NuPHP)")
        say("  artisan <cmd>     = php artisan <cmd> (Laravel)")
        say("  spark <cmd>       = php spark <cmd>   (CodeIgniter 4)")
        say("  composer <cmd>    jika composer.phar ada di project")
        say("\u001B[1;36mTombol\u001B[0m")
        say("  Tab = lengkapi, \u2191\u2193 = riwayat, ^C = hentikan proses")
        say("  Saat proses berjalan, teks yang diketik dikirim ke stdin proses.")
        say("  Tambahkan --ansi untuk warna di artisan/spark.")
    }

    private fun cmdCd(a: List<String>) {
        val target = resolve(if (a.isEmpty()) "~" else a[0])
        if (target == null) {
            warn("cd: di luar folder project (sandbox)")
        } else if (!target.isDirectory) {
            warn("cd: bukan folder: " + (if (a.isEmpty()) "" else a[0]))
        } else {
            cwd = target
        }
    }

    private fun human(n: Long): String = when {
        n < 1024L -> n.toString() + " B"
        n < 1048576L -> String.format("%.1f KB", n / 1024.0)
        else -> String.format("%.1f MB", n / 1048576.0)
    }

    private fun cmdLs(args: List<String>) {
        var long = false
        var all = false
        val paths = ArrayList<String>()
        for (a in args) {
            if (a.startsWith("-") && a.length > 1) {
                if (a.contains('l')) long = true
                if (a.contains('a')) all = true
            } else {
                paths.add(a)
            }
        }
        val label = if (paths.isEmpty()) "." else paths[0]
        val target = resolve(label)
        if (target == null) { warn("ls: di luar folder project"); return }
        if (!target.exists()) { warn("ls: tidak ada: " + label); return }
        if (target.isFile) { say(target.name); return }
        val items = (target.listFiles() ?: emptyArray<File>())
            .filter { all || !it.name.startsWith(".") }
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
        if (items.isEmpty()) return
        fun colored(f: File): String =
            if (f.isDirectory) "\u001B[1;36m" + f.name + "/\u001B[0m" else f.name
        if (long) {
            for (f in items) {
                val size = if (f.isDirectory) "-" else human(f.length())
                say(String.format("%s %9s  %s", if (f.isDirectory) "d" else "-", size, colored(f)))
            }
        } else {
            say(items.joinToString("  ") { colored(it) })
        }
    }

    private fun cmdCat(a: List<String>) {
        if (a.isEmpty()) { warn("cat: butuh nama file"); return }
        for (n in a) {
            val f = resolve(n)
            if (f == null) { warn("cat: " + n + ": di luar folder project"); continue }
            if (!f.isFile) { warn("cat: " + n + ": bukan file / tidak ada"); continue }
            if (f.length() > 512L * 1024L) { warn("cat: " + n + ": terlalu besar (>512 KB)"); continue }
            val txt = try { f.readText() } catch (e: Throwable) { null }
            if (txt == null) warn("cat: " + n + ": gagal dibaca") else say(txt.trimEnd('\n'))
        }
    }

    private fun cmdMkdir(a: List<String>) {
        if (a.isEmpty()) { warn("mkdir: butuh nama folder"); return }
        for (n in a) {
            if (n.startsWith("-")) continue
            val f = resolve(n)
            if (f == null) warn("mkdir: " + n + ": di luar folder project")
            else if (f.exists()) warn("mkdir: " + n + ": sudah ada")
            else if (!f.mkdirs()) warn("mkdir: " + n + ": gagal")
        }
    }

    private fun cmdTouch(a: List<String>) {
        if (a.isEmpty()) { warn("touch: butuh nama file"); return }
        for (n in a) {
            val f = resolve(n)
            if (f == null) { warn("touch: " + n + ": di luar folder project"); continue }
            try {
                if (f.exists()) f.setLastModified(System.currentTimeMillis())
                else { f.parentFile?.mkdirs(); f.createNewFile() }
            } catch (e: Throwable) {
                warn("touch: " + n + ": " + e.message)
            }
        }
    }

    private fun cmdRm(args: List<String>) {
        var recursive = false
        val paths = ArrayList<String>()
        for (a in args) {
            if (a.startsWith("-") && a.length > 1) {
                if (a.contains('r') || a.contains('R')) recursive = true
            } else {
                paths.add(a)
            }
        }
        if (paths.isEmpty()) { warn("rm: butuh path"); return }
        for (n in paths) {
            val f = resolve(n)
            if (f == null) { warn("rm: " + n + ": di luar folder project"); continue }
            if (f == root()) { warn("rm: root project tidak boleh dihapus"); continue }
            if (!f.exists()) { warn("rm: " + n + ": tidak ada"); continue }
            if (f.isDirectory && !recursive) { warn("rm: " + n + ": folder, pakai -r"); continue }
            if (!f.deleteRecursively()) warn("rm: " + n + ": gagal dihapus")
        }
    }

    private fun runPhp(args: List<String>, dir: File) {
        if (busy) { warn("Masih ada proses berjalan. Tekan ^C untuk menghentikan."); return }
        val bin = PhpRuntime.getPhpBinary(ctx)
        if (!bin.exists()) { warn("libphp.so tidak ditemukan."); return }
        if (!dir.isDirectory) { warn("Folder kerja tidak ada: " + dir.path); return }
        val tmp = File(ctx.cacheDir, "php_tmp")
        if (!tmp.exists()) tmp.mkdirs()
        val cmd = ArrayList<String>()
        cmd.add(bin.absolutePath)
        cmd.addAll(listOf("-d", "sys_temp_dir=" + tmp.absolutePath, "-d", "date.timezone=Asia/Jakarta", "-d", "memory_limit=512M"))
        cmd.addAll(if (args.isEmpty()) listOf("-v") else args)
        val pb = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true)
        pb.environment()["TMPDIR"] = tmp.absolutePath
        busy = true
        onState?.invoke()
        Thread {
            try {
                val p = pb.start()
                proc = p
                val reader = InputStreamReader(p.inputStream, Charsets.UTF_8)
                val buf = CharArray(2048)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    val chunk = String(buf, 0, n)
                    ui.post { feed(chunk) }
                }
                val code = p.waitFor()
                ui.post {
                    if (code != 0) note("[exit " + code + "]")
                    proc = null
                    busy = false
                    onState?.invoke()
                }
            } catch (e: Throwable) {
                ui.post {
                    warn("Error: " + e.message)
                    proc = null
                    busy = false
                    onState?.invoke()
                }
            }
        }.start()
    }
}

/** Halaman terminal layar penuh (tab "CLI"). */
object TerminalPage {
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun build(ctx: Context, s: TerminalSession): View {
        fun px(v: Int): Int = ctx.px(v)
        val bgCol = Color.parseColor("#02050C")
        val barCol = Color.parseColor("#07101F")
        val mono = Typeface.MONOSPACE

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgCol)
            layoutParams = FrameLayout.LayoutParams(MATCH, MATCH)
        }

        // ---- header tipis
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(barCol)
            setPadding(px(12), px(7), px(12), px(7))
        }
        val title = TextView(ctx).apply {
            text = "TERMINAL"
            textSize = 11f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Neon.CYAN)
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        val state = TextView(ctx).apply {
            textSize = 11f
            typeface = mono
        }
        header.addView(title)
        header.addView(state)
        root.addView(header)
        root.addView(View(ctx).apply {
            setBackgroundColor(Neon.alpha(Neon.CYAN, 70))
            layoutParams = LinearLayout.LayoutParams(MATCH, px(1))
        })

        // ---- layar output
        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
        }
        val tv = TextView(ctx).apply {
            typeface = mono
            textSize = 12.5f
            setTextColor(Color.parseColor("#D5E4F0"))
            setPadding(px(10), px(8), px(10), px(8))
            setTextIsSelectable(true)
            layoutParams = ViewGroup.LayoutParams(MATCH, WRAP)
        }
        scroll.addView(tv)
        root.addView(scroll)

        // ---- baris tombol cepat
        val keysScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(barCol)
        }
        val keys = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(4), px(2), px(4), px(2))
        }
        keysScroll.addView(keys)
        root.addView(keysScroll)

        // ---- baris input
        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#050B18"))
            setPadding(px(10), px(2), px(6), px(2))
        }
        val prompt = TextView(ctx).apply {
            typeface = mono
            textSize = 12.5f
            setTextColor(Neon.GREEN)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.START
            maxWidth = px(150)
        }
        val et = EditText(ctx).apply {
            background = null
            typeface = mono
            textSize = 13f
            setTextColor(Color.WHITE)
            setHintTextColor(Neon.DIM)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(px(8), px(11), px(8), px(11))
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        inputRow.addView(prompt)
        inputRow.addView(et)

        fun keyBtn(label: String, accent: Int, onClick: () -> Unit): TextView = TextView(ctx).apply {
            text = label
            textSize = 12.5f
            typeface = mono
            setTextColor(accent)
            gravity = Gravity.CENTER
            setPadding(px(11), px(7), px(11), px(7))
            background = Neon.ghost(ctx, accent, 8, 28, 120)
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply {
                setMargins(px(3), px(4), px(3), px(4))
            }
            setOnClickListener { onClick() }
        }

        var stick = true

        fun updateState() {
            val run = s.isRunning
            state.text = if (run) "\u25CF running" else "\u25CF idle"
            state.setTextColor(if (run) Neon.AMBER else Neon.GREEN)
            prompt.text = if (run) "\u203A" else s.prompt()
            et.hint = if (run) "kirim ke stdin proses..." else "ketik perintah..."
        }

        fun setLine(t: String) {
            et.setText(t)
            et.setSelection(t.length)
        }

        fun doSubmit() {
            val line = et.text.toString()
            et.setText("")
            stick = true
            s.submit(line)
            updateState()
        }

        fun insert(t: String) {
            val st = if (et.selectionStart < 0) et.text.length else et.selectionStart
            et.text.insert(st, t)
        }

        fun histUp() { val r = s.histPrev(et.text.toString()); if (r != null) setLine(r) }
        fun histDown() { val r = s.histNext(); if (r != null) setLine(r) }
        fun doTab() { setLine(s.tabComplete(et.text.toString())) }

        keys.addView(keyBtn("Tab", Neon.CYAN) { doTab() })
        keys.addView(keyBtn("\u2191", Neon.CYAN) { histUp() })
        keys.addView(keyBtn("\u2193", Neon.CYAN) { histDown() })
        keys.addView(keyBtn("^C", Neon.RED) { s.interrupt() })
        keys.addView(keyBtn("clear", Neon.AMBER) { s.clearScreen() })
        keys.addView(keyBtn("php ", Neon.GREEN) { insert("php ") })
        keys.addView(keyBtn("nu ", Neon.GREEN) { insert("nu ") })
        keys.addView(keyBtn("artisan ", Neon.GREEN) { insert("artisan ") })
        keys.addView(keyBtn("spark ", Neon.GREEN) { insert("spark ") })
        keys.addView(keyBtn("/", Neon.VIOLET) { insert("/") })
        keys.addView(keyBtn("-", Neon.VIOLET) { insert("-") })
        keys.addView(keyBtn(".", Neon.VIOLET) { insert(".") })
        keys.addView(keyBtn("\"", Neon.VIOLET) { insert("\"") })
        keys.addView(keyBtn("Salin", Neon.BLUE) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("terminal", s.out.toString()))
            Toast.makeText(ctx, "Output disalin", Toast.LENGTH_SHORT).show()
        })

        inputRow.addView(keyBtn("\u23CE", Neon.CYAN) { doSubmit() })
        root.addView(inputRow)

        et.setOnEditorActionListener { _, actionId, ev ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN)
            ) {
                doSubmit()
                true
            } else {
                false
            }
        }
        et.setOnKeyListener { _, keyCode, ev ->
            if (ev.action != KeyEvent.ACTION_DOWN) {
                false
            } else {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> { histUp(); true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { histDown(); true }
                    KeyEvent.KEYCODE_TAB -> { doTab(); true }
                    else -> false
                }
            }
        }

        // ---- auto-scroll ke bawah (kecuali user sedang menggulir ke atas)
        scroll.setOnScrollChangeListener { v, _, y, _, _ ->
            stick = y + v.height >= tv.height - px(48)
        }
        tv.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (stick && (bottom - top) != (oldBottom - oldTop)) scroll.scrollTo(0, bottom)
        }
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (stick) scroll.post { scroll.scrollTo(0, tv.height) }
        }

        // ---- sinkron dengan sesi (di-throttle agar hemat)
        var pending = false
        val refresh = Runnable {
            pending = false
            tv.text = s.out
        }
        s.onChange = {
            if (!pending) {
                pending = true
                tv.postDelayed(refresh, 50)
            }
        }
        s.onState = { updateState() }
        tv.text = s.out
        updateState()
        return root
    }
}

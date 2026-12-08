package id.nufat.nuphpserve

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer

class EditorActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var root: File

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = ProjectManager.getActiveProjectDir(this).canonicalFile
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webChromeClient = WebChromeClient()
        // Hanya halaman editor bawaan yang boleh dimuat (bridge punya akses file)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
        web.addJavascriptInterface(Bridge(), "Android")
        val frame = FrameLayout(this)
        frame.setBackgroundColor(Color.parseColor("#0B1120"))
        frame.addView(web)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(frame)
        web.loadUrl("file:///android_asset/editor/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("hasDirty()") { dirty ->
                    if (dirty != "true") finish()
                    else AlertDialog.Builder(this@EditorActivity)
                        .setMessage("Ada perubahan belum disimpan. Keluar?")
                        .setPositiveButton("Keluar") { _, _ -> finish() }
                        .setNegativeButton("Batal", null)
                        .show()
                }
            }
        })
    }

    private fun resolve(rel: String): File {
        val f = File(root, rel).canonicalFile
        require(f == root || f.path.startsWith(root.path + File.separator)) { "Di luar folder project" }
        return f
    }

    private fun attempt(block: () -> Unit): String =
        try { block(); "" } catch (t: Throwable) { t.message ?: "Gagal" }

    inner class Bridge {
        @JavascriptInterface fun home() {
            runOnUiThread { finish() }
        }

        @JavascriptInterface fun project(): String = root.name

        @JavascriptInterface fun serverOn(): Boolean = NuHttpServerService.isRunning

        @JavascriptInterface fun initial(): String = intent.getStringExtra("open") ?: ""

        @JavascriptInterface fun list(rel: String): String {
            val arr = JSONArray()
            try {
                resolve(rel).listFiles()
                    ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                    ?.forEach { arr.put(JSONObject().put("name", it.name).put("dir", it.isDirectory)) }
            } catch (_: Throwable) {}
            return arr.toString()
        }

        @JavascriptInterface fun read(rel: String): String = try {
            val f = resolve(rel)
            require(f.length() <= 1_000_000) { "File lebih dari 1 MB" }
            val bytes = f.readBytes()
            require(!bytes.contains(0.toByte())) { "File biner tidak bisa diedit" }
            // decode ketat: file non-UTF-8 ditolak agar tidak rusak saat disimpan
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            JSONObject().put("text", text).toString()
        } catch (t: Throwable) {
            JSONObject().put("error", t.message ?: "File bukan UTF-8").toString()
        }

        @JavascriptInterface fun write(rel: String, text: String) = attempt {
            resolve(rel).writeText(text)
            WebSocketHub.notifyReload()
        }

        @JavascriptInterface fun create(rel: String) = attempt {
            val f = resolve(rel)
            if (rel.endsWith("/")) require(f.mkdirs()) { "Folder sudah ada / gagal" }
            else {
                f.parentFile?.mkdirs()
                require(f.createNewFile()) { "File sudah ada" }
            }
        }

        @JavascriptInterface fun remove(rel: String) = attempt {
            val f = resolve(rel)
            require(f != root && f.deleteRecursively()) { "Gagal menghapus" }
        }

        @JavascriptInterface fun rename(from: String, to: String) = attempt {
            val src = resolve(from)
            val dst = resolve(to)
            require(src != root && !dst.exists()) { "Tujuan sudah ada" }
            dst.parentFile?.mkdirs()
            require(src.renameTo(dst)) { "Gagal rename" }
        }

        @JavascriptInterface fun search(query: String) {
            Thread {
                val hits = JSONArray()
                try {
                    val skip = setOf("vendor", "node_modules", ".git")
                    for (f in root.walkTopDown().onEnter { it.name !in skip }) {
                        if (hits.length() >= 200) break
                        if (!f.isFile || f.length() > 512_000 || !f.canonicalPath.startsWith(root.path + File.separator)) continue
                        val text = f.readText()
                        if (text.contains('\u0000')) continue
                        for ((i, line) in text.lineSequence().withIndex()) {
                            if (hits.length() >= 200) break
                            if (line.contains(query, ignoreCase = true)) hits.put(
                                JSONObject().put("path", f.relativeTo(root).path).put("line", i + 1).put("text", line.trim().take(120))
                            )
                        }
                    }
                } catch (t: Throwable) {
                    ServerLog.add("Cari gagal: ${t.message}")
                }
                js("onSearch($hits)")
            }.start()
        }

        @JavascriptInterface fun cli(command: String) {
            Thread {
                val out = try {
                    PhpRuntime.runCli(this@EditorActivity, root, command.trim().removePrefix("php "))
                } catch (t: Throwable) {
                    "Error: ${t.message}"
                }
                js("onCli(${JSONObject.quote(out)})")
            }.start()
        }

        @JavascriptInterface fun preview() {
            runOnUiThread {
                if (!NuHttpServerService.isRunning) {
                    Toast.makeText(this@EditorActivity, "Nyalakan server di panel utama", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                try {
                    val url = "http://127.0.0.1:${ServerPrefs.getPort(this@EditorActivity)}/"
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (t: Throwable) {
                    Toast.makeText(this@EditorActivity, "Error: ${t.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun js(code: String) = runOnUiThread { web.evaluateJavascript(code, null) }
}

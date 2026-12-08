package id.nufat.nuphpserve

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class NuHttpServerService : Service() {

    private data class HttpResponse(
        val status: String,
        val contentType: String,
        val body: ByteArray,
        val extraHeaders: List<Pair<String, String>> = emptyList()
    )

    companion object {
        private const val CHANNEL_ID = "nuphp_serve_channel"
        private const val NOTIF_ID = 8081
        const val ACTION_STOP = "id.nufat.nuphpserve.ACTION_STOP"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var currentPort: Int = 8080
            private set

        @Volatile
        var totalRequests: Long = 0L
            private set

        fun start(context: Context) {
            val intent = Intent(context, NuHttpServerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NuHttpServerService::class.java))
        }

        fun getLocalIpAddress(): String {
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback) continue
                    for (addr in intf.inetAddresses) {
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            return addr.hostAddress ?: continue
                        }
                    }
                }
            } catch (_: Throwable) {}
            return "127.0.0.1"
        }
    }

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val pool: ExecutorService = Executors.newCachedThreadPool()
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        currentPort = ServerPrefs.getPort(this)
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        ProjectManager.ensureDefaultProject(this)
        syncLocks()
        if (!isRunning) {
            startHttpServer(currentPort)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        WebSocketHub.closeAll()
        releaseLocks()
        try { serverSocket?.close() } catch (_: Throwable) {}
        acceptThread?.interrupt()
        pool.shutdownNow()
        ServerLog.add("NuPHP Serve berhenti.")
        super.onDestroy()
    }

    private fun syncLocks() {
        if (!ServerPrefs.isWakeLockEnabled(this)) {
            releaseLocks()
            return
        }
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NuPHPServe::WakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) wakeLock?.acquire()
        } catch (_: Throwable) {}
        try {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "NuPHPServe::WifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) wifiLock?.acquire()
        } catch (_: Throwable) {}
    }

    private fun releaseLocks() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Throwable) {}
        try { if (wifiLock?.isHeld == true) wifiLock?.release() } catch (_: Throwable) {}
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "NuPHP Serve", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, NuHttpServerService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE
        )
        val proj = ServerPrefs.getActiveProject(this)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("NuPHP Serve Aktif ($proj)")
            .setContentText("http://${getLocalIpAddress()}:$currentPort • PHP 8.3 + SQLite + WS")
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
            .build()
    }

    private fun startHttpServer(port: Int) {
        isRunning = true
        acceptThread = Thread {
            try {
                val ss = ServerSocket(port)
                serverSocket = ss
                ServerLog.add("Server aktif di http://${getLocalIpAddress()}:$port (project=${ServerPrefs.getActiveProject(this)})")
                while (isRunning && !ss.isClosed) {
                    val client = ss.accept()
                    pool.execute { handleClient(client) }
                }
            } catch (t: Throwable) {
                if (isRunning) ServerLog.add("Server error: ${t.message}")
            } finally {
                isRunning = false
            }
        }.apply { start() }
    }

    private fun readHttpLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        var b = input.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            b = input.read()
        }
        return buf.toString("UTF-8")
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 20000
            val input = BufferedInputStream(s.getInputStream())
            val requestLine = readHttpLine(input) ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0)?.uppercase() ?: "GET"
            val rawTarget = parts.getOrNull(1) ?: "/"
            val path = rawTarget.substringBefore("?")
            val query = if (rawTarget.contains("?")) rawTarget.substringAfter("?") else ""

            var contentLength = 0
            var reqContentType = "application/x-www-form-urlencoded"
            var hostHeader = "127.0.0.1:$currentPort"
            var cookieHeader = ""
            var userAgent = "NuPHPServe/1.0"
            var upgradeHeader = ""
            var wsKeyHeader = ""
            var originHeader = ""
            val allHeaders = LinkedHashMap<String, String>()

            while (true) {
                val line = readHttpLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val k = line.substring(0, colon).trim().lowercase()
                    val v = line.substring(colon + 1).trim()
                    allHeaders[k] = if (allHeaders.containsKey(k)) allHeaders[k] + ", " + v else v
                    when (k) {
                        "content-length" -> contentLength = v.toIntOrNull() ?: 0
                        "content-type" -> reqContentType = v
                        "host" -> hostHeader = v
                        "origin" -> originHeader = v
                        "cookie" -> cookieHeader = v
                        "user-agent" -> userAgent = v
                        "upgrade" -> upgradeHeader = v.lowercase()
                        "sec-websocket-key" -> wsKeyHeader = v
                    }
                }
            }

            // Native RFC 6455 WebSocket Upgrade
            if (upgradeHeader == "websocket" && wsKeyHeader.isNotEmpty() && (path == "/ws" || path.startsWith("/ws/"))) {
                WebSocketHub.handleUpgrade(s, input, path, wsKeyHeader)
                return
            }

            val bodyBytes = if (contentLength > 0 && contentLength <= 64 * 1024 * 1024) {
                val out = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(out, readTotal, contentLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                if (readTotal == contentLength) out else out.copyOf(readTotal)
            } else {
                ByteArray(0)
            }

            totalRequests++
            val remoteAddr = s.inetAddress?.hostAddress ?: "127.0.0.1"
            // Panel admin & API bawaan: hanya dari HP ini, same-origin
            val isAdmin = path.startsWith("/_api/") || path.startsWith("/_admin/")
            val hostName = hostHeader.substringBeforeLast(':').lowercase()
            val adminAllowed = s.inetAddress?.isLoopbackAddress == true &&
                (hostName == "127.0.0.1" || hostName == "localhost" || hostName == "[::1]") &&
                (originHeader.isEmpty() || originHeader.equals("http://$hostHeader", ignoreCase = true))
            var resp = if (isAdmin && !adminAllowed) jsonResponse(
                "403 Forbidden", """{"ok":false,"error":"Hanya bisa diakses dari HP ini (127.0.0.1)"}"""
            ) else routeRequest(
                method = method,
                rawTarget = rawTarget,
                path = path,
                query = query,
                reqContentType = reqContentType,
                hostHeader = hostHeader,
                cookieHeader = cookieHeader,
                userAgent = userAgent,
                remoteAddr = remoteAddr,
                bodyBytes = bodyBytes,
                headers = allHeaders
            )

            if (method == "GET" && !path.startsWith("/_")) resp = withLiveReload(resp)

            val header = buildString {
                append("HTTP/1.1 ${resp.status}\r\n")
                append("Server: NuPHP-Serve/1.0.0\r\n")
                append("Content-Type: ${resp.contentType}\r\n")
                if (!isAdmin) {
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Access-Control-Allow-Methods: GET, POST, PUT, DELETE, OPTIONS\r\n")
                    append("Access-Control-Allow-Headers: Content-Type, Authorization\r\n")
                }
                for ((hk, hv) in resp.extraHeaders) {
                    append("$hk: $hv\r\n")
                }
                append("Content-Length: ${resp.body.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            val out = s.getOutputStream()
            out.write(header.toByteArray(Charsets.UTF_8))
            out.write(resp.body)
            out.flush()
        }
    }

    private fun jsonResponse(status: String, json: String): HttpResponse =
        HttpResponse(status, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))

    // Sisipkan script auto-refresh hanya ke halaman HTML utuh (punya </body>)
    private fun withLiveReload(resp: HttpResponse): HttpResponse {
        if (!resp.contentType.startsWith("text/html", ignoreCase = true)) return resp
        val encoded = resp.extraHeaders.any { (k, _) ->
            k.equals("Content-Encoding", true) || k.equals("Content-Disposition", true)
        }
        if (encoded) return resp
        // ISO_8859_1 memetakan byte 1:1, jadi isi asli tidak berubah
        val html = String(resp.body, Charsets.ISO_8859_1)
        val at = html.lastIndexOf("</body>", ignoreCase = true)
        if (at < 0) return resp
        val script = "<script>(function(){var v=${WebSocketHub.reloadVersion},t;" +
            "function r(){clearTimeout(t);t=setTimeout(function(){location.reload()},250)}" +
            "(function c(){var s=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/ws/_livereload');" +
            "s.onmessage=function(e){var m=JSON.parse(e.data);if(m.type==='reload'||(m.type==='welcome'&&m.v!==v))r()};" +
            "s.onclose=function(){setTimeout(c,1500)}})()})()</script>"
        val out = html.substring(0, at) + script + html.substring(at)
        return HttpResponse(resp.status, resp.contentType, out.toByteArray(Charsets.ISO_8859_1), resp.extraHeaders)
    }

    private fun routeRequest(
        method: String,
        rawTarget: String,
        path: String,
        query: String,
        reqContentType: String,
        hostHeader: String,
        cookieHeader: String,
        userAgent: String,
        remoteAddr: String,
        bodyBytes: ByteArray,
        headers: Map<String, String>
    ): HttpResponse {
        if (method == "OPTIONS") return jsonResponse("200 OK", """{"ok":true}""")

        // 1. Built-in Health, Admin DB, & WebSocket routes
        when {
            path == "/_api/health" -> {
                val active = ServerPrefs.getActiveProject(this)
                return jsonResponse(
                    "200 OK",
                    """{"ok":true,"app":"NuPHP Serve","version":"1.0.0","port":$currentPort,"active_project":${JSONObject.quote(active)},"php_ready":${PhpRuntime.isAvailable(this)},"ws_clients":${WebSocketHub.clientCount()},"requests":$totalRequests}"""
                )
            }
            method == "GET" && path == "/_admin/db" ->
                return HttpResponse("200 OK", "text/html; charset=utf-8", DatabaseManager.DB_ADMIN_HTML.toByteArray())
            method == "GET" && path == "/_api/db/tables" ->
                return jsonResponse("200 OK", DatabaseManager.listTablesJson(this))
            method == "POST" && path == "/_api/db/query" -> {
                return try {
                    val obj = JSONObject(String(bodyBytes, Charsets.UTF_8))
                    jsonResponse("200 OK", DatabaseManager.executeQueryJson(this, obj.optString("sql", "")))
                } catch (t: Throwable) {
                    jsonResponse("400 Bad Request", """{"ok":false,"error":${JSONObject.quote(t.message ?: "JSON tidak valid")}}""")
                }
            }
            method == "GET" && path == "/_admin/ws" ->
                return HttpResponse("200 OK", "text/html; charset=utf-8", WebSocketHub.WS_DEMO_HTML.toByteArray())
            method == "GET" && path == "/_api/ws/status" -> {
                val rooms = JSONObject()
                for ((r, c) in WebSocketHub.roomSummary()) rooms.put(r, c)
                return jsonResponse("200 OK", JSONObject().apply {
                    put("ok", true); put("clients", WebSocketHub.clientCount()); put("rooms", rooms)
                }.toString())
            }
            method == "POST" && path == "/_api/ws/broadcast" -> {
                return try {
                    val obj = JSONObject(String(bodyBytes, Charsets.UTF_8))
                    val room = obj.optString("room", "lobby").ifEmpty { "lobby" }
                    val payload = if (obj.has("data")) obj.get("data").toString() else JSONObject().apply {
                        put("type", "broadcast"); put("room", room); put("text", obj.optString("message", obj.optString("text", "")))
                    }.toString()
                    val sent = WebSocketHub.broadcast(room, payload)
                    jsonResponse("200 OK", """{"ok":true,"room":${JSONObject.quote(room)},"sent":$sent}""")
                } catch (t: Throwable) {
                    jsonResponse("400 Bad Request", """{"ok":false,"error":${JSONObject.quote(t.message ?: "JSON tidak valid")}}""")
                }
            }
        }

        // 2. Active Project Routing (Auto-detect public/ for Laravel & CodeIgniter 4, or root for NuPHP & Native PHP)
        val projectDir = ProjectManager.getActiveProjectDir(this)
        // Web root: public (Laravel, CI4, Symfony, Slim), webroot (CakePHP), web (Yii2), dll.
        val webRoot = listOf("public", "webroot", "web", "public_html", "www", "htdocs")
            .map { File(projectDir, it) }
            .firstOrNull { File(it, "index.php").isFile } ?: projectDir

        // Normalisasi dulu agar "/./.env" atau "//vendor" tidak lolos
        val segments = Uri.decode(path).split('/').filter { it.isNotEmpty() && it != "." }
        val cleanRel = segments.joinToString("/")
        if (cleanRel.contains("..") || (cleanRel.isNotEmpty() && isProtectedPath(cleanRel))) {
            return jsonResponse("403 Forbidden", """{"ok":false,"error":"Akses ditolak"}""")
        }

        // Cari file nyata. Mendukung PATH_INFO ("/index.php/halaman"), folder -> index.php/index.html
        for (root in listOf(webRoot, File(projectDir, "public_html"))) {
            if (!root.isDirectory) continue
            for (n in segments.size downTo 1) {
                val cand = File(root, segments.subList(0, n).joinToString("/"))
                if (!isInside(root, cand)) break
                if (cand.isFile) {
                    val scriptName = "/" + segments.subList(0, n).joinToString("/")
                    val info = if (n < segments.size) "/" + segments.subList(n, segments.size).joinToString("/") else ""
                    if (cand.name.lowercase().endsWith(".php")) {
                        return runPhp(root, cand, method, rawTarget, scriptName, info, query, headers, remoteAddr, bodyBytes)
                    }
                    if (n == segments.size) {
                        return HttpResponse("200 OK", guessMimeType(cand.name), cand.readBytes())
                    }
                    break
                }
                if (cand.isDirectory && n == segments.size) {
                    if (!path.endsWith("/")) {
                        val loc = path + "/" + (if (query.isNotEmpty()) "?$query" else "")
                        return HttpResponse("301 Moved Permanently", "text/html; charset=utf-8", ByteArray(0), listOf("Location" to loc))
                    }
                    val idxPhp = File(cand, "index.php")
                    if (idxPhp.isFile) {
                        return runPhp(root, idxPhp, method, rawTarget, "/$cleanRel/index.php", "", query, headers, remoteAddr, bodyBytes)
                    }
                    val idxHtml = File(cand, "index.html")
                    if (idxHtml.isFile) return HttpResponse("200 OK", guessMimeType(idxHtml.name), idxHtml.readBytes())
                }
            }
        }

        // Front-Controller Rewrite -> <webRoot>/index.php (pengganti .htaccess untuk NuPHP, Laravel, CI4, WordPress, dll.)
        val frontController = File(webRoot, "index.php")
        if (frontController.isFile) {
            return runPhp(webRoot, frontController, method, rawTarget, "/index.php", "", query, headers, remoteAddr, bodyBytes)
        }
        val rootHtml = File(webRoot, "index.html")
        if (rootHtml.isFile) return HttpResponse("200 OK", guessMimeType(rootHtml.name), rootHtml.readBytes())

        return jsonResponse("404 Not Found", """{"ok":false,"error":"index.php tidak ditemukan di project aktif"}""")
    }

    private fun isInside(root: File, f: File): Boolean = try {
        val r = root.canonicalPath
        val c = f.canonicalPath
        c == r || c.startsWith(r + File.separator)
    } catch (_: Throwable) { false }

    private fun runPhp(
        docRoot: File,
        scriptFile: File,
        method: String,
        rawTarget: String,
        scriptName: String,
        pathInfo: String,
        query: String,
        headers: Map<String, String>,
        remoteAddr: String,
        bodyBytes: ByteArray
    ): HttpResponse {
        ServerLog.add("$method $rawTarget")
        val host = headers["host"] ?: "127.0.0.1:$currentPort"
        val res = if (PhpRuntime.isCgiAvailable(this)) {
            PhpRuntime.executeCgi(
                context = this,
                scriptFile = scriptFile,
                docRoot = docRoot,
                method = method,
                requestUri = rawTarget,
                scriptName = scriptName,
                pathInfo = pathInfo,
                queryString = query,
                headers = headers,
                serverName = host.substringBeforeLast(':', host),
                serverPort = host.substringAfterLast(':', "").toIntOrNull() ?: currentPort,
                remoteAddr = remoteAddr,
                bodyBytes = bodyBytes
            )
        } else {
            // Cadangan: PHP CLI + shim (header/cookie tidak terkirim; dipakai jika libphpcgi.so belum dibundel)
            PhpRuntime.executeScript(
                context = this,
                scriptFile = scriptFile,
                docRoot = docRoot,
                method = method,
                requestUri = rawTarget,
                scriptName = if (pathInfo.isEmpty()) scriptName else scriptName + pathInfo,
                queryString = query,
                contentType = headers["content-type"] ?: "application/x-www-form-urlencoded",
                remoteAddr = remoteAddr,
                hostHeader = host,
                cookieHeader = headers["cookie"] ?: "",
                userAgent = headers["user-agent"] ?: "NuPHPServe/1.0",
                bodyBytes = bodyBytes
            )
        }
        return HttpResponse("${res.statusCode} ${res.statusText}", res.contentType, res.body, res.extraHeaders)
    }

    private fun isProtectedPath(rel: String): Boolean {
        val parts = rel.lowercase().split('/')
        // file/folder tersembunyi di level mana pun (.env, .git, .htaccess)
        if (parts.any { it.startsWith(".") && it != ".well-known" }) return true
        if (parts.first() == "vendor") return true
        val name = parts.last()
        return listOf(".sqlite", ".sqlite3", ".db", "-journal", "-wal", "-shm").any { name.endsWith(it) }
    }

    private fun resolveSafeFile(root: File, rel: String): File? {
        if (!root.exists() || !root.isDirectory) return null
        val rootCanon = try { root.canonicalPath } catch (_: Throwable) { return null }
        val f = File(root, rel)
        if (!f.exists() || !f.isFile) return null
        val fCanon = try { f.canonicalPath } catch (_: Throwable) { return null }
        return if (fCanon.startsWith(rootCanon)) f else null
    }

    private fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "gif" -> "image/gif"
        "txt", "log" -> "text/plain; charset=utf-8"
        "xml" -> "application/xml; charset=utf-8"
        "pdf" -> "application/pdf"
        "map" -> "application/json"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "eot" -> "application/vnd.ms-fontobject"
        "otf" -> "font/otf"
        "avif" -> "image/avif"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "ttf" -> "font/ttf"
        else -> "application/octet-stream"
    }
}

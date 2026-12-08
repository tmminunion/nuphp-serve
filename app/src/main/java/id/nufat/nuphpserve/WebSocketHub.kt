package id.nufat.nuphpserve

import android.util.Base64
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicInteger

object WebSocketHub {

    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private val idCounter = AtomicInteger(1)
    private val clients = CopyOnWriteArraySet<WsClient>()

    class WsClient(
        val id: String,
        val room: String,
        private val socket: Socket,
        private val out: OutputStream
    ) {
        @Synchronized
        fun sendFrame(opcode: Int, payload: ByteArray): Boolean {
            return try {
                val header = ByteArrayOutputStream()
                header.write(0x80 or (opcode and 0x0F))
                val len = payload.size
                when {
                    len <= 125 -> header.write(len)
                    len <= 65535 -> {
                        header.write(126)
                        header.write((len shr 8) and 0xFF)
                        header.write(len and 0xFF)
                    }
                    else -> {
                        header.write(127)
                        val l = len.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            header.write(((l ushr shift) and 0xFF).toInt())
                        }
                    }
                }
                out.write(header.toByteArray())
                if (payload.isNotEmpty()) out.write(payload)
                out.flush()
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun sendText(text: String): Boolean = sendFrame(0x1, text.toByteArray(Charsets.UTF_8))

        fun closeQuietly() {
            try { sendFrame(0x8, ByteArray(0)) } catch (_: Throwable) {}
            try { socket.close() } catch (_: Throwable) {}
        }
    }

    fun clientCount(): Int = clients.size

    fun roomSummary(): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        for (c in clients) map[c.room] = (map[c.room] ?: 0) + 1
        return map
    }

    fun broadcast(room: String, text: String, excludeId: String? = null): Int {
        var sent = 0
        val dead = mutableListOf<WsClient>()
        for (c in clients) {
            if (room != "*" && c.room != room) continue
            if (excludeId != null && c.id == excludeId) continue
            if (c.sendText(text)) sent++ else dead.add(c)
        }
        for (d in dead) {
            clients.remove(d)
            d.closeQuietly()
        }
        return sent
    }

    @Volatile
    var reloadVersion: Long = System.currentTimeMillis()
        private set

    /** Dipanggil editor setiap file disimpan. */
    fun notifyReload() {
        reloadVersion = System.currentTimeMillis()
        broadcast("_livereload", JSONObject().put("type", "reload").toString())
    }

    fun closeAll() {
        for (c in clients) c.closeQuietly()
        clients.clear()
    }

    private fun computeAcceptKey(secKey: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
            .digest((secKey.trim() + WS_GUID).toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(sha1, Base64.NO_WRAP)
    }

    fun handleUpgrade(socket: Socket, input: BufferedInputStream, path: String, secKey: String) {
        val accept = computeAcceptKey(secKey)
        val out = socket.getOutputStream()
        out.write(
            ("HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $accept\r\n\r\n").toByteArray(Charsets.UTF_8)
        )
        out.flush()

        val room = path.removePrefix("/ws").trim('/').ifEmpty { "lobby" }
        val cid = "ws-${idCounter.getAndIncrement()}"
        val client = WsClient(cid, room, socket, out)
        clients.add(client)

        try {
            socket.soTimeout = 0
            ServerLog.add("WS connect: $cid (room=$room)")
            client.sendText(JSONObject().apply {
                put("type", "welcome")
                put("v", reloadVersion)
                put("id", cid)
                put("room", room)
                put("clients", clients.count { it.room == room })
                put("server", "NuPHP-Serve-WS/1.0.0")
            }.toString())

            while (NuHttpServerService.isRunning && !socket.isClosed) {
                val frame = readFrame(input) ?: break
                when (frame.opcode) {
                    0x1 -> {
                        val text = String(frame.payload, Charsets.UTF_8)
                        val wrapped = try {
                            JSONObject(text).apply {
                                put("from", cid)
                                put("room", room)
                                put("ts", System.currentTimeMillis())
                            }.toString()
                        } catch (_: Throwable) {
                            JSONObject().apply {
                                put("type", "message")
                                put("from", cid)
                                put("room", room)
                                put("text", text)
                                put("ts", System.currentTimeMillis())
                            }.toString()
                        }
                        broadcast(room, wrapped)
                    }
                    0x8 -> break
                    0x9 -> client.sendFrame(0xA, frame.payload)
                }
            }
        } catch (_: Throwable) {
        } finally {
            clients.remove(client)
            client.closeQuietly()
            ServerLog.add("WS disconnect: $cid")
        }
    }

    private data class WsFrame(val opcode: Int, val payload: ByteArray)

    private fun readExact(input: BufferedInputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r <= 0) throw EOFException("EOF")
            off += r
        }
        return buf
    }

    private fun readFrame(input: BufferedInputStream): WsFrame? {
        val b0 = input.read()
        if (b0 == -1) return null
        val b1 = input.read()
        if (b1 == -1) return null
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var len = (b1 and 0x7F).toLong()
        if (len == 126L) {
            val ext = readExact(input, 2)
            len = (((ext[0].toInt() and 0xFF) shl 8) or (ext[1].toInt() and 0xFF)).toLong()
        } else if (len == 127L) {
            val ext = readExact(input, 8)
            len = 0L
            for (i in 0..7) len = (len shl 8) or (ext[i].toLong() and 0xFF)
        }
        if (len < 0 || len > 1024 * 1024) return null
        val maskKey = if (masked) readExact(input, 4) else null
        val payload = if (len > 0) readExact(input, len.toInt()) else ByteArray(0)
        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
            }
        }
        return WsFrame(opcode, payload)
    }

    const val WS_DEMO_HTML = """<!DOCTYPE html>
<html lang="id">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>NuPHP Serve — WebSocket Realtime Tester</title>
<style>
  body { margin:0; font-family:system-ui,sans-serif; background:#090d16; color:#f1f5f9; padding:16px; }
  .wrap { max-width:720px; margin:0 auto; }
  a { color:#00f2fe; text-decoration:none; font-size:13px; }
  .card { background:#111c33; border:1px solid #1e293b; border-radius:14px; padding:14px; margin:12px 0; }
  .badge { padding:4px 10px; border-radius:999px; font-size:11px; font-weight:700; }
  .on { background:#052e16; color:#4ade80; border:1px solid #166534; }
  .off { background:#450a0a; color:#fca5a5; border:1px solid #991b1b; }
  .row { display:flex; gap:8px; margin-top:8px; }
  input { flex:1; background:#090d16; color:#fff; border:1px solid #334155; border-radius:8px; padding:10px; }
  button { background:linear-gradient(135deg,#00f2fe,#4facfe); color:#090d16; border:none; padding:10px 14px; border-radius:8px; font-weight:700; cursor:pointer; }
  #log { height:260px; overflow-y:auto; background:#090d16; border:1px solid #1e293b; border-radius:10px; padding:10px; font-family:monospace; font-size:12px; white-space:pre-wrap; }
</style>
</head>
<body>
<div class="wrap">
  <a href="/">← Kembali ke Website NuPHP</a>
  <div class="card">
    <div style="display:flex;justify-content:space-between;align-items:center;">
      <h2 style="margin:0;color:#00f2fe;">⚡ NuPHP WebSocket Server</h2>
      <span id="st" class="badge off">● DISCONNECTED</span>
    </div>
    <div class="row">
      <input id="room" value="lobby" placeholder="Nama room (mis. lobby, chat)">
      <button onclick="connectWs()">Connect</button>
    </div>
  </div>
  <div class="card">
    <div id="log"></div>
    <div class="row">
      <input id="msg" placeholder="Ketik pesan realtime..." onkeydown="if(event.key==='Enter')sendMsg()">
      <button onclick="sendMsg()">Kirim</button>
    </div>
  </div>
</div>
<script>
let ws = null;
function addLog(t) {
  const el = document.getElementById('log');
  el.textContent += '[' + new Date().toLocaleTimeString() + '] ' + t + '\n';
  el.scrollTop = el.scrollHeight;
}
function connectWs() {
  if (ws) { try { ws.close(); } catch(e){} }
  const room = (document.getElementById('room').value || 'lobby').trim();
  const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const url = proto + '//' + location.host + '/ws/' + encodeURIComponent(room);
  ws = new WebSocket(url);
  ws.onopen = () => { const s=document.getElementById('st'); s.textContent='● CONNECTED ('+room+')'; s.className='badge on'; };
  ws.onmessage = (e) => addLog('⬅ ' + e.data);
  ws.onclose = () => { const s=document.getElementById('st'); s.textContent='● DISCONNECTED'; s.className='badge off'; };
}
function sendMsg() {
  const inp = document.getElementById('msg');
  if (!inp.value.trim() || !ws || ws.readyState !== 1) return;
  ws.send(JSON.stringify({type:'chat', text:inp.value.trim()}));
  inp.value = '';
}
connectWs();
</script>
</body>
</html>
"""
}

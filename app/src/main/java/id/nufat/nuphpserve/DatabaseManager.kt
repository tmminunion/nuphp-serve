package id.nufat.nuphpserve

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object DatabaseManager {

    fun getActiveDbFile(context: Context): File {
        val projDir = ProjectManager.getActiveProjectDir(context)
        // Auto-detect standard SQLite locations: NuPHP, Laravel, CodeIgniter 4, WordPress, Native PHP
        val candidates = listOf(
            File(projDir, "core/database/database.sqlite"),
            File(projDir, "database/database.sqlite"),
            File(projDir, "writable/database.sqlite"),
            File(projDir, "wp-content/database/.ht.sqlite"),
            File(projDir, "database.sqlite")
        )
        for (c in candidates) {
            if (c.exists() && c.isFile) return c
        }
        val fallback = if (File(projDir, "core").isDirectory) {
            File(projDir, "core/database/database.sqlite")
        } else {
            File(projDir, "database.sqlite")
        }
        initDefaultNuPhpDb(fallback)
        return fallback
    }

    fun initDefaultNuPhpDb(dbFile: File) {
        try {
            dbFile.parentFile?.mkdirs()
            val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS users (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    username TEXT NOT NULL UNIQUE,
                    email TEXT NOT NULL UNIQUE,
                    password_hash TEXT NOT NULL,
                    role TEXT DEFAULT 'user',
                    token TEXT,
                    created_at TEXT DEFAULT CURRENT_TIMESTAMP,
                    updated_at TEXT DEFAULT CURRENT_TIMESTAMP
                )"""
            )
            db.close()
        } catch (t: Throwable) {
            ServerLog.add("SQLite init warning: ${t.message}")
        }
    }

    fun listTablesJson(context: Context): String {
        val dbFile = getActiveDbFile(context)
        return try {
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val arr = JSONArray()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null).use { c ->
                while (c.moveToNext()) {
                    val tName = c.getString(0)
                    var count = 0
                    db.rawQuery("SELECT COUNT(*) FROM \"$tName\"", null).use { cc ->
                        if (cc.moveToFirst()) count = cc.getInt(0)
                    }
                    arr.put(JSONObject().apply {
                        put("name", tName)
                        put("rows", count)
                    })
                }
            }
            db.close()
            JSONObject().apply {
                put("ok", true)
                put("project", ServerPrefs.getActiveProject(context))
                put("db", dbFile.name)
                put("size_bytes", dbFile.length())
                put("tables", arr)
            }.toString()
        } catch (t: Throwable) {
            JSONObject().apply {
                put("ok", false)
                put("error", t.message ?: "DB error")
            }.toString()
        }
    }

    fun executeQueryJson(context: Context, sql: String): String {
        val trimmed = sql.trim()
        if (trimmed.isEmpty()) return """{"ok":false,"error":"Query SQL kosong"}"""
        val t0 = System.currentTimeMillis()
        val dbFile = getActiveDbFile(context)
        return try {
            val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            val upper = trimmed.uppercase()
            val isRead = upper.startsWith("SELECT") || upper.startsWith("PRAGMA") || upper.startsWith("EXPLAIN") || upper.startsWith("WITH")

            val result = if (isRead) {
                val cols = JSONArray()
                val rows = JSONArray()
                db.rawQuery(trimmed, null).use { c ->
                    for (name in c.columnNames) cols.put(name)
                    var n = 0
                    while (c.moveToNext() && n < 500) {
                        val row = JSONObject()
                        for (i in 0 until c.columnCount) {
                            val colName = c.getColumnName(i)
                            when (c.getType(i)) {
                                android.database.Cursor.FIELD_TYPE_NULL -> row.put(colName, JSONObject.NULL)
                                android.database.Cursor.FIELD_TYPE_INTEGER -> row.put(colName, c.getLong(i))
                                android.database.Cursor.FIELD_TYPE_FLOAT -> row.put(colName, c.getDouble(i))
                                android.database.Cursor.FIELD_TYPE_STRING -> row.put(colName, c.getString(i))
                                else -> row.put(colName, "<blob>")
                            }
                        }
                        rows.put(row)
                        n++
                    }
                }
                JSONObject().apply {
                    put("ok", true)
                    put("columns", cols)
                    put("rows", rows)
                    put("count", rows.length())
                    put("ms", System.currentTimeMillis() - t0)
                }
            } else {
                db.execSQL(trimmed)
                JSONObject().apply {
                    put("ok", true)
                    put("executed", true)
                    put("ms", System.currentTimeMillis() - t0)
                }
            }
            db.close()
            result.toString()
        } catch (t: Throwable) {
            JSONObject().apply {
                put("ok", false)
                put("error", t.message ?: "SQL error")
                put("ms", System.currentTimeMillis() - t0)
            }.toString()
        }
    }

    const val DB_ADMIN_HTML = """<!DOCTYPE html>
<html lang="id">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>NuPHP Serve — SQLite DB Manager</title>
<style>
  body { margin:0; font-family:system-ui,sans-serif; background:#090d16; color:#f1f5f9; padding:16px; }
  .wrap { max-width:920px; margin:0 auto; }
  a { color:#00f2fe; text-decoration:none; font-size:13px; }
  .card { background:#111c33; border:1px solid #1e293b; border-radius:14px; padding:14px; margin:12px 0; }
  .chips { display:flex; flex-wrap:wrap; gap:8px; margin-top:8px; }
  .chip { background:#090d16; border:1px solid #334155; padding:7px 11px; border-radius:8px; font-size:12px; color:#cbd5e1; cursor:pointer; }
  .chip:hover { border-color:#00f2fe; color:#00f2fe; }
  textarea { width:100%; box-sizing:border-box; background:#090d16; color:#f8fafc; border:1px solid #334155; border-radius:10px; padding:10px; font-family:monospace; font-size:12px; }
  button { background:linear-gradient(135deg,#00f2fe,#4facfe); color:#090d16; border:none; padding:10px 16px; border-radius:9px; font-weight:700; cursor:pointer; margin-top:8px; }
  table { width:100%; border-collapse:collapse; font-size:12px; margin-top:10px; }
  th, td { border:1px solid #1e293b; padding:7px 8px; text-align:left; }
  th { background:#0f172a; color:#00f2fe; }
  .tbl-wrap { overflow-x:auto; }
  .meta { font-size:12px; color:#94a3b8; margin-top:6px; }
  .ok { color:#4ade80; font-size:12px; margin-top:8px; }
  .err { color:#f87171; font-size:12px; margin-top:8px; }
</style>
</head>
<body>
<div class="wrap">
  <a href="/">← Kembali ke Website NuPHP</a>
  <h2 style="margin:6px 0 0;color:#00f2fe;">🗄️ NuPHP SQLite DB Manager</h2>
  <div id="info" class="meta">Memuat info database...</div>

  <div class="card">
    <div style="font-size:12px;color:#94a3b8;">Daftar Tabel (klik untuk lihat isi):</div>
    <div id="tables" class="chips"></div>
  </div>

  <div class="card">
    <div style="font-size:12px;color:#00f2fe;font-weight:700;margin-bottom:6px;">SQL Query Console</div>
    <textarea id="sql" rows="4">SELECT id, name, username, email, role, created_at FROM users LIMIT 50;</textarea>
    <button onclick="runSql()">▶ Jalankan SQL</button>
    <div id="status"></div>
  </div>

  <div id="resultCard" class="card tbl-wrap" style="display:none;"></div>
</div>
<script>
async function loadTables() {
  const r = await fetch('/_api/db/tables');
  const d = await r.json();
  document.getElementById('info').textContent = 'Project: ' + d.project + ' • DB: ' + d.db + ' (' + Math.round((d.size_bytes||0)/1024) + ' KB)';
  const box = document.getElementById('tables');
  box.innerHTML = '';
  (d.tables || []).forEach(t => {
    const el = document.createElement('span');
    el.className = 'chip';
    el.textContent = '📋 ' + t.name + ' (' + t.rows + ')';
    el.onclick = () => {
      document.getElementById('sql').value = 'SELECT * FROM "' + t.name + '" LIMIT 100;';
      runSql();
    };
    box.appendChild(el);
  });
}
async function runSql() {
  const sql = document.getElementById('sql').value;
  const st = document.getElementById('status');
  const rc = document.getElementById('resultCard');
  st.className = 'meta'; st.textContent = 'Menjalankan...';
  const r = await fetch('/_api/db/query', {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({sql})
  });
  const d = await r.json();
  if (!d.ok) {
    st.className = 'err'; st.textContent = '✗ ' + d.error;
    rc.style.display = 'none';
    return;
  }
  if (d.columns) {
    st.className = 'ok'; st.textContent = '✓ ' + d.count + ' baris (' + d.ms + ' ms)';
    let html = '<table><thead><tr>' + d.columns.map(c => '<th>' + c + '</th>').join('') + '</tr></thead><tbody>';
    (d.rows || []).forEach(row => {
      html += '<tr>' + d.columns.map(c => '<td>' + (row[c] ?? '') + '</td>').join('') + '</tr>';
    });
    html += '</tbody></table>';
    rc.innerHTML = html;
    rc.style.display = 'block';
  } else {
    st.className = 'ok'; st.textContent = '✓ Query berhasil dieksekusi (' + d.ms + ' ms)';
    rc.style.display = 'none';
    loadTables();
  }
}
loadTables();
</script>
</body>
</html>
"""
}

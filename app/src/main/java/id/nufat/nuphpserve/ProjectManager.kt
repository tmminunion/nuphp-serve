package id.nufat.nuphpserve

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ProjectManager {

    const val STARTER_ASSET = "nuphp_starter.zip"

    fun getProjectsRoot(context: Context): File {
        val dir = File(context.filesDir, "projects")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun sanitizeSlug(raw: String): String =
        raw.trim().lowercase()
            .replace(Regex("[^a-z0-9_-]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
            .ifEmpty { "project" }

    fun getProjectDir(context: Context, slug: String): File =
        File(getProjectsRoot(context), sanitizeSlug(slug))

    fun getActiveProjectDir(context: Context): File {
        val active = ServerPrefs.getActiveProject(context)
        val dir = getProjectDir(context, active)
        if (!dir.exists()) {
            ensureDefaultProject(context)
            return getProjectDir(context, ServerPrefs.getActiveProject(context))
        }
        return dir
    }

    fun listProjects(context: Context): List<File> {
        ensureDefaultProject(context)
        return getProjectsRoot(context).listFiles()
            ?.filter { it.isDirectory }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    fun ensureDefaultProject(context: Context) {
        val starterDir = getProjectDir(context, "starter")
        if (!starterDir.exists() || !File(starterDir, "index.php").exists()) {
            createNuPhpProject(context, "starter")
        }
    }

    fun createNuPhpProject(context: Context, rawName: String): Pair<Boolean, String> {
        val slug = sanitizeSlug(rawName)
        val targetDir = getProjectDir(context, slug)
        if (!targetDir.exists()) targetDir.mkdirs()

        return try {
            var extracted = false
            try {
                context.assets.open(STARTER_ASSET).use { assetStream ->
                    unzipStream(assetStream, targetDir)
                    extracted = true
                }
            } catch (_: Throwable) {
                extracted = false
            }

            if (!extracted) {
                // Fallback minimal starter if asset zip not present
                File(targetDir, "index.php").writeText(
                    """<?php echo "<h1>NuPHP Serve ($slug) — PHP " . PHP_VERSION . "</h1>";"""
                )
            }

            // Ensure cache & SQLite database dir exist
            File(targetDir, "cache").mkdirs()
            val dbDir = File(targetDir, "core/database").apply { mkdirs() }
            val dbFile = File(dbDir, "database.sqlite")
            if (!dbFile.exists()) {
                DatabaseManager.initDefaultNuPhpDb(dbFile)
            }

            // Write ready-to-use .env configured for SQLite
            val envFile = File(targetDir, ".env")
            envFile.writeText(
                """APP_ENV=development
APP_DEBUG=true
APP_KEY=base64:nuPHPSecretKey${System.currentTimeMillis()}

BASE_DIR=/

DB_DRIVER=sqlite
DB_DATABASE=${dbFile.absolutePath}

AUTH=false
APP_VERSION=1.0.0
NUPHP=3.1.1
"""
            )

            ServerPrefs.setActiveProject(context, slug)
            ServerLog.add("Project NuPHP dibuat & aktif: $slug")
            true to slug
        } catch (t: Throwable) {
            ServerLog.add("Gagal buat project $slug: ${t.message}")
            false to (t.message ?: "Error")
        }
    }

    fun createNativePhpProject(context: Context, rawName: String): Pair<Boolean, String> {
        val slug = sanitizeSlug(rawName)
        val targetDir = getProjectDir(context, slug)
        if (!targetDir.exists()) targetDir.mkdirs()
        return try {
            val dbFile = File(targetDir, "database.sqlite")
            if (!dbFile.exists()) DatabaseManager.initDefaultNuPhpDb(dbFile)

            File(targetDir, "index.php").writeText(
                """<?php
${'$'}now = date('Y-m-d H:i:s');
?><!DOCTYPE html>
<html lang="id">
<head>
<meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>$slug — Native PHP</title>
<style>body{font-family:system-ui,sans-serif;background:#0b1120;color:#f1f5f9;padding:24px;max-width:680px;margin:auto}a{color:#38bdf8}</style>
</head>
<body>
  <h1 style="color:#38bdf8;">🐘 $slug (Native PHP)</h1>
  <p>PHP <?= PHP_VERSION ?> • <?= ${'$'}now ?> WIB</p>
  <p><a href="/api.php">Test JSON API</a> • <a href="/_admin/db">SQLite DB</a> • <a href="/_admin/ws">WebSocket</a></p>
</body>
</html>
"""
            )
            File(targetDir, "api.php").writeText(
                """<?php
header('Content-Type: application/json');
echo json_encode(['ok' => true, 'project' => '$slug', 'mode' => 'native-php', 'php' => PHP_VERSION]);
"""
            )
            ServerPrefs.setActiveProject(context, slug)
            ServerLog.add("Project Native PHP dibuat & aktif: $slug")
            true to slug
        } catch (t: Throwable) {
            false to (t.message ?: "Error")
        }
    }

    fun createWordPressSqliteProject(
        context: Context,
        rawName: String,
        onProgress: (String) -> Unit = {}
    ): Pair<Boolean, String> {
        val slug = sanitizeSlug(rawName)
        val targetDir = getProjectDir(context, slug)
        if (!targetDir.exists()) targetDir.mkdirs()

        return try {
            onProgress("1/4 Downloading WordPress...")
            val wpZip = File(context.cacheDir, "wp_latest.zip")
            downloadFile("https://wordpress.org/latest.zip", wpZip)

            onProgress("2/4 Extracting WordPress...")
            FileInputStream(wpZip).use { unzipStream(it, targetDir, stripPrefix = "wordpress/") }
            wpZip.delete()

            onProgress("3/4 Installing Official SQLite Plugin...")
            val sqliteZip = File(context.cacheDir, "wp_sqlite.zip")
            downloadFile("https://downloads.wordpress.org/plugin/sqlite-database-integration.latest-stable.zip", sqliteZip)
            val pluginsDir = File(targetDir, "wp-content/plugins").apply { mkdirs() }
            FileInputStream(sqliteZip).use { unzipStream(it, pluginsDir) }
            sqliteZip.delete()

            onProgress("4/4 Configuring SQLite drop-in & wp-config...")
            val pluginDir = File(pluginsDir, "sqlite-database-integration")
            val dbCopy = File(pluginDir, "db.copy")
            if (dbCopy.exists()) {
                val dropIn = dbCopy.readText()
                    .replace("{SQLITE_IMPLEMENTATION_FOLDER_PATH}", pluginDir.absolutePath)
                    .replace("{SQLITE_PLUGIN}", "sqlite-database-integration/load.php")
                File(targetDir, "wp-content/db.php").writeText(dropIn)
            }
            File(targetDir, "wp-content/database").mkdirs()

            val sampleCfg = File(targetDir, "wp-config-sample.php")
            if (sampleCfg.exists()) {
                var cfg = sampleCfg.readText()
                    .replace("database_name_here", "wordpress_sqlite")
                    .replace("username_here", "sqlite")
                    .replace("password_here", "sqlite")
                repeat(8) {
                    cfg = cfg.replaceFirst("put your unique phrase here", UUID.randomUUID().toString() + UUID.randomUUID().toString())
                }
                File(targetDir, "wp-config.php").writeText(cfg)
            }

            ServerPrefs.setActiveProject(context, slug)
            ServerLog.add("WordPress + SQLite siap: $slug")
            true to slug
        } catch (t: Throwable) {
            ServerLog.add("WordPress install error: ${t.message}")
            false to (t.message ?: "Download error")
        }
    }

    private fun downloadFile(urlStr: String, outFile: File) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 60000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "NuPHPServe/1.1")
        }
        if (conn.responseCode !in 200..299) {
            throw RuntimeException("HTTP ${conn.responseCode} saat download $urlStr")
        }
        conn.inputStream.use { inp ->
            FileOutputStream(outFile).use { out -> inp.copyTo(out) }
        }
        conn.disconnect()
    }

    fun detectFramework(projectDir: File): String = when {
        File(projectDir, "artisan").isFile && File(projectDir, "public/index.php").isFile -> "Laravel"
        File(projectDir, "spark").isFile && File(projectDir, "public/index.php").isFile -> "CodeIgniter 4"
        File(projectDir, "nu").isFile && File(projectDir, "core/Connection.php").isFile -> "NuPHP"
        File(projectDir, "wp-config.php").isFile || File(projectDir, "wp-login.php").isFile -> "WordPress"
        else -> detectComposerFramework(projectDir)
    }

    /** Deteksi framework Composer lain (Symfony, Slim, CakePHP, Yii2, Laminas, Flight) lewat composer.json. */
    private fun detectComposerFramework(projectDir: File): String {
        val cj = File(projectDir, "composer.json")
        val txt = if (cj.isFile) runCatching { cj.readText().lowercase() }.getOrDefault("") else ""
        return when {
            "cakephp/cakephp" in txt -> "CakePHP"
            "yiisoft/yii2" in txt -> "Yii 2"
            "laminas/laminas-mvc" in txt -> "Laminas"
            "flightphp/core" in txt -> "Flight"
            "slim/slim" in txt -> "Slim"
            "symfony/framework-bundle" in txt || "symfony/flex" in txt -> "Symfony"
            else -> "Native PHP"
        }
    }

    fun deleteProject(context: Context, slug: String): Boolean {
        val clean = sanitizeSlug(slug)
        val dir = getProjectDir(context, clean)
        if (!dir.exists()) return false
        val ok = dir.deleteRecursively()
        if (ok && ServerPrefs.getActiveProject(context) == clean) {
            val remaining = getProjectsRoot(context).listFiles()?.firstOrNull { it.isDirectory }
            if (remaining != null) {
                ServerPrefs.setActiveProject(context, remaining.name)
            } else {
                ensureDefaultProject(context)
            }
        }
        return ok
    }

    fun unzipStream(input: InputStream, destDir: File, stripPrefix: String = "") {
        val destCanon = destDir.canonicalPath
        ZipInputStream(BufferedInputStream(input)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            val buf = ByteArray(8192)
            while (entry != null) {
                val relName = if (stripPrefix.isNotEmpty() && entry.name.startsWith(stripPrefix)) {
                    entry.name.removePrefix(stripPrefix)
                } else {
                    entry.name
                }
                if (relName.isNotEmpty()) {
                    val outFile = File(destDir, relName)
                    val outCanon = outFile.canonicalPath
                    if (!outCanon.startsWith(destCanon)) {
                        throw SecurityException("Zip Slip blocked: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            var n = zis.read(buf)
                            while (n > 0) {
                                fos.write(buf, 0, n)
                                n = zis.read(buf)
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    fun exportProjectToZip(projectDir: File, outputStream: OutputStream) {
        val basePath = projectDir.canonicalPath
        ZipOutputStream(outputStream).use { zos ->
            projectDir.walkTopDown().forEach { file ->
                if (file.isDirectory) return@forEach
                val rel = file.canonicalPath.removePrefix(basePath).trimStart(File.separatorChar)
                if (rel.startsWith("cache/")) return@forEach
                zos.putNextEntry(ZipEntry(rel))
                FileInputStream(file).use { fis -> fis.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }

    fun listEditableFiles(projectDir: File): List<File> {
        val result = mutableListOf<File>()
        val priorityPaths = listOf(
            ".env",
            "app/Routes.php",
            "app/Controllers/HomeController.php",
            "app/Controllers/AuthController.php",
            "app/Models/User.php",
            "views/welcome.nu.php",
            "views/auth/login.nu.php",
            "views/auth/register.nu.php",
            "views/dashboard/index.nu.php",
            "composer.json"
        )
        for (rel in priorityPaths) {
            val f = File(projectDir, rel)
            if (f.exists() && f.isFile) result.add(f)
        }
        // Also include any custom files in app/Controllers, app/Models, views
        val scanDirs = listOf("app/Controllers", "app/Models", "views")
        for (d in scanDirs) {
            val dir = File(projectDir, d)
            if (!dir.exists()) continue
            dir.walkTopDown().maxDepth(3).filter { it.isFile && it.name.endsWith(".php") }.forEach { f ->
                if (result.none { it.absolutePath == f.absolutePath }) {
                    result.add(f)
                }
            }
        }
        return result
    }
}

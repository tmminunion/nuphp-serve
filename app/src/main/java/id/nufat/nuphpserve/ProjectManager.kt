package id.nufat.nuphpserve

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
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

    fun unzipStream(input: InputStream, destDir: File) {
        val destCanon = destDir.canonicalPath
        ZipInputStream(BufferedInputStream(input)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            val buf = ByteArray(8192)
            while (entry != null) {
                val outFile = File(destDir, entry.name)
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

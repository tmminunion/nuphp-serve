package id.nufat.nuphpserve

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

object PhpRuntime {

    data class PhpResult(
        val statusCode: Int,
        val statusText: String,
        val contentType: String,
        val extraHeaders: List<Pair<String, String>>,
        val body: ByteArray
    )

    private const val RUNNER_NAME = "_nuphp_runner.php"
    private const val BODY_MARKER = "___NUPHP_BODY_START___\n"

    fun getPhpBinary(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir, "libphp.so")

    private const val CGI_NAME = "libphpcgi.so"

    /** Biner php-cgi (SAPI CGI). Berbeda dengan CLI, SAPI ini mengirim header (Location, Set-Cookie, dst). */
    fun getCgiBinary(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir, CGI_NAME)

    fun isCgiAvailable(context: Context): Boolean {
        val bin = getCgiBinary(context)
        return bin.exists() && bin.canExecute()
    }

    fun isAvailable(context: Context): Boolean {
        val bin = getPhpBinary(context)
        return bin.exists() && bin.canExecute()
    }

    fun getVersion(context: Context): String {
        val bin = getPhpBinary(context)
        if (!bin.exists()) return "libphp.so belum terpasang"
        return try {
            val proc = ProcessBuilder(bin.absolutePath, "-r", "echo PHP_VERSION;")
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor(5, TimeUnit.SECONDS)
            if (out.isNotEmpty()) "PHP $out" else "PHP Ready"
        } catch (t: Throwable) {
            "Error: ${t.message}"
        }
    }

    fun getLoadedModules(context: Context): String {
        val bin = getPhpBinary(context)
        if (!bin.exists()) return ""
        return try {
            val proc = ProcessBuilder(bin.absolutePath, "-r", "echo implode(', ', get_loaded_extensions());")
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor(5, TimeUnit.SECONDS)
            out
        } catch (t: Throwable) {
            "Error: ${t.message}"
        }
    }

    fun runCli(context: Context, projectDir: File, commandLine: String): String {
        val bin = getPhpBinary(context)
        if (!bin.exists()) return "Error: libphp.so tidak ditemukan."
        val tmpDir = File(context.cacheDir, "php_tmp").apply { if (!exists()) mkdirs() }
        val args = mutableListOf(
            bin.absolutePath,
            "-d", "sys_temp_dir=${tmpDir.absolutePath}",
            "-d", "date.timezone=Asia/Jakarta"
        )
        val tokens = commandLine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) {
            args.add("-v")
        } else {
            args.addAll(tokens)
        }
        return try {
            val pb = ProcessBuilder(args)
                .directory(projectDir)
                .redirectErrorStream(true)
            pb.environment()["TMPDIR"] = tmpDir.absolutePath
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().readText()
            val ok = proc.waitFor(20, TimeUnit.SECONDS)
            if (!ok) {
                proc.destroyForcibly()
                return "$out\n[Timeout >20 detik]"
            }
            out.ifEmpty { "(Selesai tanpa output, exit=${proc.exitValue()})" }
        } catch (t: Throwable) {
            "CLI Error: ${t.message}"
        }
    }

    /**
     * Jalankan skrip lewat php-cgi: semua header HTTP, cookie, redirect, multipart/upload,
     * PATH_INFO ditangani PHP sendiri seperti di Apache/Nginx.
     */
    fun executeCgi(
        context: Context,
        scriptFile: File,
        docRoot: File,
        method: String,
        requestUri: String,
        scriptName: String,
        pathInfo: String,
        queryString: String,
        headers: Map<String, String>,
        serverName: String,
        serverPort: Int,
        remoteAddr: String,
        bodyBytes: ByteArray
    ): PhpResult {
        val bin = getCgiBinary(context)
        val tmpDir = File(context.cacheDir, "php_tmp").apply { if (!exists()) mkdirs() }
        val sessDir = File(context.cacheDir, "php_sessions").apply { if (!exists()) mkdirs() }
        return try {
            val pb = ProcessBuilder(
                bin.absolutePath,
                "-d", "cgi.force_redirect=0",
                "-d", "display_errors=1",
                "-d", "html_errors=0",
                "-d", "sys_temp_dir=${tmpDir.absolutePath}",
                "-d", "session.save_path=${sessDir.absolutePath}",
                "-d", "date.timezone=Asia/Jakarta",
                "-d", "memory_limit=256M",
                "-d", "upload_max_filesize=64M",
                "-d", "post_max_size=64M",
                "-d", "max_execution_time=60"
            )
            pb.directory(scriptFile.parentFile ?: docRoot)
            val env = pb.environment()
            env["GATEWAY_INTERFACE"] = "CGI/1.1"
            env["REDIRECT_STATUS"] = "200"
            env["SERVER_SOFTWARE"] = "NuPHP-Serve/1.1 (Android)"
            env["SERVER_PROTOCOL"] = "HTTP/1.1"
            env["SERVER_NAME"] = serverName
            env["SERVER_PORT"] = serverPort.toString()
            env["REQUEST_METHOD"] = method
            env["REQUEST_URI"] = requestUri
            env["SCRIPT_FILENAME"] = scriptFile.absolutePath
            env["SCRIPT_NAME"] = scriptName
            env["PHP_SELF"] = scriptName + pathInfo
            env["DOCUMENT_ROOT"] = docRoot.absolutePath
            env["QUERY_STRING"] = queryString
            env["REMOTE_ADDR"] = remoteAddr
            env["REMOTE_PORT"] = "50000"
            env["CONTENT_LENGTH"] = bodyBytes.size.toString()
            env["TMPDIR"] = tmpDir.absolutePath
            if (pathInfo.isNotEmpty()) {
                env["PATH_INFO"] = pathInfo
                env["PATH_TRANSLATED"] = docRoot.absolutePath + pathInfo
            }
            for ((k, v) in headers) {
                val lk = k.lowercase()
                when (lk) {
                    "content-type" -> env["CONTENT_TYPE"] = v
                    "content-length" -> {}
                    else -> env["HTTP_" + k.uppercase().replace('-', '_')] = v
                }
            }

            val proc = pb.start()
            Thread {
                try {
                    proc.outputStream.use { if (bodyBytes.isNotEmpty()) it.write(bodyBytes) }
                } catch (_: Throwable) {}
            }.start()

            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            val tOut = Thread { proc.inputStream.copyTo(stdout) }.apply { start() }
            val tErr = Thread { proc.errorStream.copyTo(stderr) }.apply { start() }

            if (!proc.waitFor(65, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
                return PhpResult(504, "Gateway Timeout", "text/plain; charset=utf-8", emptyList(), "PHP script timeout (>60s)".toByteArray())
            }
            tOut.join(2000)
            tErr.join(2000)

            val raw = stdout.toByteArray()
            var sep = indexOfBytes(raw, "\r\n\r\n".toByteArray())
            var sepLen = 4
            if (sep < 0) {
                sep = indexOfBytes(raw, "\n\n".toByteArray())
                sepLen = 2
            }
            if (sep < 0) {
                val txt = (String(raw, Charsets.UTF_8) + "\n" + stderr.toString("UTF-8")).trim()
                return PhpResult(500, "Internal Server Error", "text/plain; charset=utf-8", emptyList(), txt.toByteArray())
            }

            var status = 200
            var ctype = "text/html; charset=UTF-8"
            val extra = mutableListOf<Pair<String, String>>()
            for (line in String(raw, 0, sep, Charsets.UTF_8).lines()) {
                val i = line.indexOf(':')
                if (i <= 0) continue
                val k = line.substring(0, i).trim()
                val v = line.substring(i + 1).trim()
                when {
                    k.equals("status", true) -> status = v.split(' ').firstOrNull()?.toIntOrNull() ?: 200
                    k.equals("content-type", true) -> ctype = v
                    k.equals("content-length", true) || k.equals("transfer-encoding", true) ||
                        k.equals("connection", true) -> {}
                    else -> extra.add(k to v)
                }
            }
            if (status == 200 && extra.any { it.first.equals("location", true) }) status = 302
            PhpResult(status, statusTextFor(status), ctype, extra, raw.copyOfRange(sep + sepLen, raw.size))
        } catch (t: Throwable) {
            PhpResult(500, "Internal Server Error", "text/plain; charset=utf-8", emptyList(), "PHP Error: ${t.message}".toByteArray())
        }
    }

    private fun ensureRunnerScript(context: Context): File {
        val f = File(context.filesDir, RUNNER_NAME)
        f.writeText(PHP_RUNNER_SHIM)
        return f
    }

    fun executeScript(
        context: Context,
        scriptFile: File,
        docRoot: File,
        method: String,
        requestUri: String,
        scriptName: String,
        queryString: String,
        contentType: String,
        remoteAddr: String,
        hostHeader: String,
        cookieHeader: String,
        userAgent: String,
        bodyBytes: ByteArray
    ): PhpResult {
        val bin = getPhpBinary(context)
        if (!bin.exists()) {
            val err = """{"ok":false,"error":"Embedded PHP binary (libphp.so) tidak ditemukan."}"""
            return PhpResult(500, "Internal Server Error", "application/json; charset=utf-8", emptyList(), err.toByteArray())
        }

        val runner = ensureRunnerScript(context)
        val tmpDir = File(context.cacheDir, "php_tmp").apply { if (!exists()) mkdirs() }
        val sessDir = File(context.cacheDir, "php_sessions").apply { if (!exists()) mkdirs() }

        return try {
            val pb = ProcessBuilder(
                bin.absolutePath,
                "-d", "display_errors=1",
                "-d", "html_errors=0",
                "-d", "sys_temp_dir=${tmpDir.absolutePath}",
                "-d", "session.save_path=${sessDir.absolutePath}",
                "-d", "date.timezone=Asia/Jakarta",
                "-d", "memory_limit=256M",
                runner.absolutePath
            )
            pb.directory(docRoot)
            val env = pb.environment()
            env["NUPHP_SCRIPT_FILENAME"] = scriptFile.absolutePath
            env["NUPHP_DOCUMENT_ROOT"] = docRoot.absolutePath
            env["NUPHP_REQUEST_METHOD"] = method
            env["NUPHP_REQUEST_URI"] = requestUri
            env["NUPHP_SCRIPT_NAME"] = scriptName
            env["NUPHP_QUERY_STRING"] = queryString
            env["NUPHP_CONTENT_TYPE"] = contentType
            env["NUPHP_CONTENT_LENGTH"] = bodyBytes.size.toString()
            env["NUPHP_REMOTE_ADDR"] = remoteAddr
            env["NUPHP_HTTP_HOST"] = hostHeader
            env["NUPHP_HTTP_COOKIE"] = cookieHeader
            env["NUPHP_HTTP_USER_AGENT"] = userAgent
            env["TMPDIR"] = tmpDir.absolutePath

            val proc = pb.start()
            if (bodyBytes.isNotEmpty()) {
                proc.outputStream.use { it.write(bodyBytes) }
            } else {
                proc.outputStream.close()
            }

            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            val tOut = Thread { proc.inputStream.copyTo(stdout) }.apply { start() }
            val tErr = Thread { proc.errorStream.copyTo(stderr) }.apply { start() }

            val finished = proc.waitFor(20, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return PhpResult(504, "Gateway Timeout", "text/plain; charset=utf-8", emptyList(), "PHP script timeout (>20s)".toByteArray())
            }
            tOut.join(1000)
            tErr.join(1000)

            val rawBytes = stdout.toByteArray()
            val markerBytes = BODY_MARKER.toByteArray(Charsets.UTF_8)
            val markerIdx = indexOfBytes(rawBytes, markerBytes)

            if (markerIdx < 0) {
                val combined = (rawBytes.toString(Charsets.UTF_8) + "\n" + stderr.toString(Charsets.UTF_8)).trim()
                return PhpResult(200, "OK", "text/html; charset=utf-8", emptyList(), combined.toByteArray(Charsets.UTF_8))
            }

            val metaStr = String(rawBytes, 0, markerIdx, Charsets.UTF_8)
            val bodyOut = rawBytes.copyOfRange(markerIdx + markerBytes.size, rawBytes.size)

            var statusCode = 200
            var respContentType = "text/html; charset=utf-8"
            val extraHeaders = mutableListOf<Pair<String, String>>()

            for (line in metaStr.lines()) {
                when {
                    line.startsWith("NUPHP_STATUS:") -> {
                        statusCode = line.removePrefix("NUPHP_STATUS:").trim().toIntOrNull() ?: 200
                    }
                    line.startsWith("NUPHP_HEADER:") -> {
                        val hdr = line.removePrefix("NUPHP_HEADER:").trim()
                        val idx = hdr.indexOf(':')
                        if (idx > 0) {
                            val k = hdr.substring(0, idx).trim()
                            val v = hdr.substring(idx + 1).trim()
                            if (k.equals("content-type", ignoreCase = true)) {
                                respContentType = v
                            } else {
                                extraHeaders.add(k to v)
                            }
                        }
                    }
                }
            }

            PhpResult(statusCode, statusTextFor(statusCode), respContentType, extraHeaders, bodyOut)
        } catch (t: Throwable) {
            PhpResult(500, "Internal Server Error", "text/plain; charset=utf-8", emptyList(), "PHP Error: ${t.message}".toByteArray())
        }
    }

    private fun indexOfBytes(data: ByteArray, pattern: ByteArray): Int {
        if (pattern.isEmpty() || data.size < pattern.size) return -1
        outer@ for (i in 0..(data.size - pattern.size)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun statusTextFor(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        204 -> "No Content"
        301 -> "Moved Permanently"
        206 -> "Partial Content"
        302 -> "Found"
        303 -> "See Other"
        304 -> "Not Modified"
        307 -> "Temporary Redirect"
        308 -> "Permanent Redirect"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        419 -> "Page Expired"
        422 -> "Unprocessable Entity"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        504 -> "Gateway Timeout"
        else -> "OK"
    }

    private const val PHP_RUNNER_SHIM = """<?php
// NuPHP Serve Standalone CGI Runner Shim
${'$'}_SERVER['REQUEST_METHOD']  = getenv('NUPHP_REQUEST_METHOD') ?: 'GET';
${'$'}_SERVER['REQUEST_URI']     = getenv('NUPHP_REQUEST_URI') ?: '/';
${'$'}_SERVER['SCRIPT_NAME']     = getenv('NUPHP_SCRIPT_NAME') ?: '/index.php';
${'$'}_SERVER['SCRIPT_FILENAME'] = getenv('NUPHP_SCRIPT_FILENAME') ?: '';
${'$'}_SERVER['DOCUMENT_ROOT']   = getenv('NUPHP_DOCUMENT_ROOT') ?: '';
${'$'}_SERVER['QUERY_STRING']    = getenv('NUPHP_QUERY_STRING') ?: '';
${'$'}_SERVER['CONTENT_TYPE']    = getenv('NUPHP_CONTENT_TYPE') ?: '';
${'$'}_SERVER['CONTENT_LENGTH']  = getenv('NUPHP_CONTENT_LENGTH') ?: '0';
${'$'}_SERVER['REMOTE_ADDR']     = getenv('NUPHP_REMOTE_ADDR') ?: '127.0.0.1';
${'$'}_SERVER['HTTP_HOST']       = getenv('NUPHP_HTTP_HOST') ?: '127.0.0.1:8080';
${'$'}_SERVER['HTTP_COOKIE']     = getenv('NUPHP_HTTP_COOKIE') ?: '';
${'$'}_SERVER['HTTP_USER_AGENT'] = getenv('NUPHP_HTTP_USER_AGENT') ?: 'NuPHPServe/1.0';
${'$'}_SERVER['SERVER_SOFTWARE'] = 'NuPHP-Serve/1.0.0 (Android Standalone)';
${'$'}_SERVER['SERVER_PROTOCOL'] = 'HTTP/1.1';
${'$'}_SERVER['PHP_SELF']        = ${'$'}_SERVER['SCRIPT_NAME'];

${'$'}_GET = [];
if (${'$'}_SERVER['QUERY_STRING'] !== '') {
    parse_str(${'$'}_SERVER['QUERY_STRING'], ${'$'}_GET);
}

${'$'}_COOKIE = [];
if (${'$'}_SERVER['HTTP_COOKIE'] !== '') {
    foreach (explode(';', ${'$'}_SERVER['HTTP_COOKIE']) as ${'$'}pair) {
        ${'$'}parts = explode('=', trim(${'$'}pair), 2);
        if (count(${'$'}parts) === 2) {
            ${'$'}_COOKIE[${'$'}parts[0]] = urldecode(${'$'}parts[1]);
        }
    }
}

${'$'}_POST = [];
${'$'}rawBody = file_get_contents('php://stdin');
${'$'}GLOBALS['NUPHP_RAW_BODY'] = ${'$'}rawBody;
if (${'$'}rawBody !== false && ${'$'}rawBody !== '') {
    ${'$'}ct = strtolower(${'$'}_SERVER['CONTENT_TYPE']);
    if (strpos(${'$'}ct, 'application/x-www-form-urlencoded') !== false) {
        parse_str(${'$'}rawBody, ${'$'}_POST);
    } elseif (strpos(${'$'}ct, 'application/json') !== false) {
        ${'$'}decoded = json_decode(${'$'}rawBody, true);
        if (is_array(${'$'}decoded)) ${'$'}_POST = ${'$'}decoded;
    }
}

${'$'}_REQUEST = array_merge(${'$'}_GET, ${'$'}_POST, ${'$'}_COOKIE);

ob_start();
register_shutdown_function(function() {
    ${'$'}body = ob_get_clean();
    ${'$'}code = http_response_code();
    if (!is_int(${'$'}code) || ${'$'}code < 100) ${'$'}code = 200;
    ${'$'}hdrs = headers_list();
    foreach (${'$'}hdrs as ${'$'}h) {
        if (stripos(${'$'}h, 'Location:') === 0 && ${'$'}code === 200) {
            ${'$'}code = 302;
        }
    }
    echo "NUPHP_STATUS: " . ${'$'}code . "\n";
    foreach (${'$'}hdrs as ${'$'}h) {
        echo "NUPHP_HEADER: " . ${'$'}h . "\n";
    }
    echo "___NUPHP_BODY_START___\n";
    echo ${'$'}body;
});

${'$'}target = ${'$'}_SERVER['SCRIPT_FILENAME'];
if (${'$'}target && is_file(${'$'}target)) {
    chdir(dirname(${'$'}target));
    include ${'$'}target;
} else {
    http_response_code(404);
    echo "404 File tidak ditemukan";
}
"""
}

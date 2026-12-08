# PLAN — NuPHP Serve (Standalone Android PHP + NuPHP Dev Studio for Play Store)

## 1. Identitas Produk & Target Play Store
- **Nama Aplikasi:** NuPHP Serve (`id.nufat.nuphpserve`)
- **Direktori Proyek:** `~/nuphp-serve`
- **Target Distribusi:** **Google Play Store** (`.aab` signed release, Target SDK 35+, 16 KB page-aligned native libs)
- **Konsep Produk:** Webserver & Dev Studio PHP mandiri di Android (ala KSWEB generasi modern) yang **dibundel langsung dengan framework `nufat/nuphp` (`v3.0.9`)** lengkap dengan `vendor/`, **SQLite 3 Database Manager**, **Native WebSocket Server**, dan **In-App Code Editor** — 100% offline tanpa Termux dan tanpa laptop.

## 2. Kepatuhan Kebijakan Google Play (Play-Safe Architecture)
- **TANPA `AccessibilityService`:** Tidak ada fitur otomasi klik layar agar 100% lolos review Google Play.
- **TANPA `MANAGE_EXTERNAL_STORAGE`:** Semua project tersimpan rapi di internal storage app (`filesDir/projects/<nama_project>`), dilengkapi **Storage Access Framework (SAF)** untuk Import/Export `.zip` project ke memori eksternal.
- **Foreground Service Resmi (`specialUse`):** Dijalankan eksplisit oleh user saat menyalakan server, dengan notifikasi permanen & tombol Stop.
- **16 KB Page Size Compliance:** Verifikasi ELF alignment (`readelf -l`) pada `jniLibs/arm64-v8a/libphp.so` di GitHub Actions CI.

## 3. Arsitektur Teknis & Integrasi `nufat/nuphp`
### A. Embedded Runtime (100% Standalone di APK/AAB)
- **PHP 8.3.x ARM64 Static (`jniLibs/arm64-v8a/libphp.so`):** Diunduh otomatis di GitHub Actions dari `dl.static-php.dev/static-php-cli/common/` (cocok 100% dengan constraint `nufat/nuphp`: `php: ^8.1 || ^8.2 || ^8.3`). Ekstensi aktif: `PDO`, `pdo_sqlite`, `pdo_mysql`, `sqlite3`, `gd`, `curl`, `openssl`, `mbstring`, `zip`, `xml`, `dom`, `session`, `json`.
- **Pre-Bundled NuPHP Starter (`app/src/main/assets/nuphp_starter.zip`):**
  - Dibangun otomatis di GitHub Actions CI dengan `composer create-project nufat/nuphp:^3.0` + `--no-dev --optimize-autoloader`.
  - Sudah termasuk seluruh folder `vendor/` (Eloquent ORM, Blade View, Medoo, Guzzle, JWT, Dotenv, PHPMailer, Dompdf, PhpSpreadsheet, `nufat/cli`, `nufat/nutemplete`).
  - Saat user klik **"+ Project NuPHP Baru"** di HP:
    1. Ekstrak `nuphp_starter.zip` ke `filesDir/projects/<slug>/` (~2 detik offline).
    2. Otomatis generate `.env` dengan konfigurasi siap pakai:
       ```env
       APP_ENV=development
       APP_DEBUG=true
       BASE_DIR=/
       DB_DRIVER=sqlite
       DB_DATABASE=<project_dir>/core/database/database.sqlite
       AUTH=false
       ```
    3. Otomatis membuat file `core/database/database.sqlite` agar `core/Connection.php` (Eloquent Capsule) langsung aktif tanpa error.
- **Front-Controller Routing (Pengganti `.htaccess`):**
  - `NuHttpServerService.kt` (port default `8080`, bisa diubah di Settings) meneruskan request file statis (`/assets/*`, `/public_html/*`, `.css`, `.js`, gambar) secara langsung, dan mengarahkan semua route cantik (non-file) ke `index.php` milik project aktif agar `steampixel/simple-php-router` & `Routes.php` di NuPHP bekerja 100% mulus!

### B. Fitur Inti Server
1. **Multi-Project Manager:** Bisa punya banyak project (`project-a`, `toko-online`, `belajar-nuphp`), 1 klik pilih **Project Aktif** yang dilayani server.
2. **SQLite 3 Database Manager (`/_admin/db`):** UI web dark-mode (Adminer mini) terhubung otomatis ke `database.sqlite` milik project aktif + REST API `/_api/db/*`.
3. **Native RFC 6455 WebSocket Server (`ws://IP:8080/ws/<room>`):** Multi-room realtime broadcast + `POST /_api/ws/broadcast` + halaman tester `/_admin/ws`.
4. **In-App Code Editor & File Tree:** Browse folder (`Routes.php`, `app/`, `views/`, `.env`), edit kode & simpan langsung dari HP, plus jalankan perintah `php nu <command>` (CLI NuPHP) lewat terminal mini in-app!
5. **24/7 Stability:** `PARTIAL_WAKE_LOCK` + `WifiLock` opsional (toggle di Settings) agar server tetap hidup saat layar mati.

## 4. Peta Struktur Proyek (`~/nuphp-serve`)
```text
~/nuphp-serve/
├── PLAN.md
├── TODO.md
├── settings.gradle.kts
├── build.gradle.kts
├── .github/workflows/
│   ├── build-playstore.yml        # Download PHP 8.3 ARM64 + build nuphp_starter.zip + build APK & AAB
│   └── release-playstore.yml      # Manual dispatch: bump versionCode + build AAB + upload Play Store (internal/alpha/beta/production)
└── app/
    ├── build.gradle.kts           # id.nufat.nuphpserve, useLegacyPackaging = true, release signing
    └── src/main/
        ├── AndroidManifest.xml    # Play-safe permissions only (INTERNET, FGS specialUse, WAKE_LOCK)
        ├── assets/                # nuphp_starter.zip (generated in CI)
        ├── jniLibs/arm64-v8a/     # libphp.so (PHP 8.3 static, downloaded in CI)
        └── java/id/nufat/nuphpserve/
            ├── MainActivity.kt          # 4 Menu Home: Home, Projects, Code/DB, Settings
            ├── NuHttpServerService.kt   # HTTP + Front-Controller Routing + WebSocket + WakeLock
            ├── PhpRuntime.kt            # CGI runner libphp.so + `php nu` CLI runner
            ├── ProjectManager.kt        # Ekstrak nuphp_starter.zip, auto .env SQLite, ZIP import/export
            ├── DatabaseManager.kt       # SQLite 3 inspector + REST API + DB Adminer
            ├── WebSocketHub.kt          # Native RFC 6455 WebSocket multi-room
            └── ServerPrefs.kt           # Port, Active Project, WakeLock, Auto-Start
```

## 5. Strategi Rilis Play Store
- **Tahap 1 (Internal Testing):** Build APK + AAB lewat GitHub Actions, uji penuh di OPPO Android 16 (buat project NuPHP → buka halaman utama → tes Eloquent SQLite → tes edit `Routes.php` → tes WebSocket → tes export ZIP).
- **Tahap 2 (Closed Testing — 14 hari / 12 tester):** Siapkan Privacy Policy (di website Nufat), icon 512×512, feature graphic 1024×500, dan screenshot 4 menu Home.
- **Tahap 3 (Production Rollout):** Publish ke Google Play Store (Gratis / Freemium).

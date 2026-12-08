# TODO — NuPHP Serve (`~/nuphp-serve`)

> **Target:** Aplikasi Android Standalone Webserver + **NuPHP (`v3.0.9`)** + **SQLite DB Manager** + **WebSocket Server** siap rilis **Google Play Store** (`id.nufat.nuphpserve`).

---

## Phase 1: Fondasi Proyek & CI Pipeline (Done)
- [x] **1.1 Inisiasi Folder & Dokumen Arsitektur:** Buat `~/nuphp-serve/PLAN.md` & `~/nuphp-serve/TODO.md`, verifikasi kompatibilitas `nufat/nuphp` (`v3.1.1`, PHP `^8.1–8.4`, `core/Connection.php` native SQLite).
- [x] **1.1B Pembersihan Repo Starter `nufatID/nuPHP` (`v3.1.1`):** Hapus 1.935 file aset Argon/FontAwesome, MVC/views bekas proyek lama, & database 5,67 MB → menyusut 98% dari **17,58 MB menjadi 339 KB**, default `.env.example` ke `DB_DRIVER=sqlite` + Basic User Auth (`/login`, `/register`, `/dashboard`, `/logout`) + Eloquent + Guzzle/JWT/PHPMailer/Monolog.
- [x] **1.2 Setup Struktur Gradle & GitHub Repo:** Repo `tmminunion/nuphp-serve`, `id.nufat.nuphpserve` (`minSdk = 24`, `targetSdk = 35`), `AndroidManifest.xml` 100% Play-Safe, & keystore permanen `~/.nuphpserve-keys/nuphpserve-release.p12` (SHA-256 `17:4E:E3:23:...`).
- [x] **1.3 GitHub Actions CI (`build-playstore.yml`):** Bundel PHP 8.3.32 ARM64 (`libphp.so`), bangun `assets/nuphp_starter.zip` dari `nufatID/nuPHP v3.1.1` + `vendor/`, build Signed APK (Telegram) & Signed AAB (Play Console).

## Phase 2: Mesin Core Standalone (Done)
- [x] **2.1 `PhpRuntime.kt`:** Runner CGI `libphp.so` (anti-SIGSYS Android 16, dukungan penuh session/cookie/redirect) + runner CLI **`php nu`**.
- [x] **2.2 `ProjectManager.kt`:** Multi-project manager (`filesDir/projects/`), ekstrak instan `nuphp_starter.zip`, auto-tulis `.env` `DB_DRIVER=sqlite`, & Export ZIP via Android SAF.
- [x] **2.3 `NuHttpServerService.kt` & `BootReceiver.kt`:** Foreground Service (`specialUse`) + `WakeLock`/`WifiLock`, static file server, **Front-Controller Rewrite** otomatis ke `index.php` (pengganti `.htaccess`), & route `/_admin/db`, `/_admin/ws`, `/_api/*`.
- [x] **2.4 `DatabaseManager.kt` & `WebSocketHub.kt`:** SQLite DB Manager + Adminer UI (`/_admin/db`) & Native RFC 6455 WebSocket Server (`ws://IP:8080/ws/<room>`).

## Phase 3: UI Modern Play-Store Ready (Done)
- [x] **3.1 4 Menu Home (`MainActivity.kt`):** Home (Laragon/XAMPP-style control panel + 3 baris modul ringkas + 4 tombol pill `Web`/`Auth`/`DB`/`WS`), Projects (`+ New Project` pilihan NuPHP / Native PHP, `Import ZIP` untuk Laravel/CodeIgniter 4/WordPress, `Export ZIP`, & auto-detect badge framework), Code & CLI (`php nu`/`artisan`/`spark` + In-App Code Editor), & Settings; dilengkapi `WindowInsetsCompat` anti-overlap status bar & gesture bar (`v1.0.2–v1.0.3`).
- [x] **3.2 Multi-Framework Auto-Detect (`v1.0.3`):** Auto-detect web root (`public/index.php` untuk Laravel & CodeIgniter 4 vs root `index.php` untuk NuPHP & Native PHP) + auto-detect SQLite DB (`core/database/database.sqlite`, `database/database.sqlite`, `writable/database.sqlite`, `wp-content/database/.ht.sqlite`, `database.sqlite`).
- [x] **3.3 1-Klik Installer WordPress + Official SQLite (`v1.1.0`):** Download on-demand dari `wordpress.org/latest.zip` + plugin resmi `sqlite-database-integration` (0 byte nambah APK!), auto-konfigurasi `wp-content/db.php` & `wp-config.php` dengan salt unik.
- [x] **3.3B Cyber-Neon Home UI Polish (`photo_6600`):** Logo ribbon N 3D, kapsul status `RUNNING`/`STOPPED` bercahaya, kartu chamfer 4 sudut dengan corner accent & ambient glow, rak server 3D perspektif, kubus 3D isometrik proyek, tombol kapsul `⇄ Switch`, baris URL + `Tap to copy` sebaris, tombol hero heksagonal ujung runcing `Stop Server`/`Start Server`, 4 quick pills chamfer, baris Services dengan tombol ber-ikon (`Open`/`Admin`/`Test`), dan bottom cyber dock dengan ikon kubus 3D & `</>`.

- [x] **3.7 Multi-Framework via php-cgi (`v1.1.1`):** Akar masalah WordPress: workflow hanya membundel `libphp.so` (CLI), `libphpcgi.so` belum ikut → header/cookie/redirect hilang. Kini CI membundel php-cgi 8.3 (ext: intl, sodium, ftp, gd, pdo_sqlite, dll). Hasil uji harness Termux (php-cgi 8.3.37 asli): WordPress ✅ (login+dashboard), Laravel 13 ✅ (session/cookie), CodeIgniter 4 ✅, CakePHP 5 ✅, Symfony ✅, Slim ✅, Yii 2 ✅ (captcha `/contact` butuh GD+FreeType), Laminas ✅, Flight ✅, NuPHP starter ✅. Auto-detect badge: Symfony/Slim/CakePHP/Yii 2/Laminas/Flight.

- [x] **3.8 Tab CLI layar penuh (`v1.1.2`):** Tab dock baru "CLI" (Home · Projects · Code · CLI · Settings) berisi terminal layar penuh: output streaming + warna ANSI, stdin interaktif, Ctrl+C, riwayat (↑/↓), Tab-completion, built-in `ls/cd/cat/mkdir/touch/rm/pwd/echo/clear/history/help` (dikunci di folder project), plus `php`, `nu`, `artisan`, `spark`, `composer.phar`. Sesi bertahan saat pindah tab/rotasi; dock disembunyikan saat keyboard tampil. Kartu CLI lama di tab Code dihapus. *Belum diuji di HP.*

- [x] **3.9 Settings dipecah (`v1.1.3`):** Tab Settings kini punya sub-tab terpisah: **Server** (port, auto-start, WakeLock), **PHP** (versi CLI, status php-cgi, daftar ekstensi; dicek otomatis saat dibuka), dan **Log** (layar penuh ala terminal, auto-scroll, Salin/Clear). *Belum diuji di HP.*

- [ ] **3.4 Studio ala VS Code (`feat/code-editor`):** Explorer (buat/rename/hapus), tab + highlighting Ace offline, cari se-project, panel `php nu`/`artisan`/`spark`, tombol Preview. *Kode selesai, belum di-build & diuji di HP.*

- [ ] **3.5 Polesan UI Studio:**
  - [ ] Toolbar ikon satu baris + menu `⋮`
  - [ ] Explorer geser kiri dengan label warna per jenis file
  - [ ] Status bar (posisi kursor, bahasa, status simpan, server)
  - [ ] Tombol panah di baris simbol
  - [ ] Tab dengan tombol tutup lebih besar
  - [ ] Tema terang (menyusul)

- [ ] **3.6 Pengamanan server (wajib sebelum rilis):** `/_admin` & `/_api` hanya loopback + cek Host/Origin tanpa CORS; blokir file tersembunyi & database setelah normalisasi path. *Perlu diuji di HP; merge ke `main` setelah lolos.*

## Phase 4: Verifikasi Perangkat & Rilis Google Play Store
- [ ] **4.1 Uji Live di Android 16 (OPPO):** Buat project NuPHP baru → buka `http://127.0.0.1:8080/` → verifikasi routing `Routes.php`, Eloquent SQLite CRUD, CLI `php nu`, DB Manager, dan WebSocket.
- [ ] **4.2 Aset & Kepatuhan Play Console:** Icon 512×512 (`playstore-assets/icon-512.png` ✅), Feature Graphic 1024×500 ✅, 5 screenshot ✅, Privacy Policy URL (`https://nufat.id/nuphp-serve/privacy/`) ✅, deklarasi Foreground Service `specialUse` ✅, workflow auto-upload `.github/workflows/release-playstore.yml` (`internal`/`alpha`/`beta`/`production`) ✅. *Sisa: upload `.aab` pertama manual ke track Internal Testing di Play Console, lalu pasang secret `PLAY_STORE_SERVICE_ACCOUNT_JSON` untuk rilis otomatis berikutnya.*

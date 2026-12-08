# Google Play Store Listing & Compliance — NuPHP Serve (`id.nufat.nuphpserve`)

## 1. URL Penting (Live di nufat.id)
- **Website URL:** `https://nufat.id/nuphp-serve/`
- **Privacy Policy URL:** `https://nufat.id/nuphp-serve/privacy/`
- **Data Deletion URL:** `https://nufat.id/nuphp-serve/delete-data/`
- **Developer Email:** `nufateltijany@gmail.com`

---

## 2. Aset Grafis (Siap Upload)
| Aset | Lokasi File | Dimensi | Status |
|---|---|---|---|
| App Icon | `playstore-assets/icon-512.png` | 512 × 512 PNG | Siap |
| Feature Graphic | `playstore-assets/feature-graphic-1024x500.png` | 1024 × 500 PNG | Siap |
| Screenshot 1 (Home) | `playstore-assets/screenshots/01-home-server.png` | 1080 × 1920 PNG (9:16) | Siap |
| Screenshot 2 (Projects) | `playstore-assets/screenshots/02-multi-projects.png` | 1080 × 1920 PNG (9:16) | Siap |
| Screenshot 3 (Code & CLI) | `playstore-assets/screenshots/03-code-cli.png` | 1080 × 1920 PNG (9:16) | Siap |
| Screenshot 4 (Editor) | `playstore-assets/screenshots/04-code-editor.png` | 1080 × 1920 PNG (9:16) | Siap |
| Screenshot 5 (Settings) | `playstore-assets/screenshots/05-server-settings.png` | 1080 × 1920 PNG (9:16) | Siap |

---

## 3. Store Listing — Bahasa Indonesia (`id`)

**App Name (maks 30 karakter):**
`NuPHP Serve: PHP 8.3 Server` *(27 karakter)*

**Short Description (maks 80 karakter):**
`Webserver PHP 8.3 lokal, SQLite & WebSocket di Android. Tanpa root, tanpa iklan.` *(80 karakter)*

**Full Description (maks 4000 karakter):**
```text
NuPHP Serve adalah aplikasi webserver pengembangan lokal standalone untuk Android yang menghadirkan PHP 8.3 (CLI & CGI), SQLite 3 DB Manager, WebSocket Server, Code Editor, dan Terminal CLI langsung di ponsel Anda — tanpa root, tanpa konfigurasi rumit, dan 100% bebas iklan.

FITUR UTAMA:
• PHP 8.3 Runtime Lengkap (CLI & CGI): Mendukung penuh session, cookie, redirect, PDO SQLite, GD, Sodium, Intl, dan ekstensi populer lainnya.
• Dukungan Multi-Framework Otomatis: Deteksi otomatis web root, routing front-controller (pengganti .htaccess), dan database SQLite untuk NuPHP, Native PHP, WordPress (installer 1-klik + plugin resmi SQLite), Laravel, CodeIgniter 4, Symfony, Slim, CakePHP, Yii 2, Laminas, dan Flight.
• SQLite 3 DB Manager Bawaan: Kelola tabel, jalankan kueri SQL, dan inspeksi data proyek langsung lewat browser melalui panel admin lokal.
• WebSocket Server Native (RFC 6455): Uji aplikasi real-time langsung di jaringan lokal atau localhost.
• Multi-Project Manager + Import/Export ZIP: Buat proyek starter NuPHP atau Native PHP secara instan, impor proyek dari ZIP, dan ekspor kapan saja melalui Android Storage Access Framework (SAF).
• Code Editor & Terminal CLI: Edit berkas PHP/.env langsung di dalam aplikasi dengan syntax highlighting, bar simbol cepat, serta jalankan perintah php, nu, artisan, spark, atau composer.phar.
• Kontrol Server Lengkap: Atur port kustom (default 8080), aktifkan WakeLock agar server stabil saat layar mati, opsi Auto-Start saat perangkat menyala, dan pantau live logs.

PRIVASI & KEAMANAN:
• 100% lokal di perangkat Anda — tidak memerlukan akun, tidak ada pelacakan, tidak ada analitik pihak ketiga, dan tidak ada iklan.
• Server berjalan sebagai Foreground Service dengan notifikasi persisten dan tombol Stop cepat sehingga Anda selalu memegang kendali penuh.
```

---

## 4. Store Listing — English (`en-US`)

**App Name (max 30 chars):**
`NuPHP Serve: PHP 8.3 Server` *(27 chars)*

**Short Description (max 80 chars):**
`Local PHP 8.3, SQLite & WebSocket dev server on Android. No root, no ads.` *(73 chars)*

**Full Description (max 4000 chars):**
```text
NuPHP Serve is a standalone local development server for Android featuring PHP 8.3 (CLI & CGI), a built-in SQLite 3 DB Manager, a native WebSocket server, an in-app code editor, and a CLI runner — no root required, no complex setup, and 100% ad-free.

KEY FEATURES:
• Full PHP 8.3 Runtime (CLI & CGI): Complete support for sessions, cookies, redirects, PDO SQLite, GD, Sodium, Intl, and more.
• Multi-Framework Auto-Detection: Automatic web root detection, front-controller URL rewriting, and SQLite database discovery for NuPHP, Native PHP, WordPress (1-click installer with official SQLite integration), Laravel, CodeIgniter 4, Symfony, Slim, CakePHP, Yii 2, Laminas, and Flight.
• Built-in SQLite 3 DB Manager: Browse tables, run SQL queries, and inspect databases directly from your local browser.
• Native WebSocket Server (RFC 6455): Test real-time web apps over localhost or your local Wi-Fi network.
• Multi-Project Manager & ZIP Import/Export: Spin up NuPHP or Native PHP starter projects instantly, or import/export existing projects via Android Storage Access Framework (SAF).
• In-App Code Editor & CLI: Edit PHP and .env files with syntax highlighting and a quick symbol bar, plus run php, nu, artisan, spark, or composer.phar commands.
• Full Server Control: Customize port (default 8080), toggle WakeLock to keep the server responsive, optional Auto-Start on boot, and inspect live server logs.

PRIVACY FIRST:
• Runs 100% locally on your device — no account required, no ads, and zero third-party analytics or trackers.
• Runs as a user-initiated Foreground Service with a persistent notification and instant Stop control.
```

---

## 5. Deklarasi Play Console

### A. Data Safety Form
- **Does your app collect or share any of the required user data types?** → **No**
- **Is all of the user data collected by your app encrypted in transit?** → *(Tidak berlaku / No data collected)*
- **Privacy Policy URL:** `https://nufat.id/nuphp-serve/privacy/`

### B. Foreground Service Permission (`FOREGROUND_SERVICE_SPECIAL_USE`)
**Use case description (copy-paste ke Play Console):**
> NuPHP Serve is a local developer tool that runs a user-initiated local HTTP (PHP 8.3), SQLite database admin, and WebSocket development server on the device. When the user taps "Start Server", the app starts a `specialUse` foreground service (`NuHttpServerService`) with a persistent notification displaying the active local server URL/port and an immediate "Stop" action. This foreground service is strictly required so the local development server remains reachable while the developer switches to a mobile browser or another app to test their local web application, and stops immediately when the user taps "Stop Server".

### C. Kategori & Rating
- **App Category:** Tools (atau Productivity / Developer Tools → di Play Console pilih **Tools**)
- **Contains Ads:** No
- **Target Audience:** 13+ / 18+ (Developer utility, not directed at children)

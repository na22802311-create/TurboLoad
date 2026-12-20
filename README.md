# TurboLoad — Advanced Android Download Manager
Download Faster. Download Smarter.

Package: `com.turboload.manager` · Android 8.0+ (minSdk 26) · Kotlin, Jetpack Compose, Room, OkHttp, WorkManager

## Fitur
- **Mesin unduh:** segmentasi multi-koneksi (HTTP Range), lanjutkan unduhan, coba ulang otomatis, checksum, antrean, batas unduhan bersamaan, kebijakan jaringan (Wi-Fi saja), jadwal.
- **Integrasi browser (gaya IDM):** tangkap tautan dari browser lain lewat Bagikan, pilih teks lalu "Unduh dengan TurboLoad", atau tautan file (VIEW). Ada dialog konfirmasi dan pengaturan "selalu gunakan TurboLoad".
  Chrome, Brave, Opera, Firefox, Edge, dan Samsung Internet memakai pengunduh bawaan dan Android tidak menyediakan cara resmi untuk mencegatnya. Gunakan Bagikan atau salin tautan.
- **Browser internal + AdBlock:** blokir iklan, pelacak, dan domain berbahaya, pop-up, dan elemen iklan (kosmetik). Daftar filter: EasyList, EasyPrivacy, AdGuard DNS, Peter Lowe, URLhaus, plus daftar dan aturan sendiri, serta aturan per situs.
  Berjalan hanya di browser internal: tanpa VPN, tanpa intersepsi HTTPS, tanpa Accessibility Service, tanpa riwayat penjelajahan dikirim ke server mana pun. Tidak memengaruhi browser atau aplikasi lain.
- **Notifikasi per unduhan:** nama, persen, kecepatan, ETA, Jeda/Lanjut/Batal.
- **Cadangan:** ekspor dan impor daftar unduhan serta konfigurasi (password dan cookie tidak diekspor).
- **Pembaruan aplikasi:** cek rilis resmi di GitHub, unduh hanya setelah kamu setuju, verifikasi SHA-256 dan sertifikat penandatangan, lalu pasang lewat Package Installer tanpa uninstall.

## Unduh dan pasang
APK bertanda tangan ada di halaman **Releases** repo ini (`TurboLoad-vX.Y.Z.apk` dan file `.sha256`).
Build `dev-N` (prarilis) ditandatangani kunci debug sementara dan hanya untuk uji coba. Jangan dipasang di atas versi rilis, karena tanda tangannya berbeda.

## Build lokal
1. Buka di **Android Studio** (Koala 2024.1+, JDK 17), tunggu Gradle sync.
2. Uji: `./gradlew :app:testDebugUnitTest`
3. APK debug: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/TurboLoad.apk`.
   `assembleRelease` tanpa keystore jatuh ke kunci debug (hanya untuk uji, bukan produksi).

## Rilis (GitHub Actions)
- Push ke `main` menjalankan **Build (dev)**: uji unit, build, lalu prarilis `dev-N`.
- Tag `v*` menjalankan **Release**: build bertanda tangan, lalu mengunggah APK dan `.sha256` ke Release.
  Workflow menolak rilis jika: secret kurang, tag ≠ `v<versionName>`, `versionCode` tidak naik, atau APK bertanda kunci debug.
- Secrets repo (jangan simpan keystore atau password di kode): `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Langkah rilis baru: naikkan `versionCode` dan `versionName` di `app/build.gradle.kts`, push, lalu buat Release dengan tag `v<versionName>`.
- Pembaruan di aplikasi membaca `releases/latest` tanpa login, jadi repo harus **public**.

## Struktur
- `data/` Room (`turboload_database`), `DownloadEngine`, `DownloadManager`, `Storage` (SAF + folder bawaan), `Crypto` (Keystore).
- `domain/` kategori, format, `AddDownloadUseCase` (validasi URL, deteksi duplikat).
- `service/` foreground service + notifikasi, WorkManager untuk jadwal.
- `update/` pengecek rilis GitHub, pengunduh, verifikasi, dan pemasang APK.
- `adblock/` mesin filter (Kotlin murni, ada unit test), daftar filter, kebijakan pemblokiran.
- `ui/` Compose Material 3: Beranda, Unduhan, Browser, Berkas, Pengaturan, AdBlock, Riwayat Pembaruan.

## Belum ada
FTP, unduh via QR Code, deteksi media berbasis manifest (HLS/DASH). Filter AdBlock yang dilewati: regex, `$csp`, `$redirect`, `$popup`, scriptlet, dan selector yang diperluas.

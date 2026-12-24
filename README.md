# TurboLoad — Advanced Android Download Manager
Download Faster. Download Smarter.

Package: `com.turboload.manager` · Android 8.0+ (minSdk 26) · Kotlin, Jetpack Compose, Room, OkHttp, WorkManager

## Fitur
- **Mesin unduh:** segmentasi multi-koneksi (HTTP Range), lanjutkan unduhan, coba ulang otomatis, checksum, antrean, batas unduhan bersamaan, kebijakan jaringan (Wi-Fi saja), jadwal.
- **Integrasi browser:** tangkap tautan dari browser lain lewat Bagikan, pilih teks lalu "Unduh dengan TurboLoad", atau tautan file (VIEW). Ada dialog konfirmasi dan pengaturan "selalu gunakan TurboLoad".
  Chrome, Brave, Opera, Firefox, Edge, dan Samsung Internet memakai pengunduh bawaan dan Android tidak menyediakan cara resmi untuk mencegatnya. Gunakan Bagikan atau salin tautan.
- **Browser internal + AdBlock:** blokir iklan, pelacak, dan domain berbahaya, pop-up, dan elemen iklan (kosmetik). Daftar filter: EasyList, EasyPrivacy, AdGuard DNS, Peter Lowe, URLhaus, plus daftar dan aturan sendiri, serta aturan per situs.
  Berjalan hanya di browser internal: tanpa VPN, tanpa intersepsi HTTPS, tanpa Accessibility Service, tanpa riwayat penjelajahan dikirim ke server mana pun. Tidak memengaruhi browser atau aplikasi lain.
- **Refresh Link:** unduhan Gagal atau Dijeda punya tombol rantai-panah untuk membuka Browser di halaman sumbernya; link baru yang ditangkap diverifikasi (ukuran, Range, ETag, nama/jalur/domain) lalu mengganti link lama dan melanjutkan dari byte terakhir tanpa tugas baru.
- **Satu notifikasi:** satu unduhan aktif menampilkan nama, persen, kecepatan, ETA, Jeda/Batal; beberapa unduhan menampilkan ringkasan dan Jeda semua.
- **Cadangan:** ekspor dan impor daftar unduhan serta konfigurasi (password dan cookie tidak diekspor).
- **15 bahasa:** English, Indonesia, العربية, 中文 (简体/繁體), 日本語, 한국어, Español, Français, Русский, हिन्दी, ไทย, Tiếng Việt, Türkçe, اردو. Pengaturan > Umum > Bahasa; berlaku langsung tanpa restart, mendukung RTL (Arab, Urdu). Teks ada di `res/values-*/strings.xml`; `StringsTest` memastikan semua bahasa lengkap.
- **Pembaruan aplikasi:** cek rilis resmi di GitHub, unduh hanya setelah kamu setuju, verifikasi SHA-256 dan sertifikat penandatangan, lalu pasang lewat Package Installer tanpa uninstall.

## Unduh dan pasang
APK bertanda tangan ada di halaman **Releases** repo ini (`TurboLoad-vX.Y.Z.apk` dan file `.sha256`).
Build `dev-N` (prarilis) ditandatangani kunci debug sementara dan hanya untuk uji coba. Jangan dipasang di atas versi rilis, karena tanda tangannya berbeda.

## Struktur
- `data/` Room (`turboload_database`), `DownloadEngine`, `DownloadManager`, `Storage` (SAF + folder bawaan), `Crypto` (Keystore).
- `domain/` kategori, format, `AddDownloadUseCase` (validasi URL, deteksi duplikat).
- `service/` foreground service + notifikasi, WorkManager untuk jadwal.
- `update/` pengecek rilis GitHub, pengunduh, verifikasi, dan pemasang APK.
- `adblock/` mesin filter (Kotlin murni, ada unit test), daftar filter, kebijakan pemblokiran.
- `ui/` Compose Material 3: Beranda, Unduhan, Browser, Berkas, Pengaturan, AdBlock, Riwayat Pembaruan.

## Belum ada
FTP, unduh via QR Code, deteksi media berbasis manifest (HLS/DASH). Filter AdBlock yang dilewati: regex, `$csp`, `$redirect`, `$popup`, scriptlet, dan selector yang diperluas.

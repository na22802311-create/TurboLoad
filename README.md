# TurboLoad — Advanced Android Download Manager
Download Faster. Download Smarter.

Package: `com.turboload.manager` · Versi 1.0.0 · Developer: TurboLoad Team

## Build APK
1. Buka folder ini di **Android Studio** (Koala 2024.1 atau lebih baru, JDK 17). Tunggu Gradle sync.
2. Terminal: `./gradlew assembleDebug` (atau Build > Build APK).
3. Hasil: `app/build/outputs/apk/debug/TurboLoad.apk`. `assembleRelease` memakai kunci debug (bukan untuk Play Store).

## Struktur
- `data/` Room (`turboload_database`), `DownloadEngine` (probe, segmentasi, Range, work-stealing, retry, checksum),
  `DownloadManager` (antrean, batas bersamaan, kebijakan jaringan), `Storage` (SAF + folder bawaan), `Crypto` (Keystore).
- `domain/` kategori, format, `AddDownloadUseCase` (validasi URL, deteksi duplikat).
- `service/` foreground service + notifikasi, WorkManager untuk jadwal.
- `ui/` Compose Material 3: Splash, Onboarding, Beranda, Unduhan, Browser, Berkas, Pengaturan (+ Tentang).

## Belum ada di 1.0.0
FTP, unduh via QR Code, deteksi media berbasis manifest (HLS/DASH). Lihat catatan di balasan.

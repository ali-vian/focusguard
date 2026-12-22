# FocusGuard (v1.0) — Android Self-Control App

Implementasi Android Native (Kotlin + Jetpack Compose) sesuai [prd_focusguard_v1_0.md](prd_focusguard_v1_0.md).  
Aplikasi berjalan **100% lokal tanpa izin `INTERNET`**, dirancang untuk *sideload* / `adb install`, dan dapat di-*build* melalui CLI Gradle tanpa Android Studio.

---

## Ringkasan Modul

| Modul | Implementasi | File Utama |
| :--- | :--- | :--- |
| **F1 — Hard Screen Time Limit** | Pemantauan `UsageEvents` (`UsageStatsManager`), *overlay* penuh `SYSTEM_ALERT_WINDOW` tanpa tombol *snooze*/tambah waktu, reset harian (`AlarmManager` + fallback `WorkManager` + deteksi ganti hari), dan *cooldown* konfirmasi sebelum melonggarkan/menghapus kuota. | `ScreenTimeMonitorService.kt`, `BlockOverlayManager.kt`, `UsageStatsHelper.kt`, `DailyResetScheduler.kt` |
| **F2 — Keyword Blocker (2 Lapis)** | **Utama:** `InputMethodService` kustom ringan (QWERTY + `?123` + *globe picker*, bebas filter di kolom sandi, opsional khusus browser/search). **Cadangan:** `AccessibilityService` di paket browser/Google (menangkap *paste*, *autocomplete*, dan *voice search*). Kata kunci terenkripsi Android Keystore AES-256-GCM (atau mode hash SHA-256 khusus *exact match*). | `FocusGuardImeService.kt`, `KeywordMatcher.kt`, `CryptoUtils.kt` |
| **F3 — Private DNS Access Guard** | Detektor multi-sinyal di paket Settings (AOSP & OEM) dengan *cooldown* anti-*loop* dan *redirect* `GLOBAL_ACTION_HOME`. Menghindari *false positive* di Wi-Fi, Bluetooth, Baterai, maupun daftar induk *Network & internet*. | `PrivateDnsDetector.kt`, `FocusGuardAccessibilityService.kt` |
| **F4 — Dashboard Status & Log** | UI Jetpack Compose Material 3 dengan 4 tab (*Status*, *Kuota*, *Keyword*, *DNS/Log*), pintasan langsung ke pengaturan izin, serta log lokal ringan (tanpa menyimpan isi ketikan penuh) yang juga dikirim ke `logcat` tag `FocusGuard`. | `DashboardScreen.kt`, `ScreenTimeScreen.kt`, `KeywordsScreen.kt`, `DnsAndLogsScreen.kt` |

---

## Build APK via GitHub Actions (Tanpa Install SDK di PC)

Workflow otomatis sudah tersedia di [.github/workflows/build.yml](.github/workflows/build.yml).

1. Buat repository **privat** di GitHub (kosong, tanpa README).
2. Inisialisasi & push folder ini:
   ```powershell
   git init
   git add .
   git commit -m "FocusGuard v1.0 initial commit"
   git branch -M main
   git remote add origin https://github.com/<USERNAME>/<REPO>.git
   git push -u origin main
   ```
3. Buka tab **Actions** di GitHub → klik run **Build FocusGuard Debug APK**.
4. Setelah hijau, download artifact **`FocusGuard-debug-apk`**, ekstrak `app-debug.apk`, kirim ke HP, lalu install (izinkan *Install unknown apps*).

---

## Prasyarat Build CLI (Windows — Tanpa Android Studio)

Saat proyek dibuat, JDK & Android SDK belum terpasang di mesin ini. Untuk membangun APK:

1. **Install JDK 17** (mis. Eclipse Temurin 17):
   ```powershell
   winget install EclipseAdoptium.Temurin.17.JDK
   ```
2. **Install Android Command-Line Tools** & ekstrak ke `C:\Android\cmdline-tools\latest\`.
3. **Install komponen SDK (API 34)**:
   ```powershell
   setx ANDROID_HOME "C:\Android"
   C:\Android\cmdline-tools\latest\bin\sdkmanager.bat --licenses
   C:\Android\cmdline-tools\latest\bin\sdkmanager.bat "platform-tools" "platforms;android-34" "build-tools;34.0.0"
   ```
4. **Siapkan Gradle Wrapper (`gradle-wrapper.jar`)**:
   - Jika memakai Gradle CLI sementara (`winget install Gradle.Gradle`), jalankan sekali di root proyek:
     ```powershell
     gradle wrapper --gradle-version 8.7
     ```
5. **Build APK Debug & Jalankan Unit Test**:
   ```powershell
   .\gradlew.bat testDebugUnitTest assembleDebug
   ```
   Output APK: `app\build\outputs\apk\debug\app-debug.apk`
6. **Install ke HP & Pantau Log**:
   ```powershell
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   adb logcat -s FocusGuard
   ```

---

## Aktivasi Izin Pertama Kali di HP

Buka tab **Status** di FocusGuard dan aktifkan secara berurutan:
1. **Usage Access** (wajib untuk F1)
2. **Display Over Other Apps** (wajib untuk F1 overlay blokir & banner F2/F3)
3. **Accessibility Service → FocusGuard Guard** (wajib untuk F3 & F2 cadangan)
4. **Default Keyboard → FocusGuard Keyboard** (opsional, disarankan untuk F2 lapisan utama)
5. **Baterai → Unrestricted / Tidak Dibatasi** (disarankan agar OEM seperti MIUI/HyperOS/One UI tidak mematikan layanan di latar belakang)

---

## Catatan Keamanan & Privasi

- Tidak ada deklarasi `android.permission.INTERNET` di `AndroidManifest.xml`.
- Isi teks pencarian atau ketikan penuh **tidak pernah** disimpan ke Room DB maupun dicetak ke `logcat`.
- Kolom sandi (`password`) otomatis dilewati oleh `FocusGuardImeService`.

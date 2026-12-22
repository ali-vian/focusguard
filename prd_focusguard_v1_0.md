# PRD (Product Requirements Document) — FocusGuard (v1.0)

- **Versi:** 1.0 (MVP Lengkap — HP Pribadi)
- **Target Pengguna:** Pengguna tunggal (HP Android pribadi untuk *self-control*)
- **Platform & Distribusi:** Android Native (Kotlin), *sideload* / `adb install`
- **Lingkungan Build:** CLI / Gradle + editor ringan (bisa tanpa Android Studio)

---

## 1. Ringkasan Produk & Tujuan

Membangun satu aplikasi *self-control* lokal untuk membantu menjaga fokus harian di HP sendiri dengan tiga lapisan pembatasan sekaligus:
1. **Batas *screen time* keras** (tanpa tombol geser/*snooze* waktu).
2. **Pemblokiran *keyword* pencarian** di browser/Google (termasuk input lewat keyboard atau layar pencarian).
3. **Pembatasan akses ke menu *Private DNS*** di Pengaturan.

**Non-goal (di luar cakupan v1):**
- *Hard lock* OS setara MDM / Device Owner (tanpa *factory reset* / *provisioning*).
- Kepatuhan publikasi Google Play Store.
- Pengiriman data ketikan, riwayat browsing, atau statistik layar ke server mana pun.

---

## 2. Ruang Lingkup Fitur (3 Modul Inti)

### F1 — Hard Screen Time Limit (Tanpa Geser Waktu)
- Memantau durasi aktif aplikasi target per hari menggunakan **`UsageStatsManager`**.
- Pengguna menetapkan kuota harian per aplikasi (mis. media sosial/video) dan jam *reset* (default pukul 00.00).
- Saat kuota habis, tampilkan **`SYSTEM_ALERT_WINDOW` *block screen*** penuh yang menutup akses ke aplikasi target **tanpa tombol tambah/geser waktu** (hanya tombol kembali ke *home*).
- Kuota dan daftar aplikasi terkunci hanya bisa diubah di luar jam aktif atau setelah melewati *cooldown* konfirmasi (bukan lewat *pop-up* saat kuota habis).

### F2 — Keyword Blocker (Browser & Pencarian Google)
Karena di Android tidak ada satu API tunggal yang bisa membaca *query* HTTPS/QUIC browser secara sempurna, modul ini dirancang dengan **pendekatan dua lapis**:
- **Lapisan Utama — `InputMethodService` (Keyboard Kustom Ringan):** menyaring/memblokir kata kunci terlarang sebelum dikirim saat pengguna mengetik di *address bar* atau kolom pencarian browser/Google.
- **Lapisan Tambahan — `AccessibilityService` (Opsional):** mendeteksi teks *query* yang muncul di kotak pencarian browser (`com.android.chrome` dkk.) atau aplikasi Google untuk menutup/mengalihkan layar jika kata kunci masuk lewat *paste*, *autocomplete*, atau *voice search*.
- Daftar *keyword* disimpan **100% lokal** (terenkripsi/hash sederhana opsional) dan mendukung *exact match* atau *contains*.

### F3 — Private DNS Access Guard
- Menggunakan **`AccessibilityService`** untuk memantau *event* `TYPE_WINDOW_STATE_CHANGED` dan `TYPE_WINDOW_CONTENT_CHANGED` pada paket Settings sistem (`com.android.settings` dan varian OEM).
- Mendeteksi indikator layar *Private DNS* (teks multi-bahasa seperti `"Private DNS"` / `"DNS pribadi"` dan *node* terkait).
- Saat terdeteksi, panggil `performGlobalAction(GLOBAL_ACTION_HOME)` atau tampilkan *overlay* blokir singkat disertai *cooldown* agar tidak memicu *loop*.

### F4 — Dashboard Status & Kontrol Minimal
- Menampilkan status aktif/nonaktif untuk ketiga izin inti: **Usage Access**, **Display Over Other Apps**, **Accessibility Service**, dan (jika dipakai) **Default Keyboard**.
- Pintasan langsung ke halaman pengaturan masing-masing izin.
- Log lokal ringan (*timestamp*, modul pemicu, dan nama paket—tanpa menyimpan isi ketikan penuh) untuk *debugging* via UI atau `adb logcat`.

---

## 3. Arsitektur & Tech Stack

| Lapisan | Teknologi | Peran |
| :--- | :--- | :--- |
| **Bahasa & UI** | **Kotlin + Jetpack Compose** | Logika inti, *dashboard* status, konfigurasi kuota & *keyword*, serta *block screen*. |
| **Screen Time (F1)** | **`UsageStatsManager` + `SYSTEM_ALERT_WINDOW` + `WorkManager`/`AlarmManager`** | Hitung durasi harian, tampilkan layar blokir keras, dan *reset* kuota harian. |
| **Keyword Blocker (F2)** | **`InputMethodService`** (+ opsional **`AccessibilityService`**) | Menyaring kata kunci saat mengetik dan menahan *query* terlarang di browser/Google. |
| **Private DNS Guard (F3)** | **`AccessibilityService`** | Mendeteksi & menutup halaman *Settings → Network & internet → Private DNS*. |
| **Penyimpanan Lokal** | **Room DB + DataStore** | Kuota harian, sisa waktu, *blacklist keyword*, daftar pola label DNS, dan *cooldown*. |
| **Build & Debug** | **Gradle CLI + JDK + Android Command-Line Tools + `adb`** | Bisa di-*build* dan di-*install* tanpa Android Studio. |

---

## 4. Batasan OS, Keamanan & Privasi

- **Sifat *self-control*:** di HP pribadi tanpa *Device Owner*, layanan tetap bisa dimatikan melalui menu Aksesibilitas, *Safe Mode*, *force stop*, atau ADB. Tujuannya adalah menambah friksi agar tidak bertindak impulsif, bukan keamanan *zero-trust*.
- **Privasi lokal:** tidak ada akses internet wajib (`INTERNET` permission tidak diperlukan di v1). Semua evaluasi *keyword*, *screen time*, dan *event* layar terjadi di perangkat.
- **Perbedaan OEM:** nama paket/label *Settings* dan perilaku manajemen baterai latar belakang berbeda antar-merek (AOSP/Pixel, Samsung One UI, Xiaomi HyperOS/MIUI).

---

## 5. Kriteria Penerimaan (Acceptance Criteria)

- [ ] **F1 (Screen Time):** aplikasi target yang kuotanya habis langsung tertutup oleh *block screen* tanpa opsi *snooze*/geser waktu, dan kembali terbuka setelah jam *reset*.
- [ ] **F2 (Keyword Blocker):** mengetik kata kunci terlarang di browser/Google tertahan oleh keyboard kustom atau memicu pengalihan layar tanpa mengganggu pengetikan normal di luar daftar *blacklist*.
- [ ] **F3 (Private DNS Guard):** membuka *Settings → Network & internet → Private DNS* memicu *redirect* ke *home* / *overlay* tanpa memblokir menu Settings lain (Wi-Fi, Bluetooth, Baterai).
- [ ] **Stabilitas:** ketiga layanan berjalan bersamaan tanpa *loop* *overlay*, *crash*, atau pengurasan baterai berlebih.
- [ ] **Build CLI:** APK dapat dikompilasi lewat `./gradlew assembleDebug` dan dipasang lewat `adb install`.

---

## 6. Risiko & Mitigasi

| Risiko | Dampak | Mitigasi |
| :--- | :--- | :--- |
| *False positive* di Settings atau aplikasi chat | Mengganggu pemakaian harian | Pisahkan aturan *matching* per konteks paket (Settings vs browser/Google) + *debounce/cooldown*. |
| *Bypass* keyword lewat *paste* / *voice search* | F2 kurang efektif | Kombinasikan `InputMethodService` dengan deteksi teks layar terbatas di paket browser/Google. |
| Layanan dimatikan oleh manajemen baterai OEM | F1–F3 berhenti diam-diam | Tampilkan status izin & *service* di dashboard + atur aplikasi ke *unrestricted battery*. |
| Perubahan label UI akibat *update* OS | Deteksi *Private DNS* meleset | Simpan daftar kata kunci/pola UI di konfigurasi lokal agar mudah ditambah. |

---

## 7. Tahapan Pengembangan (Milestone)

1. **Milestone 1 — Kerangka CLI & Manifest:** struktur proyek Gradle minimal, `AndroidManifest.xml`, serta deklarasi izin (`PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `AccessibilityService`, `InputMethodService`).
2. **Milestone 2 — Modul F1 (Hard Screen Time):** pelacak `UsageStatsManager`, *overlay* blokir tanpa tombol *extend*, dan *reset* harian.
3. **Milestone 3 — Modul F3 (Private DNS Guard):** deteksi layar *Private DNS* di Settings + `GLOBAL_ACTION_HOME` + *cooldown*.
4. **Milestone 4 — Modul F2 (Keyword Blocker):** integrasi *filter keyword* lokal di keyboard/browser + uji penggunaan harian.
# Aplikasi Android RoboVac

Aplikasi HP untuk robot vacuum RoboVac (firmware ESP32). Fitur:

- **Robot**: status, baterai, peta buatan robot, menandai area ruang (seret di peta / Deteksi otomatis), saklar *wajib dibersihkan*, Bersihkan, Bersihkan otomatis, jadwal harian, hentikan.
- **Riwayat**: database semua sesi pembersihan, disimpan di HP (robot sendiri hanya menyimpan 30 sesi terakhir). Ada ringkasan per ruang, filter, **Simpan CSV ke Download**, dan **Bagikan**.
- **Pengaturan**: alamat robot, nama & sandi WiFi robot, pilihan notifikasi.
- **Sambung otomatis** ke WiFi robot dari dalam aplikasi (Android 10+), dan request ke robot dipaksa lewat WiFi itu. Biasanya Android mengabaikan WiFi yang tidak punya internet dan memakai data seluler, sehingga aplikasi biasa sering tidak bisa menjangkau 192.168.4.1.
- **Notifikasi**: ruang selesai (bersih / belum bersih), baterai ≤ 20%, peta selesai.
- **Mode offline**: kalau robot tidak terjangkau, data terakhir tetap tampil.

Android 8.0 ke atas. Tidak memakai library tambahan (Java + WebView).

## Cara jadi APK

### A. Tanpa install apa pun (GitHub Actions)
1. Buat akun / login di github.com, lalu **New repository** (boleh private).
2. **Add file → Upload files**. Seret **isi** folder `RoboVacApp` (termasuk folder `.github`, `app`, `gradle`, dan file-file `.gradle`). Kalau folder `.github` tidak ikut terunggah (folder berawalan titik kadang tersembunyi), buat file `.github/workflows/build-apk.yml` lewat **Add file → Create new file** lalu tempel isinya.
3. Buka tab **Actions**. Workflow **Build APK** berjalan otomatis (±5 menit).
4. Klik run yang sudah hijau, lalu unduh **RoboVac-apk** di bagian *Artifacts* (berupa zip berisi `app-release.apk`).

### B. Android Studio
1. Install Android Studio (Koala atau lebih baru), **Open** folder `RoboVacApp`.
2. Tunggu *Gradle sync* selesai (pertama kali butuh internet).
3. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**. Hasilnya ada di `app/build/outputs/apk/`.
4. Atau colok HP (USB debugging aktif) lalu tekan ▶ Run.

### Pasang di HP
Kirim file APK ke HP (WhatsApp/Drive/kabel), buka, lalu izinkan **Instal aplikasi tidak dikenal**. APK ditandatangani dengan kunci debug, jadi cukup untuk tugas dan demo, tapi tidak untuk Play Store.

## Cara pakai
1. Nyalakan robot. Buka aplikasi, lalu tekan **Sambungkan ke WiFi RoboVac** dan setujui jendela dari Android.
2. Tab **Robot** → **Mulai mapping**. Setelah peta jadi, seret kotak di peta untuk Ruang 1, Ruang 2, dan seterusnya (atau tekan **Deteksi otomatis**).
3. Atur saklar **Wajib** per ruang, lalu tekan **Bersihkan otomatis** atau aktifkan **Jadwal harian**.
4. Tab **Riwayat** untuk database: kapan tiap ruang dibersihkan, durasinya, cakupannya, baterai, dan statusnya.

## Struktur
```
RoboVacApp/
├─ app/src/main/assets/index.html            ← seluruh tampilan aplikasi (HTML/JS)
├─ app/src/main/java/id/robovac/app/MainActivity.java  ← WebView + jembatan "Android" (HTTP via WiFi robot, WiFi, notifikasi, file)
├─ app/src/main/AndroidManifest.xml          ← izin: internet, WiFi, notifikasi
├─ app/src/main/res/                          ← ikon, tema, network_security_config (HTTP lokal)
├─ app/build.gradle, build.gradle, settings.gradle, gradle.properties
└─ .github/workflows/build-apk.yml           ← build APK otomatis di GitHub
```
Ganti tampilan cukup di `index.html`. Nama aplikasi ada di `res/values/strings.xml`, ikonnya di `res/drawable/ic_launcher_foreground.xml`.

## Catatan
- Proyek ini belum di-build di sini, karena server unduhan Android SDK/Gradle diblokir dari tempat saya membuatnya. Kode Java sudah dicek kompilasinya terhadap API Android, dan tampilannya sudah dicoba dengan firmware RoboVac yang disimulasikan. Kalau build gagal, kirimkan pesan error-nya.
- Notifikasi berjalan selama aplikasi terbuka atau masih di latar. Kalau aplikasi ditutup paksa, notifikasi berhenti.


## Perubahan v1.1
- Riwayat: filter **Periode** (hari ini, 7 hari, 30 hari, atau semua), dan **grafik cakupan per hari** (14 hari terakhir, per ruang yang dipilih).
- Riwayat: **Catatan sesi** untuk menulis keterangan pada sesi tertentu. Catatan ikut tersimpan di CSV.
- Peta: ruang diberi tanda status (✓ bersih, ! belum bersih, … sedang dibersihkan).
- Tombol Hentikan dibuat lebar dan diberi jarak dari tombol lain.

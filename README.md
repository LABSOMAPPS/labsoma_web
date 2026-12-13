# Aplikasi Android LABSOMA PPS

Aplikasi Android resmi untuk **Labsoma PPS — Laboratorium Soal-soal Madrasah**.
Aplikasi membuka Labsoma (https://labsomapps.github.io/labsoma_web/) seperti aplikasi HP pada umumnya, ditambah:

- **Ikon & nama aplikasi "LABSOMA PPS"** dan layar pembuka berlogo.
- **Notifikasi** (diperiksa ±15 menit sekali di latar belakang):
  - Sonik: tugas baru untuk Anda, tugas dibuka kembali (perlu diperbaiki), tenggat besok & hari ini.
  - Admin: tugas anggota selesai. Korektor: soal siap dikoreksi.
  - Semua: pengumuman baru, agenda hari ini, agenda 1 jam lagi, agenda besok (sore hari), rapat hari ini.
  - Pengingat tidak dikirim antara pukul 21.00 – 05.30.
  - Mengetuk notifikasi langsung membuka halaman terkait.
- **Tombol Kembali** mundur bertahap: tutup pop-up → tutup menu → halaman sebelumnya → Dashboard.
  Di Dashboard muncul "Tekan sekali lagi untuk keluar".
- **Unggah berkas** (soal, impor Excel) dari HP, **unduhan** tersimpan di folder `Download/Labsoma`,
  dan **cetak** memakai dialog cetak/simpan PDF Android.
- Warna bilah status mengikuti tema terang/gelap Labsoma.

---

## A. Sebelum membangun aplikasi

Pasang dulu 3 berkas web versi terbaru (dikirim bersama proyek ini):

1. **Code.gs** → salin ke Apps Script, simpan, lalu **Deploy › Manage deployments › Edit › Version: New version › Deploy**
   (wajib — notifikasi memakai fungsi baru `getRingkasNotifikasi`).
2. **index.html** dan **input-nilai.html** → unggah ke repo `labsoma_web`, timpa yang lama.

## B. Membangun APK otomatis lewat GitHub (tanpa memasang apa pun di komputer)

1. Buka https://github.com/new → buat repository baru, misalnya **`labsoma-android`**.
   - *Public*: siapa pun bisa mengunduh APK dari halaman Releases (kode ini tidak berisi rahasia).
   - *Private*: hanya Anda yang bisa mengunduh; APK lalu dibagikan lewat WhatsApp/Drive.
2. Di repo baru: **Add file › Upload files** → seret **seluruh isi** folder `LabsomaPPS-Android`
   (termasuk folder `.github`, `app`, `gradle`, dan berkas `gradlew`) → **Commit changes**.
   > Di Mac, folder `.github` tersembunyi. Bila tidak ikut terunggah: **Add file › Create new file**,
   > ketik nama `.github/workflows/bangun-apk.yml`, lalu tempel isi berkas tersebut.
3. **Isi kunci tanda tangan** (sekali saja): **Settings › Secrets and variables › Actions › New repository secret**,
   buat 4 secret sesuai berkas `RAHASIA-kunci-aplikasi.txt`:
   `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
   > Kunci ini membuat setiap versi baru bisa dipasang **menimpa** versi lama. Simpan berkas kuncinya baik-baik
   > dan **jangan** diunggah ke repository.
4. Buka tab **Actions** → pilih **Bangun APK LABSOMA PPS** → **Run workflow**. Tunggu ±5–10 menit sampai centang hijau.
5. Buka **Releases** (kolom kanan halaman repo) → unduh **`LabsomaPPS-1.0.x.apk`**.

Setiap kali ada perubahan yang diunggah ke repo, APK baru dibangun otomatis dengan nomor versi naik.

## C. Memasang di HP Android

1. Buka berkas APK di HP → bila diminta, izinkan **"Pasang aplikasi tak dikenal"** untuk Chrome/File Manager.
2. Bila muncul peringatan Play Protect ("aplikasi tidak dikenal"), pilih **Detail lainnya › Tetap pasang**.
3. Buka **LABSOMA PPS** → **Izinkan** notifikasi → masuk dengan akun Labsoma seperti biasa.
4. Agar notifikasi tidak terlambat, matikan penghemat baterai untuk aplikasi ini:
   **Setelan › Aplikasi › LABSOMA PPS › Baterai › Tidak dibatasi**.
   Di HP Xiaomi/Oppo/Vivo/Realme aktifkan juga **Mulai otomatis (Autostart)**.

> Notifikasi diperiksa ±15 menit sekali (batas minimum Android untuk tugas latar belakang),
> jadi tidak secepat pesan WhatsApp. Saat aplikasi pertama kali dipakai, yang lama tidak dikirim ulang.

## D. Alternatif: Android Studio

Buka folder ini di Android Studio (Ladybug atau lebih baru) → tunggu sinkronisasi Gradle →
**Build › Build App Bundle(s) / APK(s) › Build APK(s)**.
Untuk menandatangani dengan kunci rilis, buat berkas `keystore.properties` di folder utama:

```
KEYSTORE_FILE=labsoma-release.jks
KEYSTORE_PASSWORD=...
KEY_ALIAS=labsoma
KEY_PASSWORD=...
```

## E. Pengaturan

| Yang diubah | Tempatnya |
|---|---|
| Alamat aplikasi web | `app/build.gradle.kts` → `WEB_URL` |
| Nama aplikasi & teks | `app/src/main/res/values/strings.xml` |
| Warna | `app/src/main/res/values/colors.xml` |
| Ikon | `app/src/main/res/mipmap-*` (sumber gambar di folder `gambar/`) |

## F. Susunan kode

| Berkas | Isi |
|---|---|
| `MainActivity.kt` | Tampilan web, tombol kembali, unggah/unduh, cetak, buka halaman dari notifikasi |
| `JembatanWeb.kt` | Fungsi yang dipanggil halaman web (`window.LabsomaAndroid`) |
| `NotifikasiWorker.kt` | Pemeriksaan latar belakang & logika notifikasi |
| `Notifikasi.kt` | Kanal & tampilan notifikasi |
| `ApiKlien.kt` | Pemanggil API Apps Script Labsoma |
| `Penjadwal.kt` | Jadwal pemeriksaan ±15 menit |
| `SimpanBerkas.kt` | Menyimpan unduhan ke `Download/Labsoma` |
| `Penyimpanan.kt` | Sesi & catatan notifikasi di HP |

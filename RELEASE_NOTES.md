# Laci File 1.1 — Release Notes

## English

Laci File — lightweight file manager, no ads, no tracking. A native
Android file manager (about 1.3 MB): two panels, one full screen each,
local files plus FTP/FTPS, Tree/List/Thumbnail views, and one clean
screen with a single hover button.

### What's new in 1.1

- **Tap a file to open it** — "Open with" chooser that can remember your
  chosen app per file type (long-press → Open with to change,
  long-press → Select for multi-selection).
- **Tap a folder** in Tree view to expand/collapse it inline.
- **Slimmer buttons** and panels renamed to **Left panel / Right panel**.
- **Notifications** for actions and transfers: progress, queue,
  completion, and failure in the notification shade.
- **Tree roots separated**: Internal storage, Disk (SD/USB), and FTP,
  each with a distinct icon.
- **SD card / Disk write fix** — if Android blocks direct writing, the app
  asks you to grant access to the disk folder once, then create, rename,
  delete, copy/move, compress, and extract work through that grant.
- **Search in this folder** from a folder's long-press menu, by name or
  wildcard pattern such as `*.pdf*`.
- **Exit confirmation** (Yes/No) when leaving the app.
- **About screen** (Config → About): version, build date:time, developer,
  license, and links to the GitHub repository and Issues.
- Version 1.1 (versionCode 2), signed with the same key as 1.0, so it
  installs as an update over 1.0. See the `VERSION` file for the exact
  build date:time.

### Install

1. Download `laci-file-1.1.apk` from the GitHub Releases page:
   https://github.com/wahyueka31/laci-file/releases
2. Open the APK on your phone and allow installation from your browser or
   file manager if Android asks.
3. Grant "All files access" when the app asks, so it can browse internal
   storage and SD card. For writing to an SD card/disk, the app may also
   ask you to pick the disk folder once (Android requirement).
4. Requires Android 8.0 (API 26) or newer.

### Known limitations

- FTPS data-connection TLS session reuse is best-effort; some strict FTPS
  servers may reject the data connection.
- Active FTP mode will usually fail behind NAT/mobile networks; passive
  mode is the default and recommended.
- Custom SVG hover icons: basic shapes/paths only. PNG works fully.
- Thumbnail view shows type icons for FTP files (no remote thumbnails).
- ZIP browse/extract is for local files; download FTP ZIPs first.
- Folder size in Properties is calculated for local folders only.

### Feedback

Please report bugs and requests through GitHub Issues:
https://github.com/wahyueka31/laci-file/issues

---

## Bahasa Indonesia

Laci File — file manager ringan, tanpa iklan, tanpa pelacakan. File
manager Android native (sekitar 1,3 MB): dua panel yang masing-masing
satu layar penuh, file lokal plus FTP/FTPS, tampilan Tree/List/Thumbnail,
dan satu layar bersih dengan satu hover button.

### Yang baru di 1.1

- **Ketuk file untuk membukanya** — pilihan "Buka dengan" yang bisa
  mengingat aplikasi pilihanmu per tipe file (tahan → Buka dengan untuk
  mengganti, tahan → Pilih untuk multi-select).
- **Ketuk folder** di tampilan Tree untuk expand/collapse isinya langsung.
- **Tombol lebih ramping** dan panel berganti nama jadi **Panel kiri /
  Panel kanan**.
- **Notifikasi** untuk action dan transfer: progres, antrean, selesai,
  dan gagal di notification shade.
- **Root Tree terpisah**: Penyimpanan internal, Disk (SD/USB), dan FTP,
  masing-masing dengan ikon berbeda.
- **Perbaikan tulis SD card / Disk** — bila Android memblokir penulisan
  langsung, aplikasi meminta kamu memberi izin ke folder disk sekali,
  lalu buat, ubah nama, hapus, salin/pindah, kompres, dan ekstrak
  berjalan lewat izin itu.
- **Cari di folder ini** dari menu tahan folder, berdasarkan nama atau
  pola wildcard seperti `*.pdf*`.
- **Konfirmasi keluar** (Ya/Tidak) saat meninggalkan aplikasi.
- **Layar About/Tentang** (Config → Tentang): versi, tanggal:jam build,
  pengembang, lisensi, dan tautan ke repositori GitHub dan Issues.
- Versi 1.1 (versionCode 2), ditandatangani dengan kunci yang sama
  seperti 1.0, jadi bisa dipasang sebagai update di atas 1.0. Lihat file
  `VERSION` untuk tanggal:jam build yang persis.

### Cara pasang

1. Unduh `laci-file-1.1.apk` dari halaman GitHub Releases:
   https://github.com/wahyueka31/laci-file/releases
2. Buka APK-nya di HP dan izinkan instalasi dari browser/file manager bila
   Android meminta.
3. Beri izin "Akses semua file" saat aplikasi meminta, supaya bisa membuka
   penyimpanan internal dan SD card. Untuk menulis ke SD card/disk,
   aplikasi mungkin juga meminta kamu memilih folder disk sekali
   (ketentuan Android).
4. Butuh Android 8.0 (API 26) atau lebih baru.

### Keterbatasan yang diketahui

- Reuse sesi TLS koneksi data FTPS bersifat best-effort; sebagian server
  FTPS yang ketat bisa menolak koneksi datanya.
- Mode FTP aktif biasanya gagal di belakang NAT/jaringan seluler; mode
  passive adalah default dan direkomendasikan.
- Ikon hover SVG custom: hanya bentuk/path dasar. PNG berfungsi penuh.
- Tampilan Thumbnail untuk file FTP menampilkan ikon tipe (tanpa thumbnail
  jarak jauh).
- Browse/ekstrak ZIP hanya untuk file lokal; unduh dulu ZIP dari FTP.
- Ukuran folder di Properties hanya dihitung untuk folder lokal.

### Masukan

Silakan laporkan bug dan permintaan lewat GitHub Issues:
https://github.com/wahyueka31/laci-file/issues

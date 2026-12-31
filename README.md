# Laci File

Lightweight native Android file manager — plain Java and the Android
framework, no AndroidX, no ads, no tracking. About 1.3 MB.

*[Bahasa Indonesia di bawah](#bahasa-indonesia)*

**Current version: 1.1** (versionCode 2)

## Features

- **Two panels (Left / Right), one full screen each** — switch with the Panel pill or an
  edge swipe. Each panel remembers its location, view mode, sort order and
  selection. Copy/move between panels with destination confirmation; an FTP
  panel turns copy/move into upload/download.
- **Tree / List / Thumbnail views** per panel, switchable at any time.
- **One clean screen, one hover button** — a draggable floating button with
  a branching menu (View / Action / Panel / Search & Sort / Config),
  long-press context menus, an Action sheet, and Properties with SHA-256.
- **Local files** — internal storage and SD/USB volumes (with a Storage
  Access Framework grant flow for disk writing), copy, move, delete,
  rename, multi-select, new folder/text file, sorting, recursive search
  by name or wildcard pattern (`*.pdf*`), hidden-files toggle,
  share/open-with (remembered per file type), ZIP create/extract/browse,
  a text viewer/editor, and an installed-apps list with APK backup.
  Actions and transfers report progress in Android notifications.
- **FTP/FTPS** implemented directly on sockets — saved servers, passive and
  active modes, anonymous login, browsing as a panel, upload/download of
  files and folders with a transfer queue (speed, ETA, pause, cancel).
  Server passwords are AES/GCM-encrypted with an Android Keystore key.
- **Deep customization** — English (default) / Indonesian, theme accents,
  dark mode, font choice (including Calibri via the open-source Carlito
  font), font size and Bold/Italic, interface zoom, hover-button size and
  icon (presets or your own PNG/SVG).

## Download

Download the signed APK from GitHub Releases:
https://github.com/wahyueka31/laci-file/releases

Requires Android 8.0 (API 26) or newer. On first launch, grant
"All files access" so the app can browse internal storage and SD card.
Bug reports and requests: https://github.com/wahyueka31/laci-file/issues

## Build

Manual toolchain flow (aapt2 → javac → d8 → zipalign → apksigner), no Gradle:

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK=/path/to/android-sdk   # build-tools/34.0.0, platforms/android-34
export KEYSTORE=/path/to/your-release.jks
export KS_PASS='...'
./fetch_assets.sh   # Carlito fonts + launcher icons (binary assets)
./build.sh
```

Package `id.laci.filemanager`, minSdk 26 (Android 8), targetSdk 35.

## Privacy

No ads, no analytics, no tracking, no developer server. The app only talks
to the FTP/FTPS servers you configure. See [PRIVACY.md](PRIVACY.md).

## Feedback

Bug reports and requests go through GitHub Issues:
https://github.com/wahyueka31/laci-file/issues

## License

GPL-3.0-or-later. The bundled Carlito font is under the SIL Open Font
License 1.1 (`assets/fonts/Carlito-OFL.txt`).

---

## Bahasa Indonesia

Laci File adalah file manager Android native yang ringan — Java murni dan
framework Android, tanpa AndroidX, tanpa iklan, tanpa pelacakan. Ukurannya
sekitar 1,3 MB.

Fitur utamanya: dua panel yang masing-masing satu layar penuh (switch lewat
pil Panel atau swipe tepi, copy/move antar panel, panel FTP berarti
upload/download), tampilan Tree/List/Thumbnail per panel, layar bersih
dengan satu hover button bermenu bercabang, pengelolaan file lokal lengkap
(termasuk ZIP dan backup APK), FTP/FTPS dengan antrean transfer, serta
kustomisasi dalam — bahasa Inggris/Indonesia, tema, font termasuk Calibri,
ukuran dan gaya font, zoom interface, dan ikon hover button yang bisa
diganti PNG/SVG sendiri.

Tidak ada iklan, analitik, pelacakan, atau server pengembang. Aplikasi hanya
berkomunikasi dengan server FTP/FTPS yang kamu atur sendiri.

Unduh APK dari GitHub Releases:
https://github.com/wahyueka31/laci-file/releases — laporan bug dan
permintaan lewat https://github.com/wahyueka31/laci-file/issues

Lisensi GPL-3.0-or-later. Font Carlito yang dibundel berlisensi SIL Open
Font License 1.1.

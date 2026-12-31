package id.laci.filemanager;

import java.util.HashMap;
import java.util.Map;

/** UI strings: English (default) and Indonesian. */
public class I18n {
    private static final Map<String, String[]> M = new HashMap<String, String[]>();
    private static void p(String k, String en, String id) { M.put(k, new String[]{en, id}); }
    static {
        p("panel", "Panel", "Panel");
        p("internal", "Internal storage", "Penyimpanan internal");
        p("free", "free", "bebas");
        p("selected", "selected", "terpilih");
        p("items", "items", "item");
        p("documents", "Documents", "Dokumen");
        p("downloads", "Downloads", "Unduhan");
        p("apps", "Installed apps", "Aplikasi terpasang");
        p("ftp_servers", "FTP servers", "Server FTP");
        p("view", "View", "View");
        p("tree", "Tree", "Tree");
        p("list", "List", "List");
        p("thumbnail", "Thumbnail", "Thumbnail");
        p("action", "Action", "Action");
        p("copy", "Copy", "Salin");
        p("move", "Move", "Pindah");
        p("delete", "Delete", "Hapus");
        p("rename", "Rename", "Ubah nama");
        p("new_folder", "New folder", "Buat folder");
        p("new_file", "New text file", "File teks baru");
        p("compress", "Compress ZIP", "Kompres ZIP");
        p("extract", "Extract here", "Ekstrak di sini");
        p("share", "Share", "Bagikan");
        p("open", "Open", "Buka");
        p("open_with", "Open with…", "Buka dengan…");
        p("edit_text", "Edit text", "Edit teks");
        p("properties", "Properties", "Properties");
        p("copy_other", "Copy to other panel", "Salin ke panel lain");
        p("move_other", "Move to other panel", "Pindah ke panel lain");
        p("panel_menu", "Panel", "Panel");
        p("switch_panel", "Switch panel", "Switch panel");
        p("swap_panels", "Swap panels", "Tukar isi panel");
        p("search_sort", "Search & Sort", "Cari & Urutkan");
        p("search", "Search files", "Cari file");
        p("sort_name", "Sort: name", "Urutkan: nama");
        p("sort_size", "Sort: size", "Urutkan: ukuran");
        p("sort_date", "Sort: date", "Urutkan: tanggal");
        p("sort_type", "Sort: type", "Urutkan: tipe");
        p("config", "Config", "Config");
        p("transfers", "Transfers", "Transfer");
        p("destination", "Destination", "Tujuan");
        p("cancel", "Cancel", "Batal");
        p("confirm", "Confirm", "Konfirmasi");
        p("ok", "OK", "OK");
        p("save", "Save", "Simpan");
        p("close", "Close", "Tutup");
        p("back", "Back", "Kembali");
        p("select_first", "Select a file first", "Pilih file dulu");
        p("confirm_copy", "Copy %d item(s) to", "Salin %d item ke");
        p("confirm_move", "Move %d item(s) to", "Pindah %d item ke");
        p("confirm_delete", "Delete %d item(s)? This cannot be undone.",
          "Hapus %d item? Tidak bisa dibatalkan.");
        p("overwrite", "already exists. Overwrite?", "sudah ada. Timpa?");
        p("done", "Done", "Selesai");
        p("failed", "Failed", "Gagal");
        p("loading", "Loading…", "Memuat…");
        p("empty_folder", "Empty folder", "Folder kosong");
        p("no_permission", "Storage permission needed", "Izin penyimpanan dibutuhkan");
        p("grant_all_files", "Laci File needs \"All files access\" to browse internal storage and SD card.",
          "Laci File butuh izin \"Akses semua file\" untuk membuka penyimpanan internal dan SD card.");
        p("open_settings", "Open settings", "Buka pengaturan");
        p("later", "Later", "Nanti");
        // Config
        p("appearance", "Appearance", "Tampilan");
        p("language", "Language", "Bahasa");
        p("active", "active", "aktif");
        p("theme_color", "Theme color", "Warna tema");
        p("dark_mode", "Dark mode", "Mode gelap");
        p("font", "Font", "Font");
        p("font_size", "Font size", "Ukuran font");
        p("font_style", "Font style", "Gaya font");
        p("sample_text", "sample file text", "contoh teks file");
        p("zoom", "Interface zoom", "Zoom interface");
        p("zoom_sub", "icons, spacing & thumbnails", "ikon, jarak & thumbnail");
        p("hover", "Hover button", "Hover button");
        p("hover_size", "Button size", "Ukuran tombol");
        p("hover_icon", "Button icon", "Ikon tombol");
        p("upload_icon", "Upload PNG / SVG", "Upload PNG / SVG");
        p("hidden_files", "Hidden files", "File tersembunyi");
        p("reset_appearance", "Reset appearance", "Reset tampilan");
        // FTP config
        p("ftp_config", "FTP Config", "Config FTP");
        p("saved_server", "Saved server", "Server tersimpan");
        p("new_server", "+ New server", "+ Server baru");
        p("protocol", "Protocol", "Protokol");
        p("server_name", "Server name", "Nama server");
        p("server_address", "Server address", "Alamat server");
        p("port", "Port", "Port");
        p("anon", "Anonymous login", "Login anonymous");
        p("anon_sub", "No username or password needed", "Tanpa username dan password");
        p("username", "Username", "Username");
        p("password", "Password", "Password");
        p("show", "Show", "Lihat");
        p("hide", "Hide", "Sembunyi");
        p("initial_folder", "Initial folder", "Folder awal");
        p("passive", "Passive mode", "Mode passive");
        p("passive_sub", "Recommended for most networks", "Direkomendasikan untuk kebanyakan jaringan");
        p("encoding", "Encoding", "Encoding");
        p("timeout", "Timeout (seconds)", "Timeout (detik)");
        p("test_connection", "Test connection", "Tes koneksi");
        p("save_connect", "Save & Connect", "Simpan & Connect");
        p("delete_server", "Delete server", "Hapus server");
        p("secure_note", "Password is stored encrypted with Android Keystore, never as plain text.",
          "Password tersimpan terenkripsi dengan Android Keystore, tidak pernah sebagai teks biasa.");
        p("connected", "Connected", "Terhubung");
        p("disconnect", "Disconnect", "Putuskan");
        p("connect", "Connect", "Connect");
        p("connecting", "Connecting…", "Menghubungkan…");
        p("connection_ok", "Connection OK", "Koneksi OK");
        p("add_server", "Add server", "Tambah server");
        p("edit", "Edit", "Edit");
        p("no_servers", "No FTP server yet. Add one in Config.", "Belum ada server FTP. Tambahkan di Config.");
        // Transfers
        p("upload_queue", "Upload & download queue", "Antrean upload & download");
        p("pause", "Pause", "Jeda");
        p("resume", "Resume", "Lanjut");
        p("completed", "Completed", "Selesai");
        p("queued", "Queued", "Antre");
        p("no_transfers", "No transfers yet", "Belum ada transfer");
        // Properties
        p("type", "Type", "Tipe");
        p("size", "Size", "Ukuran");
        p("location", "Location", "Lokasi");
        p("modified", "Modified", "Diubah");
        p("created", "Created", "Dibuat");
        p("dimensions", "Dimensions", "Dimensi");
        p("permissions", "Permissions", "Izin akses");
        p("copy_path", "Copy path", "Salin path");
        p("copied", "Copied", "Disalin");
        p("folder", "Folder", "Folder");
        p("file", "File", "File");
        p("calculating", "Calculating…", "Menghitung…");
        // Misc
        p("search_hint", "File name contains…", "Nama file mengandung…");
        p("search_results", "Search results", "Hasil pencarian");
        p("zip_contents", "ZIP contents", "Isi ZIP");
        p("extract_all", "Extract all", "Ekstrak semua");
        p("backup_apk", "Backup APK", "Backup APK");
        p("enter_name", "Enter name", "Masukkan nama");
        p("already_exists", "Name already exists", "Nama sudah ada");
        p("invalid_name", "Invalid name", "Nama tidak valid");
        p("text_editor", "Text editor", "Editor teks");
        p("saved", "Saved", "Tersimpan");
        p("unsaved", "Unsaved changes. Discard?", "Perubahan belum disimpan. Buang?");
        p("discard", "Discard", "Buang");
        p("keep_editing", "Keep editing", "Lanjut edit");
        p("too_large_text", "File too large to edit as text", "File terlalu besar untuk diedit sebagai teks");
        p("no_app_open", "No app can open this file", "Tidak ada aplikasi untuk membuka file ini");
        p("icon_saved", "Custom icon saved", "Ikon custom tersimpan");
        p("icon_failed", "Could not read that icon file", "File ikon tidak bisa dibaca");
        // About
        p("about", "About", "Tentang");
        p("about_desc", "A lightweight dual-panel file manager for Android: local files and FTP/FTPS in one clean screen, with one hover button.",
          "File manager Android dua panel yang ringan: file lokal dan FTP/FTPS dalam satu layar bersih, dengan satu hover button.");
        p("version", "Version", "Versi");
        p("developer", "Developer", "Pengembang");
        p("license", "License", "Lisensi");
        p("about_privacy", "No ads, no analytics, no tracking. The app only connects to FTP/FTPS servers you configure yourself.",
          "Tanpa iklan, tanpa analitik, tanpa pelacakan. Aplikasi hanya terhubung ke server FTP/FTPS yang kamu atur sendiri.");
        p("github_repo", "GitHub repository", "Repositori GitHub");
        p("report_issue", "Report an issue", "Laporkan masalah");
        // 1.1 feedback
        p("panel_left", "Left panel", "Panel kiri");
        p("panel_right", "Right panel", "Panel kanan");
        p("disk", "Disk", "Disk");
        p("select", "Select", "Pilih");
        p("deselect", "Deselect", "Batal pilih");
        p("remember_choice", "Remember this app for this file type", "Ingat aplikasi ini untuk tipe file ini");
        p("search_here", "Search in this folder", "Cari di folder ini");
        p("exit", "Exit", "Keluar");
        p("exit_title", "Exit Laci File?", "Keluar dari Laci File?");
        p("exit_message", "Are you sure you want to exit?", "Yakin mau keluar?");
        p("yes", "Yes", "Ya");
        p("no", "No", "Tidak");
        p("build_date", "Build date", "Tanggal build");
        p("disk_write_title", "Disk write access needed", "Izin tulis Disk dibutuhkan");
        p("disk_write_message", "Android needs your permission to write to this SD card / disk. Choose the disk folder in the next screen, then try the action again.", "Android butuh izinmu untuk menulis ke SD card / disk ini. Pilih folder disk di layar berikutnya, lalu coba lagi aksinya.");
        p("grant_access", "Grant access", "Beri izin");
        p("disk_granted", "Disk access granted. Try the action again.", "Izin disk diberikan. Coba lagi aksinya.");
        p("about_contact_note", "Questions and bug reports: please use GitHub Issues.",
          "Pertanyaan dan laporan bug: silakan lewat GitHub Issues.");
    }
    public static String t(String lang, String key) {
        String[] v = M.get(key);
        if (v == null) return key;
        return "id".equals(lang) ? v[1] : v[0];
    }
}

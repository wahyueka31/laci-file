package id.laci.filemanager;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * Minimal FileProvider-style ContentProvider so files can be opened/shared
 * with other apps via content:// URIs (no AndroidX dependency).
 * URI form: content://id.laci.filemanager.share/<url-encoded absolute path>
 */
public class ShareProvider extends ContentProvider {
    public static final String AUTHORITY = "id.laci.filemanager.share";

    public static Uri uriFor(File f) {
        return Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(f.getAbsolutePath()));
    }

    private File fileFor(Uri uri) {
        String path = Uri.decode(uri.getPath() == null ? "" : uri.getPath());
        if (path.startsWith("/")) path = path.substring(1);
        // uriFor encodes the whole absolute path, so decode restores it.
        if (!path.startsWith("/")) path = "/" + path;
        return new File(path);
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        String name = fileFor(uri).getName();
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            String mime = MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(name.substring(dot + 1).toLowerCase());
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileFor(uri);
        if (!f.isFile()) throw new FileNotFoundException(uri.toString());
        int m = ParcelFileDescriptor.MODE_READ_ONLY;
        if (mode != null && mode.contains("w")) {
            m = ParcelFileDescriptor.MODE_READ_WRITE;
        }
        return ParcelFileDescriptor.open(f, m);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        File f = fileFor(uri);
        MatrixCursor c = new MatrixCursor(new String[]{
                OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{f.getName(), f.isFile() ? f.length() : 0});
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}

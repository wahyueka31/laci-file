package id.laci.filemanager;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.MimeTypeMap;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.Toast;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Laci File — lightweight dual-panel file manager.
 * One panel per full screen, hover-button branching menu, Tree/List/Thumbnail
 * views, local files + FTP/FTPS panels, global Config. Plain Java + Android
 * framework only (no AndroidX), UI built programmatically.
 */
public class MainActivity extends Activity {
    // ---- about / identity ---------------------------------------------------
    // Developer display name shown on the About screen. Change it here only.
    static final String DEVELOPER_NAME = "wahyueka31";
    static final String GITHUB_REPO_URL = "https://github.com/wahyueka31/laci-file";
    static final String GITHUB_ISSUES_URL = "https://github.com/wahyueka31/laci-file/issues";

    // ---- model ------------------------------------------------------------
    static final int LOC_LOCAL = 0, LOC_FTP = 1, LOC_APPS = 2;
    static final int VIEW_TREE = 0, VIEW_LIST = 1, VIEW_THUMB = 2;

    static class Item {
        String name = "";
        String path = "";       // local absolute path, FTP remote path, or package name
        boolean dir;
        long size;
        long modified;
        int loc = LOC_LOCAL;
        String serverId;
        int depth;
        boolean expanded;
        boolean root;           // tree root entry (storage / apps / ftp server)
        String rootKind;        // local | apps | ftp
        String sourceDir;       // for apps: APK path
        Drawable appIcon;
        String key() { return loc + "|" + (serverId == null ? "" : serverId) + "|" + path; }
    }

    static class Panel {
        int id;
        int loc = LOC_LOCAL;
        String path;
        String serverId;
        int viewMode = VIEW_TREE;
        LinkedHashSet<String> selected = new LinkedHashSet<String>();
        String sort = "name";
        boolean sortAsc = true;
        List<Item> items = new ArrayList<Item>();       // current folder children
        List<Item> treeItems = new ArrayList<Item>();   // flattened tree
        Set<String> expanded = new HashSet<String>();
        Map<String, List<Item>> childrenCache = new HashMap<String, List<Item>>();
        Map<String, Item> known = new LinkedHashMap<String, Item>();
        int scrollPos;
        boolean loaded;
    }

    static class Transfer {
        String title, sub;
        long done, total;
        int status; // 0 queued 1 running 2 paused 3 done 4 failed 5 cancelled
        String error;
        AtomicBoolean cancel = new AtomicBoolean(false);
        AtomicBoolean pause = new AtomicBoolean(false);
        long startTime, lastDone, lastTime;
        int notifId;
        long lastNotif;
        int lastNotifPct = -1;
        double speed;
    }

    private Store store;
    private final Panel[] panels = new Panel[2];
    private int activePanel = 0;
    private String screen = "main"; // main | config | properties | text | zip | transfers | search
    private final ExecutorService io = Executors.newCachedThreadPool();
    private final ExecutorService transferExec = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Transfer> transfers = new ArrayList<Transfer>();

    private FrameLayout rootView;
    private TextView titleView, subtitleView, selChip;
    private Button panelPill;
    private ListView listView;
    private GridView gridView;
    private ProgressBar progressBar;
    private ImageView fab;
    private ItemAdapter adapter;
    private boolean permissionAsked;
    private boolean notifPermissionAsked;
    private int nextNotifId = 1000;
    private String pendingDiskPath;
    private static final int REQ_SAF_TREE = 43;
    private Typeface carlitoRegular, carlitoBold, carlitoItalic, carlitoBoldItalic;

    // config editing state
    private Store.Server editingServer;
    private String editingPassword = "";
    private boolean showPassword;
    // properties / text / zip state
    private Item propItem;
    private File textFile;
    private String textOriginal = "";
    private EditText textEdit;
    private File zipFile;
    private List<Item> searchResults = new ArrayList<Item>();
    private String searchQuery = "";

    private String s(String key) { return I18n.t(store.lang(), key); }
    private Panel panel() { return panels[activePanel]; }
    private Panel otherPanel() { return panels[1 - activePanel]; }
    private String panelName(Panel p) { return s(p.id == 1 ? "panel_left" : "panel_right"); }

    // ---- theme helpers ------------------------------------------------------
    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
    private float zoomF() { return store.zoom() / 100f; }
    private int zdp(float v) { return Math.round(dp(v) * zoomF()); }
    private int accent() { return store.accent(); }
    private int bg() { return store.dark() ? 0xFF101318 : 0xFFF7F8FA; }
    private int card() { return store.dark() ? 0xFF1A1F27 : 0xFFFFFFFF; }
    private int textColor() { return store.dark() ? 0xFFEEF1F6 : 0xFF161A22; }
    private int muted() { return store.dark() ? 0xFF98A2B3 : 0xFF7A828F; }
    private int line() { return store.dark() ? 0xFF2A303B : 0xFFE6E9EE; }

    private Typeface typeface() {
        boolean b = store.bold(), i = store.italic();
        String f = store.font();
        if ("calibri".equals(f)) {
            try {
                if (b && i) {
                    if (carlitoBoldItalic == null)
                        carlitoBoldItalic = Typeface.createFromAsset(getAssets(), "fonts/Carlito-BoldItalic.ttf");
                    return carlitoBoldItalic;
                }
                if (b) {
                    if (carlitoBold == null)
                        carlitoBold = Typeface.createFromAsset(getAssets(), "fonts/Carlito-Bold.ttf");
                    return carlitoBold;
                }
                if (i) {
                    if (carlitoItalic == null)
                        carlitoItalic = Typeface.createFromAsset(getAssets(), "fonts/Carlito-Italic.ttf");
                    return carlitoItalic;
                }
                if (carlitoRegular == null)
                    carlitoRegular = Typeface.createFromAsset(getAssets(), "fonts/Carlito-Regular.ttf");
                return carlitoRegular;
            } catch (Exception ignored) { }
        }
        String family = "sans-serif";
        if ("serif".equals(f)) family = "serif";
        else if ("mono".equals(f)) family = "monospace";
        else if ("condensed".equals(f)) family = "sans-serif-condensed";
        else if ("rounded".equals(f)) family = "sans-serif-medium";
        int style = (b && i) ? Typeface.BOLD_ITALIC : b ? Typeface.BOLD
                : i ? Typeface.ITALIC : Typeface.NORMAL;
        return Typeface.create(family, style);
    }

    private TextView tv(String text, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        Typeface tf = typeface();
        if (bold && !store.bold()) tf = Typeface.create(tf, Typeface.BOLD);
        t.setTypeface(tf);
        return t;
    }

    private GradientDrawable roundedBg(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, store.fontSize());
        b.setTypeface(typeface());
        b.setTextColor(primary ? Color.WHITE : textColor());
        GradientDrawable g = roundedBg(primary ? accent() : card(), 13);
        if (!primary) g.setStroke(dp(1), line());
        b.setBackground(g);
        b.setPadding(dp(10), dp(5), dp(10), dp(5));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        return b;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // ---- lifecycle ----------------------------------------------------------
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        store = new Store(this);
        for (int i = 0; i < 2; i++) {
            panels[i] = new Panel();
            panels[i].id = i + 1;
            panels[i].path = Environment.getExternalStorageDirectory().getAbsolutePath();
            panels[i].viewMode = store.getInt("panel" + i + "_view", VIEW_TREE);
            panels[i].sort = store.get("panel" + i + "_sort", "name");
            panels[i].sortAsc = store.getBool("panel" + i + "_asc", true);
            String savedPath = store.get("panel" + i + "_path", null);
            if (savedPath != null && new File(savedPath).isDirectory()) panels[i].path = savedPath;
        }
        createNotificationChannel();
        showMain();
        loadPanel(panel(), false);
        checkStoragePermission();
    }

    @Override protected void onResume() {
        super.onResume();
        if ("main".equals(screen) && panel().loc == LOC_LOCAL) {
            // pick up permission grants / external changes cheaply
            loadPanel(panel(), false);
        }
    }

    @Override public void onBackPressed() {
        if (!"main".equals(screen)) {
            if ("text".equals(screen) && textEdit != null
                    && !textEdit.getText().toString().equals(textOriginal)) {
                confirmDiscardText();
                return;
            }
            showMain();
            loadPanel(panel(), false);
            return;
        }
        Panel p = panel();
        if (p.loc == LOC_LOCAL) {
            File parent = new File(p.path).getParentFile();
            boolean atRoot = parent == null;
            if (!atRoot) {
                for (File r : storageRoots()) {
                    if (r.getAbsolutePath().equals(p.path)) { atRoot = true; break; }
                }
            }
            if (!atRoot && parent != null) {
                p.path = parent.getAbsolutePath();
                p.selected.clear();
                loadPanel(p, false);
                return;
            }
        } else if (p.loc == LOC_FTP && p.path != null && !p.path.equals("/")) {
            p.path = FtpClient.parentOf(p.path);
            p.selected.clear();
            loadPanel(p, false);
            return;
        }
        confirmExit();
    }

    private void confirmExit() {
        new AlertDialog.Builder(this)
                .setTitle(s("exit_title"))
                .setMessage(s("exit_message"))
                .setPositiveButton(s("yes"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { finish(); }
                })
                .setNegativeButton(s("no"), null)
                .show();
    }

    private float touchStartX;
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if ("main".equals(screen)) {
            int w = getResources().getDisplayMetrics().widthPixels;
            if (e.getAction() == MotionEvent.ACTION_DOWN) touchStartX = e.getX();
            if (e.getAction() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - touchStartX;
                boolean fromEdge = touchStartX < dp(28) || touchStartX > w - dp(28);
                if (fromEdge && Math.abs(dx) > dp(70)) {
                    switchPanel();
                    return true;
                }
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private void checkStoragePermission() {
        if (permissionAsked) return;
        permissionAsked = true;
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                new AlertDialog.Builder(this)
                        .setTitle(s("no_permission"))
                        .setMessage(s("grant_all_files"))
                        .setPositiveButton(s("open_settings"), new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                try {
                                    Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:" + getPackageName()));
                                    startActivity(i);
                                } catch (Exception e) {
                                    startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                                }
                            }
                        })
                        .setNegativeButton(s("later"), null)
                        .show();
            }
        } else {
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE}, 10);
            }
        }
    }

    // ---- main screen ----------------------------------------------------------
    private void showMain() {
        screen = "main";
        rootView = new FrameLayout(this);
        rootView.setBackgroundColor(bg());

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        rootView.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(8), dp(12), dp(4));
        panelPill = new Button(this);
        panelPill.setAllCaps(false);
        panelPill.setTextColor(Color.WHITE);
        panelPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        panelPill.setTypeface(Typeface.DEFAULT_BOLD);
        panelPill.setBackground(roundedBg(accent(), 99));
        panelPill.setPadding(dp(9), dp(2), dp(9), dp(2));
        panelPill.setMinHeight(0);
        panelPill.setMinimumHeight(0);
        panelPill.setMinWidth(0);
        panelPill.setMinimumWidth(0);
        panelPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchPanel(); }
        });
        header.addView(panelPill);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, dp(8), 0);
        titleView = tv("", store.fontSize() + 5, textColor(), true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subtitleView = tv("", 11, muted(), false);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(titleView);
        titles.addView(subtitleView);
        header.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // panel dots
        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < 2; i++) {
            View d = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    i == activePanel ? dp(20) : dp(7), dp(7));
            lp.leftMargin = dp(5);
            d.setLayoutParams(lp);
            d.setBackground(roundedBg(i == activePanel ? accent() : line(), 99));
            dots.addView(d);
        }
        header.addView(dots);
        col.addView(header);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setIndeterminate(true);
        progressBar.setVisibility(View.GONE);
        col.addView(progressBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        adapter = new ItemAdapter();
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                onItemTap(adapter.getItem(pos));
            }
        });
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                showContextMenu(adapter.getItem(pos));
                return true;
            }
        });
        col.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        gridView = new GridView(this);
        gridView.setNumColumns(3);
        gridView.setHorizontalSpacing(zdp(10));
        gridView.setVerticalSpacing(zdp(12));
        gridView.setPadding(dp(14), dp(8), dp(14), dp(110));
        gridView.setClipToPadding(false);
        gridView.setAdapter(adapter);
        gridView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                onItemTap(adapter.getItem(pos));
            }
        });
        gridView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                showContextMenu(adapter.getItem(pos));
                return true;
            }
        });
        gridView.setVisibility(View.GONE);
        col.addView(gridView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        selChip = tv("", 12, store.dark() ? 0xFF101318 : 0xFFF7F8FA, true);
        selChip.setBackground(roundedBg(textColor(), 99));
        selChip.setPadding(dp(14), dp(8), dp(14), dp(8));
        FrameLayout.LayoutParams chipLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.gravity = Gravity.BOTTOM | Gravity.START;
        chipLp.leftMargin = dp(16);
        chipLp.bottomMargin = dp(24);
        selChip.setLayoutParams(chipLp);
        selChip.setVisibility(View.GONE);
        rootView.addView(selChip);

        fab = new ImageView(this);
        int fabSize = dp(store.hoverSize());
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(fabSize, fabSize);
        fabLp.gravity = Gravity.BOTTOM | Gravity.END;
        fabLp.rightMargin = dp(18);
        fabLp.bottomMargin = dp(18);
        fab.setLayoutParams(fabLp);
        fab.setBackground(roundedBg(accent(), 99));
        fab.setElevation(dp(8));
        fab.setPadding(dp(14), dp(14), dp(14), dp(14));
        fab.setImageBitmap(hoverIconBitmap());
        setupFabDrag();
        rootView.addView(fab);

        setContentView(rootView);
        refreshHeader();
        refreshList();
    }

    private void setupFabDrag() {
        fab.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY, origX, origY;
            boolean dragged;
            @Override public boolean onTouch(View v, MotionEvent e) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        origX = lp.rightMargin; origY = lp.bottomMargin;
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (Math.abs(dx) + Math.abs(dy) > dp(10)) dragged = true;
                        if (dragged) {
                            int w = rootView.getWidth(), h = rootView.getHeight();
                            lp.rightMargin = clamp((int) (origX - dx), dp(6), Math.max(dp(6), w - v.getWidth() - dp(6)));
                            lp.bottomMargin = clamp((int) (origY - dy), dp(6), Math.max(dp(6), h - v.getHeight() - dp(6)));
                            v.setLayoutParams(lp);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (!dragged) showHoverMenu();
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private void refreshHeader() {
        if (titleView == null) return;
        Panel p = panel();
        panelPill.setText(panelName(p) + " ⇄");
        panelPill.setBackground(roundedBg(accent(), 99));
        if (p.loc == LOC_FTP) {
            Store.Server srv = store.serverById(p.serverId);
            titleView.setText(p.path == null ? "/" : p.path);
            subtitleView.setText("FTP • " + (srv == null ? "" : srv.label())
                    + (srv != null && "ftps".equals(srv.protocol) ? " • FTPS" : ""));
        } else if (p.loc == LOC_APPS) {
            titleView.setText(s("apps"));
            subtitleView.setText(p.items.size() + " " + s("items"));
        } else {
            File f = new File(p.path);
            titleView.setText(f.getName().isEmpty() ? p.path : f.getName());
            subtitleView.setText(p.path + " • " + freeSpaceText(p.path) + " " + s("free"));
        }
        updateSelChip();
    }

    private String freeSpaceText(String path) {
        try {
            StatFs st = new StatFs(path);
            return formatSize(st.getAvailableBytes());
        } catch (Exception e) { return ""; }
    }

    private void updateSelChip() {
        if (selChip == null) return;
        int n = panel().selected.size();
        if (n > 0) {
            selChip.setText(n + " " + s("selected"));
            selChip.setVisibility(View.VISIBLE);
        } else {
            selChip.setVisibility(View.GONE);
        }
    }

    private void refreshList() {
        if (adapter == null) return;
        Panel p = panel();
        List<Item> data = p.viewMode == VIEW_TREE ? p.treeItems : p.items;
        adapter.setData(data);
        boolean thumb = p.viewMode == VIEW_THUMB;
        gridView.setVisibility(thumb ? View.VISIBLE : View.GONE);
        listView.setVisibility(thumb ? View.GONE : View.VISIBLE);
        updateSelChip();
    }

    private void switchPanel() {
        panel().scrollPos = listView == null ? 0 : listView.getFirstVisiblePosition();
        activePanel = 1 - activePanel;
        showMain();
        Panel p = panel();
        if (!p.loaded) loadPanel(p, false);
        else { refreshHeader(); refreshList(); }
    }

    // ---- item adapter ---------------------------------------------------------
    private final Map<String, Bitmap> thumbCache = new HashMap<String, Bitmap>();

    private class ItemAdapter extends BaseAdapter {
        private List<Item> data = new ArrayList<Item>();
        void setData(List<Item> d) { data = d == null ? new ArrayList<Item>() : d; notifyDataSetChanged(); }
        @Override public int getCount() { return data.size(); }
        @Override public Item getItem(int i) { return data.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            Item it = data.get(pos);
            if (panel().viewMode == VIEW_THUMB) return thumbCell(it);
            return rowCell(it);
        }

        private View rowCell(final Item it) {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int indent = panel().viewMode == VIEW_TREE ? zdp(18) * it.depth : 0;
            row.setPadding(dp(10) + indent, zdp(4), dp(10), zdp(4));
            row.setMinimumHeight(zdp(42));
            boolean sel = panel().selected.contains(it.key());
            if (sel) {
                int c = accent();
                row.setBackgroundColor(Color.argb(33, Color.red(c), Color.green(c), Color.blue(c)));
            }
            TextView chev = tv(it.dir ? (it.expanded ? "▾" : "▸") : "", 12, muted(), false);
            chev.setWidth(dp(16));
            chev.setGravity(Gravity.CENTER);
            row.addView(chev);
            row.addView(iconView(it, zdp(26)));
            LinearLayout texts = new LinearLayout(MainActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(10), 0, dp(8), 0);
            TextView name = tv(it.name, store.fontSize(), textColor(), false);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name);
            if (panel().viewMode == VIEW_LIST) {
                TextView meta = tv(metaText(it), Math.max(10, store.fontSize() - 3), muted(), false);
                meta.setSingleLine(true);
                texts.addView(meta);
            }
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (panel().viewMode == VIEW_TREE && !it.dir) {
                TextView meta = tv(formatSize(it.size), Math.max(10, store.fontSize() - 3), muted(), false);
                row.addView(meta);
            }
            TextView tick = tv("✓", 12, Color.WHITE, true);
            tick.setGravity(Gravity.CENTER);
            tick.setBackground(roundedBg(accent(), 99));
            tick.setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
            LinearLayout.LayoutParams tickLp = new LinearLayout.LayoutParams(dp(21), dp(21));
            tickLp.leftMargin = dp(8);
            tick.setLayoutParams(tickLp);
            row.addView(tick);
            return row;
        }

        private View thumbCell(final Item it) {
            LinearLayout cell = new LinearLayout(MainActivity.this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout frame = new FrameLayout(MainActivity.this);
            int size = zdp(84);
            ImageView img = new ImageView(MainActivity.this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(roundedBg(card(), 14));
            Bitmap thumb = loadThumb(it);
            if (thumb != null) {
                img.setImageBitmap(thumb);
            } else {
                img.setImageBitmap(iconBitmap(it, zdp(48)));
                img.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                img.setPadding(zdp(14), zdp(14), zdp(14), zdp(14));
            }
            frame.addView(img, new FrameLayout.LayoutParams(size, size));
            boolean sel = panel().selected.contains(it.key());
            TextView tick = tv("✓", 12, Color.WHITE, true);
            tick.setGravity(Gravity.CENTER);
            tick.setBackground(roundedBg(accent(), 99));
            FrameLayout.LayoutParams tickLp = new FrameLayout.LayoutParams(dp(21), dp(21));
            tickLp.gravity = Gravity.TOP | Gravity.END;
            tickLp.topMargin = dp(6);
            tickLp.rightMargin = dp(6);
            tick.setLayoutParams(tickLp);
            tick.setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
            frame.addView(tick);
            cell.addView(frame);
            TextView name = tv(it.name, Math.max(10, store.fontSize() - 3), textColor(), false);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            name.setPadding(dp(2), dp(5), dp(2), 0);
            cell.addView(name);
            TextView meta = tv(it.dir ? s("folder") : formatSize(it.size),
                    Math.max(9, store.fontSize() - 4), muted(), false);
            meta.setGravity(Gravity.CENTER);
            cell.addView(meta);
            return cell;
        }
    }

    private String metaText(Item it) {
        StringBuilder b = new StringBuilder();
        if (it.dir) b.append(s("folder"));
        else b.append(formatSize(it.size));
        if (it.modified > 0) {
            b.append(" • ").append(new SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US)
                    .format(new Date(it.modified)));
        }
        return b.toString();
    }

    private ImageView iconView(Item it, int sizePx) {
        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(sizePx, sizePx));
        if (it.loc == LOC_APPS && it.appIcon != null) {
            iv.setImageDrawable(it.appIcon);
        } else {
            Bitmap thumb = (it.loc == LOC_LOCAL && !it.dir) ? loadThumb(it) : null;
            if (thumb != null) {
                iv.setImageBitmap(thumb);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            } else {
                iv.setImageBitmap(iconBitmap(it, sizePx));
            }
        }
        return iv;
    }

    /** Drawn file/folder/type icons (no external assets). */
    private Bitmap iconBitmap(Item it, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(Math.max(8, sizePx), Math.max(8, sizePx),
                Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float w = sizePx, h = sizePx;
        if (it.root && it.rootKind != null && !"shortcut".equals(it.rootKind)) {
            drawRootIcon(c, p, it.rootKind, w, h);
        } else if (it.dir) {
            p.setColor(0xFFF2B33D);
            Path tab = new Path();
            tab.moveTo(w * 0.06f, h * 0.30f);
            tab.lineTo(w * 0.06f, h * 0.18f);
            tab.quadTo(w * 0.06f, h * 0.10f, w * 0.14f, h * 0.10f);
            tab.lineTo(w * 0.40f, h * 0.10f);
            tab.lineTo(w * 0.50f, h * 0.24f);
            tab.lineTo(w * 0.86f, h * 0.24f);
            tab.quadTo(w * 0.94f, h * 0.24f, w * 0.94f, h * 0.32f);
            tab.lineTo(w * 0.94f, h * 0.30f);
            tab.close();
            c.drawPath(tab, p);
            p.setColor(0xFFF7C65C);
            c.drawRoundRect(new RectF(w * 0.06f, h * 0.26f, w * 0.94f, h * 0.88f),
                    w * 0.08f, w * 0.08f, p);
            if (it.root && "ftp".equals(it.rootKind)) {
                p.setColor(Color.WHITE);
                p.setTextSize(h * 0.30f);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText("FTP", w / 2, h * 0.68f, p);
            }
        } else {
            String ext = extension(it.name);
            p.setColor(card());
            c.drawRoundRect(new RectF(w * 0.18f, h * 0.06f, w * 0.82f, h * 0.94f),
                    w * 0.08f, w * 0.08f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, w * 0.04f));
            p.setColor(line());
            c.drawRoundRect(new RectF(w * 0.18f, h * 0.06f, w * 0.82f, h * 0.94f),
                    w * 0.08f, w * 0.08f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(extColor(ext));
            c.drawRoundRect(new RectF(w * 0.18f, h * 0.58f, w * 0.82f, h * 0.94f),
                    w * 0.08f, w * 0.08f, p);
            p.setColor(Color.WHITE);
            p.setTextSize(h * 0.20f);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            String label = ext.length() > 4 ? ext.substring(0, 4) : ext;
            c.drawText(label.toUpperCase(Locale.US), w / 2, h * 0.84f, p);
        }
        return bmp;
    }

    private void drawRootIcon(Canvas c, Paint p, String kind, float w, float h) {
        p.setStyle(Paint.Style.FILL);
        if ("internal".equals(kind)) {
            p.setColor(0xFF0E9F6E);
            c.drawRoundRect(new RectF(w*0.24f, h*0.06f, w*0.76f, h*0.94f), w*0.10f, w*0.10f, p);
            p.setColor(Color.WHITE);
            c.drawRoundRect(new RectF(w*0.32f, h*0.16f, w*0.68f, h*0.76f), w*0.04f, w*0.04f, p);
            c.drawCircle(w/2, h*0.86f, w*0.045f, p);
        } else if ("disk".equals(kind)) {
            p.setColor(0xFF2563EB);
            c.drawRoundRect(new RectF(w*0.05f, h*0.24f, w*0.95f, h*0.78f), w*0.10f, w*0.10f, p);
            p.setColor(Color.WHITE);
            c.drawRoundRect(new RectF(w*0.16f, h*0.36f, w*0.62f, h*0.48f), w*0.04f, w*0.04f, p);
            c.drawCircle(w*0.82f, h*0.64f, w*0.055f, p);
        } else if ("ftp".equals(kind)) {
            p.setColor(0xFF7C3AED);
            c.drawCircle(w/2, h/2, w*0.42f, p);
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, w*0.045f));
            c.drawCircle(w/2, h/2, w*0.42f, p);
            c.drawLine(w*0.08f, h/2, w*0.92f, h/2, p);
            c.drawOval(new RectF(w*0.30f, h*0.08f, w*0.70f, h*0.92f), p);
            p.setStyle(Paint.Style.FILL);
        } else { // apps grid
            p.setColor(accent());
            float cell = w*0.34f, gap = w*0.08f, x0 = w*0.12f, y0 = h*0.12f;
            for (int r = 0; r < 2; r++) for (int col = 0; col < 2; col++) {
                float x = x0 + col*(cell+gap), y = y0 + r*(cell+gap);
                c.drawRoundRect(new RectF(x, y, x+cell, y+cell), w*0.07f, w*0.07f, p);
            }
        }
    }

    private int extColor(String ext) {
        if (isImage(ext)) return 0xFF0E9F6E;
        if (isVideo(ext)) return 0xFF7C3AED;
        if (isAudio(ext)) return 0xFFEA580C;
        if ("pdf".equals(ext)) return 0xFFE02424;
        if ("zip".equals(ext) || "rar".equals(ext) || "7z".equals(ext) || "tar".equals(ext)
                || "gz".equals(ext)) return 0xFFB45309;
        if ("apk".equals(ext)) return 0xFF16A34A;
        if ("txt".equals(ext) || "md".equals(ext) || "log".equals(ext)) return 0xFF64748B;
        return accent();
    }

    private Bitmap loadThumb(Item it) {
        if (it.loc != LOC_LOCAL || it.dir) return null;
        String ext = extension(it.name);
        if (!isImage(ext) && !isVideo(ext)) return null;
        Bitmap cached = thumbCache.get(it.path);
        if (cached != null) return cached;
        // Synchronous small decode; files are local. Sampled to keep it light.
        try {
            Bitmap bmp = null;
            if (isImage(ext)) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(it.path, o);
                int sample = 1;
                while (o.outWidth / sample > 256 || o.outHeight / sample > 256) sample *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                bmp = BitmapFactory.decodeFile(it.path, o2);
            } else {
                bmp = ThumbnailUtils.createVideoThumbnail(it.path,
                        MediaStore.Images.Thumbnails.MINI_KIND);
            }
            if (bmp != null) {
                if (thumbCache.size() > 120) thumbCache.clear();
                thumbCache.put(it.path, bmp);
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private Bitmap hoverIconBitmap() {
        int size = dp(48);
        String icon = store.hoverIcon();
        if ("custom".equals(icon)) {
            File f = store.customIconFile();
            if (f.isFile()) {
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bmp != null) return bmp;
            }
            icon = "plus";
        }
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.09f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        float w = size, h = size;
        if ("menu".equals(icon)) {
            for (int i = 0; i < 3; i++) {
                float y = h * (0.30f + i * 0.20f);
                c.drawLine(w * 0.24f, y, w * 0.76f, y, p);
            }
        } else if ("grid".equals(icon)) {
            p.setStyle(Paint.Style.FILL);
            float s = w * 0.26f, gap = w * 0.10f, x0 = w * 0.19f, y0 = h * 0.19f;
            for (int r = 0; r < 2; r++) for (int col = 0; col < 2; col++) {
                c.drawRoundRect(new RectF(x0 + col * (s + gap), y0 + r * (s + gap),
                        x0 + col * (s + gap) + s, y0 + r * (s + gap) + s),
                        s * 0.25f, s * 0.25f, p);
            }
        } else if ("folder".equals(icon)) {
            p.setStyle(Paint.Style.FILL);
            Path path = new Path();
            path.moveTo(w * 0.14f, h * 0.72f);
            path.lineTo(w * 0.14f, h * 0.30f);
            path.quadTo(w * 0.14f, h * 0.22f, w * 0.22f, h * 0.22f);
            path.lineTo(w * 0.42f, h * 0.22f);
            path.lineTo(w * 0.52f, h * 0.34f);
            path.lineTo(w * 0.78f, h * 0.34f);
            path.quadTo(w * 0.86f, h * 0.34f, w * 0.86f, h * 0.42f);
            path.lineTo(w * 0.86f, h * 0.72f);
            path.quadTo(w * 0.86f, h * 0.80f, w * 0.78f, h * 0.80f);
            path.lineTo(w * 0.22f, h * 0.80f);
            path.quadTo(w * 0.14f, h * 0.80f, w * 0.14f, h * 0.72f);
            path.close();
            c.drawPath(path, p);
        } else if ("star".equals(icon)) {
            p.setStyle(Paint.Style.FILL);
            Path path = new Path();
            for (int i = 0; i < 10; i++) {
                double ang = Math.PI / 2 + i * Math.PI / 5;
                float r = (i % 2 == 0) ? w * 0.36f : w * 0.16f;
                float x = w / 2 + (float) (r * Math.cos(ang));
                float y = h / 2 - (float) (r * Math.sin(ang));
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, p);
        } else if ("chevron".equals(icon)) {
            Path path = new Path();
            path.moveTo(w * 0.26f, h * 0.62f);
            path.lineTo(w * 0.50f, h * 0.36f);
            path.lineTo(w * 0.74f, h * 0.62f);
            c.drawPath(path, p);
        } else if ("dots".equals(icon)) {
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 3; i++) {
                c.drawCircle(w / 2, h * (0.26f + i * 0.24f), w * 0.075f, p);
            }
        } else { // plus
            c.drawLine(w / 2, h * 0.24f, w / 2, h * 0.76f, p);
            c.drawLine(w * 0.24f, h / 2, w * 0.76f, h / 2, p);
        }
        return bmp;
    }

    // ---- loading ------------------------------------------------------------
    private List<File> storageRoots() {
        List<File> roots = new ArrayList<File>();
        File internal = Environment.getExternalStorageDirectory();
        roots.add(internal);
        try {
            StorageManager sm = (StorageManager) getSystemService(Context.STORAGE_SERVICE);
            if (sm != null) {
                for (StorageVolume v : sm.getStorageVolumes()) {
                    File dir = null;
                    if (Build.VERSION.SDK_INT >= 30) dir = v.getDirectory();
                    if (dir != null && !dir.equals(internal) && !roots.contains(dir)) roots.add(dir);
                }
            }
        } catch (Exception ignored) { }
        // Fallback: /storage/* entries
        File storage = new File("/storage");
        File[] kids = storage.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k.isDirectory() && !k.getName().equals("emulated")
                        && !k.getName().equals("self") && !roots.contains(k)
                        && k.canRead()) {
                    roots.add(k);
                }
            }
        }
        return roots;
    }


    // ---- SD / Disk write access via SAF --------------------------------------
    private File diskRootFor(String path) {
        if (path == null) return null;
        List<File> roots = storageRoots();
        File best = null;
        for (int i = 1; i < roots.size(); i++) {
            String r = roots.get(i).getAbsolutePath();
            if (path.equals(r) || path.startsWith(r + "/")) {
                if (best == null || r.length() > best.getAbsolutePath().length()) best = roots.get(i);
            }
        }
        return best;
    }

    private Uri safTreeUriFor(String path) {
        File root = diskRootFor(path);
        if (root == null) return null;
        String saved = store.get("saf_tree_" + root.getAbsolutePath(), null);
        if (saved == null || saved.isEmpty()) return null;
        Uri uri = Uri.parse(saved);
        try {
            for (android.content.UriPermission perm : getContentResolver().getPersistedUriPermissions()) {
                if (perm.getUri().equals(uri) && perm.isWritePermission()) return uri;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private boolean directWritable(String path) {
        try { return new File(path).canWrite(); } catch (Exception e) { return false; }
    }

    private boolean useSaf(String path) {
        return diskRootFor(path) != null && safTreeUriFor(path) != null && !directWritable(path);
    }

    private boolean needsDiskGrant(String path) {
        return diskRootFor(path) != null && safTreeUriFor(path) == null && !directWritable(path);
    }

    /** Returns true (and prompts) if a SAF grant is needed for any path. */
    private boolean promptDiskGrantIfNeeded(String... paths) {
        for (String path : paths) {
            if (path != null && needsDiskGrant(path)) {
                requestDiskGrant(path);
                return true;
            }
        }
        return false;
    }

    private void requestDiskGrant(final String path) {
        pendingDiskPath = path;
        new AlertDialog.Builder(this)
                .setTitle(s("disk_write_title"))
                .setMessage(s("disk_write_message"))
                .setPositiveButton(s("grant_access"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                    | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                            startActivityForResult(i, REQ_SAF_TREE);
                        } catch (Exception e) {
                            toast(s("failed") + ": " + e.getMessage());
                        }
                    }
                })
                .setNegativeButton(s("cancel"), null)
                .show();
    }

    private void handleSafTreeResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_SAF_TREE && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            Uri uri = data.getData();
            try {
                int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                getContentResolver().takePersistableUriPermission(uri, flags);
                File root = pendingDiskPath == null ? null : diskRootFor(pendingDiskPath);
                if (root != null) store.put("saf_tree_" + root.getAbsolutePath(), uri.toString());
                toast(s("disk_granted"));
                for (Panel p : panels) p.childrenCache.clear();
                if ("main".equals(screen)) loadPanel(panel(), true);
            } catch (Exception e) {
                toast(s("failed") + ": " + e.getMessage());
            }
        }
        pendingDiskPath = null;
    }

    private String[] safSegments(String path) {
        File root = diskRootFor(path);
        if (root == null) return new String[0];
        String rel = path.substring(root.getAbsolutePath().length());
        if (rel.startsWith("/")) rel = rel.substring(1);
        return rel.isEmpty() ? new String[0] : rel.split("/");
    }

    private String safChildDocId(Uri tree, String parentDocId, String name) {
        Cursor cur = null;
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId);
            cur = getContentResolver().query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (cur != null) {
                while (cur.moveToNext()) {
                    if (name.equals(cur.getString(1))) return cur.getString(0);
                }
            }
        } catch (Exception ignored) {
        } finally { if (cur != null) cur.close(); }
        return null;
    }

    private List<String[]> safChildren(Uri tree, String parentDocId) {
        List<String[]> out = new ArrayList<String[]>();
        Cursor cur = null;
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId);
            cur = getContentResolver().query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null);
            if (cur != null) {
                while (cur.moveToNext()) {
                    out.add(new String[]{cur.getString(0), cur.getString(1), cur.getString(2)});
                }
            }
        } catch (Exception ignored) {
        } finally { if (cur != null) cur.close(); }
        return out;
    }

    private String safDocIdForPath(String path, boolean createDirs) throws IOException {
        Uri tree = safTreeUriFor(path);
        if (tree == null) throw new IOException(s("disk_write_title"));
        String docId = DocumentsContract.getTreeDocumentId(tree);
        for (String seg : safSegments(path)) {
            String child = safChildDocId(tree, docId, seg);
            if (child == null) {
                if (!createDirs) return null;
                Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
                Uri created = DocumentsContract.createDocument(getContentResolver(), parentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR, seg);
                if (created == null) throw new IOException(s("failed") + ": " + seg);
                child = DocumentsContract.getDocumentId(created);
            }
            docId = child;
        }
        return docId;
    }

    private void safCreateEntry(String parentPath, String name, boolean folder) throws IOException {
        Uri tree = safTreeUriFor(parentPath);
        String parentDoc = safDocIdForPath(parentPath, true);
        if (safChildDocId(tree, parentDoc, name) != null) throw new IOException(s("already_exists"));
        Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, parentDoc);
        Uri created = DocumentsContract.createDocument(getContentResolver(), parentUri,
                folder ? DocumentsContract.Document.MIME_TYPE_DIR : mimeOf(name), name);
        if (created == null) throw new IOException(s("failed"));
    }

    private OutputStream safOpenOutput(String parentPath, String name) throws IOException {
        Uri tree = safTreeUriFor(parentPath);
        String parentDoc = safDocIdForPath(parentPath, true);
        String existing = safChildDocId(tree, parentDoc, name);
        Uri docUri;
        if (existing != null) {
            docUri = DocumentsContract.buildDocumentUriUsingTree(tree, existing);
        } else {
            Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, parentDoc);
            docUri = DocumentsContract.createDocument(getContentResolver(), parentUri,
                    mimeOf(name), name);
            if (docUri == null) throw new IOException(s("failed") + ": " + name);
        }
        OutputStream os = getContentResolver().openOutputStream(docUri, "wt");
        if (os == null) throw new IOException(s("failed") + ": " + name);
        return os;
    }

    private void safDeleteDoc(Uri tree, String docId) throws IOException {
        for (String[] child : safChildren(tree, docId)) {
            if (DocumentsContract.Document.MIME_TYPE_DIR.equals(child[2])) {
                safDeleteDoc(tree, child[0]);
            } else {
                DocumentsContract.deleteDocument(getContentResolver(),
                        DocumentsContract.buildDocumentUriUsingTree(tree, child[0]));
            }
        }
        if (!DocumentsContract.deleteDocument(getContentResolver(),
                DocumentsContract.buildDocumentUriUsingTree(tree, docId))) {
            throw new IOException(s("failed"));
        }
    }

    private void safDeletePath(String path) throws IOException {
        Uri tree = safTreeUriFor(path);
        String docId = safDocIdForPath(path, false);
        if (docId == null) throw new IOException(s("failed") + ": " + path);
        safDeleteDoc(tree, docId);
    }

    private void safRenamePath(String path, String newName) throws IOException {
        Uri tree = safTreeUriFor(path);
        String docId = safDocIdForPath(path, false);
        if (docId == null) throw new IOException(s("failed") + ": " + path);
        Uri renamed = DocumentsContract.renameDocument(getContentResolver(),
                DocumentsContract.buildDocumentUriUsingTree(tree, docId), newName);
        if (renamed == null) throw new IOException(s("failed"));
    }

    private List<Item> rootItems() {
        List<Item> roots = new ArrayList<Item>();
        List<File> vols = storageRoots();
        for (int i = 0; i < vols.size(); i++) {
            Item it = new Item();
            it.root = true; it.rootKind = i == 0 ? "internal" : "disk";
            it.dir = true; it.loc = LOC_LOCAL;
            it.path = vols.get(i).getAbsolutePath();
            it.name = i == 0 ? s("internal") : s("disk") + " • " + vols.get(i).getName();
            roots.add(it);
        }
        File ext = Environment.getExternalStorageDirectory();
        String[][] shortcuts = {
                {"Download", s("downloads")}, {"DCIM", "DCIM"},
                {"Documents", s("documents")}, {"Pictures", "Pictures"}};
        for (String[] sc : shortcuts) {
            File f = new File(ext, sc[0]);
            if (f.isDirectory()) {
                Item it = new Item();
                it.root = true; it.rootKind = "shortcut"; it.dir = true; it.loc = LOC_LOCAL;
                it.path = f.getAbsolutePath();
                it.name = sc[1];
                roots.add(it);
            }
        }
        Item apps = new Item();
        apps.root = true; apps.rootKind = "apps"; apps.dir = true; apps.loc = LOC_APPS;
        apps.path = "apps"; apps.name = s("apps");
        roots.add(apps);
        for (Store.Server srv : store.servers()) {
            Item it = new Item();
            it.root = true; it.rootKind = "ftp"; it.dir = true; it.loc = LOC_FTP;
            it.serverId = srv.id;
            it.path = srv.initialFolder == null || srv.initialFolder.isEmpty()
                    ? "/" : srv.initialFolder;
            it.name = "FTP • " + srv.label();
            roots.add(it);
        }
        return roots;
    }

    private List<Item> localChildren(String path) {
        List<Item> out = new ArrayList<Item>();
        File dir = new File(path);
        File[] kids = dir.listFiles();
        if (kids == null) return out;
        for (File f : kids) {
            if (!store.showHidden() && f.getName().startsWith(".")) continue;
            Item it = new Item();
            it.name = f.getName();
            it.path = f.getAbsolutePath();
            it.dir = f.isDirectory();
            it.size = f.isFile() ? f.length() : 0;
            it.modified = f.lastModified();
            it.loc = LOC_LOCAL;
            out.add(it);
        }
        return out;
    }

    private List<Item> appItems() {
        List<Item> out = new ArrayList<Item>();
        PackageManager pm = getPackageManager();
        List<PackageInfo> pkgs = pm.getInstalledPackages(0);
        for (PackageInfo pi : pkgs) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null) continue;
            Item it = new Item();
            it.loc = LOC_APPS;
            it.name = String.valueOf(ai.loadLabel(pm));
            it.path = pi.packageName;
            it.dir = false;
            it.sourceDir = ai.sourceDir;
            File apk = new File(ai.sourceDir);
            it.size = apk.length();
            it.modified = pi.lastUpdateTime;
            try { it.appIcon = ai.loadIcon(pm); } catch (Exception ignored) { }
            out.add(it);
        }
        return out;
    }

    private FtpClient connectFtp(Store.Server srv) throws IOException {
        FtpClient c = new FtpClient();
        c.connect(srv.host, srv.port, "ftps".equals(srv.protocol), srv.passive,
                srv.username, store.decrypt(srv.passwordEnc), srv.anonymous,
                srv.encoding, srv.timeout);
        return c;
    }

    private List<Item> ftpChildren(Store.Server srv, String path) throws IOException {
        FtpClient c = connectFtp(srv);
        try {
            List<Item> out = new ArrayList<Item>();
            for (FtpClient.Entry e : c.list(path)) {
                if (!store.showHidden() && e.name.startsWith(".")) continue;
                Item it = new Item();
                it.name = e.name;
                it.path = FtpClient.join(path, e.name);
                it.dir = e.dir;
                it.size = e.size;
                it.modified = e.modified;
                it.loc = LOC_FTP;
                it.serverId = srv.id;
                out.add(it);
            }
            return out;
        } finally {
            c.quit();
        }
    }

    private List<Item> childrenOf(Panel p, Item parent) throws IOException {
        if (parent.root && "apps".equals(parent.rootKind)) return appItems();
        if (parent.loc == LOC_FTP || (parent.root && "ftp".equals(parent.rootKind))) {
            Store.Server srv = store.serverById(parent.serverId);
            if (srv == null) throw new IOException(s("no_servers"));
            return ftpChildren(srv, parent.path);
        }
        if (parent.loc == LOC_APPS) return appItems();
        return localChildren(parent.path);
    }

    private void sortItems(Panel p, List<Item> items) {
        final String sort = p.sort;
        final boolean asc = p.sortAsc;
        Collections.sort(items, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                if (a.dir != b.dir) return a.dir ? -1 : 1;
                int r;
                if ("size".equals(sort)) r = Long.compare(a.size, b.size);
                else if ("date".equals(sort)) r = Long.compare(a.modified, b.modified);
                else if ("type".equals(sort)) r = extension(a.name).compareTo(extension(b.name));
                else r = a.name.compareToIgnoreCase(b.name);
                if (r == 0) r = a.name.compareToIgnoreCase(b.name);
                return asc ? r : -r;
            }
        });
    }

    private void loadPanel(final Panel p, final boolean force) {
        if ("main".equals(screen) && p == panel() && progressBar != null) {
            progressBar.setVisibility(View.VISIBLE);
        }
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    Item cur = new Item();
                    cur.loc = p.loc; cur.path = p.path; cur.serverId = p.serverId; cur.dir = true;
                    List<Item> kids = childrenOf(p, cur);
                    sortItems(p, kids);
                    p.items = kids;
                    p.loaded = true;
                    for (Item it : kids) p.known.put(it.key(), it);
                    p.childrenCache.put(cacheKey(p, cur), kids);
                    rebuildTree(p);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (progressBar != null) progressBar.setVisibility(View.GONE);
                            if ("main".equals(screen) && p == panel()) {
                                refreshHeader(); refreshList();
                            }
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (progressBar != null) progressBar.setVisibility(View.GONE);
                            toast(s("failed") + ": " + e.getMessage());
                            if ("main".equals(screen) && p == panel()) {
                                refreshHeader(); refreshList();
                            }
                        }
                    });
                }
            }
        });
    }

    private String cacheKey(Panel p, Item it) {
        return it.loc + "|" + (it.serverId == null ? "" : it.serverId) + "|" + it.path;
    }

    private void rebuildTree(Panel p) {
        List<Item> flat = new ArrayList<Item>();
        for (Item root : rootItems()) {
            root.depth = 0;
            root.expanded = p.expanded.contains(cacheKey(p, root));
            flat.add(root);
            p.known.put(root.key(), root);
            if (root.expanded) appendTreeChildren(p, root, flat, 1);
        }
        p.treeItems = flat;
    }

    private void appendTreeChildren(Panel p, Item parent, List<Item> flat, int depth) {
        List<Item> kids = p.childrenCache.get(cacheKey(p, parent));
        if (kids == null) return;
        for (Item it : kids) {
            it.depth = depth;
            it.expanded = p.expanded.contains(cacheKey(p, it));
            flat.add(it);
            p.known.put(it.key(), it);
            if (it.dir && it.expanded) appendTreeChildren(p, it, flat, depth + 1);
        }
    }

    private void toggleExpand(final Panel p, final Item it) {
        String key = cacheKey(p, it);
        if (p.expanded.contains(key)) {
            p.expanded.remove(key);
            rebuildTree(p);
            refreshList();
            return;
        }
        p.expanded.add(key);
        if (p.childrenCache.containsKey(key)) {
            rebuildTree(p);
            refreshList();
            return;
        }
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    List<Item> kids = childrenOf(p, it);
                    sortItems(p, kids);
                    p.childrenCache.put(cacheKey(p, it), kids);
                    rebuildTree(p);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (progressBar != null) progressBar.setVisibility(View.GONE);
                            if (p == panel()) refreshList();
                        }
                    });
                } catch (final Exception e) {
                    p.expanded.remove(cacheKey(p, it));
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (progressBar != null) progressBar.setVisibility(View.GONE);
                            toast(s("failed") + ": " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private void navigateTo(Panel p, Item it) {
        if (it.root && "apps".equals(it.rootKind)) {
            p.loc = LOC_APPS; p.path = "apps"; p.serverId = null;
        } else if (it.loc == LOC_FTP || (it.root && "ftp".equals(it.rootKind))) {
            p.loc = LOC_FTP; p.path = it.path; p.serverId = it.serverId;
        } else {
            p.loc = LOC_LOCAL; p.path = it.path; p.serverId = null;
        }
        p.selected.clear();
        p.loaded = false;
        if (p.loc == LOC_LOCAL) store.put("panel" + (p.id - 1) + "_path", p.path);
        loadPanel(p, true);
        refreshHeader();
    }

    private void onItemTap(Item it) {
        Panel p = panel();
        if (it.dir) {
            if (p.viewMode == VIEW_TREE) {
                boolean wasExpanded = p.expanded.contains(cacheKey(p, it));
                navigateTo(p, it);
                if (wasExpanded) {
                    p.expanded.remove(cacheKey(p, it));
                    rebuildTree(p);
                    refreshList();
                } else {
                    toggleExpand(p, it);
                }
            } else {
                navigateTo(p, it);
            }
            return;
        }
        // file: open it; if a selection is in progress, tap toggles selection
        String key = it.key();
        p.known.put(key, it);
        if (!p.selected.isEmpty()) {
            if (p.selected.contains(key)) p.selected.remove(key);
            else p.selected.add(key);
            refreshList();
            return;
        }
        openItem(it, false);
    }

    private List<Item> selectedItems(Panel p) {
        List<Item> out = new ArrayList<Item>();
        for (String key : p.selected) {
            Item it = p.known.get(key);
            if (it != null) out.add(it);
        }
        return out;
    }

    private String panelDestLabel(Panel p) {
        if (p.loc == LOC_FTP) {
            Store.Server srv = store.serverById(p.serverId);
            return panelName(p) + " › FTP › " + (srv == null ? "" : srv.label())
                    + " › " + p.path;
        }
        if (p.loc == LOC_APPS) return panelName(p) + " › " + s("apps");
        return panelName(p) + " › " + p.path;
    }

    // ---- dialogs / sheets -----------------------------------------------------
    private Dialog bottomSheet() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    private LinearLayout sheetBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(card());
        bg.setCornerRadii(new float[]{dp(24), dp(24), dp(24), dp(24), 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(dp(18), dp(16), dp(18), dp(18));
        return box;
    }

    private TextView menuRow(String icon, String label, boolean danger, View.OnClickListener l) {
        TextView t = tv((icon == null ? "" : icon + "  ") + label, store.fontSize(),
                danger ? 0xFFE02424 : textColor(), false);
        t.setPadding(dp(8), dp(7), dp(8), dp(7));
        t.setOnClickListener(l);
        return t;
    }

    private void showHoverMenu() {
        final Dialog d = bottomSheet();
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = sheetBox();
        scroll.addView(box);
        final String[] branch = {""};
        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        box.addView(content);

        final Runnable[] render = new Runnable[1];
        render[0] = new Runnable() {
            @Override public void run() {
                content.removeAllViews();
                String[][] cats = {
                        {"view", "◧", s("view")},
                        {"action", "⇥", s("action")},
                        {"panel", "⇄", s("panel_menu")},
                        {"search", "⌕", s("search_sort")},
                        {"config", "⚙", s("config")}};
                for (final String[] cat : cats) {
                    boolean open = branch[0].equals(cat[0]);
                    TextView head = tv(cat[1] + "  " + cat[2] + (open ? "   ▾" : "   ▸"),
                            store.fontSize(), textColor(), true);
                    head.setPadding(dp(8), dp(8), dp(8), dp(8));
                    head.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            branch[0] = branch[0].equals(cat[0]) ? "" : cat[0];
                            render[0].run();
                        }
                    });
                    content.addView(head);
                    if (!open) continue;
                    LinearLayout sub = new LinearLayout(MainActivity.this);
                    sub.setOrientation(LinearLayout.VERTICAL);
                    sub.setPadding(dp(34), 0, 0, dp(6));
                    if (cat[0].equals("view")) {
                        String[] names = {s("tree"), s("list"), s("thumbnail")};
                        for (int i = 0; i < 3; i++) {
                            final int mode = i;
                            String mark = panel().viewMode == i ? "  ● " + s("active") : "";
                            sub.addView(menuRow(null, names[i] + mark, false,
                                    new View.OnClickListener() {
                                        @Override public void onClick(View v) {
                                            panel().viewMode = mode;
                                            store.putInt("panel" + (panel().id - 1) + "_view", mode);
                                            d.dismiss();
                                            refreshList();
                                        }
                                    }));
                        }
                    } else if (cat[0].equals("action")) {
                        sub.addView(menuRow("⇥", s("action") + "…", false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        d.dismiss();
                                        showActionSheet();
                                    }
                                }));
                        sub.addView(menuRow("⧉", s("copy") + " → " + panelName(otherPanel()),
                                false, actListener(d, "copy")));
                        sub.addView(menuRow("⇥", s("move") + " → " + panelName(otherPanel()),
                                false, actListener(d, "move")));
                        sub.addView(menuRow("⌫", s("delete"), true, actListener(d, "delete")));
                        sub.addView(menuRow("✎", s("rename"), false, actListener(d, "rename")));
                        sub.addView(menuRow("+", s("new_folder"), false, actListener(d, "new_folder")));
                        sub.addView(menuRow("+", s("new_file"), false, actListener(d, "new_file")));
                        sub.addView(menuRow("▣", s("compress"), false, actListener(d, "compress")));
                    } else if (cat[0].equals("panel")) {
                        sub.addView(menuRow("⇄", s("switch_panel"), false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) { d.dismiss(); switchPanel(); }
                                }));
                        sub.addView(menuRow("⇅", s("swap_panels"), false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        d.dismiss();
                                        Panel a = panels[0];
                                        panels[0] = panels[1];
                                        panels[1] = a;
                                        int t = panels[0].id;
                                        panels[0].id = panels[1].id;
                                        panels[1].id = t;
                                        showMain();
                                        loadPanel(panel(), false);
                                    }
                                }));
                        sub.addView(menuRow("⇪", s("transfers"), false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) { d.dismiss(); showTransfers(); }
                                }));
                        sub.addView(menuRow("⏻", s("exit"), true,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) { d.dismiss(); confirmExit(); }
                                }));
                    } else if (cat[0].equals("search")) {
                        sub.addView(menuRow("⌕", s("search"), false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) { d.dismiss(); showSearchDialog(); }
                                }));
                        String[][] sorts = {{"name", s("sort_name")}, {"size", s("sort_size")},
                                {"date", s("sort_date")}, {"type", s("sort_type")}};
                        for (final String[] so : sorts) {
                            String mark = panel().sort.equals(so[0])
                                    ? (panel().sortAsc ? "  ▲" : "  ▼") : "";
                            sub.addView(menuRow(null, so[1] + mark, false,
                                    new View.OnClickListener() {
                                        @Override public void onClick(View v) {
                                            Panel p = panel();
                                            if (p.sort.equals(so[0])) p.sortAsc = !p.sortAsc;
                                            else { p.sort = so[0]; p.sortAsc = true; }
                                            store.put("panel" + (p.id - 1) + "_sort", p.sort);
                                            store.putBool("panel" + (p.id - 1) + "_asc", p.sortAsc);
                                            sortItems(p, p.items);
                                            p.childrenCache.clear();
                                            d.dismiss();
                                            loadPanel(p, true);
                                        }
                                    }));
                        }
                    } else if (cat[0].equals("config")) {
                        sub.addView(menuRow("⚙", s("config"), false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) { d.dismiss(); showConfig(); }
                                }));
                        sub.addView(menuRow("▦", s("ftp_config"), false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) { d.dismiss(); showConfig(); }
                                }));
                        sub.addView(menuRow("ⓘ", s("about"), false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) { d.dismiss(); showAbout(); }
                                }));
                    }
                    content.addView(sub);
                }
            }
        };
        render[0].run();
        d.setContentView(scroll);
        d.show();
        Window w = d.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private View.OnClickListener actListener(final Dialog d, final String action) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                doAction(action, null);
            }
        };
    }

    private void showContextMenu(final Item it) {
        Panel p = panel();
        if (!p.selected.contains(it.key())) {
            // long-press selects the item if nothing else is selected
            if (p.selected.isEmpty()) {
                p.selected.add(it.key());
                p.known.put(it.key(), it);
                refreshList();
            }
        }
        final Dialog d = bottomSheet();
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = sheetBox();
        scroll.addView(box);
        TextView title = tv(it.name, store.fontSize() + 2, textColor(), true);
        box.addView(title);
        TextView sub = tv(metaText(it) + " • " + it.path, 11, muted(), false);
        sub.setPadding(0, dp(3), 0, dp(10));
        box.addView(sub);
        if (it.dir && it.loc != LOC_APPS) {
            box.addView(menuRow("⌕", s("search_here"), false, new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); showSearchDialog(it); }
            }));
        }
        box.addView(menuRow("✓", panel().selected.contains(it.key()) ? s("deselect") : s("select"),
                false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Panel pp = panel();
                        if (pp.selected.contains(it.key())) pp.selected.remove(it.key());
                        else { pp.selected.add(it.key()); pp.known.put(it.key(), it); }
                        d.dismiss();
                        refreshList();
                    }
                }));
        if (!it.dir) {
            box.addView(menuRow("▶", s("open"), false, new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); openItem(it, false); }
            }));
            box.addView(menuRow("↗", s("open_with"), false, new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); openItem(it, true); }
            }));
            if (isTextFile(it.name) && it.loc == LOC_LOCAL) {
                box.addView(menuRow("✎", s("edit_text"), false, new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); showTextEditor(new File(it.path)); }
                }));
            }
            if ("zip".equals(extension(it.name)) && it.loc == LOC_LOCAL) {
                box.addView(menuRow("▣", s("zip_contents"), false, new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); showZip(new File(it.path)); }
                }));
                box.addView(menuRow("⇩", s("extract"), false, new View.OnClickListener() {
                    @Override public void onClick(View v) { d.dismiss(); extractZip(new File(it.path), null); }
                }));
            }
        }
        box.addView(menuRow("⧉", s("copy_other"), false, ctxAct(d, "copy")));
        box.addView(menuRow("⇥", s("move_other"), false, ctxAct(d, "move")));
        box.addView(menuRow("✎", s("rename"), false, ctxAct(d, "rename")));
        if (!it.dir && it.loc == LOC_LOCAL) {
            box.addView(menuRow("↗", s("share"), false, new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); shareItems(selectedOr(it)); }
            }));
        }
        if (it.loc == LOC_APPS) {
            box.addView(menuRow("⇩", s("backup_apk"), false, ctxAct(d, "copy")));
        }
        box.addView(menuRow("▣", s("compress"), false, ctxAct(d, "compress")));
        box.addView(menuRow("⌫", s("delete"), true, ctxAct(d, "delete")));
        box.addView(menuRow("ⓘ", s("properties"), false, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); showProperties(it); }
        }));
        d.setContentView(scroll);
        d.show();
        Window w = d.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private View.OnClickListener ctxAct(final Dialog d, final String action) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); doAction(action, null); }
        };
    }

    private List<Item> selectedOr(Item it) {
        List<Item> sel = selectedItems(panel());
        if (sel.isEmpty()) {
            sel = new ArrayList<Item>();
            sel.add(it);
        }
        return sel;
    }

    /** Action bottom sheet with destination, like the approved mockup. */
    private void showActionSheet() {
        List<Item> sel = selectedItems(panel());
        if (sel.isEmpty()) { toast(s("select_first")); return; }
        final Dialog d = bottomSheet();
        LinearLayout box = sheetBox();
        long total = 0;
        for (Item it : sel) total += it.size;
        box.addView(tv(sel.size() + " " + s("selected") + " • " + formatSize(total),
                store.fontSize() + 2, textColor(), true));
        TextView names = tv(joinNames(sel), 11, muted(), false);
        names.setPadding(0, dp(3), 0, dp(12));
        box.addView(names);
        LinearLayout dest = new LinearLayout(this);
        dest.setOrientation(LinearLayout.HORIZONTAL);
        dest.setGravity(Gravity.CENTER_VERTICAL);
        dest.setBackground(roundedBg(bg(), 14));
        dest.setPadding(dp(12), dp(11), dp(12), dp(11));
        TextView destText = tv(panelDestLabel(otherPanel()), store.fontSize() - 1, textColor(), true);
        destText.setSingleLine(true);
        destText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        dest.addView(destText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dest.addView(tv(s("destination"), 11, muted(), false));
        box.addView(dest);

        String[][] acts = {
                {s("copy"), "⧉", "copy"}, {s("move"), "⇥", "move"},
                {s("rename"), "✎", "rename"}, {s("share"), "↗", "share"},
                {s("compress"), "▣", "compress"}, {s("properties"), "ⓘ", "properties"},
                {s("open"), "▶", "open"}, {s("delete"), "⌫", "delete"}};
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, dp(14), 0, 0);
        for (int r = 0; r < 2; r++) {
            LinearLayout rowL = new LinearLayout(this);
            rowL.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 4; c++) {
                final String[] a = acts[r * 4 + c];
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView ic = tv(a[1], 20, "delete".equals(a[2]) ? 0xFFE02424 : accent(), true);
                ic.setGravity(Gravity.CENTER);
                int bgc = "delete".equals(a[2]) ? 0x1FE02424
                        : Color.argb(30, Color.red(accent()), Color.green(accent()), Color.blue(accent()));
                ic.setBackground(roundedBg(bgc, 16));
                cell.addView(ic, new LinearLayout.LayoutParams(dp(44), dp(44)));
                TextView lab = tv(a[0], 11, textColor(), true);
                lab.setGravity(Gravity.CENTER);
                lab.setPadding(0, dp(5), 0, dp(8));
                cell.addView(lab);
                cell.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        d.dismiss();
                        doAction(a[2], null);
                    }
                });
                rowL.addView(cell, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            grid.addView(rowL);
        }
        box.addView(grid);
        Button confirm = button(s("copy") + " → " + panelName(otherPanel()), true);
        confirm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); doAction("copy", null); }
        });
        LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        confirmLp.topMargin = dp(10);
        box.addView(confirm, confirmLp);
        Button cancel = button(s("cancel"), false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        box.addView(cancel);
        d.setContentView(box);
        d.show();
        Window w = d.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private String joinNames(List<Item> items) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < items.size() && i < 3; i++) {
            if (i > 0) b.append(", ");
            b.append(items.get(i).name);
        }
        if (items.size() > 3) b.append("…");
        return b.toString();
    }

    private void inputDialog(String title, String initial, final InputCallback cb) {
        final EditText input = new EditText(this);
        input.setText(initial);
        input.setSelectAllOnFocus(true);
        input.setTextColor(textColor());
        input.setTypeface(typeface());
        int pad = dp(20);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(pad, dp(8), pad, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(wrap)
                .setPositiveButton(s("ok"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        cb.onInput(input.getText().toString().trim());
                    }
                })
                .setNegativeButton(s("cancel"), null)
                .show();
    }

    private interface InputCallback { void onInput(String value); }

    private void confirmDialog(String message, final Runnable onYes) {
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton(s("ok"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { onYes.run(); }
                })
                .setNegativeButton(s("cancel"), null)
                .show();
    }

    // ---- actions --------------------------------------------------------------
    private void doAction(String action, Item single) {
        Panel p = panel();
        List<Item> sel = selectedItems(p);
        if ("new_folder".equals(action) || "new_file".equals(action)) {
            if (p.loc == LOC_LOCAL && promptDiskGrantIfNeeded(p.path)) return;
            final boolean folder = "new_folder".equals(action);
            inputDialog(folder ? s("new_folder") : s("new_file"), "", new InputCallback() {
                @Override public void onInput(String name) {
                    if (!validName(name)) { toast(s("invalid_name")); return; }
                    createEntry(panel(), name, folder);
                }
            });
            return;
        }
        if (sel.isEmpty()) {
            if ("copy".equals(action) || "move".equals(action)) { showActionSheet(); return; }
            toast(s("select_first"));
            return;
        }
        if ("copy".equals(action) || "move".equals(action)) {
            final boolean move = "move".equals(action);
            final Panel dest = otherPanel();
            if (dest.loc == LOC_LOCAL && promptDiskGrantIfNeeded(dest.path)) return;
            if (move) {
                for (Item it : sel) {
                    if (it.loc == LOC_LOCAL && promptDiskGrantIfNeeded(it.path)) return;
                }
            }
            if (dest.loc == LOC_APPS) { toast(s("failed") + ": " + s("apps")); return; }
            if (move && p.loc == LOC_APPS) { toast(s("backup_apk")); }
            String msg = String.format(move ? s("confirm_move") : s("confirm_copy"), sel.size())
                    + "\n" + panelDestLabel(dest) + "?";
            confirmDialog(msg, new Runnable() {
                @Override public void run() { startCopyMove(move); }
            });
        } else if ("delete".equals(action)) {
            if (p.loc == LOC_APPS) { toast(s("failed")); return; }
            for (Item it : sel) {
                if (it.loc == LOC_LOCAL && promptDiskGrantIfNeeded(it.path)) return;
            }
            confirmDialog(String.format(s("confirm_delete"), sel.size()), new Runnable() {
                @Override public void run() { startDelete(); }
            });
        } else if ("rename".equals(action)) {
            if (sel.size() != 1) { toast(s("select_first")); return; }
            final Item it = sel.get(0);
            if (it.loc == LOC_LOCAL && promptDiskGrantIfNeeded(it.path)) return;
            inputDialog(s("rename"), it.name, new InputCallback() {
                @Override public void onInput(String name) {
                    if (!validName(name)) { toast(s("invalid_name")); return; }
                    renameItem(panel(), it, name);
                }
            });
        } else if ("compress".equals(action)) {
            if (p.loc == LOC_LOCAL && promptDiskGrantIfNeeded(p.path)) return;
            String base = sel.size() == 1 ? stripExt(sel.get(0).name) : "archive";
            inputDialog(s("compress"), base + ".zip", new InputCallback() {
                @Override public void onInput(String name) {
                    if (!validName(name)) { toast(s("invalid_name")); return; }
                    if (!name.toLowerCase(Locale.US).endsWith(".zip")) name += ".zip";
                    startCompress(name);
                }
            });
        } else if ("share".equals(action)) {
            shareItems(sel);
        } else if ("properties".equals(action)) {
            showProperties(sel.get(0));
        } else if ("open".equals(action)) {
            if (!sel.get(0).dir) openItem(sel.get(0), false);
        }
    }

    private boolean validName(String name) {
        return name != null && !name.isEmpty() && !name.contains("/") && !name.contains("\\")
                && !name.equals(".") && !name.equals("..");
    }

    private String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private void createEntry(final Panel p, final String name, final boolean folder) {
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (p.loc == LOC_FTP) {
                        Store.Server srv = store.serverById(p.serverId);
                        FtpClient c = connectFtp(srv);
                        try {
                            String target = FtpClient.join(p.path, name);
                            if (folder) c.mkdir(target);
                            else c.upload(new java.io.ByteArrayInputStream(new byte[0]),
                                    target, 0, null, null, null);
                        } finally { c.quit(); }
                    } else if (p.loc == LOC_LOCAL) {
                        if (useSaf(p.path)) {
                            safCreateEntry(p.path, name, folder);
                        } else {
                            File f = new File(p.path, name);
                            if (f.exists()) throw new IOException(s("already_exists"));
                            boolean ok = folder ? f.mkdirs() : f.createNewFile();
                            if (!ok) throw new IOException(s("failed"));
                        }
                    } else {
                        throw new IOException(s("failed"));
                    }
                    p.childrenCache.clear();
                    ui.post(new Runnable() {
                        @Override public void run() {
                            loadPanel(p, true);
                            if (!folder && p.loc == LOC_LOCAL) {
                                showTextEditor(new File(p.path, name));
                            }
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (p.loc == LOC_LOCAL && promptDiskGrantIfNeeded(p.path)) return;
                            toast(s("failed") + ": " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private void renameItem(final Panel p, final Item it, final String name) {
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (it.loc == LOC_FTP) {
                        Store.Server srv = store.serverById(it.serverId);
                        FtpClient c = connectFtp(srv);
                        try {
                            c.rename(it.path, FtpClient.join(FtpClient.parentOf(it.path), name));
                        } finally { c.quit(); }
                    } else if (it.loc == LOC_LOCAL) {
                        if (useSaf(it.path)) {
                            safRenamePath(it.path, name);
                        } else {
                            File dest = new File(new File(it.path).getParentFile(), name);
                            if (dest.exists()) throw new IOException(s("already_exists"));
                            if (!new File(it.path).renameTo(dest)) throw new IOException(s("failed"));
                        }
                    } else {
                        throw new IOException(s("failed"));
                    }
                    p.selected.clear();
                    p.childrenCache.clear();
                    ui.post(new Runnable() {
                        @Override public void run() { loadPanel(p, true); }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() { toast(s("failed") + ": " + e.getMessage()); }
                    });
                }
            }
        });
    }

    // ---- notifications ----------------------------------------------------------
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel("transfers") == null) {
                NotificationChannel ch = new NotificationChannel("transfers",
                        s("transfers"), NotificationManager.IMPORTANCE_LOW);
                ch.setDescription(s("upload_queue"));
                nm.createNotificationChannel(ch);
            }
        }
    }

    private void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !notifPermissionAsked
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            notifPermissionAsked = true;
            try {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 20);
            } catch (Exception ignored) { }
        }
    }

    private void notifyTransfer(Transfer t) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) return;
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            createNotificationChannel();
            boolean ongoing = t.status == 0 || t.status == 1 || t.status == 2;
            int queued = 0;
            for (Transfer x : transfers) if (x.status == 0) queued++;
            String text;
            if (t.status == 3) text = s("completed") + " • " + formatSize(t.done);
            else if (t.status == 4) text = s("failed") + (t.error == null ? "" : ": " + t.error);
            else if (t.status == 5) text = s("cancel");
            else if (t.status == 0) text = s("queued") + (queued > 1 ? " • " + queued : "");
            else if (t.total > 0) text = (100 * t.done / Math.max(1, t.total)) + "% • "
                    + formatSize(t.done) + " / " + formatSize(t.total)
                    + (queued > 0 ? " • " + s("queued") + " " + queued : "");
            else text = formatSize(t.done);
            Intent open = new Intent(this, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, t.notifId, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, "transfers")
                    : new Notification.Builder(this);
            b.setSmallIcon(t.status == 4 ? android.R.drawable.stat_notify_error
                    : t.status == 3 ? android.R.drawable.stat_sys_download_done
                    : android.R.drawable.stat_sys_download)
                    .setContentTitle(t.title)
                    .setContentText(text)
                    .setSubText(t.sub)
                    .setContentIntent(pi)
                    .setOngoing(ongoing)
                    .setAutoCancel(!ongoing)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(true);
            if (ongoing) {
                if (t.total > 0) b.setProgress(1000, (int) (1000 * t.done / t.total), false);
                else b.setProgress(0, 0, true);
            }
            nm.notify(t.notifId, b.build());
            t.lastNotif = System.currentTimeMillis();
            t.lastNotifPct = t.total > 0 ? (int) (100 * t.done / t.total) : -1;
        } catch (Exception ignored) { }
    }

    // ---- transfers ------------------------------------------------------------
    private interface TransferJob { void run(Transfer t) throws Exception; }

    private void enqueueTransfer(String title, String sub, long total, final TransferJob job) {
        final Transfer t = new Transfer();
        t.title = title;
        t.sub = sub;
        t.total = total;
        t.status = 0;
        t.notifId = nextNotifId++;
        transfers.add(0, t);
        ensureNotificationPermission();
        notifyTransfer(t);
        toast(title + " • " + s("queued"));
        transferExec.execute(new Runnable() {
            @Override public void run() {
                t.status = 1;
                t.startTime = System.currentTimeMillis();
                t.lastTime = t.startTime;
                notifyTransfer(t);
                refreshTransfersSoon();
                try {
                    job.run(t);
                    t.status = t.cancel.get() ? 5 : 3;
                    if (t.total > 0 && t.status == 3) t.done = t.total;
                } catch (Exception e) {
                    if (t.cancel.get() || "Cancelled".equals(e.getMessage())) t.status = 5;
                    else { t.status = 4; t.error = e.getMessage(); }
                }
                notifyTransfer(t);
                refreshTransfersSoon();
                ui.post(new Runnable() {
                    @Override public void run() {
                        for (Panel p : panels) p.childrenCache.clear();
                        if ("main".equals(screen)) loadPanel(panel(), true);
                        if (t.status == 3) toast(s("done") + ": " + t.title);
                        else if (t.status == 4) toast(s("failed") + ": " + t.error);
                    }
                });
            }
        });
    }

    private void updateProgress(Transfer t, long done) {
        t.done = done;
        int pct = t.total > 0 ? (int) (100 * done / t.total) : -1;
        if (System.currentTimeMillis() - t.lastNotif >= 1000 && pct != t.lastNotifPct) {
            notifyTransfer(t);
        }
        long now = System.currentTimeMillis();
        if (now - t.lastTime >= 500) {
            t.speed = (done - t.lastDone) * 1000.0 / Math.max(1, now - t.lastTime);
            t.lastDone = done;
            t.lastTime = now;
            refreshTransfersSoon();
        }
    }

    private BaseAdapter transferAdapter;
    private void refreshTransfersSoon() {
        ui.post(new Runnable() {
            @Override public void run() {
                if ("transfers".equals(screen) && transferAdapter != null) {
                    transferAdapter.notifyDataSetChanged();
                }
            }
        });
    }

    private void showTransfers() {
        screen = "transfers";
        LinearLayout col = screenColumn(s("transfers"), s("upload_queue"));
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setPadding(dp(14), dp(6), dp(14), dp(20));
        transferAdapter = new BaseAdapter() {
            @Override public int getCount() { return transfers.size(); }
            @Override public Transfer getItem(int i) { return transfers.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                final Transfer t = getItem(pos);
                LinearLayout cardBox = new LinearLayout(MainActivity.this);
                cardBox.setOrientation(LinearLayout.VERTICAL);
                cardBox.setBackground(roundedBg(card(), 18));
                cardBox.setPadding(dp(14), dp(12), dp(14), dp(12));
                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cardLp.bottomMargin = dp(10);
                cardBox.setLayoutParams(cardLp);
                cardBox.addView(tv(t.title, store.fontSize(), textColor(), true));
                cardBox.addView(tv(t.sub, 11, muted(), false));
                ProgressBar bar = new ProgressBar(MainActivity.this, null,
                        android.R.attr.progressBarStyleHorizontal);
                bar.setMax(1000);
                bar.setProgress(t.total > 0 ? (int) (1000 * t.done / t.total)
                        : (t.status == 3 ? 1000 : 0));
                LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
                barLp.topMargin = dp(10);
                cardBox.addView(bar, barLp);
                String info;
                if (t.status == 3) info = s("completed") + " • " + formatSize(t.done);
                else if (t.status == 4) info = s("failed") + ": " + t.error;
                else if (t.status == 5) info = s("cancel");
                else if (t.status == 0) info = s("queued");
                else {
                    info = formatSize(t.done) + (t.total > 0 ? " / " + formatSize(t.total) : "")
                            + " • " + formatSize((long) t.speed) + "/s";
                    if (t.total > t.done && t.speed > 0) {
                        info += " • " + Math.max(1, Math.round((t.total - t.done) / t.speed)) + "s";
                    }
                    if (t.pause.get()) info += " • " + s("pause");
                }
                LinearLayout foot = new LinearLayout(MainActivity.this);
                foot.setOrientation(LinearLayout.HORIZONTAL);
                foot.setGravity(Gravity.CENTER_VERTICAL);
                foot.setPadding(0, dp(6), 0, 0);
                foot.addView(tv(info, 11, muted(), false), new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (t.status == 0 || t.status == 1) {
                    Button pauseBtn = button(t.pause.get() ? s("resume") : s("pause"), false);
                    pauseBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            t.pause.set(!t.pause.get());
                            t.status = t.pause.get() ? 2 : 1;
                            transferAdapter.notifyDataSetChanged();
                        }
                    });
                    foot.addView(pauseBtn);
                    Button cancelBtn = button(s("cancel"), false);
                    cancelBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            t.cancel.set(true);
                            t.pause.set(false);
                        }
                    });
                    foot.addView(cancelBtn);
                }
                cardBox.addView(foot);
                return cardBox;
            }
        };
        lv.setAdapter(transferAdapter);
        col.addView(lv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (transfers.isEmpty()) {
            TextView empty = tv(s("no_transfers"), store.fontSize(), muted(), false);
            empty.setGravity(Gravity.CENTER);
            col.addView(empty);
        }
        setContentView(col);
        // periodic refresh while visible
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if ("transfers".equals(screen)) {
                    transferAdapter.notifyDataSetChanged();
                    ui.postDelayed(this, 700);
                }
            }
        }, 700);
    }

    private LinearLayout screenColumn(String title, String subtitle) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(bg());
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(8), dp(12), dp(6));
        Button back = new Button(this);
        back.setText("‹");
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        back.setTextColor(textColor());
        back.setBackground(roundedBg(card(), 12));
        back.setPadding(0, 0, 0, 0);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, 0, 0);
        TextView t = tv(title, store.fontSize() + 4, textColor(), true);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(t);
        if (subtitle != null) {
            TextView st = tv(subtitle, 11, muted(), false);
            st.setSingleLine(true);
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            titles.addView(st);
        }
        header.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(header);
        return col;
    }

    // ---- copy / move / delete / compress ---------------------------------------
    private static class JobCtx {
        FtpClient srcFtp, destFtp;
        void close() {
            if (srcFtp != null) srcFtp.quit();
            if (destFtp != null && destFtp != srcFtp) destFtp.quit();
        }
    }

    private long totalSize(List<Item> items) {
        long total = 0;
        for (Item it : items) {
            if (it.dir && it.loc == LOC_LOCAL) total += dirSize(new File(it.path));
            else total += it.size;
        }
        return total;
    }

    private long dirSize(File f) {
        if (f.isFile()) return f.length();
        long total = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) total += dirSize(k);
        return total;
    }

    private void startCopyMove(final boolean move) {
        final Panel src = panel();
        final Panel dest = otherPanel();
        final List<Item> sel = selectedItems(src);
        if (sel.isEmpty()) return;
        // overwrite check (local destination is synchronous; FTP checked in job)
        if (dest.loc == LOC_LOCAL) {
            for (Item it : sel) {
                String name = it.loc == LOC_APPS ? it.path + ".apk" : it.name;
                if (new File(dest.path, name).exists()) {
                    confirmDialog(name + " " + s("overwrite"), new Runnable() {
                        @Override public void run() { enqueueCopyMove(move, src, dest, sel); }
                    });
                    return;
                }
            }
        }
        enqueueCopyMove(move, src, dest, sel);
    }

    private void enqueueCopyMove(final boolean move, final Panel src, final Panel dest,
                                 final List<Item> sel) {
        final long total = totalSize(sel);
        String title = (move ? s("move") : s("copy")) + " " + sel.size() + " → "
                + panelName(dest);
        enqueueTransfer(title, panelDestLabel(dest), total, new TransferJob() {
            @Override public void run(Transfer t) throws Exception {
                JobCtx ctx = new JobCtx();
                long[] done = {0};
                try {
                    for (Item it : sel) {
                        copyItem(ctx, it, dest, dest.path, t, done);
                        if (move && it.loc != LOC_APPS) deleteSource(ctx, it);
                    }
                } finally {
                    ctx.close();
                }
                ui.post(new Runnable() {
                    @Override public void run() { src.selected.clear(); }
                });
            }
        });
    }

    private FtpClient srcClient(JobCtx ctx, Item it) throws IOException {
        if (ctx.srcFtp == null || !ctx.srcFtp.isConnected()) {
            ctx.srcFtp = connectFtp(store.serverById(it.serverId));
        }
        return ctx.srcFtp;
    }

    private FtpClient destClient(JobCtx ctx, Panel dest) throws IOException {
        if (ctx.destFtp == null || !ctx.destFtp.isConnected()) {
            ctx.destFtp = connectFtp(store.serverById(dest.serverId));
        }
        return ctx.destFtp;
    }

    private void copyItem(JobCtx ctx, Item it, Panel dest, String destDir,
                          Transfer t, long[] done) throws Exception {
        String name = it.loc == LOC_APPS ? it.path + ".apk" : it.name;
        if (it.dir) {
            // create destination folder, recurse
            String newDestDir;
            if (dest.loc == LOC_FTP) {
                newDestDir = FtpClient.join(destDir, name);
                try { destClient(ctx, dest).mkdir(newDestDir); } catch (Exception ignored) { }
            } else {
                File df = new File(destDir, name);
                if (useSaf(destDir)) {
                    safDocIdForPath(df.getAbsolutePath(), true);
                } else {
                    df.mkdirs();
                }
                newDestDir = df.getAbsolutePath();
            }
            List<Item> kids;
            if (it.loc == LOC_FTP) {
                kids = new ArrayList<Item>();
                for (FtpClient.Entry e : srcClient(ctx, it).list(it.path)) {
                    Item k = new Item();
                    k.name = e.name; k.path = FtpClient.join(it.path, e.name);
                    k.dir = e.dir; k.size = e.size; k.modified = e.modified;
                    k.loc = LOC_FTP; k.serverId = it.serverId;
                    kids.add(k);
                }
            } else {
                kids = localChildren(it.path);
            }
            for (Item k : kids) copyItem(ctx, k, dest, newDestDir, t, done);
            return;
        }
        // single file
        final long base = done[0];
        FtpClient.Progress prog = new FtpClient.Progress() {
            @Override public void onProgress(long d, long tot) { updateProgress(t, base + d); }
        };
        if (dest.loc == LOC_FTP) {
            String remote = FtpClient.join(destDir, name);
            if (it.loc == LOC_FTP) {
                File tmp = File.createTempFile("laci", ".tmp", getCacheDir());
                try {
                    OutputStream os = new BufferedOutputStream(new FileOutputStream(tmp));
                    srcClient(ctx, it).download(it.path, os, it.size, prog, t.cancel, t.pause);
                    os.close();
                    InputStream is = new BufferedInputStream(new FileInputStream(tmp));
                    destClient(ctx, dest).upload(is, remote, tmp.length(), null, t.cancel, t.pause);
                    is.close();
                } finally { tmp.delete(); }
            } else {
                File srcFile = new File(it.loc == LOC_APPS ? it.sourceDir : it.path);
                InputStream is = new BufferedInputStream(new FileInputStream(srcFile));
                destClient(ctx, dest).upload(is, remote, srcFile.length(), prog, t.cancel, t.pause);
                is.close();
            }
        } else if (useSaf(destDir)) {
            OutputStream os = new BufferedOutputStream(safOpenOutput(destDir, name));
            try {
                if (it.loc == LOC_FTP) {
                    srcClient(ctx, it).download(it.path, os, it.size, prog, t.cancel, t.pause);
                } else {
                    File srcFile = new File(it.loc == LOC_APPS ? it.sourceDir : it.path);
                    InputStream is = new BufferedInputStream(new FileInputStream(srcFile));
                    copyStream(is, os, t, done);
                    is.close();
                    return;
                }
            } finally { os.close(); }
        } else {
            File destFile = new File(destDir, name);
            if (it.loc == LOC_FTP) {
                OutputStream os = new BufferedOutputStream(new FileOutputStream(destFile));
                srcClient(ctx, it).download(it.path, os, it.size, prog, t.cancel, t.pause);
                os.close();
            } else {
                File srcFile = new File(it.loc == LOC_APPS ? it.sourceDir : it.path);
                copyLocalFile(srcFile, destFile, t, done);
                return;
            }
        }
        done[0] = base + it.size;
        updateProgress(t, done[0]);
    }

    private void copyStream(InputStream is, OutputStream os, Transfer t, long[] done)
            throws IOException {
        byte[] buf = new byte[65536];
        int n;
        long base = done[0];
        long copied = 0;
        while ((n = is.read(buf)) > 0) {
            while (t.pause.get() && !t.cancel.get()) {
                try { Thread.sleep(200); } catch (InterruptedException e) { throw new IOException("Interrupted"); }
            }
            if (t.cancel.get()) throw new IOException("Cancelled");
            os.write(buf, 0, n);
            copied += n;
            updateProgress(t, base + copied);
        }
        done[0] = base + copied;
    }

    private void copyLocalFile(File src, File dest, Transfer t, long[] done) throws IOException {
        InputStream is = new BufferedInputStream(new FileInputStream(src));
        OutputStream os = new BufferedOutputStream(new FileOutputStream(dest));
        byte[] buf = new byte[65536];
        int n;
        long base = done[0];
        long copied = 0;
        while ((n = is.read(buf)) > 0) {
            while (t.pause.get() && !t.cancel.get()) {
                try { Thread.sleep(200); } catch (InterruptedException e) { throw new IOException("Interrupted"); }
            }
            if (t.cancel.get()) {
                is.close(); os.close();
                throw new IOException("Cancelled");
            }
            os.write(buf, 0, n);
            copied += n;
            updateProgress(t, base + copied);
        }
        is.close();
        os.close();
        dest.setLastModified(src.lastModified());
        done[0] = base + copied;
    }

    private void deleteSource(JobCtx ctx, Item it) throws IOException {
        if (it.loc == LOC_FTP) {
            srcClient(ctx, it).deleteRecursive(it.path, it.dir);
        } else if (it.loc == LOC_LOCAL) {
            deleteLocal(new File(it.path));
        }
    }

    private void deleteLocal(File f) throws IOException {
        if (useSaf(f.getAbsolutePath())) {
            safDeletePath(f.getAbsolutePath());
            return;
        }
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteLocal(k);
        }
        if (!f.delete()) throw new IOException(s("failed") + ": " + f.getName());
    }

    private void startDelete() {
        final Panel src = panel();
        final List<Item> sel = selectedItems(src);
        enqueueTransfer(s("delete") + " " + sel.size(), panelDestLabel(src), 0,
                new TransferJob() {
                    @Override public void run(Transfer t) throws Exception {
                        JobCtx ctx = new JobCtx();
                        try {
                            for (Item it : sel) {
                                if (t.cancel.get()) throw new IOException("Cancelled");
                                deleteSource(ctx, it);
                            }
                        } finally { ctx.close(); }
                        ui.post(new Runnable() {
                            @Override public void run() { src.selected.clear(); }
                        });
                    }
                });
    }

    private void startCompress(final String zipName) {
        final Panel src = panel();
        final List<Item> sel = selectedItems(src);
        final long total = totalSize(sel);
        enqueueTransfer(s("compress") + " → " + zipName, panelDestLabel(src), total,
                new TransferJob() {
                    @Override public void run(Transfer t) throws Exception {
                        File tmpZip = new File(getCacheDir(), zipName);
                        JobCtx ctx = new JobCtx();
                        long[] done = {0};
                        try {
                            ZipOutputStream zos = new ZipOutputStream(
                                    new BufferedOutputStream(new FileOutputStream(tmpZip)));
                            for (Item it : sel) zipAdd(ctx, zos, it, it.name, t, done);
                            zos.close();
                            if (src.loc == LOC_FTP) {
                                InputStream is = new BufferedInputStream(new FileInputStream(tmpZip));
                                destClient(ctx, src).upload(is, FtpClient.join(src.path, zipName),
                                        tmpZip.length(), null, t.cancel, t.pause);
                                is.close();
                            } else if (useSaf(src.path)) {
                                OutputStream os = new BufferedOutputStream(
                                        safOpenOutput(src.path, zipName));
                                InputStream is = new BufferedInputStream(new FileInputStream(tmpZip));
                                long[] d2 = {done[0]};
                                try { copyStream(is, os, t, d2); } finally { is.close(); os.close(); }
                            } else {
                                File dest = new File(src.path, zipName);
                                long[] d2 = {done[0]};
                                copyLocalFile(tmpZip, dest, t, d2);
                            }
                        } finally {
                            ctx.close();
                            tmpZip.delete();
                        }
                        ui.post(new Runnable() {
                            @Override public void run() { src.selected.clear(); }
                        });
                    }
                });
    }

    private void zipAdd(JobCtx ctx, ZipOutputStream zos, Item it, String entryName,
                        Transfer t, long[] done) throws Exception {
        if (it.dir) {
            zos.putNextEntry(new ZipEntry(entryName + "/"));
            zos.closeEntry();
            List<Item> kids;
            if (it.loc == LOC_FTP) {
                kids = new ArrayList<Item>();
                for (FtpClient.Entry e : srcClient(ctx, it).list(it.path)) {
                    Item k = new Item();
                    k.name = e.name; k.path = FtpClient.join(it.path, e.name);
                    k.dir = e.dir; k.size = e.size; k.loc = LOC_FTP; k.serverId = it.serverId;
                    kids.add(k);
                }
            } else {
                kids = localChildren(it.path);
            }
            for (Item k : kids) zipAdd(ctx, zos, k, entryName + "/" + k.name, t, done);
            return;
        }
        zos.putNextEntry(new ZipEntry(entryName));
        if (it.loc == LOC_FTP) {
            final long base = done[0];
            srcClient(ctx, it).download(it.path, zos, it.size, new FtpClient.Progress() {
                @Override public void onProgress(long d, long tot) { updateProgress(t, base + d); }
            }, t.cancel, t.pause);
            done[0] = base + it.size;
        } else {
            File f = new File(it.loc == LOC_APPS ? it.sourceDir : it.path);
            InputStream is = new BufferedInputStream(new FileInputStream(f));
            byte[] buf = new byte[65536];
            int n;
            while ((n = is.read(buf)) > 0) {
                if (t.cancel.get()) { is.close(); throw new IOException("Cancelled"); }
                zos.write(buf, 0, n);
                done[0] += n;
                updateProgress(t, done[0]);
            }
            is.close();
        }
        zos.closeEntry();
    }

    private void extractZip(final File zip, final String onlyEntry) {
        final File destDir = zip.getParentFile();
        enqueueTransfer(s("extract") + " " + zip.getName(), destDir.getAbsolutePath(), zip.length(),
                new TransferJob() {
                    @Override public void run(Transfer t) throws Exception {
                        ZipInputStream zis = new ZipInputStream(
                                new BufferedInputStream(new FileInputStream(zip)));
                        ZipEntry e;
                        long done = 0;
                        byte[] buf = new byte[65536];
                        while ((e = zis.getNextEntry()) != null) {
                            if (onlyEntry != null && !onlyEntry.equals(e.getName())) continue;
                            File out = new File(destDir, e.getName());
                            // zip-slip protection
                            String canonDest = destDir.getCanonicalPath();
                            if (!out.getCanonicalPath().startsWith(canonDest)) continue;
                            if (e.isDirectory()) {
                                if (useSaf(destDir.getAbsolutePath())) {
                                    safDocIdForPath(out.getAbsolutePath(), true);
                                } else {
                                    out.mkdirs();
                                }
                            } else {
                                OutputStream os;
                                if (useSaf(destDir.getAbsolutePath())) {
                                    String parent = out.getParentFile() == null
                                            ? destDir.getAbsolutePath()
                                            : out.getParentFile().getAbsolutePath();
                                    os = new BufferedOutputStream(safOpenOutput(parent, out.getName()));
                                } else {
                                    if (out.getParentFile() != null) out.getParentFile().mkdirs();
                                    os = new BufferedOutputStream(new FileOutputStream(out));
                                }
                                int n;
                                while ((n = zis.read(buf)) > 0) {
                                    if (t.cancel.get()) { os.close(); throw new IOException("Cancelled"); }
                                    os.write(buf, 0, n);
                                    done += n;
                                    updateProgress(t, done);
                                }
                                os.close();
                            }
                            zis.closeEntry();
                        }
                        zis.close();
                    }
                });
    }

    // ---- open / share -----------------------------------------------------------
    private String mimeOf(String name) {
        String ext = extension(name);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime == null ? "application/octet-stream" : mime;
    }

    private void openItem(Item it, boolean chooser) {
        if (it.loc == LOC_APPS) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(it.path);
            if (launch != null) startActivity(launch);
            else toast(s("no_app_open"));
            return;
        }
        if (it.loc == LOC_FTP) {
            // download to cache, then open
            final Item item = it;
            toast(s("loading"));
            io.execute(new Runnable() {
                @Override public void run() {
                    try {
                        File tmp = new File(getCacheDir(), item.name);
                        FtpClient c = connectFtp(store.serverById(item.serverId));
                        try {
                            OutputStream os = new BufferedOutputStream(new FileOutputStream(tmp));
                            c.download(item.path, os, item.size, null, null, null);
                            os.close();
                        } finally { c.quit(); }
                        ui.post(new Runnable() {
                            @Override public void run() { openLocalFile(tmp, chooser); }
                        });
                    } catch (final Exception e) {
                        ui.post(new Runnable() {
                            @Override public void run() { toast(s("failed") + ": " + e.getMessage()); }
                        });
                    }
                }
            });
            return;
        }
        File f = new File(it.path);
        if (!chooser && "zip".equals(extension(it.name))) { showZip(f); return; }
        if (!chooser && isTextFile(it.name) && f.length() < 2 * 1024 * 1024) { showTextEditor(f); return; }
        openLocalFile(f, chooser);
    }

    private void openLocalFile(final File f, boolean chooser) {
        final String ext = extension(f.getName());
        final Intent base = new Intent(Intent.ACTION_VIEW);
        base.setDataAndType(ShareProvider.uriFor(f), mimeOf(f.getName()));
        base.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!chooser) {
            String remembered = store.get("openwith_" + ext, null);
            if (remembered != null) {
                ComponentName cn = ComponentName.unflattenFromString(remembered);
                if (cn != null) {
                    try {
                        Intent i = new Intent(base);
                        i.setComponent(cn);
                        startActivity(i);
                        return;
                    } catch (Exception e) {
                        store.put("openwith_" + ext, "");
                    }
                }
            }
        }
        List<ResolveInfo> handlers = new ArrayList<ResolveInfo>();
        try {
            for (ResolveInfo ri : getPackageManager().queryIntentActivities(base, 0)) {
                if (!getPackageName().equals(ri.activityInfo.packageName)) handlers.add(ri);
            }
        } catch (Exception ignored) { }
        if (handlers.isEmpty()) { toast(s("no_app_open")); return; }
        if (handlers.size() == 1 && !chooser) {
            try {
                Intent i = new Intent(base);
                i.setComponent(new ComponentName(handlers.get(0).activityInfo.packageName,
                        handlers.get(0).activityInfo.name));
                startActivity(i);
            } catch (Exception e) { toast(s("no_app_open")); }
            return;
        }
        final Dialog d = bottomSheet();
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = sheetBox();
        scroll.addView(box);
        box.addView(tv(s("open_with"), store.fontSize() + 2, textColor(), true));
        TextView sub = tv(f.getName(), 11, muted(), false);
        sub.setPadding(0, dp(3), 0, dp(6));
        box.addView(sub);
        final CheckBox remember = new CheckBox(this);
        remember.setText(s("remember_choice"));
        remember.setChecked(true);
        remember.setTextColor(textColor());
        remember.setTypeface(typeface());
        box.addView(remember);
        final PackageManager pm = getPackageManager();
        for (final ResolveInfo ri : handlers) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(7), dp(6), dp(7));
            ImageView icon = new ImageView(this);
            try { icon.setImageDrawable(ri.loadIcon(pm)); } catch (Exception ignored) { }
            row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
            TextView label = tv(String.valueOf(ri.loadLabel(pm)), store.fontSize(), textColor(), false);
            label.setPadding(dp(10), 0, 0, 0);
            row.addView(label);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ComponentName cn = new ComponentName(ri.activityInfo.packageName,
                            ri.activityInfo.name);
                    if (remember.isChecked()) {
                        store.put("openwith_" + ext, cn.flattenToString());
                    }
                    d.dismiss();
                    try {
                        Intent i = new Intent(base);
                        i.setComponent(cn);
                        startActivity(i);
                    } catch (Exception e) { toast(s("no_app_open")); }
                }
            });
            box.addView(row);
        }
        d.setContentView(scroll);
        d.show();
        Window w = d.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void shareItems(List<Item> items) {
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (Item it : items) {
            if (it.loc == LOC_LOCAL && !it.dir) uris.add(ShareProvider.uriFor(new File(it.path)));
            else if (it.loc == LOC_APPS) uris.add(ShareProvider.uriFor(new File(it.sourceDir)));
        }
        if (uris.isEmpty()) { toast(s("select_first")); return; }
        Intent i;
        if (uris.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            i.setType(mimeOf(items.get(0).name));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            i.setType("*/*");
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, s("share")));
        } catch (Exception e) {
            toast(s("no_app_open"));
        }
    }

    // ---- properties ---------------------------------------------------------------
    private void showProperties(final Item it) {
        screen = "properties";
        propItem = it;
        LinearLayout col = screenColumn(s("properties"), it.name);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(6), dp(14), dp(28));
        scroll.addView(body);
        col.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Bitmap thumb = loadThumb(it);
        if (thumb != null) {
            ImageView preview = new ImageView(this);
            preview.setImageBitmap(thumb);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.setBackground(roundedBg(card(), 20));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(190));
            lp.bottomMargin = dp(14);
            body.addView(preview, lp);
        }
        final LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setBackground(roundedBg(card(), 18));
        details.setPadding(dp(8), dp(8), dp(8), dp(8));
        body.addView(details);

        addKv(details, s("type"), it.dir ? s("folder")
                : mimeOf(it.name) + " (." + extension(it.name) + ")");
        final TextView sizeVal = addKv(details, s("size"),
                it.dir ? (it.loc == LOC_LOCAL ? s("calculating") : "-")
                        : formatSize(it.size) + " (" + it.size + " bytes)");
        addKv(details, s("location"), it.path);
        if (isImage(extension(it.name)) && it.loc == LOC_LOCAL) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(it.path, o);
            if (o.outWidth > 0) addKv(details, s("dimensions"), o.outWidth + " × " + o.outHeight + " px");
        }
        if (it.modified > 0) {
            addKv(details, s("modified"), new SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.US)
                    .format(new Date(it.modified)));
        }
        if (it.loc == LOC_LOCAL) {
            File f = new File(it.path);
            addKv(details, s("permissions"),
                    (f.canRead() ? "r" : "-") + (f.canWrite() ? "w" : "-")
                            + (f.canExecute() ? "x" : "-")
                            + (f.isHidden() ? " (hidden)" : ""));
        }
        final TextView hashVal = addKv(details, "SHA-256",
                it.dir ? "-" : s("calculating"));
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(14), 0, 0);
        Button copyPath = button(s("copy_path"), false);
        copyPath.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("path", it.path));
                toast(s("copied"));
            }
        });
        btnRow.addView(copyPath, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!it.dir) {
            Button openBtn = button(s("open"), true);
            openBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openItem(it, false); }
            });
            LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            openLp.leftMargin = dp(10);
            btnRow.addView(openBtn, openLp);
        }
        body.addView(btnRow);
        setContentView(col);

        io.execute(new Runnable() {
            @Override public void run() {
                if (it.dir && it.loc == LOC_LOCAL) {
                    final long sz = dirSize(new File(it.path));
                    ui.post(new Runnable() {
                        @Override public void run() { sizeVal.setText(formatSize(sz)); }
                    });
                }
                if (!it.dir) {
                    try {
                        MessageDigest md = MessageDigest.getInstance("SHA-256");
                        InputStream is;
                        FtpClient c = null;
                        if (it.loc == LOC_FTP) {
                            c = connectFtp(store.serverById(it.serverId));
                            final java.io.PipedOutputStream pos = new java.io.PipedOutputStream();
                            final java.io.PipedInputStream pis = new java.io.PipedInputStream(pos, 65536);
                            final FtpClient fc = c;
                            Thread th = new Thread(new Runnable() {
                                @Override public void run() {
                                    try { fc.download(it.path, pos, it.size, null, null, null); }
                                    catch (Exception ignored) { }
                                    try { pos.close(); } catch (Exception ignored) { }
                                }
                            });
                            th.start();
                            is = pis;
                        } else {
                            is = new BufferedInputStream(new FileInputStream(
                                    it.loc == LOC_APPS ? it.sourceDir : it.path));
                        }
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = is.read(buf)) > 0) md.update(buf, 0, n);
                        is.close();
                        if (c != null) c.quit();
                        StringBuilder hex = new StringBuilder();
                        for (byte b : md.digest()) hex.append(String.format("%02x", b));
                        final String hash = hex.toString();
                        ui.post(new Runnable() {
                            @Override public void run() {
                                hashVal.setText(hash);
                                hashVal.setOnClickListener(new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        ClipboardManager cm = (ClipboardManager)
                                                getSystemService(Context.CLIPBOARD_SERVICE);
                                        cm.setPrimaryClip(ClipData.newPlainText("sha256", hash));
                                        toast(s("copied"));
                                    }
                                });
                            }
                        });
                    } catch (Exception e) {
                        ui.post(new Runnable() {
                            @Override public void run() { hashVal.setText("-"); }
                        });
                    }
                }
            }
        });
    }

    private TextView addKv(LinearLayout parent, String key, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(8), dp(9), dp(8), dp(9));
        TextView k = tv(key, store.fontSize() - 1, muted(), false);
        k.setWidth(dp(112));
        row.addView(k);
        TextView v = tv(value, store.fontSize() - 1, textColor(), false);
        row.addView(v, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
        return v;
    }

    // ---- text editor ---------------------------------------------------------------
    private void showTextEditor(final File f) {
        if (f.length() > 2 * 1024 * 1024) { toast(s("too_large_text")); return; }
        screen = "text";
        textFile = f;
        LinearLayout col = screenColumn(s("text_editor"), f.getAbsolutePath());
        textEdit = new EditText(this);
        textEdit.setGravity(Gravity.TOP | Gravity.START);
        textEdit.setTextColor(textColor());
        textEdit.setTypeface(Typeface.MONOSPACE);
        textEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, store.fontSize());
        textEdit.setBackgroundColor(card());
        textEdit.setPadding(dp(16), dp(14), dp(16), dp(14));
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            InputStream is = new BufferedInputStream(new FileInputStream(f));
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            textOriginal = new String(bos.toByteArray(), Charset.forName("UTF-8"));
        } catch (Exception e) {
            textOriginal = "";
            toast(s("failed") + ": " + e.getMessage());
        }
        textEdit.setText(textOriginal);
        col.addView(textEdit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Button saveBtn = button(s("save"), true);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveText(); }
        });
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.setMargins(dp(14), dp(10), dp(14), dp(14));
        col.addView(saveBtn, saveLp);
        setContentView(col);
    }

    private void saveText() {
        try {
            OutputStream os = new BufferedOutputStream(new FileOutputStream(textFile));
            os.write(textEdit.getText().toString().getBytes(Charset.forName("UTF-8")));
            os.close();
            textOriginal = textEdit.getText().toString();
            toast(s("saved"));
        } catch (Exception e) {
            toast(s("failed") + ": " + e.getMessage());
        }
    }

    private void confirmDiscardText() {
        new AlertDialog.Builder(this)
                .setMessage(s("unsaved"))
                .setPositiveButton(s("discard"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        textOriginal = textEdit.getText().toString();
                        onBackPressed();
                    }
                })
                .setNegativeButton(s("keep_editing"), null)
                .show();
    }

    // ---- ZIP browse ------------------------------------------------------------------
    private void showZip(final File zip) {
        screen = "zip";
        zipFile = zip;
        LinearLayout col = screenColumn(s("zip_contents"), zip.getAbsolutePath());
        final List<Item> entries = new ArrayList<Item>();
        try {
            java.util.zip.ZipFile zf = new java.util.zip.ZipFile(zip);
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                Item it = new Item();
                it.name = e.getName();
                it.path = e.getName();
                it.dir = e.isDirectory();
                it.size = e.getSize();
                it.modified = e.getTime();
                entries.add(it);
            }
            zf.close();
        } catch (Exception e) {
            toast(s("failed") + ": " + e.getMessage());
        }
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return entries.size(); }
            @Override public Item getItem(int i) { return entries.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                Item it = getItem(pos);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(9), dp(16), dp(9));
                row.addView(iconView(it, zdp(26)));
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(dp(10), 0, 0, 0);
                TextView name = tv(it.name, store.fontSize(), textColor(), false);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(name);
                texts.addView(tv(it.dir ? s("folder") : formatSize(it.size),
                        Math.max(10, store.fontSize() - 3), muted(), false));
                row.addView(texts, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                return row;
            }
        });
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                Item it = entries.get(pos);
                if (!it.dir) extractZip(zip, it.path);
            }
        });
        col.addView(lv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Button extractAll = button(s("extract_all"), true);
        extractAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { extractZip(zip, null); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(14), dp(10), dp(14), dp(14));
        col.addView(extractAll, lp);
        setContentView(col);
    }

    // ---- search ------------------------------------------------------------------------
    private boolean matchesQuery(String name, String q) {
        String n = name.toLowerCase(Locale.US);
        if (q.contains("*") || q.contains("?")) {
            StringBuilder rx = new StringBuilder("^");
            for (int i = 0; i < q.length(); i++) {
                char ch = q.charAt(i);
                if (ch == '*') rx.append(".*");
                else if (ch == '?') rx.append('.');
                else rx.append(java.util.regex.Pattern.quote(String.valueOf(ch)));
            }
            rx.append('$');
            return n.matches(rx.toString());
        }
        return n.contains(q);
    }

    private void showSearchDialog() { showSearchDialog(null); }

    private void showSearchDialog(final Item rootItem) {
        String title = rootItem == null ? s("search")
                : s("search_here") + ": " + rootItem.name;
        inputDialog(title, "", new InputCallback() {
            @Override public void onInput(final String query) {
                if (query.isEmpty()) return;
                searchQuery = query;
                toast(s("loading"));
                final Panel p = panel();
                final String q = query.toLowerCase(Locale.US);
                io.execute(new Runnable() {
                    @Override public void run() {
                        final List<Item> results = new ArrayList<Item>();
                        try {
                            int loc = rootItem != null ? rootItem.loc : p.loc;
                            String basePath = rootItem != null ? rootItem.path : p.path;
                            String serverId = rootItem != null ? rootItem.serverId : p.serverId;
                            if (loc == LOC_FTP) {
                                Panel sp = new Panel();
                                sp.loc = LOC_FTP; sp.path = basePath; sp.serverId = serverId;
                                FtpClient c = connectFtp(store.serverById(serverId));
                                try {
                                    searchFtp(c, sp, basePath, q, results, 0);
                                } finally { c.quit(); }
                            } else if (loc == LOC_LOCAL) {
                                searchLocal(new File(basePath), q, results, 0);
                            } else {
                                for (Item it : appItems()) {
                                    if (matchesQuery(it.name, q)) results.add(it);
                                }
                            }
                        } catch (final Exception e) {
                            ui.post(new Runnable() {
                                @Override public void run() { toast(s("failed") + ": " + e.getMessage()); }
                            });
                        }
                        ui.post(new Runnable() {
                            @Override public void run() {
                                searchResults = results;
                                showSearchResults();
                            }
                        });
                    }
                });
            }
        });
    }

    private void searchLocal(File dir, String q, List<Item> out, int depth) {
        if (out.size() >= 500 || depth > 12) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (!store.showHidden() && f.getName().startsWith(".")) continue;
            if (matchesQuery(f.getName(), q)) {
                Item it = new Item();
                it.name = f.getName(); it.path = f.getAbsolutePath();
                it.dir = f.isDirectory(); it.size = f.isFile() ? f.length() : 0;
                it.modified = f.lastModified(); it.loc = LOC_LOCAL;
                out.add(it);
                if (out.size() >= 500) return;
            }
            if (f.isDirectory()) searchLocal(f, q, out, depth + 1);
        }
    }

    private void searchFtp(FtpClient c, Panel p, String path, String q,
                           List<Item> out, int depth) throws IOException {
        if (out.size() >= 500 || depth > 6) return;
        for (FtpClient.Entry e : c.list(path)) {
            String full = FtpClient.join(path, e.name);
            if (matchesQuery(e.name, q)) {
                Item it = new Item();
                it.name = e.name; it.path = full; it.dir = e.dir;
                it.size = e.size; it.modified = e.modified;
                it.loc = LOC_FTP; it.serverId = p.serverId;
                out.add(it);
                if (out.size() >= 500) return;
            }
            if (e.dir) searchFtp(c, p, full, q, out, depth + 1);
        }
    }

    private void showSearchResults() {
        screen = "search";
        LinearLayout col = screenColumn(s("search_results"),
                "\"" + searchQuery + "\" • " + searchResults.size());
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return searchResults.size(); }
            @Override public Item getItem(int i) { return searchResults.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                Item it = getItem(pos);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(9), dp(16), dp(9));
                row.addView(iconView(it, zdp(26)));
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(dp(10), 0, 0, 0);
                TextView name = tv(it.name, store.fontSize(), textColor(), false);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(name);
                TextView path = tv(it.path, Math.max(10, store.fontSize() - 3), muted(), false);
                path.setSingleLine(true);
                path.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(path);
                row.addView(texts, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                return row;
            }
        });
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                Item it = searchResults.get(pos);
                Panel panel = panel();
                panel.known.put(it.key(), it);
                if (it.dir) {
                    showMain();
                    navigateTo(panel, it);
                } else {
                    panel.selected.clear();
                    panel.selected.add(it.key());
                    showMain();
                    // jump to parent folder
                    Item parent = new Item();
                    parent.loc = it.loc; parent.serverId = it.serverId; parent.dir = true;
                    parent.path = it.loc == LOC_FTP ? FtpClient.parentOf(it.path)
                            : new File(it.path).getParent();
                    navigateTo(panel, parent);
                    panel.selected.add(it.key());
                }
            }
        });
        col.addView(lv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(col);
    }

    // ---- config ---------------------------------------------------------------------
    private final Map<String, EditText> ftpFields = new HashMap<String, EditText>();
    private ScrollView configScroll;
    private int configScrollY;

    private LinearLayout sectionBox(String title, String icon) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(roundedBg(card(), 18));
        box.setPadding(dp(12), dp(10), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        box.setLayoutParams(lp);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView ic = tv(icon, 15, accent(), true);
        ic.setGravity(Gravity.CENTER);
        int c = accent();
        ic.setBackground(roundedBg(Color.argb(30, Color.red(c), Color.green(c), Color.blue(c)), 10));
        head.addView(ic, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView t = tv(title, store.fontSize() + 1, textColor(), true);
        t.setPadding(dp(9), 0, 0, 0);
        head.addView(t);
        box.addView(head);
        return box;
    }

    private TextView cfgLabel(String text) {
        TextView t = tv(text.toUpperCase(Locale.US), 10, muted(), true);
        t.setPadding(dp(4), dp(13), dp(4), dp(6));
        return t;
    }

    private EditText cfgInput(String key, String value, String hint, boolean password) {
        EditText e = new EditText(this);
        e.setText(value == null ? "" : value);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(textColor());
        e.setHintTextColor(muted());
        e.setTypeface(typeface());
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, store.fontSize());
        GradientDrawable g = roundedBg(bg(), 12);
        g.setStroke(dp(1), line());
        e.setBackground(g);
        e.setPadding(dp(12), dp(11), dp(12), dp(11));
        if (password && !showPassword) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        if (key != null) ftpFields.put(key, e);
        return e;
    }

    private View toggleRow(String label, String sub, boolean on, final Runnable onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = roundedBg(bg(), 12);
        g.setStroke(dp(1), line());
        row.setBackground(g);
        row.setPadding(dp(12), dp(11), dp(12), dp(11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(tv(label, store.fontSize(), textColor(), false));
        if (sub != null) texts.addView(tv(sub, 11, muted(), false));
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pill = tv("", 12, Color.WHITE, true);
        pill.setBackground(roundedBg(on ? accent() : line(), 99));
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(dp(44), dp(25));
        pill.setLayoutParams(pillLp);
        // knob
        FrameLayout track = new FrameLayout(this);
        track.setBackground(roundedBg(on ? accent() : line(), 99));
        View knob = new View(this);
        knob.setBackground(roundedBg(Color.WHITE, 99));
        FrameLayout.LayoutParams knobLp = new FrameLayout.LayoutParams(dp(19), dp(19));
        knobLp.gravity = Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START);
        knobLp.leftMargin = dp(3);
        knobLp.rightMargin = dp(3);
        track.addView(knob, knobLp);
        row.addView(track, new LinearLayout.LayoutParams(dp(44), dp(25)));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onToggle.run(); }
        });
        return row;
    }

    private View stepperRow(int value, String unit, String sub, final int delta,
                            final IntCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(3), dp(4), dp(3));
        Button minus = button("−", false);
        minus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cb.onValue(-delta); }
        });
        row.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView val = tv(value + unit, store.fontSize(), textColor(), true);
        val.setGravity(Gravity.CENTER);
        mid.addView(val);
        if (sub != null) {
            TextView st = tv(sub, 10, muted(), false);
            st.setGravity(Gravity.CENTER);
            mid.addView(st);
        }
        row.addView(mid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button plus = button("+", false);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cb.onValue(delta); }
        });
        row.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        return row;
    }

    private interface IntCallback { void onValue(int delta); }

    private Button dropdownButton(String label, String previewAa, String fontStack) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setText((previewAa == null ? "" : previewAa + "  ") + label + "   ▾");
        b.setTextColor(textColor());
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, store.fontSize());
        b.setTypeface(typeface());
        GradientDrawable g = roundedBg(bg(), 12);
        g.setStroke(dp(1), line());
        b.setBackground(g);
        b.setPadding(dp(12), dp(11), dp(12), dp(11));
        return b;
    }

    private void showConfig() {
        screen = "config";
        if (editingServer == null) {
            List<Store.Server> servers = store.servers();
            if (!servers.isEmpty()) {
                editingServer = servers.get(0);
                editingPassword = store.decrypt(editingServer.passwordEnc);
            } else {
                editingServer = new Store.Server();
                editingPassword = "";
            }
        }
        LinearLayout col = screenColumn(s("config"), "Global");
        configScroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(6), dp(14), dp(28));
        configScroll.addView(body);
        col.addView(configScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        body.addView(ftpConfigSection());
        body.addView(appearanceSection());
        body.addView(hoverSection());
        LinearLayout misc = sectionBox(s("config"), "⚙");
        misc.addView(toggleRow(s("hidden_files"), null, store.showHidden(), new Runnable() {
            @Override public void run() {
                store.putBool("showHidden", !store.showHidden());
                for (Panel p : panels) p.childrenCache.clear();
                rebuildConfig();
            }
        }));
        Button reset = button(s("reset_appearance"), false);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                collectFtpForm();
                store.resetAppearance();
                rebuildConfig();
            }
        });
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resetLp.topMargin = dp(12);
        misc.addView(reset, resetLp);
        Button about = button(s("about"), false);
        about.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { collectFtpForm(); showAbout(); }
        });
        LinearLayout.LayoutParams aboutLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aboutLp.topMargin = dp(10);
        misc.addView(about, aboutLp);
        body.addView(misc);
        setContentView(col);
        if (configScrollY > 0) {
            configScroll.post(new Runnable() {
                @Override public void run() { configScroll.scrollTo(0, configScrollY); }
            });
        }
    }

    private void rebuildConfig() {
        if (configScroll != null) configScrollY = configScroll.getScrollY();
        showConfig();
    }

    // ---- about ----------------------------------------------------------------
    private String appVersionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (info.versionName != null) return info.versionName;
        } catch (Exception ignored) { }
        return "1.1";
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast(s("no_app_open"));
        }
    }

    private View aboutLinkButton(String label, final String url, boolean primary) {
        Button b = button(label, primary);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl(url); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private void aboutInfoRow(LinearLayout box, String label, String value) {
        TextView l = tv(label.toUpperCase(Locale.US), 10, muted(), true);
        l.setPadding(dp(4), dp(13), dp(4), dp(3));
        box.addView(l);
        TextView v = tv(value, store.fontSize(), textColor(), false);
        v.setPadding(dp(4), 0, dp(4), 0);
        box.addView(v);
    }

    private void showAbout() {
        screen = "about";
        LinearLayout col = screenColumn(s("about"), "Laci File " + appVersionName());
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(6), dp(14), dp(28));
        scroll.addView(body);
        col.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout box = sectionBox("Laci File", "ⓘ");
        TextView desc = tv("Lightweight file manager, no ads, no tracking.",
                store.fontSize(), textColor(), true);
        desc.setPadding(dp(4), dp(10), dp(4), 0);
        box.addView(desc);
        aboutInfoRow(box, s("version"), appVersionName() + " (" + BuildInfo.VERSION_CODE + ")");
        aboutInfoRow(box, s("build_date"), BuildInfo.BUILD_DATE_TIME);
        aboutInfoRow(box, s("developer"), DEVELOPER_NAME);
        aboutInfoRow(box, s("license"), "GPL-3.0-or-later");
        TextView privacy = tv(s("about_privacy"), 12, muted(), false);
        privacy.setPadding(dp(4), dp(14), dp(4), 0);
        box.addView(privacy);
        TextView note = tv(s("about_contact_note"), 12, muted(), false);
        note.setPadding(dp(4), dp(8), dp(4), dp(4));
        box.addView(note);
        box.addView(aboutLinkButton(s("github_repo"), GITHUB_REPO_URL, true));
        box.addView(aboutLinkButton(s("report_issue"), GITHUB_ISSUES_URL, false));
        TextView copyright = tv("© 2026 " + DEVELOPER_NAME, 12, muted(), false);
        copyright.setGravity(Gravity.CENTER);
        copyright.setPadding(dp(4), dp(16), dp(4), dp(4));
        box.addView(copyright);
        body.addView(box);
        setContentView(col);
    }

    private void collectFtpForm() {
        if (editingServer == null) return;
        if (ftpFields.containsKey("name")) editingServer.name = ftpFields.get("name").getText().toString().trim();
        if (ftpFields.containsKey("host")) editingServer.host = ftpFields.get("host").getText().toString().trim();
        if (ftpFields.containsKey("port")) {
            try { editingServer.port = Integer.parseInt(ftpFields.get("port").getText().toString().trim()); }
            catch (Exception e) { editingServer.port = 21; }
        }
        if (ftpFields.containsKey("username")) editingServer.username = ftpFields.get("username").getText().toString().trim();
        if (ftpFields.containsKey("password")) editingPassword = ftpFields.get("password").getText().toString();
        if (ftpFields.containsKey("initial")) editingServer.initialFolder = ftpFields.get("initial").getText().toString().trim();
        if (ftpFields.containsKey("encoding")) editingServer.encoding = ftpFields.get("encoding").getText().toString().trim();
        if (ftpFields.containsKey("timeout")) {
            try { editingServer.timeout = Integer.parseInt(ftpFields.get("timeout").getText().toString().trim()); }
            catch (Exception e) { editingServer.timeout = 30; }
        }
    }

    private View ftpConfigSection() {
        final Store.Server srv = editingServer;
        LinearLayout box = sectionBox(s("ftp_config"), "▦");
        box.addView(cfgLabel(s("saved_server")));
        Button serverDd = dropdownButton(srv.label().isEmpty() ? s("new_server") : srv.label(), null, null);
        serverDd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                collectFtpForm();
                final List<Store.Server> servers = store.servers();
                List<String> labels = new ArrayList<String>();
                for (Store.Server x : servers) labels.add(x.label());
                labels.add(s("new_server"));
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(s("saved_server"))
                        .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                if (which < servers.size()) {
                                    editingServer = servers.get(which);
                                    editingPassword = store.decrypt(editingServer.passwordEnc);
                                } else {
                                    editingServer = new Store.Server();
                                    editingPassword = "";
                                }
                                ftpFields.clear();
                                rebuildConfig();
                            }
                        })
                        .show();
            }
        });
        box.addView(serverDd);

        box.addView(cfgLabel(s("protocol")));
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(roundedBg(bg(), 12));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] protos = {"ftp", "ftps"};
        String[] protoLabels = {"FTP", "FTPS (TLS)"};
        for (int i = 0; i < 2; i++) {
            final String proto = protos[i];
            Button b = new Button(this);
            b.setText(protoLabels[i]);
            b.setAllCaps(false);
            boolean on = proto.equals(srv.protocol);
            b.setTextColor(on ? Color.WHITE : muted());
            b.setTypeface(typeface());
            b.setBackground(on ? roundedBg(accent(), 9) : null);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    collectFtpForm();
                    editingServer.protocol = proto;
                    rebuildConfig();
                }
            });
            seg.addView(b, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        box.addView(seg);

        box.addView(cfgLabel(s("server_name")));
        box.addView(cfgInput("name", srv.name, "serverku", false));
        LinearLayout hostPort = new LinearLayout(this);
        hostPort.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout hostCol = new LinearLayout(this);
        hostCol.setOrientation(LinearLayout.VERTICAL);
        hostCol.addView(cfgLabel(s("server_address")));
        hostCol.addView(cfgInput("host", srv.host, "ftp.example.com", false));
        hostPort.addView(hostCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout portCol = new LinearLayout(this);
        portCol.setOrientation(LinearLayout.VERTICAL);
        portCol.setPadding(dp(10), 0, 0, 0);
        portCol.addView(cfgLabel(s("port")));
        EditText portInput = cfgInput("port", String.valueOf(srv.port), "21", false);
        portInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        portCol.addView(portInput);
        hostPort.addView(portCol, new LinearLayout.LayoutParams(dp(104),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(hostPort);

        box.addView(toggleRow(s("anon"), s("anon_sub"), srv.anonymous, new Runnable() {
            @Override public void run() {
                collectFtpForm();
                editingServer.anonymous = !editingServer.anonymous;
                rebuildConfig();
            }
        }));
        box.addView(cfgLabel(s("username")));
        EditText userInput = cfgInput("username", srv.username, "username", false);
        userInput.setEnabled(!srv.anonymous);
        userInput.setAlpha(srv.anonymous ? 0.45f : 1f);
        box.addView(userInput);
        box.addView(cfgLabel(s("password")));
        FrameLayout passWrap = new FrameLayout(this);
        EditText passInput = cfgInput("password", editingPassword, "password", true);
        passInput.setEnabled(!srv.anonymous);
        passInput.setAlpha(srv.anonymous ? 0.45f : 1f);
        passInput.setPadding(dp(12), dp(11), dp(64), dp(11));
        passWrap.addView(passInput);
        Button eye = new Button(this);
        eye.setText(showPassword ? s("hide") : s("show"));
        eye.setAllCaps(false);
        eye.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        eye.setTextColor(muted());
        eye.setBackground(null);
        FrameLayout.LayoutParams eyeLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eyeLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        eye.setLayoutParams(eyeLp);
        eye.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                collectFtpForm();
                showPassword = !showPassword;
                rebuildConfig();
            }
        });
        passWrap.addView(eye);
        box.addView(passWrap);

        box.addView(cfgLabel(s("initial_folder")));
        box.addView(cfgInput("initial", srv.initialFolder, "/", false));
        box.addView(toggleRow(s("passive"), s("passive_sub"), srv.passive, new Runnable() {
            @Override public void run() {
                collectFtpForm();
                editingServer.passive = !editingServer.passive;
                rebuildConfig();
            }
        }));
        LinearLayout encTimeout = new LinearLayout(this);
        encTimeout.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout encCol = new LinearLayout(this);
        encCol.setOrientation(LinearLayout.VERTICAL);
        encCol.addView(cfgLabel(s("encoding")));
        encCol.addView(cfgInput("encoding", srv.encoding, "UTF-8", false));
        encTimeout.addView(encCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout toCol = new LinearLayout(this);
        toCol.setOrientation(LinearLayout.VERTICAL);
        toCol.setPadding(dp(10), 0, 0, 0);
        toCol.addView(cfgLabel(s("timeout")));
        EditText toInput = cfgInput("timeout", String.valueOf(srv.timeout), "30", false);
        toInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        toCol.addView(toInput);
        encTimeout.addView(toCol, new LinearLayout.LayoutParams(dp(104),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(encTimeout);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = dp(14);
        btnRow.setLayoutParams(btnRowLp);
        Button testBtn = button(s("test_connection"), false);
        testBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { testFtpConnection(); }
        });
        btnRow.addView(testBtn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button saveBtn = button(s("save"), false);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (saveEditingServer()) toast(s("saved"));
            }
        });
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        saveLp.leftMargin = dp(10);
        btnRow.addView(saveBtn, saveLp);
        box.addView(btnRow);
        Button connectBtn = button(s("save_connect"), true);
        connectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!saveEditingServer()) return;
                Panel p = otherPanel();
                p.loc = LOC_FTP;
                p.serverId = editingServer.id;
                p.path = editingServer.initialFolder == null || editingServer.initialFolder.isEmpty()
                        ? "/" : editingServer.initialFolder;
                p.selected.clear();
                p.loaded = false;
                activePanel = 1 - activePanel;
                showMain();
                loadPanel(panel(), true);
            }
        });
        LinearLayout.LayoutParams connectLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        connectLp.topMargin = dp(10);
        box.addView(connectBtn, connectLp);
        Button deleteBtn = button(s("delete_server"), false);
        deleteBtn.setTextColor(0xFFE02424);
        deleteBtn.setBackground(null);
        deleteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                confirmDialog(s("delete_server") + "?", new Runnable() {
                    @Override public void run() {
                        store.deleteServer(editingServer.id);
                        editingServer = new Store.Server();
                        editingPassword = "";
                        ftpFields.clear();
                        rebuildConfig();
                    }
                });
            }
        });
        box.addView(deleteBtn);
        TextView note = tv(s("secure_note"), 11, muted(), false);
        note.setPadding(dp(2), dp(4), dp(2), 0);
        box.addView(note);
        return box;
    }

    private boolean saveEditingServer() {
        collectFtpForm();
        if (editingServer.host == null || editingServer.host.isEmpty()) {
            toast(s("server_address"));
            return false;
        }
        if (editingServer.name == null || editingServer.name.isEmpty()) {
            editingServer.name = editingServer.host;
        }
        editingServer.passwordEnc = store.encrypt(editingPassword);
        store.saveServer(editingServer);
        for (Panel p : panels) p.childrenCache.clear();
        return true;
    }

    private void testFtpConnection() {
        collectFtpForm();
        final Store.Server srv = editingServer;
        final String pass = editingPassword;
        toast(s("connecting"));
        io.execute(new Runnable() {
            @Override public void run() {
                FtpClient c = new FtpClient();
                try {
                    c.connect(srv.host, srv.port, "ftps".equals(srv.protocol), srv.passive,
                            srv.username, pass, srv.anonymous, srv.encoding, srv.timeout);
                    String pwd = c.pwd();
                    c.quit();
                    ui.post(new Runnable() {
                        @Override public void run() {
                            toast(s("connection_ok") + " • " + pwd);
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() { toast(s("failed") + ": " + e.getMessage()); }
                    });
                }
            }
        });
    }

    private View appearanceSection() {
        LinearLayout box = sectionBox(s("appearance"), "◧");
        box.addView(cfgLabel(s("language")));
        String[][] langs = {{"en", "English"}, {"id", "Indonesia"}};
        for (final String[] lang : langs) {
            Button b = button(lang[1] + (store.lang().equals(lang[0])
                    ? "  ● " + s("active") + ("en".equals(lang[0]) ? " • Default" : "")
                    : ("en".equals(lang[0]) ? "  • Default" : "")), false);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    collectFtpForm();
                    store.put("lang", lang[0]);
                    rebuildConfig();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            box.addView(b, lp);
        }
        box.addView(cfgLabel(s("theme_color")));
        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        swatches.setPadding(dp(4), dp(2), dp(4), dp(2));
        int[] colors = {0xFF2563EB, 0xFF0E9F6E, 0xFFE02424, 0xFF7C3AED, 0xFFEA580C, 0xFF111827};
        for (final int color : colors) {
            TextView sw = new TextView(this);
            GradientDrawable g = roundedBg(color, 99);
            if (store.accent() == color) g.setStroke(dp(3), textColor());
            sw.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32));
            lp.rightMargin = dp(10);
            sw.setLayoutParams(lp);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    collectFtpForm();
                    store.putInt("accent", color);
                    rebuildConfig();
                }
            });
            swatches.addView(sw);
        }
        box.addView(swatches);
        box.addView(toggleRow(s("dark_mode"), null, store.dark(), new Runnable() {
            @Override public void run() {
                collectFtpForm();
                store.putBool("dark", !store.dark());
                rebuildConfig();
            }
        }));
        box.addView(cfgLabel(s("font")));
        final String[][] fontOptions = {
                {"system", "System (Roboto)"}, {"calibri", "Calibri"},
                {"rounded", "Rounded"}, {"serif", "Serif"},
                {"mono", "Monospace"}, {"condensed", "Condensed"}};
        String currentFontLabel = "System (Roboto)";
        for (String[] fo : fontOptions) if (fo[0].equals(store.font())) currentFontLabel = fo[1];
        Button fontDd = dropdownButton(currentFontLabel, "Aa", null);
        fontDd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                collectFtpForm();
                List<String> labels = new ArrayList<String>();
                for (String[] fo : fontOptions) labels.add("Aa  " + fo[1]);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(s("font"))
                        .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                store.put("font", fontOptions[which][0]);
                                rebuildConfig();
                            }
                        })
                        .show();
            }
        });
        box.addView(fontDd);
        box.addView(cfgLabel(s("font_size")));
        box.addView(stepperRow(store.fontSize(), " sp", s("sample_text"), 1, new IntCallback() {
            @Override public void onValue(int delta) {
                collectFtpForm();
                store.putInt("fontSize", clamp(store.fontSize() + delta, 11, 19));
                rebuildConfig();
            }
        }));
        box.addView(cfgLabel(s("font_style")));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(dp(4), dp(3), dp(4), dp(3));
        Button boldBtn = button("Bold", store.bold());
        boldBtn.setTypeface(Typeface.DEFAULT_BOLD);
        boldBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                collectFtpForm();
                store.putBool("bold", !store.bold());
                rebuildConfig();
            }
        });
        chips.addView(boldBtn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button italicBtn = button("Italic", store.italic());
        italicBtn.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
        italicBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                collectFtpForm();
                store.putBool("italic", !store.italic());
                rebuildConfig();
            }
        });
        LinearLayout.LayoutParams italicLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        italicLp.leftMargin = dp(8);
        chips.addView(italicBtn, italicLp);
        box.addView(chips);
        box.addView(cfgLabel(s("zoom")));
        box.addView(stepperRow(store.zoom(), "%", s("zoom_sub"), 10, new IntCallback() {
            @Override public void onValue(int delta) {
                collectFtpForm();
                store.putInt("zoom", clamp(store.zoom() + delta, 80, 130));
                rebuildConfig();
            }
        }));
        return box;
    }

    private View hoverSection() {
        LinearLayout box = sectionBox(s("hover"), "◎");
        box.addView(stepperRow(store.hoverSize(), " dp", s("hover_size"), 4, new IntCallback() {
            @Override public void onValue(int delta) {
                collectFtpForm();
                store.putInt("hoverSize", clamp(store.hoverSize() + delta, 44, 80));
                rebuildConfig();
            }
        }));
        box.addView(cfgLabel(s("hover_icon")));
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setPadding(dp(4), dp(2), dp(4), dp(2));
        String[] presets = {"plus", "menu", "grid", "folder", "star", "chevron", "dots"};
        String savedIcon = store.hoverIcon();
        for (final String preset : presets) {
            ImageView iv = new ImageView(this);
            iv.setBackground(roundedBg(accent(), 99));
            iv.setPadding(dp(10), dp(10), dp(10), dp(10));
            String prev = store.hoverIcon();
            store.put("hoverIcon", preset);
            iv.setImageBitmap(hoverIconBitmap());
            store.put("hoverIcon", prev);
            if (preset.equals(savedIcon)) {
                GradientDrawable g = roundedBg(accent(), 99);
                g.setStroke(dp(3), textColor());
                iv.setBackground(g);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(42), dp(42));
            lp.rightMargin = dp(8);
            iv.setLayoutParams(lp);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    collectFtpForm();
                    store.put("hoverIcon", preset);
                    rebuildConfig();
                }
            });
            iconRow.addView(iv);
        }
        if (store.customIconFile().isFile()) {
            ImageView iv = new ImageView(this);
            iv.setBackground(roundedBg(accent(), 99));
            iv.setPadding(dp(7), dp(7), dp(7), dp(7));
            iv.setImageBitmap(BitmapFactory.decodeFile(store.customIconFile().getAbsolutePath()));
            if ("custom".equals(savedIcon)) {
                GradientDrawable g = roundedBg(accent(), 99);
                g.setStroke(dp(3), textColor());
                iv.setBackground(g);
            }
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
            iv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    collectFtpForm();
                    store.put("hoverIcon", "custom");
                    rebuildConfig();
                }
            });
            iconRow.addView(iv);
        }
        box.addView(iconRow);
        Button upload = button("⇪  " + s("upload_icon"), false);
        upload.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                collectFtpForm();
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES,
                        new String[]{"image/png", "image/svg+xml", "image/*"});
                try {
                    startActivityForResult(i, 42);
                } catch (Exception e) {
                    toast(s("failed"));
                }
            }
        });
        LinearLayout.LayoutParams uploadLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uploadLp.topMargin = dp(12);
        box.addView(upload, uploadLp);
        return box;
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SAF_TREE) { handleSafTreeResult(requestCode, resultCode, data); return; }
        if (requestCode != 42 || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    InputStream is = getContentResolver().openInputStream(uri);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                    is.close();
                    byte[] bytes = bos.toByteArray();
                    Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bmp == null) {
                        String text = new String(bytes, Charset.forName("UTF-8"));
                        if (text.contains("<svg")) bmp = Svg.render(text, dp(96));
                    }
                    if (bmp == null) throw new IOException("decode");
                    OutputStream os = new BufferedOutputStream(
                            new FileOutputStream(store.customIconFile()));
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
                    os.close();
                    store.put("hoverIcon", "custom");
                    ui.post(new Runnable() {
                        @Override public void run() {
                            toast(s("icon_saved"));
                            if ("config".equals(screen)) rebuildConfig();
                        }
                    });
                } catch (Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() { toast(s("icon_failed")); }
                    });
                }
            }
        });
    }

    // ---- utils ------------------------------------------------------------------------
    private String extension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot + 1).toLowerCase(Locale.US) : "";
    }
    private boolean isImage(String ext) {
        return ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png")
                || ext.equals("gif") || ext.equals("webp") || ext.equals("bmp");
    }
    private boolean isVideo(String ext) {
        return ext.equals("mp4") || ext.equals("mkv") || ext.equals("webm")
                || ext.equals("avi") || ext.equals("mov") || ext.equals("3gp");
    }
    private boolean isAudio(String ext) {
        return ext.equals("mp3") || ext.equals("wav") || ext.equals("ogg")
                || ext.equals("flac") || ext.equals("m4a") || ext.equals("aac");
    }
    private boolean isTextFile(String name) {
        String ext = extension(name);
        return ext.equals("txt") || ext.equals("md") || ext.equals("log")
                || ext.equals("json") || ext.equals("xml") || ext.equals("csv")
                || ext.equals("ini") || ext.equals("cfg") || ext.equals("html")
                || ext.equals("css") || ext.equals("js") || ext.equals("java")
                || ext.equals("py") || ext.equals("sh") || ext.equals("");
    }
    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double v = bytes;
        String[] units = {"KB", "MB", "GB", "TB"};
        int i = -1;
        while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
        return String.format(Locale.US, v >= 100 ? "%.0f %s" : "%.1f %s", v, units[i]);
    }
}

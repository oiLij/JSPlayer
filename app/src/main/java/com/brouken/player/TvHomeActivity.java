package com.brouken.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Stack;

public class TvHomeActivity extends Activity {

    private static final int TAB_HOME = 0;
    private static final int TAB_HISTORY = 1;
    private static final int TAB_NETWORK = 2;

    private static final int TYPE_REFRESH_NETWORK = 9901;
    private static final int TYPE_HISTORY_ITEM = 9902;
    private static final int TYPE_CLEAR_HISTORY = 9903;
    private static final int TYPE_SOURCE_LOCAL = 9904;
    private static final int TYPE_SOURCE_NETWORK = 9905;
    private static final int TYPE_PINNED_FOLDER = 9906;

    private static final int SORT_FOLDERS_ASC = 0;
    private static final int SORT_FOLDERS_DESC = 1;
    private static final int SORT_FILES_ASC = 2;
    private static final int SORT_FILES_DESC = 3;

    private static final int VIEW_LIST = 0;
    private static final int VIEW_GRID = 1; // 2-col large cards
    private static final int VIEW_TILE = 2; // 3-col horizontal tiles

    private static final String PREF_HOME = "tv_home_prefs";
    private static final String KEY_HISTORY_JSON = "items_json";
    private static final String KEY_PINS_JSON = "pinned_folders_json";
    private static final String KEY_VIEW_MODE = "browser_view_mode_v2";
    private static final String KEY_SORT_MODE = "browser_sort_mode";

    private TextView tvHeader;
    private TextView tvClock;
    private TextView tvLanStatus;
    private TextView btnNowPlaying;
    private TextView btnViewMode;
    private TextView btnSortMode;
    private View heroResumeCard;
    private TextView heroTitle;
    private TextView heroSubtitle;
    private RecyclerView tvList;

    private View navHome, navHistory, navLocal, navNetwork, navSettings;

    private BrowserAdapter adapter;
    private NetworkBrowser networkBrowser;

    private final List<NetworkBrowser.NetItem> discoveredItems = new ArrayList<>();
    private final Set<String> discoveredKeys = new HashSet<>();
    private List<NetworkBrowser.NetItem> rawFolderItems = new ArrayList<>();

    private NetworkBrowser.NetItem activeServer = null;
    private final Stack<String> pathStack = new Stack<>();
    private final Stack<String> titleStack = new Stack<>();

    private int activeTab = TAB_HOME;
    private int hubScanGen = 0;
    private int viewMode = VIEW_LIST;
    private int sortMode = SORT_FOLDERS_ASC;

    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (tvClock != null) {
                tvClock.setText(new SimpleDateFormat("hh:mm a", Locale.getDefault()).format(new Date()));
            }
            clockHandler.postDelayed(this, 15000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tv_home);

        viewMode = getSharedPreferences(PREF_HOME, MODE_PRIVATE).getInt(KEY_VIEW_MODE, VIEW_LIST);
        sortMode = getSharedPreferences(PREF_HOME, MODE_PRIVATE).getInt(KEY_SORT_MODE, SORT_FOLDERS_ASC);

        tvHeader = findViewById(R.id.tv_header);
        tvClock = findViewById(R.id.tv_clock);
        tvLanStatus = findViewById(R.id.tv_lan_status);
        btnNowPlaying = findViewById(R.id.btn_now_playing);
        btnViewMode = findViewById(R.id.btn_view_mode);
        btnSortMode = findViewById(R.id.btn_sort_mode);
        heroResumeCard = findViewById(R.id.hero_resume_card);
        heroTitle = findViewById(R.id.hero_title);
        heroSubtitle = findViewById(R.id.hero_subtitle);

        tvList = findViewById(R.id.tv_list);
        adapter = new BrowserAdapter();
        tvList.setAdapter(adapter);
        applyLayoutManager(false);
        networkBrowser = new NetworkBrowser();

        navHome = findViewById(R.id.nav_home);
        navHistory = findViewById(R.id.nav_history);
        navLocal = findViewById(R.id.nav_local);
        navNetwork = findViewById(R.id.nav_dlna);
        navSettings = findViewById(R.id.nav_settings);

        btnViewMode.setOnClickListener(v -> {
            viewMode = (viewMode + 1) % 3;
            getSharedPreferences(PREF_HOME, MODE_PRIVATE).edit().putInt(KEY_VIEW_MODE, viewMode).apply();
            updateBrowserToolbar();
            if (activeServer != null) {
                applyLayoutManager(true);
                renderSortedFolder();
            }
        });

        btnSortMode.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % 4;
            getSharedPreferences(PREF_HOME, MODE_PRIVATE).edit().putInt(KEY_SORT_MODE, sortMode).apply();
            updateBrowserToolbar();
            if (activeServer != null) {
                renderSortedFolder();
            }
        });

        btnNowPlaying.setOnClickListener(v -> {
            Uri u = PlayerActivity.getBackgroundAudioUri();
            if (PlayerActivity.isBackgroundAudioPlaying() && u != null) {
                Intent i = new Intent(this, PlayerActivity.class);
                i.setData(u);
                startActivity(i);
            } else {
                updateNowPlayingButton();
            }
        });

        navHome.setOnClickListener(v -> showTab(TAB_HOME));
        navHistory.setOnClickListener(v -> showTab(TAB_HISTORY));
        navLocal.setOnClickListener(v -> startActivity(new Intent(this, PlayerActivity.class)));
        navNetwork.setOnClickListener(v -> showTab(TAB_NETWORK));
        navSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        startLanScan();
        showTab(TAB_HOME);
        navHome.requestFocus();
        checkFirstLaunchLanguageSetup();
    }

    private void applyLayoutManager(boolean allowGrid) {
        if (allowGrid && viewMode == VIEW_GRID) {
            tvList.setLayoutManager(new GridLayoutManager(this, 2));
        } else if (allowGrid && viewMode == VIEW_TILE) {
            tvList.setLayoutManager(new GridLayoutManager(this, 3));
        } else {
            tvList.setLayoutManager(new LinearLayoutManager(this));
        }
    }

    private void updateBrowserToolbar() {
        boolean inFolder = activeServer != null;
        btnViewMode.setVisibility(inFolder ? View.VISIBLE : View.GONE);
        btnSortMode.setVisibility(inFolder ? View.VISIBLE : View.GONE);

        String vLabel = viewMode == VIEW_GRID ? "View: Grid"
                : (viewMode == VIEW_TILE ? "View: Tile" : "View: List");
        btnViewMode.setText(vLabel);

        String sLabel;
        switch (sortMode) {
            case SORT_FOLDERS_DESC: sLabel = "Sort: Folders Z-A"; break;
            case SORT_FILES_ASC:    sLabel = "Sort: Files A-Z"; break;
            case SORT_FILES_DESC:   sLabel = "Sort: Files Z-A"; break;
            default:                sLabel = "Sort: Folders A-Z"; break;
        }
        btnSortMode.setText(sLabel);
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        clockHandler.removeCallbacks(clockTick);
        clockHandler.post(clockTick);
        updateNowPlayingButton();
        clockHandler.postDelayed(this::updateNowPlayingButton, 500);
        if (activeServer == null && (activeTab == TAB_HOME || activeTab == TAB_HISTORY)) {
            refreshCurrentTab();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        clockHandler.removeCallbacks(clockTick);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) updateNowPlayingButton();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (networkBrowser != null) networkBrowser.stopMdnsDiscovery();
    }

    private void updateNowPlayingButton() {
        if (btnNowPlaying == null) return;
        btnNowPlaying.setVisibility(PlayerActivity.isBackgroundAudioPlaying() ? View.VISIBLE : View.GONE);
    }

    private void showTab(int tab) {
        activeTab = tab;
        activeServer = null;
        pathStack.clear();
        titleStack.clear();
        applyLayoutManager(false);
        updateBrowserToolbar();
        navHome.setSelected(tab == TAB_HOME);
        navHistory.setSelected(tab == TAB_HISTORY);
        navNetwork.setSelected(tab == TAB_NETWORK);
        refreshCurrentTab();
    }

    private void refreshCurrentTab() {
        if (activeServer != null) return;
        updateBrowserToolbar();
        if (activeTab == TAB_HOME) {
            tvHeader.setText("JSPlayer TV");
            bindHeroCard();
            refreshHomeLaunchpad();
        } else if (activeTab == TAB_HISTORY) {
            tvHeader.setText("Watch History");
            heroResumeCard.setVisibility(View.GONE);
            refreshHistoryList();
        } else {
            tvHeader.setText("Network");
            heroResumeCard.setVisibility(View.GONE);
            refreshNetworkList();
        }
    }

    private void bindHeroCard() {
        List<HistoryEntry> hist = loadHistory();
        if (hist.isEmpty()) {
            heroResumeCard.setVisibility(View.GONE);
            return;
        }
        HistoryEntry latest = hist.get(0);
        heroTitle.setText(OsdBadgeHelper.cleanTitle(latest.title));
        heroSubtitle.setText(latest.timeLabel != null ? ("Last played • " + latest.timeLabel) : latest.title);
        heroResumeCard.setVisibility(View.VISIBLE);
        heroResumeCard.setOnClickListener(v -> launchPlayer(latest.url, latest.title, null, null, 0));
    }

    private void startLanScan() {
        final int scanGen = ++hubScanGen;
        discoveredItems.clear();
        discoveredKeys.clear();
        if (networkBrowser != null) networkBrowser.stopMdnsDiscovery();
        tvLanStatus.setText("● Scanning LAN...");

        DlnaBrowser.discoverServers(items -> {
            if (scanGen != hubScanGen) return;
            for (DlnaBrowser.DlnaItem d : items) {
                String key = "dlna:" + d.url;
                if (discoveredKeys.add(key)) {
                    discoveredItems.add(new NetworkBrowser.NetItem(
                            NetworkBrowser.TYPE_DLNA_SERVER, "[DLNA] " + d.title, "0",
                            "dlna", null, 0, "", "", d.url, false));
                }
            }
            updateLanBadge();
            if (activeServer == null && (activeTab == TAB_HOME || activeTab == TAB_NETWORK)) {
                refreshCurrentTab();
            }
        });

        networkBrowser.startMdnsDiscovery(this, item -> {
            if (scanGen != hubScanGen || item == null || item.host == null) return;
            final String key = item.protocol + ":" + item.host + ":" + item.port;
            final int checkPort = item.port > 0 ? item.port
                    : ("smb".equalsIgnoreCase(item.protocol) ? 445 : 21);
            new Thread(() -> {
                boolean reachable = false;
                try (java.net.Socket s = new java.net.Socket()) {
                    s.connect(new java.net.InetSocketAddress(item.host, checkPort), 800);
                    reachable = true;
                } catch (Exception ignored) {
                }
                if (reachable) {
                    runOnUiThread(() -> {
                        if (scanGen == hubScanGen && discoveredKeys.add(key)) {
                            discoveredItems.add(item);
                            updateLanBadge();
                            if (activeServer == null && (activeTab == TAB_HOME || activeTab == TAB_NETWORK)) {
                                refreshCurrentTab();
                            }
                        }
                    });
                }
            }).start();
        });
    }

    private void updateLanBadge() {
        if (tvLanStatus == null) return;
        int n = discoveredItems.size();
        tvLanStatus.setText(n > 0 ? ("● " + n + " LAN Active") : "● LAN Ready");
    }

    private void refreshHomeLaunchpad() {
        List<NetworkBrowser.NetItem> list = new ArrayList<>();
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "QUICK SOURCES", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(TYPE_SOURCE_LOCAL, "Local Storage & USB", null, null, null, 0, null, null, null, false));
        int lanCount = discoveredItems.size() + NetworkBrowser.getSavedServers(this).size();
        String netLabel = lanCount > 0 ? ("Network & LAN Servers (" + lanCount + " available)") : "Network & LAN Servers (FTP / SMB / DLNA)";
        list.add(new NetworkBrowser.NetItem(TYPE_SOURCE_NETWORK, netLabel, null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_STREAM_URL, "Direct Stream URL (HTTP / HLS / RTSP)", null, null, null, 0, null, null, null, false));

        List<PinnedFolder> pins = loadPins();
        if (!pins.isEmpty()) {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "PINNED FOLDERS (LONG-PRESS TO UNPIN)", null, null, null, 0, null, null, null, false));
            for (int i = 0; i < pins.size(); i++) {
                PinnedFolder p = pins.get(i);
                list.add(new NetworkBrowser.NetItem(TYPE_PINNED_FOLDER, p.title, String.valueOf(i), p.protocol, p.host, p.port, p.user, p.pass, p.path, false));
            }
        }
        adapter.setItems(list);
    }

    private void refreshNetworkList() {
        List<NetworkBrowser.NetItem> list = new ArrayList<>();
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "DISCOVERED ON LAN", null, null, null, 0, null, null, null, false));
        if (discoveredItems.isEmpty()) {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "  Scanning for DLNA / SMB / FTP...", null, null, null, 0, null, null, null, false));
        } else {
            list.addAll(discoveredItems);
        }
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "SAVED & CONNECTIONS", null, null, null, 0, null, null, null, false));
        list.addAll(NetworkBrowser.getSavedServers(this));
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_ADD_SERVER, "Add Connection (SMB / FTP)", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_STREAM_URL, "Stream URL (HTTP / HLS / RTSP)", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(TYPE_REFRESH_NETWORK, "Refresh LAN Scan", null, null, null, 0, null, null, null, false));
        adapter.setItems(list);
    }

    private void refreshHistoryList() {
        List<NetworkBrowser.NetItem> list = new ArrayList<>();
        List<HistoryEntry> hist = loadHistory();
        if (hist.isEmpty()) {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "No recently played files yet.", null, null, null, 0, null, null, null, false));
        } else {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "WATCH HISTORY (" + hist.size() + " • LONG-PRESS TO OPEN FOLDER)", null, null, null, 0, null, null, null, false));
            for (HistoryEntry e : hist) {
                String label = e.timeLabel != null ? (OsdBadgeHelper.cleanTitle(e.title) + "  •  " + e.timeLabel) : OsdBadgeHelper.cleanTitle(e.title);
                list.add(new NetworkBrowser.NetItem(TYPE_HISTORY_ITEM, label, null, null, null, 0, null, null, e.url, false));
            }
            list.add(new NetworkBrowser.NetItem(TYPE_CLEAR_HISTORY, "Clear All Watch History", null, null, null, 0, null, null, null, false));
        }
        adapter.setItems(list);
    }

    private void openParentDirectoryForRecent(String url) {
        if (url == null || url.trim().isEmpty()) {
            Toast.makeText(this, "No parent directory available", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(java.util.Locale.US) : "";
            if ("smb".equals(scheme) || "ftp".equals(scheme) || "ftps".equals(scheme)) {
                String protocol = "smb".equals(scheme) ? "smb" : "ftp";
                String host = uri.getHost();
                if (host == null || host.isEmpty()) {
                    Toast.makeText(this, "No navigable parent directory for this item", Toast.LENGTH_SHORT).show();
                    return;
                }
                int port = uri.getPort() > 0 ? uri.getPort() : ("smb".equals(protocol) ? 445 : 21);
                String user = "";
                String pass = "";
                String userInfo = uri.getUserInfo();
                if (userInfo != null && !userInfo.isEmpty()) {
                    int colon = userInfo.indexOf(':');
                    if (colon >= 0) {
                        user = android.net.Uri.decode(userInfo.substring(0, colon));
                        pass = android.net.Uri.decode(userInfo.substring(colon + 1));
                    } else {
                        user = android.net.Uri.decode(userInfo);
                    }
                } else {
                    for (NetworkBrowser.NetItem saved : NetworkBrowser.getSavedServers(this)) {
                        if (protocol.equals(saved.protocol) && host.equalsIgnoreCase(saved.host)) {
                            user = saved.user != null ? saved.user : "";
                            pass = saved.pass != null ? saved.pass : "";
                            if (uri.getPort() <= 0 && saved.port > 0) port = saved.port;
                            break;
                        }
                    }
                }
                String path = uri.getPath() != null ? uri.getPath() : "/";
                int lastSlash = path.lastIndexOf('/');
                String parentPath = lastSlash > 0 ? path.substring(0, lastSlash) : "/";
                String parentTitle = parentPath.equals("/") ? host : parentPath.substring(parentPath.lastIndexOf('/') + 1);
                int serverType = "smb".equals(protocol) ? NetworkBrowser.TYPE_SMB_SERVER : NetworkBrowser.TYPE_FTP_SERVER;
                NetworkBrowser.NetItem srv = new NetworkBrowser.NetItem(
                        serverType, parentTitle, "0", protocol, host, port, user, pass, parentPath, false);
                pathStack.clear();
                titleStack.clear();
                openFolder(srv, parentPath, parentTitle, true);
            } else if ("file".equals(scheme) || (scheme.isEmpty() && url.startsWith("/"))) {
                String filePath = "file".equals(scheme) ? uri.getPath() : url;
                if (filePath != null) {
                    java.io.File parent = new java.io.File(filePath).getParentFile();
                    if (parent != null) {
                        Intent intent = new Intent(TvHomeActivity.this, PlayerActivity.class);
                        intent.setData(android.net.Uri.fromFile(parent));
                        Toast.makeText(this, "Opening " + parent.getAbsolutePath(), Toast.LENGTH_SHORT).show();
                        startActivity(intent);
                        return;
                    }
                }
                Toast.makeText(this, "No parent directory available", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "No navigable parent directory for this stream", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "No navigable parent directory for this item", Toast.LENGTH_SHORT).show();
        }
    }

    private void openFolder(NetworkBrowser.NetItem server, String pathOrId, String title, boolean push) {
        activeServer = server;
        heroResumeCard.setVisibility(View.GONE);
        applyLayoutManager(true);
        updateBrowserToolbar();
        if (push) {
            pathStack.push(pathOrId);
            titleStack.push(title);
        }
        tvHeader.setText("Loading " + title + "...");

        if ("local".equals(server.protocol)) {
            List<NetworkBrowser.NetItem> out = new ArrayList<>();
            java.io.File dir = new java.io.File(pathOrId);
            java.io.File[] children = dir.listFiles();
            if (children != null) {
                for (java.io.File f : children) {
                    String name = f.getName();
                    if (name == null || name.startsWith(".")) continue;
                    if (f.isDirectory()) {
                        out.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_FOLDER, name, f.getAbsolutePath(), "local", null, 0, "", "", f.getAbsolutePath(), false));
                    } else if (f.isFile()) {
                        String lower = name.toLowerCase(Locale.ROOT);
                        if (lower.endsWith(".mkv") || lower.endsWith(".mp4") || lower.endsWith(".avi") || lower.endsWith(".mov") || lower.endsWith(".webm") || lower.endsWith(".ts") || lower.endsWith(".m4v") || lower.endsWith(".wmv") || lower.endsWith(".flv") || lower.endsWith(".mpg") || lower.endsWith(".mpeg") || lower.endsWith(".3gp")) {
                            out.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_MEDIA, name, f.getAbsolutePath(), "local", null, 0, "", "", Uri.fromFile(f).toString(), false));
                        }
                    }
                }
            }
            rawFolderItems = out;
            tvHeader.setText(title + " (" + out.size() + ")");
            renderSortedFolder();
        } else if ("dlna".equals(server.protocol)) {
            DlnaBrowser.browse(server.path, pathOrId, items -> {
                List<NetworkBrowser.NetItem> out = new ArrayList<>();
                for (DlnaBrowser.DlnaItem d : items) {
                    out.add(new NetworkBrowser.NetItem(
                            d.isFolder ? NetworkBrowser.TYPE_FOLDER : NetworkBrowser.TYPE_MEDIA,
                            d.title, d.id, "dlna", null, 0, "", "", d.url, false));
                }
                rawFolderItems = out;
                tvHeader.setText(title + " (" + out.size() + ")");
                renderSortedFolder();
            });
        } else if ("ftp".equals(server.protocol)) {
            NetworkBrowser.browseFtp(server.host, server.port, server.user, server.pass, pathOrId, (items, err) -> {
                if (err != null) Toast.makeText(this, "FTP Error: " + err, Toast.LENGTH_LONG).show();
                rawFolderItems = items != null ? items : new ArrayList<>();
                tvHeader.setText(title + " (" + rawFolderItems.size() + ")");
                renderSortedFolder();
            });
        } else {
            NetworkBrowser.browseSmb(server.protocol, server.host, server.port, server.user, server.pass, pathOrId, (items, err) -> {
                if (err != null) Toast.makeText(this, "SMB Error: " + err, Toast.LENGTH_LONG).show();
                rawFolderItems = items != null ? items : new ArrayList<>();
                tvHeader.setText(title + " (" + rawFolderItems.size() + ")");
                renderSortedFolder();
            });
        }
    }

    private void renderSortedFolder() {
        List<NetworkBrowser.NetItem> folders = new ArrayList<>();
        List<NetworkBrowser.NetItem> files = new ArrayList<>();
        for (NetworkBrowser.NetItem n : rawFolderItems) {
            if (n.type == NetworkBrowser.TYPE_FOLDER) folders.add(n);
            else files.add(n);
        }
        boolean desc = (sortMode == SORT_FOLDERS_DESC || sortMode == SORT_FILES_DESC);
        boolean filesFirst = (sortMode == SORT_FILES_ASC || sortMode == SORT_FILES_DESC);

        Collections.sort(folders, (a, b) -> {
            String ta = a.title != null ? a.title.replace("[Folder] ", "") : "";
            String tb = b.title != null ? b.title.replace("[Folder] ", "") : "";
            return desc ? tb.compareToIgnoreCase(ta) : ta.compareToIgnoreCase(tb);
        });
        Collections.sort(files, (a, b) -> {
            String ta = a.title != null ? a.title : "";
            String tb = b.title != null ? b.title : "";
            return desc ? tb.compareToIgnoreCase(ta) : ta.compareToIgnoreCase(tb);
        });

        List<NetworkBrowser.NetItem> sorted = new ArrayList<>(folders.size() + files.size());
        if (filesFirst) {
            sorted.addAll(files);
            sorted.addAll(folders);
        } else {
            sorted.addAll(folders);
            sorted.addAll(files);
        }
        adapter.setItems(sorted);
    }

    private void showStreamUrlDialog() {
        final float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView hint = new TextView(this);
        hint.setText("Enter direct HTTP / HLS (.m3u8) / RTSP stream URL");
        hint.setTextColor(Color.parseColor("#90A4AE"));
        hint.setTextSize(13);
        hint.setPadding(0, 0, 0, (int) (10 * d));
        box.addView(hint);

        android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("https://example.com/stream.m3u8");
        et.setHintTextColor(Color.parseColor("#607D8B"));
        et.setTextColor(Color.WHITE);
        et.setTextSize(14);
        et.setSingleLine(true);
        et.setBackgroundResource(R.drawable.tv_card_bg);
        et.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        box.addView(et, new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView btnPlay = new TextView(this);
        btnPlay.setText("Play Stream");
        btnPlay.setTextColor(Color.parseColor("#00E5FF"));
        btnPlay.setTextSize(14);
        btnPlay.setTypeface(Typeface.DEFAULT_BOLD);
        btnPlay.setGravity(Gravity.CENTER);
        btnPlay.setBackgroundResource(R.drawable.tv_card_bg);
        btnPlay.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));
        btnPlay.setFocusable(true);
        btnPlay.setClickable(true);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = (int) (14 * d);
        box.addView(btnPlay, bLp);

        final android.app.Dialog[] dlg = new android.app.Dialog[1];
        Runnable submit = () -> {
            String url = et.getText().toString().trim();
            if (!url.isEmpty()) {
                if (dlg[0] != null) dlg[0].dismiss();
                launchPlayer(url, url, null, null, 0);
            }
        };

        btnPlay.setOnClickListener(v -> submit.run());
        et.setOnEditorActionListener((v, actionId, event) -> {
            submit.run();
            return true;
        });

        dlg[0] = TvPlayerDrawer.showCenterModal(this, "Direct Stream URL", box, 620);
        et.requestFocus();
    }

    private void showAddServerDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(36, 20, 36, 10);

        Spinner protoSpinner = new Spinner(this);
        String[] protos = {"SMB (v2/v3)", "SMB v1", "FTP"};
        protoSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, protos));
        layout.addView(protoSpinner);

        EditText etName = new EditText(this); etName.setHint("Name (optional)"); layout.addView(etName);
        EditText etHost = new EditText(this); etHost.setHint("Host / IP (e.g. 192.168.43.1)"); layout.addView(etHost);
        EditText etPort = new EditText(this); etPort.setHint("Port (default: 445 SMB, 21 FTP)");
        etPort.setInputType(InputType.TYPE_CLASS_NUMBER); layout.addView(etPort);
        EditText etUser = new EditText(this); etUser.setHint("Username (blank = anonymous)"); layout.addView(etUser);
        EditText etPass = new EditText(this); etPass.setHint("Password");
        etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); layout.addView(etPass);

        new AlertDialog.Builder(this)
                .setTitle("Add Connection")
                .setView(layout)
                .setPositiveButton("Save", (d, w) -> {
                    String host = etHost.getText().toString().trim();
                    if (host.isEmpty()) return;
                    int pos = protoSpinner.getSelectedItemPosition();
                    String proto = pos == 2 ? "ftp" : (pos == 1 ? "smb1" : "smb");
                    int port = proto.equals("ftp") ? 21 : 445;
                    try {
                        String pStr = etPort.getText().toString().trim();
                        if (!pStr.isEmpty()) port = Integer.parseInt(pStr);
                    } catch (Exception ignored) {}
                    NetworkBrowser.saveServer(this, etName.getText().toString().trim(), proto, host, port,
                            etUser.getText().toString().trim(), etPass.getText().toString());
                    refreshCurrentTab();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchPlayer(String url, String title, ArrayList<String> urls, ArrayList<String> titles, int index) {
        saveToHistory(url, title);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setData(Uri.parse(url));
        intent.putExtra(PlayerActivity.API_TITLE, title);
        if (urls != null && urls.size() > 1) {
            intent.putStringArrayListExtra("playlist_urls", urls);
            intent.putStringArrayListExtra("playlist_titles", titles);
            intent.putExtra("playlist_index", index);
        }
        startActivity(intent);
    }

    private static class HistoryEntry {
        final String url;
        final String title;
        final String timeLabel;
        HistoryEntry(String url, String title, String timeLabel) {
            this.url = url;
            this.title = title;
            this.timeLabel = timeLabel;
        }
    }

    private void saveToHistory(String url, String title) {
        if (url == null || url.isEmpty()) return;
        String now = new SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()).format(new Date());
        List<HistoryEntry> list = loadHistory();
        List<HistoryEntry> updated = new ArrayList<>();
        updated.add(new HistoryEntry(url, title != null ? title : url, now));
        for (HistoryEntry e : list) {
            if (!url.equals(e.url) && updated.size() < 25) updated.add(e);
        }
        writeHistory(updated);
    }

    private void writeHistory(List<HistoryEntry> updated) {
        try {
            JSONArray arr = new JSONArray();
            for (HistoryEntry e : updated) {
                JSONObject o = new JSONObject();
                o.put("u", e.url);
                o.put("t", e.title);
                o.put("d", e.timeLabel != null ? e.timeLabel : "");
                arr.put(o);
            }
            getSharedPreferences(PREF_HOME, MODE_PRIVATE).edit().putString(KEY_HISTORY_JSON, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private List<HistoryEntry> loadHistory() {
        List<HistoryEntry> out = new ArrayList<>();
        try {
            String raw = getSharedPreferences(PREF_HOME, MODE_PRIVATE).getString(KEY_HISTORY_JSON, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new HistoryEntry(o.optString("u"), o.optString("t"), o.optString("d", null)));
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static class PinnedFolder {
        final String title, protocol, host, user, pass, path;
        final int port;
        PinnedFolder(String title, String protocol, String host, int port, String user, String pass, String path) {
            this.title = title; this.protocol = protocol; this.host = host;
            this.port = port; this.user = user; this.pass = pass; this.path = path;
        }
    }

    private void pinFolder(NetworkBrowser.NetItem server, String targetPath, String title) {
        if (server == null) return;
        List<PinnedFolder> pins = loadPins();
        pins.add(0, new PinnedFolder(title, server.protocol, server.host, server.port, server.user, server.pass,
                "dlna".equals(server.protocol) ? server.path : targetPath));
        writePins(pins);
        Toast.makeText(this, "Pinned \"" + title + "\" to Home", Toast.LENGTH_SHORT).show();
    }

    private void writePins(List<PinnedFolder> pins) {
        try {
            JSONArray arr = new JSONArray();
            for (PinnedFolder p : pins) {
                JSONObject o = new JSONObject();
                o.put("t", p.title); o.put("pr", p.protocol); o.put("h", p.host);
                o.put("po", p.port); o.put("u", p.user); o.put("pa", p.pass); o.put("pt", p.path);
                arr.put(o);
            }
            getSharedPreferences(PREF_HOME, MODE_PRIVATE).edit().putString(KEY_PINS_JSON, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private List<PinnedFolder> loadPins() {
        List<PinnedFolder> out = new ArrayList<>();
        try {
            String raw = getSharedPreferences(PREF_HOME, MODE_PRIVATE).getString(KEY_PINS_JSON, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new PinnedFolder(o.optString("t"), o.optString("pr"), o.optString("h"),
                        o.optInt("po"), o.optString("u"), o.optString("pa"), o.optString("pt")));
            }
        } catch (Exception ignored) {}
        return out;
    }

    @Override
    public void onBackPressed() {
        if (activeServer != null && pathStack.size() > 1) {
            pathStack.pop();
            titleStack.pop();
            openFolder(activeServer, pathStack.peek(), titleStack.peek(), false);
        } else if (activeServer != null) {
            activeServer = null;
            pathStack.clear();
            titleStack.clear();
            applyLayoutManager(false);
            refreshCurrentTab();
        } else {
            AlertDialog exitDialog = new AlertDialog.Builder(this)
                    .setTitle("Exit JSPlayer?")
                    .setPositiveButton("Exit", (d, w) -> {
                        PlayerActivity.stopBackgroundAudio();
                        finishAffinity();
                    })
                    .setNegativeButton("Cancel", null)
                    .create();
            exitDialog.setOnShowListener(d -> {
                android.widget.Button exitBtn = exitDialog.getButton(AlertDialog.BUTTON_POSITIVE);
                if (exitBtn != null) exitBtn.requestFocus();
            });
            exitDialog.show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private class BrowserAdapter extends RecyclerView.Adapter<BrowserAdapter.VH> {
        private List<NetworkBrowser.NetItem> items = new ArrayList<>();

        void setItems(List<NetworkBrowser.NetItem> newItems) {
            if (activeServer != null) {
                tvList.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
                tvList.requestFocus();
            }
            this.items = newItems;
            notifyDataSetChanged();
            tvList.post(() -> {
                if (activeServer != null && tvList.getChildCount() > 0) {
                    tvList.getChildAt(0).requestFocus();
                }
            });
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            android.content.Context ctx = parent.getContext();
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.setLayoutParams(lp);

            // Media Thumbnail Container (with runtime overlay pill)
            android.widget.FrameLayout thumbBox = new android.widget.FrameLayout(ctx);
            thumbBox.setBackgroundColor(Color.parseColor("#1A2230"));

            ImageView thumbImg = new ImageView(ctx);
            thumbImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbBox.addView(thumbImg, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView runtimePill = new TextView(ctx);
            runtimePill.setTextColor(Color.WHITE);
            runtimePill.setTextSize(10);
            runtimePill.setTypeface(Typeface.DEFAULT_BOLD);
            runtimePill.setBackgroundColor(Color.parseColor("#CC0B0E14"));
            runtimePill.setPadding(dp(5), dp(2), dp(5), dp(2));
            runtimePill.setVisibility(View.GONE);
            android.widget.FrameLayout.LayoutParams pillLp = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            pillLp.setMargins(0, 0, dp(5), dp(5));
            thumbBox.addView(runtimePill, pillLp);
            row.addView(thumbBox);

            // Standard Icon (for folders, servers, navigation rows)
            ImageView iv = new ImageView(ctx);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(22), dp(22));
            ivLp.setMarginEnd(dp(12));
            iv.setLayoutParams(ivLp);
            row.addView(iv);

            // Text Column (Title + Size/Runtime/Codec Metadata)
            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tv = new TextView(ctx);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(tv);

            TextView tvMeta = new TextView(ctx);
            tvMeta.setTextColor(Color.parseColor("#90A4AE"));
            tvMeta.setTextSize(12);
            tvMeta.setMaxLines(1);
            tvMeta.setEllipsize(TextUtils.TruncateAt.END);
            tvMeta.setPadding(0, dp(3), 0, 0);
            tvMeta.setVisibility(View.GONE);
            textCol.addView(tvMeta);

            row.addView(textCol);

            return new VH(row, thumbBox, thumbImg, runtimePill, iv, textCol, tv, tvMeta);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            NetworkBrowser.NetItem item = items.get(position);
            LinearLayout row = holder.row;
            android.widget.FrameLayout thumbBox = holder.thumbBox;
            ImageView thumbImg = holder.thumbImg;
            TextView runtimePill = holder.runtimePill;
            ImageView iv = holder.icon;
            LinearLayout textCol = holder.textCol;
            TextView tv = holder.title;
            TextView tvMeta = holder.meta;

            holder.boundUrl = item.path;

            if (item.type == NetworkBrowser.TYPE_HEADER) {
                thumbBox.setVisibility(View.GONE);
                iv.setVisibility(View.GONE);
                tvMeta.setVisibility(View.GONE);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBackground(null);
                row.setPadding(dp(4), dp(14), dp(4), dp(4));
                row.setFocusable(false);
                row.setClickable(false);
                row.setOnClickListener(null);
                row.setOnLongClickListener(null);
                LinearLayout.LayoutParams colLp = (LinearLayout.LayoutParams) textCol.getLayoutParams();
                colLp.width = 0;
                colLp.weight = 1f;
                textCol.setLayoutParams(colLp);
                tv.setGravity(Gravity.START);
                tv.setMaxLines(1);
                tv.setText(item.title);
                tv.setTextColor(Color.parseColor("#80FFFFFF"));
                tv.setTextSize(12);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                return;
            }

            boolean isMedia = (item.type == NetworkBrowser.TYPE_MEDIA || item.type == TYPE_HISTORY_ITEM);
            boolean largeGrid = (activeServer != null && viewMode == VIEW_GRID);
            boolean tileCard = (activeServer != null && viewMode == VIEW_TILE);

            // Large Grid = Vertical (top media/icon, bottom title+meta); List & Tile = Horizontal
            row.setOrientation(largeGrid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            row.setGravity(largeGrid ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER_VERTICAL);

            LinearLayout.LayoutParams colLp = (LinearLayout.LayoutParams) textCol.getLayoutParams();
            colLp.width = largeGrid ? ViewGroup.LayoutParams.MATCH_PARENT : 0;
            colLp.weight = largeGrid ? 0f : 1f;
            textCol.setLayoutParams(colLp);

            tv.setGravity(largeGrid ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            tvMeta.setGravity(largeGrid ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            tv.setMaxLines(largeGrid ? 2 : (tileCard ? 2 : 1));

            if (isMedia) {
                iv.setVisibility(View.GONE);
                thumbBox.setVisibility(View.VISIBLE);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        largeGrid ? ViewGroup.LayoutParams.MATCH_PARENT : dp(tileCard ? 76 : 92),
                        dp(largeGrid ? 126 : (tileCard ? 44 : 52)));
                tLp.setMarginEnd(largeGrid ? 0 : dp(tileCard ? 10 : 14));
                tLp.bottomMargin = largeGrid ? dp(10) : 0;
                thumbBox.setLayoutParams(tLp);

                thumbImg.setImageResource(R.drawable.ic_item_media);
                thumbImg.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                runtimePill.setVisibility(View.GONE);
                tvMeta.setVisibility(View.GONE);

                if (item.path != null) {
                    MediaProbeHelper.MediaMeta cached = MediaProbeHelper.getCached(item.path);
                    if (cached != null) {
                        applyMediaMeta(holder, cached, largeGrid, tileCard);
                    } else {
                        MediaProbeHelper.loadAsync(TvHomeActivity.this, item.path, item.title, 0L, (url, meta) -> {
                            if (url.equals(holder.boundUrl)) {
                                applyMediaMeta(holder, meta, largeGrid, tileCard);
                            }
                        });
                    }
                }
            } else {
                thumbBox.setVisibility(View.GONE);
                iv.setVisibility(View.VISIBLE);
                tvMeta.setVisibility(View.GONE);
                LinearLayout.LayoutParams ivLp = (LinearLayout.LayoutParams) iv.getLayoutParams();
                int iconDp = largeGrid ? 46 : (tileCard ? 24 : 22);
                ivLp.width = dp(iconDp);
                ivLp.height = dp(iconDp);
                ivLp.setMarginEnd(largeGrid ? 0 : dp(tileCard ? 10 : 12));
                ivLp.bottomMargin = largeGrid ? dp(10) : 0;
                iv.setLayoutParams(ivLp);
                iv.setImageResource(pickIcon(item.type));
            }

            row.setBackgroundResource(R.drawable.tv_card_bg);
            row.setPadding(
                    dp(largeGrid ? 16 : (tileCard ? 10 : 14)),
                    dp(largeGrid ? 16 : (tileCard ? 10 : 12)),
                    dp(largeGrid ? 16 : (tileCard ? 10 : 14)),
                    dp(largeGrid ? 16 : (tileCard ? 10 : 12)));
            row.setFocusable(true);
            row.setClickable(true);

            String display = item.title != null ? item.title.replace("[Folder] ", "") : "";
            if (item.type == NetworkBrowser.TYPE_MEDIA) {
                display = OsdBadgeHelper.cleanTitle(display);
            }
            tv.setText(display);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(largeGrid ? 16 : (tileCard ? 13 : 15));
            tv.setTypeface(largeGrid ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);

            final String cleanDisplay = display;
            row.setOnClickListener(v -> {
                switch (item.type) {
                    case TYPE_SOURCE_LOCAL:
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                            try {
                                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                                intent.setData(Uri.parse("package:" + getPackageName()));
                                startActivity(intent);
                                } catch (Exception e) {
                                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                            }
                            break;
                        }
                        NetworkBrowser.NetItem localRoot = new NetworkBrowser.NetItem(TYPE_SOURCE_LOCAL, "Local Storage", "0", "local", null, 0, "", "", Environment.getExternalStorageDirectory().getAbsolutePath(), false);
                        pathStack.clear();
                        titleStack.clear();
                        openFolder(localRoot, Environment.getExternalStorageDirectory().getAbsolutePath(), "Local Storage", true);
                        break;
                    case TYPE_SOURCE_NETWORK:
                        showTab(TAB_NETWORK);
                        break;
                    case TYPE_PINNED_FOLDER: {
                        NetworkBrowser.NetItem srv = new NetworkBrowser.NetItem(
                                NetworkBrowser.TYPE_SMB_SERVER, cleanDisplay, "0", item.protocol,
                                item.host, item.port, item.user, item.pass, item.path, false);
                        pathStack.clear();
                        titleStack.clear();
                        String startP = "dlna".equals(item.protocol) ? "0" : (item.path != null ? item.path : "/");
                        openFolder(srv, startP, cleanDisplay, true);
                        break;
                    }
                    case NetworkBrowser.TYPE_STREAM_URL:
                        showStreamUrlDialog();
                        break;
                    case NetworkBrowser.TYPE_ADD_SERVER:
                        showAddServerDialog();
                        break;
                    case TYPE_REFRESH_NETWORK:
                        startLanScan();
                        if (tvList != null) tvList.scrollToPosition(0);
                        break;
                    case TYPE_CLEAR_HISTORY:
                        getSharedPreferences(PREF_HOME, MODE_PRIVATE).edit().remove(KEY_HISTORY_JSON).apply();
                        refreshCurrentTab();
                        break;
                    case TYPE_HISTORY_ITEM:
                        if (item.path != null) launchPlayer(item.path, cleanDisplay, null, null, 0);
                        break;
                    case NetworkBrowser.TYPE_DLNA_SERVER:
                    case NetworkBrowser.TYPE_SMB_SERVER:
                    case NetworkBrowser.TYPE_FTP_SERVER:
                        pathStack.clear();
                        titleStack.clear();
                        String startPath = "dlna".equals(item.protocol) ? "0" : "/";
                        openFolder(item, startPath, item.title, true);
                        break;
                    case NetworkBrowser.TYPE_FOLDER:
                        String nextTarget = "dlna".equals(item.protocol) ? item.id : item.path;
                        openFolder(activeServer, nextTarget, cleanDisplay, true);
                        break;
                    case NetworkBrowser.TYPE_MEDIA:
                        if (item.path != null) {
                            ArrayList<String> urls = new ArrayList<>();
                            ArrayList<String> titles = new ArrayList<>();
                            int startIndex = 0;
                            for (NetworkBrowser.NetItem n : items) {
                                if (n.type == NetworkBrowser.TYPE_MEDIA && n.path != null) {
                                    if (n == item) startIndex = urls.size();
                                    urls.add(n.path);
                                    titles.add(n.title);
                                }
                            }
                            launchPlayer(item.path, item.title, urls, titles, startIndex);
                        }
                        break;
                }
            });

            if (item.isSaved) {
                row.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(TvHomeActivity.this)
                            .setTitle("Delete " + item.title + "?")
                            .setPositiveButton("Delete", (d, w) -> {
                                NetworkBrowser.deleteSavedServer(TvHomeActivity.this, Integer.parseInt(item.id));
                                refreshCurrentTab();
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                    return true;
                });
            } else if (item.type == NetworkBrowser.TYPE_FOLDER && activeServer != null && !"dlna".equals(activeServer.protocol)) {
                row.setOnLongClickListener(v -> {
                    pinFolder(activeServer, item.path, cleanDisplay);
                    return true;
                });
            } else if (item.type == TYPE_PINNED_FOLDER) {
                row.setOnLongClickListener(v -> {
                    List<PinnedFolder> pins = loadPins();
                    int idx = Integer.parseInt(item.id);
                    if (idx >= 0 && idx < pins.size()) {
                        pins.remove(idx);
                        writePins(pins);
                        refreshCurrentTab();
                    }
                    return true;
                });
            } else if (item.type == TYPE_HISTORY_ITEM) {
                row.setOnLongClickListener(v -> {
                    openParentDirectoryForRecent(item.path);
                    return true;
                });
            } else {
                row.setOnLongClickListener(null);
            }
        }

        private void applyMediaMeta(VH holder, MediaProbeHelper.MediaMeta meta, boolean largeGrid, boolean tileCard) {
            if (meta.thumb != null) {
                holder.thumbImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
                holder.thumbImg.setImageBitmap(meta.thumb);
            }
            if (largeGrid && meta.durationText != null && !meta.durationText.isEmpty()) {
                holder.runtimePill.setText(meta.durationText);
                holder.runtimePill.setVisibility(View.VISIBLE);
            } else {
                holder.runtimePill.setVisibility(View.GONE);
            }
            String sub = meta.buildSubline();
            if (!sub.isEmpty()) {
                holder.meta.setText(sub);
                holder.meta.setTextSize(tileCard ? 11 : 12);
                holder.meta.setVisibility(View.VISIBLE);
            } else {
                holder.meta.setVisibility(View.GONE);
            }
        }

        private int pickIcon(int type) {
            if (type == NetworkBrowser.TYPE_FOLDER || type == TYPE_SOURCE_LOCAL || type == TYPE_PINNED_FOLDER) {
                return R.drawable.ic_osd_folder;
            }
            if (type == NetworkBrowser.TYPE_MEDIA || type == TYPE_HISTORY_ITEM) {
                return R.drawable.ic_item_media;
            }
            if (type == NetworkBrowser.TYPE_STREAM_URL) {
                return R.drawable.ic_item_link;
            }
            if (type == TYPE_SOURCE_NETWORK || type == NetworkBrowser.TYPE_DLNA_SERVER
                    || type == NetworkBrowser.TYPE_SMB_SERVER || type == NetworkBrowser.TYPE_FTP_SERVER) {
                return R.drawable.ic_nav_network;
            }
            return R.drawable.ic_nav_home;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final LinearLayout row;
            final android.widget.FrameLayout thumbBox;
            final ImageView thumbImg;
            final TextView runtimePill;
            final ImageView icon;
            final LinearLayout textCol;
            final TextView title;
            final TextView meta;
            String boundUrl;

            VH(LinearLayout row, android.widget.FrameLayout thumbBox, ImageView thumbImg,
               TextView runtimePill, ImageView icon, LinearLayout textCol, TextView title, TextView meta) {
                super(row);
                this.row = row;
                this.thumbBox = thumbBox;
                this.thumbImg = thumbImg;
                this.runtimePill = runtimePill;
                this.icon = icon;
                this.textCol = textCol;
                this.title = title;
                this.meta = meta;
            }
        }
    }

    private static final String KEY_FIRST_LANG_SETUP = "first_lang_setup_done";

    private void checkFirstLaunchLanguageSetup() {
        android.content.SharedPreferences sp = getSharedPreferences(PREF_HOME, MODE_PRIVATE);
        if (sp.getBoolean(KEY_FIRST_LANG_SETUP, false)) return;
        sp.edit().putBoolean(KEY_FIRST_LANG_SETUP, true).apply();
        showFirstLaunchLangModal();
    }

    private void showFirstLaunchLangModal() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView hint = new TextView(this);
        hint.setText("Choose your preferred audio & subtitle languages (you can change these anytime in Player Settings):");
        hint.setTextColor(Color.parseColor("#B0BEC5"));
        hint.setTextSize(13);
        hint.setPadding(dp(4), 0, dp(4), dp(12));
        box.addView(hint);

        final android.app.Dialog[] dlgHolder = new android.app.Dialog[1];
        String[] labels = {
                "1st Audio Language:  " + TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getAudio1(this)],
                "2nd Audio Language:  " + TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getAudio2(this)],
                "1st Subtitle Language:  " + TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getSub1(this)],
                "2nd Subtitle Language:  " + TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getSub2(this)],
                "Subtitle SDH Mode:  " + TrackPrefHelper.SUB_SDH_MODES[TrackPrefHelper.getSdhMode(this)]
        };

        View firstBtn = null;
        for (int i = 0; i < labels.length; i++) {
            final int slot = i;
            TextView row = new TextView(this);
            row.setText(labels[i]);
            row.setTextColor(Color.WHITE);
            row.setTextSize(15);
            row.setBackgroundResource(R.drawable.tv_card_bg);
            row.setPadding(dp(16), dp(12), dp(16), dp(12));
            row.setFocusable(true);
            row.setClickable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            row.setLayoutParams(lp);
            row.setOnClickListener(v -> {
                if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                showFirstLaunchSlotPicker(slot);
            });
            box.addView(row);
            if (firstBtn == null) firstBtn = row;
        }

        TextView btnDone = new TextView(this);
        btnDone.setText("Done & Continue");
        btnDone.setTextColor(Color.parseColor("#0B0E14"));
        btnDone.setTextSize(14);
        btnDone.setTypeface(Typeface.DEFAULT_BOLD);
        btnDone.setGravity(Gravity.CENTER);
        btnDone.setBackgroundResource(R.drawable.tv_pill_cyan);
        btnDone.setPadding(dp(18), dp(11), dp(18), dp(11));
        btnDone.setFocusable(true);
        btnDone.setClickable(true);
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        doneLp.topMargin = dp(8);
        btnDone.setLayoutParams(doneLp);
        btnDone.setOnClickListener(v -> {
            if (dlgHolder[0] != null) dlgHolder[0].dismiss();
        });
        box.addView(btnDone);

        dlgHolder[0] = TvPlayerDrawer.showCenterModal(this, "Default Languages Setup", box, 560);
        if (firstBtn != null) firstBtn.requestFocus();
    }

    private void showFirstLaunchSlotPicker(int slot) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final android.app.Dialog[] pickerDlg = new android.app.Dialog[1];

        String[] choices = (slot == 4) ? TrackPrefHelper.SUB_SDH_MODES : TrackPrefHelper.LANG_LABELS;
        int cur = slot == 0 ? TrackPrefHelper.getAudio1(this)
                : slot == 1 ? TrackPrefHelper.getAudio2(this)
                : slot == 2 ? TrackPrefHelper.getSub1(this)
                : slot == 3 ? TrackPrefHelper.getSub2(this)
                : TrackPrefHelper.getSdhMode(this);

        View focusTarget = null;
        for (int i = 0; i < choices.length; i++) {
            final int idx = i;
            TextView item = new TextView(this);
            item.setText(choices[i] + (i == cur ? "  ✓" : ""));
            item.setTextColor(i == cur ? OsdBadgeHelper.COLOR_CYAN : Color.WHITE);
            item.setTextSize(15);
            if (i == cur) item.setTypeface(Typeface.DEFAULT_BOLD);
            item.setBackgroundResource(R.drawable.tv_card_bg);
            item.setPadding(dp(16), dp(11), dp(16), dp(11));
            item.setFocusable(true);
            item.setClickable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            item.setLayoutParams(lp);
            item.setOnClickListener(v -> {
                if (slot == 0) TrackPrefHelper.setAudio1(this, idx);
                else if (slot == 1) TrackPrefHelper.setAudio2(this, idx);
                else if (slot == 2) TrackPrefHelper.setSub1(this, idx);
                else if (slot == 3) TrackPrefHelper.setSub2(this, idx);
                else TrackPrefHelper.setSdhMode(this, idx);
                if (pickerDlg[0] != null) pickerDlg[0].dismiss();
                showFirstLaunchLangModal();
            });
            list.addView(item);
            if (i == cur) focusTarget = item;
        }

        String title = slot == 0 ? "1st Audio Language"
                : slot == 1 ? "2nd Audio Language"
                : slot == 2 ? "1st Subtitle Language"
                : slot == 3 ? "2nd Subtitle Language"
                : "Subtitle SDH Mode";
        pickerDlg[0] = TvPlayerDrawer.showCenterModal(this, title, list, 480);
        if (focusTarget != null) focusTarget.requestFocus();
    }
    
}

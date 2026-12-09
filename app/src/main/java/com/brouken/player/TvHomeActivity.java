package com.brouken.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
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
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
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

    private static final String PREF_HISTORY = "tv_watch_history";
    private static final String KEY_HISTORY_JSON = "items_json";

    private TextView tvHeader;
    private TextView tvClock;
    private TextView tvLanStatus;
    private TextView btnNowPlaying;
    private View heroResumeCard;
    private TextView heroTitle;
    private TextView heroSubtitle;
    private RecyclerView tvList;

    private View navHome, navHistory, navLocal, navNetwork, navSettings;

    private BrowserAdapter adapter;
    private NetworkBrowser networkBrowser;

    private final List<NetworkBrowser.NetItem> discoveredItems = new ArrayList<>();
    private final Set<String> discoveredKeys = new HashSet<>();

    private NetworkBrowser.NetItem activeServer = null;
    private final Stack<String> pathStack = new Stack<>();
    private final Stack<String> titleStack = new Stack<>();

    private int activeTab = TAB_HOME;
    private int hubScanGen = 0;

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

        tvHeader = findViewById(R.id.tv_header);
        tvClock = findViewById(R.id.tv_clock);
        tvLanStatus = findViewById(R.id.tv_lan_status);
        btnNowPlaying = findViewById(R.id.btn_now_playing);
        heroResumeCard = findViewById(R.id.hero_resume_card);
        heroTitle = findViewById(R.id.hero_title);
        heroSubtitle = findViewById(R.id.hero_subtitle);

        tvList = findViewById(R.id.tv_list);
        tvList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new BrowserAdapter();
        tvList.setAdapter(adapter);
        networkBrowser = new NetworkBrowser();

        navHome = findViewById(R.id.nav_home);
        navHistory = findViewById(R.id.nav_history);
        navLocal = findViewById(R.id.nav_local);
        navNetwork = findViewById(R.id.nav_dlna);
        navSettings = findViewById(R.id.nav_settings);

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
    }

    @Override
    protected void onResume() {
        super.onResume();
        clockHandler.removeCallbacks(clockTick);
        clockHandler.post(clockTick);
        updateNowPlayingButton();
        clockHandler.postDelayed(this::updateNowPlayingButton, 500);
        if (activeServer == null && activeTab == TAB_HOME) {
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
        navHome.setSelected(tab == TAB_HOME);
        navHistory.setSelected(tab == TAB_HISTORY);
        navNetwork.setSelected(tab == TAB_NETWORK);
        refreshCurrentTab();
    }

    private void refreshCurrentTab() {
        if (activeServer != null) return;
        if (activeTab == TAB_HOME) {
            tvHeader.setText("JSPlayer TV");
            bindHeroCard();
            refreshHomeList();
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
        heroSubtitle.setText(latest.title);
        heroResumeCard.setVisibility(View.VISIBLE);
        heroResumeCard.setOnClickListener(v -> launchPlayer(latest.url, latest.title, null, null, 0));
    }

    private void startLanScan() {
        final int scanGen = ++hubScanGen;
        discoveredItems.clear();
        discoveredKeys.clear();
        if (networkBrowser != null) networkBrowser.stopMdnsDiscovery();
        tvLanStatus.setText("● Scanning LAN...");

        // 1. DLNA SSDP scan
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

        // 2. SMB & FTP mDNS scan (filtered by 800 ms live TCP check)
        networkBrowser.startMdnsDiscovery(this, item -> {
            if (scanGen != hubScanGen || item == null || item.host == null) return;
            final String key = item.protocol + ":" + item.host + ":" + item.port;
            final int checkPort = item.port > 0 ? item.port
                    : ("smb".equalsIgnoreCase(item.protocol) ? 445 : 21);
            new Thread(() -> {
                boolean reachable = false;
                try (java.net.Socket s = new java.net.Socket()) {
                    s.connect(new java.net.InetSocketAddress(iteapp/src/main/res/layout/activity_tv_home.xmlm.host, checkPort), 800);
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

    private void refreshHomeList() {
        List<NetworkBrowser.NetItem> list = new ArrayList<>();
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "ONLINE LAN SERVERS", null, null, null, 0, null, null, null, false));
        if (discoveredItems.isEmpty()) {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "  Scanning for DLNA / SMB / FTP...", null, null, null, 0, null, null, null, false));
        } else {
            list.addAll(discoveredItems);
        }

        List<NetworkBrowser.NetItem> saved = NetworkBrowser.getSavedServers(this);
        if (!saved.isEmpty()) {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "SAVED SERVERS", null, null, null, 0, null, null, null, false));
            list.addAll(saved);
        }

        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "QUICK ACTIONS", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_STREAM_URL, "Stream URL (HTTP / HLS / RTSP)", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_ADD_SERVER, "Add Connection (SMB / FTP)", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(TYPE_REFRESH_NETWORK, "Refresh LAN Scan", null, null, null, 0, null, null, null, false));
        adapter.setItems(list);
    }

    private void refreshNetworkList() {
        List<NetworkBrowser.NetItem> list = new ArrayList<>();
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "DISCOVERED ON LAN", null, null, null, 0, null, null, null, false));
        if (discoveredItems.isEmpty()) {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "  No active servers found yet...", null, null, null, 0, null, null, null, false));
        } else {
            list.addAll(discoveredItems);
        }
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "SAVED & ACTIONS", null, null, null, 0, null, null, null, false));
        list.addAll(NetworkBrowser.getSavedServers(this));
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_ADD_SERVER, "Add Connection (SMB / FTP)", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_STREAM_URL, "Stream URL (HTTP / HLS / RTSP)", null, null, null, 0, null, null, null, false));
        list.add(new NetworkBrowser.NetItem(TYPE_REFRESH_NETWORK, "Refresh Network", null, null, null, 0, null, null, null, false));
        adapter.setItems(list);
    }

    private void refreshHistoryList() {
        List<NetworkBrowser.NetItem> list = new ArrayList<>();
        List<HistoryEntry> hist = loadHistory();
        if (hist.isEmpty()) {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "No recently played files yet.", null, null, null, 0, null, null, null, false));
        } else {
            list.add(new NetworkBrowser.NetItem(NetworkBrowser.TYPE_HEADER, "RECENTLY PLAYED", null, null, null, 0, null, null, null, false));
            for (HistoryEntry e : hist) {
                list.add(new NetworkBrowser.NetItem(TYPE_HISTORY_ITEM, e.title, null, null, null, 0, null, null, e.url, false));
            }
            list.add(new NetworkBrowser.NetItem(TYPE_CLEAR_HISTORY, "Clear Watch History", null, null, null, 0, null, null, null, false));
        }
        adapter.setItems(list);
    }

    private void openFolder(NetworkBrowser.NetItem server, String pathOrId, String title, boolean push) {
        activeServer = server;
        heroResumeCard.setVisibility(View.GONE);
        if (push) {
            pathStack.push(pathOrId);
            titleStack.push(title);
        }
        tvHeader.setText("Loading " + title + "...");

        if ("dlna".equals(server.protocol)) {
            DlnaBrowser.browse(server.path, pathOrId, items -> {
                List<NetworkBrowser.NetItem> out = new ArrayList<>();
                for (DlnaBrowser.DlnaItem d : items) {
                    out.add(new NetworkBrowser.NetItem(
                            d.isFolder ? NetworkBrowser.TYPE_FOLDER : NetworkBrowser.TYPE_MEDIA,
                            d.title, d.id, "dlna", null, 0, "", "", d.url, false));
                }
                tvHeader.setText(title + " (" + out.size() + ")");
                adapter.setItems(out);
            });
        } else if ("ftp".equals(server.protocol)) {
            NetworkBrowser.browseFtp(server.host, server.port, server.user, server.pass, pathOrId, (items, err) -> {
                if (err != null) Toast.makeText(this, "FTP Error: " + err, Toast.LENGTH_LONG).show();
                tvHeader.setText(title + " (" + items.size() + ")");
                adapter.setItems(items);
            });
        } else {
            NetworkBrowser.browseSmb(server.protocol, server.host, server.port, server.user, server.pass, pathOrId, (items, err) -> {
                if (err != null) Toast.makeText(this, "SMB Error: " + err, Toast.LENGTH_LONG).show();
                tvHeader.setText(title + " (" + items.size() + ")");
                adapter.setItems(items);
            });
        }
    }

    private void showStreamUrlDialog() {
        EditText input = new EditText(this);
        input.setHint("https://... or http://... or rtsp://...");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Stream URL")
                .setView(input)
                .setPositiveButton("Play", (d, w) -> {
                    String url = input.getText().toString().trim();
                    if (!url.isEmpty()) launchPlayer(url, url, null, null, 0);
                })
                .setNegativeButton("Cancel", null)
                .show();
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
        HistoryEntry(String url, String title) { this.url = url; this.title = title; }
    }

    private void saveToHistory(String url, String title) {
        if (url == null || url.isEmpty()) return;
        List<HistoryEntry> list = loadHistory();
        List<HistoryEntry> updated = new ArrayList<>();
        updated.add(new HistoryEntry(url, title != null ? title : url));
        for (HistoryEntry e : list) {
            if (!url.equals(e.url) && updated.size() < 20) updated.add(e);
        }
        try {
            JSONArray arr = new JSONArray();
            for (HistoryEntry e : updated) {
                JSONObject o = new JSONObject();
                o.put("u", e.url);
                o.put("t", e.title);
                arr.put(o);
            }
            getSharedPreferences(PREF_HISTORY, MODE_PRIVATE).edit().putString(KEY_HISTORY_JSON, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private List<HistoryEntry> loadHistory() {
        List<HistoryEntry> out = new ArrayList<>();
        try {
            String raw = getSharedPreferences(PREF_HISTORY, MODE_PRIVATE).getString(KEY_HISTORY_JSON, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new HistoryEntry(o.optString("u"), o.optString("t")));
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
            LinearLayout row = new LinearLayout(parent.getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, dp(4));
            row.setLayoutParams(lp);

            ImageView iv = new ImageView(parent.getContext());
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(22), dp(22));
            ivLp.setMarginEnd(dp(14));
            iv.setLayoutParams(ivLp);
            row.addView(iv);

            TextView tv = new TextView(parent.getContext());
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv);

            return new VH(row, iv, tv);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            NetworkBrowser.NetItem item = items.get(position);
            LinearLayout row = holder.row;
            ImageView iv = holder.icon;
            TextView tv = holder.title;

            if (item.type == NetworkBrowser.TYPE_HEADER) {
                iv.setVisibility(View.GONE);
                row.setBackground(null);
                row.setPadding(dp(4), dp(14), dp(4), dp(4));
                row.setFocusable(false);
                row.setClickable(false);
                row.setOnClickListener(null);
                row.setOnLongClickListener(null);
                tv.setText(item.title);
                tv.setTextColor(Color.parseColor("#80FFFFFF"));
                tv.setTextSize(12);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                return;
            }

            iv.setVisibility(View.VISIBLE);
            iv.setImageResource(pickIcon(item.type));
            row.setBackgroundResource(R.drawable.tv_card_bg);
            row.setPadding(dp(16), dp(13), dp(16), dp(13));
            row.setFocusable(true);
            row.setClickable(true);

            String display = item.title != null ? item.title.replace("[Folder] ", "") : "";
            if (item.type == NetworkBrowser.TYPE_MEDIA || item.type == TYPE_HISTORY_ITEM) {
                display = OsdBadgeHelper.cleanTitle(display);
            }
            tv.setText(display);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(15);
            tv.setTypeface(Typeface.DEFAULT);

            row.setOnClickListener(v -> {
                switch (item.type) {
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
                        getSharedPreferences(PREF_HISTORY, MODE_PRIVATE).edit().clear().apply();
                        refreshCurrentTab();
                        break;
                    case TYPE_HISTORY_ITEM:
                        if (item.path != null) launchPlayer(item.path, item.title, null, null, 0);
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
                        openFolder(activeServer, nextTarget, item.title.replace("[Folder] ", ""), true);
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
            } else {
                row.setOnLongClickListener(null);
            }
        }

        private int pickIcon(int type) {
            if (type == NetworkBrowser.TYPE_FOLDER) return R.drawable.ic_osd_folder;
            if (type == NetworkBrowser.TYPE_MEDIA || type == TYPE_HISTORY_ITEM) return R.drawable.ic_item_media;
            if (type == NetworkBrowser.TYPE_STREAM_URL) return R.drawable.ic_item_link;
            if (type == NetworkBrowser.TYPE_DLNA_SERVER || type == NetworkBrowser.TYPE_SMB_SERVER
                    || type == NetworkBrowser.TYPE_FTP_SERVER) return R.drawable.ic_nav_network;
            return R.drawable.ic_nav_home;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final LinearLayout row;
            final ImageView icon;
            final TextView title;
            VH(LinearLayout row, ImageView icon, TextView title) {
                super(row);
                this.row = row;
                this.icon = icon;
                this.title = title;
            }
        }
    }
}

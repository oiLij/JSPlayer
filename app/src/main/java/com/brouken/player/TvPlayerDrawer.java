package com.brouken.player;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TvPlayerDrawer {

    public static class RowItem {
        public final String title;
        public final String subtitle;
        public final boolean selected;
        public final boolean isDivider;
        public final Runnable onClick;

        public RowItem(String title, String subtitle, boolean selected, Runnable onClick) {
            this.title = title;
            this.subtitle = subtitle;
            this.selected = selected;
            this.isDivider = false;
            this.onClick = onClick;
        }

        public static RowItem divider(String label) {
            return new RowItem(label, null, false, true);
        }

        private RowItem(String title, String subtitle, boolean selected, boolean isDivider) {
            this.title = title;
            this.subtitle = subtitle;
            this.selected = selected;
            this.isDivider = isDivider;
            this.onClick = null;
        }
    }

    public static void show(Context ctx, String headerTitle, List<RowItem> rows) {
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.tv_drawer_bg);
        root.setPadding(dp(ctx, 18), dp(ctx, 18), dp(ctx, 18), dp(ctx, 18));

        TextView header = new TextView(ctx);
        header.setText(headerTitle);
        header.setTextColor(Color.WHITE);
        header.setTextSize(18);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(ctx, 4), 0, dp(ctx, 4), dp(ctx, 12));
        root.addView(header);

        View topLine = new View(ctx);
        topLine.setBackgroundColor(Color.parseColor("#26FFFFFF"));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
        lineLp.bottomMargin = dp(ctx, 10);
        topLine.setLayoutParams(lineLp);
        root.addView(topLine);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View firstFocus = null;
        View selectedFocus = null;

        for (RowItem item : rows) {
            if (item.isDivider) {
                TextView div = new TextView(ctx);
                div.setText(item.title);
                div.setTextColor(Color.parseColor("#80FFFFFF"));
                div.setTextSize(11);
                div.setTypeface(Typeface.DEFAULT_BOLD);
                div.setPadding(dp(ctx, 6), dp(ctx, 14), dp(ctx, 6), dp(ctx, 6));
                list.addView(div);
                continue;
            }

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.tv_card_bg);
            row.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
            row.setFocusable(true);
            row.setClickable(true);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(ctx, 8);
            row.setLayoutParams(rLp);

            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvTitle = new TextView(ctx);
            tvTitle.setText(item.title);
            tvTitle.setTextColor(item.selected ? OsdBadgeHelper.COLOR_CYAN : Color.WHITE);
            tvTitle.setTextSize(15);
            tvTitle.setMaxLines(1);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            if (item.selected) tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            textCol.addView(tvTitle);

            if (item.subtitle != null && !item.subtitle.isEmpty()) {
                TextView tvSub = new TextView(ctx);
                tvSub.setText(item.subtitle);
                tvSub.setTextColor(Color.parseColor("#99FFFFFF"));
                tvSub.setTextSize(12);
                tvSub.setMaxLines(1);
                tvSub.setEllipsize(TextUtils.TruncateAt.END);
                textCol.addView(tvSub);
            }
            row.addView(textCol);

            if (item.selected) {
                TextView check = new TextView(ctx);
                check.setText("✓");
                check.setTextColor(OsdBadgeHelper.COLOR_CYAN);
                check.setTextSize(16);
                check.setTypeface(Typeface.DEFAULT_BOLD);
                check.setPadding(dp(ctx, 10), 0, 0, 0);
                row.addView(check);
            }

            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (item.onClick != null) item.onClick.run();
            });
            list.addView(row);

            if (firstFocus == null) firstFocus = row;
            if (item.selected && selectedFocus == null) selectedFocus = row;
        }

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            lp.width = dp(ctx, 350);
            lp.height = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.90f);
            lp.x = dp(ctx, 16);
            w.setAttributes(lp);
        }

        final View targetFocus = selectedFocus != null ? selectedFocus : firstFocus;
        dialog.setOnShowListener(d -> {
            if (targetFocus != null) targetFocus.requestFocus();
        });
        dialog.show();
    }

    public static Dialog showCustomView(Context ctx, String headerTitle, View customContent,
                                        String resetLabel, Runnable onReset, Runnable onDismiss) {
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.tv_drawer_bg);
        root.setPadding(dp(ctx, 18), dp(ctx, 18), dp(ctx, 18), dp(ctx, 18));

        TextView header = new TextView(ctx);
        header.setText(headerTitle);
        header.setTextColor(Color.WHITE);
        header.setTextSize(18);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(ctx, 4), 0, dp(ctx, 4), dp(ctx, 12));
        root.addView(header);

        View topLine = new View(ctx);
        topLine.setBackgroundColor(Color.parseColor("#26FFFFFF"));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
        lineLp.bottomMargin = dp(ctx, 10);
        topLine.setLayoutParams(lineLp);
        root.addView(topLine);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(customContent);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (resetLabel != null && onReset != null) {
            TextView btnReset = new TextView(ctx);
            btnReset.setText(resetLabel);
            btnReset.setTextColor(OsdBadgeHelper.COLOR_CYAN);
            btnReset.setTextSize(14);
            btnReset.setTypeface(Typeface.DEFAULT_BOLD);
            btnReset.setGravity(Gravity.CENTER);
            btnReset.setBackgroundResource(R.drawable.tv_card_bg);
            btnReset.setPadding(dp(ctx, 14), dp(ctx, 11), dp(ctx, 14), dp(ctx, 11));
            btnReset.setFocusable(true);
            btnReset.setClickable(true);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.topMargin = dp(ctx, 10);
            btnReset.setLayoutParams(rLp);
            btnReset.setOnClickListener(v -> onReset.run());
            root.addView(btnReset);
        }

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            lp.width = dp(ctx, 360);
            lp.height = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.90f);
            lp.x = dp(ctx, 16);
            w.setAttributes(lp);
        }
        if (onDismiss != null) {
            dialog.setOnDismissListener(d -> onDismiss.run());
        }
        dialog.show();
        return dialog;
    }

    public static Dialog showCenterModal(Context ctx, String headerTitle, View customContent, int widthDp) {
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.tv_drawer_bg);
        root.setPadding(dp(ctx, 22), dp(ctx, 20), dp(ctx, 22), dp(ctx, 20));

        TextView header = new TextView(ctx);
        header.setText(headerTitle);
        header.setTextColor(Color.WHITE);
        header.setTextSize(19);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(ctx, 4), 0, dp(ctx, 4), dp(ctx, 12));
        root.addView(header);

        View topLine = new View(ctx);
        topLine.setBackgroundColor(Color.parseColor("#26FFFFFF"));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
        lineLp.bottomMargin = dp(ctx, 14);
        topLine.setLayoutParams(lineLp);
        root.addView(topLine);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(customContent);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.CENTER;
            int maxW = (int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.88f);
            lp.width = Math.min(dp(ctx, widthDp), maxW);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        dialog.show();
        return dialog;
    }

    public static void showTrackDrawer(Context ctx, ExoPlayer player, int trackType,
                                       String headerTitle, List<RowItem> footerRows, Runnable onChanged) {
        showTrackDrawerInternal(ctx, player, trackType, headerTitle, footerRows, onChanged, false);
    }

    private static void showTrackDrawerInternal(Context ctx, ExoPlayer player, int trackType,
                                                String headerTitle, List<RowItem> footerRows,
                                                Runnable onChanged, boolean showAllSubs) {
        if (player == null) return;
        List<RowItem> rows = new ArrayList<>();
        boolean isDisabled = player.getTrackSelectionParameters().disabledTrackTypes.contains(trackType);

        if (trackType == C.TRACK_TYPE_TEXT) {
            rows.add(new RowItem("Off", "Disable subtitles", isDisabled, () -> {
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
                if (onChanged != null) onChanged.run();
            }));
        }

        Tracks tracks = player.getCurrentTracks();
        List<RowItem> orderedTracks = new ArrayList<>();

        if (trackType == C.TRACK_TYPE_TEXT) {
            List<RowItem> engFirst = new ArrayList<>();
            List<RowItem> others = new ArrayList<>();
            int idx = 1;
            for (Tracks.Group g : tracks.getGroups()) {
                if (g.getType() != C.TRACK_TYPE_TEXT) continue;
                for (int i = 0; i < g.length; i++) {
                    if (!g.isTrackSupported(i)) continue;
                    Format f = g.getTrackFormat(i);
                    String lang = f.language != null ? new Locale(f.language).getDisplayLanguage() : "Track " + idx;
                    String title = (f.label != null && !f.label.isEmpty()) ? f.label : lang;
                    String sub = buildTrackMeta(f, C.TRACK_TYPE_TEXT);
                    boolean selected = !isDisabled && g.isTrackSelected(i);
                    final int trackIndex = i;
                    RowItem r = new RowItem(title, sub, selected, () -> {
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), trackIndex))
                                .build());
                        if (onChanged != null) onChanged.run();
                    });
                    if (isEnglishTrack(f)) engFirst.add(r);
                    else others.add(r);
                    idx++;
                }
            }
            orderedTracks.addAll(engFirst);
            orderedTracks.addAll(others);

            final int MAX_COLLAPSED = 4;
            if (orderedTracks.size() > MAX_COLLAPSED) {
                int limit = showAllSubs ? orderedTracks.size() : MAX_COLLAPSED;
                for (int i = 0; i < limit; i++) {
                    rows.add(orderedTracks.get(i));
                }
                int hiddenCount = orderedTracks.size() - MAX_COLLAPSED;
                String toggleTitle = showAllSubs
                        ? "Show Fewer Subtitles  ▴"
                        : "More Subtitles (+" + hiddenCount + ")  ▾";
                String toggleSub = showAllSubs
                        ? "Collapse back to top 4 tracks"
                        : "Show all " + orderedTracks.size() + " subtitle tracks";
                rows.add(new RowItem(toggleTitle, toggleSub, false, () ->
                        showTrackDrawerInternal(ctx, player, trackType, headerTitle, footerRows, onChanged, !showAllSubs)));
            } else {
                rows.addAll(orderedTracks);
            }
        } else {
            int idx = 1;
            for (Tracks.Group g : tracks.getGroups()) {
                if (g.getType() != trackType) continue;
                for (int i = 0; i < g.length; i++) {
                    if (!g.isTrackSupported(i)) continue;
                    Format f = g.getTrackFormat(i);
                    String lang = f.language != null ? new Locale(f.language).getDisplayLanguage() : "Track " + idx;
                    String title = (f.label != null && !f.label.isEmpty()) ? f.label : lang;
                    String sub = buildTrackMeta(f, trackType);
                    boolean selected = !isDisabled && g.isTrackSelected(i);
                    final int trackIndex = i;
                    rows.add(new RowItem(title, sub, selected, () -> {
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(trackType, false)
                                .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), trackIndex))
                                .build());
                        if (onChanged != null) onChanged.run();
                    }));
                    idx++;
                }
            }
        }

        if (rows.isEmpty()) {
            rows.add(new RowItem("No tracks available", null, false, null));
        }
        if (footerRows != null && !footerRows.isEmpty()) {
            rows.addAll(footerRows);
        }
        show(ctx, headerTitle, rows);
    }

    public static void showSpeedDrawer(Context ctx, ExoPlayer player, Runnable onChanged) {
        if (player == null) return;
        float current = player.getPlaybackParameters().speed;
        float[] speeds = {0.25f, 0.5f, 0.75f, 0.9f, 1.0f, 1.15f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f};
        List<RowItem> rows = new ArrayList<>();
        for (float s : speeds) {
            String label = (s == 1.0f) ? "1.0x (Normal)" : String.format(Locale.US, "%.2fx", s).replaceAll("0x$", "x");
            boolean selected = Math.abs(current - s) < 0.02f;
            rows.add(new RowItem(label, null, selected, () -> {
                player.setPlaybackSpeed(s);
                if (onChanged != null) onChanged.run();
            }));
        }
        show(ctx, "Playback Speed", rows);
    }

    private static boolean isEnglishTrack(Format f) {
        if (f.language != null) {
            String l = f.language.trim().toLowerCase(Locale.US);
            if (l.equals("en") || l.equals("eng") || l.startsWith("en-") || l.startsWith("en_")) {
                return true;
            }
        }
        if (f.label != null && f.label.toLowerCase(Locale.US).contains("english")) {
            return true;
        }
        return false;
    }
    
    private static String buildTrackMeta(Format f, int trackType) {
        if (trackType == C.TRACK_TYPE_AUDIO) {
            String ch = f.channelCount >= 8 ? "7.1" : (f.channelCount == 6 ? "5.1" : (f.channelCount == 2 ? "2.0" : ""));
            String mime = f.sampleMimeType != null ? f.sampleMimeType.replace("audio/", "").toUpperCase(Locale.US) : "";
            return (mime + " " + ch).trim();
        }
        return f.sampleMimeType != null ? f.sampleMimeType.replace("application/", "").replace("text/", "").toUpperCase(Locale.US) : "";
    }

    private static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }
}

package com.brouken.player;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.media3.common.C;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class OsdBadgeHelper {

    public static View createLabeledTile(Context ctx, View originalButton, @DrawableRes int iconRes, String label) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setBackgroundResource(R.drawable.osd_btn_focus_bg);

        int padH = dp(ctx, 10);
        int padV = dp(ctx, 5);
        tile.setPadding(padH, padV, padH, padV);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(ctx, 50));
        lp.setMarginStart(dp(ctx, 4));
        tile.setLayoutParams(lp);

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22)));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.addView(iv);

        TextView tv = new TextView(ctx);
        tv.setTag("osd_tile_label");
        tv.setText(label);
        tv.setTextColor(Color.parseColor("#E6FFFFFF"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        tvLp.topMargin = dp(ctx, 3);
        tv.setLayoutParams(tvLp);
        tile.addView(tv);

        tile.setOnClickListener(v -> {
            if (originalButton != null) originalButton.performClick();
        });
        tile.setOnLongClickListener(v -> originalButton != null && originalButton.performLongClick());
        return tile;
    }

    public static void updateTileLabel(View tile, String newLabel) {
        if (tile == null) return;
        TextView tv = tile.findViewWithTag("osd_tile_label");
        if (tv != null) tv.setText(newLabel);
    }

    public static void updateTopBar(Context ctx, LinearLayout badgeContainer, TextView clockView,
                                    TextView endsAtView, ExoPlayer player, boolean passthroughEnabled) {
        updateClock(clockView, endsAtView, player);
        if (ctx == null || badgeContainer == null) return;
        badgeContainer.removeAllViews();
        if (player == null) return;

        Format videoFormat = null;
        Format audioFormat = null;
        Tracks tracks = player.getCurrentTracks();
        if (tracks != null) {
            for (Tracks.Group group : tracks.getGroups()) {
                if (!group.isSelected()) continue;
                for (int i = 0; i < group.length; i++) {
                    if (!group.isTrackSelected(i)) continue;
                    Format f = group.getTrackFormat(i);
                    if (group.getType() == C.TRACK_TYPE_VIDEO && videoFormat == null) videoFormat = f;
                    else if (group.getType() == C.TRACK_TYPE_AUDIO && audioFormat == null) audioFormat = f;
                }
            }
        }

        // 1. Flat HDR10 / DV logo
        if (videoFormat != null) {
            String hdr = formatHdr(videoFormat);
            if (hdr != null) {
                addFlatItem(ctx, badgeContainer, R.drawable.ic_badge_hdr, hdr, 0, Color.parseColor("#E6FFFFFF"), false);
            }
        }

        // 2. Flat Dolby Double-D / Audio logo
        if (audioFormat != null) {
            String audioLabel = formatAudio(audioFormat);
            if (audioLabel != null) {
                int icon = isDolby(audioFormat) ? R.drawable.ic_badge_dolby : 0;
                addFlatItem(ctx, badgeContainer, icon, audioLabel, 0, Color.parseColor("#E6FFFFFF"), false);
            }
        }

        // 3. Thin-bordered 1080p / 4K logo
        if (videoFormat != null && videoFormat.height > 0) {
            String res = formatResolution(videoFormat.width, videoFormat.height);
            addFlatItem(ctx, badgeContainer, 0, res, R.drawable.osd_res_outline, Color.parseColor("#E6FFFFFF"), true);
        }

        // 4. Flat HEVC / AVC / AV1 text
        if (videoFormat != null) {
            String vCodec = formatVideoCodec(videoFormat);
            if (vCodec != null) {
                addFlatItem(ctx, badgeContainer, 0, vCodec, 0, Color.parseColor("#CCFFFFFF"), false);
            }
        }

        // 5. Compact Cyan PT / Amber PCM pill
        if (passthroughEnabled) {
            addFlatItem(ctx, badgeContainer, 0, "PT", R.drawable.osd_badge_pt_bg, Color.parseColor("#00E5FF"), true);
        } else {
            addFlatItem(ctx, badgeContainer, 0, "PCM", R.drawable.osd_badge_pcm_bg, Color.parseColor("#FFB300"), true);
        }
    }

    public static void updateClock(TextView clockView, TextView endsAtView, ExoPlayer player) {
        SimpleDateFormat fmt = new SimpleDateFormat("hh:mm a", Locale.getDefault());
        long now = System.currentTimeMillis();
        if (clockView != null) {
            clockView.setText(fmt.format(new Date(now)));
        }
        if (endsAtView != null) {
            if (player != null && player.getDuration() > 0 && player.getDuration() != C.TIME_UNSET) {
                long remMs = Math.max(0L, player.getDuration() - player.getCurrentPosition());
                float speed = Math.max(0.25f, player.getPlaybackParameters().speed);
                long endMs = now + (long) (remMs / speed);
                endsAtView.setText("Ends " + fmt.format(new Date(endMs)));
                endsAtView.setVisibility(View.VISIBLE);
            } else {
                endsAtView.setVisibility(View.GONE);
            }
        }
    }

    private static void addFlatItem(Context ctx, LinearLayout container, @DrawableRes int iconRes,
                                    String label, @DrawableRes int bgRes, int textColor, boolean padded) {
        LinearLayout item = new LinearLayout(ctx);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        if (bgRes != 0) item.setBackgroundResource(bgRes);
        if (padded) item.setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(ctx, 12));
        item.setLayoutParams(lp);

        if (iconRes != 0) {
            ImageView iv = new ImageView(ctx);
            iv.setImageResource(iconRes);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(ctx, 15), dp(ctx, 15));
            ivLp.setMarginEnd(dp(ctx, 4));
            iv.setLayoutParams(ivLp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            item.addView(iv);
        }

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setIncludeFontPadding(false);
        item.addView(tv);

        container.addView(item);
    }

    private static String formatResolution(int w, int h) {
        if (w >= 3800 || h >= 2100) return "4K";
        if (w >= 2500 || h >= 1400) return "1440p";
        if (w >= 1800 || h >= 1000) return "1080p";
        if (w >= 1200 || h >= 700) return "720p";
        return h + "p";
    }

    private static String formatHdr(Format f) {
        String mime = f.sampleMimeType != null ? f.sampleMimeType : "";
        String codecs = f.codecs != null ? f.codecs.toLowerCase(Locale.US) : "";
        if (MimeTypes.VIDEO_DOLBY_VISION.equals(mime) || codecs.startsWith("dvhe") || codecs.startsWith("dvh1")) return "DV";
        ColorInfo ci = f.colorInfo;
        if (ci != null) {
            if (ci.colorTransfer == C.COLOR_TRANSFER_ST2084) return "HDR10";
            if (ci.colorTransfer == C.COLOR_TRANSFER_HLG) return "HLG";
        }
        return null;
    }

    private static String formatVideoCodec(Format f) {
        String mime = f.sampleMimeType != null ? f.sampleMimeType : "";
        if (MimeTypes.VIDEO_H265.equals(mime) || MimeTypes.VIDEO_DOLBY_VISION.equals(mime)) return "HEVC";
        if (MimeTypes.VIDEO_H264.equals(mime)) return "AVC";
        if (MimeTypes.VIDEO_AV1.equals(mime)) return "AV1";
        if (MimeTypes.VIDEO_VP9.equals(mime)) return "VP9";
        return null;
    }

    private static boolean isDolby(Format f) {
        String mime = f.sampleMimeType != null ? f.sampleMimeType : "";
        return MimeTypes.AUDIO_E_AC3_JOC.equals(mime) || MimeTypes.AUDIO_E_AC3.equals(mime)
                || MimeTypes.AUDIO_AC3.equals(mime) || MimeTypes.AUDIO_TRUEHD.equals(mime);
    }

    private static String formatAudio(Format f) {
        String mime = f.sampleMimeType != null ? f.sampleMimeType : "";
        String ch = f.channelCount >= 8 ? " 7.1" : (f.channelCount == 6 ? " 5.1" : (f.channelCount == 2 ? " 2.0" : ""));
        if (MimeTypes.AUDIO_E_AC3_JOC.equals(mime)) return "Dolby Atmos";
        if (MimeTypes.AUDIO_E_AC3.equals(mime)) return "Dolby DD+" + ch;
        if (MimeTypes.AUDIO_AC3.equals(mime)) return "Dolby DD" + ch;
        if (MimeTypes.AUDIO_TRUEHD.equals(mime)) return "TrueHD" + ch;
        if (mime.contains("dts")) return "DTS" + ch;
        if (MimeTypes.AUDIO_FLAC.equals(mime)) return "FLAC" + ch;
        if (MimeTypes.AUDIO_OPUS.equals(mime)) return "Opus" + ch;
        if (MimeTypes.AUDIO_AAC.equals(mime)) return "AAC" + ch;
        return null;
    }

    private static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }
}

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

import java.util.Locale;

public class OsdBadgeHelper {

    public static void updateBadges(Context context, LinearLayout container, ExoPlayer player, boolean passthroughEnabled) {
        if (context == null || container == null) return;
        container.removeAllViews();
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
                    if (group.getType() == C.TRACK_TYPE_VIDEO && videoFormat == null) {
                        videoFormat = f;
                    } else if (group.getType() == C.TRACK_TYPE_AUDIO && audioFormat == null) {
                        audioFormat = f;
                    }
                }
            }
        }

        // 1. Resolution Badge
        if (videoFormat != null && videoFormat.height > 0) {
            String res = formatResolution(videoFormat.width, videoFormat.height);
            addBadge(context, container, R.drawable.ic_badge_res, res, R.drawable.osd_badge_bg, Color.WHITE);
        }

        // 2. HDR / Dolby Vision Badge (hidden on SDR)
        if (videoFormat != null) {
            String hdr = formatHdr(videoFormat);
            if (hdr != null) {
                addBadge(context, container, R.drawable.ic_badge_hdr, hdr, R.drawable.osd_badge_bg, Color.WHITE);
            }
        }

        // 3. Audio Codec + Channels Badge (Dolby Double-D icon for AC3/EAC3/Atmos/TrueHD)
        if (audioFormat != null) {
            String audioLabel = formatAudio(audioFormat);
            if (audioLabel != null) {
                int icon = isDolby(audioFormat) ? R.drawable.ic_badge_dolby : 0;
                addBadge(context, container, icon, audioLabel, R.drawable.osd_badge_bg, Color.WHITE);
            }
        }

        // 4. Video Codec Badge
        if (videoFormat != null) {
            String vCodec = formatVideoCodec(videoFormat);
            if (vCodec != null) {
                addBadge(context, container, R.drawable.ic_badge_codec, vCodec, R.drawable.osd_badge_bg, Color.WHITE);
            }
        }

        // 5. Output Mode Badge (PT cyan / PCM amber)
        if (passthroughEnabled) {
            addBadge(context, container, 0, "PT", R.drawable.osd_badge_pt_bg, Color.parseColor("#00E5FF"));
        } else {
            addBadge(context, container, 0, "PCM", R.drawable.osd_badge_pcm_bg, Color.parseColor("#FFB300"));
        }

        // 6. Active Playback Speed Badge (only when != 1.0x)
        float speed = player.getPlaybackParameters().speed;
        if (Math.abs(speed - 1.0f) > 0.02f) {
            String speedStr = String.format(Locale.US, "%.2fx", speed).replaceAll("0+x$", "x").replace(".x", "x");
            addBadge(context, container, 0, speedStr, R.drawable.osd_badge_bg, Color.parseColor("#00E5FF"));
        }
    }

    private static void addBadge(Context ctx, LinearLayout container, @DrawableRes int iconRes,
                                 String label, @DrawableRes int bgRes, int textColor) {
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackgroundResource(bgRes);

        int padH = dp(ctx, 8);
        int padV = dp(ctx, 4);
        pill.setPadding(padH, padV, padH, padV);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(ctx, 6));
        pill.setLayoutParams(lp);

        if (iconRes != 0) {
            ImageView iv = new ImageView(ctx);
            iv.setImageResource(iconRes);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(ctx, 14), dp(ctx, 14));
            ivLp.setMarginEnd(dp(ctx, 4));
            iv.setLayoutParams(ivLp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            pill.addView(iv);
        }

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setIncludeFontPadding(false);
        pill.addView(tv);

        container.addView(pill);
    }

    private static String formatResolution(int w, int h) {
        if (w >= 3800 || h >= 2100) return "4K";
        if (w >= 2500 || h >= 1400) return "1440p";
        if (w >= 1800 || h >= 1000) return "1080p";
        if (w >= 1200 || h >= 700) return "720p";
        if (h >= 460) return "480p";
        return h + "p";
    }

    private static String formatHdr(Format f) {
        String mime = f.sampleMimeType != null ? f.sampleMimeType : "";
        String codecs = f.codecs != null ? f.codecs.toLowerCase(Locale.US) : "";
        if (MimeTypes.VIDEO_DOLBY_VISION.equals(mime) || codecs.startsWith("dvhe") || codecs.startsWith("dvh1")) {
            return "DV";
        }
        ColorInfo ci = f.colorInfo;
        if (ci != null) {
            if (ci.colorTransfer == C.COLOR_TRANSFER_ST2084) {
                return (ci.hdrStaticInfo != null && ci.hdrStaticInfo.length > 0) ? "HDR10" : "HDR10";
            }
            if (ci.colorTransfer == C.COLOR_TRANSFER_HLG) {
                return "HLG";
            }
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
        return MimeTypes.AUDIO_E_AC3_JOC.equals(mime)
                || MimeTypes.AUDIO_E_AC3.equals(mime)
                || MimeTypes.AUDIO_AC3.equals(mime)
                || MimeTypes.AUDIO_TRUEHD.equals(mime);
    }

    private static String formatAudio(Format f) {
        String mime = f.sampleMimeType != null ? f.sampleMimeType : "";
        String ch = formatChannels(f.channelCount);
        if (MimeTypes.AUDIO_E_AC3_JOC.equals(mime)) return "Atmos" + ch;
        if (MimeTypes.AUDIO_E_AC3.equals(mime)) return "DD+" + ch;
        if (MimeTypes.AUDIO_AC3.equals(mime)) return "DD" + ch;
        if (MimeTypes.AUDIO_TRUEHD.equals(mime)) return "TrueHD" + ch;
        if (mime.contains("dts")) return "DTS" + ch;
        if (MimeTypes.AUDIO_FLAC.equals(mime)) return "FLAC" + ch;
        if (MimeTypes.AUDIO_OPUS.equals(mime)) return "Opus" + ch;
        if (MimeTypes.AUDIO_AAC.equals(mime)) return "AAC" + ch;
        return null;
    }

    private static String formatChannels(int count) {
        if (count >= 8) return " 7.1";
        if (count == 6) return " 5.1";
        if (count == 2) return " 2.0";
        if (count == 1) return " 1.0";
        return "";
    }

    private static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }
}

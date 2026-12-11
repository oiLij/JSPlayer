package com.brouken.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.SubtitleView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class SubtitleStyleHelper {
    public static final int REQUEST_PICK_FONT = 9913;
    public static final float DEFAULT_BOTTOM_PADDING = SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION * 2f / 3f;
    private static final String PREFS_NAME = "jsplayer_sub_style";
    private static final int[] SIZE_STEPS = {75, 80, 90, 100, 110, 120, 130, 140, 150};

    private static final String[] BUILTIN_FONT_NAMES = {
            "Default",
            "Sans-Serif (Clean)",
            "Roboto Medium",
            "Netflix Sans",
            "Monospace",
            "Custom (.ttf/.otf)"
    };

    private static final String[] TEXT_COLOR_NAMES = {"White", "Yellow", "Cyan", "Green", "Light Gray", "Orange", "Magenta"};
    private static final int[] TEXT_COLOR_RGB = {0xFFFFFF, 0xFFEB3B, 0x00E5FF, 0x76FF03, 0xCFD8DC, 0xFF9800, 0xFF4081};

    private static final String[] TEXT_ALPHA_NAMES = {"100%", "85%", "70%"};
    private static final int[] TEXT_ALPHA_VALS = {255, 217, 179};

    private static final String[] BG_NAMES = {"None (0%)", "Black 35%", "Black 60%", "Black 85%", "Black 100%", "Dark Gray 75%", "Navy 75%"};
    private static final int[] BG_COLORS = {
            Color.TRANSPARENT,
            Color.argb(90, 0, 0, 0),
            Color.argb(153, 0, 0, 0),
            Color.argb(217, 0, 0, 0),
            Color.BLACK,
            Color.argb(191, 38, 50, 56),
            Color.argb(191, 13, 27, 62)
    };

    private static final String[] EDGE_TYPE_NAMES = {"Outline", "Drop Shadow", "Raised", "Depressed", "None"};
    private static final int[] EDGE_TYPES = {
            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
            CaptionStyleCompat.EDGE_TYPE_RAISED,
            CaptionStyleCompat.EDGE_TYPE_DEPRESSED,
            CaptionStyleCompat.EDGE_TYPE_NONE
    };

    private static final String[] EDGE_COLOR_NAMES = {"Black", "Dark Gray", "White", "Blue", "Red"};
    private static final int[] EDGE_COLORS = {Color.BLACK, Color.DKGRAY, Color.WHITE, Color.BLUE, Color.RED};

    private static final String[] WINDOW_NAMES = {"None", "Black 40%", "Black 75%"};
    private static final int[] WINDOW_COLORS = {Color.TRANSPARENT, Color.argb(102, 0, 0, 0), Color.argb(191, 0, 0, 0)};

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static int clampSize(int val) {
        int best = 100;
        int bestDiff = Integer.MAX_VALUE;
        for (int s : SIZE_STEPS) {
            int diff = Math.abs(s - val);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = s;
            }
        }
        return best;
    }

    private static int stepSize(int current, int dir) {
        int norm = clampSize(current);
        for (int i = 0; i < SIZE_STEPS.length; i++) {
            if (SIZE_STEPS[i] == norm) {
                int nextIdx = Math.max(0, Math.min(SIZE_STEPS.length - 1, i + dir));
                return SIZE_STEPS[nextIdx];
            }
        }
        return 100;
    }

    public static float getSizeMultiplier(Context ctx) {
        int pct = clampSize(prefs(ctx).getInt("sizePercent", 100));
        return (pct * 1.10f) / 100f;
    }

    public static void applyStyle(Context ctx, SubtitleView subtitleView, Prefs appPrefs) {
        if (subtitleView == null) return;
        SharedPreferences p = prefs(ctx);

        int verticalOffset = Math.max(-3, Math.min(15, p.getInt("verticalOffset", 0)));
        boolean bold = p.getBoolean("bold", appPrefs != null && appPrefs.subtitleStyleBold);
        boolean italic = p.getBoolean("italic", false);
        int fontIdx = p.getInt("fontIdx", 0) % BUILTIN_FONT_NAMES.length;
        int textColorIdx = p.getInt("textColorIdx", 0) % TEXT_COLOR_RGB.length;
        int textAlphaIdx = p.getInt("textAlphaIdx", 0) % TEXT_ALPHA_VALS.length;
        int bgColorIdx = p.getInt("bgColorIdx", 0) % BG_COLORS.length;
        int edgeTypeIdx = p.getInt("edgeTypeIdx", 0) % EDGE_TYPES.length;
        int edgeColorIdx = p.getInt("edgeColorIdx", 0) % EDGE_COLORS.length;
        int windowColorIdx = p.getInt("windowColorIdx", 0) % WINDOW_COLORS.length;
        boolean overrideEmbedded = p.getBoolean("overrideEmbedded", false);
        String fontPath = p.getString("customFontPath", "");

        int rgb = TEXT_COLOR_RGB[textColorIdx];
        int fgColor = Color.argb(TEXT_ALPHA_VALS[textAlphaIdx], Color.red(rgb), Color.green(rgb), Color.blue(rgb));

        Typeface baseTf = Typeface.DEFAULT;
        if (fontIdx == 1) {
            baseTf = Typeface.SANS_SERIF;
        } else if (fontIdx == 2) {
            try {
                baseTf = Typeface.createFromAsset(ctx.getAssets(), "fonts/Roboto-Medium.ttf");
            } catch (Exception e) {
                baseTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            }
        } else if (fontIdx == 3) {
            try {
                baseTf = Typeface.createFromAsset(ctx.getAssets(), "fonts/NetflixSans.ttf");
            } catch (Exception e) {
                baseTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            }
        } else if (fontIdx == 4) {
            baseTf = Typeface.MONOSPACE;
        } else if (fontIdx == 5 && fontPath != null && !fontPath.isEmpty()) {
            File f = new File(fontPath);
            if (f.exists() && f.length() > 0) {
                try {
                    baseTf = Typeface.createFromFile(f);
                } catch (Exception ignored) {
                }
            }
        }
        int tfStyle = (bold && italic) ? Typeface.BOLD_ITALIC : (bold ? Typeface.BOLD : (italic ? Typeface.ITALIC : Typeface.NORMAL));
        Typeface finalTf = Typeface.create(baseTf, tfStyle);

        CaptionStyleCompat style = new CaptionStyleCompat(
                fgColor,
                BG_COLORS[bgColorIdx],
                WINDOW_COLORS[windowColorIdx],
                EDGE_TYPES[edgeTypeIdx],
                EDGE_COLORS[edgeColorIdx],
                finalTf
        );

        subtitleView.setStyle(style);
        subtitleView.setBottomPaddingFraction(DEFAULT_BOTTOM_PADDING);

        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        float translateY = -(verticalOffset / 100f) * screenH;
        subtitleView.setTranslationY(translateY);

        boolean applyEmbedded = !overrideEmbedded && (appPrefs == null || appPrefs.subtitleStyleEmbedded);
        subtitleView.setApplyEmbeddedStyles(applyEmbedded);
    }

    public static boolean importFontFromUri(Context ctx, Uri uri) {
        if (uri == null) return false;
        File outFile = new File(ctx.getFilesDir(), "custom_subtitle_font.ttf");
        try (InputStream in = ctx.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(outFile)) {
            if (in == null) return false;
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
            out.flush();
            if (outFile.length() == 0) return false;
            Typeface tf = Typeface.createFromFile(outFile);
            if (tf == null) return false;

            String name = "Custom Font";
            try (Cursor cursor = ctx.getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) name = cursor.getString(idx);
                }
            } catch (Exception ignored) {
            }

            prefs(ctx).edit()
                    .putString("customFontPath", outFile.getAbsolutePath())
                    .putString("customFontName", name)
                    .putInt("fontIdx", 5)
                    .putBoolean("overrideEmbedded", true)
                    .apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static TextView makeChip(Context ctx, String text, float d) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(13);
        tv.setGravity(android.view.Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.tv_card_bg);
        tv.setPadding((int) (10 * d), (int) (9 * d), (int) (10 * d), (int) (9 * d));
        tv.setFocusable(true);
        tv.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
        tv.setLayoutParams(lp);
        return tv;
    }

    private static TextView makeSectionLabel(Context ctx, String text, float d) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#90A4AE"));
        tv.setTextSize(12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding((int) (4 * d), (int) (12 * d), (int) (4 * d), (int) (4 * d));
        return tv;
    }

    public static void showAppearanceDialog(Activity activity, Runnable onLiveUpdate) {
        final SharedPreferences p = prefs(activity);
        final float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (8 * d));

        // Live Preview Stage (visible even when paused or no subtitle is on screen)
        android.widget.FrameLayout previewBox = new android.widget.FrameLayout(activity);
        previewBox.setBackgroundColor(Color.parseColor("#141B24"));
        previewBox.setPadding((int) (12 * d), (int) (16 * d), (int) (12 * d), (int) (16 * d));
        LinearLayout.LayoutParams pvBoxLp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, (int) (78 * d));
        pvBoxLp.bottomMargin = (int) (8 * d);
        previewBox.setLayoutParams(pvBoxLp);

        TextView previewText = new TextView(activity);
        previewText.setText("Sample Subtitle Preview");
        previewText.setGravity(android.view.Gravity.CENTER);
        previewText.setPadding((int) (8 * d), (int) (3 * d), (int) (8 * d), (int) (3 * d));
        android.widget.FrameLayout.LayoutParams pvTxtLp = new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
        previewBox.addView(previewText, pvTxtLp);
        root.addView(previewBox);

        // Position
        TextView posLabel = makeSectionLabel(activity, "VERTICAL POSITION", d);
        root.addView(posLabel);
        LinearLayout posRow = new LinearLayout(activity);
        posRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView posDown = makeChip(activity, "-1% Down", d);
        TextView posReset = makeChip(activity, "0%", d);
        TextView posUp = makeChip(activity, "+1% Up", d);
        posRow.addView(posDown);
        posRow.addView(posReset);
        posRow.addView(posUp);
        root.addView(posRow);

        // Size
        TextView sizeLabel = makeSectionLabel(activity, "FONT SIZE", d);
        root.addView(sizeLabel);
        LinearLayout sizeRow = new LinearLayout(activity);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView sizeDown = makeChip(activity, "A-", d);
        TextView sizeReset = makeChip(activity, "100%", d);
        TextView sizeUp = makeChip(activity, "A+", d);
        sizeRow.addView(sizeDown);
        sizeRow.addView(sizeReset);
        sizeRow.addView(sizeUp);
        root.addView(sizeRow);

        // Font
        TextView fontLabel = makeSectionLabel(activity, "FONT FAMILY", d);
        root.addView(fontLabel);
        LinearLayout fontRow = new LinearLayout(activity);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView cycleFontBtn = makeChip(activity, "Switch Font", d);
        TextView pickFontBtn = makeChip(activity, "Pick .ttf/.otf", d);
        fontRow.addView(cycleFontBtn);
        fontRow.addView(pickFontBtn);
        root.addView(fontRow);

        // Style & Color
        root.addView(makeSectionLabel(activity, "STYLE & COLOR", d));
        LinearLayout styleRow = new LinearLayout(activity);
        styleRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView boldBtn = makeChip(activity, "Bold", d);
        TextView italicBtn = makeChip(activity, "Italic", d);
        styleRow.addView(boldBtn);
        styleRow.addView(italicBtn);
        root.addView(styleRow);

        LinearLayout colorRow = new LinearLayout(activity);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView textColorBtn = makeChip(activity, "Color", d);
        TextView textAlphaBtn = makeChip(activity, "Opacity", d);
        colorRow.addView(textColorBtn);
        colorRow.addView(textAlphaBtn);
        root.addView(colorRow);

        // Background & Edge
        root.addView(makeSectionLabel(activity, "BACKGROUND & EDGE", d));
        LinearLayout bgRow = new LinearLayout(activity);
        bgRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView bgBtn = makeChip(activity, "Background", d);
        TextView windowBtn = makeChip(activity, "Window", d);
        bgRow.addView(bgBtn);
        bgRow.addView(windowBtn);
        root.addView(bgRow);

        LinearLayout edgeRow = new LinearLayout(activity);
        edgeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView edgeTypeBtn = makeChip(activity, "Edge", d);
        TextView edgeColorBtn = makeChip(activity, "Edge Color", d);
        edgeRow.addView(edgeTypeBtn);
        edgeRow.addView(edgeColorBtn);
        root.addView(edgeRow);

        LinearLayout ovRow = new LinearLayout(activity);
        ovRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView overrideBtn = makeChip(activity, "Override ASS/Embedded", d);
        ovRow.addView(overrideBtn);
        root.addView(ovRow);

        Runnable refresh = () -> {
            int offset = Math.max(-3, Math.min(15, p.getInt("verticalOffset", 0)));
            int sizePct = clampSize(p.getInt("sizePercent", 100));
            int fontIdx = p.getInt("fontIdx", 0) % BUILTIN_FONT_NAMES.length;
            boolean bold = p.getBoolean("bold", false);
            boolean italic = p.getBoolean("italic", false);
            int cIdx = p.getInt("textColorIdx", 0) % TEXT_COLOR_RGB.length;
            int aIdx = p.getInt("textAlphaIdx", 0) % TEXT_ALPHA_VALS.length;
            int bgIdx = p.getInt("bgColorIdx", 0) % BG_COLORS.length;
            int eIdx = p.getInt("edgeTypeIdx", 0) % EDGE_TYPES.length;
            int ecIdx = p.getInt("edgeColorIdx", 0) % EDGE_COLORS.length;
            int wIdx = p.getInt("windowColorIdx", 0) % WINDOW_COLORS.length;
            boolean ov = p.getBoolean("overrideEmbedded", false);

            String posTag = offset == 0 ? "0% (Default)" : (offset > 0 ? "+" + offset + "% (Up)" : offset + "% (Down)");
            posLabel.setText("VERTICAL POSITION  •  " + posTag);
            sizeLabel.setText("FONT SIZE  •  " + sizePct + "%");
            String fName = fontIdx == 5 ? p.getString("customFontName", "Custom") : BUILTIN_FONT_NAMES[fontIdx];
            fontLabel.setText("FONT FAMILY  •  " + fName);

            boldBtn.setText("Bold: " + (bold ? "ON" : "OFF"));
            boldBtn.setTextColor(bold ? Color.parseColor("#00E5FF") : Color.WHITE);
            italicBtn.setText("Italic: " + (italic ? "ON" : "OFF"));
            italicBtn.setTextColor(italic ? Color.parseColor("#00E5FF") : Color.WHITE);

            textColorBtn.setText("Color: " + TEXT_COLOR_NAMES[cIdx]);
            textAlphaBtn.setText("Opacity: " + TEXT_ALPHA_NAMES[aIdx]);
            bgBtn.setText("BG: " + BG_NAMES[bgIdx]);
            windowBtn.setText("Win: " + WINDOW_NAMES[wIdx]);
            edgeTypeBtn.setText("Edge: " + EDGE_TYPE_NAMES[eIdx]);
            edgeColorBtn.setText("Edge: " + EDGE_COLOR_NAMES[ecIdx]);
            overrideBtn.setText("Override ASS/Embedded: " + (ov ? "ON" : "OFF"));
            overrideBtn.setTextColor(ov ? Color.parseColor("#00E5FF") : Color.WHITE);

            // Update Live Preview Banner
            int rgb = TEXT_COLOR_RGB[cIdx];
            previewText.setTextColor(Color.argb(TEXT_ALPHA_VALS[aIdx], Color.red(rgb), Color.green(rgb), Color.blue(rgb)));
            previewText.setBackgroundColor(BG_COLORS[bgIdx]);
            previewText.setTextSize(13f * (sizePct / 100f));
            int tfStyle = (bold && italic) ? Typeface.BOLD_ITALIC : (bold ? Typeface.BOLD : (italic ? Typeface.ITALIC : Typeface.NORMAL));
            previewText.setTypeface(fontIdx == 4 ? Typeface.MONOSPACE : Typeface.SANS_SERIF, tfStyle);
            previewText.setTranslationY(-(offset * 1.4f * d));
            if (EDGE_TYPES[eIdx] == CaptionStyleCompat.EDGE_TYPE_NONE) {
                previewText.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
            } else {
                previewText.setShadowLayer(3f, 1.5f, 1.5f, EDGE_COLORS[ecIdx]);
            }

            if (onLiveUpdate != null) onLiveUpdate.run();
        };

        posDown.setOnClickListener(v -> { p.edit().putInt("verticalOffset", Math.max(-3, p.getInt("verticalOffset", 0) - 1)).apply(); refresh.run(); });
        posUp.setOnClickListener(v -> { p.edit().putInt("verticalOffset", Math.min(15, p.getInt("verticalOffset", 0) + 1)).apply(); refresh.run(); });
        posReset.setOnClickListener(v -> { p.edit().putInt("verticalOffset", 0).apply(); refresh.run(); });

        sizeDown.setOnClickListener(v -> { p.edit().putInt("sizePercent", stepSize(p.getInt("sizePercent", 100), -1)).apply(); refresh.run(); });
        sizeUp.setOnClickListener(v -> { p.edit().putInt("sizePercent", stepSize(p.getInt("sizePercent", 100), 1)).apply(); refresh.run(); });
        sizeReset.setOnClickListener(v -> { p.edit().putInt("sizePercent", 100).apply(); refresh.run(); });

        cycleFontBtn.setOnClickListener(v -> {
            boolean hasCustom = !p.getString("customFontPath", "").isEmpty();
            int maxIdx = hasCustom ? BUILTIN_FONT_NAMES.length : BUILTIN_FONT_NAMES.length - 1;
            p.edit().putInt("fontIdx", (p.getInt("fontIdx", 0) + 1) % maxIdx).apply();
            refresh.run();
        });
        boldBtn.setOnClickListener(v -> { p.edit().putBoolean("bold", !p.getBoolean("bold", false)).apply(); refresh.run(); });
        italicBtn.setOnClickListener(v -> { p.edit().putBoolean("italic", !p.getBoolean("italic", false)).apply(); refresh.run(); });
        textColorBtn.setOnClickListener(v -> { p.edit().putInt("textColorIdx", (p.getInt("textColorIdx", 0) + 1) % TEXT_COLOR_NAMES.length).apply(); refresh.run(); });
        textAlphaBtn.setOnClickListener(v -> { p.edit().putInt("textAlphaIdx", (p.getInt("textAlphaIdx", 0) + 1) % TEXT_ALPHA_NAMES.length).apply(); refresh.run(); });
        bgBtn.setOnClickListener(v -> { p.edit().putInt("bgColorIdx", (p.getInt("bgColorIdx", 0) + 1) % BG_NAMES.length).apply(); refresh.run(); });
        windowBtn.setOnClickListener(v -> { p.edit().putInt("windowColorIdx", (p.getInt("windowColorIdx", 0) + 1) % WINDOW_NAMES.length).apply(); refresh.run(); });
        edgeTypeBtn.setOnClickListener(v -> { p.edit().putInt("edgeTypeIdx", (p.getInt("edgeTypeIdx", 0) + 1) % EDGE_TYPE_NAMES.length).apply(); refresh.run(); });
        edgeColorBtn.setOnClickListener(v -> { p.edit().putInt("edgeColorIdx", (p.getInt("edgeColorIdx", 0) + 1) % EDGE_COLOR_NAMES.length).apply(); refresh.run(); });
        overrideBtn.setOnClickListener(v -> { p.edit().putBoolean("overrideEmbedded", !p.getBoolean("overrideEmbedded", false)).apply(); refresh.run(); });

        refresh.run();

        android.app.Dialog dialog = TvPlayerDrawer.showCustomView(
                activity, "Subtitle Style & Position", root, "Reset All Styles", () -> {
                    p.edit().clear().apply();
                    refresh.run();
                }, null);

        pickFontBtn.setOnClickListener(v -> {
            dialog.dismiss();
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            activity.startActivityForResult(intent, REQUEST_PICK_FONT);
        });

        posDown.requestFocus();
    }
}

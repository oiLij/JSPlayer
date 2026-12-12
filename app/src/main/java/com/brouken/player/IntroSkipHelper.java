package com.brouken.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class IntroSkipHelper {

    public static class SkipSegment {
        public final String type;
        public final long startMs;
        public final long endMs;
        public final String label;

        public SkipSegment(String type, long startMs, long endMs, String label) {
            this.type = type;
            this.startMs = startMs;
            this.endMs = endMs;
            this.label = label;
        }

        public String uniqueId() {
            return type + "_" + startMs + "_" + endMs;
        }
    }

    public static class ParsedMedia {
        public final String rawFilename;
        public final String cleanTitle;
        public final String imdbIdFromTag;
        public final boolean isTv;
        public final int season;
        public final int episode;
        public final int year;

        public ParsedMedia(String rawFilename, String cleanTitle, String imdbIdFromTag,
                           boolean isTv, int season, int episode, int year) {
            this.rawFilename = rawFilename;
            this.cleanTitle = cleanTitle;
            this.imdbIdFromTag = imdbIdFromTag;
            this.isTv = isTv;
            this.season = season;
            this.episode = episode;
            this.year = year;
        }

        public String idCacheKey() {
            String base = cleanTitle.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", "_");
            if (isTv) return base + "_tv";
            return year > 0 ? (base + "_" + year + "_movie") : (base + "_movie");
        }

        public String segmentCacheKey(String imdbId) {
            return isTv ? (imdbId + "_S" + season + "_E" + episode) : (imdbId + "_movie");
        }
    }

    public interface Callback {
        void onSegmentsReady(String imdbId, List<SkipSegment> segments);
    }

    private static final String PREF_ID_CACHE = "intro_skip_id_cache";
    private static final String PREF_SEG_CACHE = "intro_skip_segments_cache";
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final Pattern PAT_IMDB_TAG = Pattern.compile("\\[(tt\\d{7,8})\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_TV_SE = Pattern.compile("(?i)(?:^|[.\\s_\\-])S(\\d{1,2})[.\\s_\\-]*E[pP]?\\.?(\\d{1,2})(?:$|[.\\s_\\-])");
    private static final Pattern PAT_TV_X = Pattern.compile("(?i)(?:^|[.\\s_\\-])(\\d{1,2})x(\\d{1,2})(?:$|[.\\s_\\-])");
    private static final Pattern PAT_YEAR = Pattern.compile("(?:^|[.\\s_\\-\\(\\[])((?:19|20)\\d{2})(?:$|[.\\s_\\-\\)\\]])");
    private static final Pattern PAT_JUNK = Pattern.compile("(?i)(?:^|[.\\s_\\-])(2160p|1080p|720p|480p|4k|web[.\\-]?dl|webrip|bluray|bdrip|hdrip|remux|x264|x265|h264|h265|hevc|av1|10bit|hdr|hdr10|ddp|eac3|atmos|aac).*");

    public static String extractFilename(Uri uri, String fallbackTitle) {
        if (fallbackTitle != null && !fallbackTitle.trim().isEmpty()) {
            return fallbackTitle.trim();
        }
        if (uri == null) return "";
        String path = uri.getLastPathSegment();
        if (path == null) path = uri.toString();
        int slash = path.lastIndexOf('/');
        if (slash >= 0 && slash < path.length() - 1) path = path.substring(slash + 1);
        try {
            path = Uri.decode(path);
        } catch (Exception ignored) {
        }
        return path;
    }

    public static ParsedMedia parseFilename(String filename) {
        if (filename == null) filename = "";
        String name = filename.replaceAll("\\.[a-zA-Z0-9]{2,4}$", "");

        String tagId = null;
        Matcher mTag = PAT_IMDB_TAG.matcher(name);
        if (mTag.find()) {
            tagId = mTag.group(1).toLowerCase(Locale.US);
            name = name.replace(mTag.group(0), " ");
        }

        boolean isTv = false;
        int season = 0, episode = 0, year = 0;
        String titlePart = name;

        Matcher mSe = PAT_TV_SE.matcher(name);
        Matcher mX = PAT_TV_X.matcher(name);
        if (mSe.find()) {
            isTv = true;
            season = Integer.parseInt(mSe.group(1));
            episode = Integer.parseInt(mSe.group(2));
            titlePart = name.substring(0, mSe.start());
        } else if (mX.find()) {
            isTv = true;
            season = Integer.parseInt(mX.group(1));
            episode = Integer.parseInt(mX.group(2));
            titlePart = name.substring(0, mX.start());
        } else {
            Matcher mYear = PAT_YEAR.matcher(name);
            if (mYear.find()) {
                year = Integer.parseInt(mYear.group(1));
                titlePart = name.substring(0, mYear.start());
            }
        }

        titlePart = PAT_JUNK.matcher(titlePart).replaceAll("");
        titlePart = titlePart.replaceAll("[._\\-\\[\\]\\(\\)]+", " ").replaceAll("\\s+", " ").trim();
        return new ParsedMedia(filename, titlePart, tagId, isTv, season, episode, year);
    }

    public static void saveManualImdbId(Context ctx, String rawFilename, String imdbId) {
        if (ctx == null || imdbId == null) return;
        String cleanId = imdbId.trim().toLowerCase(Locale.US);
        if (!cleanId.matches("tt\\d{7,8}")) return;
        ParsedMedia pm = parseFilename(rawFilename);
        ctx.getApplicationContext().getSharedPreferences(PREF_ID_CACHE, Context.MODE_PRIVATE)
                .edit().putString(pm.idCacheKey(), cleanId).apply();
        ctx.getApplicationContext().getSharedPreferences(PREF_SEG_CACHE, Context.MODE_PRIVATE)
                .edit().remove(pm.segmentCacheKey(cleanId)).apply();
    }

    public static void fetchSegmentsAsync(Context ctx, String rawFilename, boolean forceRefresh, Callback cb) {
        if (ctx == null || rawFilename == null || rawFilename.isEmpty() || cb == null) return;
        final Context appCtx = ctx.getApplicationContext();

        POOL.execute(() -> {
            ParsedMedia pm = parseFilename(rawFilename);
            if (pm.cleanTitle.isEmpty() && pm.imdbIdFromTag == null) {
                MAIN.post(() -> cb.onSegmentsReady(null, new ArrayList<>()));
                return;
            }

            // 1. Resolve IMDb ID
            String imdbId = resolveImdbId(appCtx, pm);
            if (imdbId == null || imdbId.isEmpty()) {
                MAIN.post(() -> cb.onSegmentsReady(null, new ArrayList<>()));
                return;
            }

            // 2. Check segment cache
            SharedPreferences segSp = appCtx.getSharedPreferences(PREF_SEG_CACHE, Context.MODE_PRIVATE);
            String segKey = pm.segmentCacheKey(imdbId);
            if (!forceRefresh && segSp.contains(segKey)) {
                List<SkipSegment> cached = deserializeSegments(segSp.getString(segKey, "[]"));
                final String finalId = imdbId;
                MAIN.post(() -> cb.onSegmentsReady(finalId, cached));
                return;
            }

            // 3. Primary: IntroDB
            List<SkipSegment> segments = fetchFromIntroDb(imdbId, pm);

            // 4. Fallback: TheIntroDB
            if (segments.isEmpty()) {
                segments = fetchFromTheIntroDb(imdbId, pm);
            }

            if (!segments.isEmpty()) {
                segSp.edit().putString(segKey, serializeSegments(segments)).apply();
            }

            final String finalId = imdbId;
            final List<SkipSegment> finalSegs = segments;
            MAIN.post(() -> cb.onSegmentsReady(finalId, finalSegs));
        });
    }

    private static String resolveImdbId(Context ctx, ParsedMedia pm) {
        if (pm.imdbIdFromTag != null) return pm.imdbIdFromTag;

        SharedPreferences idSp = ctx.getSharedPreferences(PREF_ID_CACHE, Context.MODE_PRIVATE);
        String key = pm.idCacheKey();
        String cached = idSp.getString(key, null);
        if (cached != null && !cached.isEmpty()) return cached;

        String found = queryImdbSuggestion(pm);
        if ((found == null || found.isEmpty()) && pm.isTv) {
            found = queryTvMaze(pm.cleanTitle);
        }
        if (found != null && !found.isEmpty()) {
            idSp.edit().putString(key, found).apply();
        }
        return found;
    }

    private static String queryImdbSuggestion(ParsedMedia pm) {
        try {
            String q = pm.cleanTitle.toLowerCase(Locale.US).trim();
            if (q.isEmpty()) return null;
            char first = Character.isLetterOrDigit(q.charAt(0)) ? q.charAt(0) : 'a';
            String url = "https://v3.sg.media-imdb.com/suggestion/" + first + "/"
                    + URLEncoder.encode(q, "UTF-8").replace("+", "%20") + ".json";
            String body = httpGet(url);
            if (body == null) return null;

            JSONArray arr = new JSONObject(body).optJSONArray("d");
            if (arr == null) return null;

            String fallbackMatch = null;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (!id.startsWith("tt")) continue;
                String qid = o.optString("qid", "");
                int y = o.optInt("y", 0);

                boolean isSeries = "tvSeries".equals(qid) || "tvMiniSeries".equals(qid);
                boolean isMovie = "movie".equals(qid) || "tvMovie".equals(qid);

                if (pm.isTv && isSeries) return id;
                if (!pm.isTv && isMovie) {
                    if (pm.year > 0 && y == pm.year) return id;
                    if (fallbackMatch == null) fallbackMatch = id;
                }
            }
            return fallbackMatch;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String queryTvMaze(String title) {
        try {
            String url = "https://api.tvmaze.com/singlesearch/shows?q=" + URLEncoder.encode(title, "UTF-8");
            String body = httpGet(url);
            if (body == null) return null;
            JSONObject ext = new JSONObject(body).optJSONObject("externals");
            if (ext == null) return null;
            String imdb = ext.optString("imdb", "");
            return imdb.startsWith("tt") ? imdb : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static List<SkipSegment> fetchFromIntroDb(String imdbId, ParsedMedia pm) {
        List<SkipSegment> out = new ArrayList<>();
        try {
            String url = pm.isTv
                    ? "https://api.introdb.app/segments?imdb_id=" + imdbId + "&season=" + pm.season + "&episode=" + pm.episode
                    : "https://api.introdb.app/segments?imdb_id=" + imdbId + "&is_movie=true";
            String body = httpGet(url);
            if (body == null) return out;

            JSONObject root = new JSONObject(body);
            parseSegmentNode(root.opt("recap"), "recap", "Skip Recap", out);
            parseSegmentNode(root.opt("intro"), "intro", "Skip Intro", out);
            parseSegmentNode(root.opt("outro"), "outro", "Skip Credits", out);
            parseSegmentNode(root.opt("post_credits"), "post_credits", "Skip Post-Credits", out);
        } catch (Exception ignored) {
        }
        return out;
    }

    private static List<SkipSegment> fetchFromTheIntroDb(String imdbId, ParsedMedia pm) {
        List<SkipSegment> out = new ArrayList<>();
        try {
            String url = pm.isTv
                    ? "https://api.theintrodb.org/v3/media?imdb_id=" + imdbId + "&season=" + pm.season + "&episode=" + pm.episode
                    : "https://api.theintrodb.org/v3/media?imdb_id=" + imdbId;
            String body = httpGet(url);
            if (body == null) return out;

            JSONObject root = new JSONObject(body);
            parseSegmentNode(root.opt("recap"), "recap", "Skip Recap", out);
            parseSegmentNode(root.opt("intro"), "intro", "Skip Intro", out);
            parseSegmentNode(root.opt("credits"), "outro", "Skip Credits", out);
            parseSegmentNode(root.opt("preview"), "post_credits", "Skip Preview", out);
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void parseSegmentNode(Object node, String type, String label, List<SkipSegment> out) {
        if (node instanceof JSONObject) {
            addSegmentObj((JSONObject) node, type, label, out);
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) addSegmentObj(o, type, label, out);
            }
        }
    }

    private static void addSegmentObj(JSONObject o, String type, String label, List<SkipSegment> out) {
        long start = o.optLong("start_ms", -1);
        long end = o.optLong("end_ms", -1);
        if (start >= 0 && end > start + 1500) {
            out.add(new SkipSegment(type, start, end, label));
        }
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("User-Agent", "JustPlayer-TV/1.0");
            if (conn.getResponseCode() != 200) return null;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                return sb.toString();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String serializeSegments(List<SkipSegment> list) {
        JSONArray arr = new JSONArray();
        try {
            for (SkipSegment s : list) {
                JSONObject o = new JSONObject();
                o.put("t", s.type);
                o.put("s", s.startMs);
                o.put("e", s.endMs);
                o.put("l", s.label);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        return arr.toString();
    }

    private static List<SkipSegment> deserializeSegments(String json) {
        List<SkipSegment> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) {
                    out.add(new SkipSegment(o.optString("t"), o.optLong("s"), o.optLong("e"), o.optString("l")));
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}

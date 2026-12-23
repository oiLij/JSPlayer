package com.brouken.player;

import static android.content.pm.PackageManager.FEATURE_EXPANDED_PICTURE_IN_PICTURE;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.UriPermission;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Rational;
import android.util.TypedValue;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.accessibility.CaptioningManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DefaultHttpDataSource;
import android.widget.Button;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import android.view.Gravity;
import androidx.media3.exoplayer.audio.AudioCapabilities;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.extractor.ts.TsExtractor;
import androidx.media3.common.util.Consumer;
import androidx.media3.extractor.text.CuesWithTiming;
import androidx.media3.extractor.text.DefaultSubtitleParserFactory;
import androidx.media3.extractor.text.SubtitleParser;
import androidx.media3.session.MediaSession;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.DefaultTimeBar;
import androidx.media3.ui.PlayerControlView;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;
import androidx.media3.ui.TimeBar;

import com.brouken.player.dtpv.DoubleTapPlayerView;
import com.brouken.player.dtpv.youtube.YouTubeOverlay;
import com.getkeepsafe.taptargetview.TapTarget;
import com.getkeepsafe.taptargetview.TapTargetView;
import com.google.android.material.snackbar.Snackbar;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

public class PlayerActivity extends Activity {

    private boolean sdhAppliedForCurrentItem = false;
    private long preSkipPositionMs = -1;
    private boolean resumeDialogShownForCurrentItem = false;
    private boolean isResumeDialogOpen = false;
    private boolean suppressResumeDialogOnce = false;
    private android.app.Dialog activeResumeDialog = null;
    
    private List<ChapterHelper.ChapterItem> activeChapters = new ArrayList<>();
    private SkipPillButton btnSkipChapter;
    private int lastShownSkipChapterIndex = -1;
    private final android.os.Handler skipHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable hideSkipRunnable = () -> {
        if (btnSkipChapter != null) btnSkipChapter.setVisibility(View.GONE);
    };
    private final Runnable chapterMonitorRunnable = new Runnable() {
        @Override
        public void run() {
            checkChapterSkip();
            skipHandler.postDelayed(this, 500);
        }
    };
    
    private PlayerListener playerListener;
    private BroadcastReceiver mReceiver;
    private AudioManager mAudioManager;
    private MediaSession mediaSession;
    private DefaultTrackSelector trackSelector;
    public static LoudnessEnhancer loudnessEnhancer;

    public CustomPlayerView playerView;
    public static ExoPlayer player;
    private YouTubeOverlay youTubeOverlay;

    private Object mPictureInPictureParamsBuilder;

    public Prefs mPrefs;
    public BrightnessControl mBrightnessControl;
    public static boolean haveMedia;
    private boolean videoLoading;
    public static boolean controllerVisible;
    public static boolean controllerVisibleFully;
    public static Snackbar snackbar;
    private ExoPlaybackException errorToShow;
    public static int boostLevel = 0;
    private boolean isScaling = false;
    private boolean isScaleStarting = false;
    private float scaleFactor = 1.0f;

    private static final int REQUEST_CHOOSER_VIDEO = 1;
    private static final int REQUEST_CHOOSER_SUBTITLE = 2;
    private static final int REQUEST_CHOOSER_SCOPE_DIR = 10;
    private static final int REQUEST_CHOOSER_VIDEO_MEDIASTORE = 20;
    private static final int REQUEST_CHOOSER_SUBTITLE_MEDIASTORE = 21;
    private static final int REQUEST_SETTINGS = 100;
    private static final int REQUEST_SYSTEM_CAPTIONS = 200;
    public static final int CONTROLLER_TIMEOUT = 3500;
    private static final String ACTION_MEDIA_CONTROL = "media_control";
    private static final String EXTRA_CONTROL_TYPE = "control_type";
    private static final int REQUEST_PLAY = 1;
    private static final int REQUEST_PAUSE = 2;
    private static final int CONTROL_TYPE_PLAY = 1;
    private static final int CONTROL_TYPE_PAUSE = 2;

    private CoordinatorLayout coordinatorLayout;
    private TextView titleView;
    private ImageButton buttonOpen;
    private ImageButton buttonPiP;
    private ImageButton buttonAspectRatio;
    private int aspectModeIndex = 0; // 0=Fit, 1=Crop, 2=Fill, 3=16:9, 4=4:3, 5=Manual Zoom
    private float manualZoomScale = 1.0f; // 1.00f = 100% Fit (0.50f - 2.50f)
    private ImageButton buttonRotation;
    private TextView buttonPassthrough;
    private boolean passthroughEnabled = true;
    private boolean ptAutoRecoverPending = false;
    private long lastPtRecoverAttemptMs = 0L;
    private String keptAudioTrackId = null;
    private String keptAudioTrackLang = null;
    private static final int SOUND_LEVEL_OFF = 0;
    private static final int SOUND_LEVEL_BALANCED = 1;
    private static final int SOUND_LEVEL_NIGHT = 2;
    private volatile int soundLevelMode = SOUND_LEVEL_OFF;
    private volatile int soundDialogueBoostDb = 0;
    private volatile int soundVolumeBoostDb = 0;
    private boolean soundApplyGlobal = true;
    private boolean autoSwitchedToPcmForSound = false;
    private boolean manualPassthroughOverride = false;
    private String lastSoundMediaKey = null;
    private boolean speedApplyGlobal = false;
    private String lastSpeedMediaKey = null;
    private String lastDelayMediaKey = null;
    private int networkRetryCount = 0;
    private Uri lastTrackedResumeUri = null;
    private static final int MAX_NETWORK_RETRIES = 2;
    private TextView buttonSync;
    private long audioDelayMs = 0;
    private Uri externalAudioUri = null;
    private Uri externalAudioForMediaUri = null;
    private boolean selectExternalAudioPending = false;
    private Uri externalSubtitleUri = null;
    private Uri externalSubtitleForMediaUri = null;
    private boolean audioPrefRestoredForCurrentItem = false;
    
    private long audioRestoreLockUntilMs = 0L;

    private String getAudioPrefKey() {
        Uri uri = getActiveMediaUri();
        if (uri == null && mPrefs != null) uri = mPrefs.mediaUri;
        String key = getResumeKey(uri);
        if ((key == null || key.isEmpty()) && apiTitle != null && !apiTitle.isEmpty()) {
            key = apiTitle.trim();
        }
        return key;
    }

    private void saveVideoAudioPreference() {
        saveVideoAudioPreference(false);
    }

    private void saveVideoAudioPreference(boolean syncCommit) {
        String key = getAudioPrefKey();
        Uri activeUri = getActiveMediaUri();
        if (activeUri == null && mPrefs != null) activeUri = mPrefs.mediaUri;
        if (key == null || activeUri == null || isAudioUri(activeUri)) return;
        android.content.SharedPreferences sp = getSharedPreferences("jsplayer_video_audio", MODE_PRIVATE);
        android.content.SharedPreferences.Editor ed = sp.edit();
        if (externalAudioUri != null) {
            ed.putString("ext_" + key, externalAudioUri.toString());
        } else {
            ed.remove("ext_" + key);
        }
        if (player != null) {
            androidx.media3.common.Tracks tracks = player.getCurrentTracks();
            int audioGroupIdx = 0;
            for (androidx.media3.common.Tracks.Group group : tracks.getGroups()) {
                if (group.getType() == C.TRACK_TYPE_AUDIO) {
                    for (int i = 0; i < group.length; i++) {
                        if (group.isTrackSelected(i)) {
                            Format fmt = group.getTrackFormat(i);
                            ed.putInt("grp_" + key, audioGroupIdx);
                            ed.putInt("trk_" + key, i);
                            ed.putString("id_" + key, fmt.id != null ? fmt.id : "");
                            ed.putString("lang_" + key, fmt.language != null ? fmt.language : "");
                            if (syncCommit) ed.commit(); else ed.apply();
                            return;
                        }
                    }
                    audioGroupIdx++;
                }
            }
        }
        if (syncCommit) ed.commit(); else ed.apply();
    }

    private void restoreVideoAudioTrackSelection() {
        if (audioPrefRestoredForCurrentItem || player == null) return;
        audioPrefRestoredForCurrentItem = true;
        if (externalAudioUri != null) return;
        String key = getAudioPrefKey();
        if (key == null) return;
        android.content.SharedPreferences sp = getSharedPreferences("jsplayer_video_audio", MODE_PRIVATE);
        if (!sp.contains("grp_" + key)) return;
        int savedGrp = sp.getInt("grp_" + key, -1);
        int savedTrk = sp.getInt("trk_" + key, 0);
        String savedId = sp.getString("id_" + key, "");
        String savedLang = sp.getString("lang_" + key, "");

        List<androidx.media3.common.Tracks.Group> audioGroups = new ArrayList<>();
        for (androidx.media3.common.Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() == C.TRACK_TYPE_AUDIO && group.length > 0) {
                audioGroups.add(group);
            }
        }
        if (audioGroups.isEmpty()) return;

        androidx.media3.common.Tracks.Group targetGroup = null;
        int targetTrk = 0;
        if (!savedId.isEmpty()) {
            for (androidx.media3.common.Tracks.Group g : audioGroups) {
                for (int i = 0; i < g.length; i++) {
                    if (savedId.equals(g.getTrackFormat(i).id)) {
                        targetGroup = g;
                        targetTrk = i;
                        break;
                    }
                }
                if (targetGroup != null) break;
            }
        }
        if (targetGroup == null && savedGrp >= 0 && savedGrp < audioGroups.size() && savedTrk < audioGroups.get(savedGrp).length) {
            targetGroup = audioGroups.get(savedGrp);
            targetTrk = savedTrk;
        }
        if (targetGroup == null && !savedLang.isEmpty()) {
            for (androidx.media3.common.Tracks.Group g : audioGroups) {
                for (int i = 0; i < g.length; i++) {
                    if (savedLang.equalsIgnoreCase(g.getTrackFormat(i).language)) {
                        targetGroup = g;
                        targetTrk = i;
                        break;
                    }
                }
                if (targetGroup != null) break;
            }
        }
        if (targetGroup != null) {
            audioRestoreLockUntilMs = System.currentTimeMillis() + 2000L;
            TrackSelectionOverride override = new TrackSelectionOverride(targetGroup.getMediaTrackGroup(), targetTrk);
            if (trackSelector != null) {
                trackSelector.setParameters(
                        trackSelector.buildUponParameters()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                .setOverrideForType(override)
                                .build());
            }
            player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters()
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                            .setOverrideForType(override)
                            .build());
        }
    }
    
     private void applyExternalAudio(Uri uri) {
         externalAudioUri = uri;
         externalAudioForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
         selectExternalAudioPending = (uri != null);
         saveVideoAudioPreference();
         long pos = C.TIME_UNSET;
         boolean isPlaying = false;
         if (player != null) {
             pos = player.getCurrentPosition();
             isPlaying = player.isPlaying();
         }
         suppressResumeDialogOnce = true;
         releasePlayer(true);
         initializePlayer();
         if (player != null && pos != C.TIME_UNSET) {
             player.seekTo(pos);
             if (isPlaying) {
                 player.play();
             }
         }
         android.widget.Toast.makeText(this, uri != null ? "External audio attached" : "External audio cleared", android.widget.Toast.LENGTH_SHORT).show();
     }
    
     private void applyExternalSubtitle(Uri uri) {
         externalSubtitleUri = uri;
         externalSubtitleForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
         long pos = C.TIME_UNSET;
         boolean isPlaying = false;
         if (player != null) {
             pos = player.getCurrentPosition();
             isPlaying = player.isPlaying();
         }
         suppressResumeDialogOnce = true;
         releasePlayer(true);
         initializePlayer();
         if (player != null && pos != C.TIME_UNSET) {
             player.seekTo(pos);
             if (isPlaying) {
                 player.play();
             }
         }
         android.widget.Toast.makeText(this, uri != null ? "External subtitle attached" : "External subtitle cleared", android.widget.Toast.LENGTH_SHORT).show();
     }

    private final java.util.List<IntroSkipHelper.SkipSegment> liveSkipSegments = new java.util.ArrayList<>();
    private final java.util.Set<String> dismissedSkipSegments = new java.util.HashSet<>();
    private IntroSkipHelper.SkipSegment activeSkipSegment = null;
    private SkipPillButton btnSkipSegment;
    private SegmentBarDrawable segmentBarDrawable;
    private String currentSkipMediaFilename = "";
    private String currentSkipImdbId = "";
    private final android.os.Handler liveSkipHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private LinearLayout bufferOverlay;
    private TextView bufferTextView;
    private long bufferStartRxBytes = 0L;
    private long bufferLastRxBytes = 0L;
    private long bufferLastTickMs = 0L;
    private final android.os.Handler bufferUiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable bufferTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (bufferOverlay == null || bufferOverlay.getVisibility() != View.VISIBLE) return;
            long now = android.os.SystemClock.elapsedRealtime();
            long curRx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid());
            if (curRx < 0) curRx = 0;
            long totalBytes = Math.max(0L, curRx - bufferStartRxBytes);
            long deltaBytes = Math.max(0L, curRx - bufferLastRxBytes);
            long deltaMs = Math.max(1L, now - bufferLastTickMs);

            double loadedMb = totalBytes / (1024.0 * 1024.0);
            double speedMbps = (deltaBytes / (1024.0 * 1024.0)) / (deltaMs / 1000.0);

            bufferTextView.setText(String.format(java.util.Locale.US,
                    "Buffering...  %.2f MB  (%.1f MB/s)", loadedMb, speedMbps));

            bufferLastRxBytes = curRx;
            bufferLastTickMs = now;
            bufferUiHandler.postDelayed(this, 350);
        }
    };
    
    private long subtitleDelayMs = 0;
    private ImageButton exoSettings;
    private ImageButton exoPlayPause;
    private ProgressBar loadingProgressBar;
    private PlayerControlView controlView;
    private CustomDefaultTimeBar timeBar;
    private LinearLayout osdBadgeContainer;
    private TextView osdClockView;
    private TextView osdEndsAtView;
    private View tilePassthrough;
    private View buttonSubExtra;
    private View tileSubtitle;
    private View tileSync;
    private TextView osdSeekPill;
    private long scrubStartPosMs = -1L;
    
    private boolean restoreOrientationLock;
    private boolean restorePlayState;
    private boolean restorePlayStateAllowed;
    private boolean play;
    private float subtitlesScale;
    private boolean isScrubbing;
    private boolean scrubbingNoticeable;
    private long scrubbingStart;
    public boolean frameRendered;
    private boolean alive;
    public static boolean focusPlay = false;
    private Uri nextUri;
    private static boolean isTvBox;
    public static boolean locked = false;
    private Thread nextUriThread;
    public Thread frameRateSwitchThread;

    public static boolean restoreControllerTimeout = false;
    public static boolean shortControllerTimeout = false;

    final Rational rationalLimitWide = new Rational(239, 100);
    final Rational rationalLimitTall = new Rational(100, 239);

    static final String API_POSITION = "position";
    static final String API_DURATION = "duration";
    static final String API_RETURN_RESULT = "return_result";
    static final String API_SUBS = "subs";
    static final String API_SUBS_ENABLE = "subs.enable";
    static final String API_SUBS_NAME = "subs.name";
    static final String API_TITLE = "title";
    static final String API_END_BY = "end_by";
    boolean apiAccess;
    boolean apiAccessPartial;
    String apiTitle;
    List<MediaItem.SubtitleConfiguration> apiSubs = new ArrayList<>();
    boolean intentReturnResult;
    boolean playbackFinished;

    DisplayManager displayManager;
    DisplayManager.DisplayListener displayListener;
    SubtitleFinder subtitleFinder;

    Runnable barsHider = () -> {
        if (playerView != null && !controllerVisible) {
            Utils.toggleSystemUi(PlayerActivity.this, playerView, false);
        }
    };

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Rotate ASAP, before super/inflating to avoid glitches with activity launch animation
        mPrefs = new Prefs(this);
        Utils.setOrientation(this, mPrefs.orientation);

        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT == 28 && Build.MANUFACTURER.equalsIgnoreCase("xiaomi") &&
                (Build.DEVICE.equalsIgnoreCase("oneday") || Build.DEVICE.equalsIgnoreCase("once"))) {
            setContentView(R.layout.activity_player_textureview);
        } else {
            setContentView(R.layout.activity_player);
        }

        if (Build.VERSION.SDK_INT >= 31) {
            Window window = getWindow();
            if (window != null) {
                window.setDecorFitsSystemWindows(false);
                WindowInsetsController windowInsetsController = window.getInsetsController();
                if (windowInsetsController != null) {
                    // On Android 12 BEHAVIOR_DEFAULT allows system gestures without visible system bars
                    windowInsetsController.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_DEFAULT);
                }
            }
        }

        isTvBox = Utils.isTvBox(this);

        if (isTvBox) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        }

        final Intent launchIntent = getIntent();
        final String action = launchIntent.getAction();
        final String type = launchIntent.getType();

        if ("com.brouken.player.action.SHORTCUT_VIDEOS".equals(action)) {
            openFile(Utils.getMoviesFolderUri());
            } else if (Intent.ACTION_SEND.equals(action) && launchIntent.hasExtra(Intent.EXTRA_STREAM)) {
            final Uri streamUri = launchIntent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (streamUri != null) { mPrefs.updateMedia(this, streamUri, type); focusPlay = true; }
        } else if (Intent.ACTION_SEND.equals(action) && "text/plain".equals(type)) {
            String text = launchIntent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null) {
                final Uri parsedUri = Uri.parse(text);
                if (parsedUri.isAbsolute()) {
                    mPrefs.updateMedia(this, parsedUri, null);
                    focusPlay = true;
                }
            }
        } else if (launchIntent.getData() != null) {
            resetApiAccess();
            final Uri uri = launchIntent.getData();
            if (SubtitleUtils.isSubtitle(uri, type)) {
                handleSubtitles(uri);
            } else {
                Bundle bundle = launchIntent.getExtras();
                if (bundle != null) {
                    apiAccess = bundle.containsKey(API_POSITION) || bundle.containsKey(API_RETURN_RESULT)
                            || bundle.containsKey(API_SUBS) || bundle.containsKey(API_SUBS_ENABLE);
                    if (apiAccess) {
                        mPrefs.setPersistent(false);
                    } else if (bundle.containsKey(API_TITLE)) {
                        apiAccessPartial = true;
                    }
                    apiTitle = bundle.getString(API_TITLE);
                }

                mPrefs.updateMedia(this, uri, type);

                if (bundle != null) {
                    Uri defaultSub = null;
                    Parcelable[] subsEnable = bundle.getParcelableArray(API_SUBS_ENABLE);
                    if (subsEnable != null && subsEnable.length > 0) {
                        defaultSub = (Uri) subsEnable[0];
                    }

                    Parcelable[] subs = bundle.getParcelableArray(API_SUBS);
                    String[] subsName = bundle.getStringArray(API_SUBS_NAME);
                    if (subs != null && subs.length > 0) {
                        for (int i = 0; i < subs.length; i++) {
                            Uri sub = (Uri) subs[i];
                            String name = null;
                            if (subsName != null && subsName.length > i) {
                                name = subsName[i];
                            }
                            apiSubs.add(SubtitleUtils.buildSubtitle(this, sub, name, sub.equals(defaultSub)));
                        }
                    }
                }

                if (apiSubs.isEmpty()) {
                    searchSubtitles();
                }

                if (bundle != null) {
                    intentReturnResult = bundle.getBoolean(API_RETURN_RESULT);

                    if (bundle.containsKey(API_POSITION)) {
                        mPrefs.updatePosition((long) bundle.getInt(API_POSITION));
                    }
                }
            }
            focusPlay = true;
        }

        coordinatorLayout = findViewById(R.id.coordinatorLayout);
        mAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        playerView = findViewById(R.id.video_view);
        playerView.setShowPreviousButton(true);
        playerView.setShowNextButton(true);
        exoPlayPause = findViewById(R.id.exo_play_pause);
        loadingProgressBar = findViewById(R.id.loading);

        playerView.setShowNextButton(false);
        playerView.setShowPreviousButton(false);
        playerView.setShowFastForwardButton(false);
        playerView.setShowRewindButton(false);

        playerView.setRepeatToggleModes(Player.REPEAT_MODE_ONE);

        playerView.setControllerHideOnTouch(false);
        playerView.setControllerAutoShow(true);

        ((DoubleTapPlayerView)playerView).setDoubleTapEnabled(false);

        timeBar = playerView.findViewById(R.id.exo_progress);
        timeBar.addListener(new TimeBar.OnScrubListener() {
            @Override
            public void onScrubStart(TimeBar timeBar, long position) {
                if (player == null) {
                    return;
                }
                restorePlayState = player.isPlaying();
                if (restorePlayState) {
                    player.pause();
                }
                scrubbingNoticeable = false;
                isScrubbing = true;
                frameRendered = true;
                playerView.setControllerShowTimeoutMs(-1);
                scrubbingStart = player.getCurrentPosition();
                player.setSeekParameters(SeekParameters.CLOSEST_SYNC);
                reportScrubbing(position);
            }

            @Override
            public void onScrubMove(TimeBar timeBar, long position) {
                reportScrubbing(position);
            }

            @Override
            public void onScrubStop(TimeBar timeBar, long position, boolean canceled) {
                playerView.setCustomErrorMessage(null);
                isScrubbing = false;
                if (restorePlayState) {
                    restorePlayState = false;
                    playerView.setControllerShowTimeoutMs(PlayerActivity.CONTROLLER_TIMEOUT);
                    if (player != null) {
                        player.setPlayWhenReady(true);
                    }
                }
            }
        });

        buttonOpen = new ImageButton(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonOpen.setImageResource(R.drawable.ic_folder_open_24dp);
        buttonOpen.setId(View.generateViewId());
        buttonOpen.setContentDescription(getString(R.string.button_open));

        buttonOpen.setOnClickListener(view -> openFile(mPrefs.mediaUri));

        buttonOpen.setOnLongClickListener(view -> {
            if (!isTvBox && mPrefs.askScope) {
                askForScope(true, false);
            } else {
                loadSubtitleFile(mPrefs.mediaUri);
            }
            return true;
        });

        if (Utils.isPiPSupported(this)) {
            // TODO: Android 12 improvements:
            // https://developer.android.com/about/versions/12/features/pip-improvements
            mPictureInPictureParamsBuilder = new PictureInPictureParams.Builder();
            boolean success = updatePictureInPictureActions(R.drawable.ic_play_arrow_24dp, R.string.exo_controls_play_description, CONTROL_TYPE_PLAY, REQUEST_PLAY);

            if (success) {
                buttonPiP = new ImageButton(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
                buttonPiP.setContentDescription(getString(R.string.button_pip));
                buttonPiP.setImageResource(R.drawable.ic_picture_in_picture_alt_24dp);

                buttonPiP.setOnClickListener(view -> enterPiP());
            }
        }

        buttonAspectRatio = new ImageButton(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonAspectRatio.setId(Integer.MAX_VALUE - 100);
        buttonAspectRatio.setContentDescription(getString(R.string.button_crop));
        updatebuttonAspectRatioIcon();
        buttonAspectRatio.setOnClickListener(view -> {
            aspectModeIndex = (aspectModeIndex + 1) % 6;
            applyAspectRatioMode(aspectModeIndex);
            updatebuttonAspectRatioIcon();
            if (aspectModeIndex != 5) {
                resetHideCallbacks();
            }
        });
        if (isTvBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            buttonAspectRatio.setOnLongClickListener(v -> {
                aspectModeIndex = 5;
                scaleStart(true);
                updatebuttonAspectRatioIcon();
                return true;
            });
        }
        buttonRotation = new ImageButton(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonRotation.setContentDescription(getString(R.string.button_rotate));
        updateButtonRotation();
        buttonRotation.setOnClickListener(view -> {
            mPrefs.orientation = Utils.getNextOrientation(mPrefs.orientation);
            Utils.setOrientation(PlayerActivity.this, mPrefs.orientation);
            updateButtonRotation();
            Utils.showText(playerView, getString(mPrefs.orientation.description), 2500);
            resetHideCallbacks();
        });

        final int titleViewPaddingHorizontal = Utils.dpToPx(14);
        final int titleViewPaddingVertical = getResources().getDimensionPixelOffset(R.dimen.exo_styled_bottom_bar_time_padding);
        FrameLayout centerView = playerView.findViewById(R.id.exo_controls_background);
        titleView = new TextView(this);
        titleView.setBackgroundResource(R.color.ui_controls_background);
        titleView.setTextColor(Color.WHITE);
        titleView.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        titleView.setPadding(titleViewPaddingHorizontal, titleViewPaddingVertical, titleViewPaddingHorizontal, titleViewPaddingVertical);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        titleView.setVisibility(View.GONE);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        centerView.addView(titleView);

        titleView.setOnLongClickListener(view -> {
            // Prevent FileUriExposedException
            if (mPrefs.mediaUri != null && ContentResolver.SCHEME_FILE.equals(mPrefs.mediaUri.getScheme())) {
                return false;
            }

            final Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.putExtra(Intent.EXTRA_STREAM, mPrefs.mediaUri);
            if (mPrefs.mediaType == null)
                shareIntent.setType("video/*");
            else
                shareIntent.setType(mPrefs.mediaType);
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            // Start without intent chooser to allow any target to be set as default
            startActivity(shareIntent);

            return true;
        });

        if (Build.VERSION.SDK_INT >= 35) {
            getWindow().setNavigationBarContrastEnforced(false);
        }

        controlView = playerView.findViewById(R.id.exo_controller);
        controlView.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            if (windowInsets != null) {
                if (Build.VERSION.SDK_INT >= 31) {
                    boolean visibleBars = windowInsets.isVisible(WindowInsets.Type.statusBars());
                    if (visibleBars && !controllerVisible) {
                        playerView.postDelayed(barsHider, 2500);
                    } else {
                        playerView.removeCallbacks(barsHider);
                    }
                }

                int insetLeft = windowInsets.getSystemWindowInsetLeft();
                int insetRight = windowInsets.getSystemWindowInsetRight();

                int paddingLeft = 0;
                int marginLeft = insetLeft;

                int paddingRight = 0;
                int marginRight = insetRight;

                if (Build.VERSION.SDK_INT >= 28 && windowInsets.getDisplayCutout() != null) {
                    if (windowInsets.getDisplayCutout().getSafeInsetLeft() == insetLeft) {
                        paddingLeft = insetLeft;
                        marginLeft = 0;
                    }
                    if (windowInsets.getDisplayCutout().getSafeInsetRight() == insetRight) {
                        paddingRight = insetRight;
                        marginRight = 0;
                    }
                }

                int bottomBarPaddingBottom = 0;
                int progressBarMarginBottom = 0;

                if (Build.VERSION.SDK_INT >= 35) {
                    final int left = windowInsets.getInsets(WindowInsets.Type.navigationBars()).left;
                    final int right = windowInsets.getInsets(WindowInsets.Type.navigationBars()).right;

                    final View exoTop = findViewById(R.id.exo_top);
                    exoTop.getLayoutParams().height = windowInsets.getSystemWindowInsetTop();
                    Utils.setViewMargins(exoTop, left, 0, right, 0);

                    final FrameLayout exoBottomBar = findViewById(R.id.exo_bottom_bar);
                    ViewGroup.LayoutParams params = exoBottomBar.getLayoutParams();
                    params.height = getResources().getDimensionPixelSize(R.dimen.exo_styled_bottom_bar_height) + windowInsets.getSystemWindowInsetBottom();
                    exoBottomBar.setLayoutParams(params);

                    findViewById(R.id.exo_left).getLayoutParams().width = left;
                    findViewById(R.id.exo_right).getLayoutParams().width = right;

                    bottomBarPaddingBottom = windowInsets.getSystemWindowInsetBottom();
                    progressBarMarginBottom = windowInsets.getSystemWindowInsetBottom();
                } else {
                    view.setPadding(0, windowInsets.getSystemWindowInsetTop(),0, windowInsets.getSystemWindowInsetBottom());
                }

                Utils.setViewParams(titleView, paddingLeft + titleViewPaddingHorizontal, titleViewPaddingVertical, paddingRight + titleViewPaddingHorizontal, titleViewPaddingVertical,
                        marginLeft, windowInsets.getSystemWindowInsetTop(), marginRight, 0);

                Utils.setViewParams(findViewById(R.id.exo_bottom_bar), paddingLeft, 0, paddingRight, bottomBarPaddingBottom,
                        marginLeft, 0, marginRight, 0);

                View seekTarget = findViewById(R.id.osd_seekbar_container);
                if (seekTarget == null) seekTarget = findViewById(R.id.exo_progress);
                if (seekTarget != null) {
                    int sideMargin = Math.max(marginLeft, (int) (20 * getResources().getDisplayMetrics().density));
                    int bottomMargin = (int) (70 * getResources().getDisplayMetrics().density) + progressBarMarginBottom;
                    Utils.setViewParams(seekTarget, seekTarget.getPaddingLeft(), 0, seekTarget.getPaddingRight(), 0,
                            sideMargin, 0, sideMargin, bottomMargin);
                }
                Utils.setViewMargins(findViewById(R.id.exo_error_message), 0, windowInsets.getSystemWindowInsetTop() / 2, 0, getResources().getDimensionPixelSize(R.dimen.exo_error_message_margin_bottom) + windowInsets.getSystemWindowInsetBottom() / 2);

                windowInsets.consumeSystemWindowInsets();
            }
            return windowInsets;
        });
        timeBar.setAdMarkerColor(Color.argb(0x00, 0xFF, 0xFF, 0xFF));
        timeBar.setPlayedAdMarkerColor(Color.argb(0x98, 0xFF, 0xFF, 0xFF));

        try {
            CustomDefaultTrackNameProvider customDefaultTrackNameProvider = new CustomDefaultTrackNameProvider(getResources());
            final Field field = PlayerControlView.class.getDeclaredField("trackNameProvider");
            field.setAccessible(true);
            field.set(controlView, customDefaultTrackNameProvider);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            e.printStackTrace();
        }

        findViewById(R.id.delete).setOnClickListener(view -> askDeleteMedia());

        findViewById(R.id.next).setOnClickListener(view -> {
            if (!isTvBox && mPrefs.askScope) {
                askForScope(false, true);
            } else {
                skipToNext();
            }
        });

        exoPlayPause.setOnClickListener(view -> dispatchPlayPause());

        // Prevent double tap actions in controller
        findViewById(R.id.exo_bottom_bar).setOnTouchListener((v, event) -> true);
        //titleView.setOnTouchListener((v, event) -> true);

        playerListener = new PlayerListener();

        mBrightnessControl = new BrightnessControl(this);
        if (mPrefs.brightness >= 0) {
            mBrightnessControl.currentBrightnessLevel = mPrefs.brightness;
            mBrightnessControl.setScreenBrightness(mBrightnessControl.levelToBrightness(mBrightnessControl.currentBrightnessLevel));
        }
        playerView.setBrightnessControl(mBrightnessControl);

        final LinearLayout exoBasicControls = playerView.findViewById(R.id.exo_basic_controls);
        final ImageButton exoSubtitle = exoBasicControls.findViewById(R.id.exo_subtitle);
        exoBasicControls.removeView(exoSubtitle);

        exoSettings = exoBasicControls.findViewById(R.id.exo_settings);
        exoBasicControls.removeView(exoSettings);
        final ImageButton exoRepeat = exoBasicControls.findViewById(R.id.exo_repeat_toggle);
        exoBasicControls.removeView(exoRepeat);
        //exoBasicControls.setVisibility(View.GONE);

        exoSettings.setOnLongClickListener(view -> {
            //askForScope(false, false);
            Intent intent = new Intent(this, SettingsActivity.class);
            startActivityForResult(intent, REQUEST_SETTINGS);
            return true;
        });
        
        exoSettings.setOnClickListener(view -> showQuickSettingsDialog());

        exoSubtitle.setOnLongClickListener(v -> {
            enableRotation();
            safelyStartActivityForResult(new Intent(Settings.ACTION_CAPTIONING_SETTINGS), REQUEST_SYSTEM_CAPTIONS);
            return true;
        });
        
        exoSubtitle.setOnClickListener(v -> showSubtitleTrackDialog());

        updateButtons(false);

        buttonPassthrough = new TextView(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonPassthrough.setId(View.generateViewId());
        buttonPassthrough.setGravity(Gravity.CENTER);
        buttonPassthrough.setTextColor(Color.WHITE);
        buttonPassthrough.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        buttonPassthrough.setTypeface(Typeface.DEFAULT_BOLD);
        buttonPassthrough.setFocusable(true);
        buttonPassthrough.setClickable(true);
        buttonPassthrough.setText("PT");
        buttonPassthrough.setOnClickListener(view -> {
            boolean targetPt = !passthroughEnabled;
            autoSwitchedToPcmForSound = false;
            manualPassthroughOverride = targetPt;
            String msg = targetPt
                    ? (isAnySoundProcessingActive() ? "Audio: Passthrough (Sound Modes paused)" : "Audio: Passthrough")
                    : "Audio: PCM";
            switchPassthroughMode(targetPt, msg);
            refreshOsdBadges();
            resetHideCallbacks();
        });
        buttonSync = new TextView(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonSync.setId(View.generateViewId());
        buttonSync.setGravity(Gravity.CENTER);
        buttonSync.setTextColor(Color.WHITE);
        buttonSync.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        buttonSync.setTypeface(Typeface.DEFAULT_BOLD);
        buttonSync.setFocusable(true);
        buttonSync.setClickable(true);
        buttonSync.setText("Sync");
        buttonSync.setOnClickListener(view -> showAudioDelayDialog());

        TextView buttonAudioExtra = new TextView(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonAudioExtra.setId(View.generateViewId());
        buttonAudioExtra.setGravity(Gravity.CENTER);
        buttonAudioExtra.setTextColor(Color.WHITE);
        buttonAudioExtra.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        buttonAudioExtra.setTypeface(Typeface.DEFAULT_BOLD);
        buttonAudioExtra.setFocusable(true);
        buttonAudioExtra.setClickable(true);
        buttonAudioExtra.setText("Aud+");
        buttonAudioExtra.setOnClickListener(v -> {
            final boolean wasPlaying = player != null && player.isPlaying();
            if (wasPlaying) {
                player.pause();
            }
            ExternalAudioHelper.showSourceDialog(this, externalAudioUri != null, new ExternalAudioHelper.AudioSelectedCallback() {
                public void onAudioSelected(Uri u) {
                    applyExternalAudio(u);
                }
                public void onAudioCleared() {
                    applyExternalAudio(null);
                }
                public void onDialogClosedWithoutSelection() {
                    if (wasPlaying && player != null) {
                        player.play();
                    }
                }
            });
        });

        TextView buttonSubExtra = new TextView(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonSubExtra.setId(View.generateViewId());
        buttonSubExtra.setGravity(Gravity.CENTER);
        buttonSubExtra.setTextColor(Color.WHITE);
        buttonSubExtra.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        buttonSubExtra.setTypeface(Typeface.DEFAULT_BOLD);
        buttonSubExtra.setFocusable(true);
        buttonSubExtra.setClickable(true);
        buttonSubExtra.setText("More");
        buttonSubExtra.setOnClickListener(v -> {
            final boolean wasPlaying = player != null && player.isPlaying();
            String[] menuItems = new String[]{
                    externalAudioUri != null ? "External Audio (Attached)" : "External Audio",
                    externalSubtitleUri != null ? "External Subtitle (Attached)" : "External Subtitle",
                    "Online Subtitle Search",
                    "Subtitle Style & Position",
                    "Default Audio & Subtitle Languages",
                    "Chapters"
            };
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Player Options")
                    .setItems(menuItems, (d, which) -> {
                        if (which == 0) {
                            buttonAudioExtra.performClick();
                        } else if (which == 1) {
                            if (wasPlaying && player != null) player.pause();
                            ExternalAudioHelper.showSubtitleSourceDialog(this, externalSubtitleUri != null, new ExternalAudioHelper.AudioSelectedCallback() {
                                public void onAudioSelected(Uri u) { applyExternalSubtitle(u); }
                                public void onAudioCleared() { applyExternalSubtitle(null); }
                                public void onDialogClosedWithoutSelection() {
                                    if (wasPlaying && player != null) player.play();
                                }
                            });
                        } else if (which == 2) {
                            showSubtitleSourceDialog();
                        } else if (which == 3) {
                            SubtitleStyleHelper.showAppearanceDialog(this, () -> updateSubtitleStyle(this));
                        } else if (which == 4) {
                            showDefaultLanguagesDialog();
                        } else if (which == 5) {
                            showChaptersDialog();
                        }
                    })
                    .show();
        });

        TextView buttonChapters = new TextView(this, null, 0, R.style.ExoStyledControls_Button_Bottom);
        buttonChapters.setId(View.generateViewId());
        buttonChapters.setGravity(Gravity.CENTER);
        buttonChapters.setTextColor(Color.WHITE);
        buttonChapters.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        buttonChapters.setTypeface(Typeface.DEFAULT_BOLD);
        buttonChapters.setFocusable(true);
        buttonChapters.setClickable(true);
        buttonChapters.setText("Ch");
        buttonChapters.setOnClickListener(v -> showChaptersDialog());

        btnSkipChapter = new SkipPillButton(this); btnSkipChapter.setAccentColor(0xFFE53935);
        btnSkipChapter.setVisibility(View.GONE);
        btnSkipChapter.setTranslationZ(200f);
        // SkipPillButton handles pill background styling
        btnSkipChapter.setPadding(32, 18, 32, 18);
        btnSkipChapter.setFocusable(true);
        btnSkipChapter.setElevation(100f);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.END);
        lp.setMargins(0, 0, 48, 150);
        addContentView(btnSkipChapter, lp);
        btnSkipChapter.bringToFront();

        float dBuf = getResources().getDisplayMetrics().density;
        bufferOverlay = new LinearLayout(this);
        bufferOverlay.setOrientation(LinearLayout.HORIZONTAL);
        bufferOverlay.setGravity(Gravity.CENTER_VERTICAL);
        bufferOverlay.setBackgroundResource(R.drawable.tv_drawer_bg);
        bufferOverlay.setPadding((int) (20 * dBuf), (int) (12 * dBuf), (int) (22 * dBuf), (int) (12 * dBuf));
        bufferOverlay.setElevation(120f);
        bufferOverlay.setVisibility(View.GONE);

        android.widget.ProgressBar spinner = new android.widget.ProgressBar(this);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#00E5FF")));
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams((int) (26 * dBuf), (int) (26 * dBuf));
        spLp.setMarginEnd((int) (12 * dBuf));
        spinner.setLayoutParams(spLp);
        bufferOverlay.addView(spinner);

        bufferTextView = new TextView(this);
        bufferTextView.setTextColor(Color.WHITE);
        bufferTextView.setTextSize(14);
        bufferTextView.setTypeface(Typeface.DEFAULT_BOLD);
        bufferTextView.setText("Buffering...  0.00 MB");
        bufferOverlay.addView(bufferTextView);

        android.widget.FrameLayout.LayoutParams bufLp = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        addContentView(bufferOverlay, bufLp);

        btnSkipSegment = new SkipPillButton(this);
        btnSkipSegment.setVisibility(View.GONE);
        btnSkipSegment.setTranslationZ(200f);

        Runnable doSkipAction = () -> {
            if (activeSkipSegment != null && player != null) {
                dismissedSkipSegments.add(activeSkipSegment.uniqueId());
                long target = activeSkipSegment.endMs;
                activeSkipSegment = null;
                btnSkipSegment.hideAndReset();
                player.seekTo(target);
                player.setPlayWhenReady(true);
                player.play();
            }
        };

        btnSkipSegment.setOnClickListener(v -> doSkipAction.run());
        btnSkipSegment.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_ENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    doSkipAction.run();
                }
                return true; // Consume key so playerView never toggles pause
            }
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN
                    && keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                if (activeSkipSegment != null) {
                    dismissedSkipSegments.add(activeSkipSegment.uniqueId());
                    activeSkipSegment = null;
                }
                btnSkipSegment.hideAndReset();
                return true;
            }
            return false;
        });
        
        android.widget.FrameLayout.LayoutParams skipLp = new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        skipLp.bottomMargin = (int) (110 * dBuf);
        skipLp.setMarginEnd((int) (36 * dBuf));
        addContentView(btnSkipSegment, skipLp);
        btnSkipSegment.bringToFront();

        // Attach cyan segment bars directly onto the seekbar
        View segtimeBar = playerView.findViewById(androidx.media3.ui.R.id.exo_progress);
        if (segtimeBar != null) {
            segmentBarDrawable = new SegmentBarDrawable(dBuf);
            segtimeBar.getOverlay().add(segmentBarDrawable);
            segtimeBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                    segmentBarDrawable.setBounds(v.getPaddingLeft(), 0, v.getWidth() - v.getPaddingRight(), v.getHeight()));
        }
        
        final HorizontalScrollView horizontalScrollView = (HorizontalScrollView) getLayoutInflater().inflate(R.layout.controls, null);
        final LinearLayout controls = horizontalScrollView.findViewById(R.id.controls);

        osdBadgeContainer = playerView.findViewById(R.id.osd_badge_container);
        osdClockView = playerView.findViewById(R.id.osd_clock);
        osdEndsAtView = playerView.findViewById(R.id.osd_ends_at);

        View tileAudio = OsdBadgeHelper.createLabeledTile(this, null, R.drawable.ic_osd_audio, "Audio");
        tileAudio.setOnClickListener(v -> showAudioDrawer());

        tileSubtitle = OsdBadgeHelper.createLabeledTile(this, null, R.drawable.ic_osd_cc, "CC");
        tileSubtitle.setOnClickListener(v -> showSubtitleDrawer());
        
        tilePassthrough = OsdBadgeHelper.createLabeledTile(this, buttonPassthrough, R.drawable.ic_osd_pt, passthroughEnabled ? "PT" : "PCM");

        View tileSpeed = OsdBadgeHelper.createLabeledTile(this, null, R.drawable.ic_osd_speed, "Speed");
        tileSpeed.setOnClickListener(v -> showPlaybackSpeedDialog());

        View tileAspect = OsdBadgeHelper.createLabeledTile(this, buttonAspectRatio, R.drawable.ic_osd_aspect, "Aspect");

        View tileSettings = OsdBadgeHelper.createLabeledTile(this, null, R.drawable.ic_osd_settings, "Settings");
        tileSettings.setOnClickListener(v -> showPlayerSettingsDrawer());

        controls.addView(tileAudio);
        controls.addView(tileSubtitle);
        controls.addView(tilePassthrough);
        controls.addView(tileSpeed);
        controls.addView(tileAspect);
        controls.addView(tileSettings);

        exoBasicControls.addView(horizontalScrollView);

        View btnNext = playerView.findViewById(R.id.btn_bl_next);
        tileAudio.setId(View.generateViewId());
        if (btnNext != null) {
            btnNext.setNextFocusRightId(tileAudio.getId());
            tileAudio.setNextFocusLeftId(R.id.btn_bl_next);
        }
        for (int i = 0; i < controls.getChildCount(); i++) {
            controls.getChildAt(i).setNextFocusUpId(R.id.exo_progress);
        }
        
        // 1.1x D-pad focus scale on Prev / Play-Pause / Next
        OsdBadgeHelper.attachFocusScale(playerView.findViewById(R.id.btn_bl_prev));
        OsdBadgeHelper.attachFocusScale(playerView.findViewById(R.id.btn_bl_play_pause));
        OsdBadgeHelper.attachFocusScale(playerView.findViewById(R.id.btn_bl_next));

        // Floating seek-delta pill while scrubbing
        osdSeekPill = playerView.findViewById(R.id.osd_seek_pill);
        if (timeBar != null && osdSeekPill != null) {
            timeBar.addListener(new androidx.media3.ui.TimeBar.OnScrubListener() {
                @Override
                public void onScrubStart(androidx.media3.ui.TimeBar tb, long position) {
                    scrubStartPosMs = player != null ? player.getCurrentPosition() : position;
                    osdSeekPill.setText(OsdBadgeHelper.formatSeekDelta(0L, position));
                    osdSeekPill.setVisibility(View.VISIBLE);
                }

                @Override
                public void onScrubMove(androidx.media3.ui.TimeBar tb, long position) {
                    long base = scrubStartPosMs >= 0 ? scrubStartPosMs : position;
                    osdSeekPill.setText(OsdBadgeHelper.formatSeekDelta(position - base, position));
                    osdSeekPill.setVisibility(View.VISIBLE);
                }

                @Override
                public void onScrubStop(androidx.media3.ui.TimeBar tb, long position, boolean canceled) {
                    scrubStartPosMs = -1L;
                    osdSeekPill.setVisibility(View.GONE);
                }
            });
        } 
        osdBadgeContainer = playerView.findViewById(R.id.osd_badge_container);
        for (int i = 0; i < controls.getChildCount(); i++) {
            View child = controls.getChildAt(i);
            if (child != null) {
                child.setBackgroundResource(R.drawable.osd_btn_focus_bg);
            }
        }
        
        if (Build.VERSION.SDK_INT > 23) {
            horizontalScrollView.setOnScrollChangeListener((view, i, i1, i2, i3) -> resetHideCallbacks());
        }

        playerView.setControllerVisibilityListener(new PlayerView.ControllerVisibilityListener() {
            @Override
            public void onVisibilityChanged(int visibility) {
                controllerVisible = visibility == View.VISIBLE;
                controllerVisibleFully = playerView.isControllerFullyVisible();

                if (PlayerActivity.restoreControllerTimeout) {
                    restoreControllerTimeout = false;
                    if (player == null || !player.isPlaying()) {
                        playerView.setControllerShowTimeoutMs(-1);
                    } else {
                        playerView.setControllerShowTimeoutMs(PlayerActivity.CONTROLLER_TIMEOUT);
                    }
                }

                // https://developer.android.com/training/system-ui/immersive
                Utils.toggleSystemUi(PlayerActivity.this, playerView, visibility == View.VISIBLE);
                if (visibility == View.VISIBLE) {
                    focusPlayPauseButton();
                    playerView.post(PlayerActivity.this::focusPlayPauseButton);
                    playerView.postDelayed(PlayerActivity.this::focusPlayPauseButton, 260);
                }

                if (controllerVisible && playerView.isControllerFullyVisible()) {
                    if (mPrefs.firstRun) {
                        TapTargetView.showFor(PlayerActivity.this,
                                TapTarget.forView(buttonOpen, getString(R.string.onboarding_open_title), getString(R.string.onboarding_open_description))
                                        .outerCircleColor(R.color.green)
                                        .targetCircleColor(R.color.white)
                                        .titleTextSize(22)
                                        .titleTextColor(R.color.white)
                                        .descriptionTextSize(14)
                                        .cancelable(true),
                                new TapTargetView.Listener() {
                                    @Override
                                    public void onTargetClick(TapTargetView view) {
                                        super.onTargetClick(view);
                                        buttonOpen.performClick();
                                    }
                                });
                        // TODO: Explain gestures?
                        //  "Use vertical and horizontal gestures to change brightness, volume and seek in video"
                        mPrefs.markFirstRun();
                    }
                    if (errorToShow != null) {
                        showError(errorToShow);
                        errorToShow = null;
                    }
                }
            }
        });

        youTubeOverlay = findViewById(R.id.youtube_overlay);
        youTubeOverlay.performListener(new YouTubeOverlay.PerformListener() {
            @Override
            public void onAnimationStart() {
                youTubeOverlay.setAlpha(1.0f);
                youTubeOverlay.setVisibility(View.VISIBLE);
            }

            @Override
            public void onAnimationEnd() {
                youTubeOverlay.animate()
                        .alpha(0.0f)
                        .setDuration(300)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                youTubeOverlay.setVisibility(View.GONE);
                                youTubeOverlay.setAlpha(1.0f);
                            }
                        });
            }
        });

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (useMediaStore()) {
                Utils.scanMediaStorage(this);
            }
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        alive = true;
        if (!(isTvBox && Build.VERSION.SDK_INT >= 31)) {
            updateSubtitleStyle(this);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            playerView.removeCallbacks(barsHider);
            Utils.toggleSystemUi(this, playerView, true);
        }
        initializePlayer();
        updateButtonRotation();
    }

    @Override
    public void onResume() {
        super.onResume();
        applyPlaybackControlsPosition();
        restorePlayStateAllowed = true;
        if (isTvBox && Build.VERSION.SDK_INT >= 31) {
            updateSubtitleStyle(this);
        }
    }

    @Override
    protected void onPause() {
        saveVideoResumePosition();
        super.onPause();
        savePlayer();
    }

    @Override
    public void onStop() {
        super.onStop();
        alive = false;
        if (Build.VERSION.SDK_INT >= 31) {
            playerView.removeCallbacks(barsHider);
        }
        playerView.setCustomErrorMessage(null);
        if (player != null && mPrefs != null && mPrefs.mediaUri != null
                && isAudioUri(mPrefs.mediaUri) && player.isPlaying()) {
            skipHandler.removeCallbacks(chapterMonitorRunnable);
            skipHandler.removeCallbacks(hideSkipRunnable);
            if (playerView != null) {
                playerView.setPlayer(null);
            }
            return;
        }
        releasePlayer(false);
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        restorePlayStateAllowed = false;
        super.onBackPressed();
    }

    @Override
    public void finish() {
        if (intentReturnResult) {
            Intent intent = new Intent("com.mxtech.intent.result.VIEW");
            intent.putExtra(API_END_BY, playbackFinished ? "playback_completion" : "user");
            if (!playbackFinished) {
                if (player != null) {
                    long duration = player.getDuration();
                    if (duration != C.TIME_UNSET) {
                        intent.putExtra(API_DURATION, (int) player.getDuration());
                    }
                    if (player.isCurrentMediaItemSeekable()) {
                        if (mPrefs.persistentMode) {
                            intent.putExtra(API_POSITION, (int) mPrefs.nonPersitentPosition);
                        } else {
                            intent.putExtra(API_POSITION, (int) player.getCurrentPosition());
                        }
                    }
                }
            }
            setResult(Activity.RESULT_OK, intent);
        }

        super.finish();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);

        if (intent != null) {
            final String action = intent.getAction();
            final String type = intent.getType();
            final Uri uri = intent.getData();

            if (Intent.ACTION_VIEW.equals(action) && uri != null) {
                if (SubtitleUtils.isSubtitle(uri, type)) {
                    handleSubtitles(uri);
                } else {
                    mPrefs.updateMedia(this, uri, type);
                    searchSubtitles();
                }
                focusPlay = true;
                initializePlayer();
                } else if (Intent.ACTION_SEND.equals(action) && intent.hasExtra(Intent.EXTRA_STREAM)) { final Uri streamUri = intent.getParcelableExtra(Intent.EXTRA_STREAM); if (streamUri != null) { mPrefs.updateMedia(this, streamUri, type); focusPlay = true; initializePlayer(); }
            } else if (Intent.ACTION_SEND.equals(action) && "text/plain".equals(type)) {
                String text = intent.getStringExtra(Intent.EXTRA_TEXT);
                if (text != null) {
                    final Uri parsedUri = Uri.parse(text);
                    if (parsedUri.isAbsolute()) {
                        mPrefs.updateMedia(this, parsedUri, null);
                        focusPlay = true;
                        initializePlayer();
                    }
                }
            }
        }
    }

    @SuppressLint("GestureBackNavigation")
    private View findVisibleViewById(View root, int id) {
        if (root == null || root.getVisibility() != View.VISIBLE) return null;
        if (root.getId() == id) return root;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findVisibleViewById(vg.getChildAt(i), id);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void focusPlayPauseButton() {
        View target = findVisibleViewById(playerView, R.id.btn_bl_play_pause);
        if (target == null) {
            target = findVisibleViewById(playerView, R.id.exo_play_pause);
        }
        if (target == null && exoPlayPause != null && exoPlayPause.isShown()) {
            target = exoPlayPause;
        }
        if (target != null) {
            target.requestFocus();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                if (player == null)
                    break;
                if (keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                    player.pause();
                } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) {
                    player.play();
                } else if (player.isPlaying()) {
                    player.pause();
                } else {
                    player.play();
                }
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                Utils.adjustVolume(this, mAudioManager, playerView, keyCode == KeyEvent.KEYCODE_VOLUME_UP, event.getRepeatCount() == 0, true);
                return true;
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_SPACE:
                if (player == null)
                    break;
                if (!controllerVisibleFully) {
                    if (player.isPlaying()) {
                        player.pause();
                    } else {
                        player.play();
                    }
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (!controllerVisibleFully || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
                    if (player == null)
                        break;
                    playerView.removeCallbacks(playerView.textClearRunnable);
                    long pos = player.getCurrentPosition();
                    if (playerView.keySeekStart == -1) {
                        playerView.keySeekStart = pos;
                    }
                    long seekTo = pos - 10_000;
                    if (seekTo < 0)
                        seekTo = 0;
                    player.setSeekParameters(SeekParameters.PREVIOUS_SYNC);
                    player.seekTo(seekTo);
                    final String message = Utils.formatMilisSign(seekTo - playerView.keySeekStart) + "\n" + Utils.formatMilis(seekTo);
                    playerView.setCustomErrorMessage(message);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (!controllerVisibleFully || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                    if (player == null)
                        break;
                    playerView.removeCallbacks(playerView.textClearRunnable);
                    long pos = player.getCurrentPosition();
                    if (playerView.keySeekStart == -1) {
                        playerView.keySeekStart = pos;
                    }
                    long seekTo = pos + 10_000;
                    long seekMax = player.getDuration();
                    if (seekMax != C.TIME_UNSET && seekTo > seekMax)
                        seekTo = seekMax;
                    PlayerActivity.player.setSeekParameters(SeekParameters.NEXT_SYNC);
                    player.seekTo(seekTo);
                    final String message = Utils.formatMilisSign(seekTo - playerView.keySeekStart) + "\n" + Utils.formatMilis(seekTo);
                    playerView.setCustomErrorMessage(message);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (isTvBox) {
                    if (controllerVisible && player != null && player.isPlaying()) {
                        playerView.hideController();
                        return true;
                    } else {
                        onBackPressed();
                    }
                }
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (!controllerVisibleFully) {
                    playerView.showController();
                    focusPlayPauseButton();
                    playerView.post(PlayerActivity.this::focusPlayPauseButton);
                    playerView.postDelayed(PlayerActivity.this::focusPlayPauseButton, 260);
                    return true;
                }
                View focused = getCurrentFocus();
                if (focused == null || focused == playerView || focused.getId() == R.id.exo_prev) {
                    focusPlayPauseButton();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_UNKNOWN:
                return super.onKeyDown(keyCode, event);
            default:
                if (!controllerVisibleFully) {
                    playerView.showController();
                    return true;
                }
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                playerView.postDelayed(playerView.textClearRunnable, CustomPlayerView.MESSAGE_TIMEOUT_KEY);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (!isScrubbing) {
                    playerView.postDelayed(playerView.textClearRunnable, 1000);
                }
                break;
        }
        return super.onKeyUp(keyCode, event);
    }

    
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (btnSkipSegment != null && btnSkipSegment.getVisibility() == View.VISIBLE
                && (event.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                btnSkipSegment.performClick();
            }
            return true;
        }
        if (btnSkipChapter != null && btnSkipChapter.getVisibility() == View.VISIBLE) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    btnSkipChapter.performClick();
                }
                return true;
            }
        }

        if (isScaling) {
            final int keyCode = event.getKeyCode();
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    Utils.adjustVolume(this, mAudioManager, playerView, keyCode == KeyEvent.KEYCODE_VOLUME_UP, event.getRepeatCount() == 0, true);
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        scale(true);
                        break;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        scale(false);
                        break;
                }
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                switch (keyCode) {
                    case KeyEvent.KEYCODE_BACK:
                        cancelZoomToFit();
                        break;
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_NUMPAD_ENTER:
                        if (isScaleStarting) {
                            isScaleStarting = false;
                        } else {
                            scaleEnd();
                        }
                        break;
                }
            }
            return true;
        }

        if (isTvBox && !controllerVisibleFully) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                onKeyDown(event.getKeyCode(), event);
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                onKeyUp(event.getKeyCode(), event);
            }
            return true;
        } else {
            return super.dispatchKeyEvent(event);
        }
    }
    
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (0 != (event.getSource() & InputDevice.SOURCE_CLASS_POINTER)) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_SCROLL:
                    final float value = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                    Utils.adjustVolume(this, mAudioManager, playerView, value > 0.0f, Math.abs(value) > 1.0f, true);
                    return true;
            }
        } else if ((event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
                event.getAction() == MotionEvent.ACTION_MOVE) {
            // TODO: This somehow works, but it would use better filtering
            float value = event.getAxisValue(MotionEvent.AXIS_RZ);
            for (int i = 0; i < event.getHistorySize(); i++) {
                float historical = event.getHistoricalAxisValue(MotionEvent.AXIS_RZ, i);
                if (Math.abs(historical) > value) {
                    value = historical;
                }
            }
            if (Math.abs(value) == 1.0f) {
                Utils.adjustVolume(this, mAudioManager, playerView, value < 0, true, true);
            }
        }
        return super.onGenericMotionEvent(event);
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);

        if (isInPictureInPictureMode) {
            // On Android TV it is required to hide controller in this PIP change callback
            playerView.hideController();
            setSubtitleTextSizePiP();
            playerView.setScale(1.f);
            mReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || !ACTION_MEDIA_CONTROL.equals(intent.getAction()) || player == null) {
                        return;
                    }

                    switch (intent.getIntExtra(EXTRA_CONTROL_TYPE, 0)) {
                        case CONTROL_TYPE_PLAY:
                            player.play();
                            break;
                        case CONTROL_TYPE_PAUSE:
                            player.pause();
                            break;
                    }
                }
            };
            ContextCompat.registerReceiver(this, mReceiver, new IntentFilter(ACTION_MEDIA_CONTROL), ContextCompat.RECEIVER_EXPORTED);
        } else {
            setSubtitleTextSize();
            if (mPrefs.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
                playerView.setScale(mPrefs.scale);
            }
            if (mReceiver != null) {
                unregisterReceiver(mReceiver);
                mReceiver = null;
            }
            playerView.setControllerAutoShow(true);
            if (player != null) {
                if (player.isPlaying())
                    Utils.toggleSystemUi(this, playerView, false);
                else
                    playerView.showController();
            }
        }
    }

    void resetApiAccess() {
        apiAccess = false;
        apiAccessPartial = false;
        apiTitle = null;
        apiSubs.clear();
        mPrefs.setPersistent(true);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        try {
            if (restoreOrientationLock) {
                Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
                restoreOrientationLock = false;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (resultCode == RESULT_OK && alive) {
            releasePlayer();
        }

        if (requestCode == REQUEST_CHOOSER_VIDEO || requestCode == REQUEST_CHOOSER_VIDEO_MEDIASTORE) {
            if (resultCode == RESULT_OK) {
                resetApiAccess();
                restorePlayState = false;

                final Uri uri = data.getData();

                if (requestCode == REQUEST_CHOOSER_VIDEO) {
                    boolean uriAlreadyTaken = false;

                    // https://commonsware.com/blog/2020/06/13/count-your-saf-uri-permission-grants.html
                    final ContentResolver contentResolver = getContentResolver();
                    for (UriPermission persistedUri : contentResolver.getPersistedUriPermissions()) {
                        if (persistedUri.getUri().equals(mPrefs.scopeUri)) {
                            continue;
                        } else if (persistedUri.getUri().equals(uri)) {
                            uriAlreadyTaken = true;
                        } else {
                            try {
                                contentResolver.releasePersistableUriPermission(persistedUri.getUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            } catch (SecurityException e) {
                                e.printStackTrace();
                            }
                        }
                    }

                    if (!uriAlreadyTaken && uri != null) {
                        try {
                            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (SecurityException e) {
                            e.printStackTrace();
                        }
                    }
                }

                mPrefs.setPersistent(true);
                mPrefs.updateMedia(this, uri, data.getType());

                if (requestCode == REQUEST_CHOOSER_VIDEO) {
                    searchSubtitles();
                }
            }
        } else if (requestCode == REQUEST_CHOOSER_SUBTITLE || requestCode == REQUEST_CHOOSER_SUBTITLE_MEDIASTORE) {
            if (resultCode == RESULT_OK) {
                Uri uri = data.getData();

                if (requestCode == REQUEST_CHOOSER_SUBTITLE) {
                    try {
                        getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (SecurityException e) {
                        e.printStackTrace();
                    }
                }

                handleSubtitles(uri);
            }
        } else if (requestCode == REQUEST_CHOOSER_SCOPE_DIR) {
            if (resultCode == RESULT_OK) {
                final Uri uri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    mPrefs.updateScope(uri);
                    mPrefs.markScopeAsked();
                    searchSubtitles();
                } catch (SecurityException e) {
                    e.printStackTrace();
                }
            }
        } else if (requestCode == REQUEST_SETTINGS) {
            mPrefs.loadUserPreferences();
            updateSubtitleStyle(this);
        } else {
            super.onActivityResult(requestCode, resultCode, data);
            if (requestCode == 9912 && resultCode == RESULT_OK && data != null && data.getData() != null) {
                attachExternalSubtitle(data.getData());
                return;
            } else if (requestCode == SubtitleStyleHelper.REQUEST_PICK_FONT && resultCode == RESULT_OK && data != null && data.getData() != null) {
                SubtitleStyleHelper.importFontFromUri(this, data.getData());
                updateSubtitleStyle(this);
                return;
            } else if (requestCode == ExternalAudioHelper.REQUEST_PICK_AUDIO && resultCode == RESULT_OK && data != null && data.getData() != null) {
                applyExternalAudio(data.getData());
                return;
            }
            if (requestCode == ExternalAudioHelper.REQUEST_PICK_SUBTITLE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri subUri = data.getData();
            try {
                 getContentResolver().takePersistableUriPermission(subUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            applyExternalSubtitle(subUri);
            return;
         }
        }

        // Init here because onStart won't follow when app was only paused when file chooser was shown
        // (for example pop-up file chooser on tablets)
        if (resultCode == RESULT_OK && alive) {
            initializePlayer();
        }
    }

    private void handleSubtitles(Uri uri) {
        // Convert subtitles to UTF-8 if necessary
        SubtitleUtils.clearCache(this);
        uri = Utils.convertToUTF(this, uri);
        mPrefs.updateSubtitle(uri);
    }

    private void refreshOsdBadges() {
        OsdBadgeHelper.updateTopBar(this, osdBadgeContainer, osdClockView, osdEndsAtView, player, passthroughEnabled);
        OsdBadgeHelper.updateTileLabel(tilePassthrough, passthroughEnabled ? "PT" : "PCM");
        OsdBadgeHelper.setTileTint(tilePassthrough, passthroughEnabled ? OsdBadgeHelper.COLOR_CYAN : OsdBadgeHelper.COLOR_AMBER);
        OsdBadgeHelper.setTileTint(tileSubtitle, OsdBadgeHelper.isSubtitleActive(player) ? OsdBadgeHelper.COLOR_CYAN : OsdBadgeHelper.COLOR_WHITE);
        if (titleView != null && titleView.getText() != null) {
            String raw = titleView.getText().toString();
            String cleaned = OsdBadgeHelper.cleanTitle(raw);
            if (!cleaned.isEmpty() && !cleaned.equals(raw)) {
                titleView.setText(cleaned);
            }
        }
    }

    private void showAudioDrawer() {
        java.util.List<TvPlayerDrawer.RowItem> footer = new java.util.ArrayList<>();
        footer.add(TvPlayerDrawer.RowItem.divider("AUDIO OPTIONS"));
        footer.add(new TvPlayerDrawer.RowItem(
                "Audio Sync",
                (audioDelayMs != 0 ? (audioDelayMs + " ms") : "0 ms") + (audioSyncAllTracks ? " • All Tracks" : " • This Track"),
                audioDelayMs != 0,
                this::showAudioOnlySyncDialog));
        footer.add(new TvPlayerDrawer.RowItem(
                "Sound Modes & Boost",
                getSoundModeSummary() + (soundApplyGlobal ? " • All Videos" : ""),
                isAnySoundProcessingActive(),
                this::showSoundModesDialog));
        footer.add(new TvPlayerDrawer.RowItem(
                externalAudioUri != null ? "External Audio (Attached)" : "Load External Audio",
                "Pick local or LAN audio file",
                externalAudioUri != null,
                () -> {
                    final boolean wasPlaying = player != null && player.isPlaying();
                    if (wasPlaying) player.pause();
                    ExternalAudioHelper.showSourceDialog(this, externalAudioUri != null, new ExternalAudioHelper.AudioSelectedCallback() {
                        public void onAudioSelected(Uri u) { applyExternalAudio(u); }
                        public void onAudioCleared() { applyExternalAudio(null); }
                        public void onDialogClosedWithoutSelection() {
                            if (wasPlaying && player != null) player.play();
                        }
                    });
                }));
        TvPlayerDrawer.showTrackDrawer(this, player, androidx.media3.common.C.TRACK_TYPE_AUDIO, "Audio Track", footer, this::refreshOsdBadges);
    }

    private void showSubtitleDrawer() {
        java.util.List<TvPlayerDrawer.RowItem> footer = new java.util.ArrayList<>();
        footer.add(TvPlayerDrawer.RowItem.divider("SUBTITLE OPTIONS"));
        footer.add(new TvPlayerDrawer.RowItem(
                "Subtitle Sync",
                (subtitleDelayMs != 0 ? (subtitleDelayMs + " ms") : "0 ms") + (subSyncAllTracks ? " • All Tracks" : " • This Track"),
                subtitleDelayMs != 0,
                this::showSubtitleOnlySyncDialog));
        footer.add(new TvPlayerDrawer.RowItem(
                externalSubtitleUri != null ? "External Subtitle (Attached)" : "Load External Subtitle",
                "Pick .srt / .ass / .vtt file",
                externalSubtitleUri != null,
                () -> {
                    final boolean wasPlaying = player != null && player.isPlaying();
                    if (wasPlaying) player.pause();
                    ExternalAudioHelper.showSubtitleSourceDialog(this, externalSubtitleUri != null, new ExternalAudioHelper.AudioSelectedCallback() {
                        public void onAudioSelected(Uri u) { applyExternalSubtitle(u); }
                        public void onAudioCleared() { applyExternalSubtitle(null); }
                        public void onDialogClosedWithoutSelection() {
                            if (wasPlaying && player != null) player.play();
                        }
                    });
                }));
        footer.add(new TvPlayerDrawer.RowItem(
                "Online Subtitle Search",
                "Search & download subtitles online",
                false,
                this::showSubtitleSourceDialog));
        footer.add(new TvPlayerDrawer.RowItem(
                "Subtitle Style & Position",
                "Font size, color, background & vertical offset",
                false,
                () -> SubtitleStyleHelper.showAppearanceDialog(this, () -> updateSubtitleStyle(this))));
        TvPlayerDrawer.showTrackDrawer(this, player, androidx.media3.common.C.TRACK_TYPE_TEXT, "Subtitles", footer, this::refreshOsdBadges);
    }

    private void showPlayerSettingsDrawer() {
        java.util.List<TvPlayerDrawer.RowItem> rows = new java.util.ArrayList<>();
        rows.add(TvPlayerDrawer.RowItem.divider("PLAYBACK & MORE"));
        rows.add(new TvPlayerDrawer.RowItem(
                "Aspect Ratio",
                getCurrentAspectLabel(),
                false,
                this::showAspectRatioDrawer));
        rows.add(new TvPlayerDrawer.RowItem(
                "Sound Modes & Boost",
                getSoundModeSummary() + (soundApplyGlobal ? " • All Videos" : ""),
                isAnySoundProcessingActive(),
                this::showSoundModesDialog));
        rows.add(new TvPlayerDrawer.RowItem(
                "Chapters",
                "Jump to video chapters",
                false,
                this::showChaptersDialog));
        rows.add(new TvPlayerDrawer.RowItem(
                "Subtitle Style & Position",
                "Font size, color & position",
                false,
                () -> SubtitleStyleHelper.showAppearanceDialog(this, () -> updateSubtitleStyle(this))));
        rows.add(new TvPlayerDrawer.RowItem(
                "Online Subtitle Search",
                "Search subtitles online",
                false,
                this::showSubtitleSourceDialog));
        rows.add(new TvPlayerDrawer.RowItem(
                "Default Languages",
                "Preferred audio & subtitle languages",
                false,
                this::showDefaultLanguagesDialog));
        rows.add(new TvPlayerDrawer.RowItem(
                "Set IMDb ID (Skip Intro)",   
                currentSkipImdbId.isEmpty() ? "Auto-detect or enter tt..." : "Current: " + currentSkipImdbId,
                !currentSkipImdbId.isEmpty(),
                this::showSetImdbIdDialog));
                rows.add(new TvPlayerDrawer.RowItem(
                "Update Offline Skip DB",
                IntroSkipHelper.getOfflineDbStatus(this),
                false,
                () -> {
                    android.widget.Toast.makeText(this, "Downloading offline skip DB...", android.widget.Toast.LENGTH_SHORT).show();
                    IntroSkipHelper.downloadOfflineDbAsync(this, (ok, msg) -> {
                        if (!isFinishing() && !isDestroyed()) {
                            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show();
                        }
                    });
                }));
        rows.add(TvPlayerDrawer.RowItem.divider("APP PREFERENCES"));
        rows.add(new TvPlayerDrawer.RowItem(
                "Main Settings",
                "Open full JSPlayer settings",
                false,
                () -> startActivity(new Intent(this, SettingsActivity.class))));
        TvPlayerDrawer.show(this, "Player Settings", rows);
    }

    private String getCurrentAspectLabel() {
        int mode = playerView != null ? playerView.getResizeMode() : androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT;
        if (mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM) return "Zoom (Crop to Fill)";
        if (mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL) return "Stretch (Fill Screen)";
        if (mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH) return "Fixed Width";
        if (mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT) return "Fixed Height";
        return "Fit to Screen";
    }

    private void showAspectRatioDrawer() {
        int cur = playerView != null ? playerView.getResizeMode() : androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT;
        int[] modes = {
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL,
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT
        };
        String[] titles = {"Fit to Screen", "Zoom (Crop to Fill)", "Stretch (Fill Screen)", "Fixed Width", "Fixed Height"};
        String[] subs = {"Original aspect ratio", "Fill screen without black bars", "Stretch image to screen edges", "Lock width, scale height", "Lock height, scale width"};

        java.util.List<TvPlayerDrawer.RowItem> rows = new java.util.ArrayList<>();
        for (int i = 0; i < modes.length; i++) {
            final int targetMode = modes[i];
            rows.add(new TvPlayerDrawer.RowItem(titles[i], subs[i], cur == targetMode, () -> {
                if (playerView != null) {
                    playerView.setResizeMode(targetMode);
                }
                if (mPrefs != null) {
                    mPrefs.resizeMode = targetMode;
                }
            }));
        }
        TvPlayerDrawer.show(this, "Aspect Ratio", rows);
    }
    
    private void saveCurrentAudioTrack() {
    if (player == null) return;
    androidx.media3.common.Tracks tracks = player.getCurrentTracks();
    for (androidx.media3.common.Tracks.Group g : tracks.getGroups()) {
        if (g.getType() == androidx.media3.common.C.TRACK_TYPE_AUDIO && g.isSelected()) {
            for (int i = 0; i < g.length; i++) {
                if (g.isTrackSelected(i)) {
                    androidx.media3.common.Format f = g.getTrackFormat(i);
                    keptAudioTrackId = f.id;
                    keptAudioTrackLang = f.language;
                    return;
                }
            }
        }
    }
}

private void restoreSavedAudioTrack() {
    if (player == null || (keptAudioTrackId == null && keptAudioTrackLang == null)) return;
    androidx.media3.common.Tracks tracks = player.getCurrentTracks();
    for (androidx.media3.common.Tracks.Group g : tracks.getGroups()) {
        if (g.getType() != androidx.media3.common.C.TRACK_TYPE_AUDIO) continue;
        for (int i = 0; i < g.length; i++) {
            androidx.media3.common.Format f = g.getTrackFormat(i);
            boolean matchId = keptAudioTrackId != null && keptAudioTrackId.equals(f.id);
            boolean matchLang = keptAudioTrackId == null && keptAudioTrackLang != null && keptAudioTrackLang.equals(f.language);
            if (matchId || matchLang) {
                player.setTrackSelectionParameters(
                        player.getTrackSelectionParameters()
                                .buildUpon()
                                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(g.getMediaTrackGroup(), i))
                                .build());
                keptAudioTrackId = null;
                keptAudioTrackLang = null;
                return;
            }
        }
    }
}
    
    public void initializePlayer() {

        if (player != null) {
            // If returning to the exact same playing audio track, just re-attach the view without restarting
            if (mPrefs != null && mPrefs.mediaUri != null && isAudioUri(mPrefs.mediaUri)
                    && player.getCurrentMediaItem() != null
                    && mPrefs.mediaUri.equals(player.getCurrentMediaItem().localConfiguration != null
                        ? player.getCurrentMediaItem().localConfiguration.uri : null)) {
                playerView.setPlayer(player);
                return;
            }
            stopBackgroundAudio();
        }
        
        boolean isNetworkUri = Utils.isSupportedNetworkUri(mPrefs.mediaUri);
        haveMedia = mPrefs.mediaUri != null;

        if (player != null) {
            player.removeListener(playerListener);
            player.clearMediaItems();
            player.release();
            player = null;
        }

        trackSelector = new DefaultTrackSelector(this);
        trackSelector.setParameters(trackSelector.buildUponParameters()
                .setAllowInvalidateSelectionsOnRendererCapabilitiesChange(true));
        if (mPrefs.tunneling) {
            trackSelector.setParameters(trackSelector.buildUponParameters()
                    .setTunnelingEnabled(true)
            );
        }
        switch (mPrefs.languageAudio) {
            case Prefs.TRACK_DEFAULT:
                break;
            case Prefs.TRACK_DEVICE:
                trackSelector.setParameters(trackSelector.buildUponParameters()
                        .setPreferredAudioLanguages(Utils.getDeviceLanguages())
                );
                break;
            default:
                trackSelector.setParameters(trackSelector.buildUponParameters()
                        .setPreferredAudioLanguages(mPrefs.languageAudio)
                );
        }
        final CaptioningManager captioningManager = (CaptioningManager) getSystemService(Context.CAPTIONING_SERVICE);
        if (!captioningManager.isEnabled()) {
            trackSelector.setParameters(trackSelector.buildUponParameters()
                    .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            );
        }
        Locale locale = captioningManager.getLocale();
        if (locale != null) {
            trackSelector.setParameters(trackSelector.buildUponParameters()
                    .setPreferredTextLanguage(locale.getISO3Language())
            );
        }
        // https://github.com/google/ExoPlayer/issues/8571
        final DefaultSubtitleParserFactory baseSubtitleFactory = new DefaultSubtitleParserFactory();
        SubtitleParser.Factory subtitleParserFactory = new SubtitleParser.Factory() {
            @Override
            public boolean supportsFormat(Format format) {
                return baseSubtitleFactory.supportsFormat(format);
            }

            @Override
            public int getCueReplacementBehavior(Format format) {
                return baseSubtitleFactory.getCueReplacementBehavior(format);
            }

            @Override
            public SubtitleParser create(Format format) {
                final SubtitleParser delegate = baseSubtitleFactory.create(format);
                return new SubtitleParser() {
                    @Override
                    public void parse(byte[] data, int offset, int length, OutputOptions outputOptions, java.util.function.Consumer<CuesWithTiming> output) {
                        delegate.parse(data, offset, length, outputOptions, cues -> {
                            long shiftedStart = cues.startTimeUs == C.TIME_UNSET
                                    ? C.TIME_UNSET
                                    : Math.max(0L, cues.startTimeUs + (subtitleDelayMs * 1000L));
                            output.accept(new CuesWithTiming(cues.cues, shiftedStart, cues.durationUs));
                        });
                    }

                    @Override
                    public int getCueReplacementBehavior() {
                        return delegate.getCueReplacementBehavior();
                    }
                };
            }
        };

        DefaultExtractorsFactory baseExtractorsFactory = new DefaultExtractorsFactory()
                .setSubtitleParserFactory(subtitleParserFactory)
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
                .setTsExtractorTimestampSearchBytes(1500 * TsExtractor.TS_PACKET_SIZE);

        androidx.media3.extractor.ExtractorsFactory extractorsFactory = new androidx.media3.extractor.ExtractorsFactory() {
            private androidx.media3.extractor.Extractor[] wrap(androidx.media3.extractor.Extractor[] extractors) {
                for (int i = 0; i < extractors.length; i++) {
                    if (extractors[i] instanceof androidx.media3.extractor.mkv.MatroskaExtractor) {
                        extractors[i] = new FallbackSeekableMatroskaExtractor(extractors[i]);
                    }
                }
                return extractors;
            }

            @Override
            public androidx.media3.extractor.Extractor[] createExtractors() {
                return wrap(baseExtractorsFactory.createExtractors());
            }

            @Override
            public androidx.media3.extractor.Extractor[] createExtractors(
                    Uri uri, java.util.Map<String, java.util.List<String>> responseHeaders) {
                return wrap(baseExtractorsFactory.createExtractors(uri, responseHeaders));
            }
        };

        MediaCodecUtil.setMapDV7ToHevc(mPrefs.mapDV7ToHevc);

        syncSoundModeBeforeInit();

        @SuppressLint("WrongConstant") RenderersFactory renderersFactory = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
                SoundModeAudioProcessor soundProcessor = new SoundModeAudioProcessor();

                AudioSink baseSink = passthroughEnabled
                        ? super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
                        : new DefaultAudioSink.Builder(context)
                                .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                                .setAudioProcessorChain(new DefaultAudioSink.DefaultAudioProcessorChain(soundProcessor))
                                .setEnableFloatOutput(false)
                                .setEnableAudioTrackPlaybackParams(false)
                                .build();

                return new ForwardingAudioSink(baseSink) {
                    @Override
                    public long getCurrentPositionUs(boolean sourceEnded) {
                        long pos = super.getCurrentPositionUs(sourceEnded);
                        return pos == AudioSink.CURRENT_POSITION_NOT_SET ? pos : Math.max(0L, pos - (audioDelayMs * 1000L));
                    }
                };
            }
        }.setExtensionRendererMode(passthroughEnabled
                ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                : DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);

        DefaultMediaSourceFactory mediaSourceFactory = new DefaultMediaSourceFactory(this, extractorsFactory)
                .setSubtitleParserFactory(subtitleParserFactory);

        androidx.media3.exoplayer.DefaultLoadControl loadControl = new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 50000, 1000, 1500)
                .setBackBuffer(20000, true)
                .build();
        
        ExoPlayer.Builder playerBuilder = new ExoPlayer.Builder(this, renderersFactory)
                .setTrackSelector(trackSelector)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(mediaSourceFactory);

        if (haveMedia && mPrefs.mediaUri != null && mPrefs.mediaUri.getScheme() != null) {
            String scheme = mPrefs.mediaUri.getScheme().toLowerCase();
            if ("ftp".equals(scheme)) {
                playerBuilder.setMediaSourceFactory(
                        new DefaultMediaSourceFactory(new FtpDataSource.Factory(), extractorsFactory)
                                .setSubtitleParserFactory(subtitleParserFactory));
            } else if ("smb".equals(scheme) || "smb1".equals(scheme)) {
                playerBuilder.setMediaSourceFactory(
                        new DefaultMediaSourceFactory(new SmbDataSource.Factory(), extractorsFactory)
                                .setSubtitleParserFactory(subtitleParserFactory));
            }
        }
        if (haveMedia && isNetworkUri) {
            String netScheme = mPrefs.mediaUri.getScheme() != null ? mPrefs.mediaUri.getScheme().toLowerCase() : "";
            if (netScheme.startsWith("http")) {
                HashMap<String, String> headers = new HashMap<>();
                headers.put("Connection", "keep-alive");
                String userInfo = mPrefs.mediaUri.getUserInfo();
                if (userInfo != null && userInfo.length() > 0 && userInfo.contains(":")) {
                    headers.put("Authorization", "Basic " + Base64.encodeToString(userInfo.getBytes(), Base64.NO_WRAP));
                }
                DefaultHttpDataSource.Factory defaultHttpDataSourceFactory = new DefaultHttpDataSource.Factory()
                        .setUserAgent("JSPlayer")
                        .setConnectTimeoutMs(20000)
                        .setReadTimeoutMs(20000)
                        .setAllowCrossProtocolRedirects(true)
                        .setDefaultRequestProperties(headers);
                playerBuilder.setMediaSourceFactory(
                        new DefaultMediaSourceFactory(defaultHttpDataSourceFactory, extractorsFactory)
                                .setSubtitleParserFactory(subtitleParserFactory)
                                .setLoadErrorHandlingPolicy(new androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(6)));
            }
        }

        player = playerBuilder.build();
        player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC);
        
        boolean isAudioFile = mPrefs != null && mPrefs.mediaUri != null && isAudioUri(mPrefs.mediaUri);
        androidx.media3.common.AudioAttributes audioAttrs = new androidx.media3.common.AudioAttributes.Builder()
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(isAudioFile
                        ? androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC
                        : androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                .build();
        player.setAudioAttributes(audioAttrs, true); 

        if (mPrefs.skipSilence) {
            player.setSkipSilenceEnabled(true);
        }

        youTubeOverlay.player(player);
        playerView.setPlayer(player);

        if (mediaSession != null) {
            mediaSession.release();
        }

        if (player.canAdvertiseSession()) {
            try {
                mediaSession = new MediaSession.Builder(this, player).build();
            } catch (IllegalStateException e) {
                e.printStackTrace();
            }
        }

        playerView.setControllerShowTimeoutMs(-1);

        locked = false;

        if (haveMedia) {
            if (isNetworkUri) {
                timeBar.setBufferedColor(DefaultTimeBar.DEFAULT_BUFFERED_COLOR);
            } else {
                // https://github.com/google/ExoPlayer/issues/5765
                timeBar.setBufferedColor(0x33FFFFFF);
            }

            playerView.setResizeMode(mPrefs.resizeMode);

            if (mPrefs.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
                playerView.setScale(mPrefs.scale);
            } else {
                playerView.setScale(1.f);
            }
            updatebuttonAspectRatioIcon();

            MediaItem.Builder mediaItemBuilder = new MediaItem.Builder()
                    .setUri(mPrefs.mediaUri)
                    .setMimeType(mPrefs.mediaType);
            String title;
            if (apiTitle != null) {
                title = apiTitle;
            } else {
                title = Utils.getFileName(PlayerActivity.this, mPrefs.mediaUri);
            }
            if (title != null) {
                final MediaMetadata mediaMetadata = new MediaMetadata.Builder()
                        .setTitle(title)
                        .setDisplayTitle(title)
                        .build();
                mediaItemBuilder.setMediaMetadata(mediaMetadata);
            }
            if (apiAccess && apiSubs.size() > 0) {
                mediaItemBuilder.setSubtitleConfigurations(apiSubs);
            } else if (mPrefs.subtitleUri != null && Utils.fileExists(this, mPrefs.subtitleUri)) {
                MediaItem.SubtitleConfiguration subtitle = SubtitleUtils.buildSubtitle(this, mPrefs.subtitleUri, null, true);
                mediaItemBuilder.setSubtitleConfigurations(Collections.singletonList(subtitle));
            }
            if (mPrefs.mediaUri != null && !mPrefs.mediaUri.equals(externalAudioForMediaUri)) {
                externalAudioUri = null;
                externalAudioForMediaUri = null;
            }

            ArrayList<String> playlistUrls = getIntent() != null ? getIntent().getStringArrayListExtra("playlist_urls") : null;
            ArrayList<String> playlistTitles = getIntent() != null ? getIntent().getStringArrayListExtra("playlist_titles") : null;
            int playlistIndex = getIntent() != null ? getIntent().getIntExtra("playlist_index", 0) : 0;

            audioPrefRestoredForCurrentItem = false;
             if (externalAudioUri != null && externalAudioForMediaUri != null
                     && mPrefs.mediaUri != null && !externalAudioForMediaUri.equals(mPrefs.mediaUri)) {
                 externalAudioUri = null;
                 externalAudioForMediaUri = null;
                 selectExternalAudioPending = false;
             }
             if (externalSubtitleUri != null && externalSubtitleForMediaUri != null
                     && mPrefs.mediaUri != null && !externalSubtitleForMediaUri.equals(mPrefs.mediaUri)) {
                 externalSubtitleUri = null;
                 externalSubtitleForMediaUri = null;
             }
             String savedExtKey = getAudioPrefKey();
             if (externalAudioUri == null && savedExtKey != null && !isAudioUri(mPrefs.mediaUri)) {
                 String savedExt = getSharedPreferences("jsplayer_video_audio", MODE_PRIVATE)
                         .getString("ext_" + savedExtKey, "");
                 if (!savedExt.isEmpty()) {
                     externalAudioUri = Uri.parse(savedExt);
                     externalAudioForMediaUri = mPrefs.mediaUri;
                     selectExternalAudioPending = true;
                 }
             }
             if (externalSubtitleUri != null) {
                 mediaItemBuilder.setSubtitleConfigurations(
                         java.util.Collections.singletonList(ExternalAudioHelper.buildSubtitleConfig(externalSubtitleUri)));
             }
            
            if (playlistUrls != null && playlistUrls.size() > 1) {
                androidx.media3.datasource.DataSource.Factory routingFactory = () -> new ExternalAudioHelper.RoutingDataSource(this);
                DefaultMediaSourceFactory playlistSourceFactory = new DefaultMediaSourceFactory(this, extractorsFactory)
                        .setDataSourceFactory(routingFactory)
                        .setSubtitleParserFactory(subtitleParserFactory);
                List<androidx.media3.exoplayer.source.MediaSource> playlistSources = new ArrayList<>();
                for (int i = 0; i < playlistUrls.size(); i++) {
                    String t = (playlistTitles != null && i < playlistTitles.size()) ? playlistTitles.get(i) : "";
                    MediaItem item = (i == playlistIndex)
                            ? mediaItemBuilder.build()
                            : new MediaItem.Builder()
                                    .setUri(Uri.parse(playlistUrls.get(i)))
                                    .setMediaMetadata(new MediaMetadata.Builder().setTitle(t).build())
                                    .build();
                    if (i == playlistIndex && externalAudioUri != null) {
                        playlistSources.add(ExternalAudioHelper.buildMergedSource(this, item, externalAudioUri, extractorsFactory, subtitleParserFactory));
                    } else {
                        playlistSources.add(playlistSourceFactory.createMediaSource(item));
                    }
                }
                player.setMediaSources(playlistSources, playlistIndex, mPrefs.getPosition());
            } else if (externalAudioUri != null) {
                player.setMediaSource(ExternalAudioHelper.buildMergedSource(this, mediaItemBuilder.build(), externalAudioUri, extractorsFactory, subtitleParserFactory), mPrefs.getPosition());
            } else {
                player.setMediaItem(mediaItemBuilder.build(), mPrefs.getPosition());
            }

            try {
                if (loudnessEnhancer != null) {
                    loudnessEnhancer.release();
                }
                loudnessEnhancer = new LoudnessEnhancer(player.getAudioSessionId());
            } catch (Exception e) {
                e.printStackTrace();
            }

            notifyAudioSessionUpdate(true);

            videoLoading = true;

            updateLoading(true);

            if (mPrefs.getPosition() == 0L || apiAccess || apiAccessPartial) {
                play = true;
            }

            if (apiTitle != null) {
                titleView.setText(apiTitle);
            } else {
                titleView.setText(Utils.getFileName(this, mPrefs.mediaUri));
            }
            titleView.setVisibility(View.VISIBLE);
            restoreVideoSyncDelays();

            updateButtons(true);

            ((DoubleTapPlayerView)playerView).setDoubleTapEnabled(true);

            if (!apiAccess) {
                if (nextUriThread != null) {
                    nextUriThread.interrupt();
                }
                nextUri = null;
                nextUriThread = new Thread(() -> {
                    Uri uri = findNext();
                    if (!Thread.currentThread().isInterrupted()) {
                        nextUri = uri;
                    }
                });
                nextUriThread.start();
            }

            player.setHandleAudioBecomingNoisy(!isTvBox);
//            mediaSession.setActive(true);
        } else {
            playerView.showController();
        }

        player.addListener(playerListener);
        sdhAppliedForCurrentItem = false;
        TrackPrefHelper.applyToPlayer(this, player);
        if (hasSavedVideoResume()) {
            isResumeDialogOpen = true;
            player.setPlayWhenReady(false);
        }
        if (hasSavedVideoResume()) {
            isResumeDialogOpen = true;
            player.setPlayWhenReady(false);
        }
        player.prepare();
        startLiveSkipLookup(false);
        resumeDialogShownForCurrentItem = false;

        if (restorePlayState) {
            restorePlayState = false;
            playerView.showController();
            playerView.setControllerShowTimeoutMs(PlayerActivity.CONTROLLER_TIMEOUT);
            if (!isResumeDialogOpen) {
                player.setPlayWhenReady(true);
            }
        }
    }

    private void savePlayer() {
        if (player != null) {
            mPrefs.updateBrightness(mBrightnessControl.currentBrightnessLevel);
            mPrefs.updateOrientation();

            if (haveMedia) {
                // Prevent overwriting temporarily inaccessible media position
                if (player.isCurrentMediaItemSeekable()) {
                    mPrefs.updatePosition(player.getCurrentPosition());
                }
                mPrefs.updateMeta(getSelectedTrack(C.TRACK_TYPE_AUDIO),
                        getSelectedTrack(C.TRACK_TYPE_TEXT),
                        playerView.getResizeMode(),
                        playerView.getVideoSurfaceView().getScaleX(),
                        player.getPlaybackParameters().speed);
            }
        }
    }

    public void releasePlayer() {

        if (player != null && mPrefs != null && mPrefs.mediaUri != null
                && isAudioUri(mPrefs.mediaUri) && player.isPlaying()) {
            skipHandler.removeCallbacks(chapterMonitorRunnable);
            skipHandler.removeCallbacks(hideSkipRunnable);
            if (playerView != null) {
                playerView.setPlayer(null);
            }
            return;
        }
        if (bufferUiHandler != null) bufferUiHandler.removeCallbacks(bufferTickRunnable);
        if (bufferOverlay != null) bufferOverlay.setVisibility(View.GONE);
        
        saveVideoResumePosition();
        
        releasePlayer(true);
    }

    private void showBufferSpinner() {
            if (bufferOverlay == null || bufferOverlay.getVisibility() == View.VISIBLE) return;
            long rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid());
            bufferStartRxBytes = Math.max(0L, rx);
            bufferLastRxBytes = bufferStartRxBytes;
            bufferLastTickMs = android.os.SystemClock.elapsedRealtime();
            bufferTextView.setText("Buffering...  0.00 MB");
            bufferOverlay.setVisibility(View.VISIBLE);
            bufferUiHandler.removeCallbacks(bufferTickRunnable);
            bufferUiHandler.postDelayed(bufferTickRunnable, 350);
        }
    
        private void hideBufferSpinner() {
            if (bufferUiHandler != null) bufferUiHandler.removeCallbacks(bufferTickRunnable);
            if (bufferOverlay != null && bufferOverlay.getVisibility() == View.VISIBLE) {
                bufferOverlay.setVisibility(View.GONE);
            }
        }
    
    public void releasePlayer(boolean save) {
        liveSkipHandler.removeCallbacks(liveSkipRunnable);
        if (btnSkipSegment != null) btnSkipSegment.hideAndReset();
        if (segmentBarDrawable != null) segmentBarDrawable.update(null, 0L);
        if (save && audioPrefRestoredForCurrentItem
                && System.currentTimeMillis() >= audioRestoreLockUntilMs) {
            saveVideoAudioPreference(true);
        }
        if (save) {
            savePlayer();
        }

        skipHandler.removeCallbacks(chapterMonitorRunnable);
        skipHandler.removeCallbacks(hideSkipRunnable);
        if (btnSkipChapter != null) btnSkipChapter.setVisibility(View.GONE);
        
        if (player != null) {
            notifyAudioSessionUpdate(false);

//            mediaSession.setActive(false);
            if (mediaSession != null) {
                mediaSession.release();
            }

            if (player.isPlaying() && restorePlayStateAllowed) {
                restorePlayState = true;
            }
            saveVideoResumePosition();
            player.removeListener(playerListener);
            player.clearMediaItems();
            player.release();
            player = null;
        }
        titleView.setVisibility(View.GONE);
        updateButtons(false);
        hideBufferSpinner();
    }

    private class PlayerListener implements Player.Listener {
        @Override
        public void onPositionDiscontinuity(
                androidx.media3.common.Player.PositionInfo oldPosition,
                androidx.media3.common.Player.PositionInfo newPosition,
                int reason) {
            if (oldPosition != null && newPosition != null
                    && oldPosition.mediaItemIndex != newPosition.mediaItemIndex) {
                Uri oldUri = null;
                CharSequence oldTitle = null;
                if (oldPosition.mediaItem != null) {
                    if (oldPosition.mediaItem.localConfiguration != null) {
                        oldUri = oldPosition.mediaItem.localConfiguration.uri;
                    }
                    if (oldPosition.mediaItem.mediaMetadata != null) {
                        oldTitle = oldPosition.mediaItem.mediaMetadata.title;
                    }
                }
                if (oldUri == null) {
                    oldUri = lastTrackedResumeUri;
                }
                if (oldUri != null && !isAudioUri(oldUri)) {
                    if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                        clearVideoResumeForUri(oldUri, oldTitle);
                    } else if (oldPosition.positionMs > 5000 && !isResumeDialogOpen) {
                        saveVideoResumeForUri(oldUri, oldTitle, oldPosition.positionMs);
                    }
                }
            }
        }
        @Override
        public void onMediaItemTransition(@androidx.annotation.Nullable androidx.media3.common.MediaItem mediaItem, int reason) {
            if (mediaItem != null) {
                sdhAppliedForCurrentItem = false;
                lastShownSkipChapterIndex = -1;
                preSkipPositionMs = -1;

                CharSequence newTitle = (mediaItem.mediaMetadata != null && mediaItem.mediaMetadata.title != null)
                        ? mediaItem.mediaMetadata.title : null;
                if (newTitle == null && mediaItem.localConfiguration != null && mediaItem.localConfiguration.uri != null) {
                    String seg = mediaItem.localConfiguration.uri.getLastPathSegment();
                    if (seg != null) newTitle = seg;
                }
                if (newTitle != null && titleView != null) {
                    titleView.setText(newTitle);
                    titleView.setVisibility(View.VISIBLE);
                    apiTitle = newTitle.toString();
                }
                if (mediaItem.localConfiguration != null && mediaItem.localConfiguration.uri != null) {
                    if (mPrefs != null) {
                        mPrefs.mediaUri = mediaItem.localConfiguration.uri;
                    }
                    lastTrackedResumeUri = mediaItem.localConfiguration.uri;
                }
                if (player != null && getIntent() != null) {
                    int curIdx = player.getCurrentMediaItemIndex();
                    if (curIdx >= 0) {
                        getIntent().putExtra("playlist_index", curIdx);
                    }
                }

                restoreVideoSyncDelays();

                boolean isTrackStep = (reason == androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                        || reason == androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK);
                if (!isTrackStep) {
                    return;
                }

                if (activeResumeDialog != null && activeResumeDialog.isShowing()) {
                    activeResumeDialog.dismiss();
                }
                activeResumeDialog = null;
                isResumeDialogOpen = false;
                resumeDialogShownForCurrentItem = false;
                audioPrefRestoredForCurrentItem = false;

                if (!speedApplyGlobal && player != null) {
                    applyPlaybackSpeed(1.0f);
                }

                loadSoundPrefsForCurrentKey();
                boolean keepPcmForSpeed = speedApplyGlobal && player != null
                        && Math.abs(player.getPlaybackParameters().speed - 1.0f) > 0.01f;
                boolean targetPt = !isAnySoundProcessingActive() && !keepPcmForSpeed;

                if (!isPcmOnlyAudioFile() && targetPt != passthroughEnabled) {
                    if (player != null) {
                        player.setPlayWhenReady(false);
                        player.pause();
                    }
                    final boolean finalTargetPt = targetPt;
                    playerView.post(() -> {
                        if (isFinishing() || isDestroyed() || player == null) return;
                        passthroughEnabled = finalTargetPt;
                        manualPassthroughOverride = false;
                        autoSwitchedToPcmForSound = !finalTargetPt && isAnySoundProcessingActive();
                        if (buttonPassthrough != null) {
                            buttonPassthrough.setText(passthroughEnabled ? "PT" : "PCM");
                        }
                        externalAudioUri = null;
                        externalAudioForMediaUri = null;
                        selectExternalAudioPending = false;
                        externalSubtitleUri = null;
                        externalSubtitleForMediaUri = null;
                        suppressResumeDialogOnce = false;
                        resumeDialogShownForCurrentItem = false;
                        releasePlayer(true);
                        initializePlayer();
                        if (player != null && !hasSavedVideoResume()) {
                            player.setPlayWhenReady(true);
                            player.play();
                        }
                    });
                } else if (hasSavedVideoResume()) {
                    if (player != null) {
                        player.setPlayWhenReady(false);
                        player.pause();
                    }
                    playerView.post(PlayerActivity.this::checkAndShowVideoResumeDialog);
                }
            }
        }
        @Override
        public void onTracksChanged(androidx.media3.common.Tracks tracks) {
            activeChapters = ChapterHelper.extractChapters(tracks);
            lastShownSkipChapterIndex = -1;
            skipHandler.removeCallbacks(chapterMonitorRunnable);
            if (!activeChapters.isEmpty()) {
                skipHandler.post(chapterMonitorRunnable);
            }
            if (!sdhAppliedForCurrentItem && !tracks.isEmpty()) {
                sdhAppliedForCurrentItem = true;
                TrackPrefHelper.applySmartSdhOverride(PlayerActivity.this, player, tracks);
            }
            if (externalAudioUri != null && selectExternalAudioPending && !tracks.isEmpty()) {
                if (ExternalAudioHelper.selectLastAudioTrack(player, trackSelector)) {
                    selectExternalAudioPending = false;
                }
            }
            if (externalAudioUri != null && selectExternalAudioPending && !tracks.isEmpty()) {
                if (ExternalAudioHelper.selectLastAudioTrack(player, trackSelector)) {
                    selectExternalAudioPending = false;
                }
            }
            if (audioPrefRestoredForCurrentItem && !tracks.isEmpty()
                    && System.currentTimeMillis() >= audioRestoreLockUntilMs) {
                saveVideoAudioPreference(false);
            }
            saveCurrentAudioTrack();
            refreshOsdBadges();
            restoreVideoSyncDelays();
        }
        
        @Override
        public void onAudioSessionIdChanged(int audioSessionId) {
            try {
                if (loudnessEnhancer != null) {
                    loudnessEnhancer.release();
                }
                loudnessEnhancer = new LoudnessEnhancer(audioSessionId);
            } catch (Exception e) {
                e.printStackTrace();
            }
            notifyAudioSessionUpdate(true);
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            if (isPlaying && isResumeDialogOpen && player != null) {
                player.setPlayWhenReady(false);
                player.pause();
                return;
            }
            android.widget.ImageButton btnPlayPause = findViewById(R.id.btn_bl_play_pause);
            if (btnPlayPause != null) {
                btnPlayPause.setImageResource(isPlaying
                        ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play);
            }
            
            playerView.setKeepScreenOn(isPlaying);

            if (Utils.isPiPSupported(PlayerActivity.this)) {
                if (isPlaying) {
                    updatePictureInPictureActions(R.drawable.ic_pause_24dp, R.string.exo_controls_pause_description, CONTROL_TYPE_PAUSE, REQUEST_PAUSE);
                } else {
                    updatePictureInPictureActions(R.drawable.ic_play_arrow_24dp, R.string.exo_controls_play_description, CONTROL_TYPE_PLAY, REQUEST_PLAY);
                }
            }

            if (!isScrubbing) {
                if (isPlaying) {
                    if (shortControllerTimeout) {
                        playerView.setControllerShowTimeoutMs(CONTROLLER_TIMEOUT / 3);
                        shortControllerTimeout = false;
                        restoreControllerTimeout = true;
                    } else {
                        playerView.setControllerShowTimeoutMs(CONTROLLER_TIMEOUT);
                    }
                } else {
                    playerView.setControllerShowTimeoutMs(-1);
                }
            }

            if (!isPlaying) {
                PlayerActivity.locked = false;
            }
        }

        private long lastWatchdogPos = -1L;
        private int stallTicks = 0;
        private int bufferingTicks = 0;
        
        private final Runnable frameStallWatchdog = new Runnable() {
            @Override
            public void run() {
                if (player != null && haveMedia && !isResumeDialogOpen && player.getPlayWhenReady()) {
                    int st = player.getPlaybackState();
                    long cur = player.getCurrentPosition();
                    if (st == Player.STATE_READY) {
                        bufferingTicks = 0;
                        if (lastWatchdogPos >= 0 && cur == lastWatchdogPos) {
                            stallTicks++;
                            showBufferSpinner();
                            if (stallTicks >= 2) {
                                stallTicks = 0;
                                lastWatchdogPos = -1L;
                                player.seekTo(cur + 500);
                                player.play();
                            }
                        } else {
                            stallTicks = 0;
                            lastWatchdogPos = cur;
                            hideBufferSpinner();
                        }
                    } else if (st == Player.STATE_BUFFERING) {
                        stallTicks = 0;
                        showBufferSpinner();
                        bufferingTicks++;
                        if (bufferingTicks >= 10) {
                            bufferingTicks = 0;
                            player.seekTo(cur);
                            player.play();
                        }
                    } else {
                        stallTicks = 0;
                        bufferingTicks = 0;
                        lastWatchdogPos = -1L;
                        hideBufferSpinner();
                    }
                } else {
                    stallTicks = 0;
                    bufferingTicks = 0;
                    lastWatchdogPos = -1L;
                    hideBufferSpinner();
                }
                if (player != null && player.getPlaybackState() != Player.STATE_ENDED) {
                    skipHandler.postDelayed(this, 1500);
                }
            }
        };
        
        @SuppressLint("SourceLockedOrientationActivity")
        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_BUFFERING && haveMedia) {
                showBufferSpinner();
            } else {
                hideBufferSpinner();
            }
            if (state == Player.STATE_BUFFERING && haveMedia) {
                if (bufferOverlay != null && bufferOverlay.getVisibility() != View.VISIBLE) {
                    long rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid());
                    bufferStartRxBytes = Math.max(0L, rx);
                    bufferLastRxBytes = bufferStartRxBytes;
                    bufferLastTickMs = android.os.SystemClock.elapsedRealtime();
                    bufferTextView.setText("Buffering...  0.00 MB");
                    bufferOverlay.setVisibility(View.VISIBLE);
                    bufferUiHandler.removeCallbacks(bufferTickRunnable);
                    bufferUiHandler.postDelayed(bufferTickRunnable, 350);
                }
            } else {
                if (bufferOverlay != null && bufferOverlay.getVisibility() == View.VISIBLE) {
                    bufferUiHandler.removeCallbacks(bufferTickRunnable);
                    bufferOverlay.setVisibility(View.GONE);
                }
            }
            if (state == androidx.media3.common.Player.STATE_READY) {
                checkAndShowVideoResumeDialog();
                skipHandler.removeCallbacks(frameStallWatchdog);
                skipHandler.postDelayed(frameStallWatchdog, 1500);
            } else if (state == Player.STATE_ENDED) {
                skipHandler.removeCallbacks(frameStallWatchdog);
            }
            boolean isNearEnd = false;
            final long duration = player.getDuration();
            if (duration != C.TIME_UNSET) {
                final long position = player.getCurrentPosition();
                if (position + 4000 >= duration) {
                    isNearEnd = true;
                }
            }
            setEndControlsVisible(haveMedia && (state == Player.STATE_ENDED || isNearEnd));

            if (state == Player.STATE_READY) {
                frameRendered = true;

                if (videoLoading) {
                    videoLoading = false;

                    if (mPrefs.orientation == Utils.Orientation.UNSPECIFIED) {
                        mPrefs.orientation = Utils.getNextOrientation(mPrefs.orientation);
                        Utils.setOrientation(PlayerActivity.this, mPrefs.orientation);
                    }

                    final Format format = player.getVideoFormat();

                    if (format != null) {
                        if (!isTvBox && mPrefs.orientation == Utils.Orientation.VIDEO) {
                            if (Utils.isPortrait(format)) {
                                PlayerActivity.this.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                            } else {
                                PlayerActivity.this.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                            }
                            updateButtonRotation();
                        }

                        updateSubtitleViewMargin(format);
                    }

                    if (duration != C.TIME_UNSET && duration > TimeUnit.MINUTES.toMillis(20)) {
                        timeBar.setKeyTimeIncrement(TimeUnit.MINUTES.toMillis(1));
                    } else {
                        timeBar.setKeyCountIncrement(20);
                    }

                    boolean switched = false;
                    if (mPrefs.frameRateMatching) {
                        if (play) {
                            if (displayManager == null) {
                                displayManager = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
                            }
                            if (displayListener == null) {
                                displayListener = new DisplayManager.DisplayListener() {
                                    @Override
                                    public void onDisplayAdded(int displayId) {

                                    }

                                    @Override
                                    public void onDisplayRemoved(int displayId) {

                                    }

                                    @Override
                                    public void onDisplayChanged(int displayId) {
                                        if (play) {
                                            play = false;
                                            displayManager.unregisterDisplayListener(this);
                                            if (player != null) {
                                                player.play();
                                            }
                                            if (playerView != null) {
                                                playerView.hideController();
                                            }
                                        }
                                    }
                                };
                            }
                            displayManager.registerDisplayListener(displayListener, null);
                        }
                        switched = Utils.switchFrameRate(PlayerActivity.this, mPrefs.mediaUri, play);
                    }
                    if (!switched) {
                        if (displayManager != null) {
                            displayManager.unregisterDisplayListener(displayListener);
                        }
                        if (play) {
                            play = false;
                            player.play();
                            playerView.hideController();
                        }
                    }

                    updateLoading(false);

                    if (mPrefs.speed <= 0.99f || mPrefs.speed >= 1.01f) {
                        player.setPlaybackSpeed(mPrefs.speed);
                    }
                    if (!apiAccess && externalAudioUri == null) {
                        setSelectedTracks(mPrefs.subtitleTrackId, mPrefs.audioTrackId);
                    }
                    if (externalAudioUri == null) {
                        restoreVideoAudioTrackSelection();
                    }
                    if (externalSubtitleUri == null) {
                        restoreVideoSubtitleTrackSelection();
                    }    
                    if (selectExternalAudioPending || externalAudioUri != null) {
                        selectExternalAudioPending = false;
                        ExternalAudioHelper.selectLastAudioTrack(player, trackSelector);
                    }                
                }
            } else if (state == Player.STATE_ENDED) {
                playbackFinished = true;
                if (apiAccess) {
                    finish();
                }
            }
        }

        @Override
        public void onPlaybackParametersChanged(androidx.media3.common.PlaybackParameters playbackParameters) {
            if (mPrefs != null) {
                mPrefs.speed = playbackParameters.speed;
            }
            refreshOsdBadges();
        }

            @Override
            public void onPlayerError(PlaybackException error) {
                updateLoading(false);
                if (externalAudioUri != null) {
                    String errDetail = error.getErrorCodeName();
                    if (error.getCause() != null) {
                        errDetail += ": " + error.getCause().getClass().getSimpleName()
                                + (error.getCause().getMessage() != null ? " - " + error.getCause().getMessage() : "");
                    }
                    externalAudioUri = null;
                    externalAudioForMediaUri = null;
                    selectExternalAudioPending = false;
                    String prefKey = getAudioPrefKey();
                    if (prefKey != null) {
                        getSharedPreferences("jsplayer_video_audio", MODE_PRIVATE)
                                .edit().remove("ext_" + prefKey).apply();
                    }
                    android.widget.Toast.makeText(PlayerActivity.this, "Ext audio error: " + errDetail, android.widget.Toast.LENGTH_LONG).show();
                    long curPos = player != null ? player.getCurrentPosition() : 0;
                    suppressResumeDialogOnce = true;
                    releasePlayer(true);
                    initializePlayer();
                    if (player != null && curPos > 0) {
                        player.seekTo(curPos);
                    }
                    return;
                }

            if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
                    && passthroughEnabled && haveMedia) {
                final long curPos = player != null ? player.getCurrentPosition() : 0L;
                final boolean wasPlaying = player != null && player.getPlayWhenReady();
                final Uri keptExtAudio = externalAudioUri;
                final Uri keptExtSub = externalSubtitleUri;
                final boolean shouldRetryPt = (System.currentTimeMillis() - lastPtRecoverAttemptMs) > 15000L;
                saveCurrentAudioTrack();
                passthroughEnabled = false;
                refreshOsdBadges();
                if (buttonPassthrough != null) buttonPassthrough.setText("PCM");
                Utils.showText(playerView, shouldRetryPt ? "Audio PT failed — PCM (retrying PT...)" : "Audio PT failed — switched to PCM", 2000);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    suppressResumeDialogOnce = true;
                    releasePlayer(true);
                    if (keptExtAudio != null) {
                        externalAudioUri = keptExtAudio;
                        externalAudioForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                        selectExternalAudioPending = true;
                    }
                    if (keptExtSub != null) {
                        externalSubtitleUri = keptExtSub;
                        externalSubtitleForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                    }
                    initializePlayer();
                    if (player != null) {
                        if (curPos > 0) player.seekTo(curPos);
                        if (wasPlaying) player.play();
                    }
                    if (shouldRetryPt) {
                        ptAutoRecoverPending = true;
                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                            if (!ptAutoRecoverPending || isFinishing() || isDestroyed() || player == null || !haveMedia) return;
                            ptAutoRecoverPending = false;
                            lastPtRecoverAttemptMs = System.currentTimeMillis();
                            final long retryPos = player.getCurrentPosition();
                            final boolean retryPlay = player.getPlayWhenReady();
                            final Uri rExtAudio = externalAudioUri;
                            final Uri rExtSub = externalSubtitleUri;
                            saveCurrentAudioTrack();
                            passthroughEnabled = true;
                            refreshOsdBadges();
                            if (buttonPassthrough != null) buttonPassthrough.setText("PT");
                            Utils.showText(playerView, "Restoring Audio PT...", 1500);
                            suppressResumeDialogOnce = true;
                            releasePlayer(true);
                            if (rExtAudio != null) {
                                externalAudioUri = rExtAudio;
                                externalAudioForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                                selectExternalAudioPending = true;
                            }
                            if (rExtSub != null) {
                                externalSubtitleUri = rExtSub;
                                externalSubtitleForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                            }
                            initializePlayer();
                            if (player != null) {
                                if (retryPos > 0) player.seekTo(retryPos);
                                if (retryPlay) player.play();
                            }
                        }, 2000);
                    }
                }, 300);
                return;
            }
                
            if (error instanceof ExoPlaybackException) {
                final ExoPlaybackException exoPlaybackException = (ExoPlaybackException) error;
                if (exoPlaybackException.type == ExoPlaybackException.TYPE_SOURCE) {
                    String errScheme = (mPrefs != null && mPrefs.mediaUri != null && mPrefs.mediaUri.getScheme() != null)
                             ? mPrefs.mediaUri.getScheme().toLowerCase(java.util.Locale.US) : "";
                     boolean isNetStream = errScheme.startsWith("http") || "ftp".equals(errScheme)
                             || "smb".equals(errScheme) || "smb1".equals(errScheme);
                     if (isNetStream && haveMedia && networkRetryCount < MAX_NETWORK_RETRIES) {
                     networkRetryCount++;
                     final long resumePos = player != null ? player.getCurrentPosition() : 0L;
                     final boolean wasPlaying = player != null && player.getPlayWhenReady();
                     final Uri keptExtAudio = externalAudioUri;
                     final Uri keptExtSub = externalSubtitleUri;
                     Utils.showText(playerView, "Network drop — reconnecting (" + networkRetryCount + "/" + MAX_NETWORK_RETRIES + ")...", 2000);
                     new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                         if (isFinishing() || isDestroyed()) return;
                         suppressResumeDialogOnce = true;
                         releasePlayer(true);
                         if (keptExtAudio != null) {
                             externalAudioUri = keptExtAudio;
                             externalAudioForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                             selectExternalAudioPending = true;
                         }
                         if (keptExtSub != null) {
                             externalSubtitleUri = keptExtSub;
                             externalSubtitleForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                         }
                         initializePlayer();
                         if (player != null) {
                             if (resumePos > 0) player.seekTo(resumePos);
                             if (wasPlaying) player.play();
                         }
                     }, 1200);
                     return;
                 }
                 releasePlayer(false);
                 return;
             }
                if (controllerVisible && controllerVisibleFully) {
                    showError(exoPlaybackException);
                } else {
                    errorToShow = exoPlaybackException;
                }
            }
        }
    }

    private void enableRotation() {
        try {
            if (Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION) == 0) {
                Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1);
                restoreOrientationLock = true;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    boolean useMediaStore() {
        final int targetSdkVersion = getApplicationContext().getApplicationInfo().targetSdkVersion;
        return (isTvBox && Build.VERSION.SDK_INT >= 30 && targetSdkVersion >= 30 && mPrefs.fileAccess.equals("auto")) || mPrefs.fileAccess.equals("mediastore");
    }

    private void openFile(Uri pickerInitialUri) {
        if (useMediaStore()) {
            Intent intent = new Intent(this, MediaStoreChooserActivity.class);
            startActivityForResult(intent, REQUEST_CHOOSER_VIDEO_MEDIASTORE);
        } else if ((isTvBox && mPrefs.fileAccess.equals("auto")) || mPrefs.fileAccess.equals("legacy")) {
            Utils.alternativeChooser(this, pickerInitialUri, true);
        } else {
            enableRotation();

            if (pickerInitialUri == null || Utils.isSupportedNetworkUri(pickerInitialUri)) {
                pickerInitialUri = Utils.getMoviesFolderUri();
            }

            final Intent intent = createBaseFileIntent(Intent.ACTION_OPEN_DOCUMENT, pickerInitialUri);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, Utils.supportedMimeTypesVideo);

            if (Build.VERSION.SDK_INT < 30) {
                final ComponentName systemComponentName = Utils.getSystemComponent(this, intent);
                if (systemComponentName != null) {
                    intent.setComponent(systemComponentName);
                }
            }

            safelyStartActivityForResult(intent, REQUEST_CHOOSER_VIDEO);
        }
    }

    private void loadSubtitleFile(Uri pickerInitialUri) {
        Toast.makeText(PlayerActivity.this, R.string.open_subtitles, Toast.LENGTH_SHORT).show();
        final int targetSdkVersion = getApplicationContext().getApplicationInfo().targetSdkVersion;
        if ((isTvBox && Build.VERSION.SDK_INT >= 30 && targetSdkVersion >= 30 && mPrefs.fileAccess.equals("auto")) || mPrefs.fileAccess.equals("mediastore")) {
            Intent intent = new Intent(this, MediaStoreChooserActivity.class);
            intent.putExtra(MediaStoreChooserActivity.SUBTITLES, true);
            startActivityForResult(intent, REQUEST_CHOOSER_SUBTITLE_MEDIASTORE);
        } else if ((isTvBox && mPrefs.fileAccess.equals("auto")) || mPrefs.fileAccess.equals("legacy")) {
            Utils.alternativeChooser(this, pickerInitialUri, false);
        } else {
            enableRotation();

            final Intent intent = createBaseFileIntent(Intent.ACTION_OPEN_DOCUMENT, pickerInitialUri);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");

            final String[] supportedMimeTypes = {
                    MimeTypes.APPLICATION_SUBRIP,
                    MimeTypes.TEXT_SSA,
                    MimeTypes.TEXT_VTT,
                    MimeTypes.APPLICATION_TTML,
                    "text/*",
                    "application/octet-stream"
            };
            intent.putExtra(Intent.EXTRA_MIME_TYPES, supportedMimeTypes);

            if (Build.VERSION.SDK_INT < 30) {
                final ComponentName systemComponentName = Utils.getSystemComponent(this, intent);
                if (systemComponentName != null) {
                    intent.setComponent(systemComponentName);
                }
            }

            safelyStartActivityForResult(intent, REQUEST_CHOOSER_SUBTITLE);
        }
    }

    private void requestDirectoryAccess() {
        enableRotation();
        final Intent intent = createBaseFileIntent(Intent.ACTION_OPEN_DOCUMENT_TREE, Utils.getMoviesFolderUri());
        safelyStartActivityForResult(intent, REQUEST_CHOOSER_SCOPE_DIR);
    }

    private Intent createBaseFileIntent(final String action, final Uri initialUri) {
        final Intent intent = new Intent(action);

        // http://stackoverflow.com/a/31334967/1615876
        intent.putExtra("android.content.extra.SHOW_ADVANCED", true);

        if (Build.VERSION.SDK_INT >= 26 && initialUri != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri);
        }

        return intent;
    }

    void safelyStartActivityForResult(final Intent intent, final int code) {
        if (intent.resolveActivity(getPackageManager()) == null)
            showSnack(getText(R.string.error_files_missing).toString(), intent.toString());
        else
            startActivityForResult(intent, code);
    }

    private TrackGroup getTrackGroupFromFormatId(int trackType, String id) {
        if ((id == null && trackType == C.TRACK_TYPE_AUDIO ) || player == null) {
            return null;
        }
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() == trackType) {
                final TrackGroup trackGroup = group.getMediaTrackGroup();
                final Format format = trackGroup.getFormat(0);
                if (Objects.equals(id, format.id)) {
                    return trackGroup;
                }
            }
        }
        return null;
    }

    public void setSelectedTracks(final String subtitleId, final String audioId) {
        if ("#none".equals(subtitleId)) {
            if (trackSelector == null) {
                return;
            }
            trackSelector.setParameters(trackSelector.buildUponParameters().setDisabledTextTrackSelectionFlags(C.SELECTION_FLAG_DEFAULT | C.SELECTION_FLAG_FORCED));
        }

        TrackGroup subtitleGroup = getTrackGroupFromFormatId(C.TRACK_TYPE_TEXT, subtitleId);
        TrackGroup audioGroup = getTrackGroupFromFormatId(C.TRACK_TYPE_AUDIO, audioId);

        TrackSelectionParameters.Builder overridesBuilder = new TrackSelectionParameters.Builder(this);
        TrackSelectionOverride trackSelectionOverride = null;
        final List<Integer> tracks = new ArrayList<>(); tracks.add(0);
        if (subtitleGroup != null) {
            trackSelectionOverride = new TrackSelectionOverride(subtitleGroup, tracks);
            overridesBuilder.addOverride(trackSelectionOverride);
        }
        if (audioGroup != null) {
            trackSelectionOverride = new TrackSelectionOverride(audioGroup, tracks);
            overridesBuilder.addOverride(trackSelectionOverride);
        }

        if (player != null) {
            TrackSelectionParameters.Builder trackSelectionParametersBuilder = player.getTrackSelectionParameters().buildUpon();
            if (trackSelectionOverride != null) {
                trackSelectionParametersBuilder.setOverrideForType(trackSelectionOverride);
            }
            player.setTrackSelectionParameters(trackSelectionParametersBuilder.build());
        }
    }

    private boolean hasOverrideType(final int trackType) {
        TrackSelectionParameters trackSelectionParameters = player.getTrackSelectionParameters();
        for (TrackSelectionOverride override : trackSelectionParameters.overrides.values()) {
            if (override.getType() == trackType)
                return true;
        }
        return false;
    }

    public String getSelectedTrack(final int trackType) {
        if (player == null) {
            return null;
        }
        Tracks tracks = player.getCurrentTracks();

        // Disabled (e.g. selected subtitle "None" - different than default)
        if (!tracks.isTypeSelected(trackType)) {
            return "#none";
        }

        // Audio track set to "Auto"
        if (trackType == C.TRACK_TYPE_AUDIO) {
            if (!hasOverrideType(C.TRACK_TYPE_AUDIO)) {
                return null;
            }
        }

        for (Tracks.Group group : tracks.getGroups()) {
            if (group.isSelected() && group.getType() == trackType) {
                Format format = group.getMediaTrackGroup().getFormat(0);
                return format.id;
            }
        }

        return null;
    }

    void setSubtitleTextSize() {
        setSubtitleTextSize(getResources().getConfiguration().orientation);
    }

    void setSubtitleTextSize(final int orientation) {
        // Tweak text size as fraction size doesn't work well in portrait
        final SubtitleView subtitleView = playerView.getSubtitleView();
        if (subtitleView != null) {
            final float size;
            if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                size = SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitlesScale * SubtitleStyleHelper.getSizeMultiplier(this);
            } else {
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                float ratio = ((float)metrics.heightPixels / (float)metrics.widthPixels);
                if (ratio < 1)
                    ratio = 1 / ratio;
                size = SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitlesScale / ratio * SubtitleStyleHelper.getSizeMultiplier(this);
            }

            subtitleView.setFractionalTextSize(size);
        }
    }

    void updateSubtitleViewMargin() {
        if (player == null) {
            return;
        }

        updateSubtitleViewMargin(player.getVideoFormat());
    }

    // Set margins to fix PGS aspect as subtitle view is outside of content frame
    void updateSubtitleViewMargin(Format format) {
        if (format == null) {
            return;
        }

        final Rational aspectVideo = Utils.getRational(format);
        final DisplayMetrics metrics = getResources().getDisplayMetrics();
        final Rational aspectDisplay = new Rational(metrics.widthPixels, metrics.heightPixels);

        int marginHorizontal = 0;
        int marginVertical = 0;

        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            if (aspectDisplay.floatValue() > aspectVideo.floatValue()) {
                // Left & right bars
                int videoWidth = metrics.heightPixels / aspectVideo.getDenominator() * aspectVideo.getNumerator();
                marginHorizontal = (metrics.widthPixels - videoWidth) / 2;
            }
        }

        Utils.setViewParams(playerView.getSubtitleView(), 0, 0, 0, 0,
                marginHorizontal, marginVertical, marginHorizontal, marginVertical);
    }

    void setSubtitleTextSizePiP() {
        final SubtitleView subtitleView = playerView.getSubtitleView();
        if (subtitleView != null)
            subtitleView.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 2);
    }

    @TargetApi(26)
    boolean updatePictureInPictureActions(final int iconId, final int resTitle, final int controlType, final int requestCode) {
        try {
            final ArrayList<RemoteAction> actions = new ArrayList<>();
            final PendingIntent intent = PendingIntent.getBroadcast(PlayerActivity.this, requestCode,
                    new Intent(ACTION_MEDIA_CONTROL).putExtra(EXTRA_CONTROL_TYPE, controlType), PendingIntent.FLAG_IMMUTABLE);
            final Icon icon = Icon.createWithResource(PlayerActivity.this, iconId);
            final String title = getString(resTitle);
            actions.add(new RemoteAction(icon, title, title, intent));
            ((PictureInPictureParams.Builder) mPictureInPictureParamsBuilder).setActions(actions);
            setPictureInPictureParams(((PictureInPictureParams.Builder) mPictureInPictureParamsBuilder).build());
            return true;
        } catch (IllegalStateException e) {
            // On Samsung devices with Talkback active:
            // Caused by: java.lang.IllegalStateException: setPictureInPictureParams: Device doesn't support picture-in-picture mode.
            e.printStackTrace();
        }
        return false;
    }

    @RequiresApi(api = Build.VERSION_CODES.N)
    private boolean isInPip() {
        if (!Utils.isPiPSupported(this))
            return false;
        return isInPictureInPictureMode();
    }

    @RequiresApi(api = Build.VERSION_CODES.N)
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if (!isInPip()) {
            setSubtitleTextSize(newConfig.orientation);
        }
        updateSubtitleViewMargin();

        updateButtonRotation();
    }

    void showError(ExoPlaybackException error) {
        final String errorGeneral = error.getLocalizedMessage();
        String errorDetailed;

        switch (error.type) {
            case ExoPlaybackException.TYPE_SOURCE:
                errorDetailed = error.getSourceException().getLocalizedMessage();
                break;
            case ExoPlaybackException.TYPE_RENDERER:
                errorDetailed = error.getRendererException().getLocalizedMessage();
                break;
            case ExoPlaybackException.TYPE_UNEXPECTED:
                errorDetailed = error.getUnexpectedException().getLocalizedMessage();
                break;
            case ExoPlaybackException.TYPE_REMOTE:
            default:
                errorDetailed = errorGeneral;
                break;
        }

        showSnack(errorGeneral, errorDetailed);
    }

    void showSnack(final String textPrimary, final String textSecondary) {
        snackbar = Snackbar.make(coordinatorLayout, textPrimary, Snackbar.LENGTH_LONG);
        if (textSecondary != null) {
            snackbar.setAction(R.string.error_details, v -> {
                final AlertDialog.Builder builder = new AlertDialog.Builder(PlayerActivity.this);
                builder.setMessage(textSecondary);
                builder.setPositiveButton(android.R.string.ok, (dialogInterface, i) -> dialogInterface.dismiss());
                final AlertDialog dialog = builder.create();
                dialog.show();
            });
        }
        snackbar.setAnchorView(R.id.exo_bottom_bar);
        snackbar.show();
    }

    void reportScrubbing(long position) {
        final long diff = position - scrubbingStart;
        if (Math.abs(diff) > 1000) {
            scrubbingNoticeable = true;
        }
        if (scrubbingNoticeable) {
            playerView.clearIcon();
            playerView.setCustomErrorMessage(Utils.formatMilisSign(diff));
        }
        if (frameRendered) {
            frameRendered = false;
            if (player != null) {
                player.seekTo(position);
            }
        }
    }

    void updateSubtitleStyle(final Context context) {
        final CaptioningManager captioningManager = (CaptioningManager) getSystemService(Context.CAPTIONING_SERVICE);
        final SubtitleView subtitleView = playerView.getSubtitleView();
        final boolean isTablet = Utils.isTablet(context);
        subtitlesScale = SubtitleUtils.normalizeFontScale(captioningManager.getFontScale(), isTvBox || isTablet);
        if (subtitleView != null) {
            SubtitleStyleHelper.applyStyle(context, subtitleView, mPrefs);
        }
        setSubtitleTextSize();
    }

    void searchSubtitles() {
        if (mPrefs.mediaUri == null)
            return;

        if (Utils.isSupportedNetworkUri(mPrefs.mediaUri) && Utils.isProgressiveContainerUri(mPrefs.mediaUri)) {
            SubtitleUtils.clearCache(this);
            if (SubtitleFinder.isUriCompatible(mPrefs.mediaUri)) {
                subtitleFinder = new SubtitleFinder(PlayerActivity.this, mPrefs.mediaUri);
                subtitleFinder.start();
            }
            return;
        }

        if (mPrefs.scopeUri != null || isTvBox) {
            DocumentFile video = null;
            File videoRaw = null;
            final String scheme = mPrefs.mediaUri.getScheme();

            if (mPrefs.scopeUri != null) {
                if ("com.android.externalstorage.documents".equals(mPrefs.mediaUri.getHost()) ||
                        "org.courville.nova.provider".equals(mPrefs.mediaUri.getHost())) {
                    // Fast search based on path in uri
                    video = SubtitleUtils.findUriInScope(this, mPrefs.scopeUri, mPrefs.mediaUri);
                } else {
                    // Slow search based on matching metadata, no path in uri
                    // Provider "com.android.providers.media.documents" when using "Videos" tab in file picker
                    DocumentFile fileScope = DocumentFile.fromTreeUri(this, mPrefs.scopeUri);
                    DocumentFile fileMedia = DocumentFile.fromSingleUri(this, mPrefs.mediaUri);
                    video = SubtitleUtils.findDocInScope(fileScope, fileMedia);
                }
            } else if (ContentResolver.SCHEME_FILE.equals(scheme)) {
                videoRaw = new File(mPrefs.mediaUri.getSchemeSpecificPart());
                video = DocumentFile.fromFile(videoRaw);
            }

            if (video != null) {
                DocumentFile subtitle = null;
                if (mPrefs.scopeUri != null) {
                    subtitle = SubtitleUtils.findSubtitle(video);
                } else if (ContentResolver.SCHEME_FILE.equals(scheme)) {
                    File parentRaw = videoRaw.getParentFile();
                    DocumentFile dir = DocumentFile.fromFile(parentRaw);
                    subtitle = SubtitleUtils.findSubtitle(video, dir);
                }

                if (subtitle != null) {
                    handleSubtitles(subtitle.getUri());
                }
            }
        }
    }

    Uri findNext() {
        // TODO: Unify with searchSubtitles()
        if (mPrefs.scopeUri != null || isTvBox) {
            DocumentFile video = null;
            File videoRaw = null;

            if (!isTvBox && mPrefs.scopeUri != null) {
                if ("com.android.externalstorage.documents".equals(mPrefs.mediaUri.getHost())) {
                    // Fast search based on path in uri
                    video = SubtitleUtils.findUriInScope(this, mPrefs.scopeUri, mPrefs.mediaUri);
                } else {
                    // Slow search based on matching metadata, no path in uri
                    // Provider "com.android.providers.media.documents" when using "Videos" tab in file picker
                    DocumentFile fileScope = DocumentFile.fromTreeUri(this, mPrefs.scopeUri);
                    DocumentFile fileMedia = DocumentFile.fromSingleUri(this, mPrefs.mediaUri);
                    video = SubtitleUtils.findDocInScope(fileScope, fileMedia);
                }
            } else if (isTvBox) {
                videoRaw = new File(mPrefs.mediaUri.getSchemeSpecificPart());
                video = DocumentFile.fromFile(videoRaw);
            }

            if (video != null) {
                DocumentFile next;
                if (!isTvBox) {
                    next = SubtitleUtils.findNext(video);
                } else {
                    File parentRaw = videoRaw.getParentFile();
                    DocumentFile dir = DocumentFile.fromFile(parentRaw);
                    next = SubtitleUtils.findNext(video, dir);
                }
                if (next != null) {
                    return next.getUri();
                }
            }
        }
        return null;
    }

    void askForScope(boolean loadSubtitlesOnCancel, boolean skipToNextOnCancel) {
        final AlertDialog.Builder builder = new AlertDialog.Builder(PlayerActivity.this);
        builder.setMessage(String.format(getString(R.string.request_scope), getString(R.string.app_name)));
        builder.setPositiveButton(android.R.string.ok, (dialogInterface, i) -> requestDirectoryAccess()
        );
        builder.setNegativeButton(android.R.string.cancel, (dialog, which) -> {
            mPrefs.markScopeAsked();
            if (loadSubtitlesOnCancel) {
                loadSubtitleFile(mPrefs.mediaUri);
            }
            if (skipToNextOnCancel) {
                nextUri = findNext();
                if (nextUri != null) {
                    skipToNext();
                }
            }
        });
        final AlertDialog dialog = builder.create();
        dialog.show();
    }

    void resetHideCallbacks() {
        if (haveMedia && player != null && player.isPlaying()) {
            // Keep controller UI visible - alternative to resetHideCallbacks()
            playerView.setControllerShowTimeoutMs(PlayerActivity.CONTROLLER_TIMEOUT);
        }
    }

    private void updateLoading(final boolean enableLoading) {
        if (enableLoading) {
            exoPlayPause.setVisibility(View.GONE);
            loadingProgressBar.setVisibility(View.VISIBLE);
        } else {
            loadingProgressBar.setVisibility(View.GONE);
            exoPlayPause.setVisibility(View.VISIBLE);
            if (focusPlay) {
                focusPlay = false;
                exoPlayPause.requestFocus();
            }
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    protected void onUserLeaveHint() {
        if (mPrefs!= null && mPrefs.autoPiP && player != null && player.isPlaying() && Utils.isPiPSupported(this))
            enterPiP();
        else
            super.onUserLeaveHint();
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private void enterPiP() {
        final AppOpsManager appOpsManager = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
        if (AppOpsManager.MODE_ALLOWED != appOpsManager.checkOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, android.os.Process.myUid(), getPackageName())) {
            final Intent intent = new Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", Uri.fromParts("package", getPackageName(), null));
            if (intent.resolveActivity(getPackageManager()) != null) {
                startActivity(intent);
            }
            return;
        }

        if (player == null) {
            return;
        }

        playerView.setControllerAutoShow(false);
        playerView.hideController();

        final Format format = player.getVideoFormat();

        if (format != null) {
            // https://github.com/google/ExoPlayer/issues/8611
            // TODO: Test/disable on Android 11+
            final View videoSurfaceView = playerView.getVideoSurfaceView();
            if (videoSurfaceView instanceof SurfaceView) {
                ((SurfaceView)videoSurfaceView).getHolder().setFixedSize(format.width, format.height);
            }

            Rational rational = Utils.getRational(format);
            if (Build.VERSION.SDK_INT >= 33 &&
                    getPackageManager().hasSystemFeature(FEATURE_EXPANDED_PICTURE_IN_PICTURE) &&
                    (rational.floatValue() > rationalLimitWide.floatValue() || rational.floatValue() < rationalLimitTall.floatValue())) {
                ((PictureInPictureParams.Builder)mPictureInPictureParamsBuilder).setExpandedAspectRatio(rational);
            }
            if (rational.floatValue() > rationalLimitWide.floatValue())
                rational = rationalLimitWide;
            else if (rational.floatValue() < rationalLimitTall.floatValue())
                rational = rationalLimitTall;

            ((PictureInPictureParams.Builder)mPictureInPictureParamsBuilder).setAspectRatio(rational);
        }
        enterPictureInPictureMode(((PictureInPictureParams.Builder)mPictureInPictureParamsBuilder).build());
    }

    void setEndControlsVisible(boolean visible) {
        final int deleteVisible = (visible && haveMedia && Utils.isDeletable(this, mPrefs.mediaUri)) ? View.VISIBLE : View.INVISIBLE;
        final int nextVisible = (visible && haveMedia && (nextUri != null || (mPrefs.askScope && !isTvBox))) ? View.VISIBLE : View.INVISIBLE;
        findViewById(R.id.delete).setVisibility(deleteVisible);
        findViewById(R.id.next).setVisibility(nextVisible);
    }

    void askDeleteMedia() {
        final AlertDialog.Builder builder = new AlertDialog.Builder(PlayerActivity.this);
        builder.setMessage(getString(R.string.delete_query));
        builder.setPositiveButton(R.string.delete_confirmation, (dialogInterface, i) -> {
            releasePlayer();
            deleteMedia();
            if (nextUri == null) {
                haveMedia = false;
                setEndControlsVisible(false);
                playerView.setControllerShowTimeoutMs(-1);
            } else {
                skipToNext();
            }
        });
        builder.setNegativeButton(android.R.string.cancel, (dialog, which) -> {});
        final AlertDialog dialog = builder.create();
        dialog.show();
    }

    void deleteMedia() {
        try {
            if (ContentResolver.SCHEME_CONTENT.equals(mPrefs.mediaUri.getScheme())) {
                DocumentsContract.deleteDocument(getContentResolver(), mPrefs.mediaUri);
            } else if (ContentResolver.SCHEME_FILE.equals(mPrefs.mediaUri.getScheme())) {
                final File file = new File(mPrefs.mediaUri.getSchemeSpecificPart());
                if (file.canWrite()) {
                    file.delete();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void dispatchPlayPause() {
        if (player == null)
            return;

        @Player.State int state = player.getPlaybackState();
        if (state == Player.STATE_IDLE || state == Player.STATE_ENDED || !player.getPlayWhenReady()) {
            shortControllerTimeout = true;
            androidx.media3.common.util.Util.handlePlayButtonAction(player);
        } else {
            androidx.media3.common.util.Util.handlePauseButtonAction(player);
        }
    }

    void skipToNext() {
        if (nextUri != null) {
            releasePlayer();
            mPrefs.updateMedia(this, nextUri, null);
            searchSubtitles();
            initializePlayer();
        }
    }

    void notifyAudioSessionUpdate(final boolean active) {
        final Intent intent = new Intent(active ? AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
                : AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        intent.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.getAudioSessionId());
        intent.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, getPackageName());
        if (active) {
            intent.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MOVIE);
        }
        try {
            sendBroadcast(intent);
        } catch (SecurityException e) {
            e.printStackTrace();
        }
    }

    void updateButtons(final boolean enable) {
        if (buttonPiP != null) {
            Utils.setButtonEnabled(this, buttonPiP, enable);
        }
        Utils.setButtonEnabled(this, buttonAspectRatio, enable);
        if (isTvBox) {
            Utils.setButtonEnabled(this, exoSettings, true);
        } else {
            Utils.setButtonEnabled(this, exoSettings, enable);
        }
    }

    private float getNaturalVideoAspectRatio() {
        if (player != null) {
            androidx.media3.common.VideoSize vs = player.getVideoSize();
            if (vs != null && vs.width > 0 && vs.height > 0) {
                float pwh = vs.pixelWidthHeightRatio > 0f ? vs.pixelWidthHeightRatio : 1.0f;
                return (vs.width * pwh) / (float) vs.height;
            }
        }
        return 0f;
    }

    private void restoreNaturalAspectRatio() {
        AspectRatioFrameLayout contentFrame = playerView.findViewById(R.id.exo_content_frame);
        float natural = getNaturalVideoAspectRatio();
        if (contentFrame != null && natural > 0f) {
            contentFrame.setAspectRatio(natural);
        }
    }

    private float getFitScaleForZoom() {
        float videoRatio = getNaturalVideoAspectRatio();
        int vw = playerView.getWidth();
        int vh = playerView.getHeight();
        if (videoRatio <= 0f || vw <= 0 || vh <= 0) {
            float fallback = playerView.getScaleFit();
            return fallback > 0.1f ? fallback : 1.0f;
        }
        float screenRatio = (float) vw / (float) vh;
        float ratio = Math.min(screenRatio / videoRatio, videoRatio / screenRatio);
        return Math.max(0.25f, Math.min(1.0f, ratio));
    }

    private void applyAspectRatioMode(int mode) {
        AspectRatioFrameLayout contentFrame = playerView.findViewById(R.id.exo_content_frame);
        switch (mode) {
            case 0: // Fit
                isScaling = false;
                manualZoomScale = 1.0f;
                restoreNaturalAspectRatio();
                playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
                playerView.setScale(1.f);
                Utils.showText(playerView, "Aspect: Fit");
                break;
            case 1: // Crop
                isScaling = false;
                manualZoomScale = 1.0f;
                restoreNaturalAspectRatio();
                playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
                playerView.setScale(1.f);
                Utils.showText(playerView, "Aspect: Crop");
                break;
            case 2: // Fill (Stretch)
                isScaling = false;
                manualZoomScale = 1.0f;
                restoreNaturalAspectRatio();
                playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL);
                playerView.setScale(1.f);
                Utils.showText(playerView, "Aspect: Fill");
                break;
            case 3: // 16:9
                isScaling = false;
                manualZoomScale = 1.0f;
                if (contentFrame != null) contentFrame.setAspectRatio(16f / 9f);
                playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
                playerView.setScale(1.f);
                Utils.showText(playerView, "Aspect: 16:9");
                break;
            case 4: // 4:3
                isScaling = false;
                manualZoomScale = 1.0f;
                if (contentFrame != null) contentFrame.setAspectRatio(4f / 3f);
                playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
                playerView.setScale(1.f);
                Utils.showText(playerView, "Aspect: 4:3");
                break;
            case 5: // Manual Zoom
                scaleStart(false);
                break;
        }
    }

    private void scaleStart(boolean fromLongPress) {
        isScaling = true;
        isScaleStarting = fromLongPress;
        manualZoomScale = 1.0f;
        restoreNaturalAspectRatio();
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        scaleFactor = getFitScaleForZoom() * manualZoomScale;
        playerView.setScale(scaleFactor);
        playerView.post(() -> {
            if (aspectModeIndex == 5) {
                scaleFactor = getFitScaleForZoom() * manualZoomScale;
                playerView.setScale(scaleFactor);
            }
        });
        playerView.removeCallbacks(playerView.textClearRunnable);
        playerView.clearIcon();
        playerView.setCustomErrorMessage("Zoom: 100%\n▲ +2%  ▼ -2%  •  OK: Lock  •  Back: Fit");
        playerView.hideController();
    }

    private void scale(boolean up) {
        manualZoomScale = Math.round((manualZoomScale + (up ? 0.02f : -0.02f)) * 100f) / 100f;
        manualZoomScale = Math.max(0.50f, Math.min(2.50f, manualZoomScale));
        scaleFactor = getFitScaleForZoom() * manualZoomScale;
        playerView.setScale(scaleFactor);
        int pct = Math.round(manualZoomScale * 100f);
        playerView.setCustomErrorMessage("Zoom: " + pct + "%\n▲ +2%  ▼ -2%  •  OK: Lock  •  Back: Fit");
    }

    private void scaleEnd() {
        isScaling = false;
        isScaleStarting = false;
        int pct = Math.round(manualZoomScale * 100f);
        playerView.setCustomErrorMessage("Zoom Locked: " + pct + "%");
        playerView.postDelayed(playerView.textClearRunnable, 1000);
        if (player != null && !player.isPlaying()) {
            playerView.showController();
        }
        updatebuttonAspectRatioIcon();
    }

    private void cancelZoomToFit() {
        isScaling = false;
        isScaleStarting = false;
        aspectModeIndex = 0;
        applyAspectRatioMode(0);
        updatebuttonAspectRatioIcon();
    }

    private void updatebuttonAspectRatioIcon() {
        if (aspectModeIndex != 0) {
            buttonAspectRatio.setImageResource(R.drawable.ic_fit_screen_24dp);
        } else {
            buttonAspectRatio.setImageResource(R.drawable.ic_aspect_ratio_24dp);
        }
    }

    private void updateButtonRotation() {
        boolean portrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        boolean auto = false;
        try {
            auto = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION) == 1;
        } catch (Settings.SettingNotFoundException e) {
            e.printStackTrace();
        }

        if (mPrefs.orientation == Utils.Orientation.VIDEO) {
            if (auto) {
                buttonRotation.setImageResource(R.drawable.ic_screen_lock_rotation_24dp);
            } else if (portrait) {
                buttonRotation.setImageResource(R.drawable.ic_screen_lock_portrait_24dp);
            } else {
                buttonRotation.setImageResource(R.drawable.ic_screen_lock_landscape_24dp);
            }
        } else {
            if (auto) {
                buttonRotation.setImageResource(R.drawable.ic_screen_rotation_24dp);
            } else if (portrait) {
                buttonRotation.setImageResource(R.drawable.ic_screen_portrait_24dp);
            } else {
                buttonRotation.setImageResource(R.drawable.ic_screen_landscape_24dp);
            }
        }
    }

    private void showAudioDelayDialog() {
        final long initialSubDelay = subtitleDelayMs;
        final float d = getResources().getDisplayMetrics().density;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));

        TextView audioStatus = new TextView(this);
        audioStatus.setTextSize(16);
        audioStatus.setTextColor(Color.WHITE);
        audioStatus.setTypeface(Typeface.DEFAULT_BOLD);
        audioStatus.setGravity(Gravity.CENTER);
        audioStatus.setText("Audio Delay: " + (audioDelayMs > 0 ? "+" : "") + audioDelayMs + " ms");
        layout.addView(audioStatus);

        LinearLayout audioRow = new LinearLayout(this);
        audioRow.setOrientation(LinearLayout.HORIZONTAL);
        audioRow.setGravity(Gravity.CENTER);
        audioRow.setPadding(0, (int) (10 * d), 0, (int) (20 * d));

        TextView aMinus = makeSoundChip("-50 ms", d);
        aMinus.setOnClickListener(v -> {
            audioDelayMs -= 50;
            audioStatus.setText("Audio Delay: " + (audioDelayMs > 0 ? "+" : "") + audioDelayMs + " ms");
            saveVideoSyncDelays();
        });

        TextView aReset = makeSoundChip("Reset", d);
        aReset.setOnClickListener(v -> {
            audioDelayMs = 0;
            audioStatus.setText("Audio Delay: 0 ms");
            saveVideoSyncDelays();
        });

        TextView aPlus = makeSoundChip("+50 ms", d);
        aPlus.setOnClickListener(v -> {
            audioDelayMs += 50;
            audioStatus.setText("Audio Delay: " + (audioDelayMs > 0 ? "+" : "") + audioDelayMs + " ms");
            saveVideoSyncDelays();
        });

        audioRow.addView(aMinus);
        audioRow.addView(aReset);
        audioRow.addView(aPlus);
        layout.addView(audioRow);

        TextView subStatus = new TextView(this);
        subStatus.setTextSize(16);
        subStatus.setTextColor(Color.WHITE);
        subStatus.setTypeface(Typeface.DEFAULT_BOLD);
        subStatus.setGravity(Gravity.CENTER);
        subStatus.setText("Subtitle Delay: " + (subtitleDelayMs > 0 ? "+" : "") + subtitleDelayMs + " ms");
        layout.addView(subStatus);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.CENTER);
        subRow.setPadding(0, (int) (10 * d), 0, 0);

        TextView sMinus = makeSoundChip("-100 ms", d);
        sMinus.setOnClickListener(v -> {
            subtitleDelayMs -= 100;
            subStatus.setText("Subtitle Delay: " + (subtitleDelayMs > 0 ? "+" : "") + subtitleDelayMs + " ms");
            saveVideoSyncDelays();
        });

        TextView sReset = makeSoundChip("Reset", d);
        sReset.setOnClickListener(v -> {
            subtitleDelayMs = 0;
            subStatus.setText("Subtitle Delay: 0 ms");
            saveVideoSyncDelays();
        });

        TextView sPlus = makeSoundChip("+100 ms", d);
        sPlus.setOnClickListener(v -> {
            subtitleDelayMs += 100;
            subStatus.setText("Subtitle Delay: " + (subtitleDelayMs > 0 ? "+" : "") + subtitleDelayMs + " ms");
            saveVideoSyncDelays();
        });

        subRow.addView(sMinus);
        subRow.addView(sReset);
        subRow.addView(sPlus);
        layout.addView(subRow);

        TvPlayerDrawer.showCustomView(this, "Audio & Subtitle Sync", layout, "Reset Both", () -> {
            audioDelayMs = 0;
            subtitleDelayMs = 0;
            audioStatus.setText("Audio Delay: 0 ms");
            subStatus.setText("Subtitle Delay: 0 ms");
            saveVideoSyncDelays();
        }, () -> {
            saveVideoSyncDelays();
            if (subtitleDelayMs != initialSubDelay && haveMedia && player != null) {
                saveVideoAudioPreference(true);
                final Uri keptExtAudio = externalAudioUri;
                final Uri keptExtSub = externalSubtitleUri;
                final long resumePos = player.getCurrentPosition();
                final boolean wasPlaying = player.isPlaying();
                suppressResumeDialogOnce = true;
                releasePlayer(true);
                if (keptExtAudio != null) {
                    externalAudioUri = keptExtAudio;
                    externalAudioForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                    selectExternalAudioPending = true;
                }
                if (keptExtSub != null) {
                    externalSubtitleUri = keptExtSub;
                    externalSubtitleForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                }
                initializePlayer();
                if (player != null) {
                    if (resumePos > 0) player.seekTo(resumePos);
                    if (wasPlaying) player.play();
                }
            }
        });
        aMinus.requestFocus();
    }

    private void showAudioOnlySyncDialog() {
        final float d = getResources().getDisplayMetrics().density;
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));

        TextView status = new TextView(this);
        status.setTextSize(18);
        status.setTextColor(Color.WHITE);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setGravity(Gravity.CENTER);
        status.setText("Audio Delay: " + (audioDelayMs > 0 ? "+" : "") + audioDelayMs + " ms");
        layout.addView(status);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);
        btnRow.setPadding(0, (int) (14 * d), 0, (int) (18 * d));

        TextView aMinus = makeSoundChip("-50 ms", d);
        aMinus.setOnClickListener(v -> {
            audioDelayMs -= 50;
            status.setText("Audio Delay: " + (audioDelayMs > 0 ? "+" : "") + audioDelayMs + " ms");
            saveScopedAudioDelay();
        });

        TextView aReset = makeSoundChip("Reset", d);
        aReset.setOnClickListener(v -> {
            audioDelayMs = 0;
            status.setText("Audio Delay: 0 ms");
            saveScopedAudioDelay();
        });

        TextView aPlus = makeSoundChip("+50 ms", d);
        aPlus.setOnClickListener(v -> {
            audioDelayMs += 50;
            status.setText("Audio Delay: " + (audioDelayMs > 0 ? "+" : "") + audioDelayMs + " ms");
            saveScopedAudioDelay();
        });

        btnRow.addView(aMinus);
        btnRow.addView(aReset);
        btnRow.addView(aPlus);
        layout.addView(btnRow);

        TextView scopeLabel = makeSoundLabel("Sync Scope", d);
        layout.addView(scopeLabel);

        LinearLayout scopeRow = new LinearLayout(this);
        scopeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnThisTrack = makeSoundChip("This Audio Track", d);
        TextView btnAllTracks = makeSoundChip("All Audio Tracks", d);

        Runnable refreshScope = () -> {
            btnThisTrack.setTextColor(!audioSyncAllTracks ? android.graphics.Color.parseColor("#00E5FF") : Color.WHITE);
            btnThisTrack.setTypeface(!audioSyncAllTracks ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            btnAllTracks.setTextColor(audioSyncAllTracks ? android.graphics.Color.parseColor("#00E5FF") : Color.WHITE);
            btnAllTracks.setTypeface(audioSyncAllTracks ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        };
        btnThisTrack.setOnClickListener(v -> {
            audioSyncAllTracks = false;
            saveScopedAudioDelay();
            refreshScope.run();
        });
        btnAllTracks.setOnClickListener(v -> {
            audioSyncAllTracks = true;
            saveScopedAudioDelay();
            refreshScope.run();
        });
        refreshScope.run();
        scopeRow.addView(btnThisTrack);
        scopeRow.addView(btnAllTracks);
        layout.addView(scopeRow);

        TvPlayerDrawer.showCustomView(this, "Audio Sync", layout, "Reset Audio Delay", () -> {
            audioDelayMs = 0;
            status.setText("Audio Delay: 0 ms");
            saveScopedAudioDelay();
        }, this::saveScopedAudioDelay);
        aMinus.requestFocus();
    }

    private void showSubtitleOnlySyncDialog() {
        final long initialSubDelay = subtitleDelayMs;
        final float d = getResources().getDisplayMetrics().density;
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));

        TextView status = new TextView(this);
        status.setTextSize(18);
        status.setTextColor(Color.WHITE);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setGravity(Gravity.CENTER);
        status.setText("Subtitle Delay: " + (subtitleDelayMs > 0 ? "+" : "") + subtitleDelayMs + " ms");
        layout.addView(status);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);
        btnRow.setPadding(0, (int) (14 * d), 0, (int) (18 * d));

        TextView sMinus = makeSoundChip("-100 ms", d);
        sMinus.setOnClickListener(v -> {
            subtitleDelayMs -= 100;
            status.setText("Subtitle Delay: " + (subtitleDelayMs > 0 ? "+" : "") + subtitleDelayMs + " ms");
            saveScopedSubDelay();
        });

        TextView sReset = makeSoundChip("Reset", d);
        sReset.setOnClickListener(v -> {
            subtitleDelayMs = 0;
            status.setText("Subtitle Delay: 0 ms");
            saveScopedSubDelay();
        });

        TextView sPlus = makeSoundChip("+100 ms", d);
        sPlus.setOnClickListener(v -> {
            subtitleDelayMs += 100;
            status.setText("Subtitle Delay: " + (subtitleDelayMs > 0 ? "+" : "") + subtitleDelayMs + " ms");
            saveScopedSubDelay();
        });

        btnRow.addView(sMinus);
        btnRow.addView(sReset);
        btnRow.addView(sPlus);
        layout.addView(btnRow);

        TextView scopeLabel = makeSoundLabel("Sync Scope", d);
        layout.addView(scopeLabel);

        LinearLayout scopeRow = new LinearLayout(this);
        scopeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnThisTrack = makeSoundChip("This Subtitle Track", d);
        TextView btnAllTracks = makeSoundChip("All Subtitle Tracks", d);

        Runnable refreshScope = () -> {
            btnThisTrack.setTextColor(!subSyncAllTracks ? android.graphics.Color.parseColor("#00E5FF") : Color.WHITE);
            btnThisTrack.setTypeface(!subSyncAllTracks ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            btnAllTracks.setTextColor(subSyncAllTracks ? android.graphics.Color.parseColor("#00E5FF") : Color.WHITE);
            btnAllTracks.setTypeface(subSyncAllTracks ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        };
        btnThisTrack.setOnClickListener(v -> {
            subSyncAllTracks = false;
            saveScopedSubDelay();
            refreshScope.run();
        });
        btnAllTracks.setOnClickListener(v -> {
            subSyncAllTracks = true;
            saveScopedSubDelay();
            refreshScope.run();
        });
        refreshScope.run();
        scopeRow.addView(btnThisTrack);
        scopeRow.addView(btnAllTracks);
        layout.addView(scopeRow);

        TvPlayerDrawer.showCustomView(this, "Subtitle Sync", layout, "Reset Subtitle Delay", () -> {
            subtitleDelayMs = 0;
            status.setText("Subtitle Delay: 0 ms");
            saveScopedSubDelay();
        }, () -> {
            saveScopedSubDelay();
            if (subtitleDelayMs != initialSubDelay && haveMedia && player != null) {
                saveVideoAudioPreference(true);
                final Uri keptExtAudio = externalAudioUri;
                final Uri keptExtSub = externalSubtitleUri;
                final long resumePos = player.getCurrentPosition();
                final boolean wasPlaying = player.isPlaying();
                suppressResumeDialogOnce = true;
                releasePlayer(true);
                if (keptExtAudio != null) {
                    externalAudioUri = keptExtAudio;
                    externalAudioForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                    selectExternalAudioPending = true;
                }
                if (keptExtSub != null) {
                    externalSubtitleUri = keptExtSub;
                    externalSubtitleForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                }
                initializePlayer();
                if (player != null) {
                    if (resumePos > 0) player.seekTo(resumePos);
                    if (wasPlaying) player.play();
                }
            }
        });
        sMinus.requestFocus();
    }
    
    private boolean isAudioUri(Uri uri) {
        if (uri == null || uri.getPath() == null) return false;
        String p = uri.getPath().toLowerCase();
        return p.endsWith(".flac") || p.endsWith(".mp3") || p.endsWith(".m4a")
                || p.endsWith(".wav") || p.endsWith(".ogg") || p.endsWith(".opus") || p.endsWith(".aac");
    }

    private String formatTime(long ms) {
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%02d:%02d", m, s);
    }

    private void checkChapterSkip() {
        if (player == null || !player.isPlaying() || activeChapters.isEmpty() || btnSkipChapter == null) return;
        long pos = player.getCurrentPosition();

        // Guard: skip embedded MKV chapter button if liveSkipSegments covers this window
        if ((btnSkipSegment != null && btnSkipSegment.getVisibility() == View.VISIBLE)) {
            btnSkipChapter.setVisibility(View.GONE);
            return;
        }
        for (IntroSkipHelper.SkipSegment seg : liveSkipSegments) {
            if (Math.abs(pos - seg.startMs) <= 15000 || (pos >= seg.startMs && pos <= seg.endMs)) {
                btnSkipChapter.setVisibility(View.GONE);
                return;
            }
        }

        int idx = ChapterHelper.findChapterIndex(activeChapters, pos);
        if (idx < 0 || idx == lastShownSkipChapterIndex) return;

        lastShownSkipChapterIndex = idx;
        boolean isLast = (idx == activeChapters.size() - 1);

        // If user just skipped directly into the last chapter, offer "Go Back" for 2 seconds
        if (isLast && preSkipPositionMs >= 0) {
            final long returnPos = preSkipPositionMs;
            preSkipPositionMs = -1;
            btnSkipChapter.showWithCountdown("↩ Go Back", 2000L, () -> btnSkipChapter.hideAndReset());
            btnSkipChapter.setVisibility(View.VISIBLE);
            btnSkipChapter.bringToFront();
            btnSkipChapter.requestFocus();
            btnSkipChapter.setOnClickListener(v -> {
                skipHandler.removeCallbacks(hideSkipRunnable);
                btnSkipChapter.setVisibility(View.GONE);
                lastShownSkipChapterIndex = -1;
                player.seekTo(returnPos);
            });
            skipHandler.removeCallbacks(hideSkipRunnable);
            skipHandler.postDelayed(hideSkipRunnable, 2000);
            return;
        }

        long showMs = ChapterHelper.getSkipShowDurationMs(idx, activeChapters.size());
        if (showMs <= 0) {
            skipHandler.removeCallbacks(hideSkipRunnable);
            btnSkipChapter.setVisibility(View.GONE);
            return;
        }

        if (pos - activeChapters.get(idx).startMs > 15000) return;

        ChapterHelper.ChapterItem ch = activeChapters.get(idx);
        String label = isLast && player.hasNextMediaItem() ? "Next Episode" : "Skip " + ch.title;

        btnSkipChapter.showWithCountdown(label, 4000L, () -> btnSkipChapter.hideAndReset());
        btnSkipChapter.setVisibility(View.VISIBLE);
        btnSkipChapter.bringToFront();
        btnSkipChapter.requestFocus();
        btnSkipChapter.setOnClickListener(v -> {
            skipHandler.removeCallbacks(hideSkipRunnable);
            btnSkipChapter.setVisibility(View.GONE);
            if (isLast && player.hasNextMediaItem()) {
                player.seekToNextMediaItem();
            } else {
                preSkipPositionMs = player.getCurrentPosition();
                long target = ChapterHelper.getSkipTargetMs(activeChapters, idx, player.getDuration());
                player.seekTo(target);
            }
        });

        skipHandler.removeCallbacks(hideSkipRunnable);
        skipHandler.postDelayed(hideSkipRunnable, showMs);
    }

    private void showChaptersDialog() {
        if (activeChapters.isEmpty()) {
            android.widget.Toast.makeText(this, "No chapters found in this file", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        long curPos = player != null ? player.getCurrentPosition() : -1L;
        java.util.List<TvPlayerDrawer.RowItem> rows = new java.util.ArrayList<>();
        for (int i = 0; i < activeChapters.size(); i++) {
            ChapterHelper.ChapterItem c = activeChapters.get(i);
            long nextStart = (i + 1 < activeChapters.size()) ? activeChapters.get(i + 1).startMs : Long.MAX_VALUE;
            boolean isCurrent = curPos >= c.startMs && curPos < nextStart;
            rows.add(new TvPlayerDrawer.RowItem(c.title, formatTime(c.startMs), isCurrent, () -> {
                if (player != null) player.seekTo(c.startMs);
            }));
        }
        TvPlayerDrawer.show(this, "Chapters", rows);
    }
    
    private void showSubtitleSourceDialog() {
        String secLang = SubtitleOnlineHelper.getSecondaryLangName(this);
        java.util.List<TvPlayerDrawer.RowItem> rows = new java.util.ArrayList<>();
        rows.add(new TvPlayerDrawer.RowItem(
                "Search Online — OpenSubtitles",
                "No API key required",
                false,
                () -> showOnlineSubSearchDialog(false)));
        rows.add(new TvPlayerDrawer.RowItem(
                "Search Online — SubDL",
                "Requires SubDL API key",
                false,
                () -> showOnlineSubSearchDialog(true)));
        rows.add(new TvPlayerDrawer.RowItem(
                "Secondary Language",
                secLang,
                false,
                this::showSecondaryLangDialog));
        rows.add(new TvPlayerDrawer.RowItem(
                "Set SubDL API Key",
                SubtitleOnlineHelper.getApiKey(this).isEmpty() ? "Not set" : "API key saved",
                false,
                this::showSubdlKeyDialog));
        TvPlayerDrawer.show(this, "Online Subtitle Search", rows);
    }
    
    private void showDefaultLanguagesDialog() {
        java.util.List<TvPlayerDrawer.RowItem> rows = new java.util.ArrayList<>();
        rows.add(new TvPlayerDrawer.RowItem("1st Audio Language",
                TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getAudio1(this)], false,
                () -> showLangPickerDrawer("1st Audio Language", 0)));
        rows.add(new TvPlayerDrawer.RowItem("2nd Audio Language",
                TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getAudio2(this)], false,
                () -> showLangPickerDrawer("2nd Audio Language", 1)));
        rows.add(new TvPlayerDrawer.RowItem("1st Subtitle Language",
                TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getSub1(this)], false,
                () -> showLangPickerDrawer("1st Subtitle Language", 2)));
        rows.add(new TvPlayerDrawer.RowItem("2nd Subtitle Language",
                TrackPrefHelper.LANG_LABELS[TrackPrefHelper.getSub2(this)], false,
                () -> showLangPickerDrawer("2nd Subtitle Language", 3)));
        rows.add(new TvPlayerDrawer.RowItem("Subtitle SDH Mode",
                TrackPrefHelper.SUB_SDH_MODES[TrackPrefHelper.getSdhMode(this)], false, () -> {
            java.util.List<TvPlayerDrawer.RowItem> sdhRows = new java.util.ArrayList<>();
            int curSdh = TrackPrefHelper.getSdhMode(this);
            for (int i = 0; i < TrackPrefHelper.SUB_SDH_MODES.length; i++) {
                final int idx = i;
                sdhRows.add(new TvPlayerDrawer.RowItem(TrackPrefHelper.SUB_SDH_MODES[i], null, i == curSdh, () -> {
                    TrackPrefHelper.setSdhMode(this, idx);
                    TrackPrefHelper.applyToPlayer(this, player);
                    showDefaultLanguagesDialog();
                }));
            }
            TvPlayerDrawer.show(this, "Subtitle SDH Mode", sdhRows);
        }));
        TvPlayerDrawer.show(this, "Default Languages", rows);
    }

    private void showLangPickerDrawer(String title, int slot) {
        int cur = slot == 0 ? TrackPrefHelper.getAudio1(this)
                : slot == 1 ? TrackPrefHelper.getAudio2(this)
                : slot == 2 ? TrackPrefHelper.getSub1(this)
                : TrackPrefHelper.getSub2(this);
        java.util.List<TvPlayerDrawer.RowItem> rows = new java.util.ArrayList<>();
        for (int i = 0; i < TrackPrefHelper.LANG_LABELS.length; i++) {
            final int idx = i;
            rows.add(new TvPlayerDrawer.RowItem(TrackPrefHelper.LANG_LABELS[i], null, i == cur, () -> {
                if (slot == 0) TrackPrefHelper.setAudio1(this, idx);
                else if (slot == 1) TrackPrefHelper.setAudio2(this, idx);
                else if (slot == 2) TrackPrefHelper.setSub1(this, idx);
                else TrackPrefHelper.setSub2(this, idx);
                TrackPrefHelper.applyToPlayer(this, player);
                showDefaultLanguagesDialog();
            }));
        }
        TvPlayerDrawer.show(this, title, rows);
    }
    
    private void showSecondaryLangDialog() {
        int current = SubtitleOnlineHelper.getSecondaryLangIndex(this);
        new android.app.AlertDialog.Builder(this)
                .setTitle("Secondary Subtitle Language (Default: English)")
                .setSingleChoiceItems(SubtitleOnlineHelper.LANG_NAMES, current, (d, which) -> {
                    SubtitleOnlineHelper.saveSecondaryLangIndex(this, which);
                    android.widget.Toast.makeText(this, "Secondary: " + SubtitleOnlineHelper.LANG_NAMES[which], android.widget.Toast.LENGTH_SHORT).show();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSubdlKeyDialog() {
        final float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("Paste SubDL API Key (subdl.com/panel/api)");
        et.setText(SubtitleOnlineHelper.getApiKey(this));
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(Color.parseColor("#80FFFFFF"));
        et.setBackgroundResource(R.drawable.tv_card_bg);
        et.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        et.setSingleLine(true);
        box.addView(et);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = (int) (16 * d);
        btnRow.setLayoutParams(rowLp);

        TextView btnCancel = makeSoundChip("Cancel", d);
        TextView btnSave = makeSoundChip("Save API Key", d);
        btnSave.setTextColor(android.graphics.Color.parseColor("#00E5FF"));
        btnRow.addView(btnCancel);
        btnRow.addView(btnSave);
        box.addView(btnRow);

        android.app.Dialog dlg = TvPlayerDrawer.showCenterModal(this, "SubDL API Key", box, 520);
        btnCancel.setOnClickListener(v -> dlg.dismiss());
        btnSave.setOnClickListener(v -> {
            SubtitleOnlineHelper.saveApiKey(this, et.getText().toString());
            dlg.dismiss();
            showSubtitleSourceDialog();
        });
        et.requestFocus();
    }

    private void showOnlineSubSearchDialog(boolean useSubdl) {
        String apiKey = SubtitleOnlineHelper.getApiKey(this);
        if (useSubdl && apiKey.isEmpty()) {
            android.widget.Toast.makeText(this, "SubDL needs an API key. Add it first.", android.widget.Toast.LENGTH_LONG).show();
            showSubdlKeyDialog();
            return;
        }

        final float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        android.widget.EditText et = new android.widget.EditText(this);
        String defaultTitle = getIntent() != null ? getIntent().getStringExtra(API_TITLE) : "";
        et.setText(SubtitleOnlineHelper.cleanQuery(defaultTitle));
        et.setHint("Movie or Series Name");
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(Color.parseColor("#80FFFFFF"));
        et.setBackgroundResource(R.drawable.tv_card_bg);
        et.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        et.setSingleLine(true);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        box.addView(et);

        String provider = useSubdl ? "SubDL" : "OpenSubtitles";
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = (int) (16 * d);
        btnRow.setLayoutParams(rowLp);

        TextView btnCancel = makeSoundChip("Cancel", d);
        TextView btnSearch = makeSoundChip("Search " + provider, d);
        btnSearch.setTextColor(android.graphics.Color.parseColor("#00E5FF"));
        btnRow.addView(btnCancel);
        btnRow.addView(btnSearch);
        box.addView(btnRow);

        android.app.Dialog searchDlg = TvPlayerDrawer.showCenterModal(this, "Search " + provider, box, 540);
        btnCancel.setOnClickListener(v -> searchDlg.dismiss());

        Runnable runSearch = () -> {
            String q = et.getText().toString().trim();
            if (q.isEmpty()) return;
            searchDlg.dismiss();
            android.widget.Toast.makeText(this, "Searching " + provider + "...", android.widget.Toast.LENGTH_SHORT).show();

            SubtitleOnlineHelper.SearchCallback cb = (results, err) -> {
                if (err != null || results.isEmpty()) {
                    android.widget.Toast.makeText(this, err != null ? "Error: " + err : "No subtitles found", android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                showOnlineSubResultsModal(provider, results);
            };

            if (useSubdl) {
                SubtitleOnlineHelper.searchSubdl(this, apiKey, q, cb);
            } else {
                SubtitleOnlineHelper.searchOpenSubtitles(this, q, cb);
            }
        };

        btnSearch.setOnClickListener(v -> runSearch.run());
        et.setOnEditorActionListener((v, actionId, event) -> {
            runSearch.run();
            return true;
        });
        et.requestFocus();
    }

    private void showOnlineSubResultsModal(String provider, java.util.List<SubtitleOnlineHelper.SubResult> results) {
        final float d = getResources().getDisplayMetrics().density;
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        final android.app.Dialog[] resDlg = new android.app.Dialog[1];
        View firstFocus = null;

        for (int i = 0; i < results.size(); i++) {
            final SubtitleOnlineHelper.SubResult item = results.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.tv_card_bg);
            row.setPadding((int) (14 * d), (int) (11 * d), (int) (14 * d), (int) (11 * d));
            row.setFocusable(true);
            row.setClickable(true);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = (int) (8 * d);
            row.setLayoutParams(rLp);

            // Full 2-line wrapped release title
            TextView tvTitle = new TextView(this);
            tvTitle.setText(item.title);
            tvTitle.setTextColor(Color.WHITE);
            tvTitle.setTextSize(14);
            tvTitle.setMaxLines(2);
            tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tLp.setMarginEnd((int) (12 * d));
            tvTitle.setLayoutParams(tLp);
            row.addView(tvTitle);

            // Format & Size pill (e.g. "ASS • 42 KB" or "SRT")
            String meta = extractSubFormatAndSize(item);
            if (!meta.isEmpty()) {
                TextView badge = new TextView(this);
                badge.setText(meta);
                badge.setTextColor(android.graphics.Color.parseColor("#00E5FF"));
                badge.setTextSize(11);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setBackgroundResource(R.drawable.tv_rail_bg);
                badge.setPadding((int) (10 * d), (int) (5 * d), (int) (10 * d), (int) (5 * d));
                row.addView(badge);
            }

            row.setOnClickListener(v -> {
                if (resDlg[0] != null) resDlg[0].dismiss();
                android.widget.Toast.makeText(this, "Downloading...", android.widget.Toast.LENGTH_SHORT).show();
                SubtitleOnlineHelper.downloadAndExtract(this, item, (file, dlErr) -> {
                    if (dlErr != null || file == null) {
                        android.widget.Toast.makeText(this, "Download failed: " + dlErr, android.widget.Toast.LENGTH_LONG).show();
                    } else {
                        attachExternalSubtitle(Uri.fromFile(file));
                    }
                });
            });

            list.addView(row);
            if (firstFocus == null) firstFocus = row;
        }

        resDlg[0] = TvPlayerDrawer.showCenterModal(
                this, "Select Subtitle — " + provider + " (" + results.size() + ")", list, 700);
        if (firstFocus != null) firstFocus.requestFocus();
    }

    private String extractSubFormatAndSize(SubtitleOnlineHelper.SubResult item) {
        String raw = (item.title != null ? item.title : "").toLowerCase(java.util.Locale.US);
        String fmt = "SRT";
        if (raw.contains(".ass") || raw.contains("[ass]") || raw.contains(" ass")) fmt = "ASS";
        else if (raw.contains(".ssa") || raw.contains("[ssa]") || raw.contains(" ssa")) fmt = "SSA";
        else if (raw.contains(".pgs") || raw.contains(".sup") || raw.contains("pgs")) fmt = "PGS";
        else if (raw.contains(".vtt") || raw.contains("vtt")) fmt = "VTT";
        else if (raw.contains(".sub") || raw.contains(".idx")) fmt = "SUB";
    
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)?\\s*(?:kb|mb|b))",
                java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);
        if (m.find()) {
            return fmt + " • " + m.group(1).toUpperCase(java.util.Locale.US);
        }
        return fmt;
    }
    
    private void attachExternalSubtitle(Uri subUri) {
        if (player == null || player.getCurrentMediaItem() == null) return;
        long pos = player.getCurrentPosition();
        String path = subUri.toString().toLowerCase();
        String mime = androidx.media3.common.MimeTypes.APPLICATION_SUBRIP;
        if (path.endsWith(".ass") || path.endsWith(".ssa")) mime = androidx.media3.common.MimeTypes.TEXT_SSA;
        else if (path.endsWith(".vtt")) mime = androidx.media3.common.MimeTypes.TEXT_VTT;

        MediaItem.SubtitleConfiguration subConfig = new MediaItem.SubtitleConfiguration.Builder(subUri)
                .setMimeType(mime)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build();
        MediaItem updated = player.getCurrentMediaItem().buildUpon()
                .setSubtitleConfigurations(java.util.Collections.singletonList(subConfig))
                .build();
        player.replaceMediaItem(player.getCurrentMediaItemIndex(), updated);
        player.seekTo(pos);
        android.widget.Toast.makeText(this, "Subtitle loaded", android.widget.Toast.LENGTH_SHORT).show();
    }
    
    private void applyPlaybackControlsPosition() {
        View centerControls = findViewById(androidx.media3.ui.R.id.exo_center_controls);
        View blControls = findViewById(R.id.bottom_left_controls);
        View exoTime = findViewById(androidx.media3.ui.R.id.exo_time);
        View exoProgress = findViewById(androidx.media3.ui.R.id.exo_progress);

        boolean bottomLeft = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean("controls_bottom_left", true);

        if (centerControls != null) {
            android.view.ViewGroup.LayoutParams rawLp = centerControls.getLayoutParams();
            if (rawLp instanceof android.widget.FrameLayout.LayoutParams) {
                android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) rawLp;
                lp.gravity = android.view.Gravity.CENTER;
                lp.setMargins(0, 0, 0, 0);
                centerControls.setLayoutParams(lp);
            }
            centerControls.setVisibility(bottomLeft ? View.GONE : View.VISIBLE);
            centerControls.setAlpha(bottomLeft ? 0f : 1f);
            centerControls.setScaleX(bottomLeft ? 0f : 1f);
            centerControls.setScaleY(bottomLeft ? 0f : 1f);
            centerControls.setEnabled(!bottomLeft);
            if (centerControls instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) centerControls).setDescendantFocusability(
                        bottomLeft ? android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS : android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
            }

            // Force center Prev/Next visible when Center mode is active
            View centerPrev = centerControls.findViewById(androidx.media3.ui.R.id.exo_prev);
            View centerNext = centerControls.findViewById(androidx.media3.ui.R.id.exo_next);
            if (!bottomLeft) {
                if (centerPrev != null) {
                    centerPrev.setVisibility(View.VISIBLE);
                    centerPrev.setOnClickListener(v -> {
                        if (player != null) {
                            if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem();
                            else player.seekTo(0);
                        }
                    });
                }
                if (centerNext != null) {
                    centerNext.setVisibility(View.VISIBLE);
                    centerNext.setOnClickListener(v -> {
                        if (player != null && player.hasNextMediaItem()) player.seekToNextMediaItem();
                    });
                }
            }
        }

        if (blControls != null) {
            blControls.setVisibility(bottomLeft ? View.VISIBLE : View.GONE);
        }
        if (exoTime != null) {
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) exoTime.getLayoutParams();
            float d = getResources().getDisplayMetrics().density;
            lp.setMarginStart(bottomLeft ? (int) (136 * d) : 0);
            exoTime.setLayoutParams(lp);
        }

        // Pressing DOWN from seek bar lands directly on Bottom-Left Play/Pause
        if (exoProgress != null) {
            exoProgress.setNextFocusDownId(bottomLeft ? R.id.btn_bl_play_pause : View.NO_ID);
        }

        View btnPrev = findViewById(R.id.btn_bl_prev);
        View btnNext = findViewById(R.id.btn_bl_next);
        android.widget.ImageButton btnPlayPause = findViewById(R.id.btn_bl_play_pause);

        if (btnPrev != null) {
            btnPrev.setClickable(true);
            btnPrev.setOnClickListener(v -> {
                if (player != null) {
                    if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem();
                    else player.seekTo(0);
                }
            });
        }
        if (btnNext != null) {
            btnNext.setClickable(true);
            btnNext.setOnClickListener(v -> {
                if (player != null && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem();
                }
            });
        }
        if (btnPlayPause != null) {
            btnPlayPause.setClickable(true);
            btnPlayPause.setImageResource(player != null && player.isPlaying()
                    ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
            btnPlayPause.setOnClickListener(v -> {
                if (player != null) {
                    if (player.isPlaying()) player.pause();
                    else player.play();
                }
            });
        }
    }
    
    public static void stopBackgroundAudio() {
        if (player != null) {
            try {
                player.stop();
                player.release();
            } catch (Exception ignored) {}
            player = null;
        }
    }

    public static boolean isBackgroundAudioPlaying() {
        if (player == null || !player.isPlaying()) return false;
        Uri uri = getBackgroundAudioUri();
        if (uri == null) return false;
        String check = uri.toString().toLowerCase(java.util.Locale.US);
        int q = check.indexOf('?');
        if (q >= 0) check = check.substring(0, q);
        if (hasAudioExt(check)) return true;
        if (player.getCurrentMediaItem() != null
                && player.getCurrentMediaItem().mediaMetadata != null
                && player.getCurrentMediaItem().mediaMetadata.title != null) {
            String title = player.getCurrentMediaItem().mediaMetadata.title.toString().toLowerCase(java.util.Locale.US);
            if (hasAudioExt(title)) return true;
        }
        return false;
    }

    private static boolean hasAudioExt(String s) {
        return s.endsWith(".mp3") || s.endsWith(".flac") || s.endsWith(".m4a")
                || s.endsWith(".aac") || s.endsWith(".wav") || s.endsWith(".ogg")
                || s.endsWith(".opus") || s.endsWith(".alac") || s.endsWith(".wma");
    }

    public static Uri getBackgroundAudioUri() {
        if (player != null && player.getCurrentMediaItem() != null
                && player.getCurrentMediaItem().localConfiguration != null) {
            return player.getCurrentMediaItem().localConfiguration.uri;
        }
        return null;
    }


    private Uri getActiveMediaUri() {
        if (player != null && player.getCurrentMediaItem() != null
                && player.getCurrentMediaItem().localConfiguration != null
                && player.getCurrentMediaItem().localConfiguration.uri != null) {
            return player.getCurrentMediaItem().localConfiguration.uri;
        }
        if (mPrefs != null && mPrefs.mediaUri != null) {
            return mPrefs.mediaUri;
        }
        return getIntent() != null ? getIntent().getData() : null;
    }

    private boolean isCurrentAudioTrackPassthrough() { 
        if (!passthroughEnabled || player == null) return false;
        Format af = player.getAudioFormat();
        if (af == null) {
            for (androidx.media3.common.Tracks.Group group : player.getCurrentTracks().getGroups()) {
                if (group.getType() == C.TRACK_TYPE_AUDIO) {
                    for (int i = 0; i < group.length; i++) {
                        if (group.isTrackSelected(i)) {
                            af = group.getTrackFormat(i);
                            break;
                        }
                    }
                }
                if (af != null) break;
            }
        }
        if (af == null || af.sampleMimeType == null) return false;
        String mime = af.sampleMimeType.toLowerCase(java.util.Locale.US);
        return mime.contains("ac3") || mime.contains("eac3") || mime.contains("ac4")
                || mime.contains("true-hd") || mime.contains("dts");
    }

    private void showQuickSettingsDialog() {
        if (player == null) return;
        float curSpeed = player.getPlaybackParameters().speed;
        boolean speedLocked = isCurrentAudioTrackPassthrough();
        String speedLabel = speedLocked
                ? "Playback Speed (Locked in PT)"
                : String.format(java.util.Locale.US, "Playback Speed (%.2fx)", curSpeed);
        String[] items = new String[]{speedLabel, "Audio Track"};

        new android.app.AlertDialog.Builder(this)
                .setTitle("Settings")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        if (speedLocked) {
                            android.app.AlertDialog lockDialog = new android.app.AlertDialog.Builder(this)
                                    .setTitle("Playback Speed Locked")
                                    .setMessage("Playback speed requires PCM mode for Dolby/DTS tracks.\n\nSwitch from PT to PCM on the player bar first.")
                                    .setPositiveButton("OK", null)
                                    .create();
                            lockDialog.setOnShowListener(ld -> {
                                android.widget.Button ok = lockDialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
                                if (ok != null) ok.requestFocus();
                            });
                            lockDialog.show();
                        } else {
                            showPlaybackSpeedDialog();
                        }
                    } else if (which == 1) {
                        showAudioTrackDialog();
                    }
                })
                .show();
    }

    private float clampPlaybackSpeed(float speed) {
        if (Float.isNaN(speed) || Float.isInfinite(speed)) return 1.0f;
        float clamped = Math.max(0.10f, Math.min(4.00f, speed));
        return Math.round(clamped * 100f) / 100f;
    }

    private void applyPlaybackSpeed(float speed) {
        if (player == null) return;
        float clamped = clampPlaybackSpeed(speed);
        player.setPlaybackSpeed(clamped);
        if (mPrefs != null) {
            mPrefs.speed = clamped;
        }
        if (speedApplyGlobal) {
            getSharedPreferences("jsplayer_sound_prefs", MODE_PRIVATE)
                    .edit()
                    .putFloat("g_speed", clamped)
                    .commit();
        }
    }

    private void showPlaybackSpeedDialog() {
        if (player == null) return;
        final float density = getResources().getDisplayMetrics().density;
        final float[] presets = new float[]{0.5f, 0.75f, 1.0f, 1.5f, 2.0f};
        final String[] presetLabels = new String[]{"0.5x", "0.75x", "1x", "1.5x", "2.0x"};
        final float[] currentSpeed = new float[]{clampPlaybackSpeed(player.getPlaybackParameters().speed)};

        android.widget.LinearLayout root = new android.widget.LinearLayout(this);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (18 * density);
        root.setPadding(pad, (int) (14 * density), pad, (int) (14 * density));
        root.setGravity(android.view.Gravity.CENTER_HORIZONTAL);

        // Row 1: Preset buttons (0.5x, 0.75x, 1x, 1.5x, 2.0x)
        android.widget.LinearLayout presetRow = new android.widget.LinearLayout(this);
        presetRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        presetRow.setGravity(android.view.Gravity.CENTER);
        final android.widget.TextView[] presetViews = new android.widget.TextView[presets.length];

        // Row 2: Custom stepper ( -   1.35x(underlined)   + )
        android.widget.LinearLayout customRow = new android.widget.LinearLayout(this);
        customRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        customRow.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams customRowLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        customRowLp.topMargin = (int) (20 * density);

        final android.widget.TextView tvCenterSpeed = new android.widget.TextView(this);
        tvCenterSpeed.setTextSize(22);
        tvCenterSpeed.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tvCenterSpeed.setTextColor(android.graphics.Color.WHITE);
        tvCenterSpeed.setGravity(android.view.Gravity.CENTER);

        final Runnable updateUi = () -> {
            tvCenterSpeed.setText(String.format(java.util.Locale.US, "%.2fx", currentSpeed[0]));
            for (int i = 0; i < presets.length; i++) {
                boolean active = Math.abs(currentSpeed[0] - presets[i]) < 0.005f;
                presetViews[i].setTextColor(active
                        ? android.graphics.Color.parseColor("#4FC3F7")
                        : android.graphics.Color.WHITE);
                presetViews[i].setTypeface(active
                        ? android.graphics.Typeface.DEFAULT_BOLD
                        : android.graphics.Typeface.DEFAULT);
            }
        };

        for (int i = 0; i < presets.length; i++) {
            final float pVal = presets[i];
            android.widget.TextView btn = new android.widget.TextView(this);
            btn.setText(presetLabels[i]);
            btn.setTextSize(15);
            btn.setGravity(android.view.Gravity.CENTER);
            btn.setPadding((int) (12 * density), (int) (10 * density), (int) (12 * density), (int) (10 * density));
            btn.setBackgroundResource(R.drawable.tv_item_bg);
            btn.setFocusable(true);
            btn.setClickable(true);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins((int) (4 * density), 0, (int) (4 * density), 0);
            btn.setLayoutParams(lp);
            btn.setOnClickListener(v -> {
                currentSpeed[0] = clampPlaybackSpeed(pVal);
                applyPlaybackSpeed(currentSpeed[0]);
                updateUi.run();
            });
            presetViews[i] = btn;
            presetRow.addView(btn);
        }

        // Minus button (-0.05x, live apply)
        android.widget.TextView btnMinus = new android.widget.TextView(this);
        btnMinus.setText("−");
        btnMinus.setTextSize(24);
        btnMinus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btnMinus.setTextColor(android.graphics.Color.WHITE);
        btnMinus.setGravity(android.view.Gravity.CENTER);
        btnMinus.setMinWidth((int) (54 * density));
        btnMinus.setPadding((int) (14 * density), (int) (8 * density), (int) (14 * density), (int) (8 * density));
        btnMinus.setBackgroundResource(R.drawable.tv_item_bg);
        btnMinus.setFocusable(true);
        btnMinus.setClickable(true);
        btnMinus.setOnClickListener(v -> {
            currentSpeed[0] = clampPlaybackSpeed(currentSpeed[0] - 0.05f);
            applyPlaybackSpeed(currentSpeed[0]);
            updateUi.run();
        });

        // Center clickable speed display with underline below
        android.widget.LinearLayout centerBox = new android.widget.LinearLayout(this);
        centerBox.setOrientation(android.widget.LinearLayout.VERTICAL);
        centerBox.setGravity(android.view.Gravity.CENTER);
        centerBox.setPadding((int) (16 * density), (int) (8 * density), (int) (16 * density), (int) (8 * density));
        centerBox.setBackgroundResource(R.drawable.tv_item_bg);
        centerBox.setFocusable(true);
        centerBox.setClickable(true);
        android.widget.LinearLayout.LayoutParams centerLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        centerLp.setMargins((int) (14 * density), 0, (int) (14 * density), 0);
        centerBox.setLayoutParams(centerLp);

        android.view.View underline = new android.view.View(this);
        underline.setBackgroundColor(android.graphics.Color.parseColor("#90CAF9"));
        android.widget.LinearLayout.LayoutParams lineLp = new android.widget.LinearLayout.LayoutParams(
                (int) (88 * density), (int) (2 * density));
        lineLp.topMargin = (int) (4 * density);
        underline.setLayoutParams(lineLp);

        centerBox.addView(tvCenterSpeed);
        centerBox.addView(underline);
        centerBox.setOnClickListener(v -> showManualSpeedInputDialog(currentSpeed, updateUi));

        // Plus button (+0.05x, live apply)
        android.widget.TextView btnPlus = new android.widget.TextView(this);
        btnPlus.setText("+");
        btnPlus.setTextSize(24);
        btnPlus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btnPlus.setTextColor(android.graphics.Color.WHITE);
        btnPlus.setGravity(android.view.Gravity.CENTER);
        btnPlus.setMinWidth((int) (54 * density));
        btnPlus.setPadding((int) (14 * density), (int) (8 * density), (int) (14 * density), (int) (8 * density));
        btnPlus.setBackgroundResource(R.drawable.tv_item_bg);
        btnPlus.setFocusable(true);
        btnPlus.setClickable(true);
        btnPlus.setOnClickListener(v -> {
            currentSpeed[0] = clampPlaybackSpeed(currentSpeed[0] + 0.05f);
            applyPlaybackSpeed(currentSpeed[0]);
            updateUi.run();
        });

        customRow.addView(btnMinus);
        customRow.addView(centerBox);
        customRow.addView(btnPlus);

        android.widget.TextView hint = new android.widget.TextView(this);
        hint.setText("Range: 0.10x – 4.00x  •  Click speed to type");
        hint.setTextSize(12);
        hint.setTextColor(android.graphics.Color.parseColor("#B0BEC5"));
        hint.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams hintLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = (int) (12 * density);

        customRowLp.topMargin = 0;
        android.widget.LinearLayout.LayoutParams presetRowLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        presetRowLp.topMargin = (int) (18 * density);

        root.addView(customRow, customRowLp);
        root.addView(presetRow, presetRowLp);
        android.widget.CheckBox cbSpeedGlobal = new android.widget.CheckBox(this);
        cbSpeedGlobal.setText("Apply to all videos");
        cbSpeedGlobal.setTextColor(android.graphics.Color.WHITE);
        cbSpeedGlobal.setTextSize(14);
        cbSpeedGlobal.setChecked(speedApplyGlobal);
        cbSpeedGlobal.setFocusable(true);
        android.widget.LinearLayout.LayoutParams cbSpLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        cbSpLp.topMargin = (int) (14 * density);
        cbSpeedGlobal.setLayoutParams(cbSpLp);
        cbSpeedGlobal.setOnCheckedChangeListener((buttonView, isChecked) -> {
            speedApplyGlobal = isChecked;
            android.content.SharedPreferences.Editor ed = getSharedPreferences("jsplayer_sound_prefs", MODE_PRIVATE).edit();
            ed.putBoolean("speed_apply_global", isChecked);
            if (isChecked) {
                ed.putFloat("g_speed", currentSpeed[0]);
            }
            ed.commit();
        });
        root.addView(cbSpeedGlobal);

        android.widget.TextView speedScopeHint = new android.widget.TextView(this);
        speedScopeHint.setText("OFF: This video only (resets to 1.00x on next video). ON: Keep across all videos.");
        speedScopeHint.setTextSize(11);
        speedScopeHint.setTextColor(android.graphics.Color.parseColor("#B0BEC5"));
        speedScopeHint.setGravity(android.view.Gravity.CENTER);
        root.addView(speedScopeHint);
        root.addView(hint, hintLp);

        updateUi.run();

        android.app.Dialog dialog = TvPlayerDrawer.showCustomView(this, "Playback Speed", root, null, null, null);
        boolean focused = false;
        for (int i = 0; i < presets.length; i++) {
            if (Math.abs(currentSpeed[0] - presets[i]) < 0.005f) {
                presetViews[i].requestFocus();
                focused = true;
                break;
            }
        }
        if (!focused) centerBox.requestFocus();
    }

    private void showManualSpeedInputDialog(final float[] currentSpeed, final Runnable onUpdated) {
        final float density = getResources().getDisplayMetrics().density;
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        int pad = (int) (20 * density);
        container.setPadding(pad, (int) (12 * density), pad, (int) (4 * density));

        final android.widget.EditText input = new android.widget.EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setSingleLine(true);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setHint("0.10 - 4.00 (e.g. 1.21)");
        input.setText(String.format(java.util.Locale.US, "%.2f", currentSpeed[0]));
        input.setSelection(0, input.getText().length());
        container.addView(input);

        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("Custom Speed (0.10x – 4.00x)")
                .setView(container)
                .setPositiveButton("Apply", null)
                .setNegativeButton("Cancel", null)
                .create();

        final Runnable commitSpeed = () -> {
            String raw = input.getText().toString().trim().replace("x", "").replace("X", "");
            try {
                float parsed = Float.parseFloat(raw);
                if (parsed < 0.10f || parsed > 4.00f) {
                    android.widget.Toast.makeText(this, "Enter a speed between 0.10 and 4.00", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                currentSpeed[0] = clampPlaybackSpeed(parsed);
                applyPlaybackSpeed(currentSpeed[0]);
                onUpdated.run();
                dialog.dismiss();
            } catch (Exception e) {
                android.widget.Toast.makeText(this, "Invalid speed value", android.widget.Toast.LENGTH_SHORT).show();
            }
        };

        dialog.setOnShowListener(d -> {
            final android.widget.Button applyBtn = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
            if (applyBtn != null) {
                if (applyBtn.getId() == View.NO_ID) {
                    applyBtn.setId(View.generateViewId());
                }
                input.setNextFocusDownId(applyBtn.getId());
                applyBtn.setOnClickListener(v -> commitSpeed.run());
            }

            input.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO
                        || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_NEXT
                        || (event != null && event.getAction() == KeyEvent.ACTION_DOWN
                        && (event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        || event.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER))) {
                    commitSpeed.run();
                    return true;
                }
                return false;
            });

            input.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_UP
                        && (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                    commitSpeed.run();
                    return true;
                }
                return false;
            });

            input.requestFocus();
            input.setSelection(0, input.getText().length());
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                input.post(() -> imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));
            }
        });

        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
    }

    private boolean isPcmOnlyAudioFile() {
        Uri uri = null;
        if (player != null && player.getCurrentMediaItem() != null
                && player.getCurrentMediaItem().localConfiguration != null) {
            uri = player.getCurrentMediaItem().localConfiguration.uri;
        }
        if (uri == null && mPrefs != null) {
            uri = mPrefs.mediaUri;
        }
        if (uri == null) return false;
        String curPath = uri.toString().toLowerCase(java.util.Locale.US);
        int q = curPath.indexOf('?');
        if (q >= 0) curPath = curPath.substring(0, q);
        return curPath.endsWith(".flac") || curPath.endsWith(".mp3")
                || curPath.endsWith(".m4a") || curPath.endsWith(".aac")
                || curPath.endsWith(".wav") || curPath.endsWith(".ogg") || curPath.endsWith(".opus");
    }

    private boolean isAnySoundProcessingActive() {
        return soundLevelMode != SOUND_LEVEL_OFF || soundDialogueBoostDb > 0 || soundVolumeBoostDb > 0;
    }

    private String getSoundModeSummary() {
        if (!isAnySoundProcessingActive()) return "Off";
        StringBuilder sb = new StringBuilder();
        if (soundLevelMode == SOUND_LEVEL_BALANCED) sb.append("Balanced");
        else if (soundLevelMode == SOUND_LEVEL_NIGHT) sb.append("Night");
        if (soundDialogueBoostDb > 0) {
            if (sb.length() > 0) sb.append(" • ");
            sb.append("Dlg +").append(soundDialogueBoostDb).append("dB");
        }
        if (soundVolumeBoostDb > 0) {
            if (sb.length() > 0) sb.append(" • ");
            sb.append("Vol +").append(soundVolumeBoostDb).append("dB");
        }
        return sb.toString();
    }

    private void updateSyncButtonLabel() {
        if (buttonSync == null) return;
        if (audioDelayMs != 0) {
            buttonSync.setText((audioDelayMs > 0 ? "+" : "") + audioDelayMs);
        } else if (subtitleDelayMs != 0) {
            buttonSync.setText("Sync*");
        } else {
            buttonSync.setText("Sync");
        }
    }

    private void saveVideoSyncDelays() {
        String key = getAudioPrefKey();
        if (key == null || key.isEmpty()) return;
        getSharedPreferences("jsplayer_audio_delay", MODE_PRIVATE)
                .edit()
                .putLong("delay_" + key, audioDelayMs)
                .putLong("sub_delay_" + key, subtitleDelayMs)
                .commit();
        updateSyncButtonLabel();
    }

    private void restoreVideoSyncDelays() {
        String key = getAudioPrefKey();
        android.content.SharedPreferences sp = getSharedPreferences("jsplayer_audio_delay", MODE_PRIVATE);
        audioSyncAllTracks = sp.getBoolean("a_all_" + key, false);
        subSyncAllTracks = sp.getBoolean("s_all_" + key, false);

        if (audioSyncAllTracks) {
            audioDelayMs = sp.getLong("delay_" + key, 0L);
        } else {
            String aTrackKey = "delay_" + key + "_" + getActiveTrackSyncKey(androidx.media3.common.C.TRACK_TYPE_AUDIO);
            audioDelayMs = sp.getLong(aTrackKey, 0L);
        }

        if (subSyncAllTracks) {
            subtitleDelayMs = sp.getLong("sub_delay_" + key, 0L);
        } else {
            String sTrackKey = "sub_delay_" + key + "_" + getActiveTrackSyncKey(androidx.media3.common.C.TRACK_TYPE_TEXT);
            subtitleDelayMs = sp.getLong(sTrackKey, 0L);
        }
        updateSyncButtonLabel();
    }
    
    private boolean audioSyncAllTracks = false;
    private boolean subSyncAllTracks = false;

    private String getActiveTrackSyncKey(int trackType) {
        if (player == null) return "default";
        androidx.media3.common.Tracks tracks = player.getCurrentTracks();
        int groupIdx = 0;
        for (androidx.media3.common.Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != trackType) continue;
            for (int i = 0; i < g.length; i++) {
                if (g.isTrackSelected(i)) {
                    androidx.media3.common.Format f = g.getTrackFormat(i);
                    String idPart = (f.id != null && !f.id.isEmpty()) ? f.id : (groupIdx + "_" + i);
                    String langPart = (f.language != null && !f.language.isEmpty()) ? f.language : "und";
                    return idPart + "_" + langPart;
                }
            }
            groupIdx++;
        }
        return "default";
    }

    private void saveScopedAudioDelay() {
        String key = getAudioPrefKey();
        if (key == null || key.isEmpty()) return;
        android.content.SharedPreferences.Editor ed = getSharedPreferences("jsplayer_audio_delay", MODE_PRIVATE).edit();
        ed.putBoolean("a_all_" + key, audioSyncAllTracks);
        if (audioSyncAllTracks) {
            ed.putLong("delay_" + key, audioDelayMs);
        } else {
            ed.putLong("delay_" + key + "_" + getActiveTrackSyncKey(androidx.media3.common.C.TRACK_TYPE_AUDIO), audioDelayMs);
        }
        ed.commit();
        updateSyncButtonLabel();
    }

    private void saveScopedSubDelay() {
        String key = getAudioPrefKey();
        if (key == null || key.isEmpty()) return;
        android.content.SharedPreferences.Editor ed = getSharedPreferences("jsplayer_audio_delay", MODE_PRIVATE).edit();
        ed.putBoolean("s_all_" + key, subSyncAllTracks);
        if (subSyncAllTracks) {
            ed.putLong("sub_delay_" + key, subtitleDelayMs);
        } else {
            ed.putLong("sub_delay_" + key + "_" + getActiveTrackSyncKey(androidx.media3.common.C.TRACK_TYPE_TEXT), subtitleDelayMs);
        }
        ed.commit();
        updateSyncButtonLabel();
    }
    
    private void syncSoundModeBeforeInit() {
        android.content.SharedPreferences sp = getSharedPreferences("jsplayer_sound_prefs", MODE_PRIVATE);
        String key = getAudioPrefKey();
        String mediaIdentity = (key != null && !key.isEmpty())
                ? key : (mPrefs != null && mPrefs.mediaUri != null ? mPrefs.mediaUri.toString() : "");

        // Speed scope: default OFF (resets to 1.00x on new video; keeps speed on same-video reload)
        speedApplyGlobal = sp.getBoolean("speed_apply_global", false);
        if (!mediaIdentity.isEmpty() && !mediaIdentity.equals(lastSpeedMediaKey)) {
            lastSpeedMediaKey = mediaIdentity;
            if (mPrefs != null) {
                mPrefs.speed = speedApplyGlobal ? clampPlaybackSpeed(sp.getFloat("g_speed", 1.0f)) : 1.0f;
            }
        }

        restoreVideoSyncDelays();

        if (key != null && !key.isEmpty() && !key.equals(lastSoundMediaKey)) {
            manualPassthroughOverride = false;
            lastSoundMediaKey = key;
        }
        if (key != null && !key.isEmpty() && sp.getBoolean("v_has_" + key, false)) {
            soundApplyGlobal = false;
            soundLevelMode = sp.getInt("v_level_" + key, SOUND_LEVEL_OFF);
            soundDialogueBoostDb = sp.getInt("v_dlg_" + key, 0);
            soundVolumeBoostDb = sp.getInt("v_vol_" + key, 0);
        } else {
            soundApplyGlobal = true;
            soundLevelMode = sp.getInt("g_level", SOUND_LEVEL_OFF);
            soundDialogueBoostDb = sp.getInt("g_dlg", 0);
            soundVolumeBoostDb = sp.getInt("g_vol", 0);
        }

        if (!isPcmOnlyAudioFile() && !manualPassthroughOverride) {
            if (isAnySoundProcessingActive() && passthroughEnabled) {
                autoSwitchedToPcmForSound = true;
                passthroughEnabled = false;
            } else if (!isAnySoundProcessingActive() && autoSwitchedToPcmForSound) {
                autoSwitchedToPcmForSound = false;
                passthroughEnabled = true;
            }
        }
        if (buttonPassthrough != null) {
            buttonPassthrough.setText(passthroughEnabled ? "PT" : "PCM");
        }
    }

    private void saveAndApplySoundSettings() {
        android.content.SharedPreferences sp = getSharedPreferences("jsplayer_sound_prefs", MODE_PRIVATE);
        android.content.SharedPreferences.Editor ed = sp.edit();
        String key = getAudioPrefKey();
        if (soundApplyGlobal) {
            ed.putInt("g_level", soundLevelMode);
            ed.putInt("g_dlg", soundDialogueBoostDb);
            ed.putInt("g_vol", soundVolumeBoostDb);
            if (key != null) {
                ed.remove("v_has_" + key);
                ed.remove("v_level_" + key);
                ed.remove("v_dlg_" + key);
                ed.remove("v_vol_" + key);
            }
        } else if (key != null) {
            ed.putBoolean("v_has_" + key, true);
            ed.putInt("v_level_" + key, soundLevelMode);
            ed.putInt("v_dlg_" + key, soundDialogueBoostDb);
            ed.putInt("v_vol_" + key, soundVolumeBoostDb);
        }
        ed.commit();

        if (isPcmOnlyAudioFile()) return;

        if (isAnySoundProcessingActive()) {
            manualPassthroughOverride = false;
            if (passthroughEnabled) {
                autoSwitchedToPcmForSound = true;
                android.widget.Toast.makeText(this, "Switched to PCM for Sound Modes", android.widget.Toast.LENGTH_SHORT).show();
                switchPassthroughMode(false, "Switched to PCM for Sound Modes");
            }
        } else if (autoSwitchedToPcmForSound && !passthroughEnabled) {
            autoSwitchedToPcmForSound = false;
            android.widget.Toast.makeText(this, "Sound Modes Off — Restored PT", android.widget.Toast.LENGTH_SHORT).show();
            switchPassthroughMode(true, "Sound Modes Off — Restored PT");
        }
    }

    private void switchPassthroughMode(boolean targetPassthrough, String bannerText) {
        passthroughEnabled = targetPassthrough;
        if (buttonPassthrough != null) {
            buttonPassthrough.setText(passthroughEnabled ? "PT" : "PCM");
        }
        if (bannerText != null && playerView != null) {
            Utils.showText(playerView, bannerText, 2000);
        }
        if (haveMedia && player != null && !isPcmOnlyAudioFile()) {
            saveVideoAudioPreference(true);
            final Uri keptExtAudio = externalAudioUri;
            final Uri keptExtSub = externalSubtitleUri;
            final long resumePos = player.getCurrentPosition();
            final boolean wasPlaying = player.isPlaying();
            suppressResumeDialogOnce = true;
            saveCurrentAudioTrack();
            if (player != null) {
                player.stop();
                player.clearVideoSurface();
            }
            releasePlayer();
            playerView.postDelayed(this::initializePlayer, 80);
            releasePlayer(true);
            if (keptExtAudio != null) {
                externalAudioUri = keptExtAudio;
                externalAudioForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
                selectExternalAudioPending = true;
            }
            if (keptExtSub != null) {
                externalSubtitleUri = keptExtSub;
                externalSubtitleForMediaUri = mPrefs != null ? mPrefs.mediaUri : null;
            }
            initializePlayer();
            if (player != null) {
                if (resumePos > 0) {
                    player.seekTo(resumePos);
                }
                if (wasPlaying) {
                    player.play();
                }
            }
        }
        refreshOsdBadges();
    }

    private String resolveTrackLanguageName(String langCode) {
        if (langCode == null || langCode.trim().isEmpty() || "und".equalsIgnoreCase(langCode.trim())) {
            return "";
        }
        String code = langCode.trim();
        java.util.Locale loc = java.util.Locale.forLanguageTag(code);
        String display = loc.getDisplayLanguage(java.util.Locale.ENGLISH);
        if (display == null || display.isEmpty() || display.equalsIgnoreCase(code)) {
            loc = new java.util.Locale(code);
            display = loc.getDisplayLanguage(java.util.Locale.ENGLISH);
        }
        return display != null ? display : "";
    }

    private CharSequence formatTwoLineItem(String line1, String line2, int subColor) {
        android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder(line1);
        if (line2 != null && !line2.isEmpty()) {
            int start = ssb.length();
            ssb.append("\n").append(line2);
            ssb.setSpan(new android.text.style.RelativeSizeSpan(0.82f), start, ssb.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new android.text.style.ForegroundColorSpan(subColor), start, ssb.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ssb;
    }

    private void showAudioTrackDialog() {
        if (player == null) return;
        final List<androidx.media3.common.Tracks.Group> groups = new ArrayList<>();
        final List<Integer> trackIndices = new ArrayList<>();
        final List<CharSequence> labels = new ArrayList<>();
        int selectedIndex = -1;

        // First item: Sound Modes entry
        int soundSubColor = isAnySoundProcessingActive()
                ? android.graphics.Color.parseColor("#4FC3F7")
                : android.graphics.Color.parseColor("#B0BEC5");
        labels.add(formatTwoLineItem("Sound Modes  ▸", getSoundModeSummary(), soundSubColor));

        for (androidx.media3.common.Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() == C.TRACK_TYPE_AUDIO) {
                for (int i = 0; i < group.length; i++) {
                    Format f = group.getTrackFormat(i);
                    String rawLabel = f.label != null ? f.label.trim() : "";
                    String langName = resolveTrackLanguageName(f.language);

                    String titleLine;
                    boolean showLangInSub = false;
                    if (!rawLabel.isEmpty()) {
                        titleLine = rawLabel;
                        showLangInSub = !langName.isEmpty()
                                && !rawLabel.toLowerCase(java.util.Locale.US)
                                        .contains(langName.toLowerCase(java.util.Locale.US));
                    } else if (!langName.isEmpty()) {
                        titleLine = langName;
                    } else {
                        titleLine = "Track " + (groups.size() + 1);
                    }

                    StringBuilder sub = new StringBuilder();
                    if (showLangInSub) {
                        sub.append(langName);
                    }
                    if (f.sampleMimeType != null) {
                        String mime = f.sampleMimeType.toLowerCase(java.util.Locale.US);
                        String codec = null;
                        if (mime.contains("eac3")) codec = "E-AC-3";
                        else if (mime.contains("ac3")) codec = "AC-3";
                        else if (mime.contains("ac4")) codec = "AC-4";
                        else if (mime.contains("true-hd")) codec = "TrueHD";
                        else if (mime.contains("mp4a")) codec = "AAC";
                        else if (mime.contains("flac")) codec = "FLAC";
                        else if (mime.contains("opus")) codec = "Opus";
                        else if (mime.contains("vorbis")) codec = "Vorbis";
                        else if (mime.contains("mpeg")) codec = "MP3";
                        else if (mime.contains("dts")) codec = "DTS";
                        if (codec != null) {
                            if (sub.length() > 0) sub.append(" • ");
                            sub.append(codec);
                        }
                    }
                    if (f.channelCount > 0) {
                        if (sub.length() > 0) sub.append(" • ");
                        sub.append(f.channelCount == 6 ? "5.1"
                                : (f.channelCount == 8 ? "7.1"
                                : (f.channelCount == 2 ? "2.0"
                                : (f.channelCount == 1 ? "Mono" : f.channelCount + "ch"))));
                    }

                    if (group.isTrackSelected(i)) {
                        selectedIndex = labels.size();
                    }
                    groups.add(group);
                    trackIndices.add(i);
                    labels.add(formatTwoLineItem(titleLine, sub.toString(), android.graphics.Color.parseColor("#B0BEC5")));
                }
            }
        }

        labels.add("None (Disable Audio)");
        if (selectedIndex < 0) selectedIndex = labels.size() - 1;

        new android.app.AlertDialog.Builder(this)
                .setTitle("Audio")
                .setSingleChoiceItems(labels.toArray(new CharSequence[0]), selectedIndex, (dialog, which) -> {
                    if (which == 0) {
                        dialog.dismiss();
                        showSoundModesDialog();
                        return;
                    }
                    audioRestoreLockUntilMs = 0L;
                    if (which == labels.size() - 1) {
                        if (trackSelector != null) {
                            trackSelector.setParameters(trackSelector.buildUponParameters()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
                        }
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
                    } else {
                        int trackPos = which - 1;
                        TrackSelectionOverride override = new TrackSelectionOverride(
                                groups.get(trackPos).getMediaTrackGroup(), trackIndices.get(trackPos));
                        if (trackSelector != null) {
                            trackSelector.setParameters(trackSelector.buildUponParameters()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                    .setOverrideForType(override).build());
                        }
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                .setOverrideForType(override).build());
                        new android.os.Handler(android.os.Looper.getMainLooper())
                                .postDelayed(() -> saveVideoAudioPreference(true), 250);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
    
    private android.widget.TextView makeSoundLabel(String text, float d) {
        android.widget.TextView tv = new android.widget.TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(android.graphics.Color.parseColor("#90A4AE"));
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (10 * d);
        lp.bottomMargin = (int) (4 * d);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void showSoundModesDialog() {
        final float d = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout root = new android.widget.LinearLayout(this);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.setPadding((int) (18 * d), (int) (10 * d), (int) (18 * d), (int) (8 * d));

        final int[] levelVals = new int[]{SOUND_LEVEL_OFF, SOUND_LEVEL_BALANCED, SOUND_LEVEL_NIGHT};
        final String[] levelLabels = new String[]{"Off", "Balanced", "Night"};
        final android.widget.TextView[] levelBtns = new android.widget.TextView[levelVals.length];

        final android.widget.TextView tvDlgVal = new android.widget.TextView(this);
        tvDlgVal.setTextSize(17);
        tvDlgVal.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tvDlgVal.setGravity(android.view.Gravity.CENTER);
        tvDlgVal.setMinWidth((int) (78 * d));

        final android.widget.TextView tvVolVal = new android.widget.TextView(this);
        tvVolVal.setTextSize(17);
        tvVolVal.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tvVolVal.setGravity(android.view.Gravity.CENTER);
        tvVolVal.setMinWidth((int) (78 * d));

        final Runnable updateUi = () -> {
            for (int i = 0; i < levelVals.length; i++) {
                boolean on = (soundLevelMode == levelVals[i]);
                levelBtns[i].setTextColor(on ? android.graphics.Color.parseColor("#4FC3F7") : android.graphics.Color.WHITE);
                levelBtns[i].setTypeface(on ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            }
            tvDlgVal.setText(soundDialogueBoostDb == 0 ? "Off" : ("+" + soundDialogueBoostDb + " dB"));
            tvDlgVal.setTextColor(soundDialogueBoostDb > 0
                    ? android.graphics.Color.parseColor("#4FC3F7") : android.graphics.Color.WHITE);
            tvVolVal.setText(soundVolumeBoostDb == 0 ? "Off" : ("+" + soundVolumeBoostDb + " dB"));
            tvVolVal.setTextColor(soundVolumeBoostDb > 0
                    ? android.graphics.Color.parseColor("#4FC3F7") : android.graphics.Color.WHITE);
        };

        // Row 1: Leveling
        root.addView(makeSoundLabel("Leveling (DRC & Channel Balance)", d));
        android.widget.LinearLayout rowLevel = new android.widget.LinearLayout(this);
        rowLevel.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        for (int i = 0; i < levelVals.length; i++) {
            final int val = levelVals[i];
            android.widget.TextView btn = makeSoundChip(levelLabels[i], d);
            btn.setOnClickListener(v -> {
                soundLevelMode = val;
                saveAndApplySoundSettings();
                updateUi.run();
            });
            levelBtns[i] = btn;
            rowLevel.addView(btn);
        }
        root.addView(rowLevel);

        // Row 2: Dialogue Boost stepper (0 to +12 dB, 1 dB steps)
        root.addView(makeSoundLabel("Dialogue Boost (0 – +12 dB, Center Voices)", d));
        android.widget.LinearLayout rowDlg = new android.widget.LinearLayout(this);
        rowDlg.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        rowDlg.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.TextView btnDlgMinus = makeSoundChip("−", d);
        btnDlgMinus.setMinWidth((int) (50 * d));
        btnDlgMinus.setTextSize(19);
        btnDlgMinus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btnDlgMinus.setOnClickListener(v -> {
            if (soundDialogueBoostDb > 0) {
                soundDialogueBoostDb = Math.max(0, soundDialogueBoostDb - 1);
                saveAndApplySoundSettings();
                updateUi.run();
            }
        });
        android.widget.TextView btnDlgPlus = makeSoundChip("+", d);
        btnDlgPlus.setMinWidth((int) (50 * d));
        btnDlgPlus.setTextSize(19);
        btnDlgPlus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btnDlgPlus.setOnClickListener(v -> {
            if (soundDialogueBoostDb < 12) {
                soundDialogueBoostDb = Math.min(12, soundDialogueBoostDb + 1);
                saveAndApplySoundSettings();
                updateUi.run();
            }
        });
        rowDlg.addView(btnDlgMinus);
        rowDlg.addView(tvDlgVal);
        rowDlg.addView(btnDlgPlus);
        root.addView(rowDlg);

        // Row 3: Volume Boost stepper (0 to +12 dB, 1 dB steps)
        root.addView(makeSoundLabel("Volume Boost (0 – +12 dB, Safe Limiter)", d));
        android.widget.LinearLayout rowVol = new android.widget.LinearLayout(this);
        rowVol.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        rowVol.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.TextView btnVolMinus = makeSoundChip("−", d);
        btnVolMinus.setMinWidth((int) (50 * d));
        btnVolMinus.setTextSize(19);
        btnVolMinus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btnVolMinus.setOnClickListener(v -> {
            if (soundVolumeBoostDb > 0) {
                soundVolumeBoostDb = Math.max(0, soundVolumeBoostDb - 1);
                saveAndApplySoundSettings();
                updateUi.run();
            }
        });
        android.widget.TextView btnVolPlus = makeSoundChip("+", d);
        btnVolPlus.setMinWidth((int) (50 * d));
        btnVolPlus.setTextSize(19);
        btnVolPlus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btnVolPlus.setOnClickListener(v -> {
            if (soundVolumeBoostDb < 12) {
                soundVolumeBoostDb = Math.min(12, soundVolumeBoostDb + 1);
                saveAndApplySoundSettings();
                updateUi.run();
            }
        });
        rowVol.addView(btnVolMinus);
        rowVol.addView(tvVolVal);
        rowVol.addView(btnVolPlus);
        root.addView(rowVol);

        // Row 4: Apply to all videos toggle + hint
        android.widget.CheckBox cbGlobal = new android.widget.CheckBox(this);
        cbGlobal.setText("Apply to all videos");
        cbGlobal.setTextColor(android.graphics.Color.WHITE);
        cbGlobal.setTextSize(14);
        cbGlobal.setChecked(soundApplyGlobal);
        cbGlobal.setFocusable(true);
        android.widget.LinearLayout.LayoutParams cbLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = (int) (14 * d);
        cbGlobal.setLayoutParams(cbLp);
        cbGlobal.setOnCheckedChangeListener((buttonView, isChecked) -> {
            soundApplyGlobal = isChecked;
            saveAndApplySoundSettings();
        });
        root.addView(cbGlobal);

        android.widget.TextView tvHint = new android.widget.TextView(this);
        tvHint.setText("ON: Keep for all videos (safe for next/prev). OFF: Current video only.");
        tvHint.setTextSize(12);
        tvHint.setTextColor(android.graphics.Color.parseColor("#B0BEC5"));
        tvHint.setPadding((int) (6 * d), (int) (2 * d), 0, (int) (4 * d));
        root.addView(tvHint);

        updateUi.run();

        TvPlayerDrawer.showCustomView(this, "Sound Modes", root, "Reset All", () -> {
            soundLevelMode = SOUND_LEVEL_OFF;
            soundDialogueBoostDb = 0;
            soundVolumeBoostDb = 0;
            saveAndApplySoundSettings();
            updateUi.run();
        }, null);
        int focusIdx = Math.max(0, Math.min(levelBtns.length - 1, soundLevelMode));
        levelBtns[focusIdx].requestFocus();
    }

    private android.widget.TextView makeSoundChip(String label, float density) {
        android.widget.TextView btn = new android.widget.TextView(this);
        btn.setText(label);
        btn.setTextSize(14);
        btn.setGravity(android.view.Gravity.CENTER);
        btn.setPadding((int) (14 * density), (int) (9 * density), (int) (14 * density), (int) (9 * density));
        btn.setBackgroundResource(R.drawable.tv_item_bg);
        btn.setFocusable(true);
        btn.setClickable(true);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, (int) (8 * density), 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    private final class SoundModeAudioProcessor extends androidx.media3.common.audio.BaseAudioProcessor {
        private static final float INV_32768 = 1.0f / 32768.0f;
        private float env = 0f;
        private float hpAlpha = 0.987f;
        private float hpPrevInL = 0f, hpPrevOutL = 0f;
        private float hpPrevInR = 0f, hpPrevOutR = 0f;
        private float atkBalanced = 0.9986f, relBalanced = 0.99995f;
        private float atkNight = 0.9974f, relNight = 0.99994f;

        @Override
        protected AudioFormat onConfigure(AudioFormat inputAudioFormat) {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount <= 0) {
                return AudioFormat.NOT_SET;
            }
            int sr = inputAudioFormat.sampleRate > 0 ? inputAudioFormat.sampleRate : 48000;
            float rc = 1.0f / (2.0f * (float) Math.PI * 100.0f);
            float dt = 1.0f / sr;
            hpAlpha = rc / (rc + dt);
            atkBalanced = (float) Math.exp(-1.0 / (0.015 * sr));
            relBalanced = (float) Math.exp(-1.0 / (0.400 * sr));
            atkNight = (float) Math.exp(-1.0 / (0.008 * sr));
            relNight = (float) Math.exp(-1.0 / (0.350 * sr));
            int outCh = inputAudioFormat.channelCount == 1 ? 1 : 2;
            return new AudioFormat(sr, outCh, C.ENCODING_PCM_16BIT);
        }

        @Override
        protected void onFlush() {
            env = 0f;
            hpPrevInL = hpPrevOutL = 0f;
            hpPrevInR = hpPrevOutR = 0f;
        }

        @Override
        protected void onReset() {
            onFlush();
        }

        private float softLimit(float x) {
            float ax = Math.abs(x);
            if (ax <= 0.75f) return x;
            float excess = ax - 0.75f;
            float limited = 0.75f + (0.22f * excess) / (0.22f + excess);
            return x < 0f ? -limited : limited;
        }

        @Override
        public void queueInput(java.nio.ByteBuffer inputBuffer) {
            int inCh = inputAudioFormat.channelCount;
            int outCh = outputAudioFormat.channelCount;
            int frames = inputBuffer.remaining() / (inCh * 2);
            if (frames <= 0) return;

            final int lvl = soundLevelMode;
            final int dlgDb = soundDialogueBoostDb;
            final int volDb = soundVolumeBoostDb;
            final boolean active = (lvl != SOUND_LEVEL_OFF || dlgDb > 0 || volDb > 0);

            java.nio.ByteBuffer out = replaceOutputBuffer(frames * outCh * 2);

            if (!active && inCh == outCh) {
                int bytes = frames * inCh * 2;
                int oldLimit = inputBuffer.limit();
                inputBuffer.limit(inputBuffer.position() + bytes);
                out.put(inputBuffer);
                inputBuffer.limit(oldLimit);
                out.flip();
                return;
            }

            // Dialogue Boost (0-12 dB): lift Center + trim L/R & Surrounds so limiter keeps real separation
            final float dlgCenterGain = dlgDb > 0 ? (float) Math.pow(10.0, (dlgDb * 0.50) / 20.0) : 1.0f;
            final float dlgBgDuck = dlgDb > 0 ? (1.0f / (1.0f + 0.085f * dlgDb)) : 1.0f;
            final float volLin = volDb > 0 ? (float) Math.pow(10.0, volDb / 20.0) : 1.0f;

            // Channel weights for 5.1 / 7.1 -> 2.0
            final float baseLR, baseC, baseSur, baseLfe;
            if (!active) {
                baseLR = 0.70f; baseC = 0.50f; baseSur = 0.38f; baseLfe = 0.20f;
            } else if (lvl == SOUND_LEVEL_BALANCED) {
                baseLR = 0.65f; baseC = 0.72f; baseSur = 0.32f; baseLfe = 0.18f;
            } else if (lvl == SOUND_LEVEL_NIGHT) {
                baseLR = 0.55f; baseC = 0.80f; baseSur = 0.22f; baseLfe = 0.05f;
            } else {
                baseLR = 0.70f; baseC = 0.58f; baseSur = 0.40f; baseLfe = 0.20f;
            }
            final float wLR = baseLR * dlgBgDuck;
            final float wC = baseC * dlgCenterGain;
            final float wSur = baseSur * dlgBgDuck;
            final float wLfe = baseLfe * dlgBgDuck;

            // Mid/Side weights for 2.0 Stereo
            final float baseMid = (lvl == SOUND_LEVEL_NIGHT ? 1.15f : (lvl == SOUND_LEVEL_BALANCED ? 1.08f : 1.0f));
            final float baseSide = (lvl == SOUND_LEVEL_NIGHT ? 0.70f : (lvl == SOUND_LEVEL_BALANCED ? 0.85f : 1.0f));
            final float midGain = baseMid * (dlgDb > 0 ? (float) Math.pow(10.0, (dlgDb * 0.45) / 20.0) : 1.0f);
            final float sideGain = baseSide * (dlgDb > 0 ? (1.0f / (1.0f + 0.14f * dlgDb)) : 1.0f);

            for (int i = 0; i < frames; i++) {
                float l, r;
                if (inCh == 1) {
                    l = inputBuffer.getShort() * INV_32768 * dlgCenterGain;
                    r = l;
                } else if (inCh == 2) {
                    float fl = inputBuffer.getShort() * INV_32768;
                    float fr = inputBuffer.getShort() * INV_32768;
                    if (active) {
                        float mid = 0.5f * (fl + fr) * midGain;
                        float side = 0.5f * (fl - fr) * sideGain;
                        l = mid + side;
                        r = mid - side;
                    } else {
                        l = fl;
                        r = fr;
                    }
                } else {
                    float fl = inputBuffer.getShort() * INV_32768;
                    float fr = inputBuffer.getShort() * INV_32768;
                    float fc = inputBuffer.getShort() * INV_32768;
                    float lfe = inCh >= 4 ? inputBuffer.getShort() * INV_32768 : 0f;
                    float sl = 0f, sr = 0f, bl = 0f, br = 0f;
                    if (inCh == 5) {
                        sl = inputBuffer.getShort() * INV_32768;
                        sr = sl;
                    } else if (inCh == 6) {
                        sl = inputBuffer.getShort() * INV_32768;
                        sr = inputBuffer.getShort() * INV_32768;
                    } else if (inCh == 7) {
                        bl = inputBuffer.getShort() * INV_32768;
                        sl = inputBuffer.getShort() * INV_32768;
                        sr = inputBuffer.getShort() * INV_32768;
                    } else if (inCh >= 8) {
                        bl = inputBuffer.getShort() * INV_32768;
                        br = inputBuffer.getShort() * INV_32768;
                        sl = inputBuffer.getShort() * INV_32768;
                        sr = inputBuffer.getShort() * INV_32768;
                        for (int c = 8; c < inCh; c++) inputBuffer.getShort();
                    }
                    l = fl * wLR + fc * wC + sl * wSur + bl * (wSur * 0.7f) + lfe * wLfe;
                    r = fr * wLR + fc * wC + sr * wSur + br * (wSur * 0.7f) + lfe * wLfe;
                }

                // Night Mode 100 Hz high-pass filter
                if (lvl == SOUND_LEVEL_NIGHT) {
                    float yL = hpAlpha * (hpPrevOutL + l - hpPrevInL);
                    hpPrevInL = l;
                    hpPrevOutL = yL;
                    l = yL;
                    if (outCh == 2) {
                        float yR = hpAlpha * (hpPrevOutR + r - hpPrevInR);
                        hpPrevInR = r;
                        hpPrevOutR = yR;
                        r = yR;
                    }
                }

                // Smooth DRC with noise-gate floor
                if (lvl == SOUND_LEVEL_BALANCED) {
                    float peak = Math.max(Math.abs(l), Math.abs(r));
                    float coeff = (peak > env) ? atkBalanced : relBalanced;
                    env = coeff * env + (1.0f - coeff) * peak;
                    float gate = Math.max(0f, Math.min(1f, (env - 0.004f) / 0.016f));
                    float makeup = 1.0f + 0.45f * gate;
                    float comp = (env > 0.25f) ? ((0.25f + (env - 0.25f) / 3.0f) / env) : 1.0f;
                    float g = comp * makeup;
                    l *= g;
                    r *= g;
                } else if (lvl == SOUND_LEVEL_NIGHT) {
                    float peak = Math.max(Math.abs(l), Math.abs(r));
                    float coeff = (peak > env) ? atkNight : relNight;
                    env = coeff * env + (1.0f - coeff) * peak;
                    float gate = Math.max(0f, Math.min(1f, (env - 0.004f) / 0.016f));
                    float makeup = 1.0f + 1.00f * gate;
                    float comp = (env > 0.16f) ? ((0.16f + (env - 0.16f) / 6.0f) / env) : 1.0f;
                    float g = comp * makeup;
                    l *= g;
                    r *= g;
                }

                // Safe Volume Boost + C1 Soft Limiter
                l = softLimit(l * volLin);
                if (outCh == 1) {
                    out.putShort((short) Math.max(-32768, Math.min(32767, (int) (l * 32767.0f))));
                } else {
                    r = softLimit(r * volLin);
                    out.putShort((short) Math.max(-32768, Math.min(32767, (int) (l * 32767.0f))));
                    out.putShort((short) Math.max(-32768, Math.min(32767, (int) (r * 32767.0f))));
                }
            }
            out.flip();
        }
    }

    private void showSubtitleTrackDialog() {
        if (player == null) return;
        final List<androidx.media3.common.Tracks.Group> groups = new ArrayList<>();
        final List<Integer> trackIndices = new ArrayList<>();
        final List<CharSequence> labels = new ArrayList<>();
        int selectedIndex = -1;

        for (androidx.media3.common.Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() == C.TRACK_TYPE_TEXT) {
                for (int i = 0; i < group.length; i++) {
                    Format f = group.getTrackFormat(i);
                    String rawLabel = f.label != null ? f.label.trim() : "";
                    String langName = resolveTrackLanguageName(f.language);

                    String titleLine;
                    boolean showLangInSub = false;
                    if (!rawLabel.isEmpty()) {
                        titleLine = rawLabel;
                        showLangInSub = !langName.isEmpty()
                                && !rawLabel.toLowerCase(java.util.Locale.US)
                                        .contains(langName.toLowerCase(java.util.Locale.US));
                    } else if (!langName.isEmpty()) {
                        titleLine = langName;
                    } else {
                        titleLine = "Subtitle " + (groups.size() + 1);
                    }

                    StringBuilder sub = new StringBuilder();
                    if (showLangInSub) sub.append(langName);
                    String mimeAndCodecs = ((f.sampleMimeType != null ? f.sampleMimeType : "")
                            + " " + (f.codecs != null ? f.codecs : "")).toLowerCase(java.util.Locale.US);
                    String fmt = null;
                    if (mimeAndCodecs.contains("subrip") || mimeAndCodecs.contains("srt")) fmt = "SRT";
                    else if (mimeAndCodecs.contains("ssa") || mimeAndCodecs.contains("ass")) fmt = "ASS";
                    else if (mimeAndCodecs.contains("pgs")) fmt = "PGS";
                    else if (mimeAndCodecs.contains("vtt")) fmt = "VTT";
                    else if (mimeAndCodecs.contains("ttml")) fmt = "TTML";
                    else if (mimeAndCodecs.contains("tx3g")) fmt = "TX3G";
                    else if (mimeAndCodecs.contains("dvb")) fmt = "DVB";
                    else if (mimeAndCodecs.contains("vobsub")) fmt = "VobSub";
                    else if (mimeAndCodecs.contains("cea-608") || mimeAndCodecs.contains("cea-708")) fmt = "CC";
                    if (fmt != null) {
                        if (sub.length() > 0) sub.append(" • ");
                        sub.append(fmt);
                    }
                    if ((f.selectionFlags & C.SELECTION_FLAG_FORCED) != 0) {
                        if (sub.length() > 0) sub.append(" • ");
                        sub.append("Forced");
                    }

                    if (group.isTrackSelected(i)) {
                        selectedIndex = labels.size();
                    }
                    groups.add(group);
                    trackIndices.add(i);
                    labels.add(formatTwoLineItem(titleLine, sub.toString(), android.graphics.Color.parseColor("#B0BEC5")));
                }
            }
        }

        labels.add("Off (Disable Subtitles)");
        if (selectedIndex < 0) selectedIndex = labels.size() - 1;

        new android.app.AlertDialog.Builder(this)
                .setTitle("Subtitles")
                .setSingleChoiceItems(labels.toArray(new CharSequence[0]), selectedIndex, (dialog, which) -> {
                    if (which == labels.size() - 1) {
                        if (trackSelector != null) {
                            trackSelector.setParameters(trackSelector.buildUponParameters()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
                        }
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
                        saveVideoSubtitlePreference(true, "", "", -1);
                    } else {
                        androidx.media3.common.Tracks.Group g = groups.get(which);
                        int idx = trackIndices.get(which);
                        Format f = g.getTrackFormat(idx);
                        TrackSelectionOverride override = new TrackSelectionOverride(g.getMediaTrackGroup(), idx);
                        if (trackSelector != null) {
                            trackSelector.setParameters(trackSelector.buildUponParameters()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .setOverrideForType(override).build());
                        }
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setOverrideForType(override).build());
                        saveVideoSubtitlePreference(false,
                                f.language != null ? f.language : "",
                                f.label != null ? f.label : "",
                                which);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveVideoSubtitlePreference(boolean disabled, String lang, String label, int flatIdx) {
        String key = getAudioPrefKey();
        if (key == null) return;
        getSharedPreferences("jsplayer_video_sub", MODE_PRIVATE)
                .edit()
                .putBoolean("sub_has_" + key, true)
                .putBoolean("sub_off_" + key, disabled)
                .putString("sub_lang_" + key, lang)
                .putString("sub_label_" + key, label)
                .putInt("sub_idx_" + key, flatIdx)
                .commit();
    }

    private void restoreVideoSubtitleTrackSelection() {
        if (player == null) return;
        String key = getAudioPrefKey();
        if (key == null) return;
        android.content.SharedPreferences sp = getSharedPreferences("jsplayer_video_sub", MODE_PRIVATE);
        if (!sp.getBoolean("sub_has_" + key, false)) return;

        if (sp.getBoolean("sub_off_" + key, false)) {
            if (trackSelector != null) {
                trackSelector.setParameters(trackSelector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
            }
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
            return;
        }

        String savedLang = sp.getString("sub_lang_" + key, "");
        String savedLabel = sp.getString("sub_label_" + key, "");
        int savedIdx = sp.getInt("sub_idx_" + key, -1);

        androidx.media3.common.Tracks.Group matchGroup = null;
        int matchIdx = -1;
        androidx.media3.common.Tracks.Group fallbackGroup = null;
        int fallbackIdx = -1;
        int flat = 0;

        for (androidx.media3.common.Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() == C.TRACK_TYPE_TEXT) {
                for (int i = 0; i < group.length; i++) {
                    Format f = group.getTrackFormat(i);
                    String l = f.language != null ? f.language : "";
                    String lb = f.label != null ? f.label : "";
                    if (flat == savedIdx) {
                        fallbackGroup = group;
                        fallbackIdx = i;
                    }
                    if (l.equalsIgnoreCase(savedLang) && lb.equalsIgnoreCase(savedLabel)) {
                        matchGroup = group;
                        matchIdx = i;
                        break;
                    }
                    flat++;
                }
            }
            if (matchGroup != null) break;
        }

        androidx.media3.common.Tracks.Group targetGroup = matchGroup != null ? matchGroup : fallbackGroup;
        int targetIdx = matchGroup != null ? matchIdx : fallbackIdx;
        if (targetGroup != null && targetIdx >= 0) {
            TrackSelectionOverride override = new TrackSelectionOverride(targetGroup.getMediaTrackGroup(), targetIdx);
            if (trackSelector != null) {
                trackSelector.setParameters(trackSelector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setOverrideForType(override).build());
            }
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setOverrideForType(override).build());
        }
    }

    private String getResumeKey(Uri uri) {
        return getResumeKey(uri, null);
    }

    private String getResumeKey(Uri uri, @androidx.annotation.Nullable CharSequence explicitTitle) {
        if (uri == null) return null;
        String name = null;
        if (explicitTitle != null && explicitTitle.length() > 0) {
            name = explicitTitle.toString().trim();
        } else if (player != null && player.getCurrentMediaItem() != null
                && player.getCurrentMediaItem().localConfiguration != null
                && uri.equals(player.getCurrentMediaItem().localConfiguration.uri)
                && player.getCurrentMediaItem().mediaMetadata != null
                && player.getCurrentMediaItem().mediaMetadata.title != null
                && player.getCurrentMediaItem().mediaMetadata.title.length() > 0) {
            name = player.getCurrentMediaItem().mediaMetadata.title.toString().trim();
        }
        if (name == null || name.isEmpty()) {
            name = Utils.getFileName(this, uri);
        }
        if (name == null || name.isEmpty()) {
            name = uri.getLastPathSegment();
        }
        if (name == null || name.isEmpty()) {
            name = uri.toString();
        }
        name = Uri.decode(name);
        int slash = name.lastIndexOf('/');
        if (slash >= 0 && slash < name.length() - 1) {
            name = name.substring(slash + 1);
        }
        return name;
    }

    private long getSavedVideoResumePos(Uri uri) {
        if (uri == null) return 0L;
        android.content.SharedPreferences rsp = getSharedPreferences("jsplayer_resume", MODE_PRIVATE);
        String key = getResumeKey(uri);
        long pos = key != null ? rsp.getLong("fn_" + key, 0L) : 0L;
        if (pos <= 0L) {
            pos = rsp.getLong(uri.toString(), 0L);
        }
        return pos;
    }

    private void saveVideoResumePosition() {
        if (isResumeDialogOpen) return;
        Uri uri = getActiveMediaUri();
        if (player == null || uri == null || isAudioUri(uri)) return;
        long pos = player.getCurrentPosition();
        long dur = player.getDuration();
        String key = getResumeKey(uri);
        android.content.SharedPreferences.Editor ed = getSharedPreferences("jsplayer_resume", MODE_PRIVATE).edit();
        if (pos > 5000 && (dur <= 0 || pos < dur - 10000)) {
            if (key != null) ed.putLong("fn_" + key, pos);
            ed.putLong(uri.toString(), pos);
            ed.commit();
        } else if (dur > 0 && pos >= dur - 10000) {
            if (key != null) ed.remove("fn_" + key);
            ed.remove(uri.toString());
            ed.commit();
        }
    }

    private boolean hasSavedVideoResume() {
        if (suppressResumeDialogOnce) return false;
        Uri uri = getActiveMediaUri();
        if (uri == null || isAudioUri(uri)) return false;
        return getSavedVideoResumePos(uri) > 5000;
    }

    private void saveVideoResumeForUri(Uri uri, @androidx.annotation.Nullable CharSequence itemTitle, long posMs) {
        if (uri == null || isAudioUri(uri) || posMs <= 5000) return;
        String key = getResumeKey(uri, itemTitle);
        android.content.SharedPreferences.Editor ed = getSharedPreferences("jsplayer_resume", MODE_PRIVATE).edit();
        if (key != null && !key.isEmpty()) ed.putLong("fn_" + key, posMs);
        ed.putLong(uri.toString(), posMs);
        ed.commit();
    }

    private void clearVideoResumeForUri(Uri uri) {
        clearVideoResumeForUri(uri, null);
    }

    private void clearVideoResumeForUri(Uri uri, @androidx.annotation.Nullable CharSequence itemTitle) {
        if (uri == null || isAudioUri(uri)) return;
        String key = getResumeKey(uri, itemTitle);
        android.content.SharedPreferences.Editor ed = getSharedPreferences("jsplayer_resume", MODE_PRIVATE).edit();
        if (key != null && !key.isEmpty()) ed.remove("fn_" + key);
        ed.remove(uri.toString());
        ed.commit();
    }
    private void loadSoundPrefsForCurrentKey() {
        android.content.SharedPreferences sp = getSharedPreferences("jsplayer_sound_prefs", MODE_PRIVATE);
        String key = getAudioPrefKey();
        if (key != null && !key.isEmpty() && sp.getBoolean("v_has_" + key, false)) {
            soundApplyGlobal = false;
            soundLevelMode = sp.getInt("v_level_" + key, SOUND_LEVEL_OFF);
            soundDialogueBoostDb = sp.getInt("v_dlg_" + key, 0);
            soundVolumeBoostDb = sp.getInt("v_vol_" + key, 0);
        } else {
            soundApplyGlobal = true;
            soundLevelMode = sp.getInt("g_level", SOUND_LEVEL_OFF);
            soundDialogueBoostDb = sp.getInt("g_dlg", 0);
            soundVolumeBoostDb = sp.getInt("g_vol", 0);
        }
    }

    private void checkAndShowVideoResumeDialog() {
        if (suppressResumeDialogOnce) {
            suppressResumeDialogOnce = false;
            resumeDialogShownForCurrentItem = true;
            return;
        }
        if (resumeDialogShownForCurrentItem || (activeResumeDialog != null && activeResumeDialog.isShowing())) return;
        Uri uri = getActiveMediaUri();
        if (player == null || uri == null || isAudioUri(uri)) return;

        long savedPos = getSavedVideoResumePos(uri);
        if (savedPos <= 5000) return;

        resumeDialogShownForCurrentItem = true;
        isResumeDialogOpen = true;
        player.setPlayWhenReady(false);
        player.pause();

        activeResumeDialog = showGlassResumeDialog(savedPos,
                () -> {
                    activeResumeDialog = null;
                    isResumeDialogOpen = false;
                    if (player != null) {
                        player.seekTo(savedPos);
                        player.setPlayWhenReady(true);
                        player.play();
                    }
                },
                () -> {
                    activeResumeDialog = null;
                    isResumeDialogOpen = false;
                    clearVideoResumeForUri(uri);
                    if (player != null) {
                        player.seekTo(0);
                        player.setPlayWhenReady(true);
                        player.play();
                    }
                },
                () -> {
                    activeResumeDialog = null;
                    // Keep isResumeDialogOpen = true during finish() so teardown does not overwrite saved time
                    finish();
                });
    }

    private android.app.Dialog showGlassResumeDialog(long resumePosMs, Runnable onResume, Runnable onStartOver, Runnable onCancel) {
        final float d = getResources().getDisplayMetrics().density;
        final android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding((int) (28 * d), (int) (26 * d), (int) (28 * d), (int) (22 * d));
        android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
        cardBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(24 * d);
        cardBg.setColor(android.graphics.Color.parseColor("#D9181E24"));
        cardBg.setStroke((int) (1 * d), android.graphics.Color.parseColor("#33FFFFFF"));
        card.setBackground(cardBg);

        TextView title = new TextView(this);
        title.setText("Resume playback?");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(title);

        long sec = resumePosMs / 1000;
        String timeStr = String.format(java.util.Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
        TextView sub = new TextView(this);
        sub.setText("You stopped at " + timeStr);
        sub.setTextColor(android.graphics.Color.parseColor("#CCFFFFFF"));
        sub.setTextSize(15);
        sub.setPadding(0, (int) (8 * d), 0, (int) (36 * d));
        card.addView(sub);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        TextView btnStartOver = makeResumePill("Start over", d);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.setMarginEnd((int) (12 * d));
        btnRow.addView(btnStartOver, sLp);

        TextView btnResume = makeResumePill("Resume", d);
        btnRow.addView(btnResume);
        card.addView(btnRow);

        btnStartOver.setOnClickListener(v -> {
            dialog.dismiss();
            if (onStartOver != null) onStartOver.run();
        });
        btnResume.setOnClickListener(v -> {
            dialog.dismiss();
            if (onResume != null) onResume.run();
        });
        dialog.setOnCancelListener(d1 -> {
            if (onCancel != null) onCancel.run();
        });

        dialog.setContentView(card);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout((int) (460 * d), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setGravity(Gravity.CENTER);
            dialog.getWindow().setDimAmount(0.45f);
        }

        dialog.show();
        btnResume.requestFocus();
        return dialog;
    }

    private TextView makeResumePill(String label, float d) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(14);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding((int) (24 * d), (int) (11 * d), (int) (24 * d), (int) (11 * d));
        btn.setMinWidth((int) (118 * d));
        btn.setFocusable(true);
        btn.setClickable(true);

        android.graphics.drawable.GradientDrawable unfocusedBg = new android.graphics.drawable.GradientDrawable();
        unfocusedBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        unfocusedBg.setCornerRadius(28 * d);
        unfocusedBg.setColor(android.graphics.Color.parseColor("#26FFFFFF"));
        unfocusedBg.setStroke((int) (1.2f * d), android.graphics.Color.parseColor("#88FFFFFF"));

        android.graphics.drawable.GradientDrawable focusedBg = new android.graphics.drawable.GradientDrawable();
        focusedBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        focusedBg.setCornerRadius(28 * d);
        focusedBg.setColor(Color.WHITE);

        btn.setBackground(unfocusedBg);
        btn.setTextColor(Color.WHITE);

        btn.setOnFocusChangeListener((v, hasFocus) -> {
            btn.setBackground(hasFocus ? focusedBg : unfocusedBg);
            btn.setTextColor(hasFocus ? android.graphics.Color.parseColor("#14181D") : Color.WHITE);
            btn.animate().scaleX(hasFocus ? 1.05f : 1f).scaleY(hasFocus ? 1.05f : 1f).setDuration(100).start();
        });
        return btn;
    }
    
    private final Runnable liveSkipRunnable = new Runnable() {
        @Override
        public void run() {
            if (player != null && haveMedia && !liveSkipSegments.isEmpty() && btnSkipSegment != null) {
                long pos = player.getCurrentPosition();
                IntroSkipHelper.SkipSegment match = null;
                for (IntroSkipHelper.SkipSegment seg : liveSkipSegments) {
                    if (pos >= seg.startMs && pos < seg.endMs
                            && !dismissedSkipSegments.contains(seg.uniqueId())) {
                        match = seg;
                        break;
                    }
                }
                if (segmentBarDrawable != null && player.getDuration() > 0) {
                    segmentBarDrawable.update(liveSkipSegments, player.getDuration());
                }
                if (match != null) {
                    boolean newlyShown = (activeSkipSegment == null
                            || !activeSkipSegment.uniqueId().equals(match.uniqueId()));
                    activeSkipSegment = match;
                    if (newlyShown || btnSkipSegment.getVisibility() != View.VISIBLE) {
                        final IntroSkipHelper.SkipSegment segToHide = match;
                        btnSkipSegment.setAccentColor(0xFF00E5FF); btnSkipSegment.showWithCountdown(match.label, 4000L, () -> {
                            // Auto-dismiss after 5s ring finishes (swap to btnSkipSegment.performClick() to auto-skip)
                            dismissedSkipSegments.add(segToHide.uniqueId());
                            activeSkipSegment = null;
                            btnSkipSegment.hideAndReset();
                        });
                        btnSkipSegment.bringToFront();
                        btnSkipSegment.postDelayed(() -> {
                            if (btnSkipSegment.getVisibility() == View.VISIBLE) {
                                btnSkipSegment.bringToFront();
                                btnSkipSegment.requestFocus();
                            }
                        }, 150);
                    }
                } else if (btnSkipSegment.getVisibility() == View.VISIBLE) {
                    activeSkipSegment = null;
                    btnSkipSegment.hideAndReset();
                }
            }
            liveSkipHandler.postDelayed(this, 750);
        }
    };

    private void startLiveSkipLookup(boolean forceRefresh) {
        liveSkipHandler.removeCallbacks(liveSkipRunnable);
        liveSkipSegments.clear();
        dismissedSkipSegments.clear();
        activeSkipSegment = null;
        if (btnSkipSegment != null) btnSkipSegment.hideAndReset();
        if (segmentBarDrawable != null) segmentBarDrawable.update(null, 0L);

        if (mPrefs == null || mPrefs.mediaUri == null) return;
        String fallbackTitle = getIntent() != null ? getIntent().getStringExtra("title") : null;
        currentSkipMediaFilename = IntroSkipHelper.extractFilename(mPrefs.mediaUri, fallbackTitle);
        if (currentSkipMediaFilename.isEmpty()) return;

        IntroSkipHelper.fetchSegmentsAsync(this, currentSkipMediaFilename, forceRefresh, (imdbId, segments) -> {
            if (isFinishing() || isDestroyed()) return;
            currentSkipImdbId = imdbId != null ? imdbId : "";
            liveSkipSegments.clear();
            if (segments != null && !segments.isEmpty()) {
                liveSkipSegments.addAll(segments);
                liveSkipHandler.removeCallbacks(liveSkipRunnable);
                liveSkipHandler.post(liveSkipRunnable);
            }
        });
    }

    private void showSetImdbIdDialog() {
        final float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView hint = new TextView(this);
        hint.setText("Enter IMDb ID (e.g. tt3322312) for:\n" + currentSkipMediaFilename);
        hint.setTextColor(Color.parseColor("#90A4AE"));
        hint.setTextSize(13);
        hint.setPadding(0, 0, 0, (int) (10 * d));
        box.addView(hint);

        android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("tt3322312");
        et.setText(currentSkipImdbId);
        et.setHintTextColor(Color.parseColor("#607D8B"));
        et.setTextColor(Color.WHITE);
        et.setTextSize(14);
        et.setSingleLine(true);
        et.setBackgroundResource(R.drawable.tv_card_bg);
        et.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        box.addView(et, new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView btnSave = new TextView(this);
        btnSave.setText("Save & Fetch Skip Timestamps");
        btnSave.setTextColor(Color.parseColor("#00E5FF"));
        btnSave.setTextSize(14);
        btnSave.setTypeface(Typeface.DEFAULT_BOLD);
        btnSave.setGravity(Gravity.CENTER);
        btnSave.setBackgroundResource(R.drawable.tv_card_bg);
        btnSave.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));
        btnSave.setFocusable(true);
        btnSave.setClickable(true);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = (int) (14 * d);
        box.addView(btnSave, bLp);

        final android.app.Dialog[] dlg = new android.app.Dialog[1];
        btnSave.setOnClickListener(v -> {
            String id = et.getText().toString().trim();
            if (id.matches("(?i)tt\\d{7,8}")) {
                IntroSkipHelper.saveManualImdbId(this, currentSkipMediaFilename, id);
                if (dlg[0] != null) dlg[0].dismiss();
                Utils.showText(playerView, "IMDb ID saved — fetching skip segments...", 2000);
                startLiveSkipLookup(true);
            } else {
                Utils.showText(playerView, "Invalid format (use tt followed by 7-8 digits)", 2000);
            }
        });

        dlg[0] = TvPlayerDrawer.showCenterModal(this, "Set IMDb ID (Skip Intro)", box, 560);
        et.requestFocus();
    }    
}

package com.ugur.phonepclauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.view.MotionEvent;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.view.inputmethod.EditorInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public class MainActivity extends Activity {
    private static final int PAGE_DECK = 1;
    private static final int PAGE_MEDIA = 2;
    private static final int PAGE_CONTROL = 3;
    private static final int PAGE_PC = 4;
    private static final int[] SWIPE_PAGE_ORDER = {
            PAGE_DECK, PAGE_MEDIA, PAGE_CONTROL, PAGE_PC
    };
    private static final String STATE_CURRENT_PAGE = "current_page";
    private static final String STATE_MORE_APPS = "more_apps_expanded";
    private static final String PREFS_CONNECTION = "connection";
    private static final String PREFS_VISUAL = "visual";
    private static final String PREF_BACKGROUND_BRIGHTNESS = "background_brightness";
    private static final String PREF_PANEL_TRANSPARENCY = "panel_transparency";
    private static final String PREF_BACKGROUND_IMAGE_URI = "background_image_uri";
    private static final int BACKGROUND_IMAGE_REQUEST = 1002;
    private static final int CAMERA_PERMISSION_REQUEST = 1003;
    private static final int QR_SCAN_REQUEST = 1004;
    private static final String PREF_LAND_APP_ORDER = "land_app_order_v2";
    private static final String PREF_PC_HOST = "pc_host";
    private static final String PREF_PC_PORT = "pc_port";
    // Bearer token yalnızca kullanıcı tarafından girilir; APK'ya derlenmez.
    // Yalnızca eşleşen host+port çifti için saklanır ve gönderilir.
    private static final String PREFS_PAIR_TOKEN = "pair_token";
    private static final String PREF_TOKEN_HOST = "token_host";
    private static final String PREF_TOKEN_PORT = "token_port";
    private static final String PREF_TOKEN_VALUE = "token_value";
    private static final int DEFAULT_SERVER_PORT = 8765;
    private static final int DISCOVERY_PORT = 8766;
    private static final String DISCOVERY_MESSAGE = "PHONE_PC_BRIDGE_DISCOVER";
    // Sabit IP yok; bağlantı yalnızca QR eşleşmesi veya yerel ağ keşfi ile kurulur.
    private static final String[] SERVER_IPS = {};
    private TextView statusText;
    private TextView nowPlayingText;
    private TextView nowPlayingSourceText;
    private ProgressBar mediaProgress;
    private TextView mediaPositionText;
    private TextView mediaDurationText;
    private TextView deckNowPlayingTitle;
    private TextView deckNowPlayingSub;
    private ProgressBar deckMediaProgress;
    private Button deckPlayPause;
    private Button heroPlayPause;
    private boolean hasMediaTimeline;
    private TextView actionText;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable hideActionToast = () -> {
        if (actionText != null) {
            actionText.setVisibility(View.GONE);
        }
    };
    private boolean moreAppsExpanded = false;
    // Landscape Xeneon-style deck views (null in portrait placeholder)
    private View landscapeDeck;
    private boolean hasLandscapeDeck = false;
    private TextView flipH1, flipH2, flipM1, flipM2, flipS1, flipS2;
    private TextView flipColon1, flipColon2;
    private TextView landDateLine, landWeekdayText, landDayNumText, landMonthYearText;
    private MiniCalendarView landMiniCalendar;
    private TextView landStatusChip;
    private ProgressBar landCpuBar, landRamBar, landMediaProgress;
    private TextView landCpuText, landRamText, landRamDetailText;
    private TextView landMediaTitle, landMediaSub, landMediaPos, landMediaDur;
    private Button landPlayPause;
    private boolean clockColonVisible = true;
    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateClockUi();
            if (isLandscapeDeckActive()) {
                uiHandler.postDelayed(this, 1000);
            }
        }
    };
    private TextView cpuText;
    private TextView ramText;
    private TextView microphoneText;
    private TextView obsStateText;
    private TextView outputVolumeText;
    private TextView inputVolumeText;
    private ProgressBar cpuProgress;
    private ProgressBar ramProgress;
    private SeekBar outputVolume;
    private SeekBar inputVolume;
    private GridLayout obsScenesContainer;
    private View pairingGateOverlay;
    private EditText gateEndpointInput;
    private EditText gateTokenInput;
    private TextView gateStatusText;
    private ScrollView rootScroll;
    private TextView pageTitle;
    private GestureDetector pageSwipeDetector;
    private boolean pageSwipeBlocked;
    private EditText pcEndpointInput;
    private EditText pcTokenInput;
    private TextView pcEndpointText;
    private SeekBar backgroundBrightnessSeek;
    private SeekBar panelTransparencySeek;
    private Button deckEditToggleButton;
    private boolean deckEditMode;
    private ImageButton[] landAppButtons;
    private String[] landAppOrder;
    private LinearLayout appScrollRow;
    private LinearLayout appScrollContent;
    private int appTileWidth;
    private final ArrayList<String> addedAppActions = new ArrayList<>();
    private static final String PREF_ADDED_APP_ACTIONS = "added_app_actions";
    private static final String PREF_ADDED_APP_NAMES = "added_app_names";
    private static final String PREF_CUSTOM_LINKS = "custom_links";
    private static final String[] ADDABLE_APP_ACTIONS = {
            "steam", "spotify", "youtube_music", "browser", "wake", "screenshot"
    };
    private static final String[] ADDABLE_APP_LABELS = {
            "Steam", "Spotify", "YouTube Music", "Tarayıcı", "PC Uyandır", "Ekran görüntüsü"
    };
    private final Map<String, View> deckTileViews = new HashMap<>();
    private LinearLayout deckRunningAppsList;
    private LinearLayout landRunningAppsList;
    private View landRunningAppsPanel;
    private static final String[] DECK_TILE_KEYS = {"telemetry", "media", "calendar", "quick", "apps", "nav"};
    private static final int[] DECK_TILE_IDS = {
            R.id.landTelemetryCard, R.id.landMediaCard, R.id.landCalendarCard,
            R.id.landQuickGroup, R.id.landAppsGroup, R.id.landNavGroup
    };
    private static final String[] DEFAULT_LAND_APP_ORDER = {
            "steam", "spotify", "youtube_music", "youtube", "discord", "obs",
            "firefox", "vscode", "terminal", "github", "obsidian", "wallpaper_engine"
    };
    private static final int[] LAND_APP_BUTTON_IDS = {
            R.id.landAppSteam, R.id.landAppSpotify, R.id.landAppYtMusic, R.id.landAppYoutube,
            R.id.landAppDiscord, R.id.landAppObs, R.id.landAppFirefox, R.id.landAppVscode,
            R.id.landAppTerminal, R.id.landAppGithub, R.id.landAppObsidian, R.id.landAppWallpaper
    };
    private static final int[] LAND_APP_DRAWABLES = {
            R.drawable.ic_steam, R.drawable.ic_spotify, R.drawable.ic_youtube_music, R.drawable.ic_youtube,
            R.drawable.logo_discord, R.drawable.logo_obs, R.drawable.logo_firefox, R.drawable.logo_vscode,
            R.drawable.ic_terminal, R.drawable.ic_github, R.drawable.logo_obsidian, R.drawable.ic_wallpaper_engine
    };
    private EditText keyboardInput;
    private int currentPage = PAGE_DECK;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService statusScheduler = Executors.newScheduledThreadPool(1);
    // Fare trafiği durum sorgularından ayrı kuyrukta gider; gecikme birikmez.
    private final ExecutorService mouseExecutor = Executors.newSingleThreadExecutor();
    // Kullanıcı eylemleri (düğmeler, ses, OBS) durum yoklamalarının arkasında beklemez.
    private final ExecutorService actionExecutor = Executors.newSingleThreadExecutor();
    private final Object mouseLock = new Object();
    private int mousePendingDx;
    private int mousePendingDy;
    private boolean mouseSenderActive;
    private volatile String preferredServerIp;
    private volatile String pairedServerIp;
    private volatile int pairedServerPort = DEFAULT_SERVER_PORT;
    private volatile String discoveredTetherIp;
    private volatile long lastTetherScanAt = -100000;
    private final AtomicBoolean tetherScanRunning = new AtomicBoolean(false);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        statusText = findViewById(R.id.statusText);
        nowPlayingText = findViewById(R.id.nowPlayingText);
        nowPlayingSourceText = findViewById(R.id.nowPlayingSourceText);
        mediaProgress = findViewById(R.id.mediaProgress);
        mediaPositionText = findViewById(R.id.mediaPositionText);
        mediaDurationText = findViewById(R.id.mediaDurationText);
        deckNowPlayingTitle = findViewById(R.id.deckNowPlayingTitle);
        deckNowPlayingSub = findViewById(R.id.deckNowPlayingSub);
        deckMediaProgress = findViewById(R.id.deckMediaProgress);
        deckPlayPause = findViewById(R.id.deckPlayPause);
        heroPlayPause = findViewById(R.id.key20);
        actionText = findViewById(R.id.actionText);
        cpuText = findViewById(R.id.cpuText);
        ramText = findViewById(R.id.ramText);
        microphoneText = findViewById(R.id.microphoneText);
        obsStateText = findViewById(R.id.obsStateText);
        outputVolumeText = findViewById(R.id.outputVolumeText);
        inputVolumeText = findViewById(R.id.inputVolumeText);
        cpuProgress = findViewById(R.id.cpuProgress);
        ramProgress = findViewById(R.id.ramProgress);
        outputVolume = findViewById(R.id.outputVolume);
        inputVolume = findViewById(R.id.inputVolume);
        obsScenesContainer = findViewById(R.id.obsScenesContainer);
        pairingGateOverlay = findViewById(R.id.pairingGateOverlay);
        gateEndpointInput = findViewById(R.id.gateEndpointInput);
        gateTokenInput = findViewById(R.id.gateTokenInput);
        gateStatusText = findViewById(R.id.gateStatusText);
        rootScroll = findViewById(R.id.rootScroll);
        pageTitle = findViewById(R.id.pageTitle);
        compactAppTiles();
        setupPageSwipe();
        setupBottomNav();
        setupLandscapeDeck();
        setupPortraitAppSection();
        setupDeckTileEditor();
        findViewById(R.id.deckNowPlaying).setOnClickListener(view -> showTab(PAGE_MEDIA));
        pcEndpointInput = findViewById(R.id.pcEndpointInput);
        pcEndpointText = findViewById(R.id.pcEndpointText);
        pcTokenInput = findViewById(R.id.pcTokenInput);
        backgroundBrightnessSeek = findViewById(R.id.backgroundBrightnessSeek);
        panelTransparencySeek = findViewById(R.id.panelTransparencySeek);
        deckEditToggleButton = findViewById(R.id.deckEditToggleButton);
        findViewById(R.id.deckEditResetButton).setOnClickListener(view -> resetLandscapeAppOrder());
        deckEditToggleButton.setOnClickListener(view -> setDeckEditMode(!deckEditMode));
        setupVisualSettings();
        loadPairedEndpoint();
        handlePairIntent(getIntent());
        updatePairingGateVisibility();

        if (savedInstanceState != null) {
            moreAppsExpanded = savedInstanceState.getBoolean(STATE_MORE_APPS, false);
        }
        applyMoreAppsState();
        int initialPage = savedInstanceState == null
                ? PAGE_DECK : savedInstanceState.getInt(STATE_CURRENT_PAGE, PAGE_DECK);
        showTab(initialPage);

        findViewById(R.id.deckVolDown).setOnClickListener(view -> launch("volume_down"));
        findViewById(R.id.deckVolMute).setOnClickListener(view -> launch("volume_mute"));
        findViewById(R.id.deckVolUp).setOnClickListener(view -> launch("volume_up"));
        findViewById(R.id.deckShot).setOnClickListener(view -> launch("screenshot"));
        findViewById(R.id.deckPlayPause).setOnClickListener(view -> launch("play_pause"));

        findViewById(R.id.key1).setOnClickListener(view -> launch("tlauncher"));
        findViewById(R.id.key2).setOnClickListener(view -> launch("obs"));
        findViewById(R.id.obsLaunchButton).setOnClickListener(view -> launch("obs"));
        findViewById(R.id.key3).setOnClickListener(view -> launch("firefox"));
        findViewById(R.id.key4).setOnClickListener(view -> launch("screenshot"));
        findViewById(R.id.key5).setOnClickListener(view -> checkStatus());
        findViewById(R.id.key6).setOnClickListener(view -> launch("terminal"));
        findViewById(R.id.key7).setOnClickListener(view -> launch("vscode"));
        findViewById(R.id.key8).setOnClickListener(view -> launch("discord"));
        findViewById(R.id.discordLaunchButton).setOnClickListener(view -> launch("discord"));
        findViewById(R.id.keySteam).setOnClickListener(view -> launch("steam"));
        findViewById(R.id.keySpotify).setOnClickListener(view -> launch("spotify"));
        findViewById(R.id.key9).setOnClickListener(view -> launch("youtube_music"));
        findViewById(R.id.key10).setOnClickListener(view -> launch("obsidian"));
        findViewById(R.id.key11).setOnClickListener(view -> launch("github"));
        findViewById(R.id.key13).setOnClickListener(view -> confirmShutdown());
        findViewById(R.id.key14).setOnClickListener(view -> launch("wake"));
        findViewById(R.id.key15).setOnClickListener(view -> launch("t3code"));
        findViewById(R.id.key18).setOnClickListener(view -> launch("volume_down"));
        findViewById(R.id.key19).setOnClickListener(view -> launch("seek_back"));
        findViewById(R.id.key20).setOnClickListener(view -> launch("play_pause"));
        findViewById(R.id.key21).setOnClickListener(view -> launch("seek_forward"));
        findViewById(R.id.key22).setOnClickListener(view -> launch("volume_up"));
        findViewById(R.id.key23).setOnClickListener(view -> launch("volume_mute"));
        findViewById(R.id.key24).setOnClickListener(view -> launch("youtube"));
        findViewById(R.id.key25).setOnClickListener(view -> launch("wallpaper_engine"));
        findViewById(R.id.moreAppsButton).setOnClickListener(view -> {
            moreAppsExpanded = !moreAppsExpanded;
            applyMoreAppsState();
        });
        deckRunningAppsList = findViewById(R.id.deckRunningAppsList);
        findViewById(R.id.deckRunningAppsRefresh).setOnClickListener(view -> refreshDeckRunningApps());
        refreshDeckRunningApps();
        findViewById(R.id.discordMute).setOnClickListener(view -> launch("discord_mute"));
        findViewById(R.id.discordDeafen).setOnClickListener(view -> launch("discord_deafen"));
        findViewById(R.id.mouseClickLeft).setOnClickListener(view -> mouseClick("left"));
        findViewById(R.id.mouseClickRight).setOnClickListener(view -> mouseClick("right"));
        findViewById(R.id.mouseScrollUp).setOnClickListener(view -> mouseScroll(3));
        findViewById(R.id.mouseScrollDown).setOnClickListener(view -> mouseScroll(-3));
        bindMouseTouchpad(findViewById(R.id.mouseTouchpad));
        keyboardInput = findViewById(R.id.keyboardInput);
        setupKeyboardPage();
        findViewById(R.id.obsRefresh).setOnClickListener(view -> refreshObsScenes());
        findViewById(R.id.pcPairSaveButton).setOnClickListener(view -> saveManualEndpoint());
        findViewById(R.id.pcDiscoverButton).setOnClickListener(view -> discoverAndConnect());
        findViewById(R.id.pcQrScanButton).setOnClickListener(view -> startQrScan());
        findViewById(R.id.gateQrScanButton).setOnClickListener(view -> startQrScan());
        findViewById(R.id.gateDiscoverButton).setOnClickListener(view -> discoverAndConnect());
        findViewById(R.id.gatePairSaveButton).setOnClickListener(view -> saveGateEndpoint());
        findViewById(R.id.pcTokenSaveButton).setOnClickListener(view -> saveTokenFromInput());
        findViewById(R.id.pcTokenClearButton).setOnClickListener(view -> clearPairToken());

        bindVolumeControl(outputVolume, outputVolumeText, "output");
        bindVolumeControl(inputVolume, inputVolumeText, "input");

        checkStatus();
        startStatusPolling();
        refreshObsScenes();
        executor.execute(this::requestVolume);
    }

    private void setupVisualSettings() {
        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
        int brightness = prefs.getInt(PREF_BACKGROUND_BRIGHTNESS, 92);
        int panelAlpha = prefs.getInt(PREF_PANEL_TRANSPARENCY, 100);
        TextView backgroundImageStatus = findViewById(R.id.backgroundImageStatus);
        String savedBackground = prefs.getString(PREF_BACKGROUND_IMAGE_URI, null);
        if (savedBackground != null && !applyBackgroundImage(Uri.parse(savedBackground))) {
            prefs.edit().remove(PREF_BACKGROUND_IMAGE_URI).apply();
            backgroundImageStatus.setText(R.string.background_image_default_status);
        } else {
            backgroundImageStatus.setText(savedBackground == null
                    ? R.string.background_image_default_status
                    : R.string.background_image_selected_status);
        }
        findViewById(R.id.backgroundImageChooseButton).setOnClickListener(view -> chooseBackgroundImage());
        findViewById(R.id.backgroundImageResetButton).setOnClickListener(view -> {
            prefs.edit().remove(PREF_BACKGROUND_IMAGE_URI).apply();
            View root = findViewById(R.id.appRoot);
            root.setBackgroundResource(R.drawable.bg_anime_cyberpunk);
            if (landscapeDeck != null) {
                landscapeDeck.setBackgroundResource(R.drawable.bg_anime_cyberpunk);
            }
            backgroundImageStatus.setText(R.string.background_image_default_status);
            applyVisualSettings(backgroundBrightnessSeek.getProgress(), panelTransparencySeek.getProgress());
        });
        if (backgroundBrightnessSeek != null) {
            backgroundBrightnessSeek.setProgress(brightness);
            backgroundBrightnessSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    applyVisualSettings(progress, panelTransparencySeek == null ? 100 : panelTransparencySeek.getProgress());
                    if (fromUser) prefs.edit().putInt(PREF_BACKGROUND_BRIGHTNESS, progress).apply();
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) { }
                @Override public void onStopTrackingTouch(SeekBar seekBar) { }
            });
        }
        if (panelTransparencySeek != null) {
            panelTransparencySeek.setProgress(panelAlpha);
            panelTransparencySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    applyVisualSettings(backgroundBrightnessSeek == null ? 92 : backgroundBrightnessSeek.getProgress(), progress);
                    if (fromUser) prefs.edit().putInt(PREF_PANEL_TRANSPARENCY, progress).apply();
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) { }
                @Override public void onStopTrackingTouch(SeekBar seekBar) { }
            });
        }
        applyVisualSettings(brightness, panelAlpha);
    }

    private void chooseBackgroundImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, BACKGROUND_IMAGE_REQUEST);
        } catch (ActivityNotFoundException exception) {
            setActionStatus(getString(R.string.background_picker_unavailable));
        }
    }

    private boolean applyBackgroundImage(Uri uri) {
        View root = findViewById(R.id.appRoot);
        if (root == null || uri == null) return false;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) return false;
                BitmapFactory.decodeStream(input, null, bounds);
            }
            int targetWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels);
            int targetHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels);
            int sampleSize = 1;
            while (bounds.outWidth / (sampleSize * 2) >= targetWidth
                    && bounds.outHeight / (sampleSize * 2) >= targetHeight) {
                sampleSize *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bitmap;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) return false;
                bitmap = BitmapFactory.decodeStream(input, null, options);
            }
            if (bitmap == null) return false;
            root.setBackground(new BitmapDrawable(getResources(), bitmap));
            if (landscapeDeck != null) {
                landscapeDeck.setBackground(new BitmapDrawable(getResources(), bitmap));
            }
            applyVisualSettings(backgroundBrightnessSeek.getProgress(), panelTransparencySeek.getProgress());
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    private void setupLandscapeAppSlots() {
        landAppButtons = new ImageButton[LAND_APP_BUTTON_IDS.length];
        for (int i = 0; i < LAND_APP_BUTTON_IDS.length; i++) {
            landAppButtons[i] = landscapeDeck == null ? null : landscapeDeck.findViewById(LAND_APP_BUTTON_IDS[i]);
        }
        String saved = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).getString(PREF_LAND_APP_ORDER, "");
        landAppOrder = saved.isEmpty() ? DEFAULT_LAND_APP_ORDER.clone() : saved.split(",");
        if (landAppOrder.length != DEFAULT_LAND_APP_ORDER.length) landAppOrder = DEFAULT_LAND_APP_ORDER.clone();
        bindLandscapeAppSlots();
    }

    private void setupAppSectionScrolling() {
        if (landscapeDeck == null) return;
        LinearLayout appsGroup = landscapeDeck.findViewById(R.id.landAppsGroup);
        if (appsGroup == null || appsGroup.getChildCount() == 0) return;
        appsGroup.post(() -> prepareVerticalAppSection(appsGroup));
    }

    private void setupPortraitAppSection() {
        if (hasLandscapeDeck && isLandscapeOrientation()) return;
        LinearLayout container = findViewById(R.id.portraitAddedAppsContainer);
        if (container == null) return;
        appScrollContent = container;
        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setTag("dynamic-app-row");
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.setGravity(Gravity.CENTER_VERTICAL);
        firstRow.setPadding(dp(5), dp(5), dp(5), dp(5));
        appScrollContent.addView(firstRow, new LinearLayout.LayoutParams(-1, dp(76)));
        String saved = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE)
                .getString(PREF_ADDED_APP_ACTIONS, "");
        addedAppActions.clear();
        if (!saved.isEmpty()) {
            for (String item : saved.split(",")) {
                if (!item.trim().isEmpty()) addedAppActions.add(item.trim());
            }
        }
        for (String action : addedAppActions) appendAddedApp(action);
        appendAddButton();
        refreshAddedAppNames();
    }

    private void prepareVerticalAppSection(LinearLayout appsGroup) {
        if (appsGroup.getChildCount() == 0 || appsGroup.getChildAt(0) instanceof ScrollView) return;
        int rowCount = appsGroup.getChildCount();
        int rowHeight = Math.max(dp(72), (appsGroup.getHeight() - dp(46)) / rowCount);
        ArrayList<View> rows = new ArrayList<>();
        while (appsGroup.getChildCount() > 0) {
            rows.add(appsGroup.getChildAt(0));
            appsGroup.removeViewAt(0);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(true);
        appScrollContent = new LinearLayout(this);
        appScrollContent.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(appScrollContent, new FrameLayout.LayoutParams(-1, -2));
        Button addApp = new Button(this);
        addApp.setTag("landscape-add-app-button");
        addApp.setText(R.string.add_app_or_link);
        addApp.setTextSize(12);
        addApp.setAllCaps(false);
        addApp.setTextColor(getColor(R.color.deck_amber));
        addApp.setBackgroundResource(R.drawable.bg_deck_key_accent);
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(-1, dp(38));
        addParams.setMargins(dp(3), dp(1), dp(3), dp(3));
        appsGroup.addView(addApp, addParams);
        addApp.setOnClickListener(view -> openAddMenu());
        appsGroup.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        for (View row : rows) {
            row.setLayoutParams(new LinearLayout.LayoutParams(-1, rowHeight));
            appScrollContent.addView(row);
        }
        appScrollRow = null;
        appTileWidth = Math.max(dp(72), appsGroup.getWidth() - dp(20));
        String saved = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE)
                .getString(PREF_ADDED_APP_ACTIONS, "");
        addedAppActions.clear();
        if (!saved.isEmpty()) {
            for (String item : saved.split(",")) {
                if (!item.trim().isEmpty()) addedAppActions.add(item.trim());
            }
        }
        for (String action : addedAppActions) appendAddedApp(action);
        appendAddButton();
        refreshAddedAppNames();
    }

    private void appendAddedApp(String action) {
        if (appScrollContent == null || action == null || action.isEmpty()) return;
        Button addButton = appScrollContent.findViewWithTag("add-app-button");
        if (addButton != null && addButton.getParent() instanceof LinearLayout) {
            ((LinearLayout) addButton.getParent()).removeView(addButton);
        }
        LinearLayout row = lastDynamicAppRowWithSpace();
        if (row == null) row = newDynamicAppRow();
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setTag(action);
        tile.setBackgroundResource(R.drawable.bg_deck_icon_tile);
        tile.setPadding(dp(4), dp(6), dp(4), dp(6));
        tile.setClickable(true);
        tile.setFocusable(true);
        String label = labelForAction(action);
        tile.setContentDescription(label);

        ImageView icon = new ImageView(this);
        icon.setImageResource(appDrawableForAction(action));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));

        TextView caption = new TextView(this);
        caption.setTag("tile-label");
        caption.setText(label);
        caption.setTextSize(10);
        caption.setTextColor(getColor(R.color.deck_text));
        caption.setGravity(Gravity.CENTER);
        caption.setMaxLines(2);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(-1, -2);
        captionParams.topMargin = dp(3);
        tile.addView(caption, captionParams);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
        params.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(tile, params);
        tile.setOnClickListener(view -> {
            String currentLabel = labelForAction(action);
            if (action.startsWith("installed:")) {
                String id = action.substring("installed:".length());
                setActionStatus(getString(R.string.action_sending, currentLabel));
                actionExecutor.execute(() -> request("/launch-installed/" + id, true, currentLabel));
            } else if (action.startsWith("link:")) {
                String url = customLinkUrl(action);
                if (url.isEmpty()) {
                    setActionStatus("Link bulunamadı");
                } else {
                    openCustomUrl(currentLabel, url);
                }
            } else {
                launch(action);
            }
        });
        tile.setOnLongClickListener(view -> {
            new AlertDialog.Builder(this)
                    .setTitle("Deck’ten kaldır")
                    .setMessage(labelForAction(action) + " öğesini deck’ten kaldırmak istiyor musun?")
                    .setNegativeButton("Vazgeç", null)
                    .setPositiveButton("Kaldır", (dialog, which) -> removeAddedApp(action))
                    .show();
            return true;
        });
        if (action.startsWith("installed:") && !action.startsWith("installed:steam:")) {
            loadInstalledAppIcon(action, icon);
        }
        appendAddButton();
    }

    private void loadInstalledAppIcon(String action, ImageView target) {
        String appId = action.substring("installed:".length());
        actionExecutor.execute(() -> {
            try {
                byte[] png = readBytes("/app-icon/" + appId);
                Bitmap bitmap = BitmapFactory.decodeByteArray(png, 0, png.length);
                if (bitmap != null) runOnUiThread(() -> {
                    if (target.getParent() != null) target.setImageBitmap(bitmap);
                });
            } catch (Exception ignored) { }
        });
    }

    private byte[] readBytes(String path) throws Exception {
        Exception lastError = null;
        for (String serverIp : orderedServerIps()) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(endpointUrl(serverIp, path)).openConnection();
                addAuthorization(connection, serverIp, endpointPortFor(serverIp));
                connection.setConnectTimeout(2500);
                connection.setReadTimeout(5000);
                connection.setRequestMethod("GET");
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) throw new java.io.IOException("icon HTTP " + code);
                java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream input = connection.getInputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                }
                setConnection(serverIp);
                return output.toByteArray();
            } catch (Exception error) { lastError = error; }
        }
        throw lastError == null ? new java.io.IOException("No launcher endpoint") : lastError;
    }

    private void appendAddButton() {
        if (landscapeDeck != null && isLandscapeOrientation()
                && landscapeDeck.findViewWithTag("landscape-add-app-button") != null) return;
        if (appScrollContent == null || appScrollContent.findViewWithTag("add-app-button") != null) return;
        LinearLayout row = lastDynamicAppRowWithSpace();
        if (row == null) row = newDynamicAppRow();
        Button add = new Button(this);
        add.setTag("add-app-button");
        add.setText("+");
        add.setTextSize(26);
        add.setTextColor(getColor(R.color.deck_amber));
        add.setAllCaps(false);
        add.setContentDescription("Uygulama ekle");
        add.setBackgroundResource(R.drawable.bg_deck_key_accent);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
        params.setMargins(dp(4), dp(4), dp(8), dp(4));
        row.addView(add, params);
        add.setOnClickListener(view -> openAddMenu());
    }

    private void openAddMenu() {
        String[] options = {
                getString(R.string.add_menu_pc_app),
                getString(R.string.add_menu_custom_link)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.add_menu_title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) openAppPicker();
                    else openCustomLinkDialog();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private boolean isAllowedCustomUrl(String url) {
        if (url == null) return false;
        String lower = url.trim().toLowerCase(java.util.Locale.ROOT);
        if (lower.isEmpty() || lower.length() > 2048) return false;
        return lower.startsWith("https://")
                || lower.startsWith("http://")
                || lower.startsWith("steam://")
                || lower.startsWith("spotify://")
                || lower.startsWith("spotify:")
                || lower.startsWith("discord://")
                || lower.startsWith("com.epicgames.launcher://");
    }

    private String customLinkUrl(String action) {
        try {
            JSONObject links = new JSONObject(getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE)
                    .getString(PREF_CUSTOM_LINKS, "{}"));
            JSONObject item = links.optJSONObject(action);
            return item == null ? "" : item.optString("url", "");
        } catch (Exception ignored) {
            return "";
        }
    }

    private void openCustomLinkDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        EditText nameInput = new EditText(this);
        nameInput.setHint(R.string.add_link_name_hint);
        nameInput.setSingleLine(true);
        box.addView(nameInput);

        EditText urlInput = new EditText(this);
        urlInput.setHint(R.string.add_link_url_hint);
        urlInput.setSingleLine(true);
        urlInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout.LayoutParams urlParams = new LinearLayout.LayoutParams(-1, -2);
        urlParams.topMargin = dp(8);
        box.addView(urlInput, urlParams);

        new AlertDialog.Builder(this)
                .setTitle(R.string.add_link_title)
                .setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Ekle", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    String url = urlInput.getText().toString().trim();
                    if (!url.contains("://") && !url.toLowerCase(java.util.Locale.ROOT).startsWith("spotify:")) {
                        url = "https://" + url;
                    }
                    if (!isAllowedCustomUrl(url)) {
                        setActionStatus(getString(R.string.add_link_invalid));
                        return;
                    }
                    if (name.isEmpty()) {
                        try {
                            String host = Uri.parse(url).getHost();
                            name = (host != null && !host.isEmpty()) ? host.replaceFirst("^www\\.", "") : "Link";
                        } catch (Exception ignored) {
                            name = "Link";
                        }
                    }
                    String id = "link:" + System.currentTimeMillis();
                    SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
                    try {
                        JSONObject links = new JSONObject(prefs.getString(PREF_CUSTOM_LINKS, "{}"));
                        JSONObject entry = new JSONObject();
                        entry.put("name", name);
                        entry.put("url", url);
                        links.put(id, entry);
                        JSONObject names = new JSONObject(prefs.getString(PREF_ADDED_APP_NAMES, "{}"));
                        names.put(id, name);
                        addedAppActions.add(id);
                        prefs.edit()
                                .putString(PREF_CUSTOM_LINKS, links.toString())
                                .putString(PREF_ADDED_APP_NAMES, names.toString())
                                .putString(PREF_ADDED_APP_ACTIONS, String.join(",", addedAppActions))
                                .apply();
                        appendAddedApp(id);
                        setActionStatus(name + " eklendi");
                    } catch (Exception ignored) {
                        setActionStatus("Link kaydedilemedi");
                    }
                })
                .show();
    }

    private void openCustomUrl(String label, String url) {
        setActionStatus(getString(R.string.action_sending, label));
        JSONObject payload = new JSONObject();
        try {
            payload.put("url", url);
        } catch (Exception ignored) {
            return;
        }
        actionExecutor.execute(() -> {
            try {
                sendMouseJson("/open-url", payload);
                setActionStatus(getString(R.string.action_sent, label));
            } catch (Exception ignored) {
                setActionStatus(getString(R.string.action_failed, label));
            }
        });
    }

    private LinearLayout lastDynamicAppRow() {
        if (appScrollContent == null || appScrollContent.getChildCount() == 0) return null;
        View last = appScrollContent.getChildAt(appScrollContent.getChildCount() - 1);
        return last instanceof LinearLayout && "dynamic-app-row".equals(last.getTag())
                ? (LinearLayout) last : null;
    }

    private LinearLayout lastDynamicAppRowWithSpace() {
        if (appScrollContent == null) return null;
        for (int i = appScrollContent.getChildCount() - 1; i >= 0; i--) {
            View child = appScrollContent.getChildAt(i);
            if (child instanceof LinearLayout && "dynamic-app-row".equals(child.getTag())
                    && ((LinearLayout) child).getChildCount() < 5) {
                return (LinearLayout) child;
            }
        }
        return null;
    }

    private LinearLayout newDynamicAppRow() {
        LinearLayout row = new LinearLayout(this);
        row.setTag("dynamic-app-row");
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(5), dp(5), dp(5), dp(5));
        int rowHeight = appScrollContent.getChildCount() > 0
                ? appScrollContent.getChildAt(0).getHeight() : 0;
        if (rowHeight <= 0) rowHeight = dp(76);
        appScrollContent.addView(row, new LinearLayout.LayoutParams(-1, rowHeight));
        return row;
    }

    private void openAppPicker() {
        setActionStatus("PC uygulamaları yükleniyor");
        actionExecutor.execute(() -> {
            try {
                JSONArray apps = readJson("/apps").optJSONArray("apps");
                ArrayList<String> actions = new ArrayList<>();
                ArrayList<String> labels = new ArrayList<>();
                if (apps != null) for (int i = 0; i < apps.length(); i++) {
                    JSONObject app = apps.optJSONObject(i);
                    if (app == null) continue;
                    String id = app.optString("id", "");
                    String name = app.optString("name", "");
                    String group = app.optString("group", "");
                    String action = "installed:" + id;
                    if (id.isEmpty() || name.isEmpty() || addedAppActions.contains(action)) continue;
                    actions.add(action);
                    labels.add(group.isEmpty() ? name : name + " · " + group);
                }
                runOnUiThread(() -> {
                    if (labels.isEmpty()) { setActionStatus("PC uygulama listesi bulunamadı"); return; }
                    LinearLayout box = new LinearLayout(this);
                    box.setOrientation(LinearLayout.VERTICAL);
                    box.setPadding(dp(16), dp(8), dp(16), dp(4));

                    EditText search = new EditText(this);
                    search.setHint(R.string.search_apps_hint);
                    search.setSingleLine(true);
                    box.addView(search);

                    android.widget.ListView listView = new android.widget.ListView(this);
                    ArrayList<String> filteredLabels = new ArrayList<>(labels);
                    ArrayList<String> filteredActions = new ArrayList<>(actions);
                    android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
                            this, android.R.layout.simple_list_item_1, filteredLabels);
                    listView.setAdapter(adapter);
                    box.addView(listView, new LinearLayout.LayoutParams(-1, dp(360)));

                    AlertDialog pickerDialog = new AlertDialog.Builder(this)
                            .setTitle("PC uygulaması / oyun ekle")
                            .setView(box)
                            .setNegativeButton(android.R.string.cancel, null)
                            .create();

                    search.addTextChangedListener(new android.text.TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                        @Override public void afterTextChanged(android.text.Editable s) {
                            String q = s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                            filteredLabels.clear();
                            filteredActions.clear();
                            for (int i = 0; i < labels.size(); i++) {
                                if (q.isEmpty() || labels.get(i).toLowerCase(java.util.Locale.ROOT).contains(q)) {
                                    filteredLabels.add(labels.get(i));
                                    filteredActions.add(actions.get(i));
                                }
                            }
                            adapter.notifyDataSetChanged();
                        }
                    });

                    listView.setOnItemClickListener((parent, view, position, id) -> {
                        String action = filteredActions.get(position);
                        String name = filteredLabels.get(position).split(" · ", 2)[0];
                        addedAppActions.add(action);
                        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
                        try {
                            JSONObject names = new JSONObject(prefs.getString(PREF_ADDED_APP_NAMES, "{}"));
                            names.put(action, name);
                            prefs.edit().putString(PREF_ADDED_APP_NAMES, names.toString())
                                    .putString(PREF_ADDED_APP_ACTIONS, String.join(",", addedAppActions)).apply();
                        } catch (Exception ignored) { }
                        appendAddedApp(action);
                        pickerDialog.dismiss();
                    });
                    pickerDialog.show();
                });
            } catch (Exception error) { setActionStatus("PC uygulamaları alınamadı"); }
        });
    }

    private int appDrawableForAction(String action) {
        if (action.startsWith("installed:steam:")) return R.drawable.ic_steam;
        if (action.startsWith("installed:")) return R.drawable.ic_nav_pc;
        if (action.startsWith("link:")) {
            String url = customLinkUrl(action).toLowerCase(java.util.Locale.ROOT);
            if (url.contains("music.youtube.")) return R.drawable.ic_youtube_music;
            if (url.contains("youtube.") || url.contains("youtu.be")) return R.drawable.ic_youtube;
            if (url.contains("spotify")) return R.drawable.ic_spotify;
            if (url.startsWith("steam://") || url.contains("steampowered.com")) return R.drawable.ic_steam;
            if (url.contains("github.com")) return R.drawable.ic_github;
            if (url.contains("discord.")) return R.drawable.logo_discord;
            return R.drawable.ic_link;
        }
        switch (action) {
            case "steam": return R.drawable.ic_steam;
            case "spotify": return R.drawable.ic_spotify;
            case "browser": return R.drawable.ic_browser;
            case "wake": return R.drawable.ic_power;
            case "youtube_music": return R.drawable.ic_youtube_music;
            case "screenshot": return R.drawable.ic_screenshot;
            default: return R.drawable.ic_nav_pc;
        }
    }

    private String labelForAction(String action) {
        if (action.startsWith("installed:") || action.startsWith("link:")) {
            try {
                String name = new JSONObject(getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE)
                        .getString(PREF_ADDED_APP_NAMES, "{}")).optString(action, "");
                if (!name.isEmpty()) return name;
            } catch (Exception ignored) { }
            return action.startsWith("link:") ? "Link" : action.substring("installed:".length());
        }
        for (int i = 0; i < ADDABLE_APP_ACTIONS.length; i++) {
            if (ADDABLE_APP_ACTIONS[i].equals(action)) return ADDABLE_APP_LABELS[i];
        }
        return action;
    }

    private void refreshAddedAppNames() {
        if (addedAppActions.isEmpty()) return;
        actionExecutor.execute(() -> {
            try {
                JSONArray apps = readJson("/apps").optJSONArray("apps");
                if (apps == null) return;
                JSONObject names = new JSONObject(getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE)
                        .getString(PREF_ADDED_APP_NAMES, "{}"));
                for (int i = 0; i < apps.length(); i++) {
                    JSONObject app = apps.optJSONObject(i);
                    if (app == null) continue;
                    String key = "installed:" + app.optString("id", "");
                    if (addedAppActions.contains(key)) names.put(key, app.optString("name", key));
                }
                getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).edit()
                        .putString(PREF_ADDED_APP_NAMES, names.toString()).apply();
                runOnUiThread(() -> {
                    for (int r = 0; r < appScrollContent.getChildCount(); r++) {
                        View row = appScrollContent.getChildAt(r);
                        if (!(row instanceof ViewGroup)) continue;
                        for (int i = 0; i < ((ViewGroup) row).getChildCount(); i++) {
                            View child = ((ViewGroup) row).getChildAt(i);
                            if (child.getTag() instanceof String) {
                                String tag = (String) child.getTag();
                                if (tag.startsWith("installed:") || tag.startsWith("link:")) {
                                    String label = labelForAction(tag);
                                    child.setContentDescription(label);
                                    TextView caption = child.findViewWithTag("tile-label");
                                    if (caption != null) caption.setText(label);
                                }
                            }
                        }
                    }
                });
            } catch (Exception ignored) { }
        });
    }

    private void removeAddedApp(String action) {
        addedAppActions.remove(action);
        if (appScrollContent != null) {
            for (int r = 0; r < appScrollContent.getChildCount(); r++) {
                View row = appScrollContent.getChildAt(r);
                if (!(row instanceof ViewGroup)) continue;
                for (int i = ((ViewGroup) row).getChildCount() - 1; i >= 0; i--) {
                    View child = ((ViewGroup) row).getChildAt(i);
                    if (action.equals(child.getTag())) ((ViewGroup) row).removeViewAt(i);
                }
            }
        }
        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit()
                .putString(PREF_ADDED_APP_ACTIONS, String.join(",", addedAppActions));
        try {
            JSONObject names = new JSONObject(prefs.getString(PREF_ADDED_APP_NAMES, "{}"));
            names.remove(action);
            editor.putString(PREF_ADDED_APP_NAMES, names.toString());
        } catch (org.json.JSONException ignored) { }
        if (action.startsWith("link:")) {
            try {
                JSONObject links = new JSONObject(prefs.getString(PREF_CUSTOM_LINKS, "{}"));
                links.remove(action);
                editor.putString(PREF_CUSTOM_LINKS, links.toString());
            } catch (Exception ignored) { }
        }
        editor.apply();
    }

    private void setupDeckTileEditor() {
        if (landscapeDeck == null) return;
        for (int i = 0; i < DECK_TILE_KEYS.length; i++) {
            View tile = landscapeDeck.findViewById(DECK_TILE_IDS[i]);
            if (tile != null) {
                tile.setTag("deckTile:" + DECK_TILE_KEYS[i]);
                deckTileViews.put(DECK_TILE_KEYS[i], tile);
            }
        }
        applySavedDeckLayout();
        for (View tile : deckTileViews.values()) {
            tile.setOnLongClickListener(view -> {
                if (!deckEditMode) return false;
                ClipData data = ClipData.newPlainText("deck-tile", String.valueOf(view.getTag()));
                view.startDragAndDrop(data, new View.DragShadowBuilder(view), view, 0);
                return true;
            });
            tile.setOnDragListener((view, event) -> {
                switch (event.getAction()) {
                    case DragEvent.ACTION_DRAG_STARTED: return deckEditMode && event.getClipDescription() != null;
                    case DragEvent.ACTION_DRAG_ENTERED: view.setAlpha(0.55f); return true;
                    case DragEvent.ACTION_DRAG_EXITED: view.setAlpha(1f); return true;
                    case DragEvent.ACTION_DROP:
                        view.setAlpha(1f);
                        String sourceTag = event.getClipData().getItemAt(0).getText().toString();
                        View source = findDeckTile(sourceTag);
                        if (source != null && source != view) swapDeckTiles(source, view);
                        return true;
                    case DragEvent.ACTION_DRAG_ENDED: view.setAlpha(1f); return true;
                    default: return true;
                }
            });
        }
    }

    private View findDeckTile(String tag) {
        for (View tile : deckTileViews.values()) if (tag.equals(tile.getTag())) return tile;
        return null;
    }

    private String deckParentKey(ViewGroup parent) {
        if (parent == null) return "";
        int id = parent.getId();
        if (id == R.id.landLeftColumn) return "phone-left";
        if (id == R.id.landRightColumn) return "phone-right";
        if (id == R.id.landTabletColumnOne) return "tablet-one";
        if (id == R.id.landTabletColumnTwo) return "tablet-two";
        if (id == R.id.landTabletColumnThree) return "tablet-three";
        return "";
    }

    private ViewGroup deckParent(String key) {
        if (landscapeDeck == null) return null;
        int id;
        switch (key) {
            case "phone-left": id = R.id.landLeftColumn; break;
            case "phone-right": id = R.id.landRightColumn; break;
            case "tablet-one": id = R.id.landTabletColumnOne; break;
            case "tablet-two": id = R.id.landTabletColumnTwo; break;
            case "tablet-three": id = R.id.landTabletColumnThree; break;
            default: return null;
        }
        return landscapeDeck.findViewById(id);
    }

    private void swapDeckTiles(View first, View second) {
        ViewGroup firstParent = (ViewGroup) first.getParent();
        ViewGroup secondParent = (ViewGroup) second.getParent();
        int firstIndex = firstParent.indexOfChild(first);
        int secondIndex = secondParent.indexOfChild(second);
        ViewGroup.LayoutParams firstParams = first.getLayoutParams();
        ViewGroup.LayoutParams secondParams = second.getLayoutParams();
        firstParent.removeView(first);
        secondParent.removeView(second);
        if (firstParent == secondParent) {
            int low = Math.min(firstIndex, secondIndex);
            firstParent.addView(second, low, secondParams);
            firstParent.addView(first, Math.max(low + 1, Math.max(firstIndex, secondIndex)), firstParams);
        } else {
            firstParent.addView(second, Math.min(firstIndex, firstParent.getChildCount()), secondParams);
            secondParent.addView(first, Math.min(secondIndex, secondParent.getChildCount()), firstParams);
        }
        saveDeckLayout();
    }

    private void saveDeckLayout() {
        StringBuilder saved = new StringBuilder();
        String[] parents = {"phone-left", "phone-right", "tablet-one", "tablet-two", "tablet-three"};
        for (String parentKey : parents) {
            ViewGroup parent = deckParent(parentKey);
            if (parent == null) continue;
            StringBuilder keys = new StringBuilder();
            for (int i = 0; i < parent.getChildCount(); i++) {
                Object tag = parent.getChildAt(i).getTag();
                if (tag != null && tag.toString().startsWith("deckTile:")) {
                    if (keys.length() > 0) keys.append(',');
                    keys.append(tag.toString().substring("deckTile:".length()));
                }
            }
            if (keys.length() > 0) {
                if (saved.length() > 0) saved.append(';');
                saved.append(parentKey).append('=').append(keys);
            }
        }
        getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).edit().putString("deck_tile_layout", saved.toString()).apply();
    }

    private void applySavedDeckLayout() {
        String saved = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).getString("deck_tile_layout", "");
        if (saved.isEmpty()) return;
        for (String entry : saved.split(";")) {
            String[] parts = entry.split("=", 2);
            if (parts.length != 2) continue;
            ViewGroup parent = deckParent(parts[0]);
            if (parent == null) continue;
            String[] keys = parts[1].split(",");
            for (String key : keys) {
                View tile = deckTileViews.get(key);
                if (tile == null || tile.getParent() == parent) continue;
                ViewGroup oldParent = (ViewGroup) tile.getParent();
                ViewGroup.LayoutParams params = tile.getLayoutParams();
                oldParent.removeView(tile);
                parent.addView(tile, params);
            }
        }
    }

    private void bindLandscapeAppSlots() {
        if (landAppButtons == null) return;
        for (int slot = 0; slot < landAppButtons.length; slot++) {
            ImageButton button = landAppButtons[slot];
            if (button == null) continue;
            final int index = slot;
            int appIndex = appIndexForAction(landAppOrder[slot]);
            if (appIndex < 0) appIndex = slot;
            button.setImageResource(LAND_APP_DRAWABLES[appIndex]);
            button.setContentDescription(landAppOrder[slot]);
            button.setTag(index);
            button.setOnClickListener(view -> {
                if (!deckEditMode) launch(landAppOrder[index]);
            });
            button.setOnLongClickListener(view -> {
                if (!deckEditMode) return false;
                ClipData data = ClipData.newPlainText("deck-slot", String.valueOf(index));
                view.startDragAndDrop(data, new View.DragShadowBuilder(view), view, 0);
                return true;
            });
            button.setOnDragListener((view, event) -> {
                switch (event.getAction()) {
                    case DragEvent.ACTION_DRAG_STARTED: return event.getClipDescription() != null;
                    case DragEvent.ACTION_DRAG_ENTERED: view.setAlpha(0.45f); return true;
                    case DragEvent.ACTION_DRAG_EXITED: view.setAlpha(1f); return true;
                    case DragEvent.ACTION_DROP:
                        view.setAlpha(1f);
                        int from = Integer.parseInt(event.getClipData().getItemAt(0).getText().toString());
                        int to = (Integer) view.getTag();
                        if (from != to) {
                            String swap = landAppOrder[from]; landAppOrder[from] = landAppOrder[to]; landAppOrder[to] = swap;
                            saveLandscapeAppOrder();
                            bindLandscapeAppSlots();
                        }
                        return true;
                    case DragEvent.ACTION_DRAG_ENDED: view.setAlpha(1f); return true;
                    default: return true;
                }
            });
        }
    }

    private int appIndexForAction(String action) {
        for (int i = 0; i < DEFAULT_LAND_APP_ORDER.length; i++) {
            if (DEFAULT_LAND_APP_ORDER[i].equals(action)) return i;
        }
        return -1;
    }

    private void saveLandscapeAppOrder() {
        getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).edit()
                .putString(PREF_LAND_APP_ORDER, String.join(",", landAppOrder)).apply();
    }

    private void resetLandscapeAppOrder() {
        landAppOrder = DEFAULT_LAND_APP_ORDER.clone();
        saveLandscapeAppOrder();
        bindLandscapeAppSlots();
        setActionStatus("Deck varsayılan düzene döndü");
    }

    private void setDeckEditMode(boolean enabled) {
        deckEditMode = enabled;
        if (deckEditToggleButton != null) deckEditToggleButton.setText(enabled ? "Düzenleme açık" : "Deck düzenle");
        if (landAppButtons != null) {
            for (ImageButton button : landAppButtons) if (button != null) button.setAlpha(enabled ? 0.82f : 1f);
        }
        for (View tile : deckTileViews.values()) tile.setAlpha(enabled ? 0.92f : 1f);
    }

    private void applyVisualSettings(int brightness, int panelAlpha) {
        View root = findViewById(R.id.appRoot);
        if (root == null) return;
        setDrawableAlpha(root.getBackground(), brightness);
        if (landscapeDeck != null) setDrawableAlpha(landscapeDeck.getBackground(), brightness);
        applyPanelAlpha(root, panelAlpha, root, landscapeDeck);
    }

    private void applyPanelAlpha(View view, int alphaPercent, View root, View landscape) {
        if (view != root && view != landscape && view.getBackground() != null && view instanceof ViewGroup) {
            setDrawableAlpha(view.getBackground(), alphaPercent);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyPanelAlpha(group.getChildAt(i), alphaPercent, root, landscape);
            }
        }
    }

    private void setDrawableAlpha(Drawable drawable, int percent) {
        if (drawable != null) drawable.mutate().setAlpha(Math.max(0, Math.min(100, percent)) * 255 / 100);
    }

    private void confirmShutdown() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.shutdown_confirm_title)
                .setMessage(R.string.shutdown_confirm_message)
                .setPositiveButton(R.string.shutdown_confirm_positive, (dialog, which) -> launch("shutdown"))
                .setNegativeButton(R.string.shutdown_confirm_cancel, null)
                .show();
    }

    private void setupBottomNav() {
        findViewById(R.id.navDeck).setOnClickListener(view -> showTab(PAGE_DECK));
        findViewById(R.id.navMedia).setOnClickListener(view -> showTab(PAGE_MEDIA));
        findViewById(R.id.navControl).setOnClickListener(view -> showTab(PAGE_CONTROL));
        findViewById(R.id.navPc).setOnClickListener(view -> showTab(PAGE_PC));
    }

    private void applyMoreAppsState() {
        findViewById(R.id.appGridMore).setVisibility(moreAppsExpanded ? View.VISIBLE : View.GONE);
        ((Button) findViewById(R.id.moreAppsButton)).setText(
                moreAppsExpanded ? R.string.apps_less : R.string.apps_all);
    }

    private void compactAppTiles() {
        int[] tileIds = {
                R.id.key1, R.id.key2, R.id.key3, R.id.key4, R.id.key5,
                R.id.key6, R.id.key7, R.id.key8, R.id.key9, R.id.key10,
                R.id.key11, R.id.keySteam, R.id.keySpotify, R.id.key24, R.id.key25
        };
        for (int id : tileIds) {
            Button tile = findViewById(id);
            android.graphics.drawable.Drawable icon = tile.getCompoundDrawables()[1];
            if (icon != null) {
                icon.setBounds(0, 0, dp(34), dp(34));
                tile.setCompoundDrawables(null, icon, null, null);
            }
            tile.setCompoundDrawablePadding(dp(5));
            tile.setPadding(dp(4), dp(8), dp(4), dp(6));
            tile.setTextSize(12);
        }
    }

    private boolean isLandscapeOrientation() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private boolean isLandscapeDeckActive() {
        return hasLandscapeDeck && isLandscapeOrientation() && currentPage == PAGE_DECK;
    }

    private void setupLandscapeDeck() {
        landscapeDeck = findViewById(R.id.landscapeDeck);
        if (landscapeDeck == null) {
            return;
        }
        hasLandscapeDeck = landscapeDeck != null;
        if (!hasLandscapeDeck) {
            return;
        }
        flipH2 = landscapeDeck.findViewById(R.id.flipH2);
        flipM1 = landscapeDeck.findViewById(R.id.flipM1);
        flipM2 = landscapeDeck.findViewById(R.id.flipM2);
        flipS1 = landscapeDeck.findViewById(R.id.flipS1);
        flipS2 = landscapeDeck.findViewById(R.id.flipS2);
        flipColon1 = landscapeDeck.findViewById(R.id.flipColon1);
        flipColon2 = landscapeDeck.findViewById(R.id.flipColon2);
        landDateLine = landscapeDeck.findViewById(R.id.landDateLine);
        landWeekdayText = landscapeDeck.findViewById(R.id.landWeekdayText);
        landDayNumText = landscapeDeck.findViewById(R.id.landDayNumText);
        landMonthYearText = landscapeDeck.findViewById(R.id.landMonthYearText);
        landMiniCalendar = landscapeDeck.findViewById(R.id.landMiniCalendar);
        landStatusChip = landscapeDeck.findViewById(R.id.landStatusChip);
        landCpuBar = landscapeDeck.findViewById(R.id.landCpuBar);
        landRamBar = landscapeDeck.findViewById(R.id.landRamBar);
        landCpuText = landscapeDeck.findViewById(R.id.landCpuText);
        landRamText = landscapeDeck.findViewById(R.id.landRamText);
        landRamDetailText = landscapeDeck.findViewById(R.id.landRamDetailText);
        landMediaTitle = landscapeDeck.findViewById(R.id.landMediaTitle);
        landMediaSub = landscapeDeck.findViewById(R.id.landMediaSub);
        landMediaProgress = landscapeDeck.findViewById(R.id.landMediaProgress);
        landMediaPos = landscapeDeck.findViewById(R.id.landMediaPos);
        landMediaDur = landscapeDeck.findViewById(R.id.landMediaDur);
        landPlayPause = landscapeDeck.findViewById(R.id.landPlayPause);

        bindLandClick(R.id.landTelemetryCard, () -> showTab(PAGE_PC));
        bindLandClick(R.id.landMediaCard, () -> showTab(PAGE_MEDIA));
        bindLandClick(R.id.landSeekBack, () -> launch("seek_back"));
        bindLandClick(R.id.landPlayPause, () -> launch("play_pause"));
        bindLandClick(R.id.landSeekFwd, () -> launch("seek_forward"));

        bindLandClick(R.id.landBtnShot, () -> launch("screenshot"));
        bindLandClick(R.id.landBtnVolDown, () -> launch("volume_down"));
        bindLandClick(R.id.landBtnVolMute, () -> launch("volume_mute"));
        bindLandClick(R.id.landBtnVolUp, () -> launch("volume_up"));
        bindLandClick(R.id.landBtnPower, this::confirmShutdown);

        setupLandscapeAppSlots();
        setupAppSectionScrolling();

        bindLandClick(R.id.landNavMedia, () -> showTab(PAGE_MEDIA));
        bindLandClick(R.id.landNavControl, () -> showTab(PAGE_CONTROL));
        bindLandClick(R.id.landNavPc, () -> showTab(PAGE_PC));
        bindLandClick(R.id.landBtnRunningApps, this::showLandRunningApps);
        bindLandClick(R.id.landRunningAppsRefresh, this::refreshDeckRunningApps);
        bindLandClick(R.id.landRunningAppsClose, this::hideLandRunningApps);
        landRunningAppsPanel = landscapeDeck.findViewById(R.id.landRunningAppsPanel);
        landRunningAppsList = landscapeDeck.findViewById(R.id.landRunningAppsList);
    }

    private void showLandRunningApps() {
        if (landRunningAppsPanel == null) return;
        landRunningAppsPanel.setVisibility(View.VISIBLE);
        refreshDeckRunningApps();
    }

    private void hideLandRunningApps() {
        if (landRunningAppsPanel != null) {
            landRunningAppsPanel.setVisibility(View.GONE);
        }
    }

    private void bindLandClick(int id, Runnable action) {
        if (landscapeDeck == null) {
            return;
        }
        View view = landscapeDeck.findViewById(id);
        if (view != null) {
            view.setOnClickListener(v -> action.run());
        }
    }

    private void updateClockUi() {
        if (!hasLandscapeDeck) {
            return;
        }
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        int m = now.get(Calendar.MINUTE);
        int s = now.get(Calendar.SECOND);
        flipH1.setText(String.valueOf(h / 10));
        flipH2.setText(String.valueOf(h % 10));
        flipM1.setText(String.valueOf(m / 10));
        flipM2.setText(String.valueOf(m % 10));
        flipS1.setText(String.valueOf(s / 10));
        flipS2.setText(String.valueOf(s % 10));
        clockColonVisible = !clockColonVisible;
        float colonAlpha = clockColonVisible ? 1.0f : 0.35f;
        if (flipColon1 != null) flipColon1.setAlpha(colonAlpha);
        if (flipColon2 != null) flipColon2.setAlpha(colonAlpha);

        Locale tr = new Locale("tr", "TR");
        String weekday = new SimpleDateFormat("EEEE", tr).format(now.getTime()).toUpperCase(tr);
        String dayMonth = new SimpleDateFormat("d MMMM", tr).format(now.getTime()).toUpperCase(tr);
        String monthYear = new SimpleDateFormat("MMMM yyyy", tr).format(now.getTime()).toUpperCase(tr);
        if (landDateLine != null) {
            landDateLine.setText(weekday + " · " + dayMonth);
        }
        if (landWeekdayText != null) {
            landWeekdayText.setText(weekday);
        }
        if (landDayNumText != null) {
            landDayNumText.setText(String.valueOf(now.get(Calendar.DAY_OF_MONTH)));
        }
        if (landMonthYearText != null) {
            landMonthYearText.setText(monthYear);
        }
        if (landMiniCalendar != null) {
            landMiniCalendar.refreshDate();
        }
    }

    private void syncClockTicker() {
        uiHandler.removeCallbacks(clockTicker);
        if (isLandscapeDeckActive()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void showTab(int page) {
        if (page < PAGE_DECK || page > PAGE_PC) {
            page = PAGE_DECK;
        }
        currentPage = page;
        boolean landDeck = hasLandscapeDeck && isLandscapeOrientation() && page == PAGE_DECK;

        if (landscapeDeck != null) {
            landscapeDeck.setVisibility(landDeck ? View.VISIBLE : View.GONE);
        }
        findViewById(R.id.topBar).setVisibility(landDeck ? View.GONE : View.VISIBLE);
        findViewById(R.id.bottomNav).setVisibility(landDeck ? View.GONE : View.VISIBLE);

        if (landDeck) {
            rootScroll.setVisibility(View.GONE);
        } else {
            rootScroll.setVisibility(View.VISIBLE);
            findViewById(R.id.tabDeck).setVisibility(page == PAGE_DECK ? View.VISIBLE : View.GONE);
            findViewById(R.id.tabMedia).setVisibility(page == PAGE_MEDIA ? View.VISIBLE : View.GONE);
            findViewById(R.id.tabControl).setVisibility(page == PAGE_CONTROL ? View.VISIBLE : View.GONE);
            findViewById(R.id.tabPc).setVisibility(page == PAGE_PC ? View.VISIBLE : View.GONE);
        }

        if (actionText != null && actionText.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) actionText.getLayoutParams();
            lp.bottomMargin = dp(landDeck ? 18 : 80);
            actionText.setLayoutParams(lp);
        }

        updateBottomNavItem(R.id.navDeck, R.id.navDeckIcon, R.id.navDeckLabel, page == PAGE_DECK);
        updateBottomNavItem(R.id.navMedia, R.id.navMediaIcon, R.id.navMediaLabel, page == PAGE_MEDIA);
        updateBottomNavItem(R.id.navControl, R.id.navControlIcon, R.id.navControlLabel, page == PAGE_CONTROL);
        updateBottomNavItem(R.id.navPc, R.id.navPcIcon, R.id.navPcLabel, page == PAGE_PC);

        pageTitle.setText(getString(pageTitleResource(page)));

        if (!landDeck) {
            rootScroll.post(() -> rootScroll.scrollTo(0, 0));
        }
        syncClockTicker();
        if (page == PAGE_DECK) {
            refreshDeckRunningApps();
        } else {
            hideLandRunningApps();
        }
    }

    private void updateBottomNavItem(int containerId, int iconId, int labelId, boolean active) {
        View container = findViewById(containerId);
        ImageView icon = findViewById(iconId);
        TextView label = findViewById(labelId);
        int color = getColor(active ? R.color.deck_amber : R.color.deck_muted);
        container.setBackgroundResource(active ? R.drawable.bg_nav_tab_active : 0);
        icon.setColorFilter(color);
        label.setTextColor(color);
    }

    private void setupPageSwipe() {
        pageSwipeDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent event) {
                pageSwipeBlocked = isInteractiveAt(getWindow().getDecorView(),
                        event.getRawX(), event.getRawY());
                return true;
            }
            @Override public boolean onFling(android.view.MotionEvent start, android.view.MotionEvent end,
                                             float velocityX, float velocityY) {
                float dx = end.getX() - start.getX();
                float dy = end.getY() - start.getY();
                if (pageSwipeBlocked || Math.abs(dx) < dp(75) || Math.abs(dx) < Math.abs(dy) * 1.4f
                        || Math.abs(velocityX) < dp(400)) return false;
                int index = 0;
                for (int i = 0; i < SWIPE_PAGE_ORDER.length; i++)
                    if (SWIPE_PAGE_ORDER[i] == currentPage) { index = i; break; }
                int next = index + (dx < 0 ? 1 : -1);
                if (next < 0 || next >= SWIPE_PAGE_ORDER.length) return false;
                showTab(SWIPE_PAGE_ORDER[next]);
                return true;
            }
        });
    }

    private int pageTitleResource(int page) {
        switch (page) {
            case PAGE_MEDIA: return R.string.nav_media;
            case PAGE_CONTROL: return R.string.nav_control;
            case PAGE_PC: return R.string.nav_pc;
            default: return R.string.nav_deck;
        }
    }

    private boolean isInteractiveAt(View view, float x, float y) {
        if (view.getVisibility() != View.VISIBLE || view.getWidth() == 0 || view.getHeight() == 0) return false;
        int[] pos = new int[2]; view.getLocationOnScreen(pos);
        if (x < pos[0] || x > pos[0] + view.getWidth() || y < pos[1] || y > pos[1] + view.getHeight()) return false;
        if (view instanceof Button || view instanceof EditText || view instanceof SeekBar
                || view.getId() == R.id.mouseTouchpad
                || view.getId() == R.id.bottomNav) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--)
                if (isInteractiveAt(group.getChildAt(i), x, y)) return true;
        }
        return view.isClickable();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (pageSwipeDetector != null) {
            pageSwipeDetector.onTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) pageSwipeBlocked = false;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_CURRENT_PAGE, currentPage);
        outState.putBoolean(STATE_MORE_APPS, moreAppsExpanded);
        super.onSaveInstanceState(outState);
    }

    private void loadPairedEndpoint() {
        SharedPreferences preferences = getSharedPreferences(PREFS_CONNECTION, MODE_PRIVATE);
        String host = preferences.getString(PREF_PC_HOST, null);
        int port = preferences.getInt(PREF_PC_PORT, DEFAULT_SERVER_PORT);
        if (host != null && !host.trim().isEmpty() && port >= 1 && port <= 65535) {
            pairedServerIp = host.trim();
            pairedServerPort = port;
            preferredServerIp = pairedServerIp;
        }
        updatePairedEndpointText();
        updatePairingGateVisibility();
    }

    private void updatePairingGateVisibility() {
        if (pairingGateOverlay == null) {
            return;
        }
        runOnUiThread(() -> pairingGateOverlay.setVisibility(
                pairedServerIp == null ? View.VISIBLE : View.GONE));
    }

    private void saveGateEndpoint() {
        String raw = gateEndpointInput == null ? "" : gateEndpointInput.getText().toString();
        String[] endpoint = parseEndpoint(raw);
        if (endpoint == null) {
            setActionStatus(getString(R.string.pairing_invalid));
            return;
        }
        String enteredToken = gateTokenInput == null ? "" : gateTokenInput.getText().toString().trim();
        int port = Integer.parseInt(endpoint[1]);
        savePairedEndpoint(endpoint[0], port);
        if (!enteredToken.isEmpty()) {
            savePairToken(enteredToken);
        }
        setActionStatus(getString(R.string.pairing_saved));
        checkStatus();
    }

    private void savePairedEndpoint(String host, int port) {
        boolean endpointChanged = !host.equals(pairedServerIp) || port != pairedServerPort;
        pairedServerIp = host;
        pairedServerPort = port;
        preferredServerIp = host;
        if (endpointChanged) {
            // Uç nokta değişti: eski token yeni host'a asla gönderilmesin.
            wipeStoredPairToken();
            if (pcTokenInput != null) {
                pcTokenInput.setText("");
            }
        }
        getSharedPreferences(PREFS_CONNECTION, MODE_PRIVATE)
                .edit()
                .putString(PREF_PC_HOST, host)
                .putInt(PREF_PC_PORT, port)
                .apply();
        updatePairedEndpointText();
        updatePairingGateVisibility();
    }

    private void wipeStoredPairToken() {
        getSharedPreferences(PREFS_PAIR_TOKEN, MODE_PRIVATE).edit().clear().apply();
    }

    private void savePairToken(String token) {
        if (pairedServerIp == null || token == null || token.isEmpty()) {
            return;
        }
        getSharedPreferences(PREFS_PAIR_TOKEN, MODE_PRIVATE)
                .edit()
                .putString(PREF_TOKEN_HOST, pairedServerIp)
                .putInt(PREF_TOKEN_PORT, pairedServerPort)
                .putString(PREF_TOKEN_VALUE, token)
                .apply();
        if (pcTokenInput != null) {
            pcTokenInput.setText("");
        }
    }

    private void saveTokenFromInput() {
        String entered = pcTokenInput == null ? "" : pcTokenInput.getText().toString().trim();
        if (entered.isEmpty()) {
            setActionStatus(getString(R.string.pairing_token_empty));
            return;
        }
        if (pairedServerIp == null) {
            setActionStatus(getString(R.string.pairing_invalid));
            return;
        }
        savePairToken(entered);
        setActionStatus(getString(R.string.pairing_token_saved));
    }

    private void clearPairToken() {
        wipeStoredPairToken();
        if (pcTokenInput != null) {
            pcTokenInput.setText("");
        }
        setActionStatus(getString(R.string.pairing_token_cleared));
    }

    private void updatePairedEndpointText() {
        if (pcEndpointText == null) {
            return;
        }
        runOnUiThread(() -> {
            if (pairedServerIp == null) {
                pcEndpointText.setText(R.string.pairing_current_none);
                if (pcEndpointInput != null && pcEndpointInput.getText().length() == 0) {
                    pcEndpointInput.setHint(R.string.pairing_endpoint_hint);
                }
            } else {
                pcEndpointText.setText(getString(R.string.pairing_current,
                        pairedServerIp, pairedServerPort));
                if (pcEndpointInput != null) {
                    pcEndpointInput.setText(pairedServerIp + ":" + pairedServerPort);
                }
            }
        });
    }

    private int endpointPortFor(String ip) {
        if (ip != null && ip.equals(pairedServerIp)) {
            return pairedServerPort;
        }
        return DEFAULT_SERVER_PORT;
    }

    private String endpointUrl(String ip, String path) {
        return "http://" + ip + ":" + endpointPortFor(ip) + path;
    }

    // Token yalnızca tam eşleşen host+port için döndürülür; yedek adreslere,
    // UDP keşfine ve Ajan Konsolu'na asla verilmez.
    private String launcherTokenFor(String host, int port) {
        if (host == null || pairedServerIp == null
                || !host.equals(pairedServerIp) || port != pairedServerPort) {
            return null;
        }
        SharedPreferences preferences = getSharedPreferences(PREFS_PAIR_TOKEN, MODE_PRIVATE);
        String storedHost = preferences.getString(PREF_TOKEN_HOST, null);
        int storedPort = preferences.getInt(PREF_TOKEN_PORT, -1);
        if (!host.equals(storedHost) || port != storedPort) {
            return null;
        }
        String token = preferences.getString(PREF_TOKEN_VALUE, null);
        return (token == null || token.isEmpty()) ? null : token;
    }

    private void addAuthorization(HttpURLConnection connection, String host, int port) {
        String token = launcherTokenFor(host, port);
        if (token != null) {
            connection.setRequestProperty("Authorization", "Bearer " + token);
        }
    }

    private String[] parseEndpoint(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            if (text.startsWith("phonepcbridge://") || text.startsWith("phonepclauncher://")) {
                Uri uri = Uri.parse(text);
                String host = uri.getQueryParameter("host");
                String portValue = uri.getQueryParameter("port");
                int port = portValue == null ? DEFAULT_SERVER_PORT : Integer.parseInt(portValue);
                return validEndpoint(host, port);
            }
            if (text.contains("://")) {
                Uri uri = Uri.parse(text);
                String host = uri.getHost();
                int port = uri.getPort() > 0 ? uri.getPort() : DEFAULT_SERVER_PORT;
                return validEndpoint(host, port);
            }
            int slash = text.indexOf('/');
            if (slash >= 0) {
                text = text.substring(0, slash);
            }
            int query = text.indexOf('?');
            if (query >= 0) {
                text = text.substring(0, query);
            }
            String host = text;
            int port = DEFAULT_SERVER_PORT;
            int colon = text.lastIndexOf(':');
            if (colon > 0 && text.indexOf(':') == colon) {
                host = text.substring(0, colon);
                port = Integer.parseInt(text.substring(colon + 1));
            }
            return validEndpoint(host, port);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String[] validEndpoint(String host, int port) {
        if (host == null) {
            return null;
        }
        host = host.trim();
        if (host.isEmpty() || port < 1 || port > 65535
                || host.contains(" ") || host.contains("/") || host.contains("?")) {
            return null;
        }
        return new String[]{host, String.valueOf(port)};
    }

    private void handlePairIntent(Intent intent) {
        if (intent == null || intent.getData() == null) {
            return;
        }
        Uri uri = intent.getData();
        String scheme = uri.getScheme();
        if ((!"phonepcbridge".equals(scheme) && !"phonepclauncher".equals(scheme))
                || !"pair".equals(uri.getHost())) {
            return;
        }
        String[] endpoint = parseEndpoint(uri.toString());
        if (endpoint != null) {
            savePairedEndpoint(endpoint[0], Integer.parseInt(endpoint[1]));
            setActionStatus(getString(R.string.pairing_saved));
            checkStatus();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handlePairIntent(intent);
    }

    private void saveManualEndpoint() {
        String[] endpoint = parseEndpoint(pcEndpointInput.getText().toString());
        if (endpoint == null) {
            setActionStatus(getString(R.string.pairing_invalid));
            return;
        }
        String enteredToken = pcTokenInput == null ? "" : pcTokenInput.getText().toString().trim();
        int port = Integer.parseInt(endpoint[1]);
        savePairedEndpoint(endpoint[0], port);
        if (!enteredToken.isEmpty()) {
            savePairToken(enteredToken);
        }
        setActionStatus(getString(R.string.pairing_saved));
        checkStatus();
    }

    private static final class DiscoveredPc {
        final String host;
        final int port;
        final String name;

        DiscoveredPc(String host, int port, String name) {
            this.host = host;
            this.port = port;
            this.name = name;
        }

        String displayLabel() {
            if (name != null && !name.isEmpty()) {
                return name + " (" + host + ":" + port + ")";
            }
            return host + ":" + port;
        }
    }

    private void startQrScan() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_REQUEST);
            return;
        }
        launchQrScanner();
    }

    private void launchQrScanner() {
        try {
            Intent intent = new Intent(this, QrScannerActivity.class);
            startActivityForResult(intent, QR_SCAN_REQUEST);
        } catch (Exception e) {
            setActionStatus("QR tarayıcı açılamadı: " + e.getMessage());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                launchQrScanner();
            } else {
                setActionStatus("QR taramak için kamera izni gerekli");
            }
        }
    }

    private void applyScannedQr(String raw) {
        String[] endpoint = parseEndpoint(raw);
        if (endpoint == null) {
            setActionStatus(getString(R.string.pairing_invalid));
            return;
        }
        savePairedEndpoint(endpoint[0], Integer.parseInt(endpoint[1]));
        setActionStatus(getString(R.string.pairing_saved));
        checkStatus();
    }

    private void discoverAndConnect() {
        setActionStatus(getString(R.string.connection_checking));
        executor.execute(() -> {
            List<DiscoveredPc> foundList = discoverAllPcsByUdp();
            if (foundList.isEmpty()) {
                String fallback = scanUsbTetherServer();
                runOnUiThread(() -> {
                    if (fallback == null) {
                        setActionStatus(getString(R.string.pairing_not_found));
                    } else {
                        checkStatus();
                    }
                });
                return;
            }
            if (foundList.size() == 1) {
                DiscoveredPc pc = foundList.get(0);
                savePairedEndpoint(pc.host, pc.port);
                discoveredTetherIp = pc.host;
                runOnUiThread(() -> {
                    setActionStatus(getString(R.string.pairing_saved));
                    checkStatus();
                });
                return;
            }
            runOnUiThread(() -> showDiscoveredPcPicker(foundList));
        });
    }

    private void showDiscoveredPcPicker(List<DiscoveredPc> pcs) {
        String[] labels = new String[pcs.size()];
        for (int i = 0; i < pcs.size(); i++) {
            labels[i] = pcs.get(i).displayLabel();
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.pairing_pick_pc)
                .setItems(labels, (dialog, which) -> {
                    DiscoveredPc pc = pcs.get(which);
                    savePairedEndpoint(pc.host, pc.port);
                    discoveredTetherIp = pc.host;
                    setActionStatus(getString(R.string.pairing_saved));
                    checkStatus();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String discoverPcByUdp() {
        List<DiscoveredPc> found = discoverAllPcsByUdp();
        if (found.isEmpty()) {
            return null;
        }
        DiscoveredPc first = found.get(0);
        savePairedEndpoint(first.host, first.port);
        discoveredTetherIp = first.host;
        return first.host;
    }

    // PC, UDP broadcast'a yanıt verir. Aynı ağdaki tüm açık köprü uygulamalarını
    // toplar; tek varsa bağlanır, birden fazla varsa kullanıcıya seçtirir.
    private List<DiscoveredPc> discoverAllPcsByUdp() {
        List<DiscoveredPc> results = new ArrayList<>();
        Set<String> seenEndpoints = new HashSet<>();
        Set<String> targets = new LinkedHashSet<>();
        targets.add("255.255.255.255");
        for (String ownIp : ownIpv4Addresses()) {
            String base = ipv4Base(ownIp);
            if (base != null) {
                targets.add(base + "255");
            }
        }
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            socket.setBroadcast(true);
            socket.setSoTimeout(300);
            byte[] message = DISCOVERY_MESSAGE.getBytes(StandardCharsets.US_ASCII);
            for (String target : targets) {
                try {
                    DatagramPacket packet = new DatagramPacket(
                            message, message.length,
                            InetAddress.getByName(target), DISCOVERY_PORT);
                    socket.send(packet);
                } catch (Exception ignored) {
                }
            }
            Set<String> own = ownIpv4Addresses();
            long deadline = SystemClock.elapsedRealtime() + 2000;
            byte[] buffer = new byte[1024];
            while (SystemClock.elapsedRealtime() < deadline) {
                DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(response);
                } catch (SocketTimeoutException ignored) {
                    continue;
                }
                String host = response.getAddress().getHostAddress();
                if (host == null || own.contains(host)) {
                    continue;
                }
                String body = new String(response.getData(), 0, response.getLength(),
                        StandardCharsets.UTF_8);
                try {
                    JSONObject json = new JSONObject(body);
                    if (!"phone-pc-bridge".equals(json.optString("app"))) {
                        continue;
                    }
                    int port = json.optInt("port", DEFAULT_SERVER_PORT);
                    if (port < 1 || port > 65535) {
                        continue;
                    }
                    String key = host + ":" + port;
                    if (seenEndpoints.add(key)) {
                        String name = json.optString("name", "");
                        results.add(new DiscoveredPc(host, port, name));
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (socket != null) {
                socket.close();
            }
        }
        return results;
    }

    private void setConnection(String serverIp) {
        preferredServerIp = serverIp;
        int labelResource;
        if ("127.0.0.1".equals(serverIp)) {
            labelResource = R.string.connection_usb;
        } else if (serverIp.equals(pairedServerIp)) {
            labelResource = R.string.connection_paired;
        } else {
            labelResource = R.string.connection_pc_lan;
        }
        runOnUiThread(() -> {
            statusText.setText(labelResource);
            statusText.setTextColor(getColor(R.color.deck_mint));
            statusText.setBackgroundResource(R.drawable.bg_connection_chip);
            if (landStatusChip != null) {
                landStatusChip.setText(labelResource);
                landStatusChip.setTextColor(getColor(R.color.deck_mint));
                landStatusChip.setBackgroundResource(R.drawable.bg_connection_chip);
            }
        });
    }

    private void setDisconnected() {
        runOnUiThread(() -> {
            statusText.setText(R.string.connection_offline);
            statusText.setTextColor(getColor(R.color.deck_danger));
            statusText.setBackgroundResource(R.drawable.bg_connection_offline);
            if (landStatusChip != null) {
                landStatusChip.setText(R.string.connection_offline);
                landStatusChip.setTextColor(getColor(R.color.deck_danger));
                landStatusChip.setBackgroundResource(R.drawable.bg_connection_offline);
            }
        });
    }

    private void setNowPlaying(String text, String artist, String source, boolean playing, long positionMs, long durationMs) {
        String value = text == null ? "" : text.trim();
        String artistValue = artist == null ? "" : artist.trim();
        String sourceValue = mediaSourceLabel(source);
        long duration = Math.max(0, durationMs);
        long position = Math.max(0, Math.min(positionMs, duration));
        runOnUiThread(() -> {
            hasMediaTimeline = duration > 0 && !value.isEmpty();
            String displayTitle = value.isEmpty() ? getString(R.string.window_not_found) : value;
            String detail = artistValue;
            if (!sourceValue.isEmpty()) detail = detail.isEmpty() ? sourceValue : detail + " · " + sourceValue;
            String subText = !detail.isEmpty()
                    ? getString(R.string.now_playing_source_format, detail)
                    : value.isEmpty() ? getString(R.string.now_playing_source_waiting) : getString(R.string.window_heading);
            nowPlayingText.setText(displayTitle);
            nowPlayingSourceText.setText(subText);
            if (deckNowPlayingTitle != null) {
                deckNowPlayingTitle.setText(displayTitle);
            }
            if (deckNowPlayingSub != null) {
                deckNowPlayingSub.setText(subText);
            }
            if (deckPlayPause != null) {
                deckPlayPause.setText(playing ? "❚❚" : "▶");
            }
            if (heroPlayPause != null) {
                heroPlayPause.setText(playing ? "❚❚" : "▶");
            }
            if (landMediaTitle != null) {
                landMediaTitle.setText(displayTitle);
            }
            if (landMediaSub != null) {
                landMediaSub.setText(subText);
            }
            if (landPlayPause != null) {
                landPlayPause.setText(playing ? "❚❚" : "▶");
            }
            int visibility = hasMediaTimeline ? View.VISIBLE : View.GONE;
            mediaProgress.setVisibility(visibility);
            mediaPositionText.setVisibility(visibility);
            mediaDurationText.setVisibility(visibility);
            if (deckMediaProgress != null) {
                deckMediaProgress.setVisibility(visibility);
            }
            if (landMediaProgress != null) {
                landMediaProgress.setVisibility(hasMediaTimeline ? View.VISIBLE : View.INVISIBLE);
            }
            if (hasMediaTimeline) {
                int progress = (int) Math.min(1000, (position * 1000L) / duration);
                String posStr = formatMediaTime(position);
                String durStr = formatMediaTime(duration);
                mediaProgress.setProgress(progress);
                if (deckMediaProgress != null) {
                    deckMediaProgress.setProgress(progress);
                }
                if (landMediaProgress != null) {
                    landMediaProgress.setProgress(progress);
                }
                mediaPositionText.setText(posStr);
                mediaDurationText.setText(durStr);
                if (landMediaPos != null) landMediaPos.setText(posStr);
                if (landMediaDur != null) landMediaDur.setText(durStr);
            } else {
                if (landMediaPos != null) landMediaPos.setText("0:00");
                if (landMediaDur != null) landMediaDur.setText("--:--");
            }
        });
    }

    private String formatMediaTime(long millis) {
        long seconds = Math.max(0, millis / 1000);
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private String mediaSourceLabel(String source) {
        String value = source == null ? "" : source.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.isEmpty()) return "";
        if (value.contains("firefox")) return "Firefox";
        if (value.contains("chrome")) return "Chrome";
        if (value.contains("msedge") || value.contains("edge")) return "Microsoft Edge";
        if (value.contains("spotify")) return "Spotify";
        if (value.contains("zunemusic") || value.contains("music")) return "YouTube Music / Medya";
        if (value.contains("vlc")) return "VLC";
        if (value.contains("foobar")) return "foobar2000";
        int underscore = value.indexOf('_');
        String app = underscore > 0 ? value.substring(0, underscore) : value;
        int dot = app.lastIndexOf('.');
        return dot >= 0 && dot < app.length() - 1 ? app.substring(dot + 1) : app;
    }

    private void setActionStatus(String text) {
        runOnUiThread(() -> {
            if (text == null || text.trim().isEmpty()) {
                return;
            }
            if (gateStatusText != null && pairingGateOverlay != null
                    && pairingGateOverlay.getVisibility() == View.VISIBLE) {
                gateStatusText.setText(text);
            }
            if (actionText == null) {
                return;
            }
            actionText.setText(text);
            actionText.setVisibility(View.VISIBLE);
            uiHandler.removeCallbacks(hideActionToast);
            uiHandler.postDelayed(hideActionToast, 2600);
        });
    }

    private void checkStatus() {
        setActionStatus(getString(R.string.connection_checking));
        actionExecutor.execute(() -> request("/health", false, ""));
    }

    private void startStatusPolling() {
        statusScheduler.scheduleWithFixedDelay(
                () -> executor.execute(this::requestStatus), 0, 3, TimeUnit.SECONDS);
        statusScheduler.scheduleWithFixedDelay(
                () -> executor.execute(this::requestVolume), 4, 10, TimeUnit.SECONDS);
        statusScheduler.scheduleWithFixedDelay(
                () -> executor.execute(this::requestObsScenes), 6, 20, TimeUnit.SECONDS);
        statusScheduler.scheduleWithFixedDelay(
                () -> executor.execute(this::refreshDeckRunningApps), 2, 5, TimeUnit.SECONDS);
    }

    private void requestStatus() {
        try {
            JSONObject json = readJson("/status");
            boolean hasMedia = json.optBoolean("mediaAvailable", false);
            String title = hasMedia ? json.optString("mediaTitle", "").trim() : json.optString("nowPlaying", "").trim();
            setNowPlaying(title, hasMedia ? json.optString("mediaArtist", "") : "",
                    hasMedia ? json.optString("mediaSource", "") : "",
                    hasMedia && json.optBoolean("mediaPlaying", false),
                    json.optLong("mediaPositionMs", 0), json.optLong("mediaDurationMs", 0));
            updateSystemStatus(json);
        } catch (Exception exception) {
            setDisconnected();
            setNowPlaying(getString(R.string.pc_unreachable), "", "", false, 0, 0);
        }
    }

    private void launch(String action) {
        String label = actionLabel(action);
        setActionStatus(getString(R.string.action_sending, label));
        actionExecutor.execute(() -> request("/launch/" + action, true, label));
    }

    private void mouseMove(int dx, int dy) {
        if (dx == 0 && dy == 0) {
            return;
        }
        // Her dokunma olayı ayrı istek üretmez; hareketler birikimde birleşir,
        // gönderici tek isteğe sıkıştırıp gönderir. Kuyruk şişmez, imleç
        // parmağın gerisinde birikmez.
        synchronized (mouseLock) {
            mousePendingDx += dx;
            mousePendingDy += dy;
            if (mouseSenderActive) {
                return;
            }
            mouseSenderActive = true;
        }
        mouseExecutor.execute(this::drainMouseMoves);
    }

    private void drainMouseMoves() {
        while (true) {
            int dx;
            int dy;
            synchronized (mouseLock) {
                dx = Math.max(-500, Math.min(500, mousePendingDx));
                dy = Math.max(-1000, Math.min(1000, mousePendingDy));
                mousePendingDx -= dx;
                mousePendingDy -= dy;
                if (dx == 0 && dy == 0) {
                    mouseSenderActive = false;
                    return;
                }
            }
            JSONObject payload = new JSONObject();
            try {
                payload.put("dx", dx);
                payload.put("dy", dy);
                sendMouseJson("/mouse/move", payload);
            } catch (Exception ignored) {
                // Düşen kare bir sonraki birikime devredilir; hata yazısı basma.
            }
        }
    }

    private String[] orderedServerIps() {
        List<String> ips = new ArrayList<>();
        // Son başarılı bağlantı önce denenir; ölü bir eşleşen IP her isteğe
        // tam bağlantı zaman aşımı (2,5 sn) gecikmesi eklemesin.
        String preferred = preferredServerIp;
        if (preferred != null) {
            ips.add(preferred);
        }
        String paired = pairedServerIp;
        if (paired != null && !ips.contains(paired)) {
            ips.add(paired);
        }
        for (String ip : SERVER_IPS) {
            if (!ips.contains(ip)) {
                ips.add(ip);
            }
        }
        String tether = discoveredTetherIp;
        if (tether != null && !ips.contains(tether)) {
            ips.add(Math.min(1, ips.size()), tether);
        }
        return ips.toArray(new String[0]);
    }

    private String[] wakeServerIps() {
        return orderedServerIps();
    }

    private Set<String> ownIpv4Addresses() {
        Set<String> addresses = new HashSet<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                Enumeration<InetAddress> inetAddresses = networkInterface.getInetAddresses();
                while (inetAddresses.hasMoreElements()) {
                    InetAddress address = inetAddresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        addresses.add(address.getHostAddress());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return addresses;
    }

    private static String ipv4Base(String ip) {
        int lastDot = ip.lastIndexOf('.');
        return lastDot > 0 ? ip.substring(0, lastDot + 1) : null;
    }

    private List<String> usbTetherSubnets() {
        List<String> tetherBases = new ArrayList<>();
        List<String> otherBases = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                String name = networkInterface.getName().toLowerCase();
                boolean tetherName = name.contains("rndis") || name.contains("ncm") || name.contains("usb");
                Enumeration<InetAddress> inetAddresses = networkInterface.getInetAddresses();
                while (inetAddresses.hasMoreElements()) {
                    InetAddress address = inetAddresses.nextElement();
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) {
                        continue;
                    }
                    String base = ipv4Base(address.getHostAddress());
                    if (base == null) {
                        continue;
                    }
                    if (tetherName) {
                        if (!tetherBases.contains(base)) {
                            tetherBases.add(base);
                        }
                    } else if (!otherBases.contains(base)) {
                        otherBases.add(base);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        List<String> bases = new ArrayList<>(tetherBases);
        for (String base : otherBases) {
            if (!bases.contains(base)) {
                bases.add(base);
            }
        }
        for (String base : new String[]{"192.168.42.", "192.168.43."}) {
            if (!bases.contains(base)) {
                bases.add(base);
            }
        }
        return bases;
    }

    private boolean probeLauncher(String ip) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, endpointPortFor(ip)), 250);
            socket.setSoTimeout(400);
            OutputStream output = socket.getOutputStream();
            // Keşif yoklamasıdır: hiçbir koşulda token gönderilmez.
            output.write("GET /health HTTP/1.0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            output.flush();
            byte[] buffer = new byte[128];
            int read = socket.getInputStream().read(buffer);
            if (read <= 0) {
                return false;
            }
            String response = new String(buffer, 0, read, StandardCharsets.US_ASCII);
            return response.contains("200") && response.contains("ok");
        } catch (Exception ignored) {
            return false;
        }
    }

    private String scanSubnetForLauncher(String base) {
        Set<String> own = ownIpv4Addresses();
        ExecutorService pool = Executors.newFixedThreadPool(32);
        List<java.util.concurrent.Future<String>> futures = new ArrayList<>();
        for (int host = 2; host <= 254; host++) {
            final String ip = base + host;
            if (own.contains(ip)) {
                continue;
            }
            futures.add(pool.submit(() -> probeLauncher(ip) ? ip : null));
        }
        long deadline = SystemClock.elapsedRealtime() + 3000;
        String found = null;
        for (java.util.concurrent.Future<String> future : futures) {
            long remaining = deadline - SystemClock.elapsedRealtime();
            if (remaining <= 0) {
                break;
            }
            try {
                String result = future.get(remaining, TimeUnit.MILLISECONDS);
                if (result != null) {
                    found = result;
                    break;
                }
            } catch (Exception ignored) {
                break;
            }
        }
        pool.shutdownNow();
        return found;
    }

    // Önce UDP keşfi dener; yanıt yoksa USB bağlama/Wi-Fi alt ağlarını
    // /health ile tarar. Son kullanıcı için geliştirici ayarı (ADB) gerekmez.
    private String scanUsbTetherServer() {
        if (SystemClock.elapsedRealtime() - lastTetherScanAt < 8000) {
            return discoveredTetherIp;
        }
        if (!tetherScanRunning.compareAndSet(false, true)) {
            return discoveredTetherIp;
        }
        lastTetherScanAt = SystemClock.elapsedRealtime();
        try {
            String foundByUdp = discoverPcByUdp();
            if (foundByUdp != null) {
                return foundByUdp;
            }
            for (String base : usbTetherSubnets()) {
                String found = scanSubnetForLauncher(base);
                if (found != null) {
                    discoveredTetherIp = found;
                    savePairedEndpoint(found, endpointPortFor(found));
                    return found;
                }
            }
            return discoveredTetherIp;
        } finally {
            tetherScanRunning.set(false);
        }
    }

    private String sendMouseJson(String path, JSONObject payload) throws Exception {
        try {
            return sendMouseJsonTo(path, payload, orderedServerIps());
        } catch (Exception error) {
            String tetherIp = scanUsbTetherServer();
            if (tetherIp != null) {
                return sendMouseJsonTo(path, payload, new String[]{tetherIp});
            }
            throw error;
        }
    }

    private String sendMouseJsonTo(String path, JSONObject payload, String[] ips) throws Exception {
        Exception lastError = null;
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(endpointUrl(serverIp, path));
                connection = (HttpURLConnection) url.openConnection();
                addAuthorization(connection, serverIp, endpointPortFor(serverIp));
                connection.setConnectTimeout(1000);
                connection.setReadTimeout(1000);
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
                int code = connection.getResponseCode();
                java.io.InputStream stream = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String body = readBody(stream);
                if (code < 200 || code >= 300) {
                    throw new java.io.IOException(body);
                }
                preferredServerIp = serverIp;
                // disconnect() çağrılmıyor: bağlantı havuza döner, sonraki
                // fare kareleri aynı TCP bağlantısını kullanır.
                return body;
            } catch (Exception exception) {
                lastError = exception;
            }
        }
        throw lastError == null ? new java.io.IOException("No launcher endpoint") : lastError;
    }

    private void mouseClick(String button) {
        String action = "right".equals(button) ? "mouse_click_right" : "mouse_click_left";
        String label = actionLabel(action);
        setActionStatus(getString(R.string.action_sending, label));
        JSONObject payload = new JSONObject();
        try {
            payload.put("button", button);
        } catch (Exception ignored) {
            return;
        }
        mouseExecutor.execute(() -> {
            try {
                sendMouseJson("/mouse/click", payload);
                setActionStatus(getString(R.string.action_sent, label));
            } catch (Exception exception) {
                setActionStatus(getString(R.string.action_failed, label));
            }
        });
    }

    private void mouseScroll(int delta) {
        String action = delta > 0 ? "mouse_scroll_up" : "mouse_scroll_down";
        String label = actionLabel(action);
        setActionStatus(getString(R.string.action_sending, label));
        JSONObject payload = new JSONObject();
        try {
            payload.put("delta", delta);
        } catch (Exception ignored) {
            return;
        }
        mouseExecutor.execute(() -> {
            try {
                sendMouseJson("/mouse/scroll", payload);
                setActionStatus(getString(R.string.action_sent, label));
            } catch (Exception exception) {
                setActionStatus(getString(R.string.action_failed, label));
            }
        });
    }

    private void setupKeyboardPage() {
        GridLayout keys = findViewById(R.id.keyboardKeys);
        GridLayout nav = findViewById(R.id.keyboardNav);
        GridLayout clipboard = findViewById(R.id.keyboardClipboard);
        GridLayout system = findViewById(R.id.keyboardSystem);

        addKeyboardButton(keys, getString(R.string.key_enter), new String[]{"enter"}, true);
        addKeyboardButton(keys, getString(R.string.key_backspace), new String[]{"backspace"}, false);
        addKeyboardButton(keys, getString(R.string.key_delete), new String[]{"delete"}, false);
        addKeyboardButton(keys, getString(R.string.key_escape), new String[]{"escape"}, false);
        addKeyboardButton(keys, getString(R.string.key_tab), new String[]{"tab"}, false);
        addKeyboardButton(keys, getString(R.string.key_space), new String[]{"space"}, false);

        addKeyboardButton(nav, getString(R.string.key_left), new String[]{"left"}, false);
        addKeyboardButton(nav, getString(R.string.key_up), new String[]{"up"}, false);
        addKeyboardButton(nav, getString(R.string.key_right), new String[]{"right"}, false);
        addKeyboardButton(nav, getString(R.string.key_down), new String[]{"down"}, false);

        addKeyboardButton(clipboard, getString(R.string.key_copy), new String[]{"ctrl", "c"}, false);
        addKeyboardButton(clipboard, getString(R.string.key_paste), new String[]{"ctrl", "v"}, false);
        addKeyboardButton(clipboard, getString(R.string.key_cut), new String[]{"ctrl", "x"}, false);
        addKeyboardButton(clipboard, getString(R.string.key_select_all), new String[]{"ctrl", "a"}, false);

        addKeyboardButton(system, getString(R.string.key_alt_tab), new String[]{"alt", "tab"}, false);
        addKeyboardButton(system, getString(R.string.key_task_manager),
                new String[]{"ctrl", "shift", "escape"}, false);
        addKeyboardButton(system, getString(R.string.key_desktop), new String[]{"win", "d"}, false);
        addKeyboardButton(system, getString(R.string.key_alt_f4), new String[]{"alt", "f4"}, false);

        findViewById(R.id.keyboardSendButton).setOnClickListener(view -> sendKeyboardText());
        View keyboardButtonsPanel = findViewById(R.id.keyboardButtonsPanel);
        keyboardButtonsPanel.setVisibility(View.GONE);
        keyboardInput.setOnFocusChangeListener((view, hasFocus) ->
                keyboardButtonsPanel.setVisibility(hasFocus ? View.VISIBLE : View.GONE));
        keyboardInput.setOnClickListener(view -> keyboardButtonsPanel.setVisibility(View.VISIBLE));
        keyboardInput.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_GO) {
                sendKeyboardText();
                return true;
            }
            return false;
        });
    }

    private void addKeyboardButton(GridLayout container, String label, String[] keys, boolean accent) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(getColor(accent ? R.color.deck_amber : R.color.deck_text));
        button.setTextSize(12);
        button.setMinWidth(0);
        button.setAllCaps(false);
        button.setBackgroundResource(accent ? R.drawable.bg_deck_key_accent : R.drawable.bg_deck_key);
        button.setOnClickListener(view -> sendKeyboardKey(label, keys));
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = 0;
        params.height = dp(34);
        params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        params.setMargins(dp(2), dp(2), dp(2), dp(2));
        container.addView(button, params);
    }

    private void sendKeyboardKey(String label, String[] keys) {
        setActionStatus(getString(R.string.action_sending, label));
        JSONObject payload = new JSONObject();
        try {
            if (keys.length == 1) {
                payload.put("key", keys[0]);
            } else {
                JSONArray chord = new JSONArray();
                for (String key : keys) {
                    chord.put(key);
                }
                payload.put("keys", chord);
            }
        } catch (Exception ignored) {
            return;
        }
        mouseExecutor.execute(() -> {
            try {
                sendMouseJson("/keyboard/key", payload);
                setActionStatus(getString(R.string.action_key_sent, label));
            } catch (Exception exception) {
                setActionStatus(getString(R.string.action_key_failed, label));
            }
        });
    }

    private void sendKeyboardText() {
        String text = keyboardInput.getText().toString();
        if (text.trim().isEmpty()) {
            setActionStatus(getString(R.string.keyboard_empty));
            return;
        }
        setActionStatus(getString(R.string.action_sending, getString(R.string.keyboard_send_text)));
        JSONObject payload = new JSONObject();
        try {
            payload.put("text", text);
        } catch (Exception ignored) {
            return;
        }
        mouseExecutor.execute(() -> {
            try {
                sendMouseJson("/keyboard/text", payload);
                setActionStatus(getString(R.string.keyboard_text_sent));
            } catch (Exception exception) {
                setActionStatus(getString(R.string.action_failed,
                        getString(R.string.keyboard_send_text)));
            }
        });
    }

    private void bindMouseTouchpad(View touchpad) {
        final float[] last = {0f, 0f};
        final boolean[] active = {false};
        // 2.5x hassasiyet: parmak hareketi PC imlecinde daha hızlı karşılık verir.
        final float sensitivity = 2.5f;
        touchpad.setOnTouchListener((view, event) -> {
            view.getParent().requestDisallowInterceptTouchEvent(true);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    last[0] = event.getX();
                    last[1] = event.getY();
                    active[0] = true;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!active[0]) {
                        return true;
                    }
                    int dx = Math.round((event.getX() - last[0]) * sensitivity);
                    int dy = Math.round((event.getY() - last[1]) * sensitivity);
                    last[0] = event.getX();
                    last[1] = event.getY();
                    if (dx != 0 || dy != 0) {
                        mouseMove(dx, dy);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    active[0] = false;
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return true;
            }
        });
    }

    private String actionLabel(String action) {
        switch (action) {
            case "tlauncher": return getString(R.string.action_tlauncher);
            case "obs": return getString(R.string.action_obs);
            case "steam": return getString(R.string.action_steam);
            case "spotify": return getString(R.string.action_spotify);
            case "browser": return getString(R.string.action_browser);
            case "firefox": return getString(R.string.action_firefox);
            case "screenshot": return getString(R.string.action_screenshot);
            case "terminal": return getString(R.string.action_terminal);
            case "vscode": return getString(R.string.action_vscode);
            case "discord": return getString(R.string.action_discord);
            case "youtube_music": return getString(R.string.action_youtube_music);
            case "youtube": return getString(R.string.action_youtube);
            case "wallpaper_engine": return getString(R.string.action_wallpaper_engine);
            case "obsidian": return getString(R.string.action_obsidian);
            case "github": return getString(R.string.action_github);
            case "shutdown": return getString(R.string.action_pc_shutdown);
            case "wake": return getString(R.string.action_pc_wake);
            case "t3code": return getString(R.string.action_t3_code);
            case "volume_down": return getString(R.string.action_volume_down);
            case "seek_back": return getString(R.string.action_seek_back);
            case "play_pause": return getString(R.string.action_play_pause);
            case "seek_forward": return getString(R.string.action_seek_forward);
            case "volume_up": return getString(R.string.action_volume_up);
            case "volume_mute": return getString(R.string.action_volume_mute);
            case "discord_mute": return getString(R.string.action_discord_mute);
            case "discord_deafen": return getString(R.string.action_discord_deafen);
            case "mouse_click_left": return getString(R.string.action_mouse_click_left);
            case "mouse_click_right": return getString(R.string.action_mouse_click_right);
            case "mouse_scroll_up": return getString(R.string.action_mouse_scroll_up);
            case "mouse_scroll_down": return getString(R.string.action_mouse_scroll_down);
            default: return getString(R.string.action_generic);
        }
    }

    private void updateSystemStatus(JSONObject json) {
        runOnUiThread(() -> {
            double cpu = json.optDouble("cpuPercent", -1);
            double ram = json.optDouble("ramPercent", -1);
            if (cpu >= 0) {
                int cpuValue = Math.max(0, Math.min(100, (int) Math.round(cpu)));
                cpuProgress.setProgress(cpuValue);
                cpuText.setText(getString(R.string.percent_value, cpuValue));
                if (landCpuBar != null) landCpuBar.setProgress(cpuValue);
                if (landCpuText != null) landCpuText.setText(getString(R.string.percent_value, cpuValue));
            }
            if (ram >= 0) {
                int ramValue = Math.max(0, Math.min(100, (int) Math.round(ram)));
                String ramDetail = String.format(
                        java.util.Locale.getDefault(), "%.1f / %.1f GB",
                        json.optDouble("ramUsedGb", 0), json.optDouble("ramTotalGb", 0)
                );
                ramProgress.setProgress(ramValue);
                ramText.setText(ramDetail);
                if (landRamBar != null) landRamBar.setProgress(ramValue);
                if (landRamText != null) landRamText.setText(getString(R.string.percent_value, ramValue));
                if (landRamDetailText != null) landRamDetailText.setText(ramDetail + " bellek kullanımda");
            }
            org.json.JSONArray microphones = json.optJSONArray("microphones");
            if (microphones != null) {
                if (microphones.length() == 0) {
                    microphoneText.setText(R.string.microphone_none);
                } else {
                    StringBuilder names = new StringBuilder(getString(R.string.microphone_devices));
                    for (int i = 0; i < microphones.length(); i++) {
                        names.append(i == 0 ? ": " : "\n• ");
                        names.append(microphones.optString(i));
                    }
                    microphoneText.setText(names.toString());
                }
            }
        });
    }

    private void bindVolumeControl(SeekBar seekBar, TextView valueText, String endpoint) {
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                valueText.setText(getString(R.string.percent_value, progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                JSONObject payload = new JSONObject();
                try {
                    payload.put("endpoint", endpoint);
                    payload.put("volume", bar.getProgress());
                    actionExecutor.execute(() -> {
                        try {
                            sendJson("/volume", "PUT", payload);
                            setActionStatus(getString(R.string.action_sent,
                                    endpoint.equals("output")
                                            ? getString(R.string.audio_output)
                                            : getString(R.string.audio_input)));
                        } catch (Exception exception) {
                            setActionStatus(getString(R.string.action_failed,
                                    endpoint.equals("output")
                                            ? getString(R.string.audio_output)
                                            : getString(R.string.audio_input)));
                        }
                    });
                } catch (Exception ignored) {
                    setActionStatus(getString(R.string.connection_offline));
                }
            }
        });
    }

    private JSONObject readJson(String path) throws Exception {
        try {
            return readJsonFrom(path, orderedServerIps());
        } catch (Exception error) {
            String tetherIp = scanUsbTetherServer();
            if (tetherIp != null) {
                return readJsonFrom(path, new String[]{tetherIp});
            }
            throw error;
        }
    }

    private JSONObject readJsonFrom(String path, String[] ips) throws Exception {
        Exception lastError = null;
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(endpointUrl(serverIp, path));
                connection = (HttpURLConnection) url.openConnection();
                addAuthorization(connection, serverIp, endpointPortFor(serverIp));
                connection.setConnectTimeout(2500);
                connection.setReadTimeout(3500);
                connection.setRequestMethod("GET");
                int code = connection.getResponseCode();
                java.io.InputStream stream = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String body = readBody(stream);
                if (code < 200 || code >= 300) {
                    throw new java.io.IOException(body);
                }
                JSONObject result = new JSONObject(body);
                setConnection(serverIp);
                return result;
            } catch (Exception exception) {
                lastError = exception;
            }
            // disconnect() yok: gövde tamamen okunduğu için bağlantı havuza döner.
        }
        throw lastError == null ? new java.io.IOException("No launcher endpoint") : lastError;
    }

    private String sendJson(String path, String method, JSONObject payload) throws Exception {
        try {
            return sendJsonTo(path, method, payload, orderedServerIps());
        } catch (Exception error) {
            String tetherIp = scanUsbTetherServer();
            if (tetherIp != null) {
                return sendJsonTo(path, method, payload, new String[]{tetherIp});
            }
            throw error;
        }
    }

    private String sendJsonTo(String path, String method, JSONObject payload, String[] ips) throws Exception {
        Exception lastError = null;
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(endpointUrl(serverIp, path));
                connection = (HttpURLConnection) url.openConnection();
                addAuthorization(connection, serverIp, endpointPortFor(serverIp));
                connection.setConnectTimeout(2500);
                connection.setReadTimeout(3500);
                connection.setRequestMethod(method);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
                int code = connection.getResponseCode();
                java.io.InputStream stream = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String body = readBody(stream);
                if (code < 200 || code >= 300) {
                    throw new java.io.IOException(body);
                }
                setConnection(serverIp);
                return body;
            } catch (Exception exception) {
                lastError = exception;
            }
            // disconnect() yok: gövde tamamen okunduğu için bağlantı havuza döner.
        }
        throw lastError == null ? new java.io.IOException("No launcher endpoint") : lastError;
    }

    private String readBody(java.io.InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder body = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line);
            }
            return body.toString();
        }
    }

    private void requestVolume() {
        try {
            JSONObject json = readJson("/volume");
            JSONObject output = json.optJSONObject("output");
            JSONObject input = json.optJSONObject("input");
            runOnUiThread(() -> {
                if (output != null && !outputVolume.isPressed()) {
                    outputVolume.setProgress(output.optInt("volume", 0));
                }
                if (input != null && !inputVolume.isPressed()) {
                    inputVolume.setProgress(input.optInt("volume", 0));
                }
            });
        } catch (Exception exception) {
            setActionStatus(getString(R.string.audio_unavailable));
        }
    }

    private void refreshDeckRunningApps() {
        executor.execute(() -> {
            try {
                org.json.JSONArray apps = readJson("/running-apps").optJSONArray("apps");
                runOnUiThread(() -> {
                    renderDeckRunningAppsInto(deckRunningAppsList, apps, false);
                    renderDeckRunningAppsInto(landRunningAppsList, apps, true);
                });
            } catch (Exception ignored) {
            }
        });
    }

    private void renderDeckRunningAppsInto(LinearLayout container, org.json.JSONArray apps, boolean overlay) {
        if (container == null) return;
        container.removeAllViews();
        if (apps == null || apps.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText(R.string.running_apps_empty);
            empty.setTextColor(getColor(R.color.deck_muted));
            empty.setTextSize(12f);
            container.addView(empty);
            return;
        }
        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.optJSONObject(i);
            if (app == null) continue;
            String name = app.optString("name", "");
            String title = app.optString("title", "");
            long hwnd = app.optLong("hwnd", 0);
            long pid = app.optLong("pid", -1);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(3), 0, dp(3));
            TextView label = new TextView(this);
            label.setText(title.isEmpty() || title.equalsIgnoreCase(name) ? name : name + " — " + title);
            label.setTextColor(getColor(R.color.deck_text));
            label.setTextSize(overlay ? 14f : 13f);
            label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            label.setPadding(0, 0, dp(5), 0);
            label.setOnClickListener(view -> {
                focusDeckRunningApp(name, hwnd);
                if (overlay) hideLandRunningApps();
            });
            Button close = new Button(this);
            close.setText(R.string.running_apps_close);
            close.setTextSize(12f);
            close.setOnClickListener(view -> closeDeckRunningApp(name, pid));
            row.addView(label);
            row.addView(close);
            container.addView(row);
        }
    }

    private void focusDeckRunningApp(String name, long hwnd) {
        if (hwnd <= 0) {
            setActionStatus("Bu pencere öne getirilemiyor");
            return;
        }
        setActionStatus(name + " öne getiriliyor");
        actionExecutor.execute(() -> {
            try {
                sendJson("/focus/" + hwnd, "POST", new JSONObject());
                runOnUiThread(() -> setActionStatus(name + " öne getirildi"));
            } catch (Exception exception) {
                runOnUiThread(() -> setActionStatus(name + " öne getirilemedi"));
            }
        });
    }

    private void closeDeckRunningApp(String name, long pid) {
        if (pid <= 0) {
            setActionStatus("Geçersiz süreç");
            return;
        }
        setActionStatus(name + " kapatılıyor");
        actionExecutor.execute(() -> {
            try {
                sendJson("/close-pid/" + pid, "POST", new JSONObject());
                runOnUiThread(() -> {
                    setActionStatus(name + " kapatıldı");
                    refreshDeckRunningApps();
                });
            } catch (Exception exception) {
                String message = exception.getMessage() == null ? "" : exception.getMessage();
                try {
                    message = new JSONObject(message).optString("error", message);
                } catch (Exception ignored) {
                }
                if (message.isEmpty()) message = "Kapatılamadı";
                final String status = name + ": " + message;
                runOnUiThread(() -> setActionStatus(status));
            }
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == QR_SCAN_REQUEST) {
            if (resultCode == RESULT_OK && data != null) {
                String scanned = data.getStringExtra(QrScannerActivity.EXTRA_QR_TEXT);
                if (scanned != null && !scanned.isEmpty()) {
                    applyScannedQr(scanned);
                }
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == BACKGROUND_IMAGE_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException ignored) { }
                if (applyBackgroundImage(uri)) {
                    getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).edit()
                            .putString(PREF_BACKGROUND_IMAGE_URI, uri.toString()).apply();
                    ((TextView) findViewById(R.id.backgroundImageStatus))
                            .setText(R.string.background_image_selected_status);
                } else {
                    setActionStatus(getString(R.string.background_image_load_failed));
                }
            }
        }
    }

    private void refreshObsScenes() {
        obsStateText.setText(R.string.obs_waiting);
        actionExecutor.execute(this::requestObsScenes);
    }

    private void requestObsScenes() {
        try {
            JSONObject json = readJson("/obs/scenes");
            if (!json.optBoolean("available", false)) {
                runOnUiThread(() -> {
                    obsStateText.setText(R.string.obs_offline);
                    obsScenesContainer.removeAllViews();
                });
                return;
            }
            org.json.JSONArray scenes = json.optJSONArray("scenes");
            String currentScene = json.optString("currentProgramSceneName", "");
            if (scenes == null || scenes.length() == 0) {
                runOnUiThread(() -> {
                    obsStateText.setText(R.string.obs_no_scenes);
                    obsScenesContainer.removeAllViews();
                });
                return;
            }
            java.util.ArrayList<String> sceneNames = new java.util.ArrayList<>();
            for (int i = 0; i < scenes.length(); i++) {
                sceneNames.add(scenes.optString(i));
            }
            runOnUiThread(() -> {
                obsStateText.setText(getString(R.string.obs_current_scene, currentScene));
                obsScenesContainer.removeAllViews();
                for (String scene : sceneNames) {
                    Button button = new Button(this);
                    button.setText(scene.equals(currentScene)
                            ? scene + " · " + getString(R.string.obs_scene_active) : scene);
                    button.setTextColor(getColor(R.color.deck_text));
                    button.setTextSize(11);
                    button.setAllCaps(false);
                    button.setSingleLine(true);
                    button.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    button.setBackgroundResource(scene.equals(currentScene)
                            ? R.drawable.bg_deck_key_accent : R.drawable.bg_deck_key);
                    button.setOnClickListener(view -> selectObsScene(scene));
                    GridLayout.LayoutParams params = new GridLayout.LayoutParams();
                    params.width = 0;
                    params.height = dp(54);
                    params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                    params.setMargins(dp(4), dp(4), dp(4), dp(4));
                    obsScenesContainer.addView(button, params);
                }
            });
        } catch (Exception exception) {
            runOnUiThread(() -> {
                obsStateText.setText(R.string.obs_offline);
                obsScenesContainer.removeAllViews();
            });
        }
    }

    private void selectObsScene(String scene) {
        actionExecutor.execute(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("sceneName", scene);
                String escaped = URLEncoder.encode(scene, "UTF-8").replace("+", "%20");
                sendJson("/obs/scene/" + escaped, "POST", payload);
                runOnUiThread(() -> obsStateText.setText(
                        getString(R.string.obs_scene_changed, scene)));
                requestObsScenes();
            } catch (Exception exception) {
                runOnUiThread(() -> obsStateText.setText(
                        getString(R.string.obs_scene_failed, scene)));
            }
        });
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void request(String path, boolean isLaunch, String label) {
        String[] ips = "/launch/wake".equals(path) ? wakeServerIps() : orderedServerIps();
        if (requestFrom(path, isLaunch, label, ips)) {
            return;
        }
        String tetherIp = scanUsbTetherServer();
        if (tetherIp != null && requestFrom(path, isLaunch, label, new String[]{tetherIp})) {
            return;
        }
        setDisconnected();
        setActionStatus(isLaunch
                ? getString(R.string.action_failed, label)
                : getString(R.string.connection_offline));
    }

    private boolean requestFrom(String path, boolean isLaunch, String label, String[] ips) {
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(endpointUrl(serverIp, path));
                connection = (HttpURLConnection) url.openConnection();
                addAuthorization(connection, serverIp, endpointPortFor(serverIp));
                connection.setConnectTimeout(2500);
                connection.setReadTimeout(2500);
                connection.setRequestMethod(isLaunch ? "POST" : "GET");
                int code = connection.getResponseCode();
                java.io.InputStream stream = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                readBody(stream);
                if (code >= 200 && code < 300) {
                    setConnection(serverIp);
                    setActionStatus(isLaunch
                            ? getString(R.string.action_sent, label)
                            : getString(R.string.connection_checked));
                    return true;
                }
            } catch (Exception ignored) {
            }
            // disconnect() yok: gövde tamamen okunduğu için bağlantı havuza döner.
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncClockTicker();
    }

    @Override
    protected void onPause() {
        uiHandler.removeCallbacks(clockTicker);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(clockTicker);
        uiHandler.removeCallbacks(hideActionToast);
        statusScheduler.shutdownNow();
        executor.shutdownNow();
        mouseExecutor.shutdownNow();
        actionExecutor.shutdownNow();
        super.onDestroy();
    }
}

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
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.view.MotionEvent;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.view.ViewCompat;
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
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.net.URLEncoder;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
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
    private static final int PAGE_SETTINGS = 5;
    private static final int[] SWIPE_PAGE_ORDER = {
            PAGE_DECK, PAGE_MEDIA, PAGE_CONTROL, PAGE_PC, PAGE_SETTINGS
    };
    private static final String STATE_CURRENT_PAGE = "current_page";
    static final String PREFS_CONNECTION = "connection";
    private static final String PREFS_VISUAL = "visual";
    private static final String PREF_BACKGROUND_BRIGHTNESS = "background_brightness";
    private static final String PREF_PANEL_TRANSPARENCY = "panel_transparency";
    private static final String PREF_BACKGROUND_IMAGE_URI = "background_image_uri";
    private static final int BACKGROUND_IMAGE_REQUEST = 1102;
    private static final int PORTRAIT_IMAGE_REQUEST = 1103;
    private static final int LANDSCAPE_IMAGE_REQUEST = 1104;
    private static final String PORTRAIT_URI = "portrait_wallpaper";
    private static final String LANDSCAPE_URI = "landscape_wallpaper";
    private final ExecutorService imageLoader = Executors.newSingleThreadExecutor();
    private int wallpaperGeneration;
    private ImageView wallpaper;
    private static final int CAMERA_PERMISSION_REQUEST = 1003;
    private static final int QR_SCAN_REQUEST = 1004;
    private volatile SecurePc pairedPc;
    private final AtomicBoolean pairingBusy = new AtomicBoolean();
    private static final int DEFAULT_SERVER_PORT = 8765;
    private static final int DISCOVERY_PORT = 8766;
    private static final String DISCOVERY_MESSAGE = "PHONE_PC_BRIDGE_DISCOVER";
    // Sabit IP yok; bağlantı yalnızca QR eşleşmesi veya yerel ağ keşfi ile kurulur.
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
    private final MediaTimeline timeline = new MediaTimeline();
    private TextView deckTime;
    private long shownSecond = -1;
    private final Runnable mediaTick = this::drawTimeline;
    private TextView actionText;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable hideActionToast = () -> {
        if (actionText != null) {
            actionText.setVisibility(View.GONE);
        }
    };
    // Landscape Xeneon-style deck views (null in portrait placeholder)
    private View landscapeDeck;
    private boolean hasLandscapeDeck = false;
    private TextView landStatusChip;
    private ProgressBar landCpuBar, landRamBar, landMediaProgress;
    private TextView landCpuText, landRamText, landRamDetailText;
    private TextView landMediaTitle, landMediaSub, landMediaPos, landMediaDur;
    private Button landPlayPause;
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
    private TextView gateStatusText;
    private ScrollView rootScroll;
    private TextView pageTitle;
    private GestureDetector pageSwipeDetector;
    private boolean pageSwipeBlocked;
    private AppUpdates updates;
    private TextView pcEndpointText;
    private SeekBar backgroundBrightnessSeek;
    private SeekBar panelTransparencySeek;
    private Button deckEditToggleButton;
    private boolean deckEditMode;
    private LinearLayout appScrollContent;
    private int shortcutColumns() {
        int width = getResources().getConfiguration().screenWidthDp;
        if (isLandscapeOrientation()) width = width * 46 / 100;
        return Math.max(3, Math.min(6, (width - 24) / 72));
    }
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
    private static final String[] DECK_TILE_KEYS = {"telemetry", "media", "quick", "apps", "nav"};
    private static final int[] DECK_TILE_IDS = {
            R.id.landTelemetryCard, R.id.landMediaCard,
            R.id.landQuickGroup, R.id.landAppsGroup, R.id.landNavGroup
    };
    private EditText keyboardInput;
    private int currentPage = PAGE_DECK;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService polls = Executors.newFixedThreadPool(2);
    private final AtomicBoolean statusPending = new AtomicBoolean();
    private final AtomicBoolean volumePending = new AtomicBoolean();
    private final AtomicBoolean obsPending = new AtomicBoolean();
    private final AtomicBoolean runningPending = new AtomicBoolean();
    private boolean resumed;
    private String lastRunningApps;
    private int lastConnectionLabel;
    private long nextStatus, nextVolume, nextObs, nextRunning;
    private final Runnable pollTick = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            long now = SystemClock.elapsedRealtime();
            if (pairedPc != null && now >= nextStatus) {
                nextStatus = now + (currentPage == PAGE_DECK || currentPage == PAGE_MEDIA ? 2000 : 3000);
                pollOnce(statusPending, MainActivity.this::requestStatus);
            }
            pollVisiblePage(now);
            uiHandler.postDelayed(this, 1000);
        }
    };
    // Fare trafiği durum sorgularından ayrı kuyrukta gider; gecikme birikmez.
    private final ExecutorService mouseExecutor = Executors.newSingleThreadExecutor();
    // Kullanıcı eylemleri (düğmeler, ses, OBS) durum yoklamalarının arkasında beklemez.
    private final ExecutorService actionExecutor = Executors.newSingleThreadExecutor();
    private final MouseStream mouseStream = new MouseStream();
    private final Object mouseLock = new Object();
    private MotionBatch pendingMotion;
    private volatile int inputGeneration;

    private static final class MotionBatch {
        int dx, dy, steps;
        boolean wheel;
        long updated;
    }
    private volatile String preferredServerIp;
    private volatile String pairedServerIp;
    private volatile int pairedServerPort = DEFAULT_SERVER_PORT;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        setupFullscreen(this, findViewById(R.id.appRoot));

        statusText = findViewById(R.id.statusText);
        nowPlayingText = findViewById(R.id.nowPlayingText);
        nowPlayingSourceText = findViewById(R.id.nowPlayingSourceText);
        deckTime = findViewById(R.id.deckTime);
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
        gateStatusText = findViewById(R.id.gateStatusText);
        rootScroll = findViewById(R.id.rootScroll);
        pageTitle = findViewById(R.id.pageTitle);
        setupPageSwipe();
        setupBottomNav();
        setupLandscapeDeck();
        setupAppSection();
        setupDeckTileEditor();
        findViewById(R.id.deckNowPlaying).setOnClickListener(view -> showTab(PAGE_MEDIA));
        updates = new AppUpdates(this);
        pcEndpointText = findViewById(R.id.pcEndpointText);
        backgroundBrightnessSeek = findViewById(R.id.backgroundBrightnessSeek);
        panelTransparencySeek = findViewById(R.id.panelTransparencySeek);
        deckEditToggleButton = findViewById(R.id.deckEditToggleButton);
        findViewById(R.id.deckEditResetButton).setOnClickListener(view -> {
            getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).edit().remove("deck_tile_layout").apply();
            recreate();
        });
        deckEditToggleButton.setOnClickListener(view -> setDeckEditMode(!deckEditMode));
        improveTextContrast(findViewById(R.id.pageContent));
        if (landscapeDeck != null) improveTextContrast(landscapeDeck);
        setupVisualSettings();
        loadPairedEndpoint();
        updatePairingGateVisibility();

        int initialPage = savedInstanceState == null
                ? PAGE_DECK : savedInstanceState.getInt(STATE_CURRENT_PAGE, PAGE_DECK);
        showTab(initialPage);

        findViewById(R.id.deckVolDown).setOnClickListener(view -> launch("volume_down"));
        findViewById(R.id.deckVolMute).setOnClickListener(view -> launch("volume_mute"));
        findViewById(R.id.deckVolUp).setOnClickListener(view -> launch("volume_up"));
        findViewById(R.id.deckShot).setOnClickListener(view -> launch("screenshot"));
        findViewById(R.id.deckPlayPause).setOnClickListener(view -> launch("play_pause"));

        findViewById(R.id.obsLaunchButton).setOnClickListener(view -> launch("obs"));
        findViewById(R.id.discordLaunchButton).setOnClickListener(view -> launch("discord"));
        findViewById(R.id.key13).setOnClickListener(view -> confirmShutdown());
        findViewById(R.id.key14).setOnClickListener(view -> launch("wake"));
        findViewById(R.id.key18).setOnClickListener(view -> launch("volume_down"));
        findViewById(R.id.key19).setOnClickListener(view -> launch("seek_back"));
        findViewById(R.id.key20).setOnClickListener(view -> launch("play_pause"));
        findViewById(R.id.key21).setOnClickListener(view -> launch("seek_forward"));
        findViewById(R.id.key22).setOnClickListener(view -> launch("volume_up"));
        findViewById(R.id.key23).setOnClickListener(view -> launch("volume_mute"));
        deckRunningAppsList = findViewById(R.id.deckRunningAppsList);
        findViewById(R.id.deckRunningAppsRefresh).setOnClickListener(view -> refreshDeckRunningApps());
        findViewById(R.id.discordMute).setOnClickListener(view -> launch("discord_mute"));
        findViewById(R.id.discordDeafen).setOnClickListener(view -> launch("discord_deafen"));
        findViewById(R.id.mouseClickLeft).setOnClickListener(view -> mouseClick("left"));
        findViewById(R.id.mouseClickRight).setOnClickListener(view -> mouseClick("right"));
        findViewById(R.id.mouseScrollUp).setOnClickListener(view -> mouseScroll(3));
        findViewById(R.id.mouseScrollDown).setOnClickListener(view -> mouseScroll(-3));
        bindMouseTouchpad(findViewById(R.id.mouseTouchpad));
        keyboardInput = findViewById(R.id.keyboardInput);
        setupKeyboardPage();
        setupModes(savedInstanceState);
        findViewById(R.id.obsRefresh).setOnClickListener(view -> refreshObsScenes());
        findViewById(R.id.pcDiscoverButton).setOnClickListener(view -> discoverAndConnect());
        findViewById(R.id.pcQrScanButton).setOnClickListener(view -> startQrScan());
        findViewById(R.id.gateQrScanButton).setOnClickListener(view -> startQrScan());
        findViewById(R.id.pcForgetButton).setOnClickListener(view ->
                new AlertDialog.Builder(this).setTitle("Bu PC unutulsun mu?")
                    .setMessage("Tekrar bağlanmak için PC’de yeni bir QR oluşturman gerekecek. Kısayolların korunur.")
                    .setNegativeButton("Vazgeç", null)
                    .setPositiveButton("Unut", (dialog, which) -> forgetPc()).show());

        bindVolumeControl(outputVolume, outputVolumeText, "output");
        bindVolumeControl(inputVolume, inputVolumeText, "input");

    }

    static void setupFullscreen(android.app.Activity activity, View root) {
        android.view.Window window = activity.getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(attrs);
        }
        // Keep the background edge-to-edge. Reserve only real cutouts and the open keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets safe = insets.getInsets(
                    WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            if (view.getId() == R.id.appRoot) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child.getId() != R.id.customWallpaper && child.getId() != R.id.actionText)
                        child.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                }
            } else {
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            }
            return insets;
        });
        hideSystemBars(activity);
        ViewCompat.requestApplyInsets(root);
    }

    static void hideSystemBars(android.app.Activity activity) {
        android.view.Window window = activity.getWindow();
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) hideSystemBars(this);
    }

    private void setupVisualSettings() {
        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
        int brightness = prefs.getInt(PREF_BACKGROUND_BRIGHTNESS, 92);
        int panelAlpha = prefs.getInt(PREF_PANEL_TRANSPARENCY, 100);
        wallpaper = findViewById(R.id.customWallpaper);
        bindWallpaperMode(prefs, false, R.id.portraitMode, R.id.portraitFit, R.id.portraitFill);
        bindWallpaperMode(prefs, true, R.id.landscapeMode, R.id.landscapeFit, R.id.landscapeFill);
        findViewById(R.id.backgroundImageChooseButton).setOnClickListener(view ->
                new AlertDialog.Builder(this).setTitle("Görsel nerede kullanılsın?")
                        .setItems(new String[]{"İki yönde de", "Yalnız dikey", "Yalnız yatay"},
                                (dialog, which) -> chooseBackgroundImage(BACKGROUND_IMAGE_REQUEST + which))
                        .show());
        findViewById(R.id.backgroundImageResetButton).setOnClickListener(view -> {
            String key = isLandscapeOrientation() ? LANDSCAPE_URI : PORTRAIT_URI;
            prefs.edit().remove(prefs.contains(key) ? key : PREF_BACKGROUND_IMAGE_URI).apply();
            showSavedWallpaper();
        });
        showSavedWallpaper();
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

    private void chooseBackgroundImage(int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, requestCode);
        } catch (ActivityNotFoundException exception) {
            setActionStatus(getString(R.string.background_picker_unavailable));
        }
    }

    private void bindWallpaperMode(SharedPreferences prefs, boolean landscape, int groupId, int fitId, int fillId) {
        String key = landscape ? "fit_landscape" : "fit_portrait";
        android.widget.RadioGroup group = findViewById(groupId);
        boolean fit = prefs.getBoolean(key, !landscape);
        group.check(fit ? fitId : fillId);
        if (landscape == isLandscapeOrientation()) setWallpaperScale(fit);
        group.setOnCheckedChangeListener((buttons, id) -> {
            if (id != fitId && id != fillId) return;
            prefs.edit().putBoolean(key, id == fitId).apply();
            if (landscape == isLandscapeOrientation()) setWallpaperScale(id == fitId);
        });
    }

    private void setWallpaperScale(boolean fit) {
        wallpaper.setScaleType(fit ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
    }

    private void showSavedWallpaper() {
        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
        String key = isLandscapeOrientation() ? LANDSCAPE_URI : PORTRAIT_URI;
        String saved = prefs.getString(key, prefs.getString(PREF_BACKGROUND_IMAGE_URI, null));
        wallpaperGeneration++;
        wallpaper.setImageDrawable(null);
        updateWallpaperControls(false);
        if (saved != null) loadWallpaper(Uri.parse(saved), 0);
    }

    private void updateWallpaperControls(boolean visible) {
        String orientation = isLandscapeOrientation() ? "Yatay" : "Dikey";
        ((TextView) findViewById(R.id.backgroundImageStatus)).setText(visible
                ? orientation + " görünüm · Doldur kenarları kırpar, Sığdır tüm görseli gösterir."
                : orientation + " görünüm · Görsel seçilmedi");

        findViewById(R.id.backgroundImageResetButton).setVisibility(visible ? View.VISIBLE : View.GONE);
        backgroundBrightnessSeek.setEnabled(visible);
    }

    private void loadWallpaper(Uri uri, int request) {
        int generation = ++wallpaperGeneration;
        int edge = Math.max(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);
        imageLoader.execute(() -> {
            Bitmap decoded = null;
            try { decoded = decodeWallpaper(uri, Math.min(2560, edge)); }
            catch (Exception ignored) { }
            Bitmap result = decoded;
            int[] levels = new int[256];
            if (result != null && result.getConfig() != Bitmap.Config.HARDWARE) {
                for (int i = 0; i < levels.length; i++) {
                    int c = result.getPixel((2 * (i % 16) + 1) * result.getWidth() / 32,
                            (2 * (i / 16) + 1) * result.getHeight() / 32);
                    levels[i] = (54 * android.graphics.Color.red(c) + 183 * android.graphics.Color.green(c)
                            + 19 * android.graphics.Color.blue(c)) / 256;
                }
                java.util.Arrays.sort(levels);
            }
            float gain = Math.min(1f, 82f / Math.max(1, levels[243]));
            runOnUiThread(() -> {
                if (generation != wallpaperGeneration || isDestroyed()) return;
                if (result == null) {
                    setActionStatus(getString(R.string.background_image_load_failed));
                    return;
                }
                if (request != 0) {
                    SharedPreferences.Editor edit = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).edit();
                    if (request == BACKGROUND_IMAGE_REQUEST) {
                        edit.remove(PORTRAIT_URI).remove(LANDSCAPE_URI)
                                .putString(PREF_BACKGROUND_IMAGE_URI, uri.toString());
                    } else {
                        edit.putString(request == PORTRAIT_IMAGE_REQUEST ? PORTRAIT_URI : LANDSCAPE_URI,
                                uri.toString());
                    }
                    edit.apply();
                    if ((request == PORTRAIT_IMAGE_REQUEST && isLandscapeOrientation())
                            || (request == LANDSCAPE_IMAGE_REQUEST && !isLandscapeOrientation())) {
                        setActionStatus("Görsel diğer ekran yönü için kaydedildi");
                        showSavedWallpaper();
                        return;
                    }
                }
                // Limit bright highlights while preserving the user's brightness slider.
                wallpaper.setColorFilter(new android.graphics.ColorMatrixColorFilter(
                        new float[]{gain,0,0,0,0, 0,gain,0,0,0, 0,0,gain,0,0, 0,0,0,1,0}));
                wallpaper.setImageBitmap(result);
                updateWallpaperControls(true);
            });
        });
    }

    private Bitmap decodeWallpaper(Uri uri, int edge) throws Exception {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0 || edge <= 0) return null;
        int longest = Math.max(options.outWidth, options.outHeight);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (longest / options.inSampleSize > edge * 1.4
                || (long) options.outWidth * options.outHeight / options.inSampleSize / options.inSampleSize > 5000000L) {
            options.inSampleSize *= 2;
        }
        int orientation = 1;
        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
            android.media.ExifInterface exif = new android.media.ExifInterface(input);
            orientation = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
        } catch (java.io.IOException ignored) { }
        Bitmap bitmap;
        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(input, null, options);
        }
        if (bitmap == null || orientation < 2 || orientation > 8) return bitmap;
        Matrix matrix = new Matrix();
        switch (orientation) {
            case 2: matrix.setScale(-1, 1); break;
            case 3: matrix.setRotate(180); break;
            case 4: matrix.setScale(1, -1); break;
            case 5: matrix.setRotate(90); matrix.postScale(-1, 1); break;
            case 6: matrix.setRotate(90); break;
            case 7: matrix.setRotate(-90); matrix.postScale(-1, 1); break;
            case 8: matrix.setRotate(-90); break;
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
    }

    // Used only on the UI thread. Parse each saved object once, not once per tile.
    private JSONObject shortcutNames;
    private JSONObject shortcutLinks;

    private JSONObject readShortcutData(String key) {
        try {
            return new JSONObject(getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).getString(key, "{}"));
        } catch (org.json.JSONException ignored) { return new JSONObject(); }
    }

    private void setupAppSection() {
        shortcutNames = readShortcutData(PREF_ADDED_APP_NAMES);
        shortcutLinks = readShortcutData(PREF_CUSTOM_LINKS);
        boolean landscape = hasLandscapeDeck && isLandscapeOrientation();
        LinearLayout group = landscape ? landscapeDeck.findViewById(R.id.landAppsGroup)
                : findViewById(R.id.portraitAddedAppsContainer);
        Button add = new Button(this);
        add.setText(R.string.add_app_or_link);
        add.setTextSize(14);
        add.setAllCaps(false);
        add.setTextColor(getColor(R.color.deck_amber));
        add.setBackgroundResource(R.drawable.bg_deck_key_accent);
        add.setOnClickListener(view -> openAddMenu());
        if (landscape) {
            add.setText("+");
            add.setTextSize(22);
            add.setContentDescription(getString(R.string.add_app_or_link));
            group.setOrientation(LinearLayout.HORIZONTAL);
            group.setGravity(Gravity.CENTER_VERTICAL);
            group.addView(add, new LinearLayout.LayoutParams(dp(48), dp(48)));
        } else {
            group.addView(add, new LinearLayout.LayoutParams(-1, dp(48)));
        }

        appScrollContent = new LinearLayout(this);
        appScrollContent.setOrientation(LinearLayout.VERTICAL);
        if (landscape) {
            ScrollView scroll = new ScrollView(this);
            scroll.addView(appScrollContent, new FrameLayout.LayoutParams(-1, -2));
            group.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1f));
        } else {
            group.addView(appScrollContent, new LinearLayout.LayoutParams(-1, -2));
        }
        String saved = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE)
                .getString(PREF_ADDED_APP_ACTIONS, "");
        addedAppActions.addAll(ShortcutOrder.restore(saved));
        for (String action : addedAppActions) appendAddedApp(action);
    }

    private void appendAddedApp(String action) {
        if (appScrollContent == null || action == null || action.isEmpty()) return;
        LinearLayout row = lastDynamicAppRowWithSpace();
        if (row == null) row = newDynamicAppRow();
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setTag(action);
        tile.setBackgroundResource(R.drawable.bg_deck_icon_tile);
        tile.setPadding(dp(2), dp(3), dp(2), dp(3));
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
        caption.setTextSize(11);
        caption.setTextColor(getColor(R.color.deck_text));
        caption.setShadowLayer(dp(3), 0, dp(1), 0xFF000000);
        caption.setGravity(Gravity.CENTER);
        caption.setMaxLines(2);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(-1, -2);
        captionParams.topMargin = dp(3);
        tile.addView(caption, captionParams);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
        params.setMargins(dp(2), dp(2), dp(2), dp(2));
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
            if (addedAppActions.size() == 1) {
                showShortcutOptions(action);
                return true;
            }
            ClipData clip = ClipData.newPlainText("shortcut", action);
            boolean started = view.startDragAndDrop(clip, new View.DragShadowBuilder(view), view, 0);
            if (!started) showShortcutOptions(action);
            return true;
        });
        tile.setOnDragListener((view, event) -> {
            if (!(event.getLocalState() instanceof View)) return false;
            View source = (View) event.getLocalState();
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    return addedAppActions.contains(source.getTag());
                case DragEvent.ACTION_DRAG_ENTERED:
                    if (view != source) view.setAlpha(0.55f);
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    view.setAlpha(1f);
                    return true;
                case DragEvent.ACTION_DROP:
                    view.setAlpha(1f);
                    String from = (String) source.getTag();
                    if (source == view) view.post(() -> showShortcutOptions(from));
                    else view.post(() -> moveShortcut(from, addedAppActions.indexOf(action)));
                    return true;
                default: return true;
            }
        });
        deckIcons.bind(icon, action.startsWith("link:") ? customLinkUrl(action) : action);
    }

    private void showShortcutOptions(String action) {
        int index = addedAppActions.indexOf(action);
        if (index < 0 || isFinishing() || isDestroyed()) return;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(labelForAction(action))
                .setNegativeButton("Vazgeç", null)
                .setNeutralButton("Kaldır", (d, which) -> new AlertDialog.Builder(this)
                        .setMessage("Bu kısayol Deck’ten kaldırılsın mı?")
                        .setNegativeButton("Vazgeç", null)
                        .setPositiveButton("Kaldır", (confirm, button) -> removeAddedApp(action))
                        .show());
        if (addedAppActions.size() > 1) {
            String[] positions = new String[addedAppActions.size()];
            for (int i = 0; i < positions.length; i++) {
                positions[i] = (i + 1) + ". " + labelForAction(addedAppActions.get(i));
            }
            dialog.setTitle("Yeni sırayı seç")
                    .setSingleChoiceItems(positions, index, (d, to) -> {
                        d.dismiss();
                        moveShortcut(action, to);
                    });
        }
        dialog.show();
    }

    private void moveShortcut(String action, int to) {
        if (!ShortcutOrder.move(addedAppActions, action, to)) return;
        getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE).edit()
                .putString(PREF_ADDED_APP_ACTIONS, String.join(",", addedAppActions)).apply();
        layoutShortcuts();
    }

    // Keep the existing views, decoded icons and click handlers when changing rows.
    private void layoutShortcuts() {
        Map<String, View> tiles = new HashMap<>();
        for (int i = 0; i < appScrollContent.getChildCount(); i++) {
            ViewGroup row = (ViewGroup) appScrollContent.getChildAt(i);
            for (int k = 0; k < row.getChildCount(); k++) {
                View tile = row.getChildAt(k);
                tiles.put((String) tile.getTag(), tile);
            }
            row.removeAllViews();
        }
        appScrollContent.removeAllViews();
        LinearLayout row = null;
        for (String id : addedAppActions) {
            if (row == null || row.getChildCount() == shortcutColumns()) row = newDynamicAppRow();
            row.addView(tiles.get(id));
        }
    }

    private final DeckIcons deckIcons = new DeckIcons(this::openBridge);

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
        JSONObject item = shortcutLinks.optJSONObject(action);
        return item == null ? "" : item.optString("url", "");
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
                        JSONObject links = shortcutLinks;
                        JSONObject entry = new JSONObject();
                        entry.put("name", name);
                        entry.put("url", url);
                        links.put(id, entry);
                        JSONObject names = shortcutNames;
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

    private LinearLayout lastDynamicAppRowWithSpace() {
        if (appScrollContent == null) return null;
        for (int i = appScrollContent.getChildCount() - 1; i >= 0; i--) {
            View child = appScrollContent.getChildAt(i);
            if (child instanceof LinearLayout && "dynamic-app-row".equals(child.getTag())
                    && ((LinearLayout) child).getChildCount() < shortcutColumns()) {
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
        row.setWeightSum(shortcutColumns());
        row.setMinimumHeight(dp(72));
        appScrollContent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void openAppPicker() {
        setActionStatus("PC uygulamaları yükleniyor");
        Set<String> existing = new HashSet<>(addedAppActions);
        executor.execute(() -> {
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
                    if (id.isEmpty() || name.isEmpty() || existing.contains(action)) continue;
                    actions.add(action);
                    labels.add(group.isEmpty() ? name : name + " · " + group);
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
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
                        if (addedAppActions.contains(action)) { pickerDialog.dismiss(); return; }
                        addedAppActions.add(action);
                        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
                        try {
                            JSONObject names = shortcutNames;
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
            String source = IconSource.sourceFor(customLinkUrl(action));
            if ("https://music.youtube.com".equals(source)) return R.drawable.ic_youtube_music;
            if ("https://www.youtube.com".equals(source) || "https://youtu.be".equals(source)) return R.drawable.ic_youtube;
            if ("tile:spotify".equals(source) || "https://open.spotify.com".equals(source)) return R.drawable.ic_spotify;
            if ("tile:steam".equals(source)) return R.drawable.ic_steam;
            if ("https://github.com".equals(source)) return R.drawable.ic_github;
            if ("tile:discord".equals(source) || "https://discord.com".equals(source)) return R.drawable.logo_discord;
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
            String name = shortcutNames.optString(action, "");
            if (!name.isEmpty()) return name;
            return action.startsWith("link:") ? "Link" : action.substring("installed:".length());
        }
        for (int i = 0; i < ADDABLE_APP_ACTIONS.length; i++) {
            if (ADDABLE_APP_ACTIONS[i].equals(action)) return ADDABLE_APP_LABELS[i];
        }
        return action;
    }

    private void refreshAddedAppNames() {
        // The picker already saves labels. Only migrate shortcuts missing a label.
        Set<String> missing = new HashSet<>();
        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
        for (String id : addedAppActions) {
            if (id.startsWith("installed:") && shortcutNames.optString(id).isEmpty()) missing.add(id);
        }
        if (missing.isEmpty()) return;
        executor.execute(() -> {
            try {
                JSONArray apps = readJson("/apps").getJSONArray("apps");
                Map<String, String> labels = new HashMap<>();
                for (int i = 0; i < apps.length(); i++) {
                    JSONObject app = apps.getJSONObject(i);
                    String key = "installed:" + app.optString("id");
                    if (missing.contains(key)) labels.put(key, app.optString("name"));
                }
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    try {
                        JSONObject names = shortcutNames;
                        for (Map.Entry<String, String> item : labels.entrySet()) {
                            View tile = appScrollContent.findViewWithTag(item.getKey());
                            if (tile == null) continue;
                            names.put(item.getKey(), item.getValue());
                            tile.setContentDescription(item.getValue());
                            TextView caption = tile.findViewWithTag("tile-label");
                            if (caption != null) caption.setText(item.getValue());
                        }
                        prefs.edit().putString(PREF_ADDED_APP_NAMES, names.toString()).apply();
                    } catch (org.json.JSONException ignored) { }
                });
            } catch (Exception ignored) { }
        });
    }

    private void removeAddedApp(String action) {
        addedAppActions.remove(action);
        layoutShortcuts();
        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit()
                .putString(PREF_ADDED_APP_ACTIONS, String.join(",", addedAppActions));
        shortcutNames.remove(action);
        editor.putString(PREF_ADDED_APP_NAMES, shortcutNames.toString());
        if (action.startsWith("link:")) {
            shortcutLinks.remove(action);
            editor.putString(PREF_CUSTOM_LINKS, shortcutLinks.toString());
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
                    case DragEvent.ACTION_DRAG_STARTED: return deckEditMode && event.getLocalState() == null && event.getClipDescription() != null;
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
        String[] parents = {"phone-left", "phone-right", "tablet-two", "tablet-three"};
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

    private void setDeckEditMode(boolean enabled) {
        deckEditMode = enabled;
        if (deckEditToggleButton != null) deckEditToggleButton.setText(enabled ? "Düzenleme açık" : "Deck düzenle");
        for (View tile : deckTileViews.values()) tile.setAlpha(enabled ? 0.92f : 1f);
    }

    // Labels stay readable when the user makes panels transparent over a bright photo.
    private void improveTextContrast(View view) {
        if (view instanceof TextView && !(view instanceof EditText)
                && (!(view instanceof Button) || view instanceof android.widget.RadioButton)) {
            TextView text = (TextView) view;
            if (text.getCurrentTextColor() == getColor(R.color.deck_muted)) {
                text.setTextColor(0xFFCEC3BA);
            }
            text.setShadowLayer(dp(3), 0, dp(1), 0xFF000000);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) improveTextContrast(group.getChildAt(i));
        }
    }

    private void applyVisualSettings(int brightness, int panelAlpha) {
        View root = findViewById(R.id.appRoot);
        if (root == null) return;
        wallpaper.setImageAlpha(Math.max(0, Math.min(100, brightness)) * 255 / 100);
        applyPanelAlpha(root, panelAlpha, root, landscapeDeck);
    }

    private void applyPanelAlpha(View view, int alphaPercent, View root, View landscape) {
        if (view == pairingGateOverlay) return;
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
        findViewById(R.id.navSettings).setOnClickListener(view -> showTab(PAGE_SETTINGS));
        findViewById(R.id.navPc).setOnClickListener(view -> showTab(PAGE_PC));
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


        bindLandClick(R.id.landNavMedia, () -> showTab(PAGE_MEDIA));
        bindLandClick(R.id.landNavControl, () -> showTab(PAGE_CONTROL));
        bindLandClick(R.id.landNavSettings, () -> showTab(PAGE_SETTINGS));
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

    private void syncDeckScreenAwake() {
        if (isLandscapeDeckActive()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void showTab(int page) {
        if (page < PAGE_DECK || page > PAGE_SETTINGS) {
            page = PAGE_DECK;
        }
        if (keyboardInput != null && page != PAGE_CONTROL) hideKeyboardInput();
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
            findViewById(R.id.tabSettings).setVisibility(page == PAGE_SETTINGS ? View.VISIBLE : View.GONE);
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
        updateBottomNavItem(R.id.navSettings, R.id.navSettingsIcon, R.id.navSettingsLabel, page == PAGE_SETTINGS);
        updateBottomNavItem(R.id.navPc, R.id.navPcIcon, R.id.navPcLabel, page == PAGE_PC);

        pageTitle.setText(getString(pageTitleResource(page)));

        if (!landDeck) {
            rootScroll.post(() -> rootScroll.scrollTo(0, 0));
        }
        syncDeckScreenAwake();
        if (page != PAGE_DECK) hideLandRunningApps();
        nextRunning = nextVolume = nextObs = 0;
        if (resumed) pollVisiblePage(SystemClock.elapsedRealtime());
        drawTimeline();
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
            case PAGE_SETTINGS: return R.string.nav_settings;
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
        if (pageSwipeDetector != null && pairedPc != null) {
            pageSwipeDetector.onTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) pageSwipeBlocked = false;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_CURRENT_PAGE, currentPage);
        outState.putInt("settingsMode", settingsMode);
        outState.putBoolean("details", findViewById(R.id.systemDetails).getVisibility() == View.VISIBLE);
        outState.putInt("controlMode", controlMode);
        super.onSaveInstanceState(outState);
    }

    private void loadPairedEndpoint() {
        getSharedPreferences("pair_token", MODE_PRIVATE).edit().clear().apply();
        updatePairingGateVisibility();
        executor.execute(() -> {
            try {
                SecurePc pc = PairStore.load(getSharedPreferences(PREFS_CONNECTION, MODE_PRIVATE));
                if (pc != null) runOnUiThread(() -> activate(pc));
            } catch (Exception ignored) { setActionStatus("PC’de yeni bir QR oluşturup tekrar eşleştir."); }
        });
    }

    private void activate(SecurePc pc) {
        if (isDestroyed()) return;
        resetMouse();
        pairedPc = pc;
        pairedServerIp = preferredServerIp = pc.host;
        pairedServerPort = pc.port;
        lastRunningApps = null;
        nextStatus = nextRunning = 0;
        pcEndpointText.setText(getString(R.string.pairing_current, pc.host, pc.port));
        updatePairingGateVisibility();
        refreshAddedAppNames();
        startRemoteNotification();
    }

    private void startRemoteNotification() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4100);
        }
        try {
            startForegroundService(new android.content.Intent(this, RemoteService.class));
        } catch (RuntimeException ignored) {
            // Uygulama arka plandaysa Android başlatmayı reddedebilir.
        }
    }

    private void forgetPc() {
        if (pairingBusy.get()) { setActionStatus("Bağlantı işleminin bitmesini bekle"); return; }
        resetMouse();
        pairedPc = null;
        pairedServerIp = preferredServerIp = null;
        stopService(new android.content.Intent(this, RemoteService.class));
        getSharedPreferences(PREFS_CONNECTION, MODE_PRIVATE).edit().clear().apply();
        pcEndpointText.setText(R.string.pairing_current_none);
        updatePairingGateVisibility();
        setDisconnected();
    }

    private void updatePairingGateVisibility() {
        pairingGateOverlay.setVisibility(pairedPc == null ? View.VISIBLE : View.GONE);
    }

    private HttpURLConnection openBridge(String host, String path) throws Exception {
        SecurePc pc = pairedPc;
        if (pc == null || !pc.host.equals(host)) throw new java.io.IOException("PC eşleşmedi");
        return pc.open(path);
    }

    private int endpointPortFor(String ip) { return pairedServerPort; }

    private String endpointUrl(String ip, String path) {
        return "https://" + ip + ":" + pairedServerPort + path;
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
        if (!pairingBusy.compareAndSet(false, true)) return;
        setActionStatus("PC kimliği doğrulanıyor…");
        executor.execute(() -> {
            try {
                SecurePc qr = SecurePc.fromQr(raw);
                HttpURLConnection c = qr.open("/pair/enroll");
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(0);
                c.getOutputStream().close();
                if (c.getResponseCode() != 200) {
                    c.disconnect();
                    throw new java.io.IOException();
                }
                String token = new JSONObject(readBody(c.getInputStream())).getString("token");
                SecurePc pc = new SecurePc(qr.host, qr.port, qr.pin, token);
                PairStore.save(getSharedPreferences(PREFS_CONNECTION, MODE_PRIVATE), pc);
                runOnUiThread(() -> {
                    activate(pc);
                    setConnection(pc.host);
                    setActionStatus(getString(R.string.pairing_saved));
                });
            } catch (Exception ignored) {
                setActionStatus("Eşleşmedi. İki cihazı aynı ağa bağla, PC’de Yeni QR’a basıp tekrar tara.");
            } finally { pairingBusy.set(false); }
        });
    }

    // UDP supplies only candidates. Never change a saved PC until TLS and the device token both match.
    private void discoverAndConnect() {
        SecurePc saved = pairedPc;
        if (saved == null || !pairingBusy.compareAndSet(false, true)) return;
        setActionStatus("Kayıtlı PC aranıyor…");
        executor.execute(() -> {
            try {
                for (DiscoveredPc candidate : discoverAllPcsByUdp()) {
                    if (pairedPc != saved || isDestroyed()) return;
                    try {
                        SecurePc pc = new SecurePc(candidate.host, candidate.port, saved.pin, saved.credential);
                        HttpURLConnection check = pc.open("/health");
                        check.setConnectTimeout(900);
                        check.setReadTimeout(1200);
                        if (check.getResponseCode() != 200) { check.disconnect(); continue; }
                        readBody(check.getInputStream());
                        if (pairedPc != saved) return;
                        PairStore.save(getSharedPreferences(PREFS_CONNECTION, MODE_PRIVATE), pc);
                        runOnUiThread(() -> {
                            if (pairedPc != saved) return;
                            activate(pc);
                            setConnection(pc.host);
                            setActionStatus(getString(R.string.pairing_saved));
                        });
                        return;
                    } catch (Exception ignored) { }
                }
                setActionStatus(getString(R.string.pairing_not_found));
            } finally { pairingBusy.set(false); }
        });
    }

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
            while (SystemClock.elapsedRealtime() < deadline && results.size() < 8) {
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
                    if (!"phone-pc-bridge".equals(json.optString("app")) || !json.optBoolean("secure")) {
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
        if (!serverIp.equals(pairedServerIp)) return;
        int labelResource;
        if ("127.0.0.1".equals(serverIp)) {
            labelResource = R.string.connection_usb;
        } else if (serverIp.equals(pairedServerIp)) {
            labelResource = R.string.connection_paired;
        } else {
            labelResource = R.string.connection_pc_lan;
        }
        runOnUiThread(() -> {
            if (!serverIp.equals(pairedServerIp)) return;
            deckIcons.connected(serverIp, endpointPortFor(serverIp));
            if (lastConnectionLabel == labelResource) return;
            lastConnectionLabel = labelResource;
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
            lastConnectionLabel = 0;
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
            long now = SystemClock.elapsedRealtime();
            if (duration == 0 && timeline.keepDuringGap(now)) return;
            hasMediaTimeline = duration > 0 && !value.isEmpty();
            timeline.update(value + "\n" + artistValue + "\n" + source, position,
                    hasMediaTimeline ? duration : 0, playing, now);
            deckTime.setVisibility(hasMediaTimeline ? View.VISIBLE : View.GONE);
            shownSecond = -1;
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
            drawTimeline();
        });
    }

    private void drawTimeline() {
        uiHandler.removeCallbacks(mediaTick);
        if (!hasMediaTimeline) {
            if (landMediaPos != null) landMediaPos.setText("--:--");
            if (landMediaDur != null) landMediaDur.setText("--:--");
            return;
        }
        if (!resumed || (currentPage != PAGE_DECK && currentPage != PAGE_MEDIA)) return;
        long position = timeline.position(SystemClock.elapsedRealtime());
        long duration = timeline.duration;
        int progress = (int)(position * 1000.0 / duration);
        mediaProgress.setProgress(progress);
        if (deckMediaProgress != null) deckMediaProgress.setProgress(progress);
        if (landMediaProgress != null) landMediaProgress.setProgress(progress);
        if (shownSecond != position / 1000) {
            shownSecond = position / 1000;
            String elapsed = formatMediaTime(position);
            String total = formatMediaTime(duration);
            deckTime.setText(elapsed + "  /  " + total);
            mediaPositionText.setText(elapsed);
            mediaDurationText.setText(total);
            if (landMediaPos != null) landMediaPos.setText(elapsed);
            if (landMediaDur != null) landMediaDur.setText(total);
        }
        if (timeline.playing && position < duration) uiHandler.postDelayed(mediaTick, 200);
    }

    private String formatMediaTime(long millis) {
        long seconds = Math.max(0, millis / 1000);
        if (seconds >= 3600) return String.format(java.util.Locale.ROOT, "%d:%02d:%02d",
                seconds / 3600, seconds / 60 % 60, seconds % 60);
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


    private void pollOnce(AtomicBoolean pending, Runnable task) {
        if (!resumed || !pending.compareAndSet(false, true)) return;
        polls.execute(() -> {
            try { task.run(); }
            finally { pending.set(false); }
        });
    }

    private boolean runningListVisible() {
        return currentPage == PAGE_DECK && (!isLandscapeDeckActive()
                || (landRunningAppsPanel != null && landRunningAppsPanel.getVisibility() == View.VISIBLE));
    }

    private void pollVisiblePage(long now) {
        if (pairedPc == null) return;
        if (runningListVisible() && now >= nextRunning) refreshDeckRunningApps();
        if (currentPage != PAGE_MEDIA) return;
        if (now >= nextVolume) {
            nextVolume = now + 10000;
            pollOnce(volumePending, this::requestVolume);
        }
        if (now >= nextObs) {
            nextObs = now + 20000;
            pollOnce(obsPending, this::requestObsScenes);
        }
    }

    private void requestStatus() {
        SecurePc target = pairedPc;
        if (target == null) return;
        try {
            JSONObject json = readJson("/status");
            if (target != pairedPc) return;
            boolean hasMedia = json.optBoolean("mediaAvailable", false);
            String title = hasMedia ? json.optString("mediaTitle", "").trim() : json.optString("nowPlaying", "").trim();
            setNowPlaying(title, hasMedia ? json.optString("mediaArtist", "") : "",
                    hasMedia ? json.optString("mediaSource", "") : "",
                    hasMedia && json.optBoolean("mediaPlaying", false),
                    json.optLong("mediaPositionMs", 0), json.optLong("mediaDurationMs", 0));
            updateSystemStatus(json);
        } catch (Exception exception) {
            if (target != pairedPc) return;
            setDisconnected();
            setNowPlaying(getString(R.string.pc_unreachable), "", "", false, 0, 0);
        }
    }

    private void launch(String action) {
        String label = actionLabel(action);
        setActionStatus(getString(R.string.action_sending, label));
        actionExecutor.execute(() -> {
            request("/launch/" + action, true, label);
            if ("play_pause".equals(action) || action.startsWith("seek_")) {
                uiHandler.postDelayed(() -> {
                    if (resumed && pairedPc != null) pollOnce(statusPending, this::requestStatus);
                }, 1050);
            }
        });
    }

    private void mouseMotion(int dx, int dy, int steps) {
        SecurePc pc = pairedPc;
        if (pc == null || (dx == 0 && dy == 0 && steps == 0)) return;
        synchronized (mouseLock) {
            long now = System.nanoTime();
            if (pendingMotion == null || pendingMotion.wheel != (steps != 0)) {
                MotionBatch batch = new MotionBatch();
                batch.wheel = steps != 0;
                pendingMotion = batch;
                int generation = inputGeneration;
                mouseExecutor.execute(() -> sendMotion(pc, batch, generation));
            }
            MotionBatch batch = pendingMotion;
            if (now - batch.updated > 150_000_000L) batch.dx = batch.dy = batch.steps = 0;
            batch.updated = now;
            batch.steps = Math.max(-10, Math.min(10, batch.steps + steps));
            batch.dx = Math.max(-500, Math.min(500, batch.dx + dx));
            batch.dy = Math.max(-1000, Math.min(1000, batch.dy + dy));
        }
    }

    private void sendMotion(SecurePc pc, MotionBatch batch, int generation) {
        try {
            if (generation != inputGeneration || pc != pairedPc) return;
            // Keep coalescing touch events during the handshake or a full send window.
            mouseStream.prepare(pc);
            synchronized (mouseLock) {
                if (pendingMotion == batch) pendingMotion = null;
                if (generation != inputGeneration || System.nanoTime() - batch.updated > 150_000_000L) return;
            }
            if (batch.steps != 0) mouseStream.scroll(batch.steps);
            else if (batch.dx != 0 || batch.dy != 0) mouseStream.move(batch.dx, batch.dy);
        } catch (Exception ignored) {
            // Never replay a relative movement after an ambiguous network failure.
            mouseStream.close();
        } finally {
            synchronized (mouseLock) {
                if (pendingMotion == batch) pendingMotion = null;
            }
        }
    }

    private void queueInput(Runnable command) {
        // Seal the current batch so later movement cannot jump ahead of this click/key.
        synchronized (mouseLock) {
            pendingMotion = null;
            int generation = inputGeneration;
            mouseExecutor.execute(() -> {
                if (generation == inputGeneration) command.run();
            });
        }
    }

    private void resetMouse() {
        synchronized (mouseLock) {
            inputGeneration++;
            pendingMotion = null;
            if (!mouseExecutor.isShutdown()) mouseExecutor.execute(mouseStream::close);
        }
    }

    private String[] orderedServerIps() {
        SecurePc pc = pairedPc;
        return pc == null ? new String[0] : new String[]{pc.host};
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

    private String sendMouseJson(String path, JSONObject payload) throws Exception {
        return sendMouseJsonTo(path, payload, orderedServerIps());
    }

    private String sendMouseJsonTo(String path, JSONObject payload, String[] ips) throws Exception {
        Exception lastError = null;
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                connection = openBridge(serverIp, path);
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
        JSONObject payload = new JSONObject();
        try {
            payload.put("button", button);
        } catch (Exception ignored) {
            return;
        }
        queueInput(() -> {
            try {
                mouseStream.finishMoves();
                sendMouseJson("/mouse/click", payload);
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
        queueInput(() -> {
            try {
                mouseStream.finishMoves();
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
        queueInput(() -> {
            try {
                mouseStream.finishMoves();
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
        queueInput(() -> {
            try {
                mouseStream.finishMoves();
                sendMouseJson("/keyboard/text", payload);
                setActionStatus(getString(R.string.keyboard_text_sent));
            } catch (Exception exception) {
                setActionStatus(getString(R.string.action_failed,
                        getString(R.string.keyboard_send_text)));
            }
        });
    }

    private int settingsMode, controlMode;

    private void setupModes(Bundle state) {
        if (state != null) {
            settingsMode = state.getInt("settingsMode", 0);
            controlMode = state.getInt("controlMode", 0);
        }
        bindModes(new int[]{R.id.modePad, R.id.modeKeys},
                new int[]{R.id.sectionMouse, R.id.sectionKeyboard}, controlMode, true);
        bindModes(new int[]{R.id.pcConnect, R.id.pcVisual},
                new int[]{R.id.pairingPanel, R.id.appearancePanel}, settingsMode, false);
        Button details = findViewById(R.id.showSystemDetails);
        View panel = findViewById(R.id.systemDetails);
        details.setOnClickListener(v -> {
            boolean opening = panel.getVisibility() != View.VISIBLE;
            panel.setVisibility(opening ? View.VISIBLE : View.GONE);
            details.setText(opening ? "Ayrıntıları gizle" : "Ayrıntıları göster");
        });
        if (state != null && state.getBoolean("details")) details.performClick();
        Button toggle = findViewById(R.id.moreMouse);
        View buttons = findViewById(R.id.mouseButtons);
        SharedPreferences prefs = getSharedPreferences(PREFS_VISUAL, MODE_PRIVATE);
        Runnable render = () -> {
            boolean show = prefs.getBoolean("show_mouse_buttons", false);
            buttons.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? "Fare düğmelerini gizle" : "Fare düğmelerini göster");
        };
        render.run();
        toggle.setOnClickListener(v -> {
            prefs.edit().putBoolean("show_mouse_buttons", buttons.getVisibility() != View.VISIBLE).apply();
            render.run();
            if (buttons.getVisibility() == View.VISIBLE) buttons.post(() -> {
                android.graphics.Rect rect = new android.graphics.Rect();
                buttons.getDrawingRect(rect);
                buttons.requestRectangleOnScreen(rect);
            });
        });
    }

    private void bindModes(int[] ids, int[] panels, int initial, boolean control) {
        for (int i = 0; i < ids.length; i++) {
            final int selected = i;
            findViewById(ids[i]).setOnClickListener(v -> {
                if (control) {
                    controlMode = selected;
                    if (selected == 0) hideKeyboardInput();
                } else settingsMode = selected;
                showMode(ids, panels, selected);
                rootScroll.scrollTo(0, 0);
            });
        }
        showMode(ids, panels, initial);
    }

    private void hideKeyboardInput() {
        if (!keyboardInput.hasFocus()) return;
        keyboardInput.clearFocus();
        getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(keyboardInput.getWindowToken(), 0);
    }

    private void showMode(int[] ids, int[] panels, int selected) {
        for (int i = 0; i < ids.length; i++) {
            boolean active = i == selected;
            Button tab = findViewById(ids[i]);
            tab.setSelected(active);
            tab.setBackgroundResource(active ? R.drawable.bg_segmented_active : 0);
            tab.setTextColor(active ? 0xFFFFB58C : getColor(R.color.deck_muted));
            findViewById(panels[i]).setVisibility(active ? View.VISIBLE : View.GONE);
        }
    }

    private void showFullPad() {
        android.app.Dialog dialog = new android.app.Dialog(this,
                android.R.style.Theme_Material_NoActionBar_Fullscreen);
        FrameLayout frame = new FrameLayout(this);
        TouchSurface surface = new TouchSurface(this, null);
        surface.setContentDescription(getString(R.string.mouse_touchpad_label));
        bindGestures(surface);
        frame.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        Button exit = new Button(this);
        exit.setText("Küçült");
        exit.setAllCaps(false);
        exit.setBackgroundResource(R.drawable.bg_deck_key);
        exit.setTextColor(getColor(R.color.deck_text));
        exit.setOnClickListener(v -> dialog.dismiss());
        FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(dp(92), dp(48),
                Gravity.END | Gravity.TOP);
        pos.setMargins(dp(12), dp(12), dp(12), dp(12));
        frame.addView(exit, pos);
        dialog.setContentView(frame);
        dialog.show();
    }

    private void bindMouseTouchpad(TouchSurface pad) {
        rootScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v.getHeight() == 0) return;
            int h = Math.max(dp(isLandscapeOrientation() ? 112 : 190),
                    v.getHeight() - dp(isLandscapeOrientation() ? 124 : 319));
            ViewGroup.LayoutParams params = pad.getLayoutParams();
            if (params.height != h) {
                params.height = h;
                pad.setLayoutParams(params);
            }
        });
        bindGestures(pad);
    }

    private void bindGestures(TouchSurface pad) {
        pad.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            mouseClick("left");
        });
        PadGesture gesture = new PadGesture(getResources().getDisplayMetrics().density,
                android.view.ViewConfiguration.get(this).getScaledTouchSlop(), new PadGesture.Output() {
            public void move(int dx, int dy) { mouseMotion(dx, dy, 0); }
            public void scroll(int steps) { mouseMotion(0, 0, steps); }
            public void click(boolean right) {
                if (right) {
                    pad.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    mouseClick("right");
                } else pad.performClick();
            }
        });
        pad.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            view.getParent().requestDisallowInterceptTouchEvent(
                    action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL);
            pad.feedback(event);
            int n = event.getPointerCount();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    gesture.begin(event.getX(), event.getY(), event.getEventTime());
                    SecurePc pc = pairedPc;
                    int generation = inputGeneration;
                    if (pc != null) mouseExecutor.execute(() -> {
                        if (generation != inputGeneration) return;
                        try { mouseStream.prepare(pc); }
                        catch (Exception ignored) { mouseStream.close(); }
                    });
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (n == 2) gesture.second(event.getX(0), event.getY(0), event.getX(1), event.getY(1));
                    else gesture.cancel();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (n == 1) gesture.single(event.getX(), event.getY());
                    else if (n == 2) gesture.pair(event.getX(0), event.getY(0), event.getX(1), event.getY(1));
                    else gesture.cancel();
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    if (n == 2) {
                        gesture.pair(event.getX(0), event.getY(0), event.getX(1), event.getY(1));
                        int remaining = 1 - event.getActionIndex();
                        gesture.lift(event.getX(remaining), event.getY(remaining));
                    } else gesture.cancel();
                    break;
                case MotionEvent.ACTION_UP:
                    gesture.end(event.getX(), event.getY(), event.getEventTime());
                    break;
                case MotionEvent.ACTION_CANCEL:
                    gesture.cancel();
                    break;
            }
            return true;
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
                ramText.setText(getString(R.string.percent_value, ramValue));
                double freeGb = Math.max(0, json.optDouble("ramTotalGb") - json.optDouble("ramUsedGb"));
                TextView memory = findViewById(R.id.memoryDetail);
                memory.setText(String.format(java.util.Locale.getDefault(),
                        "Kullanılan bellek   %s\nBoş bellek   %.1f GB", ramDetail, freeGb));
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
        return readJsonFrom(path, orderedServerIps());
    }

    private JSONObject readJsonFrom(String path, String[] ips) throws Exception {
        Exception lastError = null;
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                connection = openBridge(serverIp, path);
                connection.setConnectTimeout(2500);
                connection.setReadTimeout(3500);
                connection.setRequestMethod("GET");
                SecurePc target = pairedPc;
                int code = connection.getResponseCode();
                if (code == 401 && path.equals("/status")) {
                    connection.disconnect();
                    runOnUiThread(() -> {
                        if (pairedPc == target && serverIp.equals(pairedServerIp)) {
                            forgetPc();
                            setActionStatus("PC bu eşleşmeyi kaldırdı. Yeni QR kodunu tara.");
                        }
                    });
                    throw new java.io.IOException("Eşleşme kaldırıldı");
                }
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
        return sendJsonTo(path, method, payload, orderedServerIps());
    }

    private String sendJsonTo(String path, String method, JSONObject payload, String[] ips) throws Exception {
        Exception lastError = null;
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                connection = openBridge(serverIp, path);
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
        if (!resumed || !runningListVisible() || pairedPc == null) return;
        nextRunning = SystemClock.elapsedRealtime() + 5000;
        pollOnce(runningPending, () -> {
            try {
                String server = preferredServerIp;
                if (server == null) return;
                JSONArray apps = readJsonFrom("/running-apps", new String[]{server}).optJSONArray("apps");
                String snapshot = endpointUrl(server, "/") + apps;
                runOnUiThread(() -> {
                    if (!resumed || !runningListVisible() || snapshot.equals(lastRunningApps)) return;
                    lastRunningApps = snapshot;
                    boolean overlay = isLandscapeDeckActive();
                    renderDeckRunningAppsInto(overlay ? landRunningAppsList : deckRunningAppsList, apps, overlay, server);
                });
            } catch (Exception ignored) { }
        });
    }

    private void renderDeckRunningAppsInto(LinearLayout container, org.json.JSONArray apps, boolean overlay, String server) {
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
            close.setAllCaps(false);
            close.setBackgroundResource(R.drawable.bg_deck_key_danger);
            close.setTextColor(getColor(R.color.deck_danger));
            close.setMinHeight(dp(48));
            close.setContentDescription(name + " kapat");
            close.setOnClickListener(view -> closeDeckRunningApp(name, pid, hwnd, server, close));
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

    private void closeDeckRunningApp(String name, long pid, long hwnd, String server, Button button) {
        if (pid <= 0 || hwnd == 0 || !server.equals(preferredServerIp)) {
            setActionStatus("Pencere listesi değişti. Tekrar dene.");
            refreshDeckRunningApps();
            return;
        }
        button.setEnabled(false);
        actionExecutor.execute(() -> {
            try {
                JSONObject target = new JSONObject().put("pid", pid).put("hwnd", hwnd);
                // Send only to the PC that supplied the window. Never retry on a different host.
                sendJsonTo("/close-window", "POST", target, new String[]{server});
                setActionStatus(name + " için kapatma isteği gönderildi");
            } catch (Exception exception) {
                String message = "PC bağlantısını ve Bridge sürümünü kontrol et";
                try {
                    message = new JSONObject(exception.getMessage()).optString("error", message);
                } catch (Exception ignored) { }
                setActionStatus(name + " — " + message);
            } finally {
                uiHandler.postDelayed(() -> {
                    button.setEnabled(true);
                    if (!isDestroyed()) refreshDeckRunningApps();
                }, 350);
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
        if (requestCode >= BACKGROUND_IMAGE_REQUEST && requestCode <= LANDSCAPE_IMAGE_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException ignored) { }
                loadWallpaper(uri, requestCode);
            }
        }
    }

    private void refreshObsScenes() {
        obsStateText.setText(R.string.obs_waiting);
        pollOnce(obsPending, this::requestObsScenes);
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
        if (requestFrom(path, isLaunch, label, orderedServerIps())) return;
        setDisconnected();
        setActionStatus(isLaunch
                ? getString(R.string.action_failed, label)
                : getString(R.string.connection_offline));
    }

    private boolean requestFrom(String path, boolean isLaunch, String label, String[] ips) {
        for (String serverIp : ips) {
            HttpURLConnection connection = null;
            try {
                connection = openBridge(serverIp, path);
                connection.setConnectTimeout(2500);
                connection.setReadTimeout(2500);
                connection.setRequestMethod(isLaunch ? "POST" : "GET");
                int code = connection.getResponseCode();
                java.io.InputStream stream = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                readBody(stream);
                if (isLaunch && code >= 400 && code != 401 && code != 403) {
                    setActionStatus(getString(R.string.action_failed, label));
                    return true; // An explicit rejection is not a network failure. Do not replay the action.
                }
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
        resumed = true;
        updates.resume();
        nextStatus = nextRunning = nextVolume = nextObs = 0;
        pollTick.run();
        drawTimeline();
        syncDeckScreenAwake();
    }

    @Override
    protected void onPause() {
        resetMouse();
        resumed = false;
        updates.pause();
        uiHandler.removeCallbacks(pollTick);
        uiHandler.removeCallbacks(mediaTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(hideActionToast);
        polls.shutdownNow();
        executor.shutdownNow();
        updates.close();
        mouseExecutor.shutdown();
        wallpaperGeneration++;
        imageLoader.shutdownNow();
        deckIcons.close();
        actionExecutor.shutdownNow();
        super.onDestroy();
    }
}

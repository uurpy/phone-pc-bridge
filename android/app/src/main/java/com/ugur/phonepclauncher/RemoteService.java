package com.ugur.phonepclauncher;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

// Bildirimdeki medya ve ses kontrolleri. Ağ işleri tek iş parçacığında sırayla yapılır.
public class RemoteService extends Service {
    private static final String CHANNEL = "remote";
    private static final String STOP = "stop";
    private static final int ID = 1;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private volatile SecurePc pc;
    private String title = "PC Bridge", text = "Bağlanıyor…";
    private boolean playing;

    @Override
    public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Uzak kontrol", NotificationManager.IMPORTANCE_LOW));
        worker.scheduleWithFixedDelay(() -> {
            // Ekran kapalıyken pil harcamamak için sorgulama yapılmaz.
            if (getSystemService(PowerManager.class).isInteractive()) refresh();
        }, 1, 3, TimeUnit.SECONDS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(ID, build());
        }
        worker.execute(() -> {
            if (action == null) load();
            else send(action);
            refresh();
        });
        return START_STICKY;
    }

    private void load() {
        try {
            pc = PairStore.load(getSharedPreferences(MainActivity.PREFS_CONNECTION, MODE_PRIVATE));
        } catch (Exception ignored) {
            pc = null;
        }
        if (pc == null) stopSelf();
    }

    private void send(String action) {
        if (pc == null) load();
        SecurePc target = pc;
        if (target == null) return;
        HttpsURLConnection c = null;
        try {
            c = target.open("/launch/" + action);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(0);
            c.getOutputStream().close();
            if (c.getResponseCode() == 200) c.getInputStream().close();
        } catch (IOException ignored) {
            // Sonraki sorgu bağlantı durumunu bildirimde gösterir.
        }
    }

    private void refresh() {
        if (pc == null) load();
        SecurePc target = pc;
        if (target == null) return;
        try {
            HttpsURLConnection c = target.open("/status");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) != -1 && bytes.size() < 65536; ) bytes.write(buffer, 0, n);
            }
            JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            boolean media = json.optBoolean("mediaAvailable");
            title = json.optString(media ? "mediaTitle" : "nowPlaying").trim();
            if (title.isEmpty()) title = "PC Bridge";
            text = media ? json.optString("mediaArtist") : "PC bağlı";
            playing = media && json.optBoolean("mediaPlaying");
        } catch (Exception ignored) {
            title = "PC Bridge";
            text = "PC’ye ulaşılamıyor";
            playing = false;
        }
        if (!worker.isShutdown()) getSystemService(NotificationManager.class).notify(ID, build());
    }

    private PendingIntent command(String action, int code) {
        return PendingIntent.getService(this, code,
                new Intent(this, RemoteService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    @SuppressWarnings("deprecation")
    private Notification.Action button(int icon, String label, String action, int code) {
        return new Notification.Action.Builder(icon, label, command(action, code)).build();
    }

    private Notification build() {
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_pair_devices)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE))
                .setDeleteIntent(command(STOP, 9))
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(button(R.drawable.ic_vol_down, "Ses kıs", "volume_down", 1))
                .addAction(button(android.R.drawable.ic_media_rew, "Geri", "seek_back", 2))
                .addAction(button(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        "Oynat/Duraklat", "play_pause", 3))
                .addAction(button(android.R.drawable.ic_media_ff, "İleri", "seek_forward", 4))
                .addAction(button(R.drawable.ic_vol_up, "Ses aç", "volume_up", 5))
                .setStyle(new Notification.MediaStyle().setShowActionsInCompactView(1, 2, 3))
                .build();
    }

    @Override
    public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

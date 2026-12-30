package com.ugur.phonepclauncher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// All view bindings are owned by the UI thread. Icon requests never occupy the action queue.
final class DeckIcons {
    interface PcConnection {
        HttpURLConnection open(String host, String path) throws Exception;
    }

    private final PcConnection pc;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private final Map<View, String> bindings = new WeakHashMap<>();
    private final Map<String, ArrayList<View>> pending = new HashMap<>();
    private static final LruCache<String, Bitmap> cache = new LruCache<>(96);
    private String host;
    private String endpoint;

    DeckIcons(PcConnection pc) { this.pc = pc; }

    void connected(String ip, int port) {
        String next = ip + ":" + port;
        if (next.equals(endpoint) || workers.isShutdown()) return;
        host = ip;
        endpoint = next;
        for (View view : new ArrayList<>(bindings.keySet())) {
            String source = bindings.get(view);
            if (source != null && !source.startsWith("https://")) load(view, source);
        }
    }

    void bind(View view, String action) {
        if (view == null || workers.isShutdown()) return;
        String source = IconSource.sourceFor(action);
        bindings.remove(view);
        if (source == null) return;
        bindings.put(view, source);
        load(view, source);
    }

    private void load(View view, String source) {
        boolean web = source.startsWith("https://");
        if (!web && host == null) return;
        String server = host;
        String key = web ? source : endpoint + "/" + source;
        Bitmap cached = cache.get(key);
        if (cached != null) { apply(view, cached); return; }
        ArrayList<View> waiting = pending.get(key);
        if (waiting != null) { waiting.add(view); return; }
        ArrayList<View> targets = new ArrayList<>();
        targets.add(view);
        pending.put(key, targets);
        workers.execute(() -> {
            Bitmap bitmap = null;
            if (!web && source.matches("([0-9a-f]{16}|tile:[a-z0-9_]+|steam:[0-9]{1,10})")) {
                try { bitmap = fetch(pc.open(server, "/app-icon/" + source)); }
                catch (Exception ignored) { }
            }
            if (bitmap == null && (web || source.equals("tile:spotify"))) {
                String origin = web ? source : "https://open.spotify.com";
                for (String path : new String[]{"/favicon.ico", "/apple-touch-icon.png"}) {
                    try { bitmap = fetch((HttpURLConnection) new URL(origin + path).openConnection()); }
                    catch (Exception ignored) { }
                    if (bitmap != null || workers.isShutdown()) break;
                }
            }
            Bitmap result = bitmap;
            main.post(() -> {
                pending.remove(key);
                if (workers.isShutdown() || result == null) return;
                cache.put(key, result);
                if (!web && !key.equals(endpoint + "/" + source)) return;
                for (View target : targets) {
                    if (source.equals(bindings.get(target))) apply(target, result);
                }
            });
        });
    }

    private static Bitmap fetch(HttpURLConnection connection) throws Exception {
        final int limit = 512 * 1024;
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(5000);
            if (connection.getResponseCode() != 200 || connection.getContentLength() > limit) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (bytes.size() + n > limit) return null;
                    bytes.write(buffer, 0, n);
                }
            }
            byte[] data = bytes.toByteArray();
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            int size = Math.max(options.outWidth, options.outHeight);
            if (size <= 0 || size > 2048) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (size / options.inSampleSize > 128) options.inSampleSize *= 2;
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        } finally { connection.disconnect(); }
    }

    private static void apply(View view, Bitmap image) {
        if (view instanceof ImageView) {
            ((ImageView) view).setImageBitmap(image);
        } else if (view instanceof TextView) {
            BitmapDrawable icon = new BitmapDrawable(view.getResources(), image);
            int size = Math.round(34 * view.getResources().getDisplayMetrics().density);
            icon.setBounds(0, 0, size, size);
            ((TextView) view).setCompoundDrawables(null, icon, null, null);
        }
    }

    void close() {
        workers.shutdownNow();
        bindings.clear();
        pending.clear();
    }
}

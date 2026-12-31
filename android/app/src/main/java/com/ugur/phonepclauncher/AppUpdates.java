package com.ugur.phonepclauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.URL;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class AppUpdates {
    private static final String BASE = "https://github.com/uurpy/phone-pc-bridge/releases/";
    private static final long INTERVAL = 6 * 60 * 60 * 1000L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Activity app;
    private final Button button, gate;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::automatic;
    private final String current;
    private boolean active, busy, closed, waitingPermission;
    private String available, tag, hash;
    private long next;

    AppUpdates(Activity app) {
        this.app = app;
        try { current = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
        button = app.findViewById(R.id.checkUpdate);
        gate = app.findViewById(R.id.gateUpdate);
        for (Button b : new Button[]{button, gate}) b.setOnClickListener(v -> {
            if (available == null) check(true); else install();
        });
        display(null);
    }

    private void display(String status) {
        busy = status != null;
        String text = busy ? status : available == null ? "Güncellemeleri kontrol et  ·  " + current
                : "Güncelle  ·  " + available;
        button.setText(text);
        gate.setText(text);
        button.setEnabled(!busy);
        gate.setEnabled(!busy);
    }

    void resume() {
        active = true;
        if (waitingPermission) {
            waitingPermission = false;
            if (app.getPackageManager().canRequestPackageInstalls()) install();
            else toast("Kurulum izni verilmedi. Güncelle’ye dokunarak tekrar deneyebilirsin.");
        }
        automatic();
    }

    private void automatic() {
        timer.removeCallbacks(tick);
        if (!active) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now >= next && !busy) check(false);
        timer.postDelayed(tick, Math.max(60_000, next - now));
    }

    void pause() { active = false; timer.removeCallbacks(tick); }
    void close() { closed = true; pause(); }
    private void toast(String text) { if (active) Toast.makeText(app, text, Toast.LENGTH_LONG).show(); }

    static boolean newer(String candidate, String current) throws IOException {
        if (!candidate.matches("[0-9]{1,5}(\\.[0-9]{1,5}){2}")) throw new IOException();
        String[] a = candidate.split("\\."), b = current.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.parseInt(a[i]) - Integer.parseInt(b[i]);
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    private static byte[] read(InputStream in, int max) throws IOException {
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = stream.read(buf)) != -1) {
                if (n + out.size() > max) throw new IOException();
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static byte[] get(String path, int limit) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection)new URL(BASE + path).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) throw new IOException();
            return read(c.getInputStream(), limit);
        } finally { c.disconnect(); }
    }

    private void check(boolean manual) {
        if (busy) return;
        next = android.os.SystemClock.elapsedRealtime() + INTERVAL;
        display("Güncellemeler kontrol ediliyor…");
        IO.execute(() -> {
            try {
                JSONObject env = new JSONObject(new String(get("latest/download/updates.json", 16384), "UTF-8"));
                byte[] data = Base64.getDecoder().decode(env.getString("payload"));
                Signature sig = Signature.getInstance("SHA256withECDSA");
                byte[] key = read(app.getResources().openRawResource(R.raw.update_key), 512);
                sig.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(key)));
                sig.update(data);
                if (!sig.verify(Base64.getDecoder().decode(env.getString("signature")))) throw new IOException();
                JSONObject manifest = new JSONObject(new String(data, "UTF-8"));
                String release = manifest.getString("tag");
                newer(release, "0.0.0");
                JSONObject apk = manifest.getJSONObject("apk");
                String version = apk.getString("version"), digest = apk.getString("sha256");
                if (!digest.matches("[a-f0-9]{64}")) throw new IOException();
                boolean update = newer(version, current);
                app.runOnUiThread(() -> {
                    if (closed) return;
                    boolean notify = update && !version.equals(available);
                    available = update ? version : null;
                    tag = release;
                    hash = digest;
                    display(null);
                    if (!update && manual) toast("En güncel sürümü kullanıyorsun.");
                    if (notify && active && !app.isFinishing()) {
                        new AlertDialog.Builder(app).setTitle("Güncelleme var")
                                .setMessage("PC Bridge " + version + " indirilsin mi?")
                                .setNegativeButton("Daha sonra", null)
                                .setPositiveButton("Güncelle", (d, i) -> install()).show();
                    }
                });
            } catch (Exception e) {
                app.runOnUiThread(() -> {
                    if (closed) return;
                    display(null);
                    if (manual) toast("Güncelleme kontrol edilemedi. Bağlantını kontrol edip tekrar dene.");
                });
            }
        });
    }

    private void install() {
        if (busy || available == null || !active) return;
        if (!app.getPackageManager().canRequestPackageInstalls()) {
            try {
                waitingPermission = true;
                app.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + app.getPackageName())));
            } catch (Exception e) {
                waitingPermission = false;
                toast("Ayarlardan PC Bridge için uygulama yükleme izni ver.");
            }
            return;
        }
        display("İndiriliyor ve doğrulanıyor…");
        IO.execute(() -> {
            try {
                byte[] bytes = get("download/v" + tag + "/phone-pc-bridge.apk", 16 * 1024 * 1024);
                byte[] actual = MessageDigest.getInstance("SHA-256").digest(bytes);
                for (int i = 0; i < actual.length; i++)
                    if ((actual[i] & 255) != Integer.parseInt(hash.substring(i*2, i*2+2), 16))
                        throw new IOException();
                File dir = new File(app.getCacheDir(), "updates");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                File file = new File(dir, hash + ".apk");
                try (FileOutputStream out = new FileOutputStream(file)) { out.write(bytes); }
                PackageManager pm = app.getPackageManager();
                PackageInfo old = pm.getPackageInfo(app.getPackageName(), PackageManager.GET_SIGNATURES);
                PackageInfo fresh = pm.getPackageArchiveInfo(file.getPath(), PackageManager.GET_SIGNATURES);
                if (fresh == null || !old.packageName.equals(fresh.packageName)
                        || fresh.versionCode <= old.versionCode || !available.equals(fresh.versionName)
                        || old.signatures == null || !Arrays.equals(old.signatures, fresh.signatures))
                    throw new IOException();
                Uri uri = FileProvider.getUriForFile(app, app.getPackageName()+".updates", file);
                app.runOnUiThread(() -> {
                    if (closed) return;
                    display(null);
                    if (!active) return;
                    try {
                        app.startActivity(new Intent(Intent.ACTION_VIEW)
                                .setDataAndType(uri,"application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch (Exception e) { toast("Android yükleyicisi açılamadı."); }
                });
            } catch (Exception e) {
                app.runOnUiThread(() -> {
                    if (closed) return;
                    display(null);
                    toast("Paket indirilemedi veya doğrulanamadı. Kurulum yapılmadı.");
                });
            }
        });
    }
}

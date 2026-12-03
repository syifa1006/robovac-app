package id.robovac.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * RoboVac – aplikasi Android.
 * Tampilan ada di assets/index.html (WebView). Kelas ini menyediakan jembatan "Android"
 * untuk JavaScript: request HTTP ke robot lewat jaringan WiFi robot, sambung WiFi,
 * pengaturan, notifikasi, dan simpan CSV ke folder Download.
 */
public class MainActivity extends Activity {
    private static final String CHANNEL = "robovac";
    private WebView web;
    private SharedPreferences prefs;
    private ConnectivityManager cm;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Network robotNet;              // jaringan WiFi tempat robot berada
    private ConnectivityManager.NetworkCallback wifiWatch, wifiRequest;
    private int notifId = 1;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("robovac", MODE_PRIVATE);
        cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);        // localStorage = database riwayat di HP
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        // muat tampilan dari assets dengan origin https supaya localStorage (database riwayat) tersimpan permanen
        web.loadDataWithBaseURL("https://app.robovac/", readAsset("index.html"), "text/html", "utf-8", null);

        createChannel();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        watchWifi();
    }

    /** Cari jaringan WiFi yang sedang tersambung (walau tanpa internet) supaya request ke robot lewat WiFi, bukan data seluler. */
    private void watchWifi() {
        NetworkRequest req = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
        wifiWatch = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) { robotNet = network; }
            @Override public void onLost(Network network) { if (network.equals(robotNet)) robotNet = null; }
        };
        try { cm.registerNetworkCallback(req, wifiWatch); } catch (Exception ignored) { }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "<h3>Gagal memuat tampilan: " + e.getMessage() + "</h3>";
        }
    }

    private void js(final String code) {
        main.post(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "RoboVac", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Ruang selesai dibersihkan, baterai lemah, peta selesai");
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        try { if (wifiWatch != null) cm.unregisterNetworkCallback(wifiWatch); } catch (Exception ignored) { }
        try { if (wifiRequest != null) cm.unregisterNetworkCallback(wifiRequest); } catch (Exception ignored) { }
        pool.shutdownNow();
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }

    // =====================================================================
    //  Jembatan untuk JavaScript: window.Android.xxx(...)
    // =====================================================================
    private class Bridge {

        /** GET http://ip/path lalu panggil window.__resp(id, status, body). */
        @JavascriptInterface
        public void request(final int id, final String ip, final String path) {
            pool.execute(() -> {
                int status = 0; String body = "";
                HttpURLConnection c = null;
                try {
                    URL url = new URL("http://" + ip + path);
                    Network n = robotNet;
                    c = (HttpURLConnection) (n != null ? n.openConnection(url) : url.openConnection());
                    c.setConnectTimeout(2500);
                    c.setReadTimeout(3500);
                    c.setUseCaches(false);
                    status = c.getResponseCode();
                    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (in != null) {
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192]; int r;
                        while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
                        in.close();
                        body = new String(bo.toByteArray(), StandardCharsets.UTF_8);
                    }
                } catch (Exception e) {
                    status = 0; body = e.getClass().getSimpleName();
                } finally {
                    if (c != null) c.disconnect();
                }
                js("window.__resp(" + id + "," + status + "," + JSONObject.quote(body) + ")");
            });
        }

        @JavascriptInterface
        public String getSetting(String key) { return prefs.getString(key, ""); }

        @JavascriptInterface
        public void setSetting(String key, String value) { prefs.edit().putString(key, value).apply(); }

        /** Sambung ke WiFi robot dari dalam aplikasi (Android 10+), atau buka pengaturan WiFi. */
        @JavascriptInterface
        public void connectWifi(final String ssid, final String pass) {
            main.post(() -> {
                if (Build.VERSION.SDK_INT >= 29) {
                    WifiNetworkSpecifier.Builder b = new WifiNetworkSpecifier.Builder().setSsid(ssid);
                    if (pass != null && pass.length() >= 8) b.setWpa2Passphrase(pass);
                    NetworkRequest req = new NetworkRequest.Builder()
                            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            .setNetworkSpecifier(b.build())
                            .build();
                    try { if (wifiRequest != null) cm.unregisterNetworkCallback(wifiRequest); } catch (Exception ignored) { }
                    wifiRequest = new ConnectivityManager.NetworkCallback() {
                        @Override public void onAvailable(Network network) {
                            robotNet = network;
                            js("window.__wifi('connected')");
                        }
                        @Override public void onUnavailable() { js("window.__wifi('failed')"); }
                        @Override public void onLost(Network network) { if (network.equals(robotNet)) robotNet = null; js("window.__wifi('lost')"); }
                    };
                    try { cm.requestNetwork(req, wifiRequest); } catch (Exception e) { js("window.__wifi('failed')"); }
                } else {
                    startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                }
            });
        }

        @JavascriptInterface
        public void notify(String title, String text) {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
            Intent open = new Intent(MainActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(MainActivity.this, 0, open, PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(MainActivity.this, CHANNEL) : new Notification.Builder(MainActivity.this);
            nb.setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(text).setAutoCancel(true).setContentIntent(pi);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(notifId++, nb.build());
        }

        /** Simpan teks (CSV) ke folder Download. Mengembalikan pesan untuk ditampilkan. */
        @JavascriptInterface
        public String saveFile(String name, String text) {
            try {
                byte[] data = text.getBytes(StandardCharsets.UTF_8);
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentResolver cr = getContentResolver();
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download");
                    Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (uri == null) return "Gagal membuat file";
                    OutputStream os = cr.openOutputStream(uri);
                    if (os == null) return "Gagal menulis file";
                    os.write(data); os.close();
                    return "Tersimpan di Download/" + name;
                } else {
                    File dir = getExternalFilesDir(null);
                    File f = new File(dir, name);
                    FileOutputStream fo = new FileOutputStream(f);
                    fo.write(data); fo.close();
                    return "Tersimpan di " + f.getAbsolutePath();
                }
            } catch (Exception e) {
                return "Gagal menyimpan: " + e.getMessage();
            }
        }

        @JavascriptInterface
        public void shareText(String title, String text) {
            final Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT, title);
            i.putExtra(Intent.EXTRA_TEXT, text);
            main.post(() -> startActivity(Intent.createChooser(i, title)));
        }
    }
}

package com.lunariumcoin.gameslabs;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.ScriptHandler;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Games Labs: the whole game platform in one app.
 * The games stay on the server, so new games and fixes arrive without a new APK. The app knows which
 * pages are games from the platform API and gives each one its orientation, full screen and controls.
 */
public class MainActivity extends Activity {
    private static final String ORIGIN = "https://lunariumcoin.com";
    private static final String HUB = ORIGIN + "/multi-games/";
    private static final String API = HUB + "api/?a=home";
    private static final String PROJECT = "https://github.com/Lunariumcoin-Labs/games-labs-android";
    private static final String LATEST = "https://api.github.com/repos/Lunariumcoin-Labs/games-labs-android/releases/latest";
    private static final Set<String> ORIGINS = Collections.singleton(ORIGIN);

    private FrameLayout root, webBox;
    private WebView web;
    private LinearLayout nav, offline;
    private ProgressBar progress;
    private View handle;
    private ScriptHandler script;
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Map<String, String> games = new LinkedHashMap<>();   // path -> slug
    private final Map<String, String> names = new LinkedHashMap<>();   // slug -> name
    private JSONObject profiles = new JSONObject();
    private String slug, lang = "en";
    private boolean loadFailed, menuOpen;
    private String failedUrl;
    private long lastBack;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("app", MODE_PRIVATE);
        lang = prefs.getString("lang", Locale.getDefault().getLanguage());
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        try {
            profiles = new JSONObject(asset("profiles.json"));
        } catch (Exception ignored) { }
        games.put("/mygame/", "xln-miner");
        games.put("/multi-games/games/xln-merge/", "xln-merge");
        games.put("/multi-games/games/xln-flight/", "xln-flight");
        readGames(prefs.getString("games", null));

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#090B14"));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        webBox = new FrameLayout(this);
        col.addView(webBox, new LinearLayout.LayoutParams(-1, 0, 1));
        nav = new LinearLayout(this);
        nav.setBackgroundColor(Color.parseColor("#0C0F1C"));
        col.addView(nav, new LinearLayout.LayoutParams(-1, dp(58)));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(Color.parseColor("#FFD24A")));
        root.addView(progress, new FrameLayout.LayoutParams(-1, dp(3), Gravity.TOP));
        buildHandle();
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, in) -> {
            Insets bars = slug == null ? in.getInsets(WindowInsetsCompat.Type.systemBars()) : Insets.NONE;
            Insets cut = in.getInsets(WindowInsetsCompat.Type.displayCutout());
            Insets ime = in.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(Math.max(bars.left, cut.left), Math.max(bars.top, cut.top), Math.max(bars.right, cut.right),
                    Math.max(Math.max(bars.bottom, cut.bottom), ime.bottom));
            nav.setVisibility(slug == null && ime.bottom == 0 ? View.VISIBLE : View.GONE);
            return WindowInsetsCompat.CONSUMED;
        });
        buildNav();

        if (!buildWeb()) return;
        if (state == null || web.restoreState(state) == null) web.loadUrl(HUB);
        refreshGames();
        checkUpdate(false);
    }

    /* ---------------- web ---------------- */

    @SuppressLint("SetJavaScriptEnabled")
    private boolean buildWeb() {
        try {
            web = new WebView(this);
        } catch (Throwable e) {
            showOffline(tr("webview"));
            return false;
        }
        web.setBackgroundColor(Color.parseColor("#090B14"));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setOnLongClickListener(v -> slug != null);      // no text selection in the middle of a match
        webBox.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        s.setUserAgentString(s.getUserAgentString() + " GamesLabsApp/" + BuildConfig.VERSION_NAME);
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p);
                progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            }
        });
        web.setDownloadListener((url, ua, cd, mime, len) -> external(Uri.parse(url)));
        // The page can only talk to the app from the platform's own origin.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, "GLNative", ORIGINS, (v, msg, origin, main, reply) -> {
                if (main) onMessage(msg.getData());
            });
        }
        injectScript();
        applyMute();
        return true;
    }

    /* ---------------- settings ---------------- */

    private JSONObject settings() throws org.json.JSONException {
        return new JSONObject().put("size", prefs.getInt("size", 100)).put("opacity", prefs.getInt("opacity", 100))
                .put("left", prefs.getBoolean("left", false)).put("invert", prefs.getBoolean("invert", false))
                .put("haptic", prefs.getBoolean("haptic", true)).put("hitvib", prefs.getBoolean("hitvib", true));
    }

    private static boolean canMute() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO);
    }

    private void applyMute() {
        if (web != null && canMute()) WebViewCompat.setAudioMuted(web, !prefs.getBoolean("sound", true));
    }

    private void applySettings() {
        if (web == null) return;
        applyMute();
        keepAwake();
        injectScript();
        try {
            web.evaluateJavascript("window.__glApp&&__glApp.apply&&__glApp.apply(" + settings() + ")", null);
        } catch (org.json.JSONException ignored) { }
    }

    private void keepAwake() {
        if (slug != null && prefs.getBoolean("awake", true)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void store(String key, String value) {
        if (web != null) web.evaluateJavascript("try{localStorage.setItem('" + key + "','" + value + "')}catch(e){}", null);
    }

    /** Opens the settings screen; inside a game the match stays paused meanwhile. */
    private void openSettings() {
        if (web == null || menuOpen) return;
        menuOpen = true;
        // the games keep some choices themselves: show what is really in use
        web.evaluateJavascript("(function(){function g(k,d){try{return localStorage.getItem(k)||d}catch(e){return d}}return {q:g('xlnflight_q','auto'),joy:g('xln_joy','1')}})()", r -> {
            if (isFinishing() || isDestroyed() || web == null) return;
            JSONObject page;
            try {
                page = new JSONObject(r);
            } catch (Exception e) {
                page = new JSONObject();
            }
            if (slug != null) web.onPause();
            String before = lang;
            boolean[] hand = {prefs.getBoolean("left", false)};
            SettingsDialog d = new SettingsDialog(this, prefs, lang, page, new SettingsDialog.Host() {
                @Override
                public void changed() {
                    applySettings();
                    boolean left = prefs.getBoolean("left", false);
                    if (left != hand[0]) store("xln_joy_side", left ? "r" : "l");   // the Miner keeps its own side otherwise
                    hand[0] = left;
                }

                @Override
                public void store(String k, String v) {
                    MainActivity.this.store(k, v);
                }

                @Override
                public void language(String code) {
                    lang = code;
                    prefs.edit().putString("lang", code).apply();
                    store("xlnminer_lang", code);
                    buildNav();
                }

                @Override
                public void resetAll() {
                    SharedPreferences.Editor e = prefs.edit();
                    for (String k : prefs.getAll().keySet()) if (!k.equals("lang") && !k.equals("games")) e.remove(k);
                    e.apply();
                    hand[0] = false;
                    applySettings();
                    store("xln_joy_side", "l");
                    store("xln_joy", "1");
                    store("xlnflight_q", "auto");
                    placeHandle();
                }

                @Override
                public void checkUpdate() {
                    MainActivity.this.checkUpdate(true);
                }

                @Override
                public void openProject() {
                    external(Uri.parse(PROJECT));
                }

                @Override
                public boolean canMute() {
                    return MainActivity.canMute();
                }
            });
            d.setOnDismissListener(x -> {
                menuOpen = false;
                if (web == null) return;
                web.onResume();
                if (slug != null) WindowCompat.getInsetsController(getWindow(), root).hide(WindowInsetsCompat.Type.systemBars());
                else if (!before.equals(lang)) web.reload();
            });
            d.show();
        });
    }

    /** Hit: one strong pulse. Death: a short and a long one. */
    private void impact(boolean death) {
        android.os.Vibrator v = getSystemService(android.os.Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        boolean strength = v.hasAmplitudeControl();
        android.os.VibrationEffect e = death
                ? (strength ? android.os.VibrationEffect.createWaveform(new long[]{0, 140, 80, 380}, new int[]{0, 255, 0, 255}, -1)
                        : android.os.VibrationEffect.createWaveform(new long[]{0, 140, 80, 380}, -1))
                : android.os.VibrationEffect.createOneShot(110, strength ? 220 : android.os.VibrationEffect.DEFAULT_AMPLITUDE);
        v.vibrate(e, new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_GAME).build());
    }

    private void haptic() {
        android.os.Vibrator v = getSystemService(android.os.Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        v.vibrate(Build.VERSION.SDK_INT >= 29 ? android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_CLICK)
                : android.os.VibrationEffect.createOneShot(14, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
    }

    private void injectScript() {
        if (web == null || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return;
        if (script != null) script.remove();
        script = WebViewCompat.addDocumentStartJavaScript(web, scriptText(), ORIGINS);
    }

    private String scriptText() {
        try {
            JSONObject cfg = new JSONObject().put("version", BuildConfig.VERSION_NAME).put("games", new JSONObject(games)).put("profiles", profiles).put("settings", settings());
            return asset("inject.js").replace("/*CFG*/{}/*END*/", cfg.toString());
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean ours(Uri u) {
        return "https".equals(u.getScheme()) && "lunariumcoin.com".equalsIgnoreCase(u.getHost())
                && (u.getPort() == -1 || u.getPort() == 443) && inPlatform(u.getPath());
    }

    private static boolean inPlatform(String p) {
        return p != null && (p.startsWith("/multi-games") || p.startsWith("/mygame"));
    }

    private class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (ours(r.getUrl())) return false;
            if (r.isForMainFrame()) external(r.getUrl());
            return true;
        }

        @Override
        public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
            loadFailed = false;
            enter(url);
        }

        @Override
        public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
            enter(url);
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            if (!loadFailed) hideOffline();
            CookieManager.getInstance().flush();
            // very old WebView: no document-start scripts, so apply the adaptation now
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) && ours(Uri.parse(url)))
                v.evaluateJavascript(scriptText(), null);
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (r.isForMainFrame()) fail(r.getUrl().toString());
        }

        @Override
        public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) {
            if (r.isForMainFrame() && e.getStatusCode() >= 500) fail(r.getUrl().toString());
        }

        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            webBox.removeView(v);
            v.destroy();
            web = null;
            script = null;
            if (buildWeb()) web.loadUrl(HUB);
            return true;
        }
    }

    private void fail(String url) {
        loadFailed = true;
        failedUrl = url;
        showOffline(tr("offline"));
    }

    private void external(Uri u) {
        String s = u.getScheme();
        if (!"https".equals(s) && !"http".equals(s) && !"mailto".equals(s) && !"tg".equals(s)) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (Exception ignored) { }
    }

    private void onMessage(String data) {
        try {
            JSONObject m = new JSONObject(data);
            switch (m.optString("t")) {
                case "lang":
                    String l = m.optString("v");
                    if (l.length() == 2 && !l.equals(lang)) {
                        lang = l;
                        prefs.edit().putString("lang", l).apply();
                        buildNav();
                    }
                    break;
                case "hit":
                case "death":
                    if (prefs.getBoolean("hitvib", true)) impact("death".equals(m.optString("t")));
                    break;
                case "haptic":
                    if (prefs.getBoolean("haptic", true)) haptic();
                    break;
                case "orientation":
                    if (slug != null) setRequestedOrientation(orientation(m.optString("v")));
                    break;
                case "share":
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, m.optString("text")), null));
                    break;
            }
        } catch (Exception ignored) { }
    }

    /* ---------------- games ---------------- */

    /** Switches between platform mode (bars + navigation) and game mode (full screen). */
    private void enter(String url) {
        String p = Uri.parse(url).getPath();
        if (p != null) p = p.replaceAll("index\\.(html|php)$", "");
        String g = games.get(p);
        if (g == null ? slug == null : g.equals(slug)) return;
        slug = g;
        keepAwake();
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), root);
        if (g != null) {
            JSONObject prof = profiles.optJSONObject(g);
            setRequestedOrientation(orientation(prof == null ? "any" : prof.optString("orientation", "any")));
            c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsetsCompat.Type.systemBars());
            handle.setVisibility(View.VISIBLE);
            root.post(this::placeHandle);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            c.show(WindowInsetsCompat.Type.systemBars());
            handle.setVisibility(View.GONE);
        }
        ViewCompat.requestApplyInsets(root);
    }

    private static int orientation(String o) {
        if (o.startsWith("landscape")) return ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        if (o.startsWith("portrait")) return ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
        return ActivityInfo.SCREEN_ORIENTATION_FULL_USER;
    }

    /** Reads the platform's game list; a new game becomes part of the app without an update. */
    private boolean readGames(String json) {
        if (json == null) return false;
        try {
            JSONArray a = new JSONArray(json);
            Map<String, String> before = new LinkedHashMap<>(games);
            for (int i = 0; i < a.length(); i++) {
                JSONObject g = a.getJSONObject(i);
                String id = g.optString("slug");
                if (id.isEmpty() || !"live".equals(g.optString("status"))) continue;
                Uri u = Uri.parse(new URL(new URL(HUB), g.optString("url")).toString());
                if (!ours(u) || "/multi-games/".equals(u.getPath())) continue;
                games.put(u.getPath(), id);
                names.put(id, g.optString("name", id));
            }
            return !before.equals(games);
        } catch (Exception e) {
            return false;
        }
    }

    private void refreshGames() {
        new Thread(() -> {
            try {
                JSONObject r = new JSONObject(get(API));
                JSONArray list = r.getJSONArray("games");
                ui.post(() -> {
                    prefs.edit().putString("games", list.toString()).apply();
                    if (readGames(list.toString()) && !isDestroyed()) injectScript();
                });
            } catch (Exception ignored) { }
            // Optional adjustments for new games published by the platform itself.
            try {
                JSONObject remote = new JSONObject(get(HUB + "app/profiles.json"));
                ui.post(() -> {
                    for (Iterator<String> it = remote.keys(); it.hasNext(); ) {
                        String k = it.next();
                        try {
                            profiles.put(k, remote.getJSONObject(k));
                        } catch (Exception ignored) { }
                    }
                    if (!isDestroyed()) injectScript();
                });
            } catch (Exception ignored) { }
        }).start();
    }

    /** Looks for a newer release on the project's GitHub; on its own, at most once a day. */
    private void checkUpdate(boolean asked) {
        long day = System.currentTimeMillis() / 86400000L;
        if (!asked && prefs.getLong("updateDay", 0) == day) return;
        new Thread(() -> {
            Uri found = null;
            boolean ok = false;
            try {
                JSONObject v = new JSONObject(get(LATEST));
                ok = true;
                prefs.edit().putLong("updateDay", day).apply();
                if (newer(v.getString("tag_name"), BuildConfig.VERSION_NAME)) {
                    JSONArray files = v.getJSONArray("assets");
                    for (int i = 0; i < files.length(); i++) {
                        String u = files.getJSONObject(i).getString("browser_download_url");
                        if (u.startsWith(PROJECT + "/") && u.endsWith(".apk")) found = Uri.parse(u);
                    }
                }
            } catch (Exception ignored) { }
            Uri u = found;
            boolean reached = ok;
            ui.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (u != null) dialog().setTitle(tr("update")).setPositiveButton(tr("download"), (d, w) -> external(u)).setNegativeButton(tr("later"), null).show();
                else if (asked) Toast.makeText(this, tr(reached ? "uptodate" : "noupdate"), Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private static boolean newer(String tag, String current) {
        String[] a = tag.replaceAll("[^0-9.]", "").split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length && !a[i].isEmpty() ? Integer.parseInt(a[i]) : 0, y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "GamesLabsApp/" + BuildConfig.VERSION_NAME);
        try (InputStream in = c.getInputStream()) {
            return new String(all(in), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private String asset(String name) throws Exception {
        try (InputStream in = getAssets().open(name)) {
            return new String(all(in), StandardCharsets.UTF_8);
        }
    }

    private static byte[] all(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }

    /* ---------------- native interface ---------------- */

    private void buildNav() {
        nav.removeAllViews();
        navItem(R.drawable.ic_home, "home", () -> open(HUB));
        navItem(R.drawable.ic_pad, "games", () -> section("t_games"));
        navItem(R.drawable.ic_trophy, "rank", () -> section("t_rank"));
        navItem(R.drawable.ic_wallet, "wallet", this::wallet);
        navItem(R.drawable.ic_cog, "settings", this::openSettings);
    }

    private void navItem(int icon, String key, Runnable action) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setImageTintList(ColorStateList.valueOf(Color.parseColor("#FFD24A")));
        b.addView(i, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = new TextView(this);
        t.setText(tr(key));
        t.setTextSize(11);
        t.setTextColor(Color.parseColor("#B4BAD0"));
        t.setSingleLine();
        b.addView(t, new LinearLayout.LayoutParams(-2, -2));
        b.setContentDescription(tr(key));
        b.setOnClickListener(v -> {
            if (web != null) action.run();
        });
        nav.addView(b, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void open(String url) {
        hideOffline();
        web.loadUrl(url);
    }

    private void section(String id) {
        String at = web.getUrl();
        if (at != null && "/multi-games/".equals(Uri.parse(at).getPath()) && !loadFailed)
            web.evaluateJavascript("(function(){var e=document.getElementById('" + id + "');if(e)window.scrollTo({top:e.getBoundingClientRect().top+scrollY-66,behavior:'smooth'})})()", null);
        else open(HUB + "#" + id);
    }

    private void wallet() {
        web.evaluateJavascript("window.GLShell&&GLShell.openWallet?(GLShell.openWallet(),1):0", r -> {
            if (!"1".equals(r) && slug == null) open(ORIGIN + "/mygame/login/");
        });
    }

    /** Small tab on the edge of the screen: the game menu. It can be dragged out of the way. */
    @SuppressLint("ClickableViewAccessibility")
    private void buildHandle() {
        ImageView h = new ImageView(this);
        h.setImageResource(R.drawable.ic_menu);
        h.setPadding(dp(8), dp(8), dp(8), dp(8));
        h.setAlpha(0.55f);
        h.setContentDescription("Menu");
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#CC0B1430"));
        bg.setStroke(dp(1), Color.parseColor("#FFD24A"));
        bg.setCornerRadius(dp(18));
        h.setBackground(bg);
        h.setVisibility(View.GONE);
        root.addView(h, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP | Gravity.START));
        float[] at = new float[4];
        boolean[] moved = new boolean[1];
        h.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    at[0] = e.getRawX();
                    at[1] = e.getRawY();
                    at[2] = v.getTranslationX();
                    at[3] = v.getTranslationY();
                    moved[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - at[0], dy = e.getRawY() - at[1];
                    if (Math.hypot(dx, dy) > dp(8)) moved[0] = true;
                    if (moved[0]) {
                        v.setTranslationX(clamp(at[2] + dx, innerW() - v.getWidth()));
                        v.setTranslationY(clamp(at[3] + dy, innerH() - v.getHeight()));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved[0]) v.performClick();
                    else prefs.edit().putFloat("hx" + slug, v.getTranslationX() / Math.max(1, innerW() - v.getWidth()))
                            .putFloat("hy" + slug, v.getTranslationY() / Math.max(1, innerH() - v.getHeight())).apply();
                    return true;
            }
            return false;
        });
        h.setOnClickListener(v -> gameMenu());
        handle = h;
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                root.post(this::placeHandle);
            }
        });
    }

    private int innerW() {
        return root.getWidth() - root.getPaddingLeft() - root.getPaddingRight();
    }

    private int innerH() {
        return root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
    }

    private static float clamp(float v, float max) {
        return Math.max(0, Math.min(v, max));
    }

    private void placeHandle() {
        if (slug == null) return;
        JSONObject p = profiles.optJSONObject(slug);
        float dx = p == null ? 1f : (float) p.optDouble("menuX", 1), dy = p == null ? 0.5f : (float) p.optDouble("menuY", 0.5);
        handle.setTranslationX(prefs.getFloat("hx" + slug, dx) * Math.max(0, innerW() - dp(36)));
        handle.setTranslationY(prefs.getFloat("hy" + slug, dy) * Math.max(0, innerH() - dp(36)));
        // Keeps the on-screen joystick from triggering the system "back" gesture.
        if (Build.VERSION.SDK_INT >= 29) {
            int h = root.getHeight();
            Rect left = new Rect(0, h - dp(200), dp(40), h), right = new Rect(root.getWidth() - dp(40), h - dp(200), root.getWidth(), h);
            root.setSystemGestureExclusionRects(slug == null ? Collections.emptyList() : java.util.Arrays.asList(left, right));
        }
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
    }

    private void gameMenu() {
        if (menuOpen || web == null) return;
        menuOpen = true;
        web.onPause();      // pauses the match (the page sees itself as hidden)
        boolean[] toSettings = new boolean[1];
        String[] items = {tr("resume"), tr("restart"), tr("settings"), tr("wallet"), tr("exit")};
        AlertDialog d = dialog().setTitle(names.containsKey(slug) ? names.get(slug) : "Games Labs").setItems(items, (x, w) -> {
            if (web == null) return;
            web.onResume();
            if (w == 1) web.reload();
            toSettings[0] = w == 2;     // opens once this menu has closed
            if (w == 3) wallet();
            if (w == 4) open(HUB);
        }).create();
        d.setOnDismissListener(x -> {
            menuOpen = false;
            if (toSettings[0] && web != null) {
                openSettings();
                return;
            }
            if (web != null) web.onResume();
            if (slug != null) WindowCompat.getInsetsController(getWindow(), root).hide(WindowInsetsCompat.Type.systemBars());
        });
        if (d.getWindow() != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#F20C0F1C"));
            bg.setStroke(dp(1), Color.parseColor("#80FFD24A"));
            bg.setCornerRadius(dp(18));
            d.getWindow().setBackgroundDrawable(new InsetDrawable(bg, dp(20)));
        }
        d.show();
    }

    private void showOffline(String text) {
        if (offline == null) {
            offline = new LinearLayout(this);
            offline.setOrientation(LinearLayout.VERTICAL);
            offline.setGravity(Gravity.CENTER);
            offline.setPadding(dp(28), dp(28), dp(28), dp(28));
            offline.setBackgroundColor(Color.parseColor("#090B14"));
            offline.setClickable(true);
            webBox.addView(offline, new ViewGroup.LayoutParams(-1, -1));
        }
        offline.removeAllViews();
        ImageView i = new ImageView(this);
        i.setImageResource(R.drawable.ic_fg);
        offline.addView(i, new LinearLayout.LayoutParams(dp(140), dp(140)));
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(17);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, dp(18));
        offline.addView(t);
        Button b = new Button(this);
        b.setText(tr("retry"));
        b.setOnClickListener(v -> {
            if (web == null) recreate();
            else {
                web.loadUrl(failedUrl == null ? HUB : failedUrl);
                refreshGames();
            }
        });
        offline.addView(b, new LinearLayout.LayoutParams(-2, -2));
        offline.setVisibility(View.VISIBLE);
    }

    private void hideOffline() {
        if (offline != null) offline.setVisibility(View.GONE);
    }

    /* ---------------- life cycle ---------------- */

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
        } else if (slug != null && !loadFailed) {
            gameMenu();
        } else if (loadFailed) {
            open(HUB);
        } else {
            web.evaluateJavascript("(function(){var d=document.documentElement;if(d.classList.contains('gl-open')){d.classList.remove('gl-open');return 1}return 0})()", r -> {
                if ("1".equals(r)) return;
                String at = web == null ? null : web.getUrl();
                if (at != null && !"/multi-games/".equals(Uri.parse(at).getPath())) {
                    // a page inside a game (e.g. records) goes back to that game; anything else, to the platform
                    String path = Uri.parse(at).getPath(), to = HUB;
                    for (String g : games.keySet())
                        if (path != null && path.startsWith(g) && !g.equals("/mygame/")) to = ORIGIN + g;
                    open(to);
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastBack < 2500) finish();
                else {
                    lastBack = now;
                    Toast.makeText(this, tr("again"), Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    @Override
    protected void onPause() {
        if (web != null) {
            web.onPause();
            web.pauseTimers();
        }
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.resumeTimers();
            if (!menuOpen) web.onResume();
        }
        refreshGames();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            webBox.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /* ---------------- texts: pt, en, ru, uk, zh (same languages as the platform) ---------------- */

    private static final Map<String, String[]> TX = new LinkedHashMap<>();

    static {
        TX.put("home", new String[]{"Início", "Home", "Главная", "Головна", "首页"});
        TX.put("games", new String[]{"Jogos", "Games", "Игры", "Ігри", "游戏"});
        TX.put("rank", new String[]{"Ranking", "Ranking", "Рейтинг", "Рейтинг", "排行"});
        TX.put("wallet", new String[]{"Carteira", "Wallet", "Кошелёк", "Гаманець", "钱包"});
        TX.put("settings", new String[]{"Ajustes", "Settings", "Настройки", "Опції", "设置"});
        TX.put("uptodate", new String[]{"Você já tem a versão mais recente", "You already have the latest version", "У вас последняя версия", "У вас остання версія", "已是最新版本"});
        TX.put("noupdate", new String[]{"Não foi possível verificar agora", "Could not check right now", "Не удалось проверить", "Не вдалося перевірити", "暂时无法检查"});
        TX.put("resume", new String[]{"Continuar jogando", "Resume", "Продолжить", "Продовжити", "继续游戏"});
        TX.put("restart", new String[]{"Recarregar o jogo", "Reload game", "Перезагрузить игру", "Перезавантажити гру", "重新加载游戏"});
        TX.put("exit", new String[]{"Sair do jogo", "Leave game", "Выйти из игры", "Вийти з гри", "退出游戏"});
        TX.put("again", new String[]{"Toque em voltar de novo para sair", "Press back again to exit", "Нажмите «Назад» ещё раз, чтобы выйти", "Натисніть «Назад» ще раз, щоб вийти", "再按一次返回键退出"});
        TX.put("offline", new String[]{"Sem conexão com a Games Labs.\nVerifique a internet e tente de novo.", "No connection to Games Labs.\nCheck your internet and try again.", "Нет связи с Games Labs.\nПроверьте интернет и повторите попытку.", "Немає зв'язку з Games Labs.\nПеревірте інтернет і спробуйте ще раз.", "无法连接 Games Labs。\n请检查网络后重试。"});
        TX.put("webview", new String[]{"Atualize o \"Android System WebView\" na Play Store e abra o app de novo.", "Update \"Android System WebView\" on the Play Store and open the app again.", "Обновите «Android System WebView» в Play Store и откройте приложение снова.", "Оновіть «Android System WebView» у Play Store і відкрийте застосунок знову.", "请在 Play 商店更新 Android System WebView 后重新打开应用。"});
        TX.put("retry", new String[]{"Tentar de novo", "Try again", "Повторить", "Спробувати ще", "重试"});
        TX.put("update", new String[]{"Há uma nova versão do app", "A new app version is available", "Доступна новая версия приложения", "Доступна нова версія застосунку", "应用有新版本"});
        TX.put("download", new String[]{"Baixar", "Download", "Скачать", "Завантажити", "下载"});
        TX.put("later", new String[]{"Depois", "Later", "Позже", "Пізніше", "稍后"});
    }

    private String tr(String k) {
        String[] t = TX.get(k);
        if (t == null) return k;
        switch (lang) {
            case "pt": return t[0];
            case "ru": return t[2];
            case "uk": return t[3];
            case "zh": return t[4];
            default: return t[1];
        }
    }
}

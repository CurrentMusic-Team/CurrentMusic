package com.rcst20.currentmusic;

import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Dual-window Dynamic Island desktop lyrics overlay for CMWA (modeled after CurrentMusicX),
 * retaining our signature Glow Rhythm (breathing halo, orbiting pool, 48-pt polar spectrum
 * aura + rim, and outward beat waves) driven by WebAudio telemetry.
 */
final class DesktopLyricsOverlay {

    static final String PREFS = "cm_native";
    static final String KEY_ENABLED = "desktop_lyrics_enabled";
    private static final String KEY_Y_PX = "desktop_lyrics_y_px";
    private static final String KEY_CFG = "desktop_lyrics_config_v2";
    private static final String KEY_LOCKED = "desktop_lyrics_locked";

    private static final int POLAR_POINTS = 48;
    private static final int BAND_COUNT = 12;
    private static final Pattern WS_COLLAPSE = Pattern.compile("\\s+");
    private static final Pattern PLACEHOLDER_RE = Pattern.compile(
            "^[\\s♪♫♬♩~～·・.\\-—_…（）()\\[\\]]*(?:纯音乐[,，\\s]*请欣赏|前奏|间奏|尾奏|music)?[\\s♪♫♬♩~～·・.\\-—_…（）()\\[\\]]*$",
            Pattern.CASE_INSENSITIVE);

    private static final ExecutorService ART_EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static DesktopLyricsOverlay inst;
    private static Service sService;

    // Shared runtime snapshot (survives window hide/reattach)
    private static volatile boolean sAppForeground = false;
    private static volatile boolean sPreviewOpen = false;
    private static volatile boolean sScreenInteractive = true;
    private static volatile boolean sPlaying = false;
    private static volatile float sRate = 1f;
    private static volatile long sAnchorPosMs = 0L;
    private static volatile long sAnchorElapsedMs = 0L;
    private static volatile long sDurationMs = 0L;
    private static volatile String sSongId = "";
    private static volatile String sTitle = "CMWA";
    private static volatile String sArtist = "";
    private static volatile String sCoverUrl = "";
    private static volatile Bitmap sCoverBitmap = null;
    private static volatile String sPrimary = "";
    private static volatile String sTrans = "";
    private static volatile boolean sHasLyrics = false;
    private static volatile WordTiming[] sWords = new WordTiming[0];
    private static volatile long sLineStartMs = 0L;
    private static volatile long sLineChangedAtMs = 0L;
    private static volatile long sTransChangedAtMs = 0L;
    private static volatile long sTrackShownAtMs = 0L;
    private static volatile int sTargetPrimaryColor = 0xFF80DEFF;
    private static volatile int sTargetSecondaryColor = 0xFFC5B5FF;

    // Audio telemetry (from WebAudio @ ~15Hz)
    private static volatile float sAudioEnergy = 0f;
    private static volatile float sAudioBeat = 0f;
    private static volatile float sAudioVocal = 0f;
    private static volatile float sAudioHigh = 0f;
    private static final float[] sAudioBands = new float[BAND_COUNT];
    private static volatile long sLastAudioAtMs = 0L;

    private static final class WordTiming {
        final long start;
        final long end;
        final String text;
        WordTiming(long start, long end, String text) {
            this.start = start;
            this.end = Math.max(end, start + 1L);
            this.text = text;
        }
    }

    private static final class Config {
        boolean precise = false; // false = stage (default), true = precise
        float fontSize = 14f;
        float opacity = 0.85f;
        boolean showTranslation = true;
        boolean glow = true;
        float glowStrength = 0.65f;
        boolean textGlowEnabled = true;
        float textGlowStrength = 1f;
        float textGlowSpread = 1f;
        int textColor = 0xFFFFFFFF;
        int textGlowColor = 0xFFE0E0E0;
        boolean hasVerticalRatio = true;
        float verticalRatio = 0.05f;
        boolean locked = false;
        boolean hideInForeground = false;
        int offsetMs = 0;
    }

    private static Config sCfg;

    private final Service service;
    private final WindowManager wm;
    private final PowerManager pm;
    private final KeyguardManager km;
    private final Choreographer choreographer = Choreographer.getInstance();

    private DynamicIslandView visualView;
    private WindowManager.LayoutParams visualParams;
    private View touchView;
    private WindowManager.LayoutParams touchParams;
    private boolean frameScheduled = false;
    private long lastFrameMs = 0L;
    private final GlowRhythmEngine glowEngine = new GlowRhythmEngine();

    private DesktopLyricsOverlay(Service service) {
        this.service = service;
        this.wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        this.pm = (PowerManager) service.getSystemService(Context.POWER_SERVICE);
        this.km = (KeyguardManager) service.getSystemService(Context.KEYGUARD_SERVICE);
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Config ensureConfig(Context c) {
        if (sCfg != null) return sCfg;
        Config cfg = new Config();
        SharedPreferences sp = prefs(c);
        cfg.locked = sp.getBoolean(KEY_LOCKED, false);
        String raw = sp.getString(KEY_CFG, null);
        if (raw != null && !raw.isEmpty()) {
            try {
                JSONObject o = new JSONObject(raw);
                cfg.precise = "precise".equalsIgnoreCase(o.optString("effect", "stage"));
                cfg.fontSize = clamp((float) o.optDouble("fontSize", 14.0), 12f, 24f);
                cfg.opacity = clamp((float) o.optDouble("opacity", 0.85), 0.35f, 1f);
                cfg.showTranslation = o.optBoolean("showTranslation", true);
                cfg.glow = o.optBoolean("glow", true);
                cfg.glowStrength = clamp((float) o.optDouble("glowStrength", 0.65), 0.1f, 1f);
                cfg.textGlowEnabled = o.optBoolean("textGlowEnabled", true);
                cfg.textGlowStrength = clamp((float) o.optDouble("textGlowStrength", 1.0), 0f, 1.5f);
                cfg.textGlowSpread = clamp((float) o.optDouble("textGlowSpread", 1.0), 0.5f, 1.5f);
                cfg.textColor = parseHexColor(o.optString("textColor", "#FFFFFFFF"), 0xFFFFFFFF);
                cfg.textGlowColor = parseHexColor(o.optString("textGlowColor", "#FFE0E0E0"), 0xFFE0E0E0);
                if (o.has("vertical") && !o.isNull("vertical")) {
                    cfg.hasVerticalRatio = true;
                    cfg.verticalRatio = clamp((float) o.optDouble("vertical", 0.05), 0f, 1f);
                } else {
                    cfg.hasVerticalRatio = false;
                }
                cfg.locked = o.optBoolean("locked", cfg.locked);
                cfg.hideInForeground = o.optBoolean("hideInForeground", false);
                cfg.offsetMs = Math.max(-60000, Math.min(60000, o.optInt("offset", 0)));
            } catch (Exception ignored) {
                // Keep defaults
            }
        }
        sCfg = cfg;
        return cfg;
    }

    private static void persistConfig(Context c, Config cfg) {
        try {
            JSONObject o = new JSONObject();
            o.put("effect", cfg.precise ? "precise" : "stage");
            o.put("fontSize", cfg.fontSize);
            o.put("opacity", cfg.opacity);
            o.put("showTranslation", cfg.showTranslation);
            o.put("glow", cfg.glow);
            o.put("glowStrength", cfg.glowStrength);
            o.put("textGlowEnabled", cfg.textGlowEnabled);
            o.put("textGlowStrength", cfg.textGlowStrength);
            o.put("textGlowSpread", cfg.textGlowSpread);
            o.put("textColor", formatHexColor(cfg.textColor));
            o.put("textGlowColor", formatHexColor(cfg.textGlowColor));
            if (cfg.hasVerticalRatio) o.put("vertical", cfg.verticalRatio);
            else o.put("vertical", JSONObject.NULL);
            o.put("locked", cfg.locked);
            o.put("hideInForeground", cfg.hideInForeground);
            o.put("offset", cfg.offsetMs);
            prefs(c).edit()
                    .putString(KEY_CFG, o.toString())
                    .putBoolean(KEY_LOCKED, cfg.locked)
                    .apply();
        } catch (Exception ignored) {
        }
    }

    static String getConfigJson(Context c) {
        Config cfg = ensureConfig(c);
        try {
            JSONObject o = new JSONObject();
            o.put("effect", cfg.precise ? "precise" : "stage");
            o.put("fontSize", cfg.fontSize);
            o.put("opacity", cfg.opacity);
            o.put("showTranslation", cfg.showTranslation);
            o.put("glow", cfg.glow);
            o.put("glowStrength", cfg.glowStrength);
            o.put("textGlowEnabled", cfg.textGlowEnabled);
            o.put("textGlowStrength", cfg.textGlowStrength);
            o.put("textGlowSpread", cfg.textGlowSpread);
            o.put("textColor", formatHexColor(cfg.textColor));
            o.put("textGlowColor", formatHexColor(cfg.textGlowColor));
            o.put("vertical", cfg.hasVerticalRatio ? cfg.verticalRatio : JSONObject.NULL);
            o.put("locked", cfg.locked);
            o.put("hideInForeground", cfg.hideInForeground);
            o.put("offset", cfg.offsetMs);
            o.put("maxAlpha", maxAllowedAlpha(c));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    static void setConfigJson(Context c, String json) {
        if (json == null || json.isEmpty()) return;
        Config cfg = ensureConfig(c);
        try {
            JSONObject o = new JSONObject(json);
            if (o.has("effect")) cfg.precise = "precise".equalsIgnoreCase(o.optString("effect", "stage"));
            if (o.has("fontSize")) cfg.fontSize = clamp((float) o.optDouble("fontSize", cfg.fontSize), 12f, 24f);
            if (o.has("opacity")) cfg.opacity = clamp((float) o.optDouble("opacity", cfg.opacity), 0.35f, 1f);
            if (o.has("showTranslation")) cfg.showTranslation = o.optBoolean("showTranslation", cfg.showTranslation);
            if (o.has("glow")) cfg.glow = o.optBoolean("glow", cfg.glow);
            if (o.has("glowStrength")) cfg.glowStrength = clamp((float) o.optDouble("glowStrength", cfg.glowStrength), 0.1f, 1f);
            if (o.has("textGlowEnabled")) cfg.textGlowEnabled = o.optBoolean("textGlowEnabled", cfg.textGlowEnabled);
            if (o.has("textGlowStrength")) cfg.textGlowStrength = clamp((float) o.optDouble("textGlowStrength", cfg.textGlowStrength), 0f, 1.5f);
            if (o.has("textGlowSpread")) cfg.textGlowSpread = clamp((float) o.optDouble("textGlowSpread", cfg.textGlowSpread), 0.5f, 1.5f);
            if (o.has("textColor")) cfg.textColor = parseHexColor(o.optString("textColor"), cfg.textColor);
            if (o.has("textGlowColor")) cfg.textGlowColor = parseHexColor(o.optString("textGlowColor"), cfg.textGlowColor);
            if (o.has("vertical")) {
                if (o.isNull("vertical")) cfg.hasVerticalRatio = false;
                else {
                    cfg.hasVerticalRatio = true;
                    cfg.verticalRatio = clamp((float) o.optDouble("vertical", 0.05), 0f, 1f);
                }
            }
            if (o.has("locked")) cfg.locked = o.optBoolean("locked", cfg.locked);
            if (o.has("hideInForeground")) cfg.hideInForeground = o.optBoolean("hideInForeground", cfg.hideInForeground);
            if (o.has("offset")) cfg.offsetMs = Math.max(-60000, Math.min(60000, o.optInt("offset", cfg.offsetMs)));
            persistConfig(c, cfg);
        } catch (Exception ignored) {
        }
        MAIN.post(DesktopLyricsOverlay::syncVisibilityAndAppearance);
    }

    static void setLocked(Context c, boolean locked) {
        Config cfg = ensureConfig(c);
        cfg.locked = locked;
        persistConfig(c, cfg);
        pushState(c);
        MAIN.post(DesktopLyricsOverlay::syncVisibilityAndAppearance);
    }

    static void setAppForeground(boolean foreground) {
        if (sAppForeground == foreground) return;
        sAppForeground = foreground;
        MAIN.post(DesktopLyricsOverlay::syncVisibilityAndAppearance);
    }

    static void setPreviewOpen(boolean open) {
        if (sPreviewOpen == open) return;
        sPreviewOpen = open;
        MAIN.post(DesktopLyricsOverlay::syncVisibilityAndAppearance);
    }

    static void onScreenStateChanged(boolean interactive) {
        sScreenInteractive = interactive;
        MAIN.post(DesktopLyricsOverlay::syncVisibilityAndAppearance);
    }

    static boolean isEnabled(Context c) {
        return prefs(c).getBoolean(KEY_ENABLED, false);
    }

    static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    static boolean hasPermission(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    static boolean isActive(Context c) {
        return isEnabled(c) && hasPermission(c);
    }

    static boolean isAttached() {
        return inst != null && inst.visualView != null;
    }

    static String stateJson(Context c) {
        boolean permission = hasPermission(c);
        boolean enabled = isEnabled(c) && permission;
        boolean locked = ensureConfig(c).locked;
        return "{\"supported\":true,\"permission\":" + permission
                + ",\"enabled\":" + enabled
                + ",\"locked\":" + locked
                + ",\"attached\":" + isAttached() + "}";
    }

    static void pushState(Context c) {
        MainActivity.runJs("window.__cmDesktopLyricsState&&window.__cmDesktopLyricsState("
                + stateJson(c) + ")");
    }

    static void requestLyrics() {
        MainActivity.runJs("window.__cmDesktopLyricsRequest&&window.__cmDesktopLyricsRequest()");
    }

    static void restore(Service service) {
        sService = service;
        ensureConfig(service);
        if (!isEnabled(service)) return;
        if (!hasPermission(service)) {
            setEnabled(service, false);
            pushState(service);
            return;
        }
        attach(service);
        requestLyrics();
        pushState(service);
    }

    static void attach(Service service) {
        sService = service;
        ensureConfig(service);
        if (!hasPermission(service)) return;
        if (inst == null) {
            inst = new DesktopLyricsOverlay(service);
        }
        MAIN.post(DesktopLyricsOverlay::syncVisibilityAndAppearance);
    }

    static void detach() {
        DesktopLyricsOverlay old = inst;
        inst = null;
        if (old != null) old.removeAllWindows();
    }

    static void onConfigurationChanged() {
        DesktopLyricsOverlay m = inst;
        if (m != null) MAIN.post(m::applyGeometryAndConfig);
    }

    /** Legacy text-only fallback bridge (older web builds). */
    static void updateLyric(String current, String next) {
        String p = normalizeSingleLine(current);
        if (isPlaceholder(p)) p = "";
        String t = normalizeSingleLine(next);
        if ("//".equals(t) || isPlaceholder(t)) t = "";
        long now = SystemClock.elapsedRealtime();
        if (!p.equals(sPrimary)) {
            sPrimary = p;
            sLineChangedAtMs = now;
        }
        if (!t.equals(sTrans)) {
            sTrans = t;
            sTransChangedAtMs = now;
        }
        sHasLyrics = !p.isEmpty();
        sWords = new WordTiming[0];
        DesktopLyricsOverlay m = inst;
        if (m != null && m.visualView != null) {
            MAIN.post(() -> {
                if (inst == m && m.visualView != null) {
                    m.visualView.onSnapshotUpdated();
                }
            });
        }
    }

    /** Rich structured payload from web player-ui.js. */
    static void updateRichLine(String json) {
        if (json == null || json.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            long now = SystemClock.elapsedRealtime();
            String songId = o.optString("songId", "");
            boolean songChanged = !songId.equals(sSongId);
            if (songChanged) {
                sSongId = songId;
                sTrackShownAtMs = now;
                sWords = new WordTiming[0];
            }
            sTitle = normalizeSingleLine(o.optString("title", "CMWA"));
            if (sTitle.isEmpty()) sTitle = "CMWA";
            sArtist = normalizeSingleLine(o.optString("artist", ""));
            sDurationMs = Math.max(0L, o.optLong("durationMs", 0L));
            sPlaying = o.optBoolean("playing", false);
            sRate = clamp((float) o.optDouble("rate", 1.0), 0.25f, 3f);
            sAnchorPosMs = Math.max(0L, o.optLong("posMs", 0L));
            sAnchorElapsedMs = now;

            String coverUrl = o.optString("coverUrl", "").trim();
            if (!coverUrl.equals(sCoverUrl)) {
                sCoverUrl = coverUrl;
                if (coverUrl.isEmpty()) {
                    sCoverBitmap = null;
                    notifyCoverChanged(null);
                } else {
                    loadCoverAsync(coverUrl);
                }
            }

            JSONObject pal = o.optJSONObject("palette");
            if (pal != null) {
                String pHex = pal.optString("primary", "");
                String sHex = pal.optString("secondary", "");
                if (!pHex.isEmpty()) sTargetPrimaryColor = liftGlowColor(parseHexColor(pHex, sTargetPrimaryColor));
                if (!sHex.isEmpty()) sTargetSecondaryColor = liftGlowColor(parseHexColor(sHex, sTargetSecondaryColor));
            }

            boolean hasLyrics = o.optBoolean("hasLyrics", false);
            String txt = hasLyrics ? normalizeSingleLine(o.optString("txt", "")) : "";
            if (isPlaceholder(txt)) txt = "";
            String trans = hasLyrics ? normalizeSingleLine(o.optString("trans", "")) : "";
            if ("//".equals(trans)) trans = "";

            if (!txt.equals(sPrimary)) {
                sPrimary = txt;
                sLineChangedAtMs = now;
            }
            if (!trans.equals(sTrans)) {
                sTrans = trans;
                sTransChangedAtMs = now;
            }
            sHasLyrics = !txt.isEmpty();
            sLineStartMs = Math.max(0L, o.optLong("startMs", 0L));

            JSONArray arr = o.optJSONArray("words");
            if (arr != null && arr.length() > 0 && !txt.isEmpty()) {
                WordTiming[] parsed = new WordTiming[arr.length()];
                int count = 0;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject w = arr.optJSONObject(i);
                    if (w == null) continue;
                    String wt = w.optString("t", "").replace('\n', ' ').replace('\r', ' ');
                    if (wt.isEmpty()) continue;
                    long ws = Math.max(0L, w.optLong("s", sLineStartMs));
                    long we = Math.max(ws + 1L, w.optLong("e", ws + 120L));
                    parsed[count++] = new WordTiming(ws, we, wt);
                }
                if (count == arr.length()) {
                    sWords = parsed;
                } else if (count > 0) {
                    WordTiming[] trimmed = new WordTiming[count];
                    System.arraycopy(parsed, 0, trimmed, 0, count);
                    sWords = trimmed;
                } else {
                    sWords = new WordTiming[0];
                }
            } else {
                sWords = new WordTiming[0];
            }

            MAIN.post(() -> {
                DesktopLyricsOverlay m = inst;
                if (m != null) {
                    if (m.visualView != null) {
                        if (songChanged) m.visualView.onTrackChanged(sTrackShownAtMs);
                        m.visualView.onSnapshotUpdated();
                    }
                    m.scheduleFrameIfNeeded();
                }
            });
        } catch (Exception ignored) {
        }
    }

    static void updateAudioTelemetry(float energy, float beat, float vocal, float high, String bandsCsv) {
        sAudioEnergy = clamp(energy, 0f, 1f);
        sAudioBeat = clamp(beat, 0f, 1f);
        sAudioVocal = clamp(vocal, 0f, 1f);
        sAudioHigh = clamp(high, 0f, 1f);
        if (bandsCsv != null && !bandsCsv.isEmpty()) {
            String[] parts = bandsCsv.split(",");
            int n = Math.min(BAND_COUNT, parts.length);
            for (int i = 0; i < n; i++) {
                try {
                    sAudioBands[i] = clamp(Float.parseFloat(parts[i]), 0f, 1f);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        sLastAudioAtMs = SystemClock.elapsedRealtime();
    }

    static void updateMediaState(String title, String artist, long durationMs, boolean playing, long posMs, Bitmap art) {
        long now = SystemClock.elapsedRealtime();
        if (title != null && !title.isEmpty() && sSongId.isEmpty()) sTitle = normalizeSingleLine(title);
        if (artist != null && sSongId.isEmpty()) sArtist = normalizeSingleLine(artist);
        if (durationMs > 0) sDurationMs = durationMs;
        sPlaying = playing;
        sAnchorPosMs = Math.max(0L, posMs);
        sAnchorElapsedMs = now;
        if (art != null && art != sCoverBitmap && sCoverBitmap == null) {
            sCoverBitmap = art;
            extractPaletteFromBitmap(art);
            notifyCoverChanged(art);
        }
        MAIN.post(() -> {
            DesktopLyricsOverlay m = inst;
            if (m != null) {
                if (m.visualView != null) m.visualView.onSnapshotUpdated();
                m.scheduleFrameIfNeeded();
            }
        });
    }

    private static void loadCoverAsync(final String urlStr) {
        if (!urlStr.startsWith("https://") && !urlStr.startsWith("http://")) return;
        ART_EXEC.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(urlStr).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                c.setRequestProperty("User-Agent", "CMWA/1.0");
                try (InputStream in = c.getInputStream()) {
                    Bitmap raw = BitmapFactory.decodeStream(in);
                    if (raw == null || !urlStr.equals(sCoverUrl)) return;
                    Bitmap scaled = raw;
                    if (raw.getWidth() > 200 || raw.getHeight() > 200) {
                        scaled = Bitmap.createScaledBitmap(raw, 160, 160, true);
                    }
                    sCoverBitmap = scaled;
                    extractPaletteFromBitmap(scaled);
                    notifyCoverChanged(scaled);
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
        });
    }

    private static void notifyCoverChanged(final Bitmap bmp) {
        MAIN.post(() -> {
            DesktopLyricsOverlay m = inst;
            if (m != null && m.visualView != null) m.visualView.setCoverBitmap(bmp, true);
        });
    }

    private static void extractPaletteFromBitmap(Bitmap bitmap) {
        if (bitmap == null || bitmap.getWidth() == 0 || bitmap.getHeight() == 0) return;
        int stepX = Math.max(1, bitmap.getWidth() / 24);
        int stepY = Math.max(1, bitmap.getHeight() / 24);
        int[] buckets = new int[12];
        long[] sumR = new long[12], sumG = new long[12], sumB = new long[12];
        float[] hsv = new float[3];
        for (int y = 0; y < bitmap.getHeight(); y += stepY) {
            for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                int p = bitmap.getPixel(x, y);
                int r = (p >>> 16) & 255;
                int g = (p >>> 8) & 255;
                int b = p & 255;
                Color.RGBToHSV(r, g, b, hsv);
                if (hsv[1] >= 0.22f && hsv[2] >= 0.16f && hsv[2] <= 0.95f) {
                    int bucket = Math.max(0, Math.min(11, (int) (hsv[0] / 30f)));
                    int w = Math.max(1, (int) ((hsv[1] * 2.5f + hsv[2]) * 10f));
                    buckets[bucket] += w;
                    sumR[bucket] += (long) r * w;
                    sumG[bucket] += (long) g * w;
                    sumB[bucket] += (long) b * w;
                }
            }
        }
        int best = -1, bestW = 0;
        for (int i = 0; i < 12; i++) {
            if (buckets[i] > bestW) { bestW = buckets[i]; best = i; }
        }
        if (best < 0) return;
        int pColor = Color.rgb((int) (sumR[best] / bestW), (int) (sumG[best] / bestW), (int) (sumB[best] / bestW));
        int second = best, secondW = 0;
        for (int i = 0; i < 12; i++) {
            int dist = Math.min(Math.abs(i - best), 12 - Math.abs(i - best));
            if (dist >= 2 && buckets[i] > secondW) { secondW = buckets[i]; second = i; }
        }
        int sColor = secondW > 0
                ? Color.rgb((int) (sumR[second] / secondW), (int) (sumG[second] / secondW), (int) (sumB[second] / secondW))
                : pColor;
        sTargetPrimaryColor = liftGlowColor(pColor);
        sTargetSecondaryColor = liftGlowColor(sColor);
    }

    private static int liftGlowColor(int argb) {
        float[] hsv = new float[3];
        Color.colorToHSV(argb, hsv);
        hsv[1] = clamp(hsv[1], 0.50f, 0.90f);
        hsv[2] = clamp(hsv[2], 0.64f, 0.92f);
        return Color.HSVToColor(255, hsv);
    }

    private static void syncVisibilityAndAppearance() {
        DesktopLyricsOverlay m = inst;
        if (m == null) {
            if (sService != null && isEnabled(sService) && hasPermission(sService)) {
                m = new DesktopLyricsOverlay(sService);
                inst = m;
            } else {
                return;
            }
        }
        Config cfg = ensureConfig(m.service);
        if (!isEnabled(m.service) || !hasPermission(m.service)) {
            detach();
            return;
        }
        if (m.shouldHardHide(cfg)) {
            m.removeAllWindows();
            return;
        }
        m.ensureVisualAttached(cfg);
        m.applyGeometryAndConfig();
        if (cfg.locked) {
            m.removeTouchWindow();
        } else {
            m.ensureTouchAttached();
        }
        m.scheduleFrameIfNeeded();
    }

    private boolean shouldHardHide(Config cfg) {
        if (!sScreenInteractive) return true;
        if (pm != null && !pm.isInteractive()) return true;
        if (km != null && km.isKeyguardLocked()) return true;
        if (sPreviewOpen) return true;
        return cfg.hideInForeground && sAppForeground;
    }

    private void ensureVisualAttached(Config cfg) {
        if (visualView != null) return;
        int[] disp = displaySize();
        int[] buf = bufferSize(disp[0], disp[1]);
        int xCenter = Math.max(0, (disp[0] - buf[0]) / 2);
        int maxY = Math.max(0, disp[1] - buf[1]);
        int initY = resolveBufferY(cfg, maxY);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                buf[0],
                buf[1],
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
        );
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        p.x = xCenter;
        p.y = initY;
        p.alpha = Math.min(cfg.opacity, maxAllowedAlpha(service));
        p.setTitle("CMWA Dynamic Island");
        applyCutoutMode(p);

        DynamicIslandView v = new DynamicIslandView(service);
        v.applyConfig(cfg);
        v.setCoverBitmap(sCoverBitmap, false);
        v.onTrackChanged(sTrackShownAtMs);
        try {
            wm.addView(v, p);
            visualView = v;
            visualParams = p;
        } catch (SecurityException se) {
            setEnabled(service, false);
            pushState(service);
            detach();
        } catch (RuntimeException ignored) {
            removeAllWindows();
        }
    }

    private void ensureTouchAttached() {
        if (touchView != null || visualView == null || visualParams == null) return;
        int[] rect = visualView.currentTouchScreenRect(visualParams.x, visualParams.y);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                rect[2],
                rect[3],
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        p.x = rect[0];
        p.y = rect[1];
        applyCutoutMode(p);

        View t = new View(service);
        t.setBackgroundColor(Color.TRANSPARENT);
        t.setOnTouchListener(new IslandTouchHandler());
        try {
            wm.addView(t, p);
            touchView = t;
            touchParams = p;
        } catch (RuntimeException ignored) {
            removeTouchWindow();
        }
    }

    private void removeTouchWindow() {
        View t = touchView;
        touchView = null;
        touchParams = null;
        if (t != null) {
            try { wm.removeViewImmediate(t); } catch (RuntimeException ignored) {}
        }
    }

    private void removeAllWindows() {
        stopFrames();
        removeTouchWindow();
        DynamicIslandView v = visualView;
        visualView = null;
        visualParams = null;
        if (v != null) {
            try { wm.removeViewImmediate(v); } catch (RuntimeException ignored) {}
        }
        glowEngine.reset();
        lastFrameMs = 0L;
    }

    private void applyGeometryAndConfig() {
        if (visualView == null || visualParams == null) return;
        Config cfg = ensureConfig(service);
        visualView.applyConfig(cfg);
        int[] disp = displaySize();
        int[] buf = bufferSize(disp[0], disp[1]);
        int xCenter = Math.max(0, (disp[0] - buf[0]) / 2);
        int maxY = Math.max(0, disp[1] - buf[1]);
        int desiredY = cfg.hasVerticalRatio
                ? resolveBufferY(cfg, maxY)
                : Math.max(0, Math.min(visualParams.y, maxY));
        float alpha = Math.min(cfg.opacity, maxAllowedAlpha(service));
        if (visualParams.width != buf[0] || visualParams.height != buf[1]
                || visualParams.x != xCenter || visualParams.y != desiredY
                || Math.abs(visualParams.alpha - alpha) > 0.002f) {
            visualParams.width = buf[0];
            visualParams.height = buf[1];
            visualParams.x = xCenter;
            visualParams.y = desiredY;
            visualParams.alpha = alpha;
            try { wm.updateViewLayout(visualView, visualParams); } catch (RuntimeException ignored) {}
        }
        updateTouchBounds();
    }

    private void updateTouchBounds() {
        if (touchView == null || touchParams == null || visualView == null || visualParams == null) return;
        int[] r = visualView.currentTouchScreenRect(visualParams.x, visualParams.y);
        if (touchParams.x != r[0] || touchParams.y != r[1] || touchParams.width != r[2] || touchParams.height != r[3]) {
            touchParams.x = r[0];
            touchParams.y = r[1];
            touchParams.width = r[2];
            touchParams.height = r[3];
            try { wm.updateViewLayout(touchView, touchParams); } catch (RuntimeException ignored) {}
        }
    }

    private int resolveBufferY(Config cfg, int maxY) {
        if (cfg.hasVerticalRatio) {
            return Math.max(0, Math.min(maxY, (int) (maxY * clamp(cfg.verticalRatio, 0f, 1f))));
        }
        int defY = Math.round(20f * service.getResources().getDisplayMetrics().density);
        return Math.max(0, Math.min(maxY, prefs(service).getInt(KEY_Y_PX, defY)));
    }

    private int[] displaySize() {
        if (Build.VERSION.SDK_INT >= 30) {
            Rect b = wm.getMaximumWindowMetrics().getBounds();
            return new int[]{Math.max(1, b.width()), Math.max(1, b.height())};
        }
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{Math.max(1, dm.widthPixels), Math.max(1, dm.heightPixels)};
    }

    private int[] bufferSize(int safeW, int safeH) {
        DisplayMetrics dm = service.getResources().getDisplayMetrics();
        float d = dm.density;
        float fontScale = dm.scaledDensity / Math.max(0.01f, d);
        int w = Math.max(1, Math.min(Math.round(640f * d), safeW));
        int h = Math.max(1, Math.min(safeH, Math.round((112f + 96f * Math.max(1f, fontScale)) * d)));
        return new int[]{w, h};
    }

    private static void applyCutoutMode(WindowManager.LayoutParams p) {
        if (Build.VERSION.SDK_INT >= 30) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    private static float maxAllowedAlpha(Context c) {
        float maxOp = 0.8f;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                InputManager im = (InputManager) c.getSystemService(Context.INPUT_SERVICE);
                if (im != null) maxOp = im.getMaximumObscuringOpacityForTouch();
            } catch (Exception ignored) {
            }
        }
        return clamp(maxOp - 0.01f, 0f, 1f);
    }

    private void scheduleFrameIfNeeded() {
        if (frameScheduled || visualView == null) return;
        frameScheduled = true;
        choreographer.postFrameCallback(frameCallback);
    }

    private void stopFrames() {
        if (!frameScheduled) return;
        frameScheduled = false;
        choreographer.removeFrameCallback(frameCallback);
    }

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            if (inst != DesktopLyricsOverlay.this || visualView == null) return;
            Config cfg = ensureConfig(service);
            if (shouldHardHide(cfg)) {
                removeAllWindows();
                return;
            }
            long nowMs = SystemClock.elapsedRealtime();
            float dt = lastFrameMs == 0L ? 0.016f : clamp((nowMs - lastFrameMs) / 1000f, 0.001f, 0.05f);
            lastFrameMs = nowMs;

            boolean reduced = !ValueAnimator.areAnimatorsEnabled();
            boolean stageGlow = !cfg.precise && cfg.glow && !reduced;
            if (stageGlow) {
                boolean freshAudio = (nowMs - sLastAudioAtMs) < 900L;
                glowEngine.advance(dt, sPlaying, freshAudio, nowMs);
            } else {
                glowEngine.reset();
                glowEngine.active = sPlaying && !cfg.precise && cfg.glow ? 0.55f : 0f;
            }

            visualView.recordFrameTimestamp(frameTimeNanos);
            visualView.stepAnimations(dt, nowMs, reduced);
            updateTouchBounds();

            boolean active = sPlaying || visualView.hasActiveTransitions()
                    || glowEngine.loudness > 0.008f || glowEngine.beat > 0.008f;
            if (active) {
                scheduleFrameIfNeeded();
            } else {
                lastFrameMs = 0L;
            }
        }
    };

    private static long currentDisplayPosMs(long nowMs) {
        if (!sPlaying) return sAnchorPosMs;
        long elapsed = Math.max(0L, nowMs - sAnchorElapsedMs);
        long next = sAnchorPosMs + Math.round(elapsed * sRate);
        if (sDurationMs > 0L) next = Math.min(next, sDurationMs);
        return Math.max(0L, next);
    }

    private final class IslandTouchHandler implements View.OnTouchListener {
        private final float d = service.getResources().getDisplayMetrics().density;
        private final int touchSlop = ViewConfiguration.get(service).getScaledTouchSlop();
        private final float swipeThreshold = 32f * d;
        private final float expandThreshold = 20f * d;

        private float downRawX, downRawY;
        private int downStartY;
        private long downTimeMs;
        private boolean dragging;
        private boolean downOnCover;
        private boolean longPressPosted;

        private final Runnable longPressRunnable = () -> {
            if (visualView != null && !visualView.collapsed) {
                dragging = true;
                if (touchView != null) touchView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
        };

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            if (visualView == null || visualParams == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    downStartY = visualParams.y;
                    downTimeMs = SystemClock.uptimeMillis();
                    dragging = false;
                    downOnCover = !visualView.collapsed
                            && visualView.isScreenPointOnCover(e.getRawX(), e.getRawY(), visualParams.x, visualParams.y);
                    longPressPosted = true;
                    v.postDelayed(longPressRunnable, 340L);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        if (longPressPosted) {
                            v.removeCallbacks(longPressRunnable);
                            longPressPosted = false;
                        }
                    }
                    if (dragging) {
                        int[] disp = displaySize();
                        int maxY = Math.max(0, disp[1] - visualParams.height);
                        int nextY = Math.max(0, Math.min(maxY, downStartY + Math.round(dy)));
                        if (visualParams.y != nextY) {
                            visualParams.y = nextY;
                            try { wm.updateViewLayout(visualView, visualParams); } catch (RuntimeException ignored) {}
                            updateTouchBounds();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (longPressPosted) {
                        v.removeCallbacks(longPressRunnable);
                        longPressPosted = false;
                    }
                    if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        dragging = false;
                        return true;
                    }
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    long dur = SystemClock.uptimeMillis() - downTimeMs;
                    if (dragging) {
                        dragging = false;
                        Config cfg = ensureConfig(service);
                        cfg.hasVerticalRatio = false;
                        persistConfig(service, cfg);
                        prefs(service).edit().putInt(KEY_Y_PX, visualParams.y).apply();
                        return true;
                    }
                    if (visualView.collapsed) {
                        if (dy > expandThreshold || (Math.abs(dx) < touchSlop && Math.abs(dy) < touchSlop)) {
                            visualView.setCollapsed(false);
                            scheduleFrameIfNeeded();
                        }
                        return true;
                    }
                    float ax = Math.abs(dx), ay = Math.abs(dy);
                    if (ax >= swipeThreshold && ax > ay * 1.25f) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        PlaybackService.dispatchMediaAction(dx < 0 ? "next" : "prev");
                    } else if (dy <= -swipeThreshold && ay > ax * 1.25f) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        visualView.setCollapsed(true);
                        scheduleFrameIfNeeded();
                    } else if (ax < touchSlop && ay < touchSlop && dur < 360L) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        if (downOnCover) {
                            PlaybackService.dispatchMediaAction("toggle");
                        } else {
                            visualView.toggleFpsMode();
                            scheduleFrameIfNeeded();
                        }
                    }
                    return true;
                }
            }
            return false;
        }
    }

    /** Lightweight native glow rhythm engine fed by WebAudio telemetry (with soft fallback). */
    private static final class GlowRhythmEngine {
        final float[] bands = new float[BAND_COUNT];
        final float[] polarX = new float[POLAR_POINTS];
        final float[] polarY = new float[POLAR_POINTS];
        final float[] waveProgress = new float[2];
        final float[] waveStrength = new float[2];
        float loudness, beat, vocal, high, active, orbitPhase, ringPhase;
        private float avgBeat, waveCooldown;

        void reset() {
            loudness = beat = vocal = high = active = 0f;
            avgBeat = waveCooldown = 0f;
            for (int i = 0; i < BAND_COUNT; i++) bands[i] = 0f;
            waveProgress[0] = waveProgress[1] = 0f;
            waveStrength[0] = waveStrength[1] = 0f;
        }

        void advance(float dt, boolean playing, boolean freshAudio, long nowMs) {
            float tEnergy, tBeat, tVocal, tHigh;
            if (playing && freshAudio) {
                tEnergy = sAudioEnergy;
                tBeat = sAudioBeat;
                tVocal = sAudioVocal;
                tHigh = sAudioHigh;
                for (int i = 0; i < BAND_COUNT; i++) {
                    bands[i] += (sAudioBands[i] - bands[i]) * Math.min(1f, dt * 18f);
                }
            } else if (playing) {
                // Soft musical breathing fallback when WebView throttles background timers
                float t = nowMs / 1000f;
                float b = (float) (0.5 + 0.5 * Math.sin(t * 2.1));
                tEnergy = 0.28f + 0.20f * b;
                tBeat = Math.max(0f, (float) Math.sin(t * 4.2)) * 0.42f;
                tVocal = 0.25f + 0.15f * (float) Math.sin(t * 1.3);
                tHigh = 0.20f + 0.15f * (float) Math.cos(t * 2.8);
                for (int i = 0; i < BAND_COUNT; i++) {
                    float target = 0.18f + 0.28f * (float) (0.5 + 0.5 * Math.sin(t * (2.2 + i * 0.35) + i));
                    bands[i] += (target - bands[i]) * Math.min(1f, dt * 8f);
                }
            } else {
                tEnergy = tBeat = tVocal = tHigh = 0f;
                for (int i = 0; i < BAND_COUNT; i++) bands[i] *= Math.max(0f, 1f - dt * 6f);
            }

            loudness += (tEnergy - loudness) * Math.min(1f, dt * (tEnergy > loudness ? 20f : 7f));
            beat += (tBeat - beat) * Math.min(1f, dt * (tBeat > beat ? 26f : 9f));
            vocal += (tVocal - vocal) * Math.min(1f, dt * (tVocal > vocal ? 18f : 7f));
            high += (tHigh - high) * Math.min(1f, dt * (tHigh > high ? 20f : 7f));

            float targetAct = playing ? 1f : 0f;
            active += (targetAct - active) * Math.min(1f, dt * (playing ? 6f : 2.6f));
            if (playing) {
                orbitPhase = (orbitPhase + dt * 0.08f * (0.65f + loudness * 0.7f)) % 1f;
                ringPhase = (ringPhase + dt * 0.045f * (1f + beat * 0.9f)) % 1f;
            }

            float surge = Math.max(0f, tBeat - avgBeat * 0.95f);
            avgBeat += (tBeat - avgBeat) * Math.min(1f, dt * 4f);
            waveCooldown = Math.max(0f, waveCooldown - dt);
            if (playing && waveCooldown <= 0f && surge > 0.22f && tEnergy > 0.12f) {
                int slot = waveProgress[0] <= 0f ? 0 : (waveProgress[1] <= 0f ? 1 : (waveProgress[0] > waveProgress[1] ? 0 : 1));
                waveProgress[slot] = 0.001f;
                waveStrength[slot] = clamp(0.45f + surge * 1.1f, 0.35f, 1f);
                waveCooldown = 0.26f;
            }
            for (int i = 0; i < 2; i++) {
                if (waveProgress[i] > 0f) {
                    waveProgress[i] += dt * 1.4f;
                    if (waveProgress[i] >= 1f) waveProgress[i] = 0f;
                }
            }
        }

        float fillPolar(float fx, float fy, float minDim, float amp) {
            float base = 0.30f + (loudness * 0.09f + beat * 0.12f) * amp;
            double spin = ringPhase * Math.PI * 2.0;
            float maxR = 0f;
            for (int i = 0; i < POLAR_POINTS; i++) {
                int bin = (i / 2) % 12;
                int band = bin < 6 ? bin * 2 : (11 - bin) * 2 + 1;
                float r = minDim * (base + amp * (bands[band] * (0.16f + beat * 0.08f) + vocal * 0.10f * (float) Math.max(0.0, Math.cos(i * Math.PI * 6.0 / POLAR_POINTS))));
                if (r > maxR) maxR = r;
                double theta = (i + 4) * Math.PI * 2.0 / POLAR_POINTS + spin;
                polarX[i] = fx + (float) Math.cos(theta) * r;
                polarY[i] = fy + (float) Math.sin(theta) * r;
            }
            return maxR;
        }
    }

    private final class DynamicIslandView extends View {
        private final float d = getResources().getDisplayMetrics().density;
        private final float sd = getResources().getDisplayMetrics().scaledDensity;
        private final PathInterpolator interp = new PathInterpolator(0.4f, 0f, 0.2f, 1f);

        private Config cfg = new Config();
        private boolean collapsed = false;
        private float collapseProgress = 0f, collapseStart = 0f, collapseTarget = 0f;
        private long collapseStartMs = 0L;
        private boolean showFps = false;

        private final long[] frameTs = new long[128];
        private int frameIdx = 0, frameCnt = 0;

        private float pillW = 180f * d;
        private float pillWVel = 0f;
        private final RectF pillRect = new RectF();
        private float coverCx, coverCy, coverR;

        private Bitmap currBmp, prevBmp;
        private BitmapShader currShader, prevShader;
        private boolean flipping = false;
        private long flipStartMs = 0L;
        private final Matrix shaderMatrix = new Matrix();
        private final Matrix flipMatrix = new Matrix();
        private final Camera camera = new Camera();

        private int palPrimary = 0xFF80DEFF;
        private int palSecondary = 0xFFC5B5FF;
        private long trackShownAt = 0L;

        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint coverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint phCoverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint holePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint artistPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint primaryPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint transPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint fpsPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint poolPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgeFadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloBlitPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path pillPath = new Path();
        private final Path polarPath = new Path();

        private Bitmap haloBmp;
        private String haloKey = "";
        private float haloPad = 0f;

        private String cachedPrimary = "";
        private float cachedPrimaryW = 0f;
        private String cachedTrans = "";
        private float cachedTransW = 0f;
        private float[] wordOffsets = new float[0];
        private float[] wordWidths = new float[0];
        private WordTiming[] cachedWords = new WordTiming[0];

        private float lastShaderH = -1f, lastShaderTop = -1f;

        DynamicIslandView(Context context) {
            super(context);
            setLayerType(LAYER_TYPE_HARDWARE, null);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(0.6f * d);
            shadowPaint.setColor(Color.TRANSPARENT);
            holePaint.setColor(0xFF0A0D12);
            trackPaint.setColor(0x33FFFFFF);
            trackPaint.setStrokeWidth(1.5f * d);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);
            fillPaint.setColor(0xF2FFFFFF);
            fillPaint.setStrokeWidth(1.5f * d);
            fillPaint.setStrokeCap(Paint.Cap.ROUND);
            timePaint.setColor(0xE6FFFFFF);
            timePaint.setTextSize(7.5f * sd);
            timePaint.setTypeface(Typeface.MONOSPACE);
            timePaint.setTextAlign(Paint.Align.CENTER);
            titlePaint.setColor(Color.WHITE);
            titlePaint.setTextSize(11f * sd);
            titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            artistPaint.setColor(0xA6FFFFFF);
            artistPaint.setTextSize(9f * sd);
            primaryPaint.setTypeface(Typeface.DEFAULT_BOLD);
            fpsPaint.setColor(0xF2FFFFFF);
            fpsPaint.setTextSize(13f * sd);
            fpsPaint.setTypeface(Typeface.MONOSPACE);
            fpsPaint.setTextAlign(Paint.Align.CENTER);
            rimPaint.setStyle(Paint.Style.STROKE);
            edgeFadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            applyConfig(cfg);
        }

        void applyConfig(Config next) {
            this.cfg = next;
            primaryPaint.setTextSize(next.fontSize * sd);
            transPaint.setTextSize(Math.max(10f, next.fontSize * 0.72f) * sd);
            cachedPrimary = "";
            haloKey = "";
            invalidate();
        }

        void onSnapshotUpdated() {
            cachedPrimary = "";
            invalidate();
        }

        void onTrackChanged(long shownAtMs) {
            trackShownAt = shownAtMs;
            invalidate();
        }

        void setCoverBitmap(Bitmap bmp, boolean animate) {
            if (bmp == currBmp) return;
            if (animate && currBmp != null && bmp != null) {
                prevBmp = currBmp;
                prevShader = currShader;
                flipStartMs = SystemClock.elapsedRealtime();
                flipping = true;
            } else {
                prevBmp = null;
                prevShader = null;
                flipping = false;
            }
            currBmp = bmp;
            currShader = bmp != null ? new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) : null;
            invalidate();
        }

        void toggleFpsMode() {
            showFps = !showFps;
            invalidate();
        }

        void setCollapsed(boolean want) {
            if (collapsed == want) return;
            collapsed = want;
            collapseStart = collapseProgress;
            collapseTarget = want ? 1f : 0f;
            collapseStartMs = SystemClock.elapsedRealtime();
            invalidate();
        }

        void recordFrameTimestamp(long ns) {
            frameTs[frameIdx] = ns;
            frameIdx = (frameIdx + 1) % frameTs.length;
            if (frameCnt < frameTs.length) frameCnt++;
        }

        private float computeFps(long nowNs) {
            if (frameCnt < 2) return 0f;
            long cutoff = nowNs - 1_000_000_000L;
            int cnt = 0;
            for (int i = 0; i < frameCnt; i++) {
                int idx = (frameIdx - 1 - i + frameTs.length) % frameTs.length;
                if (frameTs[idx] >= cutoff) cnt++; else break;
            }
            return cnt;
        }

        boolean hasActiveTransitions() {
            if (flipping) return true;
            if (Math.abs(collapseProgress - collapseTarget) > 0.002f) return true;
            if (Math.abs(pillWVel) > 0.5f) return true;
            long intro = SystemClock.elapsedRealtime() - trackShownAt;
            if (intro >= 0 && intro <= 2200L) return true;
            return showFps;
        }

        void stepAnimations(float dt, long nowMs, boolean reduced) {
            float k = Math.min(1f, dt * 2.5f);
            palPrimary = blendArgb(palPrimary, sTargetPrimaryColor, k);
            palSecondary = blendArgb(palSecondary, sTargetSecondaryColor, k);

            if (Math.abs(collapseProgress - collapseTarget) > 0.001f) {
                if (reduced) collapseProgress = collapseTarget;
                else {
                    float p = clamp((nowMs - collapseStartMs) / 320f, 0f, 1f);
                    collapseProgress = collapseStart + (collapseTarget - collapseStart) * interp.getInterpolation(p);
                }
            }
            if (flipping && (reduced || nowMs - flipStartMs >= 420L)) {
                flipping = false;
                prevBmp = null;
                prevShader = null;
            }

            ensureMeasureCache();
            float targetW = computeTargetWidth();
            if (reduced) {
                pillW = targetW;
                pillWVel = 0f;
            } else {
                float omega = (float) Math.sqrt(260.0);
                float zeta = 0.95f;
                float acc = -2f * zeta * omega * pillWVel - omega * omega * (pillW - targetW);
                pillWVel += acc * dt;
                pillW = Math.max(60f * d, pillW + pillWVel * dt);
            }
            invalidate();
        }

        private void ensureMeasureCache() {
            String p = sPrimary;
            String t = sTrans;
            WordTiming[] ws = sWords;
            if (p.equals(cachedPrimary) && t.equals(cachedTrans) && ws == cachedWords) return;
            cachedPrimary = p;
            cachedTrans = t;
            cachedWords = ws;
            cachedPrimaryW = p.isEmpty() ? 0f : primaryPaint.measureText(p);
            cachedTransW = t.isEmpty() ? 0f : transPaint.measureText(t);
            haloKey = "";
            if (ws.length > 0 && !p.isEmpty()) {
                wordOffsets = new float[ws.length];
                wordWidths = new float[ws.length];
                float x = 0f;
                for (int i = 0; i < ws.length; i++) {
                    wordOffsets[i] = x;
                    float ww = primaryPaint.measureText(ws[i].text);
                    wordWidths[i] = ww;
                    x += ww;
                }
            } else {
                wordOffsets = new float[0];
                wordWidths = new float[0];
            }
        }

        private float expandedHeight() {
            Paint.FontMetrics pf = primaryPaint.getFontMetrics();
            float pH = pf.descent - pf.ascent;
            boolean hasTrans = cfg.showTranslation && !sTrans.isEmpty() && !showFps;
            Paint.FontMetrics tf = transPaint.getFontMetrics();
            float tH = hasTrans ? (tf.descent - tf.ascent + 2f * d) : 0f;
            float maxH = Math.max(40f * d, getHeight() - 24f * d);
            return Math.min(maxH, Math.max(38f * d, pH + tH + 16f * d));
        }

        private float computeTargetWidth() {
            float maxW = Math.max(140f * d, Math.min(getWidth() - 16f * d, 600f * d));
            float pillH = expandedHeight();
            float coverDiam = Math.max(22f * d, pillH - 8f * d);
            float base = 10f * d + coverDiam + 6f * d + 22f * d + 14f * d;
            float metaW = Math.max(titlePaint.measureText(sTitle), artistPaint.measureText(sArtist));
            float lyricW = showFps ? fpsPaint.measureText("120.0 FPS") + 16f * d
                    : Math.max(cachedPrimaryW, (cfg.showTranslation && !sTrans.isEmpty()) ? cachedTransW : 0f);
            float desired = base + Math.max(86f * d, Math.max(metaW, lyricW));
            return clamp(desired, 136f * d, maxW);
        }

        int[] currentTouchScreenRect(int bufX, int bufY) {
            int minH = Math.round(48f * d);
            if (pillRect.isEmpty()) {
                int ew = Math.max(1, Math.round(computeTargetWidth()));
                int eh = Math.max(minH, Math.round(expandedHeight()));
                return new int[]{bufX + (getWidth() - ew) / 2, bufY + (getHeight() - eh) / 2, ew, eh};
            }
            int th = Math.max(minH, Math.max(1, Math.round(pillRect.height())));
            int tw = Math.max(Math.round(80f * d), Math.round(pillRect.width()));
            return new int[]{
                    Math.round(bufX + pillRect.centerX() - tw / 2f),
                    Math.round(bufY + pillRect.centerY() - th / 2f),
                    tw,
                    th
            };
        }

        boolean isScreenPointOnCover(float rawX, float rawY, int bufX, int bufY) {
            if (coverR <= 0f) return false;
            float lx = rawX - bufX, ly = rawY - bufY;
            float dx = lx - coverCx, dy = ly - coverCy;
            float hr = coverR + 8f * d;
            return dx * dx + dy * dy <= hr * hr;
        }

        private Bitmap ensureHaloBitmap(String text, float blurR) {
            if (text.isEmpty() || !cfg.textGlowEnabled || cfg.textGlowStrength <= 0.01f) return null;
            String key = text + "|" + cfg.fontSize + "|" + cfg.textGlowColor + "|" + cfg.textGlowSpread;
            if (key.equals(haloKey) && haloBmp != null) return haloBmp;
            float pad = Math.max(8f, blurR * 2.2f + 4f * d);
            Paint.FontMetrics fm = primaryPaint.getFontMetrics();
            int bw = Math.max(1, Math.min(4096, (int) (primaryPaint.measureText(text) + pad * 2f)));
            int bh = Math.max(1, Math.min(512, (int) (fm.descent - fm.ascent + pad * 2f)));
            try {
                Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                TextPaint p = new TextPaint(primaryPaint);
                p.setColor(cfg.textGlowColor);
                p.setMaskFilter(new BlurMaskFilter(Math.max(1f, blurR), BlurMaskFilter.Blur.OUTER));
                c.drawText(text, pad, pad - fm.ascent, p);
                if (haloBmp != null) haloBmp.recycle();
                haloBmp = b;
                haloPad = pad;
                haloKey = key;
                return b;
            } catch (OutOfMemoryError | RuntimeException e) {
                return null;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float vw = getWidth(), vh = getHeight();
            if (vw <= 1f || vh <= 1f) return;

            long nowMs = SystemClock.elapsedRealtime();
            long displayPosMs = currentDisplayPosMs(nowMs);
            long lyricPosMs = displayPosMs + cfg.offsetMs;

            float expW = pillW;
            float expH = expandedHeight();
            float cw = 80f * d, ch = 2.5f * d;
            float w = expW + (cw - expW) * collapseProgress;
            float h = expH + (ch - expH) * collapseProgress;
            float left = (vw - w) / 2f;
            float top = (vh - h) / 2f;
            pillRect.set(left, top, left + w, top + h);
            float r = h / 2f;

            pillPath.reset();
            pillPath.addRoundRect(pillRect, r, r, Path.Direction.CW);

            if (collapseProgress < 0.98f) {
                int sa = Math.max(0, Math.min(255, Math.round((1f - collapseProgress) * 90f)));
                shadowPaint.setShadowLayer(Math.max(0.5f, 2f * d * (1f - collapseProgress)), 0f,
                        1.5f * d * (1f - collapseProgress), Color.argb(sa, 0, 0, 0));
                canvas.drawPath(pillPath, shadowPaint);
            }

            if (Math.abs(lastShaderH - h) > 0.5f || Math.abs(lastShaderTop - top) > 0.5f) {
                lastShaderH = h;
                lastShaderTop = top;
                bgPaint.setShader(new LinearGradient(0f, top, 0f, top + h,
                        new int[]{0xFF11141B, 0xFF080B10}, null, Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(0f, top, 0f, top + h,
                        new int[]{0x29FFFFFF, 0x09FFFFFF}, null, Shader.TileMode.CLAMP));
            }

            int outer = canvas.save();
            canvas.clipPath(pillPath);
            canvas.drawRect(pillRect, bgPaint);

            if (!cfg.precise && cfg.glow && collapseProgress < 0.85f && ValueAnimator.areAnimatorsEnabled()) {
                drawGlowRhythm(canvas, pillRect, 1f - collapseProgress);
            }

            float contentAlpha = clamp(1f - collapseProgress / 0.35f, 0f, 1f);
            if (contentAlpha > 0.01f) {
                int lSave = contentAlpha < 0.995f
                        ? canvas.saveLayerAlpha(pillRect, Math.round(contentAlpha * 255))
                        : canvas.save();
                drawContent(canvas, pillRect, nowMs, displayPosMs, lyricPosMs);
                canvas.restoreToCount(lSave);
            }
            canvas.restoreToCount(outer);
            canvas.drawPath(pillPath, borderPaint);
        }

        private void drawGlowRhythm(Canvas canvas, RectF rect, float vis) {
            float strength = clamp(cfg.glowStrength, 0.1f, 1f) * vis;
            float act = clamp(glowEngine.active, 0f, 1f);
            if (strength <= 0.005f || act <= 0.005f) return;

            float cx = rect.centerX(), cy = rect.centerY();
            float w = rect.width(), h = rect.height();
            float minDim = Math.min(w, h);
            float haloA = clamp((0.16f + glowEngine.loudness * 0.24f + glowEngine.beat * 0.14f) * strength * act, 0f, 0.55f);
            drawPool(canvas, palPrimary, rect.left + w * 0.35f, cy, w * 0.52f, h * 1.45f, haloA);

            double ang = glowEngine.orbitPhase * Math.PI * 2.0;
            float orbX = cx + (float) Math.cos(ang) * w * 0.28f;
            float orbY = cy + (float) Math.sin(ang * 1.3) * h * 0.20f;
            float orbA = clamp((0.12f + glowEngine.loudness * 0.20f + glowEngine.vocal * 0.14f) * strength * act, 0f, 0.45f);
            drawPool(canvas, palSecondary, orbX, orbY, w * 0.38f, h * 1.35f, orbA);

            float fx = rect.left + w * 0.46f;
            float maxR = glowEngine.fillPolar(fx, cy, minDim * 1.35f, strength);
            if (maxR > 1f) {
                buildClosedCatmullRom(glowEngine.polarX, glowEngine.polarY, POLAR_POINTS, polarPath);
                float auraA = clamp((0.14f + glowEngine.beat * 0.20f + glowEngine.vocal * 0.10f) * strength * act, 0f, 0.42f);
                if (auraA > 0.004f) {
                    auraPaint.setShader(new RadialGradient(fx, cy, maxR,
                            new int[]{withAlpha(palPrimary, auraA), withAlpha(palSecondary, auraA * 0.48f), 0},
                            new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
                    canvas.drawPath(polarPath, auraPaint);
                }
                float rimA = clamp((0.10f + glowEngine.beat * 0.18f + glowEngine.high * 0.10f) * strength * act, 0f, 0.34f);
                if (rimA > 0.004f) {
                    rimPaint.setStrokeWidth(Math.max(1f, minDim * 0.024f));
                    rimPaint.setColor(withAlpha(palSecondary, rimA));
                    canvas.drawPath(polarPath, rimPaint);
                }
            }
            for (int i = 0; i < 2; i++) {
                float raw = glowEngine.waveProgress[i];
                if (raw <= 0f) continue;
                float eased = 1f - (1f - raw) * (1f - raw);
                float fade = clamp(raw / 0.18f, 0f, 1f) * (1f - raw) * (1f - raw);
                float wa = clamp(fade * glowEngine.waveStrength[i] * 0.32f * strength * act, 0f, 0.42f);
                if (wa <= 0.004f) continue;
                int wc = blendArgb(palPrimary, palSecondary, i * 0.5f);
                drawPool(canvas, wc, cx, cy, w * (0.28f + eased * 0.30f), h * (0.95f + eased * 0.70f), wa);
            }
        }

        private void drawPool(Canvas c, int color, float x, float y, float rx, float ry, float a) {
            if (a <= 0.004f) return;
            poolPaint.setShader(new RadialGradient(0f, 0f, 1f,
                    new int[]{withAlpha(color, a), withAlpha(color, a * 0.50f), 0},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.save();
            c.translate(x, y);
            c.scale(Math.max(1f, rx), Math.max(1f, ry));
            c.drawCircle(0f, 0f, 1f, poolPaint);
            c.restore();
        }

        private void drawContent(Canvas canvas, RectF rect, long nowMs, long displayPosMs, long lyricPosMs) {
            float h = rect.height();
            float padStart = 5f * d;
            float coverDiam = Math.max(22f * d, h - 8f * d);
            coverR = coverDiam / 2f;
            coverCx = rect.left + padStart + coverR;
            coverCy = rect.centerY();
            drawCoverDisc(canvas, coverCx, coverCy, coverR, nowMs, displayPosMs);

            boolean hasLyrics = sHasLyrics && !sPrimary.isEmpty();
            float introReveal;
            if (showFps) introReveal = 1f;
            else if (!hasLyrics) introReveal = 0f;
            else {
                long elapsed = Math.max(0L, nowMs - trackShownAt);
                introReveal = elapsed <= 1200L ? 0f : interp.getInterpolation(clamp((elapsed - 1200f) / 900f, 0f, 1f));
            }

            float contentStart = rect.left + padStart + coverDiam + 6f * d;
            float rightLimit = rect.right - 14f * d;
            float divW = 18f * d * introReveal;
            float divA = clamp(introReveal / 0.25f, 0f, 1f);
            if (divW > 0.5f && divA > 0.01f && !showFps) {
                int save = canvas.saveLayerAlpha(contentStart, rect.top, contentStart + 20f * d, rect.bottom, Math.round(divA * 255));
                float barX = contentStart + 2f * d;
                float barH = Math.min(22f * d, h - 10f * d);
                float barTop = rect.centerY() - barH / 2f;
                float prog = sDurationMs > 0L ? clamp((float) displayPosMs / sDurationMs, 0f, 1f) : 0f;
                canvas.drawLine(barX, barTop, barX, barTop + barH, trackPaint);
                if (prog > 0f) canvas.drawLine(barX, barTop + barH * (1f - prog), barX, barTop + barH, fillPaint);
                String tLbl = formatMinSec(displayPosMs);
                canvas.save();
                canvas.translate(contentStart + 10f * d, rect.centerY());
                canvas.rotate(-90f);
                Paint.FontMetrics tfm = timePaint.getFontMetrics();
                canvas.drawText(tLbl, 0f, -(tfm.ascent + tfm.descent) / 2f, timePaint);
                canvas.restore();
                canvas.restoreToCount(save);
            }

            float textLeft = showFps ? contentStart : contentStart + divW + 4f * d * introReveal;
            float textW = Math.max(24f * d, rightLimit - textLeft);

            if (showFps) {
                String lbl = String.format("%.1f FPS", computeFps(System.nanoTime()));
                Paint.FontMetrics fm = fpsPaint.getFontMetrics();
                canvas.drawText(lbl, textLeft + textW / 2f, rect.centerY() - (fm.ascent + fm.descent) / 2f, fpsPaint);
                return;
            }

            float metaA = clamp(1f - introReveal / 0.55f, 0f, 1f);
            if (metaA > 0.01f) {
                Paint.FontMetrics tf = titlePaint.getFontMetrics();
                Paint.FontMetrics af = artistPaint.getFontMetrics();
                float tH = tf.descent - tf.ascent;
                float aH = af.descent - af.ascent;
                float topY = rect.centerY() - (tH + aH + d) / 2f;
                titlePaint.setColor(withAlpha(Color.WHITE, metaA));
                artistPaint.setColor(withAlpha(Color.WHITE, metaA * 0.65f));
                drawMarquee(canvas, sTitle, textLeft, textW, topY - tf.ascent, titlePaint, nowMs, trackShownAt);
                drawMarquee(canvas, sArtist, textLeft, textW, topY + tH + d - af.ascent, artistPaint, nowMs, trackShownAt);
            }

            float lyricA = clamp((introReveal - 0.28f) / 0.37f, 0f, 1f);
            if (lyricA > 0.01f && hasLyrics) {
                boolean hasTrans = cfg.showTranslation && !sTrans.isEmpty();
                Paint.FontMetrics pf = primaryPaint.getFontMetrics();
                Paint.FontMetrics tf = transPaint.getFontMetrics();
                float pH = pf.descent - pf.ascent;
                float tH = hasTrans ? (tf.descent - tf.ascent + 2f * d) : 0f;
                float topY = rect.centerY() - (pH + tH) / 2f;
                drawPrimaryLine(canvas, textLeft, textW, rect.top, rect.bottom, topY - pf.ascent, lyricA, nowMs, lyricPosMs);
                if (hasTrans) {
                    transPaint.setColor(withAlpha(cfg.textColor, 0.75f * lyricA));
                    drawMarquee(canvas, sTrans, textLeft, textW, topY + pH + 2f * d - tf.ascent, transPaint, nowMs, sTransChangedAtMs);
                }
            }
        }

        private void drawCoverDisc(Canvas c, float cx, float cy, float r, long nowMs, long posMs) {
            float spin = (posMs % 20000L) / 20000f * 360f;
            BitmapShader shader = currShader;
            Bitmap bmp = currBmp;
            float flipAngle = 0f, arcY = 0f;
            if (flipping) {
                float p = clamp((nowMs - flipStartMs) / 420f, 0f, 1f);
                float e = interp.getInterpolation(p);
                float ang = e * 180f;
                arcY = -4f * e * (1f - e) * 10f * d;
                if (p < 0.5f) { shader = prevShader; bmp = prevBmp; flipAngle = ang; }
                else { shader = currShader; bmp = currBmp; flipAngle = ang - 180f; }
            }
            c.save();
            c.translate(cx, cy + arcY);
            if (flipping) {
                camera.save();
                camera.setLocation(0f, 0f, -8f);
                camera.rotateY(flipAngle);
                camera.getMatrix(flipMatrix);
                camera.restore();
                c.concat(flipMatrix);
            }
            c.rotate(spin);
            if (shader != null && bmp != null) {
                float bw = Math.max(1, bmp.getWidth()), bh = Math.max(1, bmp.getHeight());
                float sc = Math.max(r * 2f / bw, r * 2f / bh);
                shaderMatrix.reset();
                shaderMatrix.setTranslate(-bw / 2f, -bh / 2f);
                shaderMatrix.postScale(sc, sc);
                shader.setLocalMatrix(shaderMatrix);
                coverPaint.setShader(shader);
                c.drawCircle(0f, 0f, r, coverPaint);
            } else {
                phCoverPaint.setShader(new LinearGradient(-r, -r, r, r,
                        new int[]{palPrimary, palSecondary, 0xFF282C38}, null, Shader.TileMode.CLAMP));
                c.drawCircle(0f, 0f, r, phCoverPaint);
            }
            c.drawCircle(0f, 0f, r * 0.14f, holePaint);
            c.restore();
        }

        private float marqueeOffset(float tw, float vw, long nowMs, long startAt) {
            float overflow = tw - vw;
            if (overflow <= 1f) return 0f;
            float speed = 24f * d;
            long pan = Math.max(400L, (long) (overflow / speed * 1000f));
            long cycle = 900L + pan + 1300L + pan + 400L;
            long t = Math.max(0L, nowMs - startAt) % cycle;
            if (t < 900L) return 0f;
            if (t < 900L + pan) return overflow * ((t - 900L) / (float) pan);
            if (t < 2200L + pan) return overflow;
            if (t < 2200L + 2 * pan) return overflow * (1f - (t - 2200L - pan) / (float) pan);
            return 0f;
        }

        private void drawMarquee(Canvas c, String text, float l, float vw, float baseline, TextPaint p, long nowMs, long startAt) {
            if (text == null || text.isEmpty()) return;
            float w = p.measureText(text);
            if (w <= vw) { c.drawText(text, l, baseline, p); return; }
            float off = marqueeOffset(w, vw, nowMs, startAt);
            Paint.FontMetrics fm = p.getFontMetrics();
            float lt = baseline + fm.ascent - 2f * d, lb = baseline + fm.descent + 2f * d;
            int save = c.saveLayer(l, lt, l + vw, lb, null);
            c.clipRect(l, lt, l + vw, lb);
            c.drawText(text, l - off, baseline, p);
            applyEdgeFade(c, l, lt, l + vw, lb, Math.min(14f * d, vw * 0.2f), off > 1f, off < w - vw - 1f);
            c.restoreToCount(save);
        }

        private void applyEdgeFade(Canvas c, float l, float t, float r, float b, float fadeW, boolean fl, boolean fr) {
            if (fadeW <= 0.5f || (!fl && !fr)) return;
            float f = clamp(fadeW / Math.max(1f, r - l), 0f, 0.45f);
            edgeFadePaint.setShader(new LinearGradient(l, 0f, r, 0f,
                    new int[]{fl ? 0 : Color.BLACK, Color.BLACK, Color.BLACK, fr ? 0 : Color.BLACK},
                    new float[]{0f, f, 1f - f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(l, t, r, b, edgeFadePaint);
        }

        private void drawPrimaryLine(Canvas c, float l, float vw, float clipTop, float clipBottom,
                                     float baseline, float alpha, long nowMs, long lyricPosMs) {
            boolean stage = !cfg.precise;
            float unsungA = stage ? 0.35f : 0.55f;
            float effGlow = stage ? 1f : 0.5f;
            float off = marqueeOffset(cachedPrimaryW, vw, nowMs, sLineChangedAtMs);
            boolean overflow = cachedPrimaryW > vw + 1f;
            float dx = l - off;

            int save = overflow ? c.saveLayer(l, clipTop, l + vw, clipBottom, null) : c.save();
            if (overflow) c.clipRect(l, clipTop, l + vw, clipBottom);

            if (cfg.textGlowEnabled && cfg.textGlowStrength > 0.01f) {
                float spread = 0.5f + (cfg.textGlowSpread - 0.5f) * 0.2f;
                Bitmap halo = ensureHaloBitmap(sPrimary, 6f * d * spread);
                if (halo != null) {
                    Paint.FontMetrics fm = primaryPaint.getFontMetrics();
                    haloBlitPaint.setAlpha(Math.round(clamp(cfg.textGlowStrength * effGlow * 0.72f * alpha, 0f, 1f) * 255));
                    c.drawBitmap(halo, dx - haloPad, baseline + fm.ascent - haloPad, haloBlitPaint);
                }
            }

            if (cachedWords.length > 0) {
                float liftMax = stage && ValueAnimator.areAnimatorsEnabled() ? 2f * d : 0f;
                for (int i = 0; i < cachedWords.length; i++) {
                    WordTiming wt = cachedWords[i];
                    float wx = dx + wordOffsets[i];
                    float ww = wordWidths[i];
                    if (wx + ww < l - 4f || wx > l + vw + 4f) continue;
                    float lift = 0f;
                    if (liftMax > 0f && lyricPosMs >= wt.start) {
                        long holdEnd = Math.max(wt.end, wt.start + 160L);
                        if (lyricPosMs < wt.start + 160L) lift = -liftMax * smoothstep((lyricPosMs - wt.start) / 160f);
                        else if (lyricPosMs <= holdEnd) lift = -liftMax;
                        else if (lyricPosMs < holdEnd + 240L) lift = -liftMax * (1f - smoothstep((lyricPosMs - holdEnd) / 240f));
                    }
                    float wy = baseline + lift;
                    if (lyricPosMs >= wt.end) {
                        primaryPaint.setColor(withAlpha(cfg.textColor, alpha));
                        c.drawText(wt.text, wx, wy, primaryPaint);
                    } else if (lyricPosMs <= wt.start) {
                        primaryPaint.setColor(withAlpha(cfg.textColor, unsungA * alpha));
                        c.drawText(wt.text, wx, wy, primaryPaint);
                    } else {
                        float prog = clamp((float) (lyricPosMs - wt.start) / Math.max(1L, wt.end - wt.start), 0f, 1f);
                        primaryPaint.setColor(withAlpha(cfg.textColor, unsungA * alpha));
                        c.drawText(wt.text, wx, wy, primaryPaint);
                        c.save();
                        c.clipRect(wx, clipTop, wx + ww * prog, clipBottom);
                        primaryPaint.setColor(withAlpha(cfg.textColor, alpha));
                        c.drawText(wt.text, wx, wy, primaryPaint);
                        c.restore();
                    }
                }
            } else {
                primaryPaint.setColor(withAlpha(cfg.textColor, alpha));
                c.drawText(sPrimary, dx, baseline, primaryPaint);
            }

            if (overflow) {
                applyEdgeFade(c, l, clipTop, l + vw, clipBottom, Math.min(14f * d, vw * 0.2f), off > 1f, off < cachedPrimaryW - vw - 1f);
            }
            c.restoreToCount(save);
        }
    }

    private static void buildClosedCatmullRom(float[] xs, float[] ys, int n, Path out) {
        out.reset();
        if (n < 3) return;
        out.moveTo(xs[0], ys[0]);
        for (int i = 0; i < n; i++) {
            int p0 = (i - 1 + n) % n, p1 = i, p2 = (i + 1) % n, p3 = (i + 2) % n;
            out.cubicTo(
                    xs[p1] + (xs[p2] - xs[p0]) / 6f, ys[p1] + (ys[p2] - ys[p0]) / 6f,
                    xs[p2] - (xs[p3] - xs[p1]) / 6f, ys[p2] - (ys[p3] - ys[p1]) / 6f,
                    xs[p2], ys[p2]);
        }
        out.close();
    }

    private static String normalizeSingleLine(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            sb.append((ch == '\n' || ch == '\r' || ch == '\u2028' || ch == '\u2029' || ch == '\t') ? ' ' : ch);
        }
        return WS_COLLAPSE.matcher(sb.toString()).replaceAll(" ").trim();
    }

    private static boolean isPlaceholder(String t) {
        if (t == null || t.isEmpty() || "//".equals(t)) return true;
        if (t.contains("纯音乐,请欣赏") || t.contains("纯音乐，请欣赏")) return true;
        return PLACEHOLDER_RE.matcher(t).matches();
    }

    private static String formatMinSec(long ms) {
        long sec = Math.max(0L, ms / 1000L);
        long m = sec / 60L, s = sec % 60L;
        return s < 10 ? (m + ":0" + s) : (m + ":" + s);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float smoothstep(float x) {
        float t = clamp(x, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static int withAlpha(int color, float alpha) {
        return (color & 0x00FFFFFF) | (Math.round(clamp(alpha, 0f, 1f) * 255) << 24);
    }

    private static int blendArgb(int a, int b, float t) {
        t = clamp(t, 0f, 1f);
        int aa = (a >>> 24) & 255, ar = (a >>> 16) & 255, ag = (a >>> 8) & 255, ab = a & 255;
        int ba = (b >>> 24) & 255, br = (b >>> 16) & 255, bg = (b >>> 8) & 255, bb = b & 255;
        return ((aa + Math.round((ba - aa) * t)) << 24)
                | ((ar + Math.round((br - ar) * t)) << 16)
                | ((ag + Math.round((bg - ag) * t)) << 8)
                | (ab + Math.round((bb - ab) * t));
    }

    private static int parseHexColor(String hex, int fallback) {
        if (hex == null || hex.isEmpty()) return fallback;
        try {
            return Color.parseColor(hex.startsWith("#") ? hex : "#" + hex);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static String formatHexColor(int argb) {
        return String.format("#%08X", argb);
    }
}

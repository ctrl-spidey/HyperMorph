package dev.spider.hypermorph.fx;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import dev.spider.hypermorph.fx.xp.XC_MethodHook;
import dev.spider.hypermorph.fx.xp.XposedBridge;
import dev.spider.hypermorph.fx.xp.XposedHelpers;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Smart Dark App Icons engine for HyperOS 3 Java launcher (com.miui.home).
 * - Handles adaptive icons, flat/legacy icons, AND nested inner plates (e.g. white circles /
 *   red pills sitting inside a transparent foreground layer like Gallery, Maps, PW, YouTube,
 *   YT Music, App Freezing).
 * - Keeps yellow brand plates crisp neutral charcoal instead of muddy olive-brown.
 * - Detects outlined white glyphs on solid brand plates (e.g. Snapchat) cleanly.
 * - Optional live-icon theming (Clock, Calendar, Weather) keeps real-time animations alive
 *   without inverting already-dark clock dials.
 */
public final class DarkIcons {
    private static final String TAG = "HyperMorph.DarkIcons";
    private static final int PLATE_TOP_R = 45, PLATE_TOP_G = 46, PLATE_TOP_B = 48;
    private static final int PLATE_BOT_R = 21, PLATE_BOT_G = 22, PLATE_BOT_B = 24;
    private static final int NEUTRAL_TOP_R = 36, NEUTRAL_TOP_G = 37, NEUTRAL_TOP_B = 41; // #242529
    private static final int NEUTRAL_BOT_R = 19, NEUTRAL_BOT_G = 20, NEUTRAL_BOT_B = 23; // #131417
    private static final int CACHE_BYTES = 8 * 1024 * 1024;
    private static final ThreadLocal<Boolean> BUSY = new ThreadLocal<>();
    private static final Map<String, Bitmap> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static int usedBytes;
    private static DarkLayers layers;

    // A single spare ARGB buffer can be reused across loader threads without blocking
    // a simultaneous icon request. The live drawables never retain this array.
    private static final AtomicReference<int[]> spare = new AtomicReference<>();

    static int[] takeBuffer(int count) {
        int[] pixels = spare.getAndSet(null);
        return pixels != null && pixels.length >= count ? pixels : new int[count];
    }

    static void releaseBuffer(int[] pixels) {
        spare.compareAndSet(null, pixels);
    }

    static void clearCache() {
        synchronized (CACHE) { CACHE.clear(); usedBytes = 0; }
        spare.set(null);
    }

    static Bitmap cached(String id) {
        if (id == null) return null;
        synchronized (CACHE) {
            Bitmap result = CACHE.get(id);
            return result == null || result.isRecycled() ? null : result;
        }
    }

    static void cache(String id, Bitmap image) {
        if (id == null) return;
        synchronized (CACHE) {
            Bitmap old = CACHE.put(id, image);
            usedBytes += image.getAllocationByteCount();
            if (old != null) usedBytes -= old.getAllocationByteCount();
            if (usedBytes > CACHE_BYTES) {
                var entries = CACHE.values().iterator();
                do {
                    usedBytes -= entries.next().getAllocationByteCount();
                    entries.remove(); // Home may still draw an evicted image.
                } while (usedBytes > CACHE_BYTES);
            }
        }
    }

    private static boolean themeLive;
    private static Method mIsFancy;
    private static ColorMatrixColorFilter lightLiveFilter;
    private static ColorMatrixColorFilter darkLiveFilter;
    private static boolean warned;

    private DarkIcons() {}

    static void prepare(ClassLoader cl, boolean liveIcons) {
        themeLive = liveIcons;
        clearCache();
        layers = null;
        try {
            Class<?> maml = XposedHelpers.findClassIfExists("com.miui.launcher.utils.MamlUtils", cl);
            if (maml != null) mIsFancy = findMethod(maml, "isFancyDrawable", Drawable.class);
            Class<?> layerCls = XposedHelpers.findClassIfExists(
                "com.miui.home.launcher.graphics.drawable.LayerAdaptiveIconDrawable", cl);
            if (layerCls != null) {
                layers = new DarkLayers(layerCls);
                if (liveIcons) layers.enableCalendar();
            }
        } catch (ReflectiveOperationException | RuntimeException t) {
            android.util.Log.w(TAG, "Native layers unavailable", t);
        }
    }

    static void install(Context ctx, ClassLoader cl, boolean liveIcons) {
        prepare(cl, liveIcons);

        Class<?> provider = XposedHelpers.findClass("com.miui.home.launcher.IconProvider", cl);
        XposedBridge.hookAllMethods(provider, "getActivityIcon", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.hasThrowable() || !(p.getResult() instanceof Drawable d)) return;
                if (Boolean.TRUE.equals(BUSY.get())) return;
                BUSY.set(Boolean.TRUE);
                try {
                    LauncherActivityInfo info = p.args.length > 0 && p.args[0] instanceof LauncherActivityInfo a ? a : null;
                    Drawable out = transform(ctx, info, null, d);
                    if (out != null && out != d) p.setResult(out);
                } catch (Throwable t) {
                    if (!warned) { warned = true; android.util.Log.w(TAG, "getActivityIcon", t); }
                } finally {
                    BUSY.set(Boolean.FALSE);
                }
            }
        });

        XposedBridge.hookAllMethods(provider, "getRawIcon", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.hasThrowable() || !(p.getResult() instanceof Drawable d)) return;
                if (Boolean.TRUE.equals(BUSY.get())) return;
                BUSY.set(Boolean.TRUE);
                try {
                    String key = p.args.length > 0 && p.args[0] instanceof String s ? "raw:" + s : null;
                    Drawable out = transform(ctx, null, key, d);
                    if (out != null && out != d) p.setResult(out);
                } catch (Throwable t) {
                    if (!warned) { warned = true; android.util.Log.w(TAG, "getRawIcon", t); }
                } finally {
                    BUSY.set(Boolean.FALSE);
                }
            }
        });

        android.util.Log.i(TAG, "Dark icons (layers=" + (layers != null) + ", live=" + liveIcons + ")");
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... args) {
        try {
            Method m = cls.getDeclaredMethod(name, args);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isLiveIcon(Drawable d) {
        if (d == null || d instanceof BitmapDrawable || d instanceof android.graphics.drawable.ColorDrawable) return false;
        String name = d.getClass().getSimpleName();
        if (name.contains("Fancy") || name.contains("Animating") || name.contains("Maml") || name.contains("Live")) {
            return true;
        }
        if (mIsFancy != null) {
            try { if (Boolean.TRUE.equals(mIsFancy.invoke(null, d))) return true; }
            catch (Throwable ignored) {}
        }
        if (d instanceof AdaptiveIconDrawable ad) {
            return isLiveIcon(ad.getBackground()) || isLiveIcon(ad.getForeground());
        }
        if (d instanceof LayerDrawable ld) {
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                if (isLiveIcon(ld.getDrawable(i))) return true;
            }
        }
        return d instanceof android.graphics.drawable.Animatable;
    }

    static Drawable transform(Context ctx, LauncherActivityInfo info, String key, Drawable d) {
        ComponentName name = info == null ? null : info.getComponentName();
        boolean live = isLiveIcon(d);
        if (live && !themeLive) return d;
        int size = Math.min(targetSize(d), Math.max(128, Math.round(80 * ctx.getResources().getDisplayMetrics().density)));
        if (name != null) {
            key = info.getApplicationInfo().uid + ":" + name.flattenToShortString()
                    + ":" + info.getApplicationInfo().sourceDir;
        }
        if (key != null) {
            key += ":" + size + ":" + ctx.getResources().getConfiguration().uiMode;
            if (d instanceof BitmapDrawable b) key += ":" + b.getBitmap().getGenerationId();
        }
        if (d instanceof AdaptiveIconDrawable ad && name != null && layers != null) {
            try {
                Drawable themed = layers.compose(ctx.getResources(), name, ad, key, size, live);
                if (themed != null) return themed;
            } catch (ReflectiveOperationException | RuntimeException t) {
                if (!warned) { warned = true; android.util.Log.w(TAG, "Native icon composition", t); }
            }
        }
        // Never flatten another profile's badge, even if this Home build lacks native layers.
        if (info != null && !info.getUser().equals(android.os.Process.myUserHandle())) return d;
        if (live) {
            int style = sampleLiveStyle(d);
            if (style == 1) {
                // Bright card + bright center (e.g. Calendar): invert luminance preserving hue.
                Drawable icon = d.mutate();
                icon.setColorFilter(getLightLiveFilter());
                return icon;
            }
            if (style == 2 && d instanceof AdaptiveIconDrawable ad && ad.getBackground() != null) {
                // Bright border + dark dial center (e.g. Clock): darken background ring ONLY.
                ad.mutate();
                ad.getBackground().mutate().setColorFilter(getLightLiveFilter());
                return ad;
            }
            Drawable icon = d.mutate();
            icon.setColorFilter(getDarkLiveFilter());
            return icon;
        }
        Bitmap cached = cached(key);
        if (cached != null) return new BitmapDrawable(ctx.getResources(), cached);
        Bitmap out = convertDrawable(d, size);
        cache(key, out);
        return new BitmapDrawable(ctx.getResources(), out);
    }

    private static int targetSize(Drawable d) {
        int max = Math.max(d.getIntrinsicWidth(), d.getIntrinsicHeight());
        if (max <= 0) return 192;
        return Math.max(128, Math.min(224, max));
    }

    /** 0 = dark/colored live icon, 1 = bright full-card live icon (Calendar), 2 = bright ring + dark dial (Clock). */
    private static int sampleLiveStyle(Drawable d) {
        try {
            int s = 28;
            Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            DarkLayers.draw(d, c, 0, s);
            int[] px = new int[s * s];
            bmp.getPixels(px, 0, s, 0, 0, s, s);
            bmp.recycle();
            PlateStats border = analyzeBorder(px, s, s);
            if (!border.valid || border.lum <= 0.60f || border.sat >= 0.28f) return 0;
            double cLum = 0;
            int n = 0;
            for (int y = s / 3; y < s * 2 / 3; y++) {
                for (int x = s / 3; x < s * 2 / 3; x++) {
                    int col = px[y * s + x];
                    if (((col >>> 24) & 0xFF) < 200) continue;
                    cLum += lum(((col >> 16) & 0xFF) / 255f, ((col >> 8) & 0xFF) / 255f, (col & 0xFF) / 255f);
                    n++;
                }
            }
            if (n > 0 && cLum / n <= 0.45) return 2;
            return 1;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static ColorMatrixColorFilter getLightLiveFilter() {
        if (lightLiveFilter != null) return lightLiveFilter;
        ColorMatrix inv = new ColorMatrix(new float[]{
            -0.82f, 0f,     0f,     0f, 235f,
             0f,   -0.82f,  0f,     0f, 236f,
             0f,    0f,    -0.82f,  0f, 241f,
             0f,    0f,     0f,     1f, 0f
        });
        ColorMatrix hue = new ColorMatrix(new float[]{
            -0.574f,  1.430f,  0.144f, 0f, 0f,
             0.426f,  0.430f,  0.144f, 0f, 0f,
             0.426f,  1.430f, -0.856f, 0f, 0f,
             0f,      0f,      0f,     1f, 0f
        });
        inv.postConcat(hue);
        lightLiveFilter = new ColorMatrixColorFilter(inv);
        return lightLiveFilter;
    }

    private static ColorMatrixColorFilter getDarkLiveFilter() {
        if (darkLiveFilter != null) return darkLiveFilter;
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(1.10f);
        ColorMatrix dim = new ColorMatrix(new float[]{
            0.66f, 0f,    0f,    0f, 4f,
            0f,    0.66f, 0f,    0f, 5f,
            0f,    0f,    0.70f, 0f, 8f,
            0f,    0f,    0f,    1f, 0f
        });
        sat.postConcat(dim);
        darkLiveFilter = new ColorMatrixColorFilter(sat);
        return darkLiveFilter;
    }

    private static Bitmap convertDrawable(Drawable d, int size) {
        Bitmap full = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cf = new Canvas(full);
        DarkLayers.draw(d, cf, 0, size);
        int[] fullPx = new int[size * size];
        full.getPixels(fullPx, 0, size, 0, 0, size, size);

        if (d instanceof AdaptiveIconDrawable ad) {
            Drawable fg = ad.getForeground();
            Drawable bg = ad.getBackground();
            if (fg != null && bg != null) {
                try {
                    int pad = size / 4;
                    Bitmap tmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    int[] fgPx = new int[size * size], bgPx = new int[size * size];
                    try {
                        Canvas c = new Canvas(tmp);
                        DarkLayers.draw(fg, c, -pad, size + pad);
                        tmp.getPixels(fgPx, 0, size, 0, 0, size, size);
                        tmp.eraseColor(0);
                        DarkLayers.draw(bg, c, -pad, size + pad);
                        tmp.getPixels(bgPx, 0, size, 0, 0, size, size);
                    } finally {
                        tmp.recycle();
                    }

                    if (convertAdaptivePixels(fullPx, bgPx, fgPx, size, size)) {
                        full.setPixels(fullPx, 0, size, 0, 0, size, size);
                        return full;
                    }
                } catch (Throwable ignored) {}
            }
        }

        convertPixels(fullPx, size, size);
        full.setPixels(fullPx, 0, size, 0, 0, size, size);
        return full;
    }

    static final class PlateStats {
        boolean valid;
        float r, g, b; // 0..1
        float lum;
        float sat;
        float spread;
    }

    static final class InnerPlate {
        boolean found;
        boolean light;
        boolean brand;
        float r, g, b;
        float share;
    }

    /** True when adaptive foreground is a genuine logo layer (with or without a nested badge plate). */
    static boolean convertAdaptivePixels(int[] fullMaskPx, int[] bgPx, int[] fgPx, int w, int h) {
        int maskCount = 0, fgOpaque = 0;
        double sumLum = 0, sumSat = 0;
        int fgSampled = 0, fgNonOutline = 0, fgBrightNeutral = 0;
        for (int i = 0; i < fullMaskPx.length; i++) {
            int ma = (fullMaskPx[i] >>> 24) & 0xFF;
            if (ma < 200) continue;
            maskCount++;
            int fa = (fgPx[i] >>> 24) & 0xFF;
            if (fa > 200) fgOpaque++;
            if (fa > 180) {
                float r = ((fgPx[i] >> 16) & 0xFF) / 255f;
                float g = ((fgPx[i] >> 8) & 0xFF) / 255f;
                float b = (fgPx[i] & 0xFF) / 255f;
                float l = lum(r, g, b);
                float s = sat(r, g, b);
                sumLum += l;
                sumSat += s;
                fgSampled++;
                if (l > 0.18f) {
                    fgNonOutline++;
                    if (l > 0.80f && s < 0.16f) fgBrightNeutral++;
                }
            }
        }
        if (maskCount == 0 || fgSampled == 0) return false;
        float coverage = (float) fgOpaque / maskCount;
        if (coverage < 0.015f || coverage > 0.86f) return false;

        // First check if the foreground itself encloses a solid inner badge plate (Gallery, Maps,
        // PW, YouTube, YT Music, App Freezing).
        InnerPlate nested = findInnerPlate(fgPx, fullMaskPx, w, h, true);
        if (nested.found) {
            applyWithInnerPlate(fullMaskPx, fgPx, w, h, nested, true);
            return true;
        }

        PlateStats bgStats = analyzeBorder(bgPx, w, h);
        boolean brandBg = bgStats.valid && bgStats.sat >= 0.28f;
        float avgLum = (float) (sumLum / fgSampled);
        float avgSat = (float) (sumSat / fgSampled);
        // Detects pure-white logos AND black-outlined white logos (e.g. Snapchat ghost).
        float whiteGlyphRatio = fgNonOutline > 0 ? (float) fgBrightNeutral / fgNonOutline : 0f;
        boolean monoWhiteFg = (avgLum > 0.82f && avgSat < 0.16f) || (whiteGlyphRatio > 0.72f && avgSat < 0.16f);
        boolean monoDarkFg = avgLum < 0.28f && avgSat < 0.22f;

        float[] acc = brandBg ? vividAccent(bgStats.r, bgStats.g, bgStats.b) : null;
        int tintR = brandBg ? Math.round(bgStats.r * 255f) : 0;
        int tintG = brandBg ? Math.round(bgStats.g * 255f) : 0;
        int tintB = brandBg ? Math.round(bgStats.b * 255f) : 0;
        float tintW = brandBg ? plateTintWeight(bgStats.r, bgStats.g, bgStats.b) : 0f;
        boolean neutralBase = brandBg && isYellowBand(bgStats.r, bgStats.g, bgStats.b);

        float[] rgb = new float[3];
        for (int y = 0; y < h; y++) {
            float yf = (float) y / Math.max(1, h - 1);
            int baseR = plateChannel(yf, 0, neutralBase, brandBg, tintR, tintW);
            int baseG = plateChannel(yf, 1, neutralBase, brandBg, tintG, tintW);
            int baseB = plateChannel(yf, 2, neutralBase, brandBg, tintB, tintW);
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int ma = (fullMaskPx[i] >>> 24) & 0xFF;
                if (ma == 0) continue;

                int fp = fgPx[i];
                float fa = ((fp >>> 24) & 0xFF) / 255f;
                float fr = ((fp >> 16) & 0xFF) / 255f;
                float fg = ((fp >> 8) & 0xFF) / 255f;
                float fb = (fp & 0xFF) / 255f;

                if (fa > 0.01f) {
                    if (brandBg && monoWhiteFg) {
                        float fl = lum(fr, fg, fb);
                        if (fl > 0.65f && sat(fr, fg, fb) < 0.22f) {
                            fr = acc[0] * fl + fr * (1f - fl);
                            fg = acc[1] * fl + fg * (1f - fl);
                            fb = acc[2] * fl + fb * (1f - fl);
                        } else if (fl < 0.16f && sat(fr, fg, fb) < 0.20f) {
                            // Soften dark cartoon outlines on dark plates so shape remains legible.
                            fr = mix(fr, 0.20f, 0.45f);
                            fg = mix(fg, 0.21f, 0.45f);
                            fb = mix(fb, 0.24f, 0.45f);
                        }
                    } else if (monoDarkFg) {
                        float fl = lum(fr, fg, fb);
                        float lift = Math.max(0.84f, 0.94f - fl * 0.35f);
                        fr = mix(fr, lift * 0.95f, 0.92f);
                        fg = mix(fg, lift * 0.97f, 0.92f);
                        fb = mix(fb, lift, 0.92f);
                    } else if (sat(fr, fg, fb) > 0.15f) {
                        float[] boosted = liftColorForDarkPlate(rgb, fr, fg, fb, 1.08f);
                        fr = boosted[0]; fg = boosted[1]; fb = boosted[2];
                    }
                }

                float rim = bevelLift(fullMaskPx, x, y, w, h, ma);
                float pr = clamp255(baseR + rim);
                float pg = clamp255(baseG + rim);
                float pb = clamp255(baseB + rim);

                int or = Math.round(clamp255(mix(pr, fr * 255f, fa)));
                int og = Math.round(clamp255(mix(pg, fg * 255f, fa)));
                int ob = Math.round(clamp255(mix(pb, fb * 255f, fa)));
                fullMaskPx[i] = (ma << 24) | (or << 16) | (og << 8) | ob;
            }
        }
        return true;
    }

    /** Smart raster darkener for legacy/flat/MIUI icons (preserves silhouette alpha & brand hues). */
    static void convertPixels(int[] px, int w, int h) {
        PlateStats bg = analyzeBorder(px, w, h);
        if (!bg.valid) return;

        boolean lightPlate = bg.lum > 0.62f && bg.sat < 0.28f && bg.spread < 0.20f;
        boolean solidBrand = !lightPlate && bg.sat >= 0.28f && bg.spread < 0.20f;
        boolean alreadyDark = !lightPlate && !solidBrand && bg.lum <= 0.30f && bg.spread < 0.22f;

        // Check for a nested white/brand inner plate inside an already-dark or complex icon (e.g. PW, Gallery, YouTube).
        if (!lightPlate && !solidBrand) {
            InnerPlate nested = findInnerPlate(px, px, w, h, false);
            if (nested.found) {
                int[] copy = px.clone();
                applyWithInnerPlate(px, copy, w, h, nested, false);
                return;
            }
        }

        // Solid-brand icons without a centered white glyph or >= 6% contrast detail (e.g. File Manager,
        // Ebook Reader) would turn nearly blank if stripped — harmonize them with rich darkening instead.
        if (solidBrand && !hasCenteredWhiteGlyph(px, w, h, bg.r, bg.g, bg.b)) {
            solidBrand = false;
        }

        float[] acc = solidBrand ? vividAccent(bg.r, bg.g, bg.b) : null;
        int tintR = Math.round(bg.r * 255f);
        int tintG = Math.round(bg.g * 255f);
        int tintB = Math.round(bg.b * 255f);
        float tintW = solidBrand ? plateTintWeight(bg.r, bg.g, bg.b) : 0f;
        boolean neutralBase = solidBrand && isYellowBand(bg.r, bg.g, bg.b);

        float[] rgb = new float[3];
        for (int y = 0; y < h; y++) {
            float yf = (float) y / Math.max(1, h - 1);
            int baseR = plateChannel(yf, 0, neutralBase, solidBrand, tintR, tintW);
            int baseG = plateChannel(yf, 1, neutralBase, solidBrand, tintG, tintW);
            int baseB = plateChannel(yf, 2, neutralBase, solidBrand, tintB, tintW);
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int c = px[i];
                int a = (c >>> 24) & 0xFF;
                if (a == 0) continue;

                float r = ((c >> 16) & 0xFF) / 255f;
                float g = ((c >> 8) & 0xFF) / 255f;
                float b = (c & 0xFF) / 255f;
                float rim = bevelLift(px, x, y, w, h, a);

                if (lightPlate) {
                    float dist = colorDist(r, g, b, bg.r, bg.g, bg.b);
                    float plateW = 1f - smoothstep(0.08f, 0.28f, dist);
                    float fl = lum(r, g, b);
                    float fs = sat(r, g, b);
                    float fr = r, fg = g, fb = b;
                    if (fs < 0.20f && fl < 0.30f) {
                        fr = mix(fr, 0.92f, 0.90f);
                        fg = mix(fg, 0.93f, 0.90f);
                        fb = mix(fb, 0.96f, 0.90f);
                    } else if (plateW < 0.5f && fs > 0.20f) {
                        float[] lifted = liftColorForDarkPlate(rgb, fr, fg, fb, 1.08f);
                        fr = lifted[0]; fg = lifted[1]; fb = lifted[2];
                    }
                    int or = Math.round(clamp255(mix(fr * 255f, baseR, plateW) + rim));
                    int og = Math.round(clamp255(mix(fg * 255f, baseG, plateW) + rim));
                    int ob = Math.round(clamp255(mix(fb * 255f, baseB, plateW) + rim));
                    px[i] = (a << 24) | (or << 16) | (og << 8) | ob;
                } else if (solidBrand) {
                    float dist = colorDist(r, g, b, bg.r, bg.g, bg.b);
                    float plateW = 1f - smoothstep(0.09f, 0.30f, dist);
                    float fl = lum(r, g, b);
                    float fs = sat(r, g, b);
                    float fr = r, fg = g, fb = b;
                    if (plateW < 0.5f && fl > 0.78f && fs < 0.22f) {
                        fr = acc[0]; fg = acc[1]; fb = acc[2];
                    } else if (plateW < 0.5f && fs > 0.20f) {
                        float[] lifted = liftColorForDarkPlate(rgb, fr, fg, fb, 1.08f);
                        fr = lifted[0]; fg = lifted[1]; fb = lifted[2];
                    }
                    int or = Math.round(clamp255(mix(fr * 255f, baseR, plateW) + rim));
                    int og = Math.round(clamp255(mix(fg * 255f, baseG, plateW) + rim));
                    int ob = Math.round(clamp255(mix(fb * 255f, baseB, plateW) + rim));
                    px[i] = (a << 24) | (or << 16) | (og << 8) | ob;
                } else if (alreadyDark) {
                    float fl = lum(r, g, b);
                    float fs = sat(r, g, b);
                    float nr, ng, nb;
                    if (fs >= 0.25f && fl < 0.30f) {
                        float[] lifted = liftColorForDarkPlate(rgb, r, g, b, 1.08f);
                        nr = lifted[0] * 255f; ng = lifted[1] * 255f; nb = lifted[2] * 255f;
                    } else if (fl < 0.04f) {
                        nr = 19f; ng = 20f; nb = 25f;
                    } else if (fl < 0.18f && fs < 0.15f) {
                        // Gently preserve low-contrast dark geometric icons (e.g. KernelSU checkerboard).
                        nr = r * 255f * 1.35f + 8f;
                        ng = g * 255f * 1.35f + 9f;
                        nb = b * 255f * 1.35f + 12f;
                    } else {
                        nr = r * 255f; ng = g * 255f; nb = b * 255f;
                    }
                    int or = Math.round(clamp255(nr + rim));
                    int og = Math.round(clamp255(ng + rim));
                    int ob = Math.round(clamp255(nb + rim));
                    px[i] = (a << 24) | (or << 16) | (og << 8) | ob;
                } else {
                    float[] bcol = boostColor(rgb, r, g, b, 1.10f);
                    int or = Math.round(clamp255(bcol[0] * 255f * 0.70f + 8f + rim));
                    int og = Math.round(clamp255(bcol[1] * 255f * 0.70f + 9f + rim));
                    int ob = Math.round(clamp255(bcol[2] * 255f * 0.72f + 12f + rim));
                    px[i] = (a << 24) | (or << 16) | (og << 8) | ob;
                }
            }
        }
    }

    /**
     * Detects a uniform filled inner plate (white circle, white square, silver card, or solid brand
     * pill) that surrounds a contrasting logo (Gallery, Maps, PW, App Freezing, YouTube, YT Music).
     * Requires flat interior pixels AND surrounding geometry so solid monochrome silhouettes (Camera)
     * and thin line logos (X, ChatGPT) are left untouched.
     */
    static InnerPlate findInnerPlate(int[] srcPx, int[] maskPx, int w, int h, boolean adaptiveFg) {
        InnerPlate out = new InnerPlate();
        int d = Math.max(1, Math.min(w, h) / 48);
        int step = Math.max(1, Math.min(w, h) / 64);
        int[] hist = new int[4096];
        int maskTotal = 0;

        for (int y = d; y < h - d; y += step) {
            int row = y * w;
            for (int x = d; x < w - d; x += step) {
                int i = row + x;
                if (((maskPx[i] >>> 24) & 0xFF) < 200) continue;
                maskTotal++;
                int c = srcPx[i];
                if (((c >>> 24) & 0xFF) < 220) continue;
                // Only count locally uniform pixels (true filled plates, not thin strokes or gradients).
                if (!nearColor(c, srcPx[i - d]) || !nearColor(c, srcPx[i + d])
                    || !nearColor(c, srcPx[i - d * w]) || !nearColor(c, srcPx[i + d * w])) {
                    continue;
                }
                int r4 = (c >> 20) & 0xF;
                int g4 = (c >> 12) & 0xF;
                int b4 = (c >> 4) & 0xF;
                hist[(r4 << 8) | (g4 << 4) | b4]++;
            }
        }
        if (maskTotal < 24) return out;

        // Inspect top candidate flat-interior color bins (outer black borders like PW can outnumber
        // the inner white/red badge, so never stop at bin #1 alone).
        for (int attempt = 0; attempt < 4; attempt++) {
            int peakBin = -1, peakCount = 0;
            for (int i = 0; i < 4096; i++) {
                if (hist[i] > peakCount) { peakCount = hist[i]; peakBin = i; }
            }
            if (peakBin < 0 || peakCount < Math.max(4, maskTotal / 12)) break;
            hist[peakBin] = 0;

            int pr = (peakBin >> 8) & 0xF;
            int pg = (peakBin >> 4) & 0xF;
            int pb = peakBin & 0xF;
            float estR = (pr + 0.5f) / 16f;
            float estG = (pg + 0.5f) / 16f;
            float estB = (pb + 0.5f) / 16f;
            float estLum = lum(estR, estG, estB);
            float estSat = sat(estR, estG, estB);
            if (!(estLum > 0.60f && estSat < 0.26f) && estSat < 0.36f) continue;
            float matchDist = (estLum > 0.60f && estSat < 0.26f) ? 0.20f : 0.14f;

            double sr = 0, sg = 0, sb = 0;
            int matched = 0, contrastWhite = 0, contrastOther = 0;
            for (int y = 0; y < h; y += step) {
                int row = y * w;
                for (int x = 0; x < w; x += step) {
                    int i = row + x;
                    if (((maskPx[i] >>> 24) & 0xFF) < 200) continue;
                    int c = srcPx[i];
                    if (((c >>> 24) & 0xFF) < 180) continue;
                    float r = ((c >> 16) & 0xFF) / 255f;
                    float g = ((c >> 8) & 0xFF) / 255f;
                    float b = (c & 0xFF) / 255f;
                    if (colorDist(r, g, b, estR, estG, estB) < matchDist) {
                        sr += r; sg += g; sb += b;
                        matched++;
                    } else {
                        contrastOther++;
                        if (lum(r, g, b) > 0.78f && sat(r, g, b) < 0.22f) contrastWhite++;
                    }
                }
            }
            if (matched == 0) continue;
            float share = (float) matched / maskTotal;
            float mr = (float) (sr / matched);
            float mg = (float) (sg / matched);
            float mb = (float) (sb / matched);
            float ml = lum(mr, mg, mb);
            float ms = sat(mr, mg, mb);

            boolean isLight = ml > 0.62f && ms < 0.24f;
            boolean isBrand = ms >= 0.40f;
            if (!isLight && !isBrand) continue;

            if (isLight) {
                float minShare = adaptiveFg ? 0.26f : 0.24f;
                if (share < minShare) continue;
                if (ml < 0.88f && share < 0.44f) continue;
                if (contrastOther < maskTotal * 0.02f && share < 0.55f) continue;
                if (!surroundsCenter(srcPx, w, h, mr, mg, mb)) continue;
            } else {
                // Solid brand inner plate (YouTube, YT Music): must enclose a centered white glyph
                // or >= 6% non-plate artwork so solid body icons (File Manager, Ebook Reader) keep shape.
                if (share < 0.24f) continue;
                if (contrastWhite < Math.max(2, (int) (maskTotal * 0.008f))) continue;
                if (!hasCenteredWhiteGlyph(srcPx, w, h, mr, mg, mb)) continue;
                if (!surroundsCenter(srcPx, w, h, mr, mg, mb)) continue;
            }

            out.found = true;
            out.light = isLight;
            out.brand = isBrand;
            out.r = mr; out.g = mg; out.b = mb;
            out.share = share;
            return out;
        }
        return out;
    }

    /** True when the candidate plate color appears along at least 3 of the 4 cardinal bands around center. */
    private static boolean surroundsCenter(int[] px, int w, int h, float pr, float pg, float pb) {
        int cx = w / 2, cy = h / 2;
        int sides = 0;
        // Left
        for (int x = w / 8; x < cx - w / 10; x++) {
            int c = px[cy * w + x];
            if (((c >>> 24) & 0xFF) > 200 && colorDist(((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, pr, pg, pb) < 0.16f) {
                sides++; break;
            }
        }
        // Right
        for (int x = w * 7 / 8; x > cx + w / 10; x--) {
            int c = px[cy * w + x];
            if (((c >>> 24) & 0xFF) > 200 && colorDist(((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, pr, pg, pb) < 0.16f) {
                sides++; break;
            }
        }
        // Top
        for (int y = h / 8; y < cy - h / 10; y++) {
            int c = px[y * w + cx];
            if (((c >>> 24) & 0xFF) > 200 && colorDist(((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, pr, pg, pb) < 0.16f) {
                sides++; break;
            }
        }
        // Bottom
        for (int y = h * 7 / 8; y > cy + h / 10; y--) {
            int c = px[y * w + cx];
            if (((c >>> 24) & 0xFF) > 200 && colorDist(((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, pr, pg, pb) < 0.16f) {
                sides++; break;
            }
        }
        return sides >= 4;
    }

    /** True when a solid brand icon encloses a crisp white glyph near the center (or >= 6% non-plate detail). */
    private static boolean hasCenteredWhiteGlyph(int[] px, int w, int h, float br, float bg, float bb) {
        int step = Math.max(1, Math.min(w, h) / 48);
        int whiteCenter = 0, other = 0, total = 0;
        int x0 = w / 4, x1 = w * 3 / 4, y0 = h / 4, y1 = h * 3 / 4;
        for (int y = 0; y < h; y += step) {
            int row = y * w;
            for (int x = 0; x < w; x += step) {
                int c = px[row + x];
                if (((c >>> 24) & 0xFF) < 200) continue;
                total++;
                float r = ((c >> 16) & 0xFF) / 255f;
                float g = ((c >> 8) & 0xFF) / 255f;
                float b = (c & 0xFF) / 255f;
                if (colorDist(r, g, b, br, bg, bb) >= 0.22f) {
                    other++;
                    if (x >= x0 && x <= x1 && y >= y0 && y <= y1 && lum(r, g, b) > 0.78f && sat(r, g, b) < 0.22f) {
                        whiteCenter++;
                    }
                }
            }
        }
        if (total == 0) return false;
        return whiteCenter >= Math.max(2, (int) (total * 0.008f)) || other >= total * 0.06f;
    }

    private static void applyWithInnerPlate(int[] maskOut, int[] srcPx, int w, int h, InnerPlate plate, boolean adaptiveFg) {
        float[] acc = plate.brand ? vividAccent(plate.r, plate.g, plate.b) : null;
        int tintR = plate.brand ? Math.round(plate.r * 255f) : 0;
        int tintG = plate.brand ? Math.round(plate.g * 255f) : 0;
        int tintB = plate.brand ? Math.round(plate.b * 255f) : 0;
        float tintW = plate.brand ? plateTintWeight(plate.r, plate.g, plate.b) : 0f;
        boolean neutralBase = plate.brand && isYellowBand(plate.r, plate.g, plate.b);

        float[] rgb = new float[3];
        for (int y = 0; y < h; y++) {
            float yf = (float) y / Math.max(1, h - 1);
            int baseR = plateChannel(yf, 0, neutralBase, plate.brand, tintR, tintW);
            int baseG = plateChannel(yf, 1, neutralBase, plate.brand, tintG, tintW);
            int baseB = plateChannel(yf, 2, neutralBase, plate.brand, tintB, tintW);
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int ma = (maskOut[i] >>> 24) & 0xFF;
                if (ma == 0) continue;

                int sp = srcPx[i];
                float sa = ((sp >>> 24) & 0xFF) / 255f;
                float r = ((sp >> 16) & 0xFF) / 255f;
                float g = ((sp >> 8) & 0xFF) / 255f;
                float b = (sp & 0xFF) / 255f;
                float rim = bevelLift(maskOut, x, y, w, h, ma);

                if (sa <= 0.01f) {
                    int or = Math.round(clamp255(baseR + rim));
                    int og = Math.round(clamp255(baseG + rim));
                    int ob = Math.round(clamp255(baseB + rim));
                    maskOut[i] = (ma << 24) | (or << 16) | (og << 8) | ob;
                    continue;
                }

                float dist = colorDist(r, g, b, plate.r, plate.g, plate.b);
                float plateW = plate.light
                    ? (1f - smoothstep(0.08f, 0.25f, dist))
                    : (1f - smoothstep(0.10f, 0.30f, dist));
                float fl = lum(r, g, b);
                float fs = sat(r, g, b);
                float fr = r, fg = g, fb = b;

                // Fold dark outer borders/corners around a nested white badge (e.g. PW) back into the
                // obsidian plate instead of lifting them to white like inner ink letters.
                if (plate.light && (fs < .28f || fl < .26f) && nearOuterFrame(x, y, w, h)) {
                    int or = Math.round(clamp255(baseR + rim));
                    int og = Math.round(clamp255(baseG + rim));
                    int ob = Math.round(clamp255(baseB + rim));
                    maskOut[i] = (ma << 24) | (or << 16) | (og << 8) | ob;
                    continue;
                }

                if (plate.light) {
                    if (fs < 0.22f && fl < plate.r && plate.r > .55f) {
                        plateW = clamp01(fl / plate.r);
                        // Lift dark letters/glyphs (PW, App Freezing snowflake) to crisp off-white.
                        fr = 0.92f;
                        fg = 0.93f;
                        fb = 0.96f;
                    } else if (plateW < 0.5f && fs > 0.20f) {
                        float[] boosted = liftColorForDarkPlate(rgb, fr, fg, fb, 1.08f);
                        fr = boosted[0]; fg = boosted[1]; fb = boosted[2];
                    }
                } else if (plate.brand) {
                    if (plateW < 0.55f && fl > 0.72f && fs < 0.24f) {
                        // Recolor crisp white inner play button / music disc to vivid brand hue.
                        fr = acc[0]; fg = acc[1]; fb = acc[2];
                    }
                }

                // Keep outer dark backdrop smooth where adaptive fg has transparent edges or low alpha.
                float keepW = Math.min(1f, sa * (1f - plateW));
                int or = Math.round(clamp255(mix(baseR, fr * 255f, keepW) + rim));
                int og = Math.round(clamp255(mix(baseG, fg * 255f, keepW) + rim));
                int ob = Math.round(clamp255(mix(baseB, fb * 255f, keepW) + rim));
                maskOut[i] = (ma << 24) | (or << 16) | (og << 8) | ob;
            }
        }
    }

    private static boolean nearOuterFrame(int x, int y, int w, int h) {
        // The boundary of a round inset needs the same treatment at every angle.
        float dx = (x + .5f) / w - .5f;
        float dy = (y + .5f) / h - .5f;
        return dx * dx + dy * dy > .143f;
    }

    private static boolean nearColor(int c1, int c2) {
        if (((c2 >>> 24) & 0xFF) < 200) return false;
        int dr = ((c1 >> 16) & 0xFF) - ((c2 >> 16) & 0xFF);
        int dg = ((c1 >> 8) & 0xFF) - ((c2 >> 8) & 0xFF);
        int db = (c1 & 0xFF) - (c2 & 0xFF);
        return (dr * dr + dg * dg + db * db) < (18 * 18 * 3);
    }

    private static int plateChannel(float yf, int ch, boolean neutralBase, boolean tinted, int tintVal, float tintW) {
        int top = neutralBase ? NEUTRAL_TOP_R : PLATE_TOP_R;
        int bot = neutralBase ? NEUTRAL_BOT_R : PLATE_BOT_R;
        if (ch == 1) { top = neutralBase ? NEUTRAL_TOP_G : PLATE_TOP_G; bot = neutralBase ? NEUTRAL_BOT_G : PLATE_BOT_G; }
        else if (ch == 2) { top = neutralBase ? NEUTRAL_TOP_B : PLATE_TOP_B; bot = neutralBase ? NEUTRAL_BOT_B : PLATE_BOT_B; }
        float base = mix(top, bot, yf);
        return Math.round(tinted ? mix(base, tintVal, tintW) : base);
    }

    private static boolean isYellowBand(float r, float g, float b) {
        float h = hueDeg(r, g, b);
        return h >= 30f && h <= 82f;
    }

    private static float plateTintWeight(float r, float g, float b) {
        return isYellowBand(r, g, b) ? 0.03f : 0.11f;
    }

    private static float hueDeg(float r, float g, float b) {
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        if (d < 1e-4f) return 0f;
        float h;
        if (max == r) h = ((g - b) / d) % 6f;
        else if (max == g) h = (b - r) / d + 2f;
        else h = (r - g) / d + 4f;
        if (h < 0f) h += 6f;
        return h * 60f;
    }

    static PlateStats analyzeBorder(int[] px, int w, int h) {
        PlateStats st = new PlateStats();
        int step = Math.max(1, Math.min(w, h) / 48);
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y += step) {
            int row = y * w;
            for (int x = 0; x < w; x += step) {
                if (((px[row + x] >>> 24) & 0xFF) > 220) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return st;

        int inset = Math.max(2, (maxX - minX) / 16);
        int inner = inset + Math.max(3, (maxX - minX) / 12);
        double sr = 0, sg = 0, sb = 0, sr2 = 0, sg2 = 0, sb2 = 0;
        int n = 0;
        for (int y = minY + inset; y <= maxY - inset; y += step) {
            int row = y * w;
            for (int x = minX + inset; x <= maxX - inset; x += step) {
                if (!(x < minX + inner || x > maxX - inner || y < minY + inner || y > maxY - inner)) continue;
                int c = px[row + x];
                if (((c >>> 24) & 0xFF) < 235) continue;
                float r = ((c >> 16) & 0xFF) / 255f;
                float g = ((c >> 8) & 0xFF) / 255f;
                float b = (c & 0xFF) / 255f;
                sr += r; sg += g; sb += b;
                sr2 += r * r; sg2 += g * g; sb2 += b * b;
                n++;
            }
        }
        if (n == 0) return st;
        st.valid = true;
        st.r = (float) (sr / n);
        st.g = (float) (sg / n);
        st.b = (float) (sb / n);
        st.lum = lum(st.r, st.g, st.b);
        st.sat = sat(st.r, st.g, st.b);
        double vr = Math.max(0, sr2 / n - st.r * st.r);
        double vg = Math.max(0, sg2 / n - st.g * st.g);
        double vb = Math.max(0, sb2 / n - st.b * st.b);
        st.spread = (float) Math.sqrt((vr + vg + vb) / 3.0);
        return st;
    }

    private static float bevelLift(int[] mask, int x, int y, int w, int h, int alpha) {
        if (alpha < 180) return 0f;
        int d = Math.max(1, h / 64);
        boolean edge = x < d || y < d || x >= w - d || y >= h - d
            || ((mask[(y - d) * w + x] >>> 24) & 0xFF) < 128
            || ((mask[Math.min(h - 1, y + d) * w + x] >>> 24) & 0xFF) < 128
            || ((mask[y * w + (x - d)] >>> 24) & 0xFF) < 128
            || ((mask[y * w + Math.min(w - 1, x + d)] >>> 24) & 0xFF) < 128;
        if (!edge) return 0f;
        float topBias = 1f - (float) y / Math.max(1, h - 1);
        return 2f + 5f * topBias;
    }

    private static float[] vividAccent(float r, float g, float b) {
        r = clamp01(r); g = clamp01(g); b = clamp01(b);
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h = 0f;
        if (d > 1e-4f) {
            if (max == r) h = ((g - b) / d) % 6f;
            else if (max == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            if (h < 0f) h += 6f;
        }
        float s = max < 1e-4f ? 0f : d / max;
        s = Math.max(0.55f, Math.min(0.92f, s * 1.05f));
        float v = Math.max(0.90f, max);
        float c = v * s;
        float x = c * (1f - Math.abs((h % 2f) - 1f));
        float m = v - c;
        float or = 0f, og = 0f, ob = 0f;
        if (h < 1f) { or = c; og = x; }
        else if (h < 2f) { or = x; og = c; }
        else if (h < 3f) { og = c; ob = x; }
        else if (h < 4f) { og = x; ob = c; }
        else if (h < 5f) { or = x; ob = c; }
        else { or = c; ob = x; }
        return new float[]{clamp01(or + m), clamp01(og + m), clamp01(ob + m)};
    }

    /** Gently boosts low-luminance saturated glyphs (Flipkart, HyperCeiler, RailOne) so they stay crisp on dark plates. */
    private static float[] liftColorForDarkPlate(float[] rgb, float r, float g, float b, float satMul) {
        float l = lum(r, g, b);
        float[] boosted = boostColor(rgb, r, g, b, satMul);
        if (l >= 0.30f || sat(r, g, b) < 0.24f) return boosted;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h = 0f;
        if (d > 1e-4f) {
            if (max == r) h = ((g - b) / d) % 6f;
            else if (max == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            if (h < 0f) h += 6f;
        }
        float s = Math.min(0.88f, max < 1e-4f ? 0f : d / max);
        float v = Math.max(0.76f, max);
        float c = v * s;
        float x = c * (1f - Math.abs((h % 2f) - 1f));
        float m = v - c;
        float or = 0f, og = 0f, ob = 0f;
        if (h < 1f) { or = c; og = x; }
        else if (h < 2f) { or = x; og = c; }
        else if (h < 3f) { og = c; ob = x; }
        else if (h < 4f) { og = x; ob = c; }
        else if (h < 5f) { or = x; ob = c; }
        else { or = c; ob = x; }
        rgb[0] = clamp01(or + m);
        rgb[1] = clamp01(og + m);
        rgb[2] = clamp01(ob + m);
        return rgb;
    }

    private static float[] boostColor(float[] rgb, float r, float g, float b, float satMul) {
        float l = lum(r, g, b);
        rgb[0] = clamp01(l + (r - l) * satMul);
        rgb[1] = clamp01(l + (g - l) * satMul);
        rgb[2] = clamp01(l + (b - l) * satMul);
        return rgb;
    }

    private static float colorDist(float r1, float g1, float b1, float r2, float g2, float b2) {
        float dr = r1 - r2, dg = g1 - g2, db = b1 - b2;
        return (float) Math.sqrt((dr * dr + dg * dg + db * db) / 3f);
    }

    private static float lum(float r, float g, float b) { return 0.2126f * r + 0.7152f * g + 0.0722f * b; }
    private static float sat(float r, float g, float b) {
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        return max < 1e-4f ? 0f : (max - min) / max;
    }
    private static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / Math.max(1e-4f, e1 - e0));
        return t * t * (3f - 2f * t);
    }
    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
    private static float clamp01(float v) { return v < 0f ? 0f : v > 1f ? 1f : v; }
    private static float clamp255(float v) { return v < 0f ? 0f : v > 255f ? 255f : v; }
}

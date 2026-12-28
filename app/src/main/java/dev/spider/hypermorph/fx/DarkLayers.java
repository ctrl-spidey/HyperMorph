package dev.spider.hypermorph.fx;

import android.content.ComponentName;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import dev.spider.hypermorph.fx.xp.XC_MethodHook;
import dev.spider.hypermorph.fx.xp.XposedBridge;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Builds ordinary Home drawables at icon load time. Home owns the mask, badge and motion. */
final class DarkLayers {
    private static final int SAMPLE = 36;
    private static final int KEEP = 0, INK = 1, BRAND = 2, CAMERA = 3, REMOVE_WHITE = 4, COLOR = 5, ORIGINAL = 6;
    private static final int[] BASE = {0xff353638, 0xff202123, 0xff101113};
    // A light input keeps date and background legible on launchers without a layered render pass.
    private static final int[] CALENDAR_BASE = {0xffdedede, 0xfffdfdfd, 0xffffffff};
    private final Constructor<?> constructor;
    private boolean calendarReady;
    private final Method badgeLayer, layerDrawable;

    DarkLayers(Class<?> type) throws ReflectiveOperationException {
        constructor = type.getDeclaredConstructor(Drawable.class, Drawable.class,
                Drawable.class, ComponentName.class);
        constructor.setAccessible(true);
        badgeLayer = type.getDeclaredMethod("getBadgeLayer");
        badgeLayer.setAccessible(true);
        layerDrawable = badgeLayer.getReturnType().getSuperclass().getDeclaredMethod("getDrawable");
        layerDrawable.setAccessible(true);
    }

    private static final class Sample {
        final Bitmap bitmap = Bitmap.createBitmap(SAMPLE, SAMPLE, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        final int[] pixels = new int[SAMPLE * SAMPLE];

        void read(Drawable drawable) {
            bitmap.eraseColor(0);
            // Sample the visible two thirds, leaving the adaptive motion inset in the original.
            int pad = SAMPLE / 4;
            draw(drawable, canvas, -pad, SAMPLE + pad);
            bitmap.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE);
        }
    }

    private static final ThreadLocal<Sample> samples = ThreadLocal.withInitial(Sample::new);

    static void draw(Drawable drawable, Canvas canvas, int start, int end) {
        Rect old = drawable.copyBounds();
        try {
            drawable.setBounds(start, start, end, end);
            drawable.draw(canvas);
        } finally {
            drawable.setBounds(old);
        }
    }

    Drawable compose(Resources resources, ComponentName component, AdaptiveIconDrawable source,
                     String key, int size, boolean live) throws ReflectiveOperationException {
        if (!constructor.getDeclaringClass().isInstance(source)) return null;
        Drawable bg = source.getBackground(), fg = source.getForeground();
        if (bg == null || fg == null) return null;
        String pkg = component.getPackageName();
        Sample sample = samples.get();
        sample.read(bg);
        DarkIcons.PlateStats plate = DarkIcons.analyzeBorder(sample.pixels, SAMPLE, SAMPLE);
        if (!plate.valid || plate.spread > 0.23f) return null;
        boolean darkBase = plate.lum < .17f && plate.sat < .23f;
        if (live && darkBase) return source;
        int mode = KEEP;
        if (isCalendar(pkg)) {
            if (!calendarReady || !live || !(fg instanceof LayerDrawable) || plate.lum < .8f) return source;
        } else if (!live) {
            sample.read(fg);
            mode = choose(pkg, sample.pixels, plate);
            if (mode == ORIGINAL) return source;
            if (mode < 0) return null;
        }
        if (mode != KEEP) {
            // Only an ink change requires raster work. Never keep a drawable with a View callback.
            int side = size * 3 / 2;
            int accent = mode == BRAND ? accent(plate) : 0;
            String id = key == null ? null : key + ":fg:" + mode + ":" + accent + ":" +
                    java.util.Arrays.hashCode(sample.pixels);
            Bitmap pixels = DarkIcons.cached(id);
            if (pixels == null) {
                pixels = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
                draw(fg, new Canvas(pixels), 0, side);
                int[] buffer = DarkIcons.takeBuffer(side * side);
                pixels.getPixels(buffer, 0, side, 0, 0, side, side);
                recolor(buffer, side, mode, accent);
                pixels.setPixels(buffer, 0, side, 0, 0, side, side);
                DarkIcons.releaseBuffer(buffer);
                DarkIcons.cache(id, pixels);
            }
            fg = new BitmapDrawable(resources, pixels);
        }
        Object badge = badgeLayer.invoke(source);
        Drawable badgeIcon = badge == null ? null : (Drawable) layerDrawable.invoke(badge);
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                isCalendar(pkg) ? CALENDAR_BASE : BASE);
        return (Drawable) constructor.newInstance(base, fg, badgeIcon, component);
    }

    // Home resets child filters when MAML switches between the quiet and live layers.
    // Its mask paint composites both, before the profile badge is drawn. Tint that paint
    // on construction, including clones made from ConstantState. Keep the live date intact.
    void enableCalendar() {
        Class<?> owner = constructor.getDeclaringClass();
        try {
            Class<?> fancy = Class.forName(owner.getName() + "$FancyLayer", false, owner.getClassLoader());
            Field paint = owner.getDeclaredField("mPaint");
            paint.setAccessible(true);
            Field component = owner.getDeclaredField("mComponentName");
            component.setAccessible(true);
            Constructor<?> init = fancy.getDeclaredConstructor(owner, Drawable.class, Drawable.class, int.class);
            ColorMatrixColorFilter dateInk = new ColorMatrixColorFilter(new float[]{
                -.175f,     0,  -.68f, 0, 245,
                -.205f, -.55f, -.095f, 0, 245,
                 -.84f,     0,      0, 0, 248,
                     0,     0,      0, 1,   0
            });
            XposedBridge.hookMethod(init, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) throws IllegalAccessException {
                    if (p.hasThrowable() || !(p.args[0] instanceof AdaptiveIconDrawable icon)
                            || !(icon.getBackground() instanceof GradientDrawable base)
                            || !(component.get(icon) instanceof ComponentName name)
                            || !isCalendar(name.getPackageName())
                            || !java.util.Arrays.equals(base.getColors(), CALENDAR_BASE)) return;
                    if (paint.get(icon) instanceof Paint mask) mask.setColorFilter(dateInk);
                }
            });
            calendarReady = true;
        } catch (ReflectiveOperationException | RuntimeException t) {
            android.util.Log.w("HyperMorph.DarkIcons", "Using the stock calendar", t);
        }
    }

    private static boolean isCalendar(String pkg) {
        return "com.android.calendar".equals(pkg) || "com.xiaomi.calendar".equals(pkg);
    }

    // A foreground covering the whole adaptive tile needs the flat-icon path.
    static int choose(String pkg, int[] pixels, DarkIcons.PlateStats bg) {
        int count = 0, white = 0, ink = 0, colors = 0, dim = 0;
        int side = (int) Math.sqrt(pixels.length);
        int left = side, right = -1, top = side, bottom = -1;
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            if ((c >>> 24) < 172) continue;
            count++;
            int x = i % side, y = i / side;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
            int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            if (max - min > 34) {
                colors++;
                if (max < 160) dim++;
            } else if (min >= 202) white++;
            else if (max <= 100) ink++;
        }
        if (count < pixels.length / 70 || count > pixels.length * .87f) return -1;
        // Preserve artwork split in two along an edge without excluding centred photos.
        if (top == 0 && bottom == side-1 && right - left < side * .72f
                && (left == 0 || right == side-1)) return ORIGINAL;
        if ("com.android.camera".equals(pkg) && ink > count / 3) return CAMERA;
        if ("com.miui.calculator".equals(pkg) && ink > count / 8) return INK;
        if ("com.miui.gallery".equals(pkg) && colors > count / 2) return REMOVE_WHITE;
        if ("com.google.android.apps.maps".equals(pkg) && white > count / 5 && colors > count / 5) {
            return REMOVE_WHITE;
        }
        // A second white square around a colourful logo can live entirely in the foreground.
        // Check the boundary separately from the logo. A map pin can touch its top and bottom.
        if (white > count / 4 && colors > count / 5 && right - left > side / 2
                && bottom - top > side / 2 && whiteBorder(pixels, side, left, top, right, bottom)) {
            return REMOVE_WHITE;
        }
        if (bg.lum < .17f && bg.sat < .23f) {
            return white > pixels.length / 3 ? -1 : ORIGINAL;
        }
        if ("com.android.settings".equals(pkg) || "com.android.deskclock".equals(pkg)) return KEEP;
        if (bg.sat > .28f && white > count * .52f && colors < count * .25f) return BRAND;
        if (ink > count * .85f && bg.sat > .33f && bg.lum > .48f) return BRAND;
        if (ink > count * .70f && colors < count * .12f && bg.lum > .45f) return INK;
        // Small dark lettering next to a coloured accent on a flat bright background.
        if (bg.spread < .02f && bg.lum > .54f && ink > count * .32f && count < pixels.length / 3) return INK;
        if (dim > count * .50f && bg.lum > .4f) return COLOR;
        return KEEP;
    }

    private static boolean whiteBorder(int[] p, int side, int l, int t, int r, int b) {
        int hits = 0;
        for (int i = 1; i <= 3; i++) {
            int x = l + i * (r - l) / 4, y = t + i * (b - t) / 4;
            if (white(p[y*side+l+1])) hits++;
            if (white(p[y*side+r-1])) hits++;
            if (white(p[(t+1)*side+x])) hits++;
            if (white(p[(b-1)*side+x])) hits++;
        }
        return hits >= 8;
    }

    private static boolean white(int c) {
        return c >>> 24 > 160 && (c >> 16 & 255) > 217 && (c >> 8 & 255) > 217 && (c & 255) > 217;
    }

    static int accent(DarkIcons.PlateStats bg) {
        float high = Math.max(bg.r, Math.max(bg.g, bg.b));
        float gain = Math.max(1f, .94f / Math.max(.01f, high));
        return Math.round(bg.r * gain * 255) << 16 | Math.round(bg.g * gain * 255) << 8
                | Math.round(bg.b * gain * 255);
    }

    static void recolor(int[] pixels, int side, int mode, int accent) {
        for (int i = 0; i < side * side; i++) {
            int c = pixels[i], a = c >>> 24;
            if (a == 0) continue;
            if (mode == BRAND) {
                pixels[i] = a << 24 | accent;
                continue;
            }
            int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            if (mode == COLOR) {
                if (max - min > 26 && max < 202) {
                    pixels[i] = a << 24 | (r * 202 / max) << 16 | (g * 202 / max) << 8 | b * 202 / max;
                }
                continue;
            }
            if (mode == REMOVE_WHITE) {
                // The small white backing is part of the flower foreground on Xiaomi's stock theme.
                if (min > 211) pixels[i] = c & 0xffffff | (a * (255 - min) / 44) << 24;
                continue;
            }
            if (mode == CAMERA) {
                // Preserve the original glass and the reflections inside the lens.
                float x = (i % side + .5f) / side - .5f, y = (i / side + .5f) / side - .505f;
                if (x*x + y*y < .0196f) continue;
            }
            if (max - min <= 35 && max < 144) {
                int v = Math.min(244, 202 + max / 2);
                pixels[i] = a << 24 | (v - 5) << 16 | (v - 2) << 8 | v;
            }
        }
    }
}

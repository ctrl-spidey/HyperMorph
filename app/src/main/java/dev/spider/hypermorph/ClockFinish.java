package dev.spider.hypermorph;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.Bundle;

/** Per-set material and digit colours. Build the paths and shaders only on a dial change. */
final class ClockFinish {
    static final int SOLID = 0, BLEND = 1, GLASS = 2, OVERLAP = 3, GRADIENT = 4, FROSTED = 5, CHROME = 6;
    static final String[] MODES = {"Solid", "Blend", "Glass", "Overlap", "Gradient", "Frosted", "Chrome"};
    private static final String[] KEYS = {"finish", "minutes", "outline"};
    private static final int[] DEFAULTS = {-1, -1, 0};

    static void read(SharedPreferences p, String prefix, Bundle b) {
        for (int i = 0; i < KEYS.length; i++) b.putInt(KEYS[i], p.getInt(prefix + KEYS[i], DEFAULTS[i]));
    }

    static void save(SharedPreferences.Editor edit, String prefix, Bundle draft) {
        int[] max = {CHROME, Faces.COLORS.length - 1, 3};
        for (int i = 0; i < KEYS.length; i++) {
            String key = KEYS[i];
            int n = Math.min(max[i], Math.max(DEFAULTS[i], draft.getInt(key, DEFAULTS[i])));
            edit.putInt(key, n).putInt(prefix + key, n);
        }
    }

    static int mode(Bundle b) {
        if (!b.getBoolean("immersive")) return GLASS;
        int n = b.getInt("finish", -1);
        return n < 0 ? (b.getInt("tint") == 0 ? GLASS : SOLID) : n;
    }

    private final Path hours = new Path(), minutes = new Path();
    private final Shader[] fills = new Shader[2];
    private int effect, minute, outline, activeMode;
    private int strokes;
    private float line;
    boolean active;

    boolean changed(Bundle b) {
        return effect != b.getInt("finish", -1) || minute != b.getInt("minutes", -1) || outline != b.getInt("outline");
    }

    private static int resolveRgb(int index) {
        if (index < 0) return index;
        if (index == 0) return 0xfff1f6ff;
        return index < Faces.COLORS.length ? Faces.COLORS[index] : 0xfff8fafc;
    }

    private static int shiftHue(int rgb, float deg, float satBoost, float valBoost) {
        float[] hsv = new float[3];
        Color.colorToHSV(rgb | 0xff000000, hsv);
        hsv[0] = (hsv[0] + deg + 360f) % 360f;
        hsv[1] = Math.max(0f, Math.min(1f, hsv[1] + satBoost));
        hsv[2] = Math.max(0f, Math.min(1f, hsv[2] * valBoost));
        return Color.HSVToColor(hsv);
    }

    private static Shader colour(int index, int otherIndex, int mode, Shader glass, Shader photo, RectF r) {
        int rgb = resolveRgb(index);
        if (mode == GLASS && index == 0) return glass;
        if (mode == GRADIENT) {
            int c0 = rgb | 0xff000000;
            int c1 = otherIndex >= 0 ? (resolveRgb(otherIndex) | 0xff000000) : shiftHue(c0, 38f, 0.14f, 0.88f);
            return new LinearGradient(r.left, r.top, r.right, r.bottom,
                new int[]{c0, lerp(c0, c1, 0.55f), c1}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        }
        if (mode == FROSTED) {
            int base = rgb & 0xffffff;
            return new LinearGradient(r.left, r.top, r.left, r.bottom,
                new int[]{0xe6000000 | mixWhite(base, 0.55f), 0xae000000 | base, 0x82000000 | mixWhite(base, 0.25f)},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
        }
        if (mode == CHROME) {
            int base = rgb & 0xffffff;
            int light = mixWhite(base, 0.72f);
            int mid = base;
            int shade = darken(base, 0.45f);
            return new LinearGradient(r.left, r.top, r.right * 0.25f + r.left * 0.75f, r.bottom,
                new int[]{0xff000000 | light, 0xff000000 | mid, 0xff000000 | shade, 0xff000000 | light, 0xff000000 | mid},
                new float[]{0f, 0.26f, 0.48f, 0.54f, 1f}, Shader.TileMode.CLAMP);
        }
        int alpha = mode == GLASS ? 125 : mode == BLEND ? 154 : mode == OVERLAP ? 188 : 255;
        int top = (rgb & 0xffffff) | (alpha << 24);
        int bottom = mode == BLEND ? (rgb & 0xffffff) | (82 << 24) : top;
        Shader tint = new LinearGradient(0, r.top, 0, r.bottom, top, bottom, Shader.TileMode.CLAMP);
        Shader base = mode == GLASS ? glass : mode == BLEND ? photo : null;
        return base == null ? tint : new ComposeShader(base, tint, PorterDuff.Mode.SRC_OVER);
    }

    private static int mixWhite(int rgb, float amt) {
        int r = (rgb >> 16) & 0xff, g = (rgb >> 8) & 0xff, b = rgb & 0xff;
        r = Math.round(r + (255 - r) * amt);
        g = Math.round(g + (255 - g) * amt);
        b = Math.round(b + (255 - b) * amt);
        return (r << 16) | (g << 8) | b;
    }

    private static int darken(int rgb, float f) {
        int r = Math.round(((rgb >> 16) & 0xff) * f);
        int g = Math.round(((rgb >> 8) & 0xff) * f);
        int b = Math.round((rgb & 0xff) * f);
        return (r << 16) | (g << 8) | b;
    }

    private static int lerp(int c0, int c1, float t) {
        int r = Math.round(Color.red(c0) + (Color.red(c1) - Color.red(c0)) * t);
        int g = Math.round(Color.green(c0) + (Color.green(c1) - Color.green(c0)) * t);
        int b = Math.round(Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * t);
        return Color.rgb(r, g, b);
    }

    void prepare(Bundle b, Path full, RectF box, boolean stacked, float split, float colon, Shader glass, Shader scene, float dp) {
        effect = b.getInt("finish", -1);
        minute = b.getInt("minutes", -1);
        outline = b.getInt("outline");
        active = b.getBoolean("immersive") && (b.getInt("musicAccent") != 0 || b.getInt("adaptive") == 1 || effect >= 0 || minute >= 0 || outline != 0);
        fills[0] = fills[1] = null;
        if (!active) return;
        int layout = b.getInt("layout", b.getInt("face"));
        boolean digital = Faces.split(layout);
        int mode = mode(b);
        if (!digital && mode == OVERLAP) mode = SOLID;
        activeMode = mode;
        boolean overlap = mode == OVERLAP;
        strokes = digital ? outline : (outline == 0 ? 0 : 3);
        int hour = b.getInt("adaptive") == 1 ? b.getInt("autoColor", 0) : b.getInt("tint");
        if (b.getInt("musicAccent") != 0) hour = b.getInt("musicAccent");
        fills[0] = colour(hour, minute, mode, glass, scene, box);
        fills[1] = minute < 0 ? fills[0] : colour(minute, hour, mode, glass, scene, box);
        hours.set(full);
        minutes.rewind();
        line = Math.max(dp * 1.4f, Math.min(dp * 3.5f, box.height() * (stacked ? .003f : .006f)));
        if (!digital) return;
        if (minute < 0 && !overlap && (outline == 0 || outline == 3)) return;

        // Keep the colon with the hours. Overlap omits the separator.
        float gap = stacked ? 0 : colon;
        float firstEnd = split + (overlap ? -gap : gap);
        float secondStart = split + gap;
        RectF a = new RectF(box), z = new RectF(box);
        a.inset(-10 * dp, -10 * dp);
        z.set(a);
        if (stacked) {
            a.bottom = firstEnd;
            z.top = secondStart;
        } else {
            a.right = firstEnd;
            z.left = secondStart;
        }
        Path clip = new Path();
        clip.addRect(a, Path.Direction.CW);
        boolean ok = hours.op(full, clip, Path.Op.INTERSECT);
        clip.rewind();
        clip.addRect(z, Path.Direction.CW);
        if (!ok || !minutes.op(full, clip, Path.Op.INTERSECT) || hours.isEmpty() || minutes.isEmpty()) {
            hours.set(full);
            minutes.rewind();
            return;
        }
        if (overlap) {
            hours.computeBounds(a, true);
            minutes.computeBounds(z, true);
            float shift = stacked ? (z.top - a.bottom + box.height() * .072f) / 2 : (z.left - a.right + box.width() * .046f) / 2;
            hours.offset(stacked ? 0 : shift, stacked ? shift : 0);
            minutes.offset(stacked ? 0 : -shift, stacked ? -shift : 0);
        }
    }

    void draw(Canvas c, Paint paint) {
        paint.clearShadowLayer();
        paint.setColor(Color.WHITE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(line);
        for (int i = 0; i < 2; i++) {
            Path part = i == 0 ? hours : minutes;
            if (part.isEmpty()) continue;
            boolean hollow = (strokes & (1 << i)) != 0;
            paint.setStyle(hollow ? Paint.Style.STROKE : Paint.Style.FILL);
            paint.setShader(fills[i]);
            paint.setShadowLayer(line, 0, line * .35f, activeMode == FROSTED ? 0x45000000 : 0x73000000);
            c.drawPath(part, paint);
            paint.clearShadowLayer();
            // Subtle crisp specular edge highlight on Frosted & Chrome finishes.
            if (!hollow && (activeMode == FROSTED || activeMode == CHROME)) {
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, line * (activeMode == FROSTED ? 0.55f : 0.35f)));
                paint.setColor(activeMode == FROSTED ? 0x99ffffff : 0xb8ffffff);
                c.drawPath(part, paint);
                paint.setStrokeWidth(line);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
    }
}

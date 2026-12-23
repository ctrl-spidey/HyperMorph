package dev.spider.hypermorph;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Bundle;

final class QuickActions {
    static final String[] names = {
        "Off", "Camera", "Clock", "Calculator", "Notes", "Weather", "Gallery", "Music", "Settings"
    };
    static final String[] packages = {
        "", "com.android.camera", "com.android.deskclock", "com.miui.calculator",
        "com.miui.notes", "com.miui.weather2", "com.miui.gallery", "com.miui.player", "com.android.settings"
    };

    private static ColorFilter monoFilterCache;
    private static ColorFilter monoFilter() {
        if (monoFilterCache == null) {
            ColorMatrix sat = new ColorMatrix();
            sat.setSaturation(0f);
            ColorMatrix lift = new ColorMatrix(new float[]{
                1.15f, 0, 0, 0, 26f,
                0, 1.15f, 0, 0, 26f,
                0, 0, 1.15f, 0, 26f,
                0, 0, 0, 0.92f, 0
            });
            sat.postConcat(lift);
            monoFilterCache = new ColorMatrixColorFilter(sat);
        }
        return monoFilterCache;
    }

    private final Paint p = new Paint(3);
    private final RectF[] hit = {new RectF(), new RectF()};
    private final Drawable[] icons = new Drawable[2];
    private final int[] ids = new int[2];
    private final Shader[] fills = new Shader[2];
    private float lastW, lastH;
    private boolean lastMono;

    void draw(Canvas c, Context ctx, Bundle b, int w, int h) {
        float u = Math.min(h / 800f, w / 440f), r = 27 * u;
        boolean mono = b.getInt("shortcutMono", 0) != 0;
        boolean sizeChanged = w != lastW || h != lastH || mono != lastMono;
        if (sizeChanged) {
            lastW = w;
            lastH = h;
            lastMono = mono;
            fills[0] = fills[1] = null;
        }
        for (int i = 0; i < 2; i++) {
            int id = b.getInt(i == 0 ? "shortcutL" : "shortcutR");
            hit[i].setEmpty();
            if (id <= 0 || id >= packages.length || !b.getBoolean("immersive")) continue;
            if (ids[i] != id) {
                ids[i] = id;
                icons[i] = null;
                try {
                    icons[i] = ctx.getPackageManager().getApplicationIcon(packages[id]).mutate();
                } catch (Exception ignored) {}
            }
            if (icons[i] == null) continue;
            float x = i == 0 ? 62 * u : w - 62 * u, y = h - 58 * u;
            hit[i].set(x - r, y - r, x + r, y + r);
            if (fills[i] == null) {
                fills[i] = new LinearGradient(x, y - r, x, y + r,
                    mono ? 0x62323640 : 0x99171921, mono ? 0x8015171c : 0xaa11131a, Shader.TileMode.CLAMP);
            }
            // Frosted HyperOS shortcut pill with subtle top-lit rim.
            p.setStyle(Paint.Style.FILL);
            p.setShader(fills[i]);
            c.drawCircle(x, y, r, p);
            p.setShader(null);
            p.setColor(mono ? 0x70ffffff : 0x55ffffff);
            p.setStrokeWidth(Math.max(1f, u));
            p.setStyle(Paint.Style.STROKE);
            c.drawCircle(x, y, r, p);
            p.setStyle(Paint.Style.FILL);
            int a = Math.round(16 * u);
            icons[i].setColorFilter(mono ? monoFilter() : null);
            icons[i].setBounds((int) x - a, (int) y - a, (int) x + a, (int) y + a);
            icons[i].draw(c);
        }
    }

    int at(float x, float y) {
        for (int i = 0; i < 2; i++) if (hit[i].contains(x, y)) return ids[i];
        return 0;
    }
}

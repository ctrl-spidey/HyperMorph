package dev.spider.hypermorph.fx;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import dev.spider.hypermorph.fx.xp.XC_MethodHook;
import dev.spider.hypermorph.fx.xp.XposedBridge;
import dev.spider.hypermorph.fx.xp.XposedHelpers;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * High-performance runtime third-party icon pack loader for HyperOS 3 Java launcher (com.miui.home).
 * Loads icons directly from any user-installed ADW/Nova/Lawnchair/Apex icon pack APK
 * (e.g. HyperDark, Lawnicons, Nothing, etc.) via appfilter.xml with zero bundled assets.
 *
 * Performance:
 *  - Single-pass index-based appfilter.xml parser (zero regex churn on 1.4 MB+ packs)
 *  - 256-entry ConstantState cache covering BOTH themed pack icons and masked unthemed icons
 *    (avoids repeat PNG decodes & getIdentifier() table scans while sharing underlying bitmaps)
 *  - Minute-cached dayOfMonth (zero Calendar allocations per icon lookup)
 *  - Reused offscreen scratch buffer in applyMask()
 */
public final class IconPack {
    private static final String TAG = "HyperMorph.IconPack";
    private static final int DRAWABLE_CACHE_LIMIT = 256;
    private static final int MASK_CACHE_LIMIT = 256;

    public static final String[] ACTIONS = {
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "ch.deletescape.lawnchair.ICONPACK",
        "com.anddoes.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.fede.launcher.THEME_ICONPACK",
        "com.teslacoilsw.launcher.THEME"
    };

    public static final class PackEntry {
        public final String pkg;
        public final String label;
        public final Drawable icon;

        PackEntry(String pkg, String label, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
        }
    }

    static final class FilterData {
        final Map<String, String> items = new HashMap<>(4096);
        final Map<String, String> pkgItems = new HashMap<>(2048);
        final Map<String, String> calendars = new HashMap<>(128);
        final Map<String, String> pkgCalendars = new HashMap<>(64);
        final List<String> iconBacks = new ArrayList<>(4);
        String iconMask;
        String iconUpon;
        float scale = 1.0f;

        String resolve(String pkg, String cls, int dayOfMonth) {
            if (pkg == null) return null;
            String pkgLow = pkg.toLowerCase(Locale.ROOT);
            if (cls != null) {
                String key = "componentinfo{" + pkgLow + "/" + cls.toLowerCase(Locale.ROOT) + "}";
                String cal = calendars.get(key);
                if (cal != null) return cal + dayOfMonth;
                String item = items.get(key);
                if (item != null) return item;
            }
            String pCal = pkgCalendars.get(pkgLow);
            if (pCal != null) return pCal + dayOfMonth;
            return pkgItems.get(pkgLow);
        }
    }

    private static final ThreadLocal<Boolean> BUSY = new ThreadLocal<>();
    private static final Map<String, Drawable.ConstantState> DRAWABLE_CACHE =
        new LinkedHashMap<>(DRAWABLE_CACHE_LIMIT, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, Drawable.ConstantState> eldest) {
                return size() > DRAWABLE_CACHE_LIMIT;
            }
        };
    private static final Map<String, Drawable.ConstantState> MASK_CACHE =
        new LinkedHashMap<>(MASK_CACHE_LIMIT, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, Drawable.ConstantState> eldest) {
                return size() > MASK_CACHE_LIMIT;
            }
        };
    private static final Map<String, Integer> RES_CACHE = new HashMap<>(512);
    private static final Object MASK_LOCK = new Object();
    private static Bitmap scratchFg;
    private static Canvas scratchCanvas;
    private static Paint drawPaint;
    private static Paint maskPaint;
    private static Rect fullRect;

    private static long dayMinute = -1L;
    private static int cachedDay = 1;

    private static String packPkg;
    private static Resources packRes;
    private static FilterData filter;
    private static boolean fallbackDark;
    private static boolean maskUnthemed;
    private static List<Bitmap> backBmps;
    private static Bitmap maskBmp;
    private static boolean maskIsDstOut = true;
    private static Bitmap uponBmp;
    private static boolean warned;

    private IconPack() {}

    /** Lists all installed third-party icon packs visible via manifest queries. */
    public static List<PackEntry> findInstalled(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Map<String, PackEntry> found = new TreeMap<>();
        for (String action : ACTIONS) {
            try {
                List<ResolveInfo> list = pm.queryIntentActivities(new Intent(action), 0);
                if (list == null) continue;
                for (ResolveInfo ri : list) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || found.containsKey(pkg) || pkg.equals(ctx.getPackageName())) continue;
                    CharSequence labelCs = ri.loadLabel(pm);
                    String label = labelCs == null ? pkg : labelCs.toString().trim();
                    Drawable icon = null;
                    try { icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
                    found.put(pkg, new PackEntry(pkg, label.isEmpty() ? pkg : label, icon));
                }
            } catch (Throwable ignored) {}
        }
        List<PackEntry> out = new ArrayList<>(found.values());
        Collections.sort(out, Comparator.comparing(e -> e.label.toLowerCase(Locale.ROOT)));
        return out;
    }

    static void clearCache() {
        synchronized (DRAWABLE_CACHE) { DRAWABLE_CACHE.clear(); }
        synchronized (MASK_CACHE) { MASK_CACHE.clear(); }
        synchronized (RES_CACHE) { RES_CACHE.clear(); }
        synchronized (MASK_LOCK) {
            scratchCanvas = null;
            scratchFg = null;
        }
    }

    static void install(Context ctx, ClassLoader cl, String pkg,
                        boolean darkFallback, boolean darkLive, boolean useMask) {
        packPkg = pkg;
        fallbackDark = darkFallback;
        maskUnthemed = useMask;
        clearCache();
        backBmps = null;
        maskBmp = null;
        uponBmp = null;
        dayMinute = -1L;

        try {
            packRes = ctx.getPackageManager().getResourcesForApplication(pkg);
            filter = loadAppFilter(packRes, pkg);
            if (!fallbackDark && maskUnthemed && filter != null) loadMaskAssets();
        } catch (Throwable t) {
            android.util.Log.w(TAG, "Failed loading icon pack " + pkg, t);
            filter = null;
            packRes = null;
        }

        if (fallbackDark) {
            DarkIcons.prepare(cl, darkLive);
        }

        Class<?> provider = XposedHelpers.findClass("com.miui.home.launcher.IconProvider", cl);
        XposedBridge.hookAllMethods(provider, "getActivityIcon", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.hasThrowable()) return;
                if (Boolean.TRUE.equals(BUSY.get())) return;
                BUSY.set(Boolean.TRUE);
                try {
                    LauncherActivityInfo info = p.args.length > 0 && p.args[0] instanceof LauncherActivityInfo a ? a : null;
                    ComponentName cn = info == null ? null : info.getComponentName();
                    Drawable stock = p.getResult() instanceof Drawable d ? d : null;
                    Drawable out = resolveDrawable(ctx, cn == null ? null : cn.getPackageName(),
                        cn == null ? null : cn.getClassName(), stock, info);
                    if (out != null && out != stock) p.setResult(out);
                } catch (Throwable t) {
                    if (!warned) { warned = true; android.util.Log.w(TAG, "getActivityIcon", t); }
                } finally {
                    BUSY.set(Boolean.FALSE);
                }
            }
        });

        XposedBridge.hookAllMethods(provider, "getRawIcon", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.hasThrowable()) return;
                if (Boolean.TRUE.equals(BUSY.get())) return;
                BUSY.set(Boolean.TRUE);
                try {
                    String pName = p.args.length > 0 && p.args[0] instanceof String s ? s : null;
                    Drawable stock = p.getResult() instanceof Drawable d ? d : null;
                    Drawable out = resolveDrawable(ctx, pName, null, stock, null);
                    if (out != null && out != stock) p.setResult(out);
                } catch (Throwable t) {
                    if (!warned) { warned = true; android.util.Log.w(TAG, "getRawIcon", t); }
                } finally {
                    BUSY.set(Boolean.FALSE);
                }
            }
        });

        int count = filter == null ? 0 : filter.items.size();
        android.util.Log.i(TAG, "Installed icon pack 0.33.2 " + pkg + " (" + count + " entries, darkFallback=" + darkFallback + ", mask=" + useMask + ")");
    }

    private static int todayDayOfMonth() {
        long min = System.currentTimeMillis() / 60_000L;
        if (min != dayMinute) {
            dayMinute = min;
            cachedDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH);
        }
        return cachedDay;
    }

    private static FilterData loadAppFilter(Resources res, String pkg) {
        try (InputStream in = res.getAssets().open("appfilter.xml")) {
            FilterData fd = parseAppFilter(readUtf8(in));
            if (!fd.items.isEmpty() || !fd.calendars.isEmpty()) return fd;
        } catch (Throwable ignored) {}

        try {
            int id = res.getIdentifier("appfilter", "xml", pkg);
            if (id != 0) {
                try (XmlResourceParser parser = res.getXml(id)) {
                    FilterData fd = new FilterData();
                    int ev = parser.getEventType();
                    while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                        if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                            String tag = parser.getName();
                            if ("item".equalsIgnoreCase(tag)) {
                                putItem(fd, parser.getAttributeValue(null, "component"), parser.getAttributeValue(null, "drawable"));
                            } else if ("calendar".equalsIgnoreCase(tag)) {
                                putCalendar(fd, parser.getAttributeValue(null, "component"), parser.getAttributeValue(null, "prefix"));
                            } else if ("iconback".equalsIgnoreCase(tag)) {
                                for (int i = 0; i < parser.getAttributeCount(); i++) {
                                    String v = parser.getAttributeValue(i);
                                    if (v != null && !v.trim().isEmpty()) fd.iconBacks.add(v.trim());
                                }
                            } else if ("iconmask".equalsIgnoreCase(tag)) {
                                String v = parser.getAttributeValue(null, "img1");
                                if (v == null) v = parser.getAttributeValue(null, "img");
                                if (v != null && !v.trim().isEmpty()) fd.iconMask = v.trim();
                            } else if ("iconupon".equalsIgnoreCase(tag)) {
                                String v = parser.getAttributeValue(null, "img1");
                                if (v == null) v = parser.getAttributeValue(null, "img");
                                if (v != null && !v.trim().isEmpty()) fd.iconUpon = v.trim();
                            } else if ("scale".equalsIgnoreCase(tag)) {
                                try {
                                    String v = parser.getAttributeValue(null, "factor");
                                    if (v != null) fd.scale = Math.max(0.45f, Math.min(1.2f, Float.parseFloat(v.trim())));
                                } catch (NumberFormatException ignored) {}
                            }
                        }
                        ev = parser.next();
                    }
                    return fd;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Single-pass index-based appfilter.xml parser (zero regex allocations).
     * Handles 1.4 MB+ icon packs in a few milliseconds cleanly.
     */
    static FilterData parseAppFilter(String xml) {
        FilterData fd = new FilterData();
        if (xml == null || xml.isEmpty()) return fd;
        int len = xml.length();
        int i = 0;
        while (i < len) {
            int lt = xml.indexOf('<', i);
            if (lt < 0 || lt + 1 >= len) break;
            char next = xml.charAt(lt + 1);
            if (next == '!' && lt + 3 < len && xml.charAt(lt + 2) == '-' && xml.charAt(lt + 3) == '-') {
                int end = xml.indexOf("-->", lt + 4);
                if (end < 0) break;
                i = end + 3;
                continue;
            }
            if (next == '?' || next == '/' || next == '!') {
                int gt = xml.indexOf('>', lt + 1);
                if (gt < 0) break;
                i = gt + 1;
                continue;
            }
            int gt = xml.indexOf('>', lt + 1);
            if (gt < 0) break;

            int nameEnd = lt + 1;
            while (nameEnd < gt) {
                char ch = xml.charAt(nameEnd);
                if (ch <= ' ' || ch == '/') break;
                nameEnd++;
            }
            int tagLen = nameEnd - (lt + 1);
            char first = Character.toLowerCase(next);
            if ((first == 'i' || first == 'c' || first == 's') && tagLen >= 4 && tagLen <= 8) {
                String tag = xml.substring(lt + 1, nameEnd).toLowerCase(Locale.ROOT);
                if ("item".equals(tag) || "calendar".equals(tag) || "iconback".equals(tag)
                    || "iconmask".equals(tag) || "iconupon".equals(tag) || "scale".equals(tag)) {
                    parseTagAttrs(fd, tag, xml, nameEnd, gt);
                }
            }
            i = gt + 1;
        }
        return fd;
    }

    private static void parseTagAttrs(FilterData fd, String tag, String xml, int start, int end) {
        String comp = null, drawable = null, prefix = null, img = null, factor = null;
        int p = start;
        while (p < end) {
            while (p < end && xml.charAt(p) <= ' ') p++;
            if (p >= end || xml.charAt(p) == '/') break;
            int kStart = p;
            while (p < end) {
                char ch = xml.charAt(p);
                if (ch == '=' || ch <= ' ' || ch == '/') break;
                p++;
            }
            int kEnd = p;
            while (p < end && xml.charAt(p) <= ' ') p++;
            if (p >= end || xml.charAt(p) != '=') continue;
            p++;
            while (p < end && xml.charAt(p) <= ' ') p++;
            if (p >= end) break;
            char q = xml.charAt(p);
            if (q != '"' && q != '\'') continue;
            p++;
            int vStart = p;
            int vEnd = xml.indexOf(q, vStart);
            if (vEnd < 0 || vEnd > end) break;
            p = vEnd + 1;

            int kLen = kEnd - kStart;
            if (kLen <= 0 || vEnd <= vStart) continue;
            String val = xml.substring(vStart, vEnd).trim();
            if (val.isEmpty()) continue;

            if (kLen == 9 && xml.regionMatches(true, kStart, "component", 0, 9)) comp = val;
            else if (kLen == 8 && xml.regionMatches(true, kStart, "drawable", 0, 8)) drawable = val;
            else if (kLen == 6 && xml.regionMatches(true, kStart, "prefix", 0, 6)) prefix = val;
            else if (kLen == 6 && xml.regionMatches(true, kStart, "factor", 0, 6)) factor = val;
            else if (kLen >= 3 && xml.regionMatches(true, kStart, "img", 0, 3)) {
                if ("iconback".equals(tag)) fd.iconBacks.add(val);
                else if (img == null) img = val;
            }
        }
        if ("item".equals(tag)) putItem(fd, comp, drawable);
        else if ("calendar".equals(tag)) putCalendar(fd, comp, prefix);
        else if ("iconmask".equals(tag) && img != null) fd.iconMask = img;
        else if ("iconupon".equals(tag) && img != null) fd.iconUpon = img;
        else if ("scale".equals(tag) && factor != null) {
            try { fd.scale = Math.max(0.45f, Math.min(1.2f, Float.parseFloat(factor))); }
            catch (NumberFormatException ignored) {}
        }
    }

    private static void putItem(FilterData fd, String comp, String drawable) {
        if (comp == null || drawable == null || drawable.isEmpty()) return;
        String key = comp.trim().toLowerCase(Locale.ROOT);
        fd.items.put(key, drawable.trim());
        int brace = key.indexOf("componentinfo{");
        if (brace >= 0) {
            int pStart = brace + 14;
            int slash = key.indexOf('/', pStart);
            if (slash > pStart) {
                String p = key.substring(pStart, slash);
                if (!fd.pkgItems.containsKey(p)) fd.pkgItems.put(p, drawable.trim());
            }
        }
    }

    private static void putCalendar(FilterData fd, String comp, String prefix) {
        if (comp == null || prefix == null || prefix.isEmpty()) return;
        String key = comp.trim().toLowerCase(Locale.ROOT);
        fd.calendars.put(key, prefix.trim());
        int brace = key.indexOf("componentinfo{");
        if (brace >= 0) {
            int pStart = brace + 14;
            int slash = key.indexOf('/', pStart);
            if (slash > pStart) {
                String p = key.substring(pStart, slash);
                if (!fd.pkgCalendars.containsKey(p)) fd.pkgCalendars.put(p, prefix.trim());
            }
        }
    }

    private static Drawable resolveDrawable(Context ctx, String pkg, String cls, Drawable stock, LauncherActivityInfo info) {
        if (filter != null && packRes != null && pkg != null) {
            String resName = filter.resolve(pkg, cls, todayDayOfMonth());
            if (resName != null) {
                Drawable packIcon = loadPackDrawable(ctx, resName);
                if (packIcon != null) return packIcon;
            }
        }
        if (stock == null) return null;
        String darkKey = cls != null ? (pkg + "/" + cls) : ("raw:" + pkg);
        if (fallbackDark) {
            return DarkIcons.transform(ctx, info, darkKey, stock);
        }
        if (maskUnthemed && filter != null && (maskBmp != null || (backBmps != null && !backBmps.isEmpty()))) {
            return applyMask(ctx, darkKey, stock);
        }
        return stock;
    }

    private static Drawable loadPackDrawable(Context ctx, String name) {
        Resources res = ctx.getResources();
        synchronized (DRAWABLE_CACHE) {
            Drawable.ConstantState cs = DRAWABLE_CACHE.get(name);
            if (cs != null) return cs.newDrawable(res);
        }
        int id;
        synchronized (RES_CACHE) {
            Integer cached = RES_CACHE.get(name);
            if (cached != null) id = cached;
            else {
                id = packRes.getIdentifier(name, "drawable", packPkg);
                RES_CACHE.put(name, id);
            }
        }
        if (id == 0) return null;
        Drawable loaded = null;
        try {
            loaded = packRes.getDrawableForDensity(id, res.getDisplayMetrics().densityDpi, null);
        } catch (Throwable ignored) {
            try { loaded = packRes.getDrawable(id, null); } catch (Throwable ignored2) {}
        }
        if (loaded == null) return null;
        Drawable.ConstantState cs = loaded.getConstantState();
        if (cs != null) {
            synchronized (DRAWABLE_CACHE) { DRAWABLE_CACHE.put(name, cs); }
        }
        return loaded;
    }

    private static void loadMaskAssets() {
        if (packRes == null || filter == null) return;
        backBmps = new ArrayList<>();
        for (String name : filter.iconBacks) {
            Bitmap b = loadMaskBitmap(name);
            if (b != null) backBmps.add(b);
        }
        if (filter.iconMask != null) {
            maskBmp = loadMaskBitmap(filter.iconMask);
            if (maskBmp != null) {
                int w = maskBmp.getWidth(), h = maskBmp.getHeight();
                int cornerA = (maskBmp.getPixel(0, 0) >>> 24) & 0xFF;
                int centerA = (maskBmp.getPixel(w / 2, h / 2) >>> 24) & 0xFF;
                maskIsDstOut = shouldUseDstOut(centerA, cornerA);
            }
        }
        if (filter.iconUpon != null) uponBmp = loadMaskBitmap(filter.iconUpon);
    }

    /** Standard ADW/Nova/HyperDark iconmask is opaque on outer corners and transparent in center (DST_OUT). */
    static boolean shouldUseDstOut(int centerAlpha, int cornerAlpha) {
        return centerAlpha < cornerAlpha;
    }

    private static Bitmap loadMaskBitmap(String name) {
        try {
            int id = packRes.getIdentifier(name, "drawable", packPkg);
            if (id == 0) return null;
            Drawable d = packRes.getDrawable(id, null);
            if (d == null) return null;
            if (d instanceof BitmapDrawable bd && bd.getBitmap() != null) return bd.getBitmap();
            int s = 192;
            Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, s, s);
            d.draw(c);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Drawable applyMask(Context ctx, String key, Drawable stock) {
        Resources res = ctx.getResources();
        synchronized (MASK_CACHE) {
            Drawable.ConstantState cs = MASK_CACHE.get(key);
            if (cs != null) return cs.newDrawable(res);
        }
        try {
            int s = 192;
            Bitmap result = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            synchronized (MASK_LOCK) {
                if (drawPaint == null) {
                    drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                }
                if (fullRect == null) fullRect = new Rect(0, 0, s, s);
                if (scratchFg == null || scratchFg.isRecycled()) {
                    scratchFg = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
                    scratchCanvas = new Canvas(scratchFg);
                }
                Canvas c = new Canvas(result);
                Bitmap back = (backBmps != null && !backBmps.isEmpty())
                    ? backBmps.get(Math.floorMod(key.hashCode(), backBmps.size())) : null;
                if (back != null) c.drawBitmap(back, null, fullRect, drawPaint);

                scratchFg.eraseColor(Color.TRANSPARENT);
                float sc = filter == null ? 0.74f : filter.scale;
                int scaled = Math.max(1, Math.round(s * sc));
                int pad = (s - scaled) / 2;
                DarkLayers.draw(stock, scratchCanvas, pad, pad + scaled);

                if (maskBmp != null) {
                    if (maskPaint == null) {
                        maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    }
                    maskPaint.setXfermode(new PorterDuffXfermode(maskIsDstOut ? PorterDuff.Mode.DST_OUT : PorterDuff.Mode.DST_IN));
                    scratchCanvas.drawBitmap(maskBmp, null, fullRect, maskPaint);
                }
                c.drawBitmap(scratchFg, 0, 0, drawPaint);
                if (uponBmp != null) c.drawBitmap(uponBmp, null, fullRect, drawPaint);
            }
            BitmapDrawable out = new BitmapDrawable(res, result);
            Drawable.ConstantState cs = out.getConstantState();
            if (cs != null) {
                synchronized (MASK_CACHE) { MASK_CACHE.put(key, cs); }
            }
            return out;
        } catch (Throwable ignored) {
            return stock;
        }
    }

    private static String readUtf8(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(32768);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
        return out.toString(StandardCharsets.UTF_8.name());
    }
}

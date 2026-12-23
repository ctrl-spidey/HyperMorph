package dev.spider.hypermorph;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.*;
import android.util.LruCache;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.*;

/** Curated catalog of built-in HyperOS wallpapers under /product/media/wallpaper/. */
final class Wallpapers {
    static final String DIR = "/product/media/wallpaper/";
    static final String[] CATEGORIES = {
        "All", "Depth", "Classic", "Nature", "Dreamscapes", "Magazine", "Eastern", "Rhombus", "Soft Light"
    };

    static final class Entry {
        final String relPath;
        final String maskPath;
        final String category;
        final String label;

        Entry(String relPath, String maskPath, String category, String label) {
            this.relPath = relPath;
            this.maskPath = maskPath;
            this.category = category;
            this.label = label;
        }

        File file() { return new File(DIR + relPath); }
        boolean hasMask() { return maskPath != null && new File(DIR + maskPath).isFile(); }
    }

    private static final String[][] RAW = {
        // Classic (OS 3)
        {"sysui_editor_wallpaper_group/os3_classic/classic01.jpg", "Classic", "Classic 1"},
        {"sysui_editor_wallpaper_group/os3_classic/classic02.jpg", "Classic", "Classic 2"},
        {"sysui_editor_wallpaper_group/os3_classic/classic03.jpg", "Classic", "Classic 3"},
        {"sysui_editor_wallpaper_group/os3_classic/classic04.jpg", "Classic", "Classic 4"},
        {"sysui_editor_wallpaper_group/os3_classic/classic05.jpg", "Classic", "Classic 5"},
        // Natural Texture (all with _MASK.jpg depth cutouts)
        {"wallpaper_group/02_NaturalTexture/NaturalTexture001.jpg", "Nature", "Nature 1"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture002.jpg", "Nature", "Nature 2"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture003.jpg", "Nature", "Nature 3"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture004.jpg", "Nature", "Nature 4"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture005.jpg", "Nature", "Nature 5"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture006.jpg", "Nature", "Nature 6"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture007.jpg", "Nature", "Nature 7"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture008.jpg", "Nature", "Nature 8"},
        {"wallpaper_group/02_NaturalTexture/NaturalTexture009.jpg", "Nature", "Nature 9"},
        // Petros Koublis Dreamscapes (all with _MASK.jpg depth cutouts)
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis01.jpg", "Dreamscapes", "Dream 1"},
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis02.jpg", "Dreamscapes", "Dream 2"},
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis03.jpg", "Dreamscapes", "Dream 3"},
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis04.jpg", "Dreamscapes", "Dream 4"},
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis05.jpg", "Dreamscapes", "Dream 5"},
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis06.jpg", "Dreamscapes", "Dream 6"},
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis07.jpg", "Dreamscapes", "Dream 7"},
        {"wallpaper_group/03_PetrosKoublis/PetrosKoublis08.jpg", "Dreamscapes", "Dream 8"},
        // Magazine
        {"sysui_editor_wallpaper_group/01_magazine/magazine01.jpg", "Magazine", "Magazine 1"},
        {"sysui_editor_wallpaper_group/01_magazine/magazine02.jpg", "Magazine", "Magazine 2"},
        {"sysui_editor_wallpaper_group/01_magazine/magazine03.jpg", "Magazine", "Magazine 3"},
        {"sysui_editor_wallpaper_group/01_magazine/magazine04.jpg", "Magazine", "Magazine 4"},
        {"sysui_editor_wallpaper_group/01_magazine/magazine05.jpg", "Magazine", "Magazine 5"},
        // Eastern aesthetics
        {"sysui_editor_wallpaper_group/02_east/east01.jpg", "Eastern", "Eastern 1"},
        {"sysui_editor_wallpaper_group/02_east/east02.jpg", "Eastern", "Eastern 2"},
        {"sysui_editor_wallpaper_group/02_east/east04.jpg", "Eastern", "Eastern 4"},
        {"sysui_editor_wallpaper_group/02_east/east05.jpg", "Eastern", "Eastern 5"},
        {"sysui_editor_wallpaper_group/02_east/east06.jpg", "Eastern", "Eastern 6"},
        {"sysui_editor_wallpaper_group/02_east/east07.jpg", "Eastern", "Eastern 7"},
        {"sysui_editor_wallpaper_group/02_east/east08.jpg", "Eastern", "Eastern 8"},
        // Rhombus
        {"sysui_editor_wallpaper_group/00_rhombus/rhombus01.jpg", "Rhombus", "Rhombus 1"},
        {"sysui_editor_wallpaper_group/00_rhombus/rhombus02.jpg", "Rhombus", "Rhombus 2"},
        {"sysui_editor_wallpaper_group/00_rhombus/rhombus03.jpg", "Rhombus", "Rhombus 3"},
        {"sysui_editor_wallpaper_group/00_rhombus/rhombus04.jpg", "Rhombus", "Rhombus 4"},
        {"sysui_editor_wallpaper_group/00_rhombus/rhombus05.jpg", "Rhombus", "Rhombus 5"},
        {"sysui_editor_wallpaper_group/00_rhombus/rhombus06.jpg", "Rhombus", "Rhombus 6"},
        {"sysui_editor_wallpaper_group/00_rhombus/rhombus07.jpg", "Rhombus", "Rhombus 7"},
        // Soft Light
        {"wallpaper_group/00_SoftLight/SoftLight01.png", "Soft Light", "Soft 1"},
        {"wallpaper_group/00_SoftLight/SoftLight02.png", "Soft Light", "Soft 2"},
        {"wallpaper_group/00_SoftLight/SoftLight03.png", "Soft Light", "Soft 3"},
        {"wallpaper_group/00_SoftLight/SoftLight04.png", "Soft Light", "Soft 4"},
        {"wallpaper_group/00_SoftLight/SoftLight05.png", "Soft Light", "Soft 5"},
        {"wallpaper_group/00_SoftLight/SoftLight06.png", "Soft Light", "Soft 6"},
        {"wallpaper_group/00_SoftLight/SoftLight07.png", "Soft Light", "Soft 7"}
    };

    private static List<Entry> allCache;
    private static final LruCache<String, Bitmap> thumbs = new LruCache<>(64) {
        @Override protected int sizeOf(String key, Bitmap value) { return 1; }
    };

    static String findMask(String relPath) {
        if (relPath == null || relPath.length() < 5) return null;
        String base = relPath.substring(0, relPath.length() - 4);
        String upper = base + "_MASK.jpg";
        if (new File(DIR + upper).isFile()) return upper;
        String lower = base + "_mask.jpg";
        if (new File(DIR + lower).isFile()) return lower;
        return null;
    }

    static synchronized List<Entry> all() {
        if (allCache != null) return allCache;
        ArrayList<Entry> list = new ArrayList<>(RAW.length);
        for (String[] row : RAW) {
            File f = new File(DIR + row[0]);
            if (f.isFile()) {
                list.add(new Entry(row[0], findMask(row[0]), row[1], row[2]));
            }
        }
        allCache = Collections.unmodifiableList(list);
        return allCache;
    }

    static List<Entry> inCategory(String category) {
        List<Entry> source = all();
        if (category == null || "All".equals(category)) return source;
        ArrayList<Entry> out = new ArrayList<>();
        for (Entry e : source) {
            if ("Depth".equals(category)) {
                if (e.hasMask()) out.add(e);
            } else if (category.equals(e.category)) {
                out.add(e);
            }
        }
        return out;
    }

    static Bitmap thumb(Entry entry, int targetWidth) {
        if (entry == null) return null;
        String key = entry.relPath + "@" + targetWidth;
        Bitmap cached = thumbs.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap decoded = decodeSampled(DIR + entry.relPath, targetWidth, Math.round(targetWidth * 1.5f));
        if (decoded != null) thumbs.put(key, decoded);
        return decoded;
    }

    static Bitmap decodePreview(String relPath, int maxDim) {
        return decodeSampled(DIR + relPath, maxDim, maxDim);
    }

    private static Bitmap decodeSampled(String path, int reqW, int reqH) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= reqW && o.outHeight / (sample * 2) >= reqH) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(path, o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bitmap loadMaskAlpha(Entry entry) {
        if (entry == null || entry.maskPath == null) return null;
        File f = new File(DIR + entry.maskPath);
        if (!f.isFile()) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            Bitmap raw = BitmapFactory.decodeFile(f.getPath(), o);
            if (raw == null) return null;
            int size = DepthMask.SIZE;
            Bitmap alpha = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8);
            int[] pixels = new int[size * size];
            Bitmap scaled = Bitmap.createScaledBitmap(raw, size, size, true);
            scaled.getPixels(pixels, 0, size, 0, 0, size, size);
            byte[] out = new byte[size * size];
            for (int i = 0; i < pixels.length; i++) {
                int c = pixels[i];
                int a = (c >>> 24) & 0xff;
                // Shipped *_MASK.jpg files encode foreground opacity in luminance.
                int lum = (((c >> 16) & 0xff) * 30 + ((c >> 8) & 0xff) * 59 + (c & 0xff) * 11) / 100;
                out[i] = (byte) (a < 250 ? a : lum);
            }
            alpha.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(out));
            if (scaled != raw) scaled.recycle();
            raw.recycle();
            return alpha;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean applyLockWallpaper(Context ctx, Entry entry) {
        if (ctx == null || entry == null || !entry.file().isFile()) return false;
        try (InputStream in = new FileInputStream(entry.file())) {
            WallpaperManager.getInstance(ctx).setStream(in, null, true, WallpaperManager.FLAG_LOCK);
            return true;
        } catch (Throwable t) {
            android.util.Log.w("HyperMorph", "Apply wallpaper failed", t);
            return false;
        }
    }
}

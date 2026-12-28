package dev.spider.hypermorph.fx;

import java.util.Arrays;

/** Check the foreground recipes with synthetic Xiaomi-style adaptive layers. */
public final class DarkLayersTest {
    private static final int S = 96;
    private static int[] fill(int c) {
        int[] pixels = new int[S*S];
        Arrays.fill(pixels, c);
        return pixels;
    }

    private static int[] glyph(int ink) {
        int[] pixels = fill(0);
        for (int y = 24; y < 72; y++) Arrays.fill(pixels, y*S + 24, y*S + 72, ink);
        return pixels;
    }

    private static int[] theme(String pkg, int color, int[] pixels) {
        DarkIcons.PlateStats stats = DarkIcons.analyzeBorder(fill(color), S, S);
        int mode = DarkLayers.choose(pkg, pixels, stats);
        assert mode > 0;
        DarkLayers.recolor(pixels, S, mode, DarkLayers.accent(stats));
        assert pixels[0] == 0;
        return pixels;
    }

    public static void main(String[] args) {
        int mid = S*48 + 48, edge = S*48 + 29;
        int[] calc = glyph(0xff282a2e);
        calc[mid] = 0xffff7314;
        calc[mid+1] = 0xffffffff;
        theme("com.miui.calculator", 0xffffffff, calc);
        assert (calc[edge] & 255) > 205 && calc[mid] == 0xffff7314 && calc[mid+1] == 0xffffffff;

        int[] camera = glyph(0xff242424);
        camera[mid] = 0xff080912;
        theme("com.android.camera", 0xffcfd6de, camera);
        assert camera[mid] == 0xff080912 && (camera[edge] & 255) > 205;

        int[] flower = glyph(0xff2181ed);
        flower[edge] = 0xffffffff;
        theme("com.miui.gallery", 0xffffffff, flower);
        assert flower[edge] >>> 24 == 0 && flower[mid] == 0xff2181ed;

        int[] phone = glyph(0xffffffff);
        phone[edge] = 0x74ffffff;
        theme("phone", 0xff15b437, phone);
        assert phone[edge] >>> 24 == 0x74 && (phone[mid] >> 8 & 255) > 210;
        assert (phone[mid] & 255) < 90;

        int[] square = fill(0);
        for (int y = 12; y < 84; y++) {
            Arrays.fill(square, y*S + 12, y*S + 84, 0xffffffff);
            if (y >= 28 && y < 68) Arrays.fill(square, y*S + 28, y*S + 68, 0xff1ba441);
        }
        theme("map", 0xffffffff, square);
        assert square[15*S+15] >>> 24 == 0 && square[mid] == 0xff1ba441;

        int[] wordmark = glyph(0xff191919);
        for (int y = 24; y < 72; y++) Arrays.fill(wordmark, y*S+56, y*S+72, 0xff46ba33);
        theme("wordmark", 0xffffcc33, wordmark);
        assert (wordmark[mid] & 255) > 190 && wordmark[mid+10] == 0xff46ba33;

        int[] darkGreen = theme("logo", 0xffc7edce, glyph(0xff013e12));
        assert (darkGreen[mid] >> 8 & 255) >= 200;

        int[] a = DarkIcons.takeBuffer(100);
        int[] other = DarkIcons.takeBuffer(100);
        assert a != other;
        DarkIcons.releaseBuffer(a);
        DarkIcons.releaseBuffer(other);
        assert DarkIcons.takeBuffer(10) == a;
        DarkIcons.releaseBuffer(a);
        DarkIcons.clearCache();
        assert DarkIcons.takeBuffer(10) != a;

        DarkIcons.PlateStats white = DarkIcons.analyzeBorder(fill(0xffffffff), S, S);
        int[] split = fill(0);
        for (int y = 0; y < S; y++) Arrays.fill(split, y*S + S/2, y*S+S, 0xffa3a37b);
        int preserve = DarkLayers.choose("split", split, white);
        assert preserve > 0;
        int[] wide = glyph(0xff35b616);
        Arrays.fill(wide, (S-1)*S, S*S, 0xff35b616);
        assert DarkLayers.choose("photo", wide, white) == 0;
        assert DarkLayers.choose("unmodified", glyph(0xff37abef), white) == 0;
        assert DarkLayers.choose("flat", fill(0xff44bbff), white) < 0;
        assert DarkLayers.choose("empty", fill(0), white) < 0;
        System.out.println("DarkLayersTest passed");
    }
}

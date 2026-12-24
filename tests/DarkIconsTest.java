package dev.spider.hypermorph.fx;

public final class DarkIconsTest {
    public static void main(String[] args) {
        int s = 64;

        // 1. White plate with black logo -> dark plate + crisp light logo.
        int[] whiteIcon = makeSquare(s, 0xFFFFFFFF, 0xFF111111);
        DarkIcons.convertPixels(whiteIcon, s, s);
        assert lumOf(whiteIcon[s * 8 + 8]) < 0.22f : "white plate should darken";
        assert lumOf(whiteIcon[s * 32 + 32]) > 0.78f : "black logo should lift to light";

        // 2. White plate with red logo -> dark plate + red logo preserved.
        int[] redOnWhite = makeSquare(s, 0xFFFFFFFF, 0xFFE52D27);
        DarkIcons.convertPixels(redOnWhite, s, s);
        assert lumOf(redOnWhite[s * 8 + 8]) < 0.22f : "white plate should darken";
        int rLogo = redOnWhite[s * 32 + 32];
        assert ((rLogo >> 16) & 0xFF) > 200 && ((rLogo >> 8) & 0xFF) < 80 : "red logo should stay red";

        // 3. Solid YouTube-red plate with white play glyph -> dark tinted plate + vibrant red glyph.
        int[] yt = makeSquare(s, 0xFFFF0000, 0xFFFFFFFF);
        DarkIcons.convertPixels(yt, s, s);
        assert lumOf(yt[s * 8 + 8]) < 0.26f : "solid brand plate should darken";
        int ytGlyph = yt[s * 32 + 32];
        assert ((ytGlyph >> 16) & 0xFF) > 200 && ((ytGlyph >> 8) & 0xFF) < 120 : "white glyph on red plate should tint vibrant red";

        // 4. Nested white circle inside black outer border (PW / Gallery style) -> dark plate + light logo.
        int[] nestedWhite = makeNestedBadge(s, 0xFF000000, 0xFFFFFFFF, 0xFF111111, 25, 6);
        DarkIcons.convertPixels(nestedWhite, s, s);
        assert lumOf(nestedWhite[s * 32 + 12]) < 0.24f : "nested white circle should darken";
        assert lumOf(nestedWhite[s * 32 + 32]) > 0.75f : "black letters inside nested white circle should lift to light";

        // 5. Adaptive nested red pill with SMALL white glyph (YouTube ~1.5% glyph area).
        int[] mask = makeSquare(s, 0xFFFFFFFF, 0xFFFFFFFF);
        int[] whiteBg = makeSquare(s, 0xFFFFFFFF, 0xFFFFFFFF);
        int[] redFg = makeNestedBadge(s, 0x00000000, 0xFFFF0000, 0xFFFFFFFF, 24, 4);
        assert DarkIcons.convertAdaptivePixels(mask, whiteBg, redFg, s, s);
        assert lumOf(mask[s * 32 + 12]) < 0.26f : "adaptive nested red pill should darken";
        int playPx = mask[s * 32 + 32];
        assert ((playPx >> 16) & 0xFF) > 200 && ((playPx >> 8) & 0xFF) < 120 : "white glyph inside red pill should tint red";

        // 5b. Adaptive PW-style black outer corners + white circle + black letters (with outer transparent rim so adaptive path runs).
        int[] pwMask = makeSquare(s, 0xFFFFFFFF, 0xFFFFFFFF);
        int[] pwBg = makeSquare(s, 0xFF000000, 0xFF000000);
        int[] pwFg = makeNestedBadge(s, 0xFF000000, 0xFFFFFFFF, 0xFF111111, 24, 6);
        for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
            if (x < 4 || y < 4 || x >= s - 4 || y >= s - 4) pwFg[y * s + x] = 0x00000000;
        }
        assert DarkIcons.convertAdaptivePixels(pwMask, pwBg, pwFg, s, s);
        assert lumOf(pwMask[s * 6 + 6]) < 0.24f : "PW black outer corner must stay dark";
        assert lumOf(pwMask[s * 32 + 12]) < 0.24f : "PW inner white circle must darken";
        assert lumOf(pwMask[s * 32 + 32]) > 0.75f : "PW black letters must lift to light";

        // 6. Yellow brand plate stays clean neutral charcoal (not olive-brown) + outlined white ghost tints yellow.
        int[] snapMask = makeSquare(s, 0xFFFFFFFF, 0xFFFFFFFF);
        int[] yellowBg = makeSquare(s, 0xFFFFFC00, 0xFFFFFC00);
        int[] ghostFg = makeOutlinedGlyph(s);
        assert DarkIcons.convertAdaptivePixels(snapMask, yellowBg, ghostFg, s, s);
        int platePx = snapMask[s * 8 + 8];
        int pR = (platePx >> 16) & 0xFF, pG = (platePx >> 8) & 0xFF, pB = platePx & 0xFF;
        assert Math.abs(pR - pB) <= 18 && Math.abs(pG - pB) <= 18 : "yellow plate should stay neutral charcoal";
        int gPx = snapMask[s * 32 + 32];
        assert ((gPx >> 16) & 0xFF) > 200 && ((gPx >> 8) & 0xFF) > 190 && (gPx & 0xFF) < 110 : "outlined white ghost should tint yellow";

        // 7. Transparent outer pixels stay transparent.
        int[] masked = makeSquare(s, 0xFFFFFFFF, 0xFF00AA55);
        masked[0] = 0x00000000;
        DarkIcons.convertPixels(masked, s, s);
        assert (masked[0] >>> 24) == 0 : "transparent pixel must stay transparent";

        // 8. Already-dark plate remains dark.
        int[] dark = makeSquare(s, 0xFF121318, 0xFFFFFFFF);
        DarkIcons.convertPixels(dark, s, s);
        assert lumOf(dark[s * 8 + 8]) < 0.22f : "already-dark plate stays dark";
        assert lumOf(dark[s * 32 + 32]) > 0.85f : "white glyph on dark plate stays white";

        // 9. Solid yellow folder without white glyph (File Manager style) stays rich visible amber, NOT blank charcoal.
        int[] folder = makeSquare(s, 0xFFFFB300, 0xFFCC7A00);
        for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
            folder[y * s + x] = (y == 20 && x >= 12 && x <= 52) ? 0xFFAA6600 : 0xFFFFB300;
        }
        DarkIcons.convertPixels(folder, s, s);
        assert ((folder[s * 32 + 32] >> 16) & 0xFF) > 120 && (folder[s * 32 + 32] & 0xFF) < 60
            : "solid yellow folder without white glyph should stay warm darkened amber";

        // 10. Silver-gradient plate with black snowflake (App Freezing style) darkens plate & lifts black glyph.
        int[] silver = new int[s * s];
        for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
            int g = 212 - y / 3;
            boolean cross = (Math.abs(x - s / 2) < 3 && Math.abs(y - s / 2) < 20)
                || (Math.abs(y - s / 2) < 3 && Math.abs(x - s / 2) < 20);
            silver[y * s + x] = cross ? 0xFF111111 : (0xFF000000 | (g << 16) | (g << 8) | g);
        }
        DarkIcons.convertPixels(silver, s, s);
        assert lumOf(silver[s * 8 + 8]) < 0.24f : "silver gradient plate should darken";
        assert lumOf(silver[s * 32 + 32]) > 0.78f : "black snowflake on silver plate should lift to light";

        // 11. Dark-blue colored logo on white plate (Flipkart / RailOne style) lifts brightly so it reads cleanly.
        int[] darkBlue = makeSquare(s, 0xFFFFFFFF, 0xFF0B2E8A);
        DarkIcons.convertPixels(darkBlue, s, s);
        int fbPx = darkBlue[s * 32 + 32];
        assert (fbPx & 0xFF) > 170 : "dark-blue glyph should lift to legible bright blue";

        System.out.println("DarkIconsTest passed: 11/11 cases");
    }

    private static int[] makeSquare(int s, int bg, int fg) {
        int[] px = new int[s * s];
        for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
            boolean center = x >= s / 3 && x < s * 2 / 3 && y >= s / 3 && y < s * 2 / 3;
            px[y * s + x] = center ? fg : bg;
        }
        return px;
    }

    private static int[] makeNestedBadge(int s, int outer, int badge, int glyph, int r, int gHalf) {
        int[] px = new int[s * s];
        int c = s / 2;
        for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
            int dx = x - c, dy = y - c;
            if (Math.abs(dx) < gHalf && Math.abs(dy) < gHalf) px[y * s + x] = glyph;
            else if (dx * dx + dy * dy <= r * r) px[y * s + x] = badge;
            else px[y * s + x] = outer;
        }
        return px;
    }

    private static int[] makeOutlinedGlyph(int s) {
        int[] px = new int[s * s];
        int c = s / 2;
        for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
            int dx = Math.abs(x - c), dy = Math.abs(y - c);
            if (dx <= 10 && dy <= 10) px[y * s + x] = 0xFFFFFFFF;
            else if (dx <= 13 && dy <= 13) px[y * s + x] = 0xFF000000;
        }
        return px;
    }

    private static float lumOf(int argb) {
        float r = ((argb >> 16) & 0xFF) / 255f;
        float g = ((argb >> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }
}

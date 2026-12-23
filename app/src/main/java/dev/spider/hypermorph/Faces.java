package dev.spider.hypermorph;

import android.graphics.*;
import java.io.File;

final class Faces {
    // Indices 0..8 preserved verbatim for backwards compatibility with saved styles.
    // Indices 9..16 promote Spire/Margin and add Flip, Roman, Duo, Ribbon, Prose, Chrono.
    static final int SPIRE = 9, MARGIN = 10, FLIP = 11, ROMAN = 12, DUO = 13, RIBBON = 14, PROSE = 15, CHRONO = 16;

    static final String[] NAMES = {
        "Immersive", "Orbit", "Fold", "Editorial", "Meridian", "Matrix", "Horizon", "Almanac", "Arc",
        "Spire", "Margin", "Flip", "Roman", "Duo", "Ribbon", "Prose", "Chrono"
    };
    static final String[] LAYOUT_NAMES = NAMES;

    static boolean stacked(int layout) {
        return layout == 2 || layout == SPIRE || layout == MARGIN || layout == DUO;
    }

    static boolean roundDial(int layout) {
        return layout == 4 || layout == 8 || layout == ROMAN;
    }

    static boolean split(int layout) {
        return !roundDial(layout) && layout != PROSE;
    }

    static boolean isSpecial(int layout) {
        return layout == 4 || layout == 5 || layout == 8 || layout == FLIP || layout == ROMAN || layout == RIBBON || layout == PROSE || layout == CHRONO;
    }

    /** Extra vertical height reserved below touchBounds (in layout dp units). */
    static float extraBottomDp(int layout) {
        return layout == 7 ? 88f : 0f;
    }

    // Default font index per layout (0..16).
    static final int[] FONTS = {0, 1, 3, 2, 1, 4, 5, 2, 1, 0, 0, 16, 17, 15, 20, 19, 4};
    // Default tint index per preset (0..16).
    static final int[] TINTS = {0, 1, 1, 2, 1, 3, 1, 5, 6, 1, 5, 1, 11, 9, 1, 5, 3};

    // Indices 0..8 preserved verbatim; 9..17 expand to a curated HyperOS 3 palette.
    static final int[] COLORS = {
        0,
        0xfff8fafc, // 1 Snow
        0xffffc2a0, // 2 Peach
        0xffadffda, // 3 Mint
        0xffa5d6ff, // 4 Sky
        0xff222531, // 5 Ink
        0xffffe5a3, // 6 Honey
        0xfff8adbf, // 7 Rose
        0xffe0c8ff, // 8 Lilac
        0xffb8ecff, // 9 Glacier
        0xffb7d4b8, // 10 Sage
        0xffead7b7, // 11 Champagne
        0xffe8927c, // 12 Terracotta
        0xff70a6ff, // 13 Electric
        0xffff8f8f, // 14 Coral
        0xff7de2c6, // 15 Jade
        0xfff4ca64, // 16 Gold
        0xff12141a  // 17 Obsidian
    };
    static final String[] COLOR_NAMES = {
        "Automatic", "Snow", "Peach", "Mint", "Sky", "Ink", "Honey", "Rose", "Lilac",
        "Glacier", "Sage", "Champagne", "Terracotta", "Electric", "Coral", "Jade", "Gold", "Obsidian"
    };

    // Indices 0..7 preserved verbatim; 8..27 load authentic HyperOS / display fonts with fallback.
    static final String[] FAMILY = {
        "serif",                 // 0 Tall (uses ImmersiveDigits vector)
        "sans-serif",            // 1 Sans
        "serif",                 // 2 Serif
        "sans-serif-condensed",  // 3 Condensed
        "monospace",             // 4 Monospace
        "sans-serif-light",      // 5 Light
        "sans-serif-black",      // 6 Black
        "casual",                // 7 Casual
        "sans-serif",            // 8 MiClock
        "monospace",             // 9 MiClock Mono
        "sans-serif-thin",       // 10 MiClock Thin
        "sans-serif",            // 11 MiType
        "monospace",             // 12 MiType Mono
        "sans-serif",            // 13 MiSans Rounded
        "serif",                 // 14 MiSerif
        "sans-serif-condensed",  // 15 MiSans Cond
        "sans-serif-condensed",  // 16 Bebas
        "serif",                 // 17 Chamberi
        "serif",                 // 18 Chamberi Italic
        "serif",                 // 19 Silk Serif
        "sans-serif-condensed",  // 20 Neumatic
        "monospace",             // 21 Michroma
        "sans-serif-black",      // 22 Gulfs
        "sans-serif-black",      // 23 Dela Gothic
        "monospace",             // 24 Inter Mono
        "monospace",             // 25 Commuters
        "sans-serif-medium",     // 26 C800
        "cursive"                // 27 Script
    };

    static final String[] FONT_NAMES = {
        "Tall", "Sans", "Serif", "Condensed", "Mono", "Light", "Black", "Casual",
        "MiClock", "MiMono", "MiThin", "MiType", "TypeMono", "MiRound", "MiSerif", "MiCond",
        "Bebas", "Chamberi", "Italic", "Silk", "Neumatic", "Michroma", "Gulfs", "Dela",
        "Inter", "Commuters", "C800", "Script"
    };

    static final String[] FONT_PATHS = {
        null, null, null, null, null, null, null, null,
        "/product/fonts/MiClock.otf",
        "/product/fonts/MiClockMono.otf",
        "/product/fonts/MiClockThin.otf",
        "/product/fonts/MitypeVF.ttf",
        "/product/fonts/MitypeMonoVF.ttf",
        "/product/fonts/MiSansRoundedFVF.ttf",
        "/product/fonts/MiSerifFVF.ttf",
        "/product/fonts/MiSansCondensed2T.ttf",
        "/product/fonts/BebasNeue-Mono.otf",
        "/product/fonts/ChamberiDisplay-Semibold.ttf",
        "/product/fonts/ChamberiDisplay-Italic.otf",
        "/product/fonts/SilkSerif-Regular.ttf",
        "/product/fonts/NeumaticCompressed.otf",
        "/product/fonts/MichromaMono.otf",
        "/product/fonts/GulfsDisplay-ExtraExpandedItalic.otf",
        "/product/fonts/DelaGothicOne.otf",
        "/product/fonts/InterMono-SemiBold.otf",
        "/product/fonts/CommutersSansMono.otf",
        "/product/fonts/C800.ttf",
        "/system/fonts/DancingScript-Regular.ttf"
    };

    private static final Typeface[] FILE_CACHE = new Typeface[FONT_PATHS.length];
    private static final boolean[] FILE_TRIED = new boolean[FONT_PATHS.length];

    static final String[] WALLS = {
        "wallpaper_group/02_NaturalTexture/NaturalTexture006.jpg",   // 0 Immersive (mask)
        "wallpaper_group/02_NaturalTexture/NaturalTexture005.jpg",   // 1 Orbit (mask)
        "sysui_editor_wallpaper_group/00_rhombus/rhombus06.jpg",     // 2 Fold
        "sysui_editor_wallpaper_group/02_east/east07.jpg",           // 3 Editorial (mask)
        "wallpaper_group/02_NaturalTexture/NaturalTexture004.jpg",   // 4 Meridian (mask)
        "sysui_editor_wallpaper_group/01_magazine/magazine01.jpg",   // 5 Matrix
        "sysui_editor_wallpaper_group/01_magazine/magazine05.jpg",   // 6 Horizon
        "wallpaper_group/03_PetrosKoublis/PetrosKoublis02.jpg",      // 7 Almanac (mask)
        "sysui_editor_wallpaper_group/00_rhombus/rhombus01.jpg",     // 8 Arc
        "wallpaper_group/02_NaturalTexture/NaturalTexture001.jpg",   // 9 Spire (mask)
        "wallpaper_group/03_PetrosKoublis/PetrosKoublis05.jpg",      // 10 Margin (mask)
        "sysui_editor_wallpaper_group/os3_classic/classic01.jpg",    // 11 Flip
        "sysui_editor_wallpaper_group/02_east/east02.jpg",           // 12 Roman (mask)
        "sysui_editor_wallpaper_group/01_magazine/magazine02.jpg",   // 13 Duo (mask)
        "sysui_editor_wallpaper_group/os3_classic/classic03.jpg",    // 14 Ribbon
        "wallpaper_group/03_PetrosKoublis/PetrosKoublis07.jpg",      // 15 Prose (mask)
        "sysui_editor_wallpaper_group/00_rhombus/rhombus03.jpg"      // 16 Chrono
    };

    // Default variable-font wght axis so Xiaomi VFs render at balanced optical weight instead of hairline 100.
    private static final int[] FONT_DEF_WEIGHT = {
        0, 0, 0, 0, 0, 0, 0, 0,
        0, 0, 0, 480, 480, 500, 480, 520,
        0, 0, 0, 0, 0, 0, 0, 0,
        0, 0, 0, 500
    };

    static Typeface baseFont(int f) {
        int idx = Math.max(0, Math.min(FAMILY.length - 1, f));
        String path = FONT_PATHS[idx];
        if (path != null) {
            if (!FILE_TRIED[idx]) {
                FILE_TRIED[idx] = true;
                try {
                    File file = new File(path);
                    if (file.isFile()) {
                        int defW = FONT_DEF_WEIGHT[idx];
                        if (defW > 0) {
                            try {
                                FILE_CACHE[idx] = new Typeface.Builder(file)
                                    .setFontVariationSettings("'wght' " + defW)
                                    .build();
                            } catch (Throwable ignored) {}
                        }
                        if (FILE_CACHE[idx] == null) FILE_CACHE[idx] = Typeface.createFromFile(file);
                    }
                } catch (Throwable ignored) {}
            }
            if (FILE_CACHE[idx] != null) return FILE_CACHE[idx];
        }
        return Typeface.create(FAMILY[idx], 0);
    }

    static Typeface font(int f, int style) {
        int idx = Math.max(0, Math.min(FAMILY.length - 1, f));
        Typeface base = baseFont(idx);
        if (idx >= 8) {
            // Preserve authentic native font weight unless overridden by caller via stroke.
            return base;
        }
        return Typeface.create(base, idx == 5 ? 230 : idx == 6 ? 900 : style == 1 ? 700 : style == 2 ? 840 : 420, false);
    }

    static int hour(String t) { return Integer.parseInt(t.substring(0, 2)); }
    static int minute(String t) { return Integer.parseInt(t.substring(3, 5)); }

    private static final String[] ONES = {
        "TWELVE", "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT", "NINE",
        "TEN", "ELEVEN", "TWELVE", "THIRTEEN", "FOURTEEN", "FIFTEEN", "SIXTEEN", "SEVENTEEN", "EIGHTEEN", "NINETEEN"
    };
    private static final String[] TENS = {"", "", "TWENTY", "THIRTY", "FORTY", "FIFTY"};

    static String[] proseLines(String time) {
        int h = hour(time) % 12;
        int m = minute(time);
        String hWord = ONES[h == 0 ? 12 : h];
        if (m == 0) return new String[]{hWord, "O'CLOCK"};
        if (m < 10) return new String[]{hWord, "OH", ONES[m]};
        if (m < 20) return new String[]{hWord, ONES[m]};
        int t = m / 10, o = m % 10;
        if (o == 0) return new String[]{hWord, TENS[t]};
        return new String[]{hWord, TENS[t], ONES[o]};
    }

    static boolean special(Path p, Paint paint, int face, String t, float cx, float top, float w, float h, int weight) {
        float thickness = 1 + weight * .0013f;
        if (face == 4 || face == 8) {
            float r = h / 2, cy = top + r;
            if (face == 4) {
                for (int i = 0; i < 60; i++) {
                    double a = Math.toRadians(i * 6);
                    float x = (float) Math.sin(a), y = -(float) Math.cos(a);
                    if (i % 5 == 0) {
                        String n = "" + (i == 0 ? 12 : i / 5);
                        paint.setTextSize(r * .18f);
                        Path numeral = new Path();
                        paint.getTextPath(n, 0, n.length(), cx + x * r * .795f - paint.measureText(n) / 2, cy + y * r * .795f + r * .061f, numeral);
                        p.addPath(numeral);
                    }
                    p.addCircle(cx + x * r * .976f, cy + y * r * .976f, r * (i % 5 == 0 ? .024f : .009f), Path.Direction.CW);
                }
                for (int hand = 0; hand < 2; hand++) {
                    double a = Math.toRadians(hand == 0 ? hour(t) * 30 + minute(t) * .5 : minute(t) * 6);
                    float x = (float) Math.sin(a), y = -(float) Math.cos(a), len = hand == 0 ? .43f : .65f;
                    stroke(p, cx - r * x * .1f, cy - r * y * .1f, cx + r * x * len, cy + r * y * len, r * thickness * (hand == 0 ? .057f : .033f));
                }
                p.addCircle(cx, cy, r * .057f * thickness, Path.Direction.CW);
            } else {
                for (int i = 0; i < 60; i++) {
                    double a = Math.toRadians(i * 6);
                    float x = (float) Math.sin(a), y = -(float) Math.cos(a);
                    p.addCircle(cx + x * r * .98f, cy + y * r * .98f, r * (i == minute(t) ? .037f : i % 5 == 0 ? .019f : .007f), Path.Direction.CW);
                }
                Paint brush = new Paint();
                brush.setStyle(Paint.Style.STROKE);
                brush.setStrokeCap(Paint.Cap.ROUND);
                brush.setStrokeWidth(r * .05f * thickness);
                Path arc = new Path(), band = new Path();
                float q = .88f * r;
                arc.addArc(cx - q, cy - q, cx + q, cy + q, -90, Math.max(.2f, minute(t) * 6f));
                brush.getFillPath(arc, band);
                p.addPath(band);
                Path time = new Path();
                paint.setTextSize(r * .5f);
                paint.getTextPath(t, 0, t.length(), cx - paint.measureText(t) / 2, cy + r * .18f, time);
                p.addPath(time);
            }
            return true;
        }
        if (face == ROMAN) {
            float r = h / 2, cy = top + r;
            // Subtle outer chapter track ring.
            Paint ring = new Paint();
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(r * .014f * Math.max(.7f, thickness));
            Path outer = new Path(), band = new Path();
            outer.addCircle(cx, cy, r * .975f, Path.Direction.CW);
            ring.getFillPath(outer, band);
            p.addPath(band);
            // Baton ticks and Roman cardinal numerals.
            String[] romans = {"XII", "", "", "III", "", "", "VI", "", "", "IX", "", ""};
            for (int i = 0; i < 60; i++) {
                double a = Math.toRadians(i * 6);
                float x = (float) Math.sin(a), y = -(float) Math.cos(a);
                if (i % 5 == 0) {
                    int idx = i / 5;
                    if (!romans[idx].isEmpty()) {
                        paint.setTextSize(r * .20f);
                        Path n = new Path();
                        float tw = paint.measureText(romans[idx]);
                        paint.getTextPath(romans[idx], 0, romans[idx].length(),
                            cx + x * r * .745f - tw / 2, cy + y * r * .745f + r * .070f, n);
                        p.addPath(n);
                    } else {
                        stroke(p, cx + x * r * .80f, cy + y * r * .80f, cx + x * r * .905f, cy + y * r * .905f, r * .026f * thickness);
                    }
                } else {
                    stroke(p, cx + x * r * .89f, cy + y * r * .89f, cx + x * r * .93f, cy + y * r * .93f, r * .009f);
                }
            }
            // Tapered sword-style hands.
            for (int hand = 0; hand < 2; hand++) {
                double a = Math.toRadians(hand == 0 ? hour(t) * 30 + minute(t) * .5 : minute(t) * 6);
                float dx = (float) Math.sin(a), dy = -(float) Math.cos(a);
                float px = -dy, py = dx;
                float len = hand == 0 ? r * .46f : r * .67f;
                float tail = r * .11f;
                float halfW = r * thickness * (hand == 0 ? .042f : .026f);
                Path blade = new Path();
                blade.moveTo(cx - dx * tail + px * (halfW * .5f), cy - dy * tail + py * (halfW * .5f));
                blade.lineTo(cx + dx * (len * .22f) + px * halfW, cy + dy * (len * .22f) + py * halfW);
                blade.lineTo(cx + dx * len, cy + dy * len);
                blade.lineTo(cx + dx * (len * .22f) - px * halfW, cy + dy * (len * .22f) - py * halfW);
                blade.lineTo(cx - dx * tail - px * (halfW * .5f), cy - dy * tail - py * (halfW * .5f));
                blade.close();
                p.addPath(blade);
            }
            p.addCircle(cx, cy, r * .055f * thickness, Path.Direction.CW);
            return true;
        }
        if (face == 5) {
            String[] dots = {"7B6F", "2C97", "73E7", "73CF", "5BC9", "79CF", "79EF", "7249", "7BEF", "7BCF"};
            float pitch = Math.min(w / 17, h / 5);
            int cell = 0;
            for (char ch : t.toCharArray()) {
                int bits = ch == ':' ? 0 : Integer.parseInt(dots[ch - '0'], 16);
                for (int row = 0; row < 5; row++) for (int col = 0; col < (ch == ':' ? 1 : 3); col++) {
                    if (ch == ':' ? row == 1 || row == 3 : (bits & (1 << (14 - row * 3 - col))) != 0)
                        p.addCircle(cx + (cell + col - 8) * pitch, top + (row + .5f) * pitch, pitch * (.395f + weight * (weight < 0 ? .00055f : .00020f)), Path.Direction.CW);
                }
                cell += ch == ':' ? 2 : 4;
            }
            return true;
        }
        if (face == FLIP) {
            // Two side-by-side numeric groups sized to fit inside smoked split cards (cards drawn in GlassDial).
            String hh = t.substring(0, 2), mm = t.substring(3, 5);
            float gap = w * .045f;
            float cardW = (w - gap) * .5f;
            float pad = Math.min(cardW, h) * .12f;
            paint.setTextSize(300);
            for (int i = 0; i < 2; i++) {
                String part = i == 0 ? hh : mm;
                Path g = new Path();
                paint.getTextPath(part, 0, part.length(), 0, 0, g);
                RectF src = new RectF();
                g.computeBounds(src, true);
                if (src.isEmpty()) continue;
                float left = cx - w / 2 + (i == 0 ? 0 : cardW + gap);
                RectF dst = new RectF(left + pad, top + pad * .85f, left + cardW - pad, top + h - pad * .85f);
                Matrix m = new Matrix();
                m.setRectToRect(src, dst, Matrix.ScaleToFit.CENTER);
                p.addPath(g, m);
            }
            return true;
        }
        if (face == RIBBON) {
            // Tall bold hours & minutes separated by a vertical precision bar.
            String hh = t.substring(0, 2), mm = t.substring(3, 5);
            float gap = w * .08f;
            float cellW = (w - gap) * .5f;
            paint.setTextSize(300);
            for (int i = 0; i < 2; i++) {
                String part = i == 0 ? hh : mm;
                Path g = new Path();
                paint.getTextPath(part, 0, part.length(), 0, 0, g);
                RectF src = new RectF();
                g.computeBounds(src, true);
                if (src.isEmpty()) continue;
                float left = cx - w / 2 + (i == 0 ? 0 : cellW + gap);
                RectF dst = new RectF(left, top + h * .06f, left + cellW, top + h * .94f);
                Matrix m = new Matrix();
                m.setRectToRect(src, dst, Matrix.ScaleToFit.CENTER);
                p.addPath(g, m);
            }
            float barW = Math.max(2f, w * .014f * Math.max(.7f, thickness));
            p.addRoundRect(cx - barW * .5f, top + h * .14f, cx + barW * .5f, top + h * .86f, barW * .5f, barW * .5f, Path.Direction.CW);
            return true;
        }
        if (face == PROSE) {
            // Minimalist editorial word clock with clean typographic hierarchy.
            String[] lines = proseLines(t);
            int n = lines.length;
            float step = h / n;
            float maxLineW = w * .94f;
            paint.setTextSize(200);
            for (int i = 0; i < n; i++) {
                Path g = new Path();
                paint.getTextPath(lines[i], 0, lines[i].length(), 0, 0, g);
                RectF src = new RectF();
                g.computeBounds(src, true);
                if (src.isEmpty()) continue;
                float lineH = step * .72f;
                float targetW = Math.min(maxLineW, lineH * src.width() / Math.max(1f, src.height()));
                float cyLine = top + step * (i + .5f);
                RectF dst = new RectF(cx - targetW * .5f, cyLine - lineH * .5f, cx + targetW * .5f, cyLine + lineH * .5f);
                Matrix m = new Matrix();
                m.setRectToRect(src, dst, Matrix.ScaleToFit.CENTER);
                p.addPath(g, m);
            }
            return true;
        }
        if (face == CHRONO) {
            // Beveled 7-segment technical digital watch glyphs.
            addSevenSegment(p, t, cx, top, w, h, Math.max(.65f, Math.min(1.38f, thickness)));
            return true;
        }
        return false;
    }

    // Segment bitmask: a=top(1), b=topR(2), c=botR(4), d=bot(8), e=botL(16), f=topL(32), g=mid(64).
    private static final int[] SEG_BITS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    static void addSevenSegment(Path out, String time, float cx, float top, float w, float h, float thickScale) {
        float gapX = w * .038f;
        float colonW = w * .065f;
        float digitW = (w - colonW - gapX * 4f) / 4f;
        float thick = Math.min(digitW * .20f, h * .105f) * thickScale;
        float x = cx - w * .5f;
        for (int i = 0; i < time.length(); i++) {
            char ch = time.charAt(i);
            if (ch == ':') {
                float r = thick * .58f;
                out.addCircle(x + colonW * .5f, top + h * .34f, r, Path.Direction.CW);
                out.addCircle(x + colonW * .5f, top + h * .66f, r, Path.Direction.CW);
                x += colonW + gapX;
                continue;
            }
            int d = ch - '0';
            int mask = (d >= 0 && d <= 9) ? SEG_BITS[d] : 0;
            addDigitSegments(out, mask, x, top, digitW, h, thick);
            x += digitW + gapX;
        }
    }

    private static void addDigitSegments(Path out, int mask, float x, float y, float w, float h, float t) {
        float ht = t * .5f, gap = t * .18f, mid = y + h * .5f;
        if ((mask & 1) != 0) addHSeg(out, x + ht + gap, y + ht, x + w - ht - gap, ht);
        if ((mask & 64) != 0) addHSeg(out, x + ht + gap, mid, x + w - ht - gap, ht);
        if ((mask & 8) != 0) addHSeg(out, x + ht + gap, y + h - ht, x + w - ht - gap, ht);
        if ((mask & 32) != 0) addVSeg(out, x + ht, y + ht + gap, mid - gap, ht);
        if ((mask & 2) != 0) addVSeg(out, x + w - ht, y + ht + gap, mid - gap, ht);
        if ((mask & 16) != 0) addVSeg(out, x + ht, mid + gap, y + h - ht - gap, ht);
        if ((mask & 4) != 0) addVSeg(out, x + w - ht, mid + gap, y + h - ht - gap, ht);
    }

    private static void addHSeg(Path p, float x0, float yc, float x1, float ht) {
        if (x1 <= x0) return;
        float bevel = Math.min(ht, (x1 - x0) * .25f);
        p.moveTo(x0, yc);
        p.lineTo(x0 + bevel, yc - ht);
        p.lineTo(x1 - bevel, yc - ht);
        p.lineTo(x1, yc);
        p.lineTo(x1 - bevel, yc + ht);
        p.lineTo(x0 + bevel, yc + ht);
        p.close();
    }

    private static void addVSeg(Path p, float xc, float y0, float y1, float ht) {
        if (y1 <= y0) return;
        float bevel = Math.min(ht, (y1 - y0) * .25f);
        p.moveTo(xc, y0);
        p.lineTo(xc + ht, y0 + bevel);
        p.lineTo(xc + ht, y1 - bevel);
        p.lineTo(xc, y1);
        p.lineTo(xc - ht, y1 - bevel);
        p.lineTo(xc - ht, y0 + bevel);
        p.close();
    }

    private static void stroke(Path p, float x, float y, float x2, float y2, float width) {
        Path line = new Path(), result = new Path();
        line.moveTo(x, y);
        line.lineTo(x2, y2);
        Paint brush = new Paint();
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeWidth(width);
        brush.getFillPath(line, result);
        p.addPath(result);
    }
}

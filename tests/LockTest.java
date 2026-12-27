package dev.spider.hypermorph;
import java.io.File;
public class LockTest {
    public static void main(String[] args) {
        int n = Faces.NAMES.length;
        if (n != 17) throw new AssertionError("Expected 17 styles, got " + n);
        if (Faces.LAYOUT_NAMES.length != n) throw new AssertionError("LAYOUT_NAMES mismatch");
        if (Faces.FONTS.length != n) throw new AssertionError("FONTS mismatch");
        if (Faces.TINTS.length != n) throw new AssertionError("TINTS mismatch");
        if (Faces.WALLS.length != n) throw new AssertionError("WALLS mismatch");
        if (Faces.COLORS.length != Faces.COLOR_NAMES.length || Faces.COLORS.length != 18) throw new AssertionError("COLORS mismatch");
        if (Faces.FAMILY.length != Faces.FONT_NAMES.length || Faces.FAMILY.length != Faces.FONT_PATHS.length || Faces.FAMILY.length != 28)
            throw new AssertionError("FONT arrays mismatch");
        // Verify original indices preserved.
        if (!Faces.NAMES[0].equals("Immersive") || !Faces.NAMES[8].equals("Arc") || !Faces.NAMES[9].equals("Spire") || !Faces.NAMES[10].equals("Margin"))
            throw new AssertionError("Style indices shifted");
        if (Faces.COLORS[1] != 0xfff8fafc || Faces.COLORS[5] != 0xff222531 || Faces.COLORS[8] != 0xffe0c8ff)
            throw new AssertionError("Color indices shifted");
        // Verify every preset default font & tint is in bounds.
        for (int i = 0; i < n; i++) {
            if (Faces.FONTS[i] < 0 || Faces.FONTS[i] >= Faces.FONT_NAMES.length) throw new AssertionError("Bad font for " + i);
            if (Faces.TINTS[i] < 0 || Faces.TINTS[i] >= Faces.COLORS.length) throw new AssertionError("Bad tint for " + i);
            if (!new File("/product/media/wallpaper/" + Faces.WALLS[i]).isFile())
                throw new AssertionError("Missing preset wallpaper: " + Faces.WALLS[i]);
        }
        // Verify every file-based font exists on disk.
        for (int i = 0; i < Faces.FONT_PATHS.length; i++) {
            String p = Faces.FONT_PATHS[i];
            if (p != null && !new File(p).isFile()) throw new AssertionError("Missing font: " + p);
        }
        // Verify proseLines handles every minute of the day cleanly.
        for (int h = 0; h < 24; h++) for (int m = 0; m < 60; m++) {
            String t = String.format("%02d:%02d", h, m);
            String[] lines = Faces.proseLines(t);
            if (lines.length < 2 || lines.length > 3) throw new AssertionError("Bad prose lines for " + t);
            for (String s : lines) if (s == null || s.isEmpty()) throw new AssertionError("Empty prose line for " + t);
        }
        // Verify ClockFinish, PhotoStyle, QuickActions.
        if (ClockFinish.MODES.length != 7 || ClockFinish.CHROME != 6) throw new AssertionError("ClockFinish mismatch");
        if (PhotoStyle.NAMES.length != 10) throw new AssertionError("PhotoStyle mismatch");
        if (QuickActions.names.length != QuickActions.packages.length || QuickActions.names.length != 9)
            throw new AssertionError("QuickActions mismatch");
        // Verify LockWidgets catalog, samples, percentage bars, and GitHub updater version checks.
        if (LockWidgets.NAMES.length != 17 || LockWidgets.SAMPLES.length != 17 || LockWidgets.MINI.length != 17)
            throw new AssertionError("LockWidgets length mismatch");
        if (!LockWidgets.NAMES[3].equals("Next alarm") || !LockWidgets.NAMES[6].equals("Upcoming event"))
            throw new AssertionError("LockWidgets legacy indices shifted");
        if (!LockWidgets.isBarSlot(1) || !LockWidgets.isBarSlot(11) || !LockWidgets.isBarSlot(15) || LockWidgets.isBarSlot(3))
            throw new AssertionError("LockWidgets isBarSlot wrong");
        if (Math.abs(LockWidgets.parsePercent("60%") - 60f) > 0.01f || LockWidgets.parsePercent("—") != 0f)
            throw new AssertionError("LockWidgets parsePercent wrong");
        if (!Updater.isNewer("v0.31.3-alpha", "0.31.2-alpha")) throw new AssertionError("isNewer patch failed");
        if (!Updater.isNewer("v0.31.2", "0.31.2-alpha")) throw new AssertionError("isNewer stable>pre failed");
        if (!Updater.isNewer("v1.0.0", "0.31.2-alpha")) throw new AssertionError("isNewer major failed");
        if (Updater.isNewer("v0.31.2-alpha", "0.31.2-alpha")) throw new AssertionError("isNewer eq failed");
        if (Updater.isNewer("v0.31.1-alpha", "0.31.2-alpha")) throw new AssertionError("isNewer older failed");
        if (ClockLayer.isAodState(false, false, 0f) || !ClockLayer.isAodState(true, false, 0f)
            || !ClockLayer.isAodState(false, true, 0f) || !ClockLayer.isAodState(false, false, 0.25f))
            throw new AssertionError("ClockLayer isAodState failed");
        if (!ClockLayer.isAwake(true, false, false) || ClockLayer.isAwake(false, false, false)
            || ClockLayer.isAwake(true, true, false) || ClockLayer.isAwake(true, false, true))
            throw new AssertionError("ClockLayer isAwake failed");
        System.out.println("LockTest passed: 17 styles, 28 fonts, 18 colours, 7 finishes, 10 photo effects, 9 shortcuts, 17 widgets, 1440 prose times, AOD state, updater OK");
    }
}

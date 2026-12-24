package dev.spider.hypermorph.fx;

public final class IconPackTest {
    public static void main(String[] args) {
        String xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\r\n"
            + "<resources>\r\n"
            + "  <!-- Unthemed apps -->\r\n"
            + "  <iconback img=\"folder\" />\r\n"
            + "  <iconmask img=\"ic_mask\" />\r\n"
            + "  <iconupon img1=\"ic_upon\" />\r\n"
            + "  <scale factor=\"0.74\" />\r\n"
            + "  <calendar component=\"ComponentInfo{com.xiaomi.calendar/com.android.calendar.homepage.AllInOneActivity}\" prefix=\"calendar_\" />\r\n"
            + "  <item component=\"ComponentInfo{com.miui.gallery/com.miui.gallery.activity.HomePageActivity}\" drawable=\"gallery\" />\r\n"
            + "  <item component=\"ComponentInfo{com.android.deskclock/com.android.deskclock.DeskClockTabActivity}\" drawable=\"clock\" />\r\n"
            + "  <item component=\"ComponentInfo{com.google.android.youtube/com.google.android.youtube.app.honeycomb.Shell$HomeActivity}\" drawable=\"youtube\" />\r\n"
            + "</resources>";

        IconPack.FilterData fd = IconPack.parseAppFilter(xml);
        assert fd.iconBacks.size() == 1 && "folder".equals(fd.iconBacks.get(0)) : "iconback parsed";
        assert "ic_mask".equals(fd.iconMask) : "iconmask parsed";
        assert "ic_upon".equals(fd.iconUpon) : "iconupon img1 parsed";
        assert Math.abs(fd.scale - 0.74f) < 0.001f : "scale parsed";
        assert "gallery".equals(fd.resolve("com.miui.gallery", "com.miui.gallery.activity.HomePageActivity", 24)) : "exact component lookup";
        assert "gallery".equals(fd.resolve("com.miui.gallery", "com.miui.gallery.OtherActivity", 24)) : "package fallback lookup";
        assert "calendar_24".equals(fd.resolve("com.xiaomi.calendar", "com.android.calendar.homepage.AllInOneActivity", 24)) : "dynamic calendar exact";
        assert "calendar_5".equals(fd.resolve("com.xiaomi.calendar", "OtherCal", 5)) : "dynamic calendar package fallback";
        assert "youtube".equals(fd.resolve("com.google.android.youtube", "Other", 24)) : "dollar class fallback";
        assert fd.resolve("com.unknown.app", "Main", 24) == null : "unknown app returns null";
        assert IconPack.shouldUseDstOut(0, 255) : "HyperDark/ADW transparent-center mask must use DST_OUT";
        assert !IconPack.shouldUseDstOut(255, 0) : "opaque-center mask must use DST_IN";

        System.out.println("IconPackTest passed: appfilter comments, mask/scale, DST_OUT/DST_IN, exact+pkg fallback, dynamic calendar");
    }
}

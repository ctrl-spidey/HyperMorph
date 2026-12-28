package dev.spider.hypermorph.ui;

import android.animation.ValueAnimator;
import android.content.*;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.PowerManager;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * HyperSpring-style Compatibility Check screen for HyperMorph.
 * Reports live scope hooks, device/HyperOS metadata, launcher Java/Flutter capability,
 * HyperOS 2/3/4 compatibility matrix, package versions, permissions, and a copyable
 * privacy-safe diagnostic report for issue triage.
 */
public final class CompatPanel {
    public static final class State {
        public boolean sysuiSeen;
        public boolean sysuiBlocked;
        public boolean sysuiFailed;
        public boolean stackReady;
        public boolean motionReady;
        public String ambientStatus, playerStatus;
        public String sysuiText = "Waiting for System UI";

        public boolean homeSeen;
        public boolean homeSafeMode;
        public int homeOk;
        public int homeTotal;
        public String homeFailed = "";
        public String homeEngine = "—";
        public String homePkg = "com.miui.home";
        public boolean homeRecentDeck;
    }

    private static final String[][] TARGET_PKGS = {
        {"System UI", "com.android.systemui"},
        {"Control Centre plugin", "miui.systemui.plugin"},
        {"System Launcher", "com.miui.home"},
        {"POCO Launcher", "com.mi.android.globallauncher"},
        {"Lock Screen Editor", "com.miui.aod"},
        {"Themes", "com.android.thememanager"},
    };

    private static final String[] BOOL_FLAGS = {
        "wave", "popup", "volume", "volHaptic", "volHide",
        "dial", "immersive", "vertical", "depth", "editorTools",
        "glass", "blur", "motion", "lockStack", "player", "playerLarge", "playerArt",
        "gaming", "ccGlass", "lightCC", "bannerGlass", "curtain", "pinFace", "keys",
        "recentDeck", "deckTop", "highRefresh", "frameBudget", "darkIcons", "darkIconsLive", "iconPackMask",
        "icehome_resize_on", "icehome_widgets_on", "icehome_genie_on",
        "icehome_curtain_on", "icehome_folder_morph_on", "icehome_dock_glass_on",
        "icehome_icon_glass_on", "icehome_folder_glass_on", "icehome_press_on",
        "icehome_menu_on", "icehome_drawer_on"
    };

    private static final String[] INT_FLAGS = {
        "wake", "tilt", "responsive", "musicTint", "widgetGlass"
    };

    private CompatPanel() {}

    public static String systemProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            String val = (String) get.invoke(null, key, "");
            return val == null ? "" : val.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String hyperOsVersion() {
        String v = systemProp("ro.mi.os.version.name");
        if (v.isEmpty()) v = systemProp("ro.mi.os.version.incremental");
        if (v.isEmpty()) v = systemProp("ro.miui.ui.version.name");
        return v.isEmpty() ? Build.DISPLAY : v;
    }

    public static int hyperOsMajor() {
        String v = systemProp("ro.mi.os.version.name");
        if (v.isEmpty()) v = systemProp("ro.mi.os.version.incremental");
        if (v.isEmpty()) return 0;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c >= '1' && c <= '9') return c - '0';
        }
        return 0;
    }

    public static String pkgVersion(Context ctx, String pkg) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(pkg, 0);
            String vn = pi.versionName == null ? "?" : pi.versionName;
            return vn + " (" + pi.getLongVersionCode() + ")";
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    public static Boolean launcherHasJava(Context ctx, String pkg) {
        try {
            ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_HAS_CODE) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    public static String selfVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return (pi.versionName == null ? "" : pi.versionName) + " (" + pi.getLongVersionCode() + ")";
        } catch (PackageManager.NameNotFoundException ignored) {
            return "";
        }
    }

    /** Privacy-safe plain-text diagnostics report (no calendar data or personal app lists). */
    public static String buildReport(Context ctx, State st, SharedPreferences prefs) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== HyperMorph Diagnostics ===\n");
        sb.append("App: HyperMorph ").append(selfVersion(ctx)).append('\n');

        String osName = systemProp("ro.mi.os.version.name");
        String osInc = systemProp("ro.mi.os.version.incremental");
        String vendorDev = systemProp("ro.product.vendor.device");
        String patch = Build.VERSION.SECURITY_PATCH;

        sb.append("\n[Device]\n");
        sb.append("Model: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("Brand/Product: ").append(Build.BRAND).append(" / ").append(Build.PRODUCT).append('\n');
        sb.append("Codename: ").append(Build.DEVICE);
        if (!vendorDev.isEmpty() && !vendorDev.equals(Build.DEVICE)) sb.append(" (vendor: ").append(vendorDev).append(')');
        sb.append('\n');
        sb.append("Hardware/ABIs: ").append(Build.HARDWARE).append(" · ").append(Arrays.toString(Build.SUPPORTED_ABIS)).append('\n');
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(") · Patch: ").append(patch).append('\n');
        sb.append("HyperOS: ").append(osName.isEmpty() ? hyperOsVersion() : osName);
        if (!osInc.isEmpty()) sb.append(" (").append(osInc).append(')');
        sb.append('\n');
        sb.append("Build: ").append(Build.DISPLAY).append('\n');

        Display d = ctx.getDisplay();
        android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        Configuration cfg = ctx.getResources().getConfiguration();
        int hz = d == null ? 0 : Math.round(d.getRefreshRate());
        boolean dark = (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean powerSave = false;
        try {
            PowerManager pm = ctx.getSystemService(PowerManager.class);
            powerSave = pm != null && pm.isPowerSaveMode();
        } catch (Throwable ignored) {}
        sb.append("Display: ").append(dm.widthPixels).append('x').append(dm.heightPixels)
          .append(" · ").append(dm.densityDpi).append(" dpi · sw").append(cfg.smallestScreenWidthDp)
          .append("dp · ").append(hz).append(" Hz\n");
        sb.append("UI/Locale: ").append(dark ? "Dark" : "Light").append(" · ").append(Locale.getDefault().toLanguageTag())
          .append(" · AnimScale: ").append(ValueAnimator.getDurationScale())
          .append(" · BatterySaver: ").append(powerSave).append('\n');

        sb.append("\n[Scopes]\n");
        sb.append("System UI: ").append(st.sysuiSeen ? (st.sysuiBlocked || st.sysuiFailed ? "Paused" : "Active") : "Waiting")
          .append(" (lock=").append(st.stackReady).append(", shade=").append(st.motionReady)
          .append(", blocked=").append(st.sysuiBlocked).append(", failed=").append(st.sysuiFailed).append(")\n");
        if (st.ambientStatus != null) sb.append("Ambient display: ").append(st.ambientStatus).append('\n');
        if (st.playerStatus != null) sb.append("Last media binding: ").append(st.playerStatus).append('\n');
        Boolean hasJava = launcherHasJava(ctx, st.homePkg);
        sb.append("Launcher (").append(st.homePkg).append("): ").append(st.homeSeen
            ? (st.homeSafeMode ? "Safe mode" : st.homeOk + "/" + st.homeTotal + " hooks")
            : "Waiting")
          .append(" · hasJava=").append(hasJava == null ? "?" : hasJava).append('\n');
        if (st.homeSeen && !st.homeFailed.isEmpty()) sb.append("Failed launcher hooks: ").append(st.homeFailed).append('\n');
        sb.append("Engine: ").append(st.homeEngine).append('\n');
        boolean deckPref = prefs.getBoolean("recentDeck", false);
        sb.append("Workbench Recents: ").append(st.homeSeen
            ? (st.homeRecentDeck ? "Active" : deckPref ? "Unsupported" : "Off")
            : "Waiting").append('\n');

        sb.append("\n[Packages]\n");
        for (String[] row : TARGET_PKGS) {
            String v = pkgVersion(ctx, row[1]);
            sb.append(row[0]).append(" (").append(row[1]).append("): ")
              .append(v == null ? "Not installed" : v).append('\n');
        }

        sb.append("\n[Permissions]\n");
        boolean notifOk = ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        boolean calOk = ctx.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        sb.append("POST_NOTIFICATIONS: ").append(notifOk).append('\n');
        sb.append("READ_CALENDAR: ").append(calOk).append('\n');

        if (prefs != null) {
            List<String> enabled = new ArrayList<>();
            for (String k : BOOL_FLAGS) {
                if (prefs.getBoolean(k, defaultBool(prefs, k))) enabled.add(k);
            }
            for (String k : INT_FLAGS) {
                if (prefs.contains(k) && prefs.getInt(k, 0) != 0) enabled.add(k);
            }
            sb.append("\n[Enabled Features (").append(enabled.size()).append(")]\n");
            sb.append(enabled.isEmpty() ? "none" : String.join(", ", enabled)).append('\n');
            sb.append("Excluded games count: ").append(countCsv(prefs.getString("games", ""))).append('\n');
            sb.append("Blurred Recents count: ").append(countCsv(prefs.getString("privateTasks", ""))).append('\n');
            String pack = prefs.getString("iconPack", "");
            if (pack != null && !pack.isEmpty()) sb.append("Icon pack: ").append(pack).append('\n');
            sb.append("Reset timestamp: ").append(prefs.getLong("reset", 0)).append('\n');
        }
        return sb.toString().trim();
    }

    private static boolean defaultBool(SharedPreferences prefs, String key) {
        if ("recentDeck".equals(key) || "gaming".equals(key) || "lightCC".equals(key)
            || "highRefresh".equals(key) || "frameBudget".equals(key) || "iconPackMask".equals(key)
            || "editorTools".equals(key) || "depth".equals(key) || "playerArt".equals(key)) return true;
        if ("pinFace".equals(key)) return prefs.getBoolean("keys", false);
        if ("player".equals(key)) return prefs.getBoolean("lockStack", false);
        return ("glass".equals(key) || "blur".equals(key)) && prefs.getBoolean("stack", false);
    }

    private static int countCsv(String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0;
        int n = 0;
        for (String part : raw.split(",")) if (!part.trim().isEmpty()) n++;
        return n;
    }

    public static void populate(Context ctx, LinearLayout parent, Miuix.Palette p, State st,
                                SharedPreferences prefs,
                                String updateTag, Runnable onUpdate,
                                Runnable onRecheck, Runnable onRestartHome, Runnable onRestartSysUi,
                                Runnable onRequestNotif, Runnable onRequestCal) {
        if (updateTag != null && !updateTag.isEmpty()) {
            Miuix.Card upd = new Miuix.Card(ctx, p);
            upd.addRow(Miuix.actionRow(ctx, p, "Update available",
                "HyperMorph " + updateTag + " is ready on GitHub Releases",
                "View", p.accent, false, v -> onUpdate.run()));
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.bottomMargin = Miuix.dp(ctx, 12);
            parent.addView(upd, ulp);
        }
        Boolean hasJava = launcherHasJava(ctx, st.homePkg);
        boolean flutterLauncher = Boolean.FALSE.equals(hasJava);

        // Summary hero card
        Miuix.Card hero = new Miuix.Card(ctx, p);
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(Miuix.dp(ctx, 20), Miuix.dp(ctx, 18), Miuix.dp(ctx, 20), Miuix.dp(ctx, 18));

        boolean allGood = st.sysuiSeen && !st.sysuiBlocked && !st.sysuiFailed
            && st.homeSeen && !st.homeSafeMode && st.homeFailed.isEmpty() && !flutterLauncher;
        boolean partial = st.sysuiSeen || st.homeSeen;
        int tone = (st.sysuiBlocked || st.sysuiFailed || st.homeSafeMode || flutterLauncher) ? p.danger
            : allGood ? p.ok : partial ? p.warn : p.textSecondary;
        String headline = flutterLauncher ? "Flutter launcher detected"
            : (st.sysuiBlocked || st.sysuiFailed) ? "System UI effects paused"
            : st.homeSafeMode ? "Launcher safe mode active"
            : allGood ? "Module active"
            : partial ? "Partially connected"
            : "Checking scopes";
        String sub = flutterLauncher
            ? "This launcher build has no Java code (HyperOS 4 / 8.x), so launcher hooks cannot load. System UI scopes may still work."
            : allGood
                ? "System UI and System Launcher hooks are responding normally on " + Build.DEVICE + "."
                : st.sysuiBlocked || st.sysuiFailed
                    ? "Repeated restarts paused effects. Use Diagnostics → Reset all effects to restore."
                    : "Enable System UI, System Launcher and Lock Screen Editor in LSPosed, then recheck.";

        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.addView(Miuix.text(ctx, headline, 19, p.textPrimary, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        headerRow.addView(Miuix.statusPill(ctx,
            allGood ? "Ready" : flutterLauncher ? "Limited" : partial ? "Check" : "Waiting",
            tone, (tone & 0x00FFFFFF) | 0x22000000));
        top.addView(headerRow);

        TextView tvSub = Miuix.text(ctx, sub, 13, p.textSecondary, false);
        tvSub.setLineSpacing(Miuix.dpf(ctx, 2), 1f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Miuix.dp(ctx, 6);
        top.addView(tvSub, subLp);

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = Miuix.dp(ctx, 16);

        TextView recheck = Miuix.button(ctx, p, "Recheck", p.accent, p.accentOn, v -> onRecheck.run());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.rightMargin = Miuix.dp(ctx, 8);
        btnRow.addView(recheck, rlp);

        TextView copy = Miuix.button(ctx, p, "Copy report", p.surfaceAlt, p.textPrimary, v -> {
            ClipboardManager cm = ctx.getSystemService(ClipboardManager.class);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("HyperMorph Diagnostics", buildReport(ctx, st, prefs)));
                Toast.makeText(ctx, "Diagnostics copied", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Miuix.dp(ctx, 8);
        btnRow.addView(copy, clp);

        top.addView(btnRow, brLp);
        hero.addRow(top, false);
        parent.addView(hero);

        // Live Scope Hooks
        parent.addView(Miuix.sectionHeader(ctx, p, "Active scopes"));
        Miuix.Card scopes = new Miuix.Card(ctx, p);
        String sysLabel = !st.sysuiSeen ? "Waiting"
            : (st.sysuiBlocked || st.sysuiFailed) ? "Paused" : "Active";
        int sysTone = !st.sysuiSeen ? p.textSecondary
            : (st.sysuiBlocked || st.sysuiFailed) ? p.danger : p.ok;
        scopes.addRow(Miuix.infoRow(ctx, p, "System UI",
            st.sysuiSeen ? ("Lock stack: " + (st.stackReady ? "Ready" : "Unavailable")
                + " · Shade: " + (st.motionReady ? "Ready" : "Unavailable"))
                : "com.android.systemui",
            sysLabel, sysTone));

        String homeSub = flutterLauncher ? "Flutter launcher (hasCode=false) — Java hooks unsupported"
            : !st.homeSeen ? "Restart launcher or tap Recheck for live hooks"
            : st.homeSafeMode ? "Safe mode active after repeated crashes"
            : (st.homeTotal == 0 ? "Core hooks loaded" : st.homeOk + " / " + st.homeTotal + " optional effects hooked")
              + " · " + st.homeEngine;
        String homeLabel = flutterLauncher ? "Unsupported"
            : !st.homeSeen ? "Waiting"
            : st.homeSafeMode ? "Safe mode"
            : !st.homeFailed.isEmpty() ? "Partial" : "Active";
        int homeTone = (flutterLauncher || st.homeSafeMode) ? p.danger
            : !st.homeSeen ? p.textSecondary
            : !st.homeFailed.isEmpty() ? p.warn : p.ok;
        scopes.addRow(Miuix.infoRow(ctx, p, "System Launcher", homeSub, homeLabel, homeTone));

        if (st.homeSeen && !st.homeFailed.isEmpty()) {
            scopes.addRow(Miuix.infoRow(ctx, p, "Failed launcher hooks", st.homeFailed, "Issue", p.warn));
        }

        boolean deckPref = prefs.getBoolean("recentDeck", false);
        scopes.addRow(Miuix.infoRow(ctx, p, "Workbench Recents",
            flutterLauncher ? "Unavailable on Flutter launcher"
                : st.homeSeen ? (st.homeRecentDeck ? "Horizontal Recents hook active"
                    : deckPref ? "Horizontal Recents unavailable on this launcher" : "Disabled in settings")
                : "com.miui.home",
            flutterLauncher ? "Off" : !st.homeSeen ? "Waiting" : st.homeRecentDeck ? "Active" : deckPref ? "Unsupported" : "Off",
            flutterLauncher ? p.danger : !st.homeSeen ? p.textSecondary : st.homeRecentDeck ? p.ok : deckPref ? p.warn : p.textSecondary));

        String aodVer = pkgVersion(ctx, "com.miui.aod");
        scopes.addRow(Miuix.infoRow(ctx, p, "Lock Screen Editor",
            aodVer == null ? "com.miui.aod not installed" : "com.miui.aod · " + aodVer,
            aodVer == null ? "Missing" : "Installed",
            aodVer == null ? p.warn : p.accent));
        parent.addView(scopes);

        LinearLayout restartWrap = new LinearLayout(ctx);
        restartWrap.setOrientation(LinearLayout.HORIZONTAL);
        restartWrap.setPadding(0, Miuix.dp(ctx, 10), 0, 0);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = Miuix.dp(ctx, 5);
        restartWrap.addView(Miuix.button(ctx, p, "Restart Launcher", p.surface, p.accent, v -> onRestartHome.run()), lLp);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sLp.leftMargin = Miuix.dp(ctx, 5);
        restartWrap.addView(Miuix.button(ctx, p, "Restart System UI", p.surface, p.accent, v -> onRestartSysUi.run()), sLp);
        parent.addView(restartWrap);

        parent.addView(Miuix.sectionHeader(ctx, p, "Device compatibility"));
        Miuix.Card matrix = new Miuix.Card(ctx, p);
        int major = hyperOsMajor();
        boolean phone = ctx.getResources().getConfiguration().smallestScreenWidthDp < 600;
        matrix.addRow(Miuix.infoRow(ctx, p, phone ? "HyperOS 3 phones" : "HyperOS 3 tablets",
            phone ? "Xiaomi controls always-on display. Lock screen media depends on the System UI build."
                  : "Tested on Redmi Pad Pro and POCO Pad 5G hardware (ruan).",
            (major == 3 ? "Current · " : "") + (phone ? "Beta" : "Tested"), phone ? p.warn : p.ok));
        matrix.addRow(Miuix.infoRow(ctx, p, "HyperOS 2",
            "Untested. Core shade, banners and basic spring effects may work. Workbench Recents, Control Centre Studio layouts, Lock Screen Editor (com.miui.aod) and Themes 11.5.3.1 picker hooks may fail or differ.",
            major == 2 ? "Current · Partial" : "Partial", p.warn));
        matrix.addRow(Miuix.infoRow(ctx, p, "HyperOS 4",
            "Flutter launcher (8.x, hasCode=false) blocks ALL launcher hooks: Workbench Recents, Bending recents, Resizable folders, Dark app icons, Genie transitions, Glass dock/icons/folders, Folder spring, Icon press, Shortcut menus and App drawer entrance. System UI & AOD hooks vary by build.",
            major == 4 ? "Current · Limited" : "Limited", p.danger));
        parent.addView(matrix);
        parent.addView(Miuix.footnote(ctx, p,
            "Requires Android 13 or later and LSPosed. Recents and folders depend on the launcher build. Include Copy report when filing issues."));

        // Device & OS
        parent.addView(Miuix.sectionHeader(ctx, p, "Device environment"));
        Miuix.Card env = new Miuix.Card(ctx, p);
        env.addRow(Miuix.infoRow(ctx, p, "Device", Build.MANUFACTURER + " " + Build.MODEL, Build.DEVICE, p.accent));
        env.addRow(Miuix.infoRow(ctx, p, "HyperOS", hyperOsVersion(), "ROM", p.textSecondary));
        env.addRow(Miuix.infoRow(ctx, p, "Android", Build.VERSION.RELEASE, "API " + Build.VERSION.SDK_INT, p.textSecondary));
        Display d = ctx.getDisplay();
        android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int hz = d == null ? 0 : Math.round(d.getRefreshRate());
        env.addRow(Miuix.infoRow(ctx, p, "Display",
            dm.widthPixels + " × " + dm.heightPixels + " · " + dm.densityDpi + " dpi",
            hz + " Hz", hz >= 90 ? p.ok : p.textSecondary));
        env.addRow(Miuix.infoRow(ctx, p, "HyperMorph", selfVersion(ctx), "Installed", p.accent));
        parent.addView(env);

        // Target packages
        parent.addView(Miuix.sectionHeader(ctx, p, "System components"));
        Miuix.Card pkgs = new Miuix.Card(ctx, p);
        for (String[] row : TARGET_PKGS) {
            String v = pkgVersion(ctx, row[1]);
            pkgs.addRow(Miuix.infoRow(ctx, p, row[0], row[1],
                v == null ? "Not installed" : v,
                v == null ? p.textTertiary : p.textSecondary));
        }
        parent.addView(pkgs);

        // Permissions
        parent.addView(Miuix.sectionHeader(ctx, p, "Permissions"));
        Miuix.Card perms = new Miuix.Card(ctx, p);
        boolean notifOk = ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        boolean calOk = ctx.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        perms.addRow(Miuix.actionRow(ctx, p, "Notifications",
            "Required for test alerts and lock screen previews",
            notifOk ? "Granted" : "Allow", notifOk ? p.ok : p.warn, false,
            v -> { if (!notifOk) onRequestNotif.run(); }));
        perms.addRow(Miuix.actionRow(ctx, p, "Calendar",
            "Used only for the optional upcoming-event clock widget",
            calOk ? "Granted" : "Allow", calOk ? p.ok : p.textSecondary, false,
            v -> { if (!calOk) onRequestCal.run(); }));
        parent.addView(perms);
    }
}

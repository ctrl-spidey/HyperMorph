package dev.spider.hypermorph;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import dev.spider.hypermorph.ui.CompatPanel;
import dev.spider.hypermorph.ui.Miuix;
import java.util.*;

/**
 * HyperMorph settings application — HyperOS 3 / Miuix design system.
 * Adaptive Master-Detail split-pane on tablets, instant global search across all settings,
 * automatic light/dark theming, and live System UI / Launcher compatibility checks.
 */
public class Main extends Activity {
    private static final int CAT_COMPAT = 0;
    private static final int CAT_CONTROL = 1;
    private static final int CAT_NOTIF = 2;
    private static final int CAT_LOCK = 3;
    private static final int CAT_RECENTS = 4;
    private static final int CAT_LAUNCHER = 5;
    private static final int CAT_GAMING = 6;
    private static final int CAT_TOOLS = 7;

    private static final int TEST_PERMISSION = 42;
    private static final int LOCK_PERMISSION = 43;
    private static final int CAL_PERMISSION = 44;
    private static final int BANNER_PERMISSION = 45;
    private static final int FONT_PICK_CODE = 78;

    private static final String[] CAT_TITLES = {
        "Compatibility",
        "Control Centre",
        "Notifications & Volume",
        "Lock Screen & Clock",
        "Recents & Workbench",
        "Home & Launcher",
        "Security & Gaming",
        "Diagnostics & Tools"
    };

    private static final String[] CAT_SUBTITLES = {
        "Scope status & device info",
        "Layout, glass & opening wave",
        "Shade, banners & volume bar",
        "Clocks, fonts, wallpapers & media",
        "OriginOS 7 Workbench layout",
        "Folders, stacks, Genie & dock",
        "Gaming pause, PIN & transitions",
        "Test alerts, info & reset"
    };

    private static final int[] CAT_ICON_KINDS = {
        Miuix.ICON_COMPAT,
        Miuix.ICON_CONTROL,
        Miuix.ICON_NOTIF,
        Miuix.ICON_LOCK,
        Miuix.ICON_RECENTS,
        Miuix.ICON_LAUNCHER,
        Miuix.ICON_GAMING,
        Miuix.ICON_TOOLS
    };

    private static final int[] CAT_COLORS = {
        0xFF34C759,
        0xFF3482FF,
        0xFFFF9F0A,
        0xFF5E5CE6,
        0xFF00B8D9,
        0xFF30B0C7,
        0xFFFF453A,
        0xFF8E8E93
    };

    /** Searchable index entry pointing directly to a setting inside its category. */
    private static final class SearchItem {
        final int cat;
        final String title;
        final String keywords;
        final String prefKey;
        final boolean isNumeric;
        final boolean isToggle;
        final String unit;
        final int defVal;

        SearchItem(int cat, String title, String keywords, String prefKey, boolean isToggle, boolean isNumeric, int defVal, String unit) {
            this.cat = cat;
            this.title = title;
            this.keywords = keywords == null ? "" : keywords.toLowerCase(Locale.ROOT);
            this.prefKey = prefKey;
            this.isToggle = isToggle;
            this.isNumeric = isNumeric;
            this.defVal = defVal;
            this.unit = unit;
        }
    }

    private final List<SearchItem> searchIndex = new ArrayList<>();
    private final Map<String, View> rowAnchors = new HashMap<>();

    private SharedPreferences prefs;
    private Miuix.Palette pal;
    private final CompatPanel.State compat = new CompatPanel.State();

    private boolean twoPane;
    private boolean showingDetail;
    private int selectedCat = CAT_COMPAT;
    private String pendingHighlightKey;
    private long editVersion;

    private LinearLayout masterList;
    private LinearLayout searchResults;
    private EditText searchInput;
    private TextView searchClear;
    private TextView miniStatusText;
    private View miniStatusDot;
    private View masterPane;
    private View detailPane;
    private View paneDivider;
    private ScrollView detailScroll;
    private LinearLayout detailContent;
    private LinearLayout detailHeader;
    private TextView detailTitle;
    private View backButton;

    private FrameLayout shadePreview;
    private View clockPreview;
    private android.graphics.Bitmap lockPreviewWall;
    private Wallpapers.Entry lockSelectedWall;
    private String lockWallCategory = "All";
    private TextView testHint;

    private final View[] catRows = new View[CAT_TITLES.length];
    private final TextView[] catBadges = new TextView[CAT_TITLES.length];

    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            compat.sysuiSeen = true;
            String text = i.getStringExtra("status");
            if (text != null) compat.sysuiText = text;
            compat.sysuiBlocked = i.getBooleanExtra("blocked", text != null && text.toLowerCase(Locale.ROOT).contains("paused"));
            compat.sysuiFailed = i.getBooleanExtra("failed", false);
            compat.stackReady = i.getBooleanExtra("stackReady", text != null && text.contains("Lock screen ready"));
            compat.motionReady = i.getBooleanExtra("motionReady", text != null && text.contains("Shade ready"));
            updateStatusChrome();
            if (selectedCat == CAT_COMPAT) renderCategory(CAT_COMPAT, false);
        }
    };

    private final BroadcastReceiver homeStatusReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            compat.homeSeen = true;
            compat.homeSafeMode = i.getBooleanExtra("safeMode", false);
            compat.homeOk = i.getIntExtra("ok", 0);
            compat.homeTotal = i.getIntExtra("total", 0);
            String failed = i.getStringExtra("failed");
            compat.homeFailed = failed == null ? "" : failed;
            String eng = i.getStringExtra("engine");
            compat.homeEngine = (eng == null || eng.isEmpty()) ? "Xposed" : eng;
            String pkg = i.getStringExtra("launcherPkg");
            if (pkg != null && !pkg.isEmpty()) compat.homePkg = pkg;
            compat.homeRecentDeck = i.getBooleanExtra("recentDeck", false);
            updateStatusChrome();
            if (selectedCat == CAT_COMPAT) renderCategory(CAT_COMPAT, false);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = Prefs.data(this);
        pal = Miuix.Palette.of(this);
        editVersion = prefs.getLong("dialEdit", 0);
        if (saved != null) {
            selectedCat = saved.getInt("cat", CAT_COMPAT);
            showingDetail = saved.getBoolean("detail", false);
        }

        buildSearchIndex();

        // Adaptive tablet split-pane threshold: 680dp handles tablet portrait (800dp) & landscape (1280dp).
        int widthDp = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density);
        twoPane = widthDp >= 680;

        Window win = getWindow();
        win.setStatusBarColor(pal.paneBg);
        win.setNavigationBarColor(pal.bg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(pal.bg);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets pad = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(pad.left, pad.top, pad.right, pad.bottom);
            return in;
        });

        masterPane = buildMasterPane(widthDp);
        detailPane = buildDetailPane();

        if (twoPane) {
            int masterW = Math.min(Miuix.dp(this, 360), Math.max(Miuix.dp(this, 290),
                Math.round(getResources().getDisplayMetrics().widthPixels * 0.34f)));
            root.addView(masterPane, new LinearLayout.LayoutParams(masterW, ViewGroup.LayoutParams.MATCH_PARENT));

            paneDivider = new View(this);
            paneDivider.setBackgroundColor(pal.divider);
            root.addView(paneDivider, new LinearLayout.LayoutParams(Math.max(1, Miuix.dp(this, 0.7f)), ViewGroup.LayoutParams.MATCH_PARENT));

            root.addView(detailPane, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } else {
            root.addView(masterPane, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(detailPane, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            masterPane.setVisibility(showingDetail ? View.GONE : View.VISIBLE);
            detailPane.setVisibility(showingDetail ? View.VISIBLE : View.GONE);
        }

        setContentView(root);
        WindowInsetsController wic = win.getInsetsController();
        if (wic != null) {
            int flags = pal.dark ? 0 : (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            wic.setSystemBarsAppearance(flags,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }

        if (saved != null && saved.containsKey("query")) {
            String q = saved.getString("query", "");
            if (!q.isEmpty()) searchInput.setText(q);
        }

        selectCategory(selectedCat, false);
        updateStatusChrome();
        detailContent.postDelayed(() -> Updater.check(this, false, this::onUpdateStatusChanged), 1500);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("cat", selectedCat);
        out.putBoolean("detail", showingDetail);
        if (searchInput != null) out.putString("query", searchInput.getText().toString());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs.getLong("dialEdit", 0) != editVersion) recreate();
        Updater.check(this, false, this::onUpdateStatusChanged);
    }

    private void onUpdateStatusChanged() {
        updateStatusChrome();
        if (selectedCat == CAT_COMPAT || selectedCat == CAT_TOOLS) renderCategory(selectedCat, false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerReceiver(statusReceiver, new IntentFilter(Prefs.ACTION + ".STATUS"), RECEIVER_EXPORTED);
        registerReceiver(homeStatusReceiver, new IntentFilter("dev.spider.hypermorph.HOME_STATUS"), RECEIVER_EXPORTED);
        recheckScopes();
        if (detailContent != null) {
            detailContent.postDelayed(() -> {
                if (!isDestroyed() && !isFinishing() && (!compat.homeSeen || !compat.sysuiSeen)) recheckScopes();
            }, 1800);
        }
    }

    @Override
    protected void onStop() {
        try { unregisterReceiver(statusReceiver); } catch (Throwable ignored) {}
        try { unregisterReceiver(homeStatusReceiver); } catch (Throwable ignored) {}
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (searchInput != null && searchInput.getText().length() > 0) {
            searchInput.setText("");
            return;
        }
        if (!twoPane && showingDetail) {
            showingDetail = false;
            masterPane.setVisibility(View.VISIBLE);
            detailPane.setVisibility(View.GONE);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != FONT_PICK_CODE || result != RESULT_OK || data == null || data.getData() == null) return;
        Context app = getApplicationContext();
        new Thread(() -> {
            String message = ClockFont.install(app, data.getData());
            runOnUiThread(() -> Toast.makeText(app, message, Toast.LENGTH_LONG).show());
        }, "Clock font import").start();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] names, int[] grants) {
        super.onRequestPermissionsResult(request, names, grants);
        if (request == BANNER_PERMISSION && grants.length > 0 && grants[0] == 0) TestNotifications.banner(this);
        if (request == CAL_PERMISSION) {
            refreshSystemUi();
            if (selectedCat == CAT_COMPAT) renderCategory(CAT_COMPAT, false);
        }
        if (request == TEST_PERMISSION || request == LOCK_PERMISSION) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) sendTests(request == LOCK_PERMISSION);
            else showNotificationSettings(null);
        }
    }

    private void recheckScopes() {
        refreshSystemUi();
        sendBroadcast(new Intent("dev.spider.hypermorph.PING_HOME").setPackage("com.miui.home"));
    }

    private void refreshSystemUi() {
        sendBroadcast(new Intent(Prefs.ACTION).setPackage("com.android.systemui"));
    }

    private void restartHome() {
        sendBroadcast(new Intent("dev.spider.hypermorph.RELOAD_HOME").setPackage("com.miui.home"));
        Toast.makeText(this, "Restarting System Launcher", Toast.LENGTH_SHORT).show();
        if (detailContent != null) {
            detailContent.postDelayed(this::recheckScopes, 1800);
        }
    }

    private void restartSysUi() {
        Miuix.confirm(this, "Restart System UI",
            "Reloads System UI, status bar and Control Centre to apply hook changes. Your screen may blink for a second.",
            "Restart", () -> {
                sendBroadcast(new Intent("dev.spider.hypermorph.RELOAD_SYSUI").setPackage("com.android.systemui"));
                Toast.makeText(this, "Restarting System UI", Toast.LENGTH_SHORT).show();
                if (detailContent != null) {
                    detailContent.postDelayed(this::recheckScopes, 2600);
                }
            });
    }

    private void sendGaming() {
        sendBroadcast(new Intent("dev.spider.hypermorph.GAMING").setPackage("com.miui.home")
            .putExtra("gaming", enabled("gaming"))
            .putExtra("games", prefs.getString("games", "")));
    }

    private View buildMasterPane(int widthDp) {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setBackgroundColor(pal.paneBg);

        // Header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Miuix.dp(this, 20), Miuix.dp(this, 22), Miuix.dp(this, 20), Miuix.dp(this, 10));

        TextView title = Miuix.text(this, "HyperMorph", 26, pal.textPrimary, true);
        title.setLetterSpacing(-0.025f);
        head.addView(title);

        String ver = "";
        try { ver = "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException ignored) {}

        LinearLayout statusLine = new LinearLayout(this);
        statusLine.setOrientation(LinearLayout.HORIZONTAL);
        statusLine.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Miuix.dp(this, 6);

        miniStatusDot = new View(this);
        miniStatusDot.setBackground(Miuix.round(this, pal.textTertiary, 99));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Miuix.dp(this, 7), Miuix.dp(this, 7));
        dlp.rightMargin = Miuix.dp(this, 7);
        statusLine.addView(miniStatusDot, dlp);

        miniStatusText = Miuix.text(this, "Checking scopes · " + ver, 12.5f, pal.textSecondary, false);
        miniStatusText.setSingleLine(true);
        statusLine.addView(miniStatusText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(statusLine, slp);
        pane.addView(head);

        // Search Bar
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setPadding(Miuix.dp(this, 16), Miuix.dp(this, 4), Miuix.dp(this, 16), Miuix.dp(this, 10));

        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(Miuix.round(this, pal.surface, 14));
        searchBox.setPadding(Miuix.dp(this, 12), 0, Miuix.dp(this, 8), 0);

        searchBox.addView(new Miuix.SearchIconView(this, pal.textSecondary),
            new LinearLayout.LayoutParams(Miuix.dp(this, 18), Miuix.dp(this, 18)));

        searchInput = new EditText(this);
        searchInput.setHint("Search settings");
        searchInput.setHintTextColor(pal.textTertiary);
        searchInput.setTextColor(pal.textPrimary);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        searchInput.setTypeface(Miuix.sansRegular());
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setPadding(Miuix.dp(this, 9), Miuix.dp(this, 10), Miuix.dp(this, 6), Miuix.dp(this, 10));
        searchBox.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        searchClear = Miuix.text(this, "Clear", 12.5f, pal.accent, true);
        searchClear.setPadding(Miuix.dp(this, 8), Miuix.dp(this, 6), Miuix.dp(this, 8), Miuix.dp(this, 6));
        searchClear.setVisibility(View.GONE);
        searchClear.setOnClickListener(v -> searchInput.setText(""));
        searchBox.addView(searchClear);

        searchWrap.addView(searchBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Miuix.dp(this, 42)));
        pane.addView(searchWrap);

        // Scrollable category list + live search results
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setPadding(Miuix.dp(this, 14), Miuix.dp(this, 2), Miuix.dp(this, 14), Miuix.dp(this, 24));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);

        masterList = new LinearLayout(this);
        masterList.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < CAT_TITLES.length; i++) {
            final int cat = i;
            if (i == 1 || i == 4 || i == 6) {
                View gap = new View(this);
                masterList.addView(gap, new LinearLayout.LayoutParams(1, Miuix.dp(this, 12)));
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Miuix.dp(this, 58));
            row.setPadding(Miuix.dp(this, 12), Miuix.dp(this, 9), Miuix.dp(this, 12), Miuix.dp(this, 9));

            row.addView(new Miuix.CategoryIconView(this, CAT_ICON_KINDS[i], CAT_COLORS[i]),
                new LinearLayout.LayoutParams(Miuix.dp(this, 32), Miuix.dp(this, 32)));

            LinearLayout copy = new LinearLayout(this);
            copy.setOrientation(LinearLayout.VERTICAL);
            TextView tvT = Miuix.text(this, CAT_TITLES[i], 14.5f, pal.textPrimary, true);
            copy.addView(tvT);
            TextView tvS = Miuix.text(this, CAT_SUBTITLES[i], 11.8f, pal.textSecondary, false);
            tvS.setSingleLine(true);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = Miuix.dp(this, 2);
            copy.addView(tvS, subLp);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = Miuix.dp(this, 12);
            clp.rightMargin = Miuix.dp(this, 6);
            row.addView(copy, clp);

            TextView badge = Miuix.statusPill(this, "", pal.accent, pal.accentSoft);
            badge.setVisibility(View.GONE);
            row.addView(badge);
            catBadges[i] = badge;

            if (!twoPane) {
                Miuix.ChevronView cv = new Miuix.ChevronView(this, pal.textTertiary);
                LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(Miuix.dp(this, 14), Miuix.dp(this, 14));
                chLp.leftMargin = Miuix.dp(this, 6);
                row.addView(cv, chLp);
            }

            row.setClickable(true);
            row.setOnClickListener(v -> selectCategory(cat, !twoPane));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Miuix.dp(this, 3);
            masterList.addView(row, rlp);
            catRows[i] = row;
        }
        inner.addView(masterList);

        searchResults = new LinearLayout(this);
        searchResults.setOrientation(LinearLayout.VERTICAL);
        searchResults.setVisibility(View.GONE);
        inner.addView(searchResults);

        sv.addView(inner);
        pane.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        searchInput.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                filterSearch(s == null ? "" : s.toString());
            }
        });

        return pane;
    }

    private View buildDetailPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setBackgroundColor(pal.bg);

        // Top detail bar (shows back arrow in single-pane mode)
        detailHeader = new LinearLayout(this);
        detailHeader.setOrientation(LinearLayout.HORIZONTAL);
        detailHeader.setGravity(Gravity.CENTER_VERTICAL);
        detailHeader.setPadding(Miuix.dp(this, twoPane ? 26 : 12), Miuix.dp(this, 16), Miuix.dp(this, 24), Miuix.dp(this, 8));

        if (!twoPane) {
            LinearLayout backWrap = new LinearLayout(this);
            backWrap.setGravity(Gravity.CENTER);
            backWrap.setBackground(Miuix.ripple(this, 0, pal.ripple, 99));
            backWrap.addView(new Miuix.BackIconView(this, pal.textPrimary),
                new LinearLayout.LayoutParams(Miuix.dp(this, 22), Miuix.dp(this, 22)));
            backWrap.setClickable(true);
            backWrap.setOnClickListener(v -> onBackPressed());
            backButton = backWrap;
            detailHeader.addView(backWrap, new LinearLayout.LayoutParams(Miuix.dp(this, 40), Miuix.dp(this, 40)));
        }

        detailTitle = Miuix.text(this, CAT_TITLES[selectedCat], twoPane ? 26 : 22, pal.textPrimary, true);
        detailTitle.setLetterSpacing(-0.025f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!twoPane) tlp.leftMargin = Miuix.dp(this, 4);
        detailHeader.addView(detailTitle, tlp);

        pane.addView(detailHeader);

        detailScroll = new ScrollView(this);
        detailScroll.setVerticalScrollBarEnabled(false);
        detailScroll.setClipToPadding(false);

        FrameLayout centerWrap = new FrameLayout(this);
        detailContent = new LinearLayout(this);
        detailContent.setOrientation(LinearLayout.VERTICAL);
        int hPad = Miuix.dp(this, twoPane ? 26 : 16);
        detailContent.setPadding(hPad, Miuix.dp(this, 4), hPad, Miuix.dp(this, 36));
        int maxW = Miuix.dp(this, 720);
        FrameLayout.LayoutParams dclp = new FrameLayout.LayoutParams(
            twoPane ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        centerWrap.addView(detailContent, dclp);
        // Cap width gracefully inside very wide landscape panes
        detailScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int avail = r - l;
            int target = Math.min(avail, maxW);
            ViewGroup.LayoutParams cur = detailContent.getLayoutParams();
            if (cur.width != target && target > 0) {
                cur.width = target;
                detailContent.setLayoutParams(cur);
            }
        });

        detailScroll.addView(centerWrap);
        pane.addView(detailScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return pane;
    }

    private void updateStatusChrome() {
        if (miniStatusDot == null || miniStatusText == null) return;
        String ver = "";
        try { ver = "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException ignored) {}

        boolean allGood = compat.sysuiSeen && !compat.sysuiBlocked && !compat.sysuiFailed
            && compat.homeSeen && !compat.homeSafeMode && compat.homeFailed.isEmpty();
        boolean issue = compat.sysuiBlocked || compat.sysuiFailed || compat.homeSafeMode;
        int dotColor = issue ? pal.danger : allGood ? pal.ok : (compat.sysuiSeen || compat.homeSeen) ? pal.warn : pal.textTertiary;
        String label = issue ? "Paused" : allGood ? "Active" : (compat.sysuiSeen || compat.homeSeen) ? "Partial" : "Checking";
        miniStatusDot.setBackground(Miuix.round(this, dotColor, 99));
        miniStatusText.setText(label + (ver.isEmpty() ? "" : " · " + ver));

        TextView cb = catBadges[CAT_COMPAT];
        if (cb != null) {
            cb.setText(label);
            cb.setTextColor(dotColor);
            cb.setBackground(Miuix.round(this, (dotColor & 0x00FFFFFF) | 0x22000000, 100));
            cb.setVisibility(View.VISIBLE);
        }

        TextView ub = catBadges[CAT_TOOLS];
        if (ub != null) {
            String updateTag = Updater.cachedUpdateTag(this);
            if (updateTag != null) {
                ub.setText("Update");
                ub.setTextColor(pal.accent);
                ub.setBackground(Miuix.round(this, (pal.accent & 0x00FFFFFF) | 0x22000000, 100));
                ub.setVisibility(View.VISIBLE);
            } else {
                ub.setVisibility(View.GONE);
            }
        }
    }

    private void selectCategory(int cat, boolean openDetailPane) {
        selectedCat = Math.max(0, Math.min(CAT_TITLES.length - 1, cat));
        for (int i = 0; i < catRows.length; i++) {
            View r = catRows[i];
            if (r == null) continue;
            boolean active = twoPane && i == selectedCat;
            r.setBackground(Miuix.ripple(this, active ? pal.surfaceSelected : 0, pal.ripple, 14));
        }
        renderCategory(selectedCat, true);
        if (!twoPane && openDetailPane) {
            showingDetail = true;
            masterPane.setVisibility(View.GONE);
            detailPane.setVisibility(View.VISIBLE);
        }
    }

    private void renderCategory(int cat, boolean animate) {
        final int keepY = animate ? 0 : detailScroll.getScrollY();
        rowAnchors.clear();
        detailTitle.setText(CAT_TITLES[cat]);
        detailContent.removeAllViews();
        shadePreview = null;
        clockPreview = null;
        testHint = null;

        switch (cat) {
            case CAT_COMPAT -> CompatPanel.populate(this, detailContent, pal, compat, prefs,
                Updater.cachedUpdateTag(this),
                () -> Updater.check(this, true, this::onUpdateStatusChanged),
                this::recheckScopes, this::restartHome, this::restartSysUi,
                () -> requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, TEST_PERMISSION),
                () -> requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, CAL_PERMISSION));
            case CAT_CONTROL -> buildControlCentre(detailContent);
            case CAT_NOTIF -> buildNotificationsAndVolume(detailContent);
            case CAT_LOCK -> buildLockScreen(detailContent);
            case CAT_RECENTS -> buildRecents(detailContent);
            case CAT_LAUNCHER -> buildLauncher(detailContent);
            case CAT_GAMING -> buildGamingAndSecurity(detailContent);
            case CAT_TOOLS -> buildTools(detailContent);
        }

        if (pendingHighlightKey != null) {
            String key = pendingHighlightKey;
            pendingHighlightKey = null;
            View target = rowAnchors.get(key);
            if (target != null) {
                detailScroll.post(() -> {
                    int[] loc = new int[2];
                    int[] sLoc = new int[2];
                    target.getLocationOnScreen(loc);
                    detailScroll.getLocationOnScreen(sLoc);
                    int targetY = Math.max(0, detailScroll.getScrollY() + (loc[1] - sLoc[1]) - Miuix.dp(this, 80));
                    detailScroll.smoothScrollTo(0, targetY);
                    Miuix.pulseHighlight(target, pal);
                });
            }
        } else if (animate) {
            detailScroll.scrollTo(0, 0);
            detailContent.setAlpha(0.55f);
            detailContent.animate().alpha(1f).setDuration(150).start();
        } else {
            detailScroll.post(() -> detailScroll.scrollTo(0, keepY));
        }
    }

    // ─── Category Builders ────────────────────────────────────────────────────

    private void buildControlCentre(LinearLayout root) {
        Miuix.Card presets = new Miuix.Card(this, pal);
        presets.addRow(anchor("centreEditor", Miuix.actionRow(this, pal,
            "Appearance and saved looks",
            "Edit finishes, tile sizes, spacing and up to three saved presets",
            null, pal.accent, false, v -> {
                String[] slots = new String[CentreProfile.SLOTS];
                for (int i = 0; i < slots.length; i++) slots[i] = prefs.getString(CentreProfile.slot(i), null);
                CentreEditor.open(v, CentreProfile.read(prefs.getString(CentreProfile.KEY, CentreProfile.DEFAULT)), slots, (p, saved) -> {
                    if (p == null) return;
                    SharedPreferences.Editor editor = prefs.edit().putString(CentreProfile.KEY, p.toString());
                    if (!p.enabled()) editor.putBoolean("wave", false);
                    for (int i = 0; i < saved.length; i++) if (saved[i] != null) editor.putString(CentreProfile.slot(i), saved[i]);
                    editor.apply();
                    refreshSystemUi();
                    if (selectedCat == CAT_CONTROL) renderCategory(CAT_CONTROL, false);
                });
            })));
        presets.addRow(anchor("colorPreset", Miuix.actionRow(this, pal,
            "Apply ColorOS layout and motion",
            "Applies glass circles, labelled shortcuts and the opening wave preset",
            "Preset", pal.accent, false, v -> {
                prefs.edit()
                    .putString(CentreProfile.KEY, CentreProfile.COLOR)
                    .putBoolean("wave", true).putInt("waveGap", 32).putInt("waveTime", 390)
                    .putInt("waveBounce", 48).putInt("follow", 100).putInt("trap", 100)
                    .putInt("drop", 20).putInt("rowBlur", 0).putInt("depthZoom", 20).putInt("panelDim", 40)
                    .apply();
                refreshSystemUi();
                renderCategory(CAT_CONTROL, false);
                Toast.makeText(this, "ColorOS preset applied", Toast.LENGTH_SHORT).show();
            })));
        root.addView(presets);
        root.addView(Miuix.footnote(this, pal,
            "Tap the pencil or hold empty space in Control Centre to swap, move or resize controls."));

        root.addView(Miuix.sectionHeader(this, pal, "Opening wave"));
        Miuix.Card wave = new Miuix.Card(this, pal);
        wave.addRow(anchor("wave", toggleRow("ColorOS opening wave", "Staggered spring entrance on panel pull-down", "wave", false)));

        // Interactive minimal tile wave preview
        LinearLayout demoWrap = new LinearLayout(this);
        demoWrap.setOrientation(LinearLayout.VERTICAL);
        demoWrap.setPadding(Miuix.dp(this, 18), Miuix.dp(this, 10), Miuix.dp(this, 18), Miuix.dp(this, 14));
        LinearLayout demo = new LinearLayout(this);
        demo.setOrientation(LinearLayout.VERTICAL);
        demo.setBackground(Miuix.round(this, pal.surfaceAlt, 16));
        demo.setPadding(Miuix.dp(this, 10), Miuix.dp(this, 10), Miuix.dp(this, 10), Miuix.dp(this, 10));
        for (int r = 0; r < 3; r++) {
            LinearLayout line = new LinearLayout(this);
            for (int j = 0; j < (r == 0 ? 2 : 6); j++) {
                View tile = new View(this);
                int c = r == 0 ? (j == 0 ? pal.accent : (pal.dark ? 0xFF47474D : 0xFFCFCFD6))
                    : (j == r ? (pal.accent & 0x00FFFFFF) | 0xA8000000 : (pal.dark ? 0xFF39393E : 0xFFDCDCE2));
                tile.setBackground(Miuix.round(this, c, 10));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Miuix.dp(this, r == 0 ? 34 : 24), 1f);
                lp.setMargins(Miuix.dp(this, 4), Miuix.dp(this, 3), Miuix.dp(this, 4), Miuix.dp(this, 3));
                line.addView(tile, lp);
            }
            demo.addView(line);
        }
        demo.setOnClickListener(v -> {
            for (int i = 0; i < 3; i++) {
                View row = demo.getChildAt(i);
                row.animate().cancel();
                row.setTranslationY(-Miuix.dp(this, 18));
                row.setScaleY(0.65f);
                row.animate().translationY(0).scaleY(1)
                    .setStartDelay(i * (long) prefs.getInt("waveGap", 32))
                    .setDuration(prefs.getInt("waveTime", 390))
                    .setInterpolator(t -> ShadeMath.pop(t, prefs.getInt("waveBounce", 48)))
                    .start();
            }
        });
        demoWrap.addView(demo);
        TextView hint = Miuix.text(this, "Tap tiles to preview wave timing", 12, pal.textTertiary, false);
        hint.setPadding(Miuix.dp(this, 2), Miuix.dp(this, 6), 0, 0);
        demoWrap.addView(hint);
        wave.addRow(demoWrap);

        wave.addRow(anchor("waveGap", sliderRow("Wave spacing", "waveGap", 8, 65, 32, " ms")));
        wave.addRow(anchor("waveTime", sliderRow("Row duration", "waveTime", 200, 750, 390, " ms")));
        wave.addRow(anchor("waveBounce", sliderRow("Bounce", "waveBounce", 0, 100, 48, "%")));
        root.addView(wave);

        root.addView(Miuix.sectionHeader(this, pal, "Advanced wave tuning"));
        Miuix.Card adv = new Miuix.Card(this, pal);
        adv.addRow(anchor("follow", sliderRow("Follow finger", "follow", 0, 200, 100, "%")));
        adv.addRow(anchor("trap", sliderRow("Perspective", "trap", 0, 200, 100, "%")));
        adv.addRow(anchor("drop", sliderRow("Row drop", "drop", 0, 40, 20, " dp")));
        adv.addRow(anchor("rowBlur", sliderRow("Row blur", "rowBlur", 0, 12, 0, " dp")));
        adv.addRow(anchor("depthZoom", sliderRow("Background depth", "depthZoom", 0, 40, 12, "")));
        adv.addRow(anchor("panelDim", sliderRow("Background dimming", "panelDim", 0, 90, 40, "%")));
        root.addView(adv);

        root.addView(Miuix.sectionHeader(this, pal, "Glass styling"));
        Miuix.Card glass = new Miuix.Card(this, pal);
        glass.addRow(anchor("ccGlass", toggleRow("Liquid glass Control Centre", "Translucent shader styling on panel controls", "ccGlass", false)));
        glass.addRow(anchor("lightCC", toggleRow("Lightweight Control Centre glass", "Uses system blur with highlights instead of per-pull refraction", "lightCC", false)));
        glass.addRow(anchor("ccBlur", sliderRow("Glass blur", "ccBlur", 0, 24, 8, " dp")));
        glass.addRow(anchor("lens", sliderRow("Refraction", "lens", 0, 50, 20, " dp")));
        root.addView(glass);
    }

    private void buildNotificationsAndVolume(LinearLayout root) {
        // Live Notification shade preview
        shadePreview = new FrameLayout(this);
        shadePreview.setBackground(Miuix.round(this, pal.dark ? 0xFF17181C : 0xFFE6E8EE, 20));
        shadePreview.setOnClickListener(v -> renderShadePreview(true));
        root.addView(shadePreview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Miuix.dp(this, 166)));
        root.addView(Miuix.footnote(this, pal, "Tap preview to replay card entrance."));
        renderShadePreview(false);

        root.addView(Miuix.sectionHeader(this, pal, "Notification shade"));
        Miuix.Card shade = new Miuix.Card(this, pal);
        shade.addRow(anchor("glass", toggleRow("Translucent cards", null, "glass", false)));
        shade.addRow(anchor("opacity", sliderRow("Background opacity", "opacity", 65, 100, 82, "%")));
        shade.addRow(anchor("blur", toggleRow("Progressive shade blur", "Follows system blur as you pull down", "blur", false)));
        shade.addRow(anchor("motion", toggleRow("Card motion", "Swipe feedback and cascading exits", "motion", false)));
        shade.addRow(anchor("duration", sliderRow("Entrance duration", "duration", 120, 550, 260, " ms")));
        root.addView(shade);

        root.addView(Miuix.sectionHeader(this, pal, "Floating banners"));
        Miuix.Card banners = new Miuix.Card(this, pal);
        banners.addRow(anchor("popup", toggleRow("Spring banners", "Grow from the clock and arc back on dismiss", "popup", false)));
        banners.addRow(anchor("bannerGlass", toggleRow("Glass floating notifications", null, "bannerGlass", false)));
        banners.addRow(anchor("popTime", sliderRow("Duration", "popTime", 200, 750, 420, " ms")));
        banners.addRow(anchor("popBounce", sliderRow("Bounce", "popBounce", 0, 100, 60, "%")));
        banners.addRow(anchor("bannerBlur", sliderRow("Entrance blur", "bannerBlur", 0, 100, 70, "%")));
        banners.addRow(anchor("veil", sliderRow("Notification tint", "veil", 0, 100, 35, "%")));
        banners.addRow(Miuix.actionRow(this, pal, "Test floating notification",
            "Sends a sample alert using system alert settings", null, pal.accent, false, v -> {
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0)
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, BANNER_PERMISSION);
                else TestNotifications.banner(this);
            }));
        root.addView(banners);

        root.addView(Miuix.sectionHeader(this, pal, "Volume panel"));
        Miuix.Card vol = new Miuix.Card(this, pal);
        vol.addRow(anchor("volume", toggleRow("Compact volume bar", "Hold the bar to expand the full panel", "volume", false)));
        vol.addRow(anchor("volSize", sliderRow("Bar size", "volSize", 60, 100, 82, "%")));
        vol.addRow(anchor("stretch", sliderRow("Stretch at limits", "stretch", 0, 200, 100, "%")));
        vol.addRow(anchor("volHaptic", toggleRow("Haptic feedback", null, "volHaptic", false)));
        vol.addRow(anchor("volHide", toggleRow("Hide extra buttons", null, "volHide", false)));
        root.addView(vol);
    }

    private void putLockInt(String key, int val) {
        int face = prefs.getInt("face", 0);
        prefs.edit().putInt(key, val).putInt("face" + face + "." + key, val).apply();
        if (clockPreview != null) clockPreview.invalidate();
        refreshSystemUi();
    }

    private void putLockString(String key, String val) {
        int face = prefs.getInt("face", 0);
        prefs.edit().putString(key, val).putString("face" + face + "." + key, val).apply();
        if (clockPreview != null) clockPreview.invalidate();
        refreshSystemUi();
    }

    private void buildLockScreen(LinearLayout root) {
        clockPreview = new View(this) {
            final GlassDial dial = new GlassDial();
            final PhotoStyle.Filter fx = new PhotoStyle.Filter();
            final android.graphics.Path clip = new android.graphics.Path();
            final android.graphics.Paint bp = new android.graphics.Paint(3);
            @Override protected void onDraw(android.graphics.Canvas c) {
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                Bundle b = new Bundle();
                GlassDial.settings(prefs, b);
                int save = c.save();
                clip.reset();
                clip.addRoundRect(0, 0, w, h, Miuix.dpf(getContext(), 20), Miuix.dpf(getContext(), 20), android.graphics.Path.Direction.CW);
                c.clipPath(clip);
                if (lockPreviewWall != null && !lockPreviewWall.isRecycled()) {
                    if (!fx.draw(c, lockPreviewWall, w, h, b)) {
                        c.drawBitmap(lockPreviewWall, null, DepthMask.crop(lockPreviewWall, w, h), bp);
                    }
                }
                dial.draw(c, getContext(), w, h, b, lockPreviewWall, 0, h,
                    LockWidgets.SAMPLES, true);
                c.restoreToCount(save);
            }
        };
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF0A2442, 0xFF216E88, 0xFF142142});
        sky.setCornerRadius(Miuix.dpf(this, 20));
        clockPreview.setBackground(sky);
        root.addView(clockPreview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Miuix.dp(this, twoPane ? 278 : 236)));
        root.addView(Miuix.footnote(this, pal, "Live sample preview. Hold the clock on the lock screen to edit directly in place."));

        // Visual Clock Studio (native HyperOS 3 style strips inside the app)
        root.addView(Miuix.sectionHeader(this, pal, "Clock style  ·  " + Faces.LAYOUT_NAMES.length + " styles"));
        root.addView(anchor("layout", buildLockLayoutStrip()));

        root.addView(Miuix.sectionHeader(this, pal, "Font  ·  " + Faces.FONT_NAMES.length + " fonts"));
        root.addView(anchor("font", buildLockFontStrip()));

        root.addView(Miuix.sectionHeader(this, pal, "Finish & outline"));
        Miuix.Card finishCard = new Miuix.Card(this, pal);
        LinearLayout finWrap = new LinearLayout(this);
        finWrap.setOrientation(LinearLayout.VERTICAL);
        finWrap.setPadding(Miuix.dp(this, 14), Miuix.dp(this, 12), Miuix.dp(this, 14), Miuix.dp(this, 12));
        finWrap.addView(buildLockChoiceStrip(ClockFinish.MODES, prefs.getInt("finish", -1) < 0
            ? (prefs.getInt("tint", 0) == 0 ? ClockFinish.GLASS : ClockFinish.SOLID) : prefs.getInt("finish", 0),
            i -> { putLockInt("finish", i); renderCategory(CAT_LOCK, false); }));
        View gap1 = new View(this);
        finWrap.addView(gap1, new LinearLayout.LayoutParams(1, Miuix.dp(this, 10)));
        finWrap.addView(buildLockChoiceStrip(new String[]{"Filled", "Outline hours", "Outline minutes", "Outline both"},
            prefs.getInt("outline", 0), i -> { putLockInt("outline", i); renderCategory(CAT_LOCK, false); }));
        finishCard.addRow(anchor("finish", finWrap), false);
        root.addView(finishCard);

        root.addView(Miuix.sectionHeader(this, pal, "Hours colour  ·  " + Faces.COLOR_NAMES.length + " tones"));
        root.addView(anchor("tint", buildLockColorStrip("tint", false)));

        root.addView(Miuix.sectionHeader(this, pal, "Minutes colour"));
        root.addView(anchor("minutes", buildLockColorStrip("minutes", true)));

        root.addView(Miuix.sectionHeader(this, pal, "Wallpaper style & gallery"));
        Miuix.Card wallCard = new Miuix.Card(this, pal);
        LinearLayout fxWrap = new LinearLayout(this);
        fxWrap.setOrientation(LinearLayout.VERTICAL);
        fxWrap.setPadding(Miuix.dp(this, 14), Miuix.dp(this, 12), Miuix.dp(this, 14), Miuix.dp(this, 12));
        fxWrap.addView(buildLockChoiceStrip(PhotoStyle.NAMES, prefs.getInt("texture", 0),
            i -> { putLockInt("texture", i); renderCategory(CAT_LOCK, false); }));
        wallCard.addRow(anchor("texture", fxWrap), false);
        wallCard.addRow(anchor("texturePower", sliderRow("Effect intensity", "texturePower", 0, 100, 55, "%")));
        root.addView(wallCard);

        LinearLayout wallGalleryWrap = new LinearLayout(this);
        wallGalleryWrap.setOrientation(LinearLayout.VERTICAL);
        wallGalleryWrap.setPadding(0, Miuix.dp(this, 10), 0, 0);
        wallGalleryWrap.addView(anchor("wallpapers", buildLockWallpaperGallery()));
        root.addView(wallGalleryWrap);
        root.addView(Miuix.footnote(this, pal, "Tap any built-in HyperOS wallpaper to preview above. Effects apply to still photos; live video wallpapers keep their motion."));

        root.addView(Miuix.sectionHeader(this, pal, "Signature & shortcuts"));
        Miuix.Card sigCard = new Miuix.Card(this, pal);
        String sigText = prefs.getString("signature", "");
        sigCard.addRow(anchor("signature", Miuix.actionRow(this, pal, "Lock screen signature",
            sigText.isEmpty() ? "Add a short line below the clock" : sigText,
            sigText.isEmpty() ? "Off" : "Edit", pal.accent, false, v -> editSignatureDialog())));
        int lId = Math.max(0, Math.min(QuickActions.names.length - 1, prefs.getInt("shortcutL", 0)));
        int rId = Math.max(0, Math.min(QuickActions.names.length - 1, prefs.getInt("shortcutR", 0)));
        sigCard.addRow(anchor("shortcutL", Miuix.actionRow(this, pal, "Left shortcut",
            "Hold bottom-left corner to open after unlocking", QuickActions.names[lId], pal.accent, false,
            v -> pickShortcutDialog("Left shortcut", "shortcutL"))));
        sigCard.addRow(anchor("shortcutR", Miuix.actionRow(this, pal, "Right shortcut",
            "Hold bottom-right corner to open after unlocking", QuickActions.names[rId], pal.accent, false,
            v -> pickShortcutDialog("Right shortcut", "shortcutR"))));
        sigCard.addRow(anchor("shortcutMono", toggleRow("Monochrome shortcut icons",
            "Frosted silver glyph circles matching HyperOS 3", "shortcutMono", true)));
        root.addView(sigCard);

        root.addView(Miuix.sectionHeader(this, pal, "Living lock screen"));
        Miuix.Card living = new Miuix.Card(this, pal);
        if (prefs.contains("font") && (!prefs.getBoolean("dial", false) || !prefs.getBoolean("immersive", false))) {
            living.addRow(Miuix.actionRow(this, pal, "Restore last clock on this wallpaper",
                "Re-enables the previous immersive clock style", "Restore", pal.accent, false, v -> {
                    prefs.edit().putBoolean("dial", true).putBoolean("immersive", true).apply();
                    Bundle style = new Bundle();
                    GlassDial.settings(prefs, style);
                    SavedStyles.save(this, SavedStyles.activeId(this), style);
                    refreshSystemUi();
                    renderCategory(CAT_LOCK, false);
                }));
        }
        living.addRow(anchor("wake", toggleRow("Cinematic wake and unlock", null, "wake", true)));
        living.addRow(anchor("tilt", toggleRow("Tilt wallpaper", "Pauses at screen off and Battery Saver", "tilt", true)));
        living.addRow(anchor("tiltPower", sliderRow("Tilt range", "tiltPower", 0, 100, 48, "%")));
        living.addRow(anchor("responsive", toggleRow("Make room for music and alerts", null, "responsive", true)));
        living.addRow(anchor("musicTint", toggleRow("Use album colours", null, "musicTint", true)));
        living.addRow(anchor("widgetGlass", toggleRow("Glass widgets", null, "widgetGlass", true)));
        living.addRow(anchor("widgetTint", sliderRow("Glass tint", "widgetTint", 0, 100, 46, "%")));
        living.addRow(anchor("widgetRadius", sliderRow("Corner rounding", "widgetRadius", 0, 100, 58, "%")));
        root.addView(living);

        root.addView(Miuix.sectionHeader(this, pal, "Clock and widgets"));
        Miuix.Card clock = new Miuix.Card(this, pal);
        clock.addRow(Miuix.actionRow(this, pal, "Import clock font", "Select a shared TTF or OTF file (up to 10 MB)", null, pal.accent, false, v -> {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), FONT_PICK_CODE); }
            catch (ActivityNotFoundException e) { Toast.makeText(this, "Files unavailable", Toast.LENGTH_SHORT).show(); }
        }));
        clock.addRow(anchor("dial", toggleRow("Glass clock", null, "dial", false)));
        clock.addRow(anchor("immersive", toggleRow("Immersive style", null, "immersive", false)));
        clock.addRow(anchor("vertical", toggleRow("Stack hours above minutes", null, "vertical", false)));
        clock.addRow(anchor("depth", toggleRow("Behind wallpaper subject", "Uses compatible HyperOS foreground layers", "depth", false)));
        clock.addRow(anchor("editorTools", toggleRow("Extra Xiaomi editor tools", "Enables depth controls and Themes AI check", "editorTools", false)));
        clock.addRow(Miuix.actionRow(this, pal, "Xiaomi AI wallpapers", "Opens Themes AI wallpaper catalogue", null, pal.accent, false, v -> {
            try { startActivity(new Intent("miui.intent.action.AI_WALLPAPER_LIST").setPackage(EditorTools.THEMES)); }
            catch (RuntimeException e) { Toast.makeText(this, "AI wallpapers unavailable in this Themes version", Toast.LENGTH_SHORT).show(); }
        }));
        clock.addRow(anchor("immersiveSize", sliderRow("Immersive size", "immersiveSize", DialLayout.MIN_SIZE, DialLayout.MAX_SIZE, 100, "%")));
        clock.addRow(anchor("size", sliderRow("Standard clock size", "size", 55, 115, 86, "%")));
        clock.addRow(anchor("stroke", sliderRow("Immersive weight", "stroke", -300, 450, 0, "")));
        clock.addRow(anchor("weight", sliderRow("Standard digit weight", "weight", 300, 900, 620, "")));
        clock.addRow(anchor("frost", sliderRow("Glass opacity", "frost", 15, 90, 48, "%")));
        root.addView(clock);

        root.addView(Miuix.sectionHeader(this, pal, "Widget slots"));
        Miuix.Card slots = new Miuix.Card(this, pal);
        slots.addRow(slotRow(-1));
        for (int i = 0; i < 3; i++) slots.addRow(slotRow(i));
        root.addView(slots);

        root.addView(Miuix.sectionHeader(this, pal, "Notification stack"));
        Miuix.Card stack = new Miuix.Card(this, pal);
        stack.addRow(anchor("lockStack", toggleRow("Stack on lock screen", "Swipe up to unfold, down to stack or collapse to count", "lockStack", false)));
        stack.addRow(anchor("gap", sliderRow("Layer spacing", "gap", 2, 9, 5, " dp")));
        stack.addRow(anchor("inset", sliderRow("Side inset", "inset", 2, 12, 5, "%")));
        root.addView(stack);

        root.addView(Miuix.sectionHeader(this, pal, "Bottom media player"));
        Miuix.Card media = new Miuix.Card(this, pal);
        media.addRow(anchor("player", toggleRow("Bottom player", "Tap cover to expand, swipe down to minimize", "player", false)));
        media.addRow(anchor("playerLarge", toggleRow("Start expanded", null, "playerLarge", false)));
        media.addRow(anchor("playerArt", toggleRow("Use artwork colours", null, "playerArt", false)));
        media.addRow(anchor("playerWidth", sliderRow("Player width", "playerWidth", 320, 560, 400, " dp")));
        media.addRow(anchor("playerLift", sliderRow("Distance from bottom", "playerLift", 62, 172, 84, " dp")));
        root.addView(media);
    }

    private View buildLockLayoutStrip() {
        int[] order = {
            0, Faces.SPIRE, Faces.MARGIN, Faces.FLIP, Faces.ROMAN, Faces.DUO,
            Faces.RIBBON, Faces.PROSE, Faces.CHRONO, 1, 2, 3, 4, 5, 6, 7, 8
        };
        int cur = prefs.getInt("layout", prefs.getInt("face", 0));
        HorizontalScrollView sc = new HorizontalScrollView(this);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        sc.addView(row);
        int scrollPos = 0;
        for (int i = 0; i < order.length; i++) {
            final int k = order[i];
            boolean sel = k == cur;
            if (sel) scrollPos = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout box = new FrameLayout(this);
            GradientDrawable border = Miuix.round(this, pal.surface, 16);
            if (sel) border.setStroke(Miuix.dp(this, 2.5f), pal.accent);
            else border.setStroke(Math.max(1, Miuix.dp(this, 0.6f)), pal.divider);
            box.setBackground(border);
            box.setPadding(Miuix.dp(this, 3), Miuix.dp(this, 3), Miuix.dp(this, 3), Miuix.dp(this, 3));
            View mini = new View(this) {
                final GlassDial d = new GlassDial();
                final Bundle s = new Bundle();
                @Override protected void onDraw(android.graphics.Canvas c) {
                    s.putBoolean("immersive", true);
                    s.putBoolean("sample", true);
                    s.putInt("layout", k);
                    s.putInt("font", Faces.FONTS[k]);
                    s.putInt("tint", 1);
                    s.putInt("immersiveSize", 100);
                    d.draw(c, getContext(), getWidth(), getHeight(), s, null, 0, getHeight(),
                        LockWidgets.MINI, false);
                }
            };
            mini.setBackground(Miuix.round(this, pal.dark ? 0xFF282A30 : 0xFF232732, 13));
            box.addView(mini, new FrameLayout.LayoutParams(-1, -1));
            col.addView(box, new LinearLayout.LayoutParams(Miuix.dp(this, 96), Miuix.dp(this, 86)));
            TextView lbl = Miuix.text(this, Faces.LAYOUT_NAMES[k], 11.2f, sel ? pal.accent : pal.textSecondary, sel);
            lbl.setSingleLine(true);
            lbl.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, Miuix.dp(this, 18));
            llp.topMargin = Miuix.dp(this, 4);
            col.addView(lbl, llp);
            col.setOnClickListener(v -> {
                int face = prefs.getInt("face", 0);
                prefs.edit().putInt("layout", k).putInt("face" + face + ".layout", k)
                    .putInt("font", Faces.FONTS[k]).putInt("face" + face + ".font", Faces.FONTS[k])
                    .putInt("customFont", 0).putInt("face" + face + ".customFont", 0)
                    .putInt("stroke", 0).putInt("face" + face + ".stroke", 0)
                    .putInt("clockX", -1).putInt("face" + face + ".clockX", -1)
                    .putInt("clockY", -1).putInt("face" + face + ".clockY", -1)
                    .putInt("offset", 0).putInt("face" + face + ".offset", 0)
                    .apply();
                refreshSystemUi();
                renderCategory(CAT_LOCK, false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Miuix.dp(this, 96), Miuix.dp(this, 110));
            lp.rightMargin = Miuix.dp(this, 8);
            row.addView(col, lp);
        }
        final int target = scrollPos;
        sc.post(() -> sc.scrollTo(Math.max(0, target * Miuix.dp(this, 104) - sc.getWidth() / 2 + Miuix.dp(this, 48)), 0));
        return sc;
    }

    private View buildLockFontStrip() {
        int cur = prefs.getInt("font", 0);
        boolean custom = prefs.getInt("customFont", 0) == 1;
        HorizontalScrollView sc = new HorizontalScrollView(this);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        sc.addView(row);
        for (int i = 0; i < Faces.FONT_NAMES.length; i++) {
            final int k = i;
            boolean sel = !custom && k == cur;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout box = new FrameLayout(this);
            GradientDrawable border = Miuix.round(this, pal.surface, 15);
            if (sel) border.setStroke(Miuix.dp(this, 2.5f), pal.accent);
            else border.setStroke(Math.max(1, Miuix.dp(this, 0.6f)), pal.divider);
            box.setBackground(border);
            View spec = new View(this) {
                final android.graphics.Paint p = new android.graphics.Paint(3);
                final android.graphics.Path digits = new android.graphics.Path();
                @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
                    digits.reset();
                    p.setColor(pal.textPrimary);
                    if (k == 0) {
                        ImmersiveDigits.add(digits, "35:00", 278, 0, 556, 520);
                        android.graphics.Path clip = new android.graphics.Path();
                        clip.addRect(-4, -4, 250, 525, android.graphics.Path.Direction.CW);
                        digits.op(clip, android.graphics.Path.Op.INTERSECT);
                    } else {
                        p.setTextSize(200);
                        p.setTypeface(Faces.font(k, 0));
                        p.getTextPath("35", 0, 2, 0, 0, digits);
                    }
                    android.graphics.RectF src = new android.graphics.RectF();
                    digits.computeBounds(src, true);
                    if (!src.isEmpty()) {
                        android.graphics.Matrix m = new android.graphics.Matrix();
                        m.setRectToRect(src, new android.graphics.RectF(w * .15f, h * .20f, w * .85f, h * .80f), android.graphics.Matrix.ScaleToFit.CENTER);
                        digits.transform(m);
                    }
                }
                @Override protected void onDraw(android.graphics.Canvas c) { c.drawPath(digits, p); }
            };
            box.addView(spec, new FrameLayout.LayoutParams(-1, -1));
            col.addView(box, new LinearLayout.LayoutParams(Miuix.dp(this, 78), Miuix.dp(this, 70)));
            TextView lbl = Miuix.text(this, Faces.FONT_NAMES[k], 11f, sel ? pal.accent : pal.textSecondary, sel);
            lbl.setSingleLine(true);
            lbl.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, Miuix.dp(this, 18));
            llp.topMargin = Miuix.dp(this, 4);
            col.addView(lbl, llp);
            col.setOnClickListener(v -> {
                int face = prefs.getInt("face", 0);
                prefs.edit().putInt("font", k).putInt("face" + face + ".font", k)
                    .putInt("customFont", 0).putInt("face" + face + ".customFont", 0)
                    .putInt("stroke", 0).putInt("face" + face + ".stroke", 0)
                    .apply();
                refreshSystemUi();
                renderCategory(CAT_LOCK, false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Miuix.dp(this, 78), Miuix.dp(this, 94));
            lp.rightMargin = Miuix.dp(this, 8);
            row.addView(col, lp);
        }
        sc.post(() -> sc.scrollTo(Math.max(0, cur * Miuix.dp(this, 86) - sc.getWidth() / 2 + Miuix.dp(this, 39)), 0));
        return sc;
    }

    private View buildLockChoiceStrip(String[] labels, int selected, java.util.function.IntConsumer onPick) {
        HorizontalScrollView sc = new HorizontalScrollView(this);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        sc.addView(row);
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            boolean sel = i == selected;
            TextView tv = Miuix.text(this, labels[i], 13, sel ? pal.accent : pal.textPrimary, sel);
            tv.setSingleLine(true);
            GradientDrawable bg = Miuix.round(this, sel ? pal.surfaceSelected : pal.surfaceAlt, 12);
            if (sel) bg.setStroke(Miuix.dp(this, 1.5f), pal.accent);
            tv.setBackground(bg);
            tv.setPadding(Miuix.dp(this, 14), Miuix.dp(this, 8), Miuix.dp(this, 14), Miuix.dp(this, 8));
            tv.setOnClickListener(v -> onPick.accept(k));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Miuix.dp(this, 7);
            row.addView(tv, lp);
        }
        return sc;
    }

    private View buildLockColorStrip(String key, boolean allowMatch) {
        int cur = prefs.getInt(key, allowMatch ? -1 : 0);
        HorizontalScrollView sc = new HorizontalScrollView(this);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        sc.addView(row);
        for (int i = allowMatch ? -1 : 0; i < Faces.COLORS.length; i++) {
            final int k = i;
            boolean sel = i == cur;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout wrap = new FrameLayout(this);
            GradientDrawable ring = Miuix.round(this, 0, 99);
            if (sel) ring.setStroke(Miuix.dp(this, 2.5f), pal.accent);
            wrap.setBackground(ring);
            wrap.setPadding(Miuix.dp(this, 4), Miuix.dp(this, 4), Miuix.dp(this, 4), Miuix.dp(this, 4));
            int cBg = k > 0 ? Faces.COLORS[k] : pal.surface;
            TextView dot = Miuix.text(this, k < 0 ? "=" : k == 0 ? "A" : "", 13, pal.textPrimary, true);
            dot.setGravity(Gravity.CENTER);
            GradientDrawable fill = Miuix.round(this, cBg, 99);
            fill.setStroke(Math.max(1, Miuix.dp(this, 0.7f)), pal.divider);
            dot.setBackground(fill);
            dot.setContentDescription(k < 0 ? "Match hours" : Faces.COLOR_NAMES[k]);
            wrap.addView(dot, new FrameLayout.LayoutParams(-1, -1));
            col.addView(wrap, new LinearLayout.LayoutParams(Miuix.dp(this, 44), Miuix.dp(this, 44)));
            col.setOnClickListener(v -> {
                int face = prefs.getInt("face", 0);
                SharedPreferences.Editor ed = prefs.edit().putInt(key, k).putInt("face" + face + "." + key, k);
                if ("tint".equals(key)) ed.putInt("adaptive", 0).putInt("face" + face + ".adaptive", 0);
                if (prefs.getInt("finish", -1) < 0) {
                    int m = prefs.getInt("tint", 0) == 0 ? ClockFinish.GLASS : ClockFinish.SOLID;
                    ed.putInt("finish", m).putInt("face" + face + ".finish", m);
                }
                ed.apply();
                refreshSystemUi();
                renderCategory(CAT_LOCK, false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Miuix.dp(this, 44), Miuix.dp(this, 44));
            lp.rightMargin = Miuix.dp(this, 7);
            row.addView(col, lp);
        }
        return sc;
    }

    private View buildLockWallpaperGallery() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        HorizontalScrollView cats = new HorizontalScrollView(this);
        cats.setHorizontalScrollBarEnabled(false);
        LinearLayout cRow = new LinearLayout(this);
        cRow.setOrientation(LinearLayout.HORIZONTAL);
        cats.addView(cRow);
        for (String cat : Wallpapers.CATEGORIES) {
            boolean sel = cat.equals(lockWallCategory);
            TextView chip = Miuix.text(this, cat, 12.2f, sel ? pal.accentOn : pal.textPrimary, sel);
            chip.setBackground(Miuix.round(this, sel ? pal.accent : pal.surface, 99));
            chip.setPadding(Miuix.dp(this, 13), Miuix.dp(this, 7), Miuix.dp(this, 13), Miuix.dp(this, 7));
            chip.setOnClickListener(v -> { lockWallCategory = cat; renderCategory(CAT_LOCK, false); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Miuix.dp(this, 7);
            cRow.addView(chip, lp);
        }
        wrap.addView(cats);

        HorizontalScrollView gal = new HorizontalScrollView(this);
        gal.setHorizontalScrollBarEnabled(false);
        LinearLayout gRow = new LinearLayout(this);
        gRow.setOrientation(LinearLayout.HORIZONTAL);
        gal.addView(gRow);
        List<Wallpapers.Entry> entries = Wallpapers.inCategory(lockWallCategory);
        for (Wallpapers.Entry entry : entries) {
            boolean sel = lockSelectedWall != null && lockSelectedWall.relPath.equals(entry.relPath);
            FrameLayout card = new FrameLayout(this);
            GradientDrawable border = Miuix.round(this, pal.surface, 14);
            if (sel) border.setStroke(Miuix.dp(this, 2.5f), pal.accent);
            else border.setStroke(Math.max(1, Miuix.dp(this, 0.6f)), pal.divider);
            card.setBackground(border);
            card.setPadding(Miuix.dp(this, 2.5f), Miuix.dp(this, 2.5f), Miuix.dp(this, 2.5f), Miuix.dp(this, 2.5f));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(Miuix.round(this, pal.surfaceAlt, 11));
            iv.setClipToOutline(true);
            card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            if (entry.hasMask()) {
                TextView tag = Miuix.statusPill(this, "Depth", 0xFFFFFFFF, 0xA6000000);
                tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                tag.setPadding(Miuix.dp(this, 5), Miuix.dp(this, 2), Miuix.dp(this, 5), Miuix.dp(this, 2));
                FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
                tlp.setMargins(Miuix.dp(this, 5), Miuix.dp(this, 5), 0, 0);
                card.addView(tag, tlp);
            }
            TextView cap = Miuix.text(this, entry.label, 10, 0xFFFFFFFF, true);
            cap.setBackground(Miuix.round(this, 0x99000000, 8));
            cap.setPadding(Miuix.dp(this, 5), Miuix.dp(this, 2), Miuix.dp(this, 5), Miuix.dp(this, 2));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            clp.bottomMargin = Miuix.dp(this, 5);
            card.addView(cap, clp);
            new Thread(() -> {
                android.graphics.Bitmap thumb = Wallpapers.thumb(entry, Miuix.dp(this, 96));
                iv.post(() -> { if (thumb != null) iv.setImageBitmap(thumb); });
            }, "HmWallThumb").start();
            card.setOnClickListener(v -> {
                lockSelectedWall = entry;
                new Thread(() -> {
                    android.graphics.Bitmap bmp = Wallpapers.decodePreview(entry.relPath, 960);
                    runOnUiThread(() -> {
                        if (isDestroyed() || bmp == null) return;
                        lockPreviewWall = bmp;
                        if (clockPreview != null) clockPreview.invalidate();
                        renderCategory(CAT_LOCK, false);
                    });
                }, "HmWallPrev").start();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Miuix.dp(this, 84), Miuix.dp(this, 120));
            lp.rightMargin = Miuix.dp(this, 8);
            gRow.addView(card, lp);
        }
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, Miuix.dp(this, 124));
        glp.topMargin = Miuix.dp(this, 10);
        wrap.addView(gal, glp);

        if (lockSelectedWall != null) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
            blp.topMargin = Miuix.dp(this, 10);
            bar.addView(Miuix.button(this, pal, "Clear preview", pal.surface, pal.textPrimary, v -> {
                lockSelectedWall = null;
                lockPreviewWall = null;
                renderCategory(CAT_LOCK, false);
            }), new LinearLayout.LayoutParams(0, -2, 1f));
            View sp = new View(this);
            bar.addView(sp, new LinearLayout.LayoutParams(Miuix.dp(this, 8), 1));
            final Wallpapers.Entry target = lockSelectedWall;
            bar.addView(Miuix.button(this, pal, "Apply to lock screen", pal.accent, pal.accentOn, v ->
                Miuix.confirm(this, "Set lock screen wallpaper",
                    "Replace your current lock screen wallpaper with " + target.label + "?",
                    "Apply", () -> new Thread(() -> {
                        boolean ok = Wallpapers.applyLockWallpaper(this, target);
                        runOnUiThread(() -> {
                            Toast.makeText(this, ok ? target.label + " applied" : "Unable to apply wallpaper", Toast.LENGTH_SHORT).show();
                            if (ok) refreshSystemUi();
                        });
                    }, "HmWallApply").start())), new LinearLayout.LayoutParams(0, -2, 1.3f));
            wrap.addView(bar, blp);
        }
        return wrap;
    }

    private void editSignatureDialog() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint("A short line below the clock");
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
        input.setText(prefs.getString("signature", ""));
        input.selectAll();
        FrameLayout box = new FrameLayout(this);
        box.setPadding(Miuix.dp(this, 22), Miuix.dp(this, 8), Miuix.dp(this, 22), 0);
        box.addView(input, new FrameLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("Lock screen signature")
            .setView(box)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", (d, w) -> {
                putLockString("signature", input.getText().toString().trim());
                renderCategory(CAT_LOCK, false);
            }).show();
    }

    private void pickShortcutDialog(String title, String key) {
        int cur = Math.max(0, Math.min(QuickActions.names.length - 1, prefs.getInt(key, 0)));
        Miuix.singleChoice(this, pal, title, QuickActions.names, cur, which -> {
            putLockInt(key, which);
            renderCategory(CAT_LOCK, false);
        });
    }

    private void buildRecents(LinearLayout root) {
        Miuix.Card wb = new Miuix.Card(this, pal);
        wb.addRow(anchor("recentDeck", toggleRow("Workbench Recents",
            "Large hero task with 3D tilted edge strip and upright snapshot fix", "recentDeck", false)));
        wb.addRow(anchor("deckTop", toggleRow("Default to top strip",
            "You can also toggle live using the pill inside Recents", "deckTop", false)));
        int privCount = dev.spider.hypermorph.fx.Exclude.parse(prefs.getString("privateTasks", "")).size();
        wb.addRow(anchor("privateTasks", Miuix.actionRow(this, pal, "Blur app previews",
            "Selected apps blur inside Recents only", privCount + " selected", pal.accent, false,
            v -> pickApps(true))));
        wb.addRow(anchor("icehome_curtain_on", toggleRow("Bending recents",
            "Curved perspective bend during horizontal scrolling", "icehome_curtain_on", false)));
        root.addView(wb);

        root.addView(Miuix.footnote(this, pal,
            "Swipe along the edge strip when more than 5 apps are open to scroll the full deck. Tap the top-left pill inside Recents to switch between Side and Top layouts live."));

        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, Miuix.dp(this, 16), 0, 0);
        wrap.addView(Miuix.button(this, pal, "Apply and restart launcher", pal.accent, pal.accentOn, v -> restartHome()),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(wrap);
    }

    private void buildLauncher(LinearLayout root) {
        // Pending notice banner for large folders & widget stacks.
        Miuix.Card pendingBanner = new Miuix.Card(this, pal);
        LinearLayout pb = new LinearLayout(this);
        pb.setOrientation(LinearLayout.VERTICAL);
        pb.setPadding(Miuix.dp(this, 18), Miuix.dp(this, 14), Miuix.dp(this, 18), Miuix.dp(this, 14));
        pb.setBackgroundColor(pal.warnSoft);
        LinearLayout pbTop = new LinearLayout(this);
        pbTop.setOrientation(LinearLayout.HORIZONTAL);
        pbTop.setGravity(Gravity.CENTER_VERTICAL);
        pbTop.addView(Miuix.text(this, "Large folders & widget stacks", 14.5f, pal.textPrimary, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pbTop.addView(Miuix.statusPill(this, "Pending", pal.warn, (pal.warn & 0x00FFFFFF) | 0x26000000));
        pb.addView(pbTop);
        TextView pbSub = Miuix.text(this,
            "Not operational yet — temporarily disabled while tablet grid support is being completed.",
            12.5f, pal.textSecondary, false);
        pbSub.setLineSpacing(Miuix.dpf(this, 1.5f), 1f);
        LinearLayout.LayoutParams pbSubLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbSubLp.topMargin = Miuix.dp(this, 4);
        pb.addView(pbSub, pbSubLp);
        pendingBanner.addRow(pb, false);
        root.addView(pendingBanner);

        LinearLayout spacer = new LinearLayout(this);
        spacer.setPadding(0, Miuix.dp(this, 10), 0, 0);
        Miuix.Card editor = new Miuix.Card(this, pal);
        editor.addRow(anchor("icehome_resize_on", disabledPendingRow(
            "Resizable folders", "Resize folders to Compact, 2×2 or 3×3 inside the editor")));
        editor.addRow(anchor("icehome_widgets_on", disabledPendingRow(
            "Widget stacks", "Stack compatible widgets vertically inside one slot")));
        editor.addRow(disabledPendingRow(
            "Edit folders and stacks", "Interactive launcher grid editor (unavailable while pending)"));
        spacer.addView(editor, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(spacer);

        root.addView(Miuix.sectionHeader(this, pal, "Transitions & refresh rate"));
        Miuix.Card motion = new Miuix.Card(this, pal);
        motion.addRow(anchor("icehome_genie_on", toggleRow("Genie app transitions", null, "icehome_genie_on", false)));
        motion.addRow(anchor("highRefresh", toggleRow("High refresh rate · up to 120 Hz", null, "highRefresh", false)));
        motion.addRow(anchor("frameBudget", toggleRow("Prioritize smooth motion",
            "Caps Genie render surface near 1.25 MP at high refresh rates", "frameBudget", false)));
        motion.addRow(anchor("genieQuality", sliderRow("Maximum Genie resolution", "genieQuality", 50, 100, 60, "%")));
        motion.addRow(anchor("icehome_folder_morph_on", toggleRow("Folder spring", null, "icehome_folder_morph_on", false)));
        motion.addRow(anchor("icehome_press_on", toggleRow("Icon press feedback", null, "icehome_press_on", false)));
        motion.addRow(anchor("icehome_menu_on", toggleRow("Spring shortcut menus", null, "icehome_menu_on", false)));
        motion.addRow(anchor("icehome_drawer_on", toggleRow("App drawer entrance", null, "icehome_drawer_on", false)));
        root.addView(motion);

        root.addView(Miuix.sectionHeader(this, pal, "Icons"));
        Miuix.Card icons = new Miuix.Card(this, pal);
        String packPkg = prefs.getString("iconPack", "");
        String packLabel = iconPackDisplayLabel(packPkg);
        icons.addRow(anchor("iconPack", Miuix.actionRow(this, pal, "Icon pack",
            packPkg.isEmpty() ? "Use any installed ADW, Nova or Lawnchair icon pack" : packPkg,
            packLabel, pal.accent, false, v -> showIconPackPicker())));
        icons.addRow(anchor("iconPackMask", toggleRow("Mask unthemed apps",
            "Use the pack's plate and mask for missing icons (when Dark app icons is off)", "iconPackMask", false)));
        icons.addRow(anchor("darkIcons", toggleRow("Dark app icons",
            "Dark obsidian plates that keep brand logo colours intact (also styles missing pack icons)", "darkIcons", false)));
        icons.addRow(anchor("darkIconsLive", toggleRow("Theme live icons",
            "Also apply dark styling to live Clock, Calendar and Weather icons", "darkIconsLive", false)));
        root.addView(icons);
        root.addView(Miuix.footnote(this, pal,
            "Restart launcher after changing icon options to rebuild the icon cache. Third-party packs load directly from the installed app."));

        root.addView(Miuix.sectionHeader(this, pal, "Glass surfaces"));
        Miuix.Card glass = new Miuix.Card(this, pal);
        glass.addRow(anchor("icehome_dock_glass_on", toggleRow("Glass dock", null, "icehome_dock_glass_on", false)));
        glass.addRow(anchor("icehome_icon_glass_on", toggleRow("Glass icons", null, "icehome_icon_glass_on", false)));
        glass.addRow(anchor("icehome_folder_glass_on", toggleRow("Glass folders", null, "icehome_folder_glass_on", false)));
        root.addView(glass);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, Miuix.dp(this, 16), 0, 0);
        wrap.addView(Miuix.button(this, pal, "Apply and restart launcher", pal.accent, pal.accentOn, v -> restartHome()),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(wrap);
    }

    private void buildGamingAndSecurity(LinearLayout root) {
        root.addView(Miuix.sectionHeader(this, pal, "Gaming mode"));
        Miuix.Card gaming = new Miuix.Card(this, pal);
        gaming.addRow(anchor("gaming", toggleRow("Automatic gaming mode",
            "Suspends glass and custom transitions during Game Turbo or selected apps", "gaming", false)));
        int gameCount = dev.spider.hypermorph.fx.Exclude.parse(prefs.getString("games", "")).size();
        gaming.addRow(anchor("games", Miuix.actionRow(this, pal, "Excluded apps",
            "Use stock animations immediately when these apps are active",
            gameCount + " selected", pal.accent, false, v -> pickApps(false))));
        root.addView(gaming);

        root.addView(Miuix.sectionHeader(this, pal, "PIN & screen transitions"));
        Miuix.Card sec = new Miuix.Card(this, pal);
        sec.addRow(anchor("pinFace", toggleRow("Circular glass PIN keys", null, "pinFace", false)));
        sec.addRow(anchor("keys", toggleRow("PIN keypad entrance", null, "keys", false)));
        sec.addRow(anchor("curtain", toggleRow("Curtain transitions", null, "curtain", false)));
        sec.addRow(anchor("bend", sliderRow("Curtain strength", "bend", 5, 150, 100, "%")));
        root.addView(sec);
    }

    private void buildTools(LinearLayout root) {
        root.addView(Miuix.sectionHeader(this, pal, "Test notifications"));
        Miuix.Card tests = new Miuix.Card(this, pal);
        tests.addRow(Miuix.actionRow(this, pal, "Send test notifications",
            "Posts three grouped messages, then one separate alert after 5 seconds", null, pal.accent, false, v -> {
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, TEST_PERMISSION);
                else sendTests(false);
            }));
        tests.addRow(Miuix.actionRow(this, pal, "Test on lock screen",
            "Lock within 20 seconds to verify lock screen stacking", null, pal.accent, false, v -> {
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, LOCK_PERMISSION);
                else sendTests(true);
            }));
        tests.addRow(Miuix.actionRow(this, pal, "Lock screen notification settings",
            "Open HyperOS channel settings for test posts", null, pal.accent, false, v -> {
                TestNotifications.createLockChannel(this);
                openSettings(TestNotifications.LOCK_CHANNEL);
            }));
        tests.addRow(Miuix.actionRow(this, pal, "Clear test notifications",
            "Removes only HyperMorph sample alerts and cancels pending tests", null, pal.danger, true, v -> {
                TestNotifications.clear(this);
                if (testHint != null) testHint.setText("Test notifications cleared.");
                Toast.makeText(this, "Test notifications cleared", Toast.LENGTH_SHORT).show();
            }));
        root.addView(tests);
        testHint = Miuix.footnote(this, pal, "Sample alerts expire automatically after two minutes.");
        root.addView(testHint);

        root.addView(Miuix.sectionHeader(this, pal, "Module"));
        Miuix.Card about = new Miuix.Card(this, pal);
        about.addRow(Miuix.infoRow(this, pal, "Version", CompatPanel.selfVersion(this), "Alpha", pal.accent));
        about.addRow(Miuix.actionRow(this, pal, "Check for updates",
            Updater.hasUpdate(this) ? "New release " + Updater.cachedUpdateTag(this) + " available" : "Checks GitHub Releases for newer builds and changelogs",
            Updater.hasUpdate(this) ? "Update" : "GitHub", pal.accent, false,
            v -> Updater.check(this, true, this::onUpdateStatusChanged)));
        about.addRow(Miuix.actionRow(this, pal, "GitHub repository",
            Updater.REPO, null, pal.textSecondary, false,
            v -> Updater.openUrl(this, Updater.RELEASES_URL)));
        about.addRow(Miuix.infoRow(this, pal, "Scope", "System UI · System Launcher · Lock Screen Editor", null, pal.accent));
        about.addRow(Miuix.infoRow(this, pal, "Attribution", "Glass and motion adapted from HyperSpring (olilio3) · Apache 2.0", null, pal.textSecondary));
        root.addView(about);

        root.addView(Miuix.sectionHeader(this, pal, "Reset"));
        Miuix.Card danger = new Miuix.Card(this, pal);
        danger.addRow(Miuix.actionRow(this, pal, "Turn off all effects and reset",
            "Clears saved settings, safe-mode guard and restarts launcher", null, pal.danger, true, v ->
                Miuix.confirm(this, "Reset HyperMorph",
                    "This will clear all HyperMorph preferences, reset the safe-mode pause guard, and restart the launcher.",
                    "Reset", () -> {
                        prefs.edit().clear().putBoolean("player", false).putLong("reset", System.currentTimeMillis()).apply();
                        refreshSystemUi();
                        restartHome();
                        recreate();
                    })));
        root.addView(danger);
        root.addView(Miuix.footnote(this, pal,
            "Changes save automatically. Effects pause after three rapid System UI restarts; Reset clears that pause."));
    }

    // ─── Row Helpers ──────────────────────────────────────────────────────────

    private View disabledPendingRow(String title, String summary) {
        View row = Miuix.infoRow(this, pal, title, summary, "Pending", pal.warn);
        row.setAlpha(0.48f);
        row.setEnabled(false);
        row.setClickable(false);
        return row;
    }

    private View anchor(String key, View view) {
        rowAnchors.put(key, view);
        return view;
    }

    private View toggleRow(String title, String summary, String key, boolean numeric) {
        boolean init = numeric ? prefs.getInt(key, Studio.def(key)) != 0 : enabled(key);
        return Miuix.switchRow(this, pal, title, summary, init, on -> {
            if (numeric) {
                int face = prefs.getInt("face", 0);
                prefs.edit().putInt(key, on ? 1 : 0).putInt("face" + face + "." + key, on ? 1 : 0).apply();
            } else prefs.edit().putBoolean(key, on).apply();
            if ("gaming".equals(key)) sendGaming();
            renderPreviews(true);
            refreshSystemUi();
        });
    }

    private View sliderRow(String title, String key, int min, int max, int def, String unit) {
        int val = prefs.getInt(key, def);
        return Miuix.sliderRow(this, pal, title, val, min, max, unit, (v, done) -> {
            prefs.edit().putInt(key, v).apply();
            renderPreviews(done);
            if (done) refreshSystemUi();
        });
    }

    private View slotRow(int index) {
        String[] choices = index < 0 ? GlassDial.LAYOUTS : GlassDial.CHOICES;
        String key = index < 0 ? "placement" : "slot" + index;
        int def = index < 0 ? 2 : GlassDial.DEFAULT[index];
        int current = Math.max(0, Math.min(choices.length - 1, prefs.getInt(key, def)));
        String title = index < 0 ? "Position" : "Slot " + (index + 1);
        View row = Miuix.actionRow(this, pal, title, null, choices[current], pal.accent, false, v -> {
            int cur = Math.max(0, Math.min(choices.length - 1, prefs.getInt(key, def)));
            Miuix.singleChoice(this, pal, title, choices, cur, pos -> {
                if (pos == prefs.getInt(key, def)) return;
                prefs.edit().putInt(key, pos).apply();
                if (clockPreview != null) clockPreview.invalidate();
                refreshSystemUi();
                renderCategory(CAT_LOCK, false);
                if (index >= 0 && pos == 6 && checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != 0)
                    requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, CAL_PERMISSION);
            });
        });
        return anchor(key, row);
    }

    private void renderPreviews(boolean play) {
        if (clockPreview != null) clockPreview.invalidate();
        if (shadePreview != null) renderShadePreview(play);
    }

    private void renderShadePreview(boolean play) {
        if (shadePreview == null) return;
        shadePreview.removeAllViews();
        String[] titles = {"Messages  ·  3 new messages", "Calendar  ·  Team meeting", "Downloads  ·  File saved"};
        int alpha = enabled("glass") ? Math.round(2.55f * prefs.getInt("opacity", 82)) : 255;
        int baseRgb = pal.dark ? 0x262629 : 0xFFFFFF;
        for (int i = 0; i < titles.length; i++) {
            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(Miuix.dp(this, 14), 0, Miuix.dp(this, 14), 0);
            card.setBackground(Miuix.round(this, (alpha << 24) | baseRgb, 14));
            card.setElevation(Miuix.dp(this, 1.5f));
            TextView tv = Miuix.text(this, titles[i], 13.5f, pal.textPrimary, false);
            tv.setSingleLine(true);
            card.addView(tv);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Miuix.dp(this, 42), Gravity.CENTER);
            lp.setMargins(Miuix.dp(this, 14), 0, Miuix.dp(this, 14), 0);
            shadePreview.addView(card, lp);
            float y = Miuix.dp(this, (i - 1) * 48);
            card.setTranslationY(y);
            if (play && enabled("motion")) {
                card.setTranslationY(y + Miuix.dp(this, 14));
                card.setAlpha(0.4f);
                card.setScaleX(0.95f);
                card.setScaleY(0.95f);
                card.animate().translationY(y).alpha(1f).scaleX(1f).scaleY(1f)
                    .setStartDelay(i * 38L)
                    .setDuration(prefs.getInt("duration", 260))
                    .setInterpolator(StackGeometry::spring).start();
            }
        }
    }

    // ─── Search ───────────────────────────────────────────────────────────────

    private void addIdx(int cat, String title, String kw, String key, boolean isToggle, boolean isNumeric, int defVal, String unit) {
        searchIndex.add(new SearchItem(cat, title, kw, key, isToggle, isNumeric, defVal, unit));
    }

    private void buildSearchIndex() {
        searchIndex.clear();
        // Control Centre
        addIdx(CAT_CONTROL, "Appearance and saved looks", "studio layout preset theme control centre", "centreEditor", false, false, 0, "");
        addIdx(CAT_CONTROL, "Apply ColorOS layout and motion", "preset glass circles wave", "colorPreset", false, false, 0, "");
        addIdx(CAT_CONTROL, "ColorOS opening wave", "hyperspring animation pull down", "wave", true, false, 0, "");
        addIdx(CAT_CONTROL, "Wave spacing", "delay stagger gap ms", "waveGap", false, false, 32, " ms");
        addIdx(CAT_CONTROL, "Row duration", "speed wave time", "waveTime", false, false, 390, " ms");
        addIdx(CAT_CONTROL, "Wave bounce", "spring damping", "waveBounce", false, false, 48, "%");
        addIdx(CAT_CONTROL, "Follow finger", "drag tracking", "follow", false, false, 100, "%");
        addIdx(CAT_CONTROL, "Perspective", "trap tilt", "trap", false, false, 100, "%");
        addIdx(CAT_CONTROL, "Row drop", "translation distance", "drop", false, false, 20, " dp");
        addIdx(CAT_CONTROL, "Row blur", "blur motion", "rowBlur", false, false, 0, " dp");
        addIdx(CAT_CONTROL, "Background depth", "zoom scale", "depthZoom", false, false, 12, "");
        addIdx(CAT_CONTROL, "Background dimming", "scrim dark", "panelDim", false, false, 40, "%");
        addIdx(CAT_CONTROL, "Liquid glass Control Centre", "shader refraction", "ccGlass", true, false, 0, "");
        addIdx(CAT_CONTROL, "Lightweight Control Centre glass", "performance smooth", "lightCC", true, false, 0, "");
        addIdx(CAT_CONTROL, "Glass blur", "control centre blur", "ccBlur", false, false, 8, " dp");
        addIdx(CAT_CONTROL, "Refraction", "lens distortion", "lens", false, false, 20, " dp");
        // Notifications & Volume
        addIdx(CAT_NOTIF, "Translucent cards", "shade glass notifications", "glass", true, false, 0, "");
        addIdx(CAT_NOTIF, "Background opacity", "shade alpha transparent", "opacity", false, false, 82, "%");
        addIdx(CAT_NOTIF, "Progressive shade blur", "pull down blur", "blur", true, false, 0, "");
        addIdx(CAT_NOTIF, "Card motion", "notification swipe exit cascade", "motion", true, false, 0, "");
        addIdx(CAT_NOTIF, "Entrance duration", "notification speed", "duration", false, false, 260, " ms");
        addIdx(CAT_NOTIF, "Spring banners", "heads up floating popup alerts", "popup", true, false, 0, "");
        addIdx(CAT_NOTIF, "Glass floating notifications", "banner glass", "bannerGlass", true, false, 0, "");
        addIdx(CAT_NOTIF, "Banner duration", "floating alert speed", "popTime", false, false, 420, " ms");
        addIdx(CAT_NOTIF, "Banner bounce", "floating spring", "popBounce", false, false, 60, "%");
        addIdx(CAT_NOTIF, "Entrance blur", "banner blur", "bannerBlur", false, false, 70, "%");
        addIdx(CAT_NOTIF, "Notification tint", "veil opacity", "veil", false, false, 35, "%");
        addIdx(CAT_NOTIF, "Compact volume bar", "slider audio sound", "volume", true, false, 0, "");
        addIdx(CAT_NOTIF, "Volume bar size", "scale height", "volSize", false, false, 82, "%");
        addIdx(CAT_NOTIF, "Stretch at limits", "overscroll volume", "stretch", false, false, 100, "%");
        addIdx(CAT_NOTIF, "Volume haptic feedback", "vibration", "volHaptic", true, false, 0, "");
        addIdx(CAT_NOTIF, "Hide extra buttons", "minimal volume", "volHide", true, false, 0, "");
        // Lock Screen & Clock
        addIdx(CAT_LOCK, "Clock style", "immersive flip roman duo ribbon prose chrono orbit fold editorial meridian matrix horizon almanac arc spire margin", "layout", false, false, 0, "");
        addIdx(CAT_LOCK, "Clock font", "miclock mitype chamberi silk bebas neumatic michroma gulfs dela inter commuters script serif mono", "font", false, false, 0, "");
        addIdx(CAT_LOCK, "Clock finish & outline", "solid blend glass overlap gradient frosted chrome outline", "finish", false, false, 0, "");
        addIdx(CAT_LOCK, "Hours colour", "tint palette glacier sage champagne terracotta electric coral jade gold obsidian", "tint", false, false, 0, "");
        addIdx(CAT_LOCK, "Minutes colour", "secondary tint colour", "minutes", false, false, -1, "");
        addIdx(CAT_LOCK, "Wallpaper effect", "blur lens reeded ribbed vignette mono warm film cool dusk horizon", "texture", false, false, 0, "");
        addIdx(CAT_LOCK, "Effect intensity", "wallpaper filter strength", "texturePower", false, false, 55, "%");
        addIdx(CAT_LOCK, "HyperOS wallpapers", "built in gallery depth classic nature dreamscapes magazine eastern rhombus soft light", "wallpapers", false, false, 0, "");
        addIdx(CAT_LOCK, "Lock screen signature", "custom text below clock", "signature", false, false, 0, "");
        addIdx(CAT_LOCK, "Left shortcut", "camera clock calculator notes weather gallery music settings", "shortcutL", false, false, 0, "");
        addIdx(CAT_LOCK, "Right shortcut", "camera clock calculator notes weather gallery music settings", "shortcutR", false, false, 0, "");
        addIdx(CAT_LOCK, "Monochrome shortcut icons", "frosted silver glyphs", "shortcutMono", true, true, 0, "");
        addIdx(CAT_LOCK, "Cinematic wake and unlock", "keyguard animation", "wake", true, true, 0, "");
        addIdx(CAT_LOCK, "Tilt wallpaper", "parallax gravity sensor", "tilt", true, true, 0, "");
        addIdx(CAT_LOCK, "Tilt range", "parallax strength", "tiltPower", false, false, 48, "%");
        addIdx(CAT_LOCK, "Make room for music and alerts", "responsive clock", "responsive", true, true, 0, "");
        addIdx(CAT_LOCK, "Use album colours", "music tint clock", "musicTint", true, true, 0, "");
        addIdx(CAT_LOCK, "Glass widgets", "lock widget blur refraction", "widgetGlass", true, true, 0, "");
        addIdx(CAT_LOCK, "Glass tint", "widget tint", "widgetTint", false, false, 46, "%");
        addIdx(CAT_LOCK, "Corner rounding", "widget radius pill", "widgetRadius", false, false, 58, "%");
        addIdx(CAT_LOCK, "Glass clock", "custom clock faces", "dial", true, false, 0, "");
        addIdx(CAT_LOCK, "Immersive style", "large clock digits", "immersive", true, false, 0, "");
        addIdx(CAT_LOCK, "Stack hours above minutes", "vertical clock", "vertical", true, false, 0, "");
        addIdx(CAT_LOCK, "Behind wallpaper subject", "depth mask cutout", "depth", true, false, 0, "");
        addIdx(CAT_LOCK, "Extra Xiaomi editor tools", "aod themes depth ai", "editorTools", true, false, 0, "");
        addIdx(CAT_LOCK, "Immersive size", "clock scale", "immersiveSize", false, false, 100, "%");
        addIdx(CAT_LOCK, "Standard clock size", "size", "size", false, false, 86, "%");
        addIdx(CAT_LOCK, "Immersive weight", "stroke thickness", "stroke", false, false, 0, "");
        addIdx(CAT_LOCK, "Standard digit weight", "font weight", "weight", false, false, 620, "");
        addIdx(CAT_LOCK, "Glass opacity", "clock frost", "frost", false, false, 48, "%");
        addIdx(CAT_LOCK, "Stack on lock screen", "notifications stack", "lockStack", true, false, 0, "");
        addIdx(CAT_LOCK, "Layer spacing", "stack gap", "gap", false, false, 5, " dp");
        addIdx(CAT_LOCK, "Side inset", "stack width", "inset", false, false, 5, "%");
        addIdx(CAT_LOCK, "Bottom player", "lock screen media music", "player", true, false, 0, "");
        addIdx(CAT_LOCK, "Start expanded", "large media player", "playerLarge", true, false, 0, "");
        addIdx(CAT_LOCK, "Use artwork colours", "player album art", "playerArt", true, false, 0, "");
        addIdx(CAT_LOCK, "Player width", "media width", "playerWidth", false, false, 400, " dp");
        addIdx(CAT_LOCK, "Distance from bottom", "player lift", "playerLift", false, false, 84, " dp");
        // Recents & Workbench
        addIdx(CAT_RECENTS, "Workbench Recents", "originos 3d tilted strip multitasking", "recentDeck", true, false, 0, "");
        addIdx(CAT_RECENTS, "Default to top strip", "horizontal strip layout", "deckTop", true, false, 0, "");
        addIdx(CAT_RECENTS, "Blur app previews", "privacy recents hide", "privateTasks", false, false, 0, "");
        addIdx(CAT_RECENTS, "Bending recents", "curtain curve horizontal", "icehome_curtain_on", true, false, 0, "");
        // Home & Launcher
        addIdx(CAT_LAUNCHER, "Resizable folders", "2x2 3x3 compact grid editor", "icehome_resize_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Widget stacks", "carousel vertical stack", "icehome_widgets_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Genie app transitions", "launch close animation", "icehome_genie_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "High refresh rate", "120 hz fps smooth", "highRefresh", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Prioritize smooth motion", "frame budget 1.25mp", "frameBudget", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Maximum Genie resolution", "quality sharpness", "genieQuality", false, false, 60, "%");
        addIdx(CAT_LAUNCHER, "Folder spring", "open close morph", "icehome_folder_morph_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Glass dock", "tablet bar blur", "icehome_dock_glass_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Icon pack", "3rd party third party theme hyperdark adw nova lawnchair", "iconPack", false, false, 0, "");
        addIdx(CAT_LAUNCHER, "Mask unthemed apps", "iconback iconmask missing pack icons", "iconPackMask", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Dark app icons", "force dark theme plates logos", "darkIcons", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Theme live icons", "clock calendar weather animated dark", "darkIconsLive", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Glass icons", "shortcut highlight rim", "icehome_icon_glass_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Glass folders", "translucent folder", "icehome_folder_glass_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Icon press feedback", "sink bounce tap", "icehome_press_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "Spring shortcut menus", "long press menu", "icehome_menu_on", true, false, 0, "");
        addIdx(CAT_LAUNCHER, "App drawer entrance", "all apps animation", "icehome_drawer_on", true, false, 0, "");
        // Security & Gaming
        addIdx(CAT_GAMING, "Automatic gaming mode", "game turbo pause", "gaming", true, false, 0, "");
        addIdx(CAT_GAMING, "Excluded apps", "games list pause", "games", false, false, 0, "");
        addIdx(CAT_GAMING, "Circular glass PIN keys", "lockscreen keypad", "pinFace", true, false, 0, "");
        addIdx(CAT_GAMING, "PIN keypad entrance", "unlock animation", "keys", true, false, 0, "");
        addIdx(CAT_GAMING, "Curtain transitions", "fullscreen window transition", "curtain", true, false, 0, "");
        addIdx(CAT_GAMING, "Curtain strength", "bend amount", "bend", false, false, 100, "%");
    }

    private void filterSearch(String raw) {
        String q = raw.trim().toLowerCase(Locale.ROOT);
        searchClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
        if (q.isEmpty()) {
            searchResults.setVisibility(View.GONE);
            masterList.setVisibility(View.VISIBLE);
            return;
        }
        masterList.setVisibility(View.GONE);
        searchResults.setVisibility(View.VISIBLE);
        searchResults.removeAllViews();

        Miuix.Card card = new Miuix.Card(this, pal);
        int hits = 0;
        for (SearchItem item : searchIndex) {
            if (!item.title.toLowerCase(Locale.ROOT).contains(q)
                && !item.keywords.contains(q)
                && !CAT_TITLES[item.cat].toLowerCase(Locale.ROOT).contains(q)) continue;
            hits++;
            String badge = null;
            int badgeTone = pal.textSecondary;
            if ("icehome_resize_on".equals(item.prefKey) || "icehome_widgets_on".equals(item.prefKey)) {
                badge = "Pending";
                badgeTone = pal.warn;
            } else if (item.isToggle) {
                boolean on = item.isNumeric ? prefs.getInt(item.prefKey, Studio.def(item.prefKey)) != 0 : enabled(item.prefKey);
                badge = on ? "On" : "Off";
                badgeTone = on ? pal.accent : pal.textTertiary;
            } else if (!item.unit.isEmpty()) {
                badge = prefs.getInt(item.prefKey, item.defVal) + item.unit;
                badgeTone = pal.accent;
            }
            card.addRow(Miuix.actionRow(this, pal, item.title, CAT_TITLES[item.cat], badge, badgeTone, false, v -> {
                pendingHighlightKey = item.prefKey;
                selectCategory(item.cat, !twoPane);
            }));
        }

        if (hits == 0) {
            TextView empty = Miuix.text(this, "No matching settings for \"" + raw.trim() + "\"", 14, pal.textSecondary, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(Miuix.dp(this, 16), Miuix.dp(this, 36), Miuix.dp(this, 16), Miuix.dp(this, 36));
            searchResults.addView(empty);
        } else {
            searchResults.addView(card);
        }
    }

    // ─── Shared Helpers (preserved from prior releases) ───────────────────────

    private String iconPackDisplayLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "Default";
        try {
            PackageManager pm = getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            return cs == null ? pkg : cs.toString();
        } catch (Throwable ignored) {
            return pkg;
        }
    }

    private void showIconPackPicker() {
        List<dev.spider.hypermorph.fx.IconPack.PackEntry> packs = dev.spider.hypermorph.fx.IconPack.findInstalled(this);
        String current = prefs.getString("iconPack", "");

        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setDimAmount(pal.dark ? 0.56f : 0.36f);
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Miuix.roundStroke(this, pal.surface, pal.divider, 0.8f, 26));
        card.setPadding(Miuix.dp(this, 20), Miuix.dp(this, 20), Miuix.dp(this, 20), Miuix.dp(this, 16));

        TextView title = Miuix.text(this, "Icon pack", 19, pal.textPrimary, true);
        title.setPadding(Miuix.dp(this, 4), 0, Miuix.dp(this, 4), Miuix.dp(this, 4));
        card.addView(title);
        TextView sub = Miuix.text(this,
            packs.isEmpty() ? "No icon packs installed yet" : packs.size() + " installed pack" + (packs.size() == 1 ? "" : "s") + " found",
            12.5f, pal.textSecondary, false);
        sub.setPadding(Miuix.dp(this, 4), 0, Miuix.dp(this, 4), Miuix.dp(this, 12));
        card.addView(sub);

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(Miuix.round(this, pal.surfaceAlt, 16));
        list.setClipToOutline(true);

        addIconPackRow(list, dialog, "", "System default", "Stock HyperOS or Dark app icons", null, current.isEmpty());
        for (dev.spider.hypermorph.fx.IconPack.PackEntry entry : packs) {
            View line = new View(this);
            line.setBackgroundColor(pal.divider);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, Miuix.dp(this, 0.6f)));
            dlp.leftMargin = Miuix.dp(this, 16);
            dlp.rightMargin = Miuix.dp(this, 16);
            list.addView(line, dlp);
            addIconPackRow(list, dialog, entry.pkg, entry.label, entry.pkg, entry.icon, entry.pkg.equals(current));
        }
        sc.addView(list);
        int maxH = Math.min(Miuix.dp(this, 360), Math.round(getResources().getDisplayMetrics().heightPixels * 0.50f));
        card.addView(sc, new LinearLayout.LayoutParams(-1, packs.size() > 5 ? maxH : ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cancel = Miuix.button(this, pal, "Cancel", pal.surfaceAlt, pal.textPrimary, v -> dialog.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = Miuix.dp(this, 14);
        card.addView(cancel, clp);

        dialog.setContentView(card);
        dialog.show();
        if (w != null) {
            int screenW = getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(Miuix.dp(this, 420), screenW - Miuix.dp(this, 40)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void addIconPackRow(LinearLayout list, android.app.Dialog dialog, String pkg, String label,
                                String subtitle, android.graphics.drawable.Drawable icon, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Miuix.dp(this, 58));
        row.setPadding(Miuix.dp(this, 14), Miuix.dp(this, 10), Miuix.dp(this, 16), Miuix.dp(this, 10));
        row.setBackground(Miuix.ripple(this, selected ? pal.surfaceSelected : 0, pal.ripple, 0));

        ImageView iv = new ImageView(this);
        if (icon != null) iv.setImageDrawable(icon);
        else {
            iv.setBackground(Miuix.round(this, pal.surface, 10));
            iv.setPadding(Miuix.dp(this, 8), Miuix.dp(this, 8), Miuix.dp(this, 8), Miuix.dp(this, 8));
            iv.setImageResource(R.drawable.icon);
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Miuix.dp(this, 36), Miuix.dp(this, 36));
        ilp.rightMargin = Miuix.dp(this, 12);
        row.addView(iv, ilp);

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.addView(Miuix.text(this, label, 15, selected ? pal.accent : pal.textPrimary, true));
        TextView tvSub = Miuix.text(this, subtitle, 12, pal.textSecondary, false);
        tvSub.setSingleLine(true);
        text.addView(tvSub);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        if (selected) row.addView(Miuix.text(this, "✓", 15, pal.accent, true));

        row.setClickable(true);
        row.setOnClickListener(v -> {
            dialog.dismiss();
            if (pkg.equals(prefs.getString("iconPack", ""))) return;
            prefs.edit().putString("iconPack", pkg).apply();
            renderCategory(CAT_LAUNCHER, false);
        });
        list.addView(row);
    }

    private void pickApps(boolean privacy) {
        String key = privacy ? "privateTasks" : "games";
        new Thread(() -> {
            Set<String> chosen = dev.spider.hypermorph.fx.Exclude.parse(prefs.getString(key, ""));
            Map<String, String> names = new HashMap<>();
            Set<String> games = new HashSet<>();
            try {
                PackageManager pm = getPackageManager();
                for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                    String pkg = r.activityInfo.packageName;
                    if ((!privacy && pkg.equals(getPackageName())) || pkg.equals("com.miui.home")) continue;
                    names.put(pkg, r.loadLabel(pm).toString());
                    if (r.activityInfo.applicationInfo.category == android.content.pm.ApplicationInfo.CATEGORY_GAME) games.add(pkg);
                }
            } catch (RuntimeException ignored) {}
            for (String pkg : chosen) names.putIfAbsent(pkg, pkg);
            List<String> pkgs = new ArrayList<>(names.keySet());
            pkgs.sort(Comparator.<String>comparingInt(k -> chosen.contains(k) ? 0 : games.contains(k) ? 1 : 2)
                .thenComparing(names::get, String.CASE_INSENSITIVE_ORDER).thenComparing(k -> k));
            String[] rows = new String[pkgs.size()];
            boolean[] checks = new boolean[rows.length];
            for (int i = 0; i < rows.length; i++) {
                String pkg = pkgs.get(i);
                rows[i] = names.get(pkg) + "\n" + pkg;
                checks[i] = chosen.contains(pkg);
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                new AlertDialog.Builder(this)
                    .setTitle(privacy ? "Blur in Recents after launcher restart" : "Apps that pause effects")
                    .setMultiChoiceItems(rows, checks, (dialog, i, value) -> checks[i] = value)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Save", (dialog, which) -> {
                        List<String> keep = new ArrayList<>();
                        for (int i = 0; i < checks.length; i++) if (checks[i]) keep.add(pkgs.get(i));
                        prefs.edit().putString(key, String.join(",", keep)).apply();
                        if (!privacy) sendGaming();
                        refreshSystemUi();
                        renderCategory(selectedCat, false);
                    }).show();
            });
        }, "HyperMorph-apps").start();
    }

    private void showNotificationSettings(String channel) {
        Miuix.confirm(this, "Allow test notifications",
            "Enable notifications for HyperMorph and the selected test channel, then try again.",
            "Settings", () -> openSettings(channel));
    }

    private void openSettings(String channel) {
        Intent intent = new Intent(channel != null ? android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
            : android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
        if (channel != null) intent.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channel);
        try { startActivity(intent); }
        catch (ActivityNotFoundException e) {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
        }
    }

    private void sendTests(boolean lock) {
        try {
            android.app.NotificationManager manager = getSystemService(android.app.NotificationManager.class);
            if (!manager.areNotificationsEnabled()) { showNotificationSettings(null); return; }
            if (lock) {
                if (!TestNotifications.scheduleLocked(getApplicationContext())) {
                    showNotificationSettings(TestNotifications.LOCK_CHANNEL);
                    return;
                }
                if (testHint != null) testHint.setText("Lock now. Samples send only if the lock screen appears within 20 seconds.");
                return;
            }
            if (!TestNotifications.send(getApplicationContext())) {
                showNotificationSettings(TestNotifications.CHANNEL);
                return;
            }
            if (testHint != null) testHint.setText("Open the shade now. Watch for the separate alert in 5 seconds.");
        } catch (SecurityException e) {
            showNotificationSettings(null);
        }
    }

    private boolean enabled(String key) {
        if ("recentDeck".equals(key) || "gaming".equals(key) || "lightCC".equals(key)
            || "highRefresh".equals(key) || "frameBudget".equals(key)) return prefs.getBoolean(key, true);
        if ("pinFace".equals(key)) return prefs.getBoolean(key, prefs.getBoolean("keys", false));
        if ("player".equals(key)) return prefs.getBoolean(key, prefs.getBoolean("lockStack", false));
        if ("editorTools".equals(key) || "depth".equals(key) || "playerArt".equals(key)) return prefs.getBoolean(key, true);
        return prefs.getBoolean(key, ("glass".equals(key) || "blur".equals(key)) && prefs.getBoolean("stack", false));
    }
}

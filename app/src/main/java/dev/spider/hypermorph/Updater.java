package dev.spider.hypermorph;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import dev.spider.hypermorph.ui.Miuix;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Lightweight GitHub Releases update checker for HyperMorph with native Miuix DayNight UI.
 * Checks ctrl-spidey/HyperMorph latest release and shows a styled changelog card dialog.
 */
final class Updater {
    static final String REPO = "ctrl-spidey/HyperMorph";
    static final String RELEASES_URL = "https://github.com/" + REPO + "/releases";
    private static final String LATEST_API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String PREFS = "hm_updater";
    private static final long CHECK_INTERVAL_MS = 30L * 60L * 1000L;

    static final class Info {
        final String tag;
        final String title;
        final String notes;
        final String pageUrl;
        final String apkUrl;
        final long apkSize;

        Info(String tag, String title, String notes, String pageUrl, String apkUrl, long apkSize) {
            this.tag = tag;
            this.title = title;
            this.notes = notes;
            this.pageUrl = pageUrl;
            this.apkUrl = apkUrl;
            this.apkSize = apkSize;
        }
    }

    private Updater() {}

    static void check(Activity activity, boolean manual) {
        check(activity, manual, null);
    }

    static void check(Activity activity, boolean manual, Runnable onStatusChanged) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SharedPreferences sp = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (!manual && now - sp.getLong("lastCheck", 0) < CHECK_INTERVAL_MS) {
            if (onStatusChanged != null) onStatusChanged.run();
            return;
        }

        String current = currentVersion(activity);
        if (manual) Toast.makeText(activity, "Checking for updates…", Toast.LENGTH_SHORT).show();

        Thread t = new Thread(() -> {
            Info info = fetchLatest();
            if (info != null) {
                SharedPreferences.Editor ed = sp.edit()
                    .putLong("lastCheck", System.currentTimeMillis())
                    .putString("latestTag", info.tag);
                String skipped = sp.getString("skipped", "");
                if (!skipped.isEmpty() && isNewer(info.tag, skipped)) ed.remove("skipped");
                ed.apply();
            }
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (onStatusChanged != null) onStatusChanged.run();
                if (info == null) {
                    if (manual) Toast.makeText(activity, "Couldn't check for updates", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!isNewer(info.tag, current)) {
                    if (manual) Toast.makeText(activity, "You're up to date (" + current + ")", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!manual && info.tag.equals(sp.getString("skipped", ""))) return;
                showDialog(activity, sp, current, info, onStatusChanged);
            });
        }, "HmUpdater");
        t.setDaemon(true);
        t.start();
    }

    static String cachedUpdateTag(Context ctx) {
        if (ctx == null) return null;
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String latest = sp.getString("latestTag", "");
        if (latest.isEmpty()) return null;
        return isNewer(latest, currentVersion(ctx)) ? latest : null;
    }

    static boolean hasUpdate(Context ctx) {
        return cachedUpdateTag(ctx) != null;
    }

    static String currentVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName == null ? "0.0.0" : pi.versionName;
        } catch (Throwable t) {
            return "0.0.0";
        }
    }

    /** Returns true if remoteTag represents a strictly newer version than current. */
    static boolean isNewer(String remoteTag, String current) {
        if (remoteTag == null || remoteTag.trim().isEmpty()) return false;
        int[] r = parseParts(remoteTag);
        int[] c = parseParts(current == null ? "0" : current);
        int n = Math.max(r.length, c.length);
        for (int i = 0; i < n; i++) {
            int rv = i < r.length ? r[i] : 0;
            int cv = i < c.length ? c[i] : 0;
            if (rv != cv) return rv > cv;
        }
        boolean rPre = isPreRelease(remoteTag);
        boolean cPre = isPreRelease(current);
        return !rPre && cPre;
    }

    private static int[] parseParts(String version) {
        String s = version.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int dash = s.indexOf('-');
        if (dash >= 0) s = s.substring(0, dash);
        int plus = s.indexOf('+');
        if (plus >= 0) s = s.substring(0, plus);
        String[] raw = s.split("\\.");
        int[] out = new int[raw.length];
        for (int i = 0; i < raw.length; i++) {
            String digits = raw[i].replaceAll("[^0-9]", "");
            try { out[i] = digits.isEmpty() ? 0 : Integer.parseInt(digits); }
            catch (NumberFormatException ignored) { out[i] = 0; }
        }
        return out;
    }

    private static boolean isPreRelease(String version) {
        if (version == null) return false;
        String lower = version.toLowerCase(Locale.ROOT);
        return lower.contains("-alpha") || lower.contains("-beta") || lower.contains("-rc") || lower.contains("-dev");
    }

    private static Info fetchLatest() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(LATEST_API).openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "HyperMorph-Updater");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject obj = new JSONObject(sb.toString());
            String tag = obj.optString("tag_name", "").trim();
            if (tag.isEmpty()) return null;
            String title = obj.optString("name", tag).trim();
            String body = obj.optString("body", "").trim();
            String htmlUrl = obj.optString("html_url", RELEASES_URL).trim();
            String apkUrl = "";
            long apkSize = 0;
            JSONArray assets = obj.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset == null) continue;
                    String name = asset.optString("name", "");
                    if (name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                        apkUrl = asset.optString("browser_download_url", "");
                        apkSize = asset.optLong("size", 0);
                        break;
                    }
                }
            }
            return new Info(tag, title.isEmpty() ? tag : title, body, htmlUrl, apkUrl, apkSize);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String cleanNotes(String raw) {
        if (raw == null || raw.isEmpty()) return "Bug fixes and improvements.";
        String[] lines = raw.replace("\r\n", "\n").split("\n");
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
                continue;
            }
            if (t.startsWith("### ")) t = t.substring(4).trim();
            else if (t.startsWith("## ")) t = t.substring(3).trim();
            else if (t.startsWith("# ")) t = t.substring(2).trim();
            else if (t.startsWith("- ") || t.startsWith("* ")) t = "• " + t.substring(2).trim();
            t = t.replace("**", "").replace("`", "");
            if (out.length() > 0) out.append('\n');
            out.append(t);
        }
        return out.toString().trim();
    }

    private static void showDialog(Activity activity, SharedPreferences sp, String current, Info info, Runnable onStatusChanged) {
        Miuix.Palette pal = Miuix.Palette.of(activity);
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(pal.dark ? 0.56f : 0.36f);
        }

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Miuix.roundStroke(activity, pal.surface, pal.divider, 0.8f, 26));
        card.setPadding(Miuix.dp(activity, 22), Miuix.dp(activity, 20), Miuix.dp(activity, 22), Miuix.dp(activity, 18));

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Miuix.text(activity, "Update available", 20, pal.textPrimary, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(Miuix.statusPill(activity, info.tag, pal.accent, (pal.accent & 0x00FFFFFF) | 0x22000000));
        card.addView(top);

        String metaText = "Installed: " + current;
        if (info.apkSize > 0) {
            metaText += String.format(Locale.US, "  ·  %.1f MB", info.apkSize / (1024f * 1024f));
        }
        TextView meta = Miuix.text(activity, metaText, 12.8f, pal.textSecondary, false);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = Miuix.dp(activity, 4);
        card.addView(meta, mlp);

        TextView head = Miuix.text(activity, "What's new", 12.5f, pal.textSecondary, true);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = Miuix.dp(activity, 14);
        hlp.bottomMargin = Miuix.dp(activity, 6);
        card.addView(head, hlp);

        ScrollView sc = new ScrollView(activity);
        sc.setVerticalScrollBarEnabled(false);
        TextView body = new TextView(activity);
        body.setText(cleanNotes(info.notes));
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        body.setTextColor(pal.textPrimary);
        body.setLineSpacing(0, 1.34f);
        body.setBackground(Miuix.round(activity, pal.surfaceAlt, 16));
        body.setPadding(Miuix.dp(activity, 14), Miuix.dp(activity, 12), Miuix.dp(activity, 14), Miuix.dp(activity, 12));
        sc.addView(body);
        card.addView(sc, new LinearLayout.LayoutParams(-1, Miuix.dp(activity, 200)));

        String targetUrl = info.apkUrl.isEmpty() ? info.pageUrl : info.apkUrl;
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = Miuix.dp(activity, 16);

        TextView later = Miuix.button(activity, pal, "Later", pal.surfaceAlt, pal.textPrimary, v -> dialog.dismiss());
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, -2, 1f);
        llp.rightMargin = Miuix.dp(activity, 6);
        actions.addView(later, llp);

        TextView dl = Miuix.button(activity, pal, "Download", pal.accent, pal.accentOn, v -> {
            dialog.dismiss();
            openUrl(activity, targetUrl);
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, -2, 1.3f);
        dlp.leftMargin = Miuix.dp(activity, 6);
        actions.addView(dl, dlp);
        card.addView(actions, alp);

        TextView skip = Miuix.text(activity, "Skip this version", 12.5f, pal.textTertiary, true);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(0, Miuix.dp(activity, 10), 0, Miuix.dp(activity, 2));
        skip.setOnClickListener(v -> {
            sp.edit().putString("skipped", info.tag).apply();
            dialog.dismiss();
            if (onStatusChanged != null) onStatusChanged.run();
        });
        card.addView(skip, new LinearLayout.LayoutParams(-1, -2));

        dialog.setContentView(card);
        dialog.show();
        if (w != null) {
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(Miuix.dp(activity, 420), screenW - Miuix.dp(activity, 40));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    static void openUrl(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(activity, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }
}

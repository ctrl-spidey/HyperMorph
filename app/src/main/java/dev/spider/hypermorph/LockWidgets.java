package dev.spider.hypermorph;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.text.format.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Shared live lock-screen widget catalog & data provider (zero extra permissions).
 * Indices 0..6 are strictly preserved for backward compatibility with saved presets.
 */
final class LockWidgets {
    static final String[] NAMES = {
        "Empty",
        "Battery",
        "Calendar",
        "Next alarm",
        "Weather",
        "Bluetooth battery",
        "Upcoming event",
        "Storage free",
        "RAM free",
        "Network",
        "Ringer",
        "Volume",
        "Brightness",
        "Battery temp",
        "World clock",
        "Day progress",
        "Week / Day"
    };

    static final String[] SAMPLES = {
        "", "82", "Thu 24", "8:20 am", "24°", "65%", "10:30",
        "84 GB", "3.4 GB", "Wi-Fi", "Ring", "60%", "48%", "31°C",
        "05:13 UTC", "45%", "W52 · D358"
    };

    static final String[] MINI = {
        "", "80", "", "", "—", "", "", "", "", "", "", "", "", "", "", "", ""
    };

    private LockWidgets() {}

    static String[] empty() {
        String[] out = new String[NAMES.length];
        out[0] = "";
        out[1] = "0";
        out[2] = "";
        out[3] = "Off";
        for (int i = 4; i < out.length; i++) out[i] = "—";
        return out;
    }

    /** True for slots whose value is a 0..100 integer percentage suitable for a capsule bar. */
    static boolean isBarSlot(int slot) {
        return slot == 1 || slot == 11 || slot == 12 || slot == 15;
    }

    static float parsePercent(String raw) {
        if (raw == null || raw.isEmpty()) return 0f;
        try {
            String clean = raw.replace("%", "").trim();
            return Math.max(0f, Math.min(100f, Float.parseFloat(clean)));
        } catch (NumberFormatException ignored) {
            return 0f;
        }
    }

    /**
     * Resolves the real next alarm clock time on HyperOS / Xiaomi devices.
     * AlarmManager.getNextAlarmClock() often returns com.xiaomi.calendar's midnight
     * reminder (12:00 am) instead of DeskClock's alarm, while HyperOS writes the true
     * alarm timestamp into Settings.Global "next_alarm_clock_long".
     */
    static String nextAlarm(Context ctx) {
        ContentResolver cr = ctx.getContentResolver();
        try {
            long ts = Settings.Global.getLong(cr, "next_alarm_clock_long", 0L);
            if (ts > System.currentTimeMillis() - 60_000L) {
                return formatAlarm(ctx, ts);
            }
        } catch (Throwable ignored) {}

        try {
            long ts = Settings.Secure.getLong(cr, "locked_screen_alarm_status", 0L);
            if (ts > System.currentTimeMillis() - 60_000L) {
                return formatAlarm(ctx, ts);
            }
        } catch (Throwable ignored) {}

        try {
            String formatted = Settings.System.getString(cr, "next_alarm_clock_formatted");
            if (formatted == null || formatted.trim().isEmpty()) {
                formatted = Settings.Global.getString(cr, "next_alarm_clock_formatted");
            }
            if (formatted != null && !formatted.trim().isEmpty()) {
                return formatted.replace('\u202f', ' ').trim();
            }
        } catch (Throwable ignored) {}

        try {
            AlarmManager am = ctx.getSystemService(AlarmManager.class);
            AlarmManager.AlarmClockInfo info = am == null ? null : am.getNextAlarmClock();
            if (info != null) {
                String creator = "";
                try {
                    if (info.getShowIntent() != null && info.getShowIntent().getCreatorPackage() != null) {
                        creator = info.getShowIntent().getCreatorPackage().toLowerCase(Locale.ROOT);
                    }
                } catch (Throwable ignored) {}
                boolean isCalendar = creator.contains("calendar") || creator.contains("reminder");
                if (!isCalendar) {
                    return formatAlarm(ctx, info.getTriggerTime());
                }
            }
        } catch (Throwable ignored) {}

        return "Off";
    }

    private static String formatAlarm(Context ctx, long triggerMs) {
        Date d = new Date(triggerMs);
        String time = DateFormat.getTimeFormat(ctx).format(d).replace('\u202f', ' ');
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTime(d);
        boolean sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
            && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR);
        if (sameDay) return time;
        String day = new SimpleDateFormat("EEE", Locale.getDefault()).format(d);
        return day + " " + time;
    }

    /** Populates all live zero-permission widget values into data[]. */
    static void refresh(Context ctx, String[] data) {
        if (ctx == null || data == null || data.length < NAMES.length) return;
        Date now = new Date();
        data[2] = new SimpleDateFormat("EEE d", Locale.getDefault()).format(now);
        data[3] = nextAlarm(ctx);

        // 7: Storage free
        try {
            StatFs st = new StatFs(Environment.getDataDirectory().getPath());
            long bytes = st.getAvailableBytes();
            data[7] = Math.max(0, Math.round(bytes / (1024f * 1024f * 1024f))) + " GB";
        } catch (Throwable ignored) { data[7] = "—"; }

        // 8: RAM free
        try {
            ActivityManager am = ctx.getSystemService(ActivityManager.class);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                float gb = mi.availMem / (1024f * 1024f * 1024f);
                data[8] = String.format(Locale.US, gb >= 10f ? "%.0f GB" : "%.1f GB", gb);
            }
        } catch (Throwable ignored) { data[8] = "—"; }

        // 9: Network
        data[9] = networkLabel(ctx);

        // 10: Ringer / DND
        data[10] = ringerLabel(ctx);

        // 11: Media volume %
        try {
            AudioManager am = ctx.getSystemService(AudioManager.class);
            if (am != null) {
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                data[11] = Math.round(cur * 100f / max) + "%";
            }
        } catch (Throwable ignored) { data[11] = "—"; }

        // 12: Screen brightness %
        try {
            int raw = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, -1);
            if (raw >= 0) {
                int pct = Math.max(0, Math.min(100, Math.round(raw * 100f / 255f)));
                data[12] = pct + "%";
            } else data[12] = "—";
        } catch (Throwable ignored) { data[12] = "—"; }

        // 13: Battery temp
        try {
            Intent bat = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                int tempTenths = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                if (tempTenths != Integer.MIN_VALUE) {
                    data[13] = Math.round(tempTenths / 10f) + "°C";
                }
            }
        } catch (Throwable ignored) {}

        // 14: World clock (UTC)
        try {
            SimpleDateFormat utc = new SimpleDateFormat("HH:mm", Locale.US);
            utc.setTimeZone(TimeZone.getTimeZone("UTC"));
            data[14] = utc.format(now) + " UTC";
        } catch (Throwable ignored) { data[14] = "—"; }

        // 15: Day progress %
        Calendar cal = Calendar.getInstance();
        int mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        data[15] = Math.max(0, Math.min(100, Math.round(mins * 100f / 1440f))) + "%";

        // 16: Week / Day of year
        data[16] = "W" + cal.get(Calendar.WEEK_OF_YEAR) + " · D" + cal.get(Calendar.DAY_OF_YEAR);
    }

    private static String networkLabel(Context ctx) {
        try {
            ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
            if (cm == null) return "—";
            Network net = cm.getActiveNetwork();
            if (net == null) return "Offline";
            NetworkCapabilities nc = cm.getNetworkCapabilities(net);
            if (nc == null) return "Offline";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                try {
                    TelephonyManager tm = ctx.getSystemService(TelephonyManager.class);
                    if (tm != null && tm.getDataNetworkType() == TelephonyManager.NETWORK_TYPE_NR) return "5G";
                } catch (SecurityException ignored) {}
                return "Mobile";
            }
            return "Online";
        } catch (Throwable ignored) {
            return "—";
        }
    }

    private static String ringerLabel(Context ctx) {
        try {
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm != null) {
                int filter = nm.getCurrentInterruptionFilter();
                if (filter != NotificationManager.INTERRUPTION_FILTER_ALL
                    && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                    return "DND";
                }
            }
            AudioManager am = ctx.getSystemService(AudioManager.class);
            if (am == null) return "—";
            return switch (am.getRingerMode()) {
                case AudioManager.RINGER_MODE_SILENT -> "Silent";
                case AudioManager.RINGER_MODE_VIBRATE -> "Vibrate";
                default -> "Ring";
            };
        } catch (Throwable ignored) {
            return "—";
        }
    }
}

package dev.spider.hypermorph.fx;

import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.res.Configuration;
import dev.spider.hypermorph.fx.xp.XC_MethodHook;
import dev.spider.hypermorph.fx.xp.XposedBridge;
import dev.spider.hypermorph.fx.xp.XposedHelpers;

/** Drop derived graphics alongside Home's cache. Only Home releases its displayed drawables. */
final class IconMemory implements ComponentCallbacks2 {
    private final boolean pack, dark;
    private final Configuration last;

    private IconMemory(Context context, boolean pack, boolean dark) {
        this.pack = pack;
        this.dark = dark;
        last = new Configuration(context.getResources().getConfiguration());
    }

    static void install(Context context, ClassLoader cl, boolean pack, boolean dark) {
        IconMemory memory = new IconMemory(context, pack, dark);
        try {
            // The hook runs during Application.attach, before getApplicationContext is published.
            context.registerComponentCallbacks(memory);
            Class<?> cache = XposedHelpers.findClassIfExists("com.miui.home.launcher.IconCache", cl);
            if (cache != null) XposedBridge.hookAllMethods(cache, "clear", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    memory.clear();
                }
            });
        } catch (Throwable t) {
            android.util.Log.w("HyperMorph.IconMemory", "Home cache callbacks unavailable", t);
        }
    }

    private void clear() {
        if (dark) DarkIcons.clearCache();
        if (pack) IconPack.clearCache();
    }

    @Override public void onConfigurationChanged(Configuration next) {
        boolean changed = last.densityDpi != next.densityDpi || last.uiMode != next.uiMode
                || !last.getLocales().equals(next.getLocales());
        last.setTo(next);
        if (changed) clear();
    }

    @Override public void onLowMemory() { clear(); }

    @Override public void onTrimMemory(int level) {
        // Merely launching another app (UI_HIDDEN) should keep the hot icons in memory.
        if (level >= TRIM_MEMORY_BACKGROUND ||
                (level >= TRIM_MEMORY_RUNNING_LOW && level < TRIM_MEMORY_UI_HIDDEN)) clear();
    }
}

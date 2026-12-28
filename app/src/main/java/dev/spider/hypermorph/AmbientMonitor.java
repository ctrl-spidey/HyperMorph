package dev.spider.hypermorph;

import android.content.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.Display;
import de.robv.android.xposed.*;

/** Receives early System UI hints even before the notification panel has attached. */
final class AmbientMonitor implements DisplayManager.DisplayListener {
    private final AmbientState state = new AmbientState();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Hook hook;
    private DisplayManager displays;
    private PowerManager power;
    private boolean active;
    private volatile int sleeps, wakes;
    private boolean amountHook, dozeHook, dreamHook;

    AmbientMonitor(Hook hook, ClassLoader loader) {
        this.hook = hook;
        Class<?> status = XposedHelpers.findClassIfExists(
            "com.android.systemui.statusbar.StatusBarStateControllerImpl", loader);
        dozeHook = listen(status, "setIsDozing", DOZE) || listen(status, "setDozing", DOZE);
        amountHook = listen(status, "setDozeAmountInternal", AMOUNT);
        Class<?> service = XposedHelpers.findClassIfExists("com.android.keyguard.doze.MiuiDozeService", loader);
        if (service == null) service = XposedHelpers.findClassIfExists("com.android.systemui.doze.DozeService", loader);
        // Only take ownership of a dream flag when the matching exit exists.
        dreamHook = listen(service, "onDreamingStopped", STOP) && listen(service, "onDreamingStarted", START);
    }

    private static final int DOZE=0, AMOUNT=1, START=2, STOP=3;
    private boolean listen(Class<?> type, String method, int signal) {
        if (type == null) return false;
        try {
            return !XposedBridge.hookAllMethods(type, method, new XC_MethodHook() {
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    Object arg = param.args.length == 0 ? null : param.args[0];
                    if (Looper.myLooper() == main.getLooper()) update(signal, arg);
                    else main.post(() -> update(signal, arg));
                }
            }).isEmpty();
        } catch (Throwable ignored) { return false; }
    }

    private void update(int signal, Object arg) {
        if (signal == AMOUNT && arg instanceof Float amount) {
            boolean before = state.fading;
            state.amount(amount);
            if (before == state.fading) return;
        } else if (signal == DOZE && arg instanceof Boolean value) {
            state.dozing = value;
        } else if (signal == START || signal == STOP) {
            state.dreaming = signal == START;
        } else return;
        if (power != null) sync(false);
    }

    void connect(Context app) {
        power = app.getSystemService(PowerManager.class);
        displays = app.getSystemService(DisplayManager.class);
        if (displays != null) {
            try { displays.registerDisplayListener(this, main); }
            catch (RuntimeException unavailable) { displays = null; }
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        app.registerReceiver(new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                String action = i.getAction();
                state.screenOff = Intent.ACTION_SCREEN_OFF.equals(action);
                sync(Intent.ACTION_USER_PRESENT.equals(action));
                // Some builds publish interactivity just after the screen-on broadcast.
                if (Intent.ACTION_SCREEN_ON.equals(action) && !state.interactive)
                    main.postDelayed(() -> sync(false), 250);
            }
        }, filter, Context.RECEIVER_NOT_EXPORTED);
        readDisplay();
        active = state.awake();
        if (state.fading) sync(false);
    }

    private void readDisplay() {
        state.interactive = power.isInteractive();
        Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        state.displayOn = display == null || display.getState() == Display.STATE_ON;
    }

    private final Runnable settle = () -> {
        readDisplay();
        state.settled();
        apply();
    };
    private void sync(boolean unlocked) {
        readDisplay();
        if (unlocked) state.unlocked();
        main.removeCallbacks(settle);
        if (state.fading && state.interactive && state.displayOn && !state.screenOff &&
                !state.dozing && !state.dreaming) main.postDelayed(settle, 1000);
        apply();
    }
    private void apply() {
        if (state.awake() == active) return;
        active = state.awake();
        if (active) wakes++; else sleeps++;
        hook.screenChanged(active);
    }
    boolean awake() { return active; }
    public void onDisplayChanged(int id) { if (id == Display.DEFAULT_DISPLAY) sync(false); }
    public void onDisplayAdded(int id) { onDisplayChanged(id); }
    public void onDisplayRemoved(int id) { onDisplayChanged(id); }

    String report() {
        return "display=" + (displays != null) + ", doze=" + dozeHook + ", amount=" + amountHook
            + ", dream=" + dreamHook + ", suspend/resume=" + sleeps + "/" + wakes;
    }
}

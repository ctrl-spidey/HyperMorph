package dev.spider.hypermorph.fx;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;
import dev.spider.hypermorph.fx.xp.XposedHelpers;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import static dev.spider.hypermorph.fx.GridEditor.prefs;

/**
 * HyperOS 4-style widget stack carousel attached to a single LauncherWidgetView / MaMlWidgetView.
 * - Full-card vertical swipe with logarithmic rubber-band resistance, drag scale (0.96x) and blur swap.
 * - Diagonal deck peek (2 trailing cards behind the active widget with subtle blur/alpha/scale).
 * - Minimal auto-fading pill page dots along the right edge.
 * - Supports both drag-and-drop same-size merging and a Miuix DayNight manager menu.
 */
final class WidgetPages implements Choreographer.FrameCallback {
    final WeakReference<View> anchor;
    final String key;
    final StackOrder order;
    private final Map<Long, WeakReference<View>> linked = new HashMap<>();
    private final List<Long> visible = new ArrayList<>();
    private WeakReference<ViewGroup> overlayParent = new WeakReference<>(null);
    private final View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
        public void onViewAttachedToWindow(View view) { refresh(); }
        public void onViewDetachedFromWindow(View view) { hide(); restoreMembers(); }
    };
    final Map<Long, Bitmap> thumbs = new HashMap<>();
    final int hostId;
    int index;
    boolean active;
    boolean dragging;
    boolean preStacking;

    private AppWidgetHost host;
    private WeakReference<AppWidgetHostView> current = new WeakReference<>(null);
    private DeckOverlay deckOverlay;
    private boolean deckMounted;

    // Spring animation state for swap/return & pre-stack explode pulse.
    private final float[] dySpr = {0f, 0f}, scaleSpr = {1f, 0f}, alphaSpr = {1f, 0f}, revealSpr = {0f, 0f};
    private float targetDy, targetScale = 1f, targetAlpha = 1f, targetReveal;
    private float blurDp;
    private int pendingStep;
    private boolean animating, swapCommit;
    private long lastNs, dotsVisibleUntil;
    private float lastDragDx, lastDragDy;
    private int lastBlur;
    private long displayed;
    private boolean transformApplied;
    private final Runnable fade = () -> { if (deckOverlay != null) deckOverlay.invalidateSelf(); };

    static int hostFor(long id) {
        return 0x48000000 | ((int) id & 0x00ffffff);
    }

    static void deleted(Context context, long id) {
        String key = "widget_" + id;
        for (GridEditor.Slot slot : new ArrayList<>(GridEditor.slots.values())) {
            WidgetPages group = slot.stack;
            if (group == null) continue;
            if (key.equals(slot.key)) {
                group.release();
                slot.stack = null;
            } else if (group.order.members.contains(~id)) group.remove(~id);
        }
        if (!prefs.contains(key)) return;
        AppWidgetHost owner = new AppWidgetHost(context, hostFor(id));
        StackOrder stored = load(key);
        for (long member : stored.members) {
            if (member > 0) {
                try { owner.deleteAppWidgetId((int)member); }
                catch (Throwable t) { Log.e("Widget cleanup", t); }
            }
        }
        clear(key, prefs.edit()).apply();
    }

    private static StackOrder load(String key) {
        return new StackOrder(prefs.getString(key+"_order", prefs.getString(key, "")),
            prefs.getInt(key+"_page", 0), prefs.getLong(key+"_top", Long.MIN_VALUE));
    }

    private static SharedPreferences.Editor clear(String key, SharedPreferences.Editor editor) {
        return editor.remove(key).remove(key+"_page").remove(key+"_order").remove(key+"_top");
    }

    WidgetPages(View v, String name) {
        anchor = new WeakReference<>(v);
        key = name;
        hostId = hostFor(Long.parseLong(name.substring(7)));
        order = load(key);
        for (long id : order.members) if (id >= 0) visible.add(id);
        index = Math.max(0, visible.indexOf(order.top));
        v.addOnAttachStateChangeListener(listener);
    }

    static boolean compatible(View from, View to) {
        Object a = from.getTag(), b = to.getTag();
        if (a == null || b == null || a == b || GridEditor.readLong(a,"id",-1) < 0 ||
                GridEditor.readLong(a,"id",-1) == GridEditor.readLong(b,"id",-1)) return false;
        return FreeGridMath.canStack(GridEditor.readInt(a,"spanX",0), GridEditor.readInt(a,"spanY",0),
                GridEditor.readInt(b,"spanX",0), GridEditor.readInt(b,"spanY",0));
    }

    boolean canLink(View source) {
        GridEditor.Slot slot = GridEditor.slots.get(source);
        View v = anchor.get();
        long id = GridEditor.readLong(source.getTag(),"id",-1);
        return v != null && id >= 0 && slot != null && !slot.folder && !slot.member
                && !prefs.contains(slot.key) && order.members.size() < FreeGridMath.STACK_LIMIT
                && !order.members.contains(~id) && compatible(source, v)
                && widgetContainer(v) != null && widgetContainer(source) != null;
    }

    void link(View source) {
        if (!canLink(source)) return;
        long id = ~GridEditor.readLong(source.getTag(),"id",-1);
        if (!order.add(id)) return;
        hide();
        captureThumb(id, widgetContainer(source));
        dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1450L;
        save();
        source.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    private View member(long id) {
        WeakReference<View> ref = linked.get(id);
        return ref == null ? null : ref.get();
    }

    View front() {
        View child = member(displayed);
        return child == null ? anchor.get() : child;
    }

    private static void setShown(View v, boolean show) {
        if (v == null || v.getVisibility() == View.GONE || (v.getVisibility() == View.VISIBLE) == show) return;
        v.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        try { XposedHelpers.callMethod(v, show ? "onVisible" : "onInvisible"); }
        catch (Throwable ignored) {}
    }

    private void restore(long id) {
        View child = member(id);
        linked.remove(id);
        if (child == null) return;
        GridEditor.Slot slot = GridEditor.slots.get(child);
        if (slot != null) slot.member = false;
        child.setTranslationX(0f);
        child.setTranslationY(0f);
        setShown(child, true);
    }

    private void restoreMembers() {
        if (linked.isEmpty()) return;
        for (long id : new ArrayList<>(linked.keySet())) restore(id);
        setShown(anchor.get(), true);
    }

    // Keep Home's original host objects and IDs. Membership is resolved after every
    // rebind, and missing members remain standalone until their page is ready.
    void resolve(ViewGroup page) {
        View v = anchor.get();
        if (v == null) return;
        visible.clear();
        for (long id : order.members) {
            if (id >= 0) { visible.add(id); continue; }
            View match = null;
            for (int i = 0; i < page.getChildCount(); i++) {
                View candidate = page.getChildAt(i);
                GridEditor.Slot slot = GridEditor.slots.get(candidate);
                if (slot == null || slot.folder || slot.member || candidate.getVisibility() == View.GONE
                        || prefs.contains(slot.key) || GridEditor.readLong(candidate.getTag(),"id",-1) != ~id) continue;
                if (compatible(candidate, v)) match = candidate;
                break;
            }
            if (member(id) != match) {
                if (active && displayed == id) hide();
                restore(id);
                if (match != null) linked.put(id, new WeakReference<>(match));
            }
            if (match != null) {
                GridEditor.slots.get(match).member = true;
                visible.add(id);
            }
        }
        index = visible.indexOf(order.top);
        if (index < 0) index = visible.indexOf(0L);
        if (active && displayed != visible.get(index)) hide();
    }

    int count() { return visible.size(); }

    void refresh() {
        View v = anchor.get();
        if (v != null && v.getParent() instanceof ViewGroup g) GridEditor.schedule(g);
    }

    void save() {
        SharedPreferences.Editor e = prefs.edit();
        if (order.members.size() == 1) clear(key, e);
        else e.putString(key, order.encode(true)).putString(key+"_order", order.encode(false))
            .putLong(key+"_top", order.top).remove(key+"_page");
        e.apply();
        refresh();
    }

    void release() {
        hide();
        restoreMembers();
        View v = anchor.get();
        if (v != null) v.removeOnAttachStateChangeListener(listener);
        thumbs.clear();
    }

    void hide() {
        stopAnim();
        dragging = preStacking = swapCommit = false;
        pendingStep = 0;
        View v = anchor.get();
        if (v != null) {
            v.removeCallbacks(fade);
            if (transformApplied) resetTransform(v);
        }
        AppWidgetHostView page = current.get();
        current.clear();
        if (page != null && page.getParent() instanceof ViewGroup group) {
            captureThumb(displayed, page);
            group.removeView(page);
            if (group.getChildCount() > 0) group.getChildAt(0).setVisibility(View.VISIBLE);
        }
        if (deckMounted && deckOverlay != null && overlayParent.get() != null)
            overlayParent.get().getOverlay().remove(deckOverlay);
        deckMounted = false;
        if (host != null) {
            try { host.stopListening(); } catch (Throwable ignored) {}
            host = null;
        }
        if (displayed < 0) setShown(v, true);
        active = false;
        displayed = 0;
    }

    void show(boolean show) {
        if (!show || count() < 2) {
            if (active || deckMounted) hide();
            return;
        }
        View v = anchor.get();
        if (v == null || !v.isAttachedToWindow() || !(v.getParent() instanceof ViewGroup parent)) return;
        if (deckOverlay == null) deckOverlay = new DeckOverlay();
        deckOverlay.setBounds(0, 0, parent.getWidth(), parent.getHeight());
        if (!deckMounted) {
            parent.getOverlay().add(deckOverlay);
            overlayParent = new WeakReference<>(parent);
            deckMounted = true;
        }
        deckOverlay.invalidateSelf();
        displayed = visible.get(index);
        for (long id : linked.keySet()) {
            View child = member(id);
            if (child == null) continue;
            if (id == displayed) {
                child.setTranslationX(v.getX() - child.getLeft());
                child.setTranslationY(v.getY() - child.getTop());
            }
            setShown(child, id == displayed);
        }
        if (!linked.isEmpty()) setShown(v, displayed >= 0);
        if (active) return;
        if (dotsVisibleUntil > android.os.SystemClock.uptimeMillis()) {
            v.removeCallbacks(fade);
            v.postDelayed(fade, Math.max(1, dotsVisibleUntil-android.os.SystemClock.uptimeMillis()-380L));
        }
        active = true;
        FrameLayout container = widgetContainer(v);
        if (container == null || container.getChildCount() == 0) { active = false; return; }
        if (!thumbs.containsKey(0L)) captureThumb(0L, container.getChildAt(0));
        if (displayed <= 0) return;
        try {
            int id = (int)displayed;
            AppWidgetProviderInfo provider = AppWidgetManager.getInstance(v.getContext()).getAppWidgetInfo(id);
            if (provider == null) { order.top = 0; hide(); save(); return; }
            host = new AppWidgetHost(v.getContext().getApplicationContext(), hostId);
            AppWidgetHostView page = host.createView(v.getContext(), id, provider);
            current = new WeakReference<>(page);
            host.startListening();
            container.addView(page, new FrameLayout.LayoutParams(-1, -1));
            container.getChildAt(0).setVisibility(View.INVISIBLE);
            page.post(() -> { if (current.get() == page) captureThumb(id, page); });
        } catch (Throwable t) {
            hide();
            order.top = 0;
            save();
            Log.e("Widget page", t);
        }
    }

    // --------------------------------------------------------- pre-stack hover pulse
    void enterPreStack() {
        View v = anchor.get();
        if (v == null || preStacking) return;
        preStacking = true;
        targetDy = 0f;
        targetScale = 1.055f;
        targetAlpha = 1f;
        targetReveal = 0.45f;
        blurDp = 0f;
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        startAnim();
    }

    void exitPreStack() {
        if (!preStacking) return;
        preStacking = false;
        targetDy = 0f;
        targetScale = 1f;
        targetAlpha = 1f;
        targetReveal = 0f;
        blurDp = 0f;
        startAnim();
    }

    void cancelDrag() {
        exitPreStack();
        if (!dragging && !swapCommit) return;
        dragging = false;
        swapCommit = false;
        pendingStep = 0;
        targetDy = 0f;
        targetScale = 1f;
        targetAlpha = 1f;
        targetReveal = 0f;
        blurDp = 0f;
        startAnim();
    }

    // --------------------------------------------------------- vertical carousel drag
    void beginDrag() {
        View v = anchor.get();
        if (v == null || count() < 2) return;
        dragging = true;
        swapCommit = false;
        stopAnim();
        lastDragDx = lastDragDy = 0f;
        pendingStep = 0;
        dySpr[1] = scaleSpr[1] = alphaSpr[1] = revealSpr[1] = 0f;
        dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
        if (deckOverlay != null) deckOverlay.invalidateSelf();
    }

    void dragBy(float rawDx, float rawDy) {
        View v = anchor.get();
        if (v == null || !dragging) return;
        lastDragDx = rawDx;
        lastDragDy = rawDy;
        float dp = v.getResources().getDisplayMetrics().density;
        float dragY = FreeGridMath.friction(rawDy, v.getHeight());
        float frac = Math.min(1f, Math.abs(rawDy) / Math.max(1f, v.getHeight() * 0.45f));
        float sc = 1f - (1f - FreeGridMath.DRAG_SCALE) * Math.min(1f, Math.abs(rawDy) / (90f * dp));
        dySpr[0] = dragY;
        scaleSpr[0] = sc;
        alphaSpr[0] = 1f - 0.14f * frac;
        revealSpr[0] = frac * 0.35f;
        blurDp = 0f;
        applyTransform(v);
        dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
        if (deckOverlay != null) deckOverlay.invalidateSelf();
    }

    void releaseDrag(float vyPxPerSec) {
        View v = anchor.get();
        if (v == null) return;
        dragging = false;
        float dp = v.getResources().getDisplayMetrics().density;
        if (FreeGridMath.flip(lastDragDx, lastDragDy, vyPxPerSec, v.getWidth(), v.getHeight(), dp)) {
            int dir = lastDragDy > 0f ? -1 : 1;
            swapCommit = true;
            pendingStep = dir;
            targetDy = (dir > 0 ? -1f : 1f) * v.getHeight() * FreeGridMath.SWAP_TRAVEL;
            targetScale = FreeGridMath.SWAP_SCALE;
            targetAlpha = 0f;
            targetReveal = 1f;
            blurDp = 10f;
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } else {
            swapCommit = false;
            pendingStep = 0;
            targetDy = 0f;
            targetScale = 1f;
            targetAlpha = 1f;
            targetReveal = 0f;
            blurDp = 0f;
        }
        startAnim();
    }

    void turn(int direction) {
        if (count() < 2) return;
        order.top = visible.get(Math.floorMod(index + direction, count()));
        hide();
        dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1450L;
        save();
        View v = anchor.get();
        if (v != null) v.postDelayed(fade, 1070L);
    }

    private void startAnim() {
        if (animating) return;
        animating = true;
        lastNs = 0L;
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void stopAnim() {
        if (!animating) return;
        animating = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    public void doFrame(long nowNs) {
        View v = anchor.get();
        if (v == null || !v.isAttachedToWindow()) { animating = false; return; }
        float dt = lastNs == 0L ? 1f / 60f : Math.min(1f / 20f, (nowNs - lastNs) / 1e9f);
        lastNs = nowNs;

        float resp = swapCommit ? FreeGridMath.SWAP_RESPONSE : FreeGridMath.RETURN_RESPONSE;
        float damp = swapCommit ? FreeGridMath.SWAP_DAMPING : FreeGridMath.RETURN_DAMPING;

        boolean rest = true;
        rest &= FreeGridMath.springStep(dySpr, targetDy, resp, damp, dt);
        rest &= FreeGridMath.springStep(scaleSpr, targetScale, resp, damp, dt);
        rest &= FreeGridMath.springStep(alphaSpr, targetAlpha, resp, damp, dt);
        rest &= FreeGridMath.springStep(revealSpr, targetReveal, resp, damp, dt);

        applyTransform(v);
        if (deckOverlay != null) deckOverlay.invalidateSelf();

        if (rest || (swapCommit && alphaSpr[0] < 0.035f)) {
            animating = false;
            if (swapCommit && pendingStep != 0) {
                int step = pendingStep;
                pendingStep = 0;
                swapCommit = false;
                resetTransform(v);
                turn(step);
                return;
            }
            if (!preStacking) resetTransform(v);
            if (android.os.SystemClock.uptimeMillis() < dotsVisibleUntil && deckOverlay != null) {
                v.postDelayed(fade, Math.max(1L, dotsVisibleUntil - android.os.SystemClock.uptimeMillis() - 380L));
            }
        } else {
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private void applyTransform(View v) {
        View content = widgetContainer(front());
        if (content == null) return;
        v = content;
        transformApplied = true;
        v.setTranslationY(dySpr[0]);
        v.setScaleX(scaleSpr[0]);
        v.setScaleY(scaleSpr[0]);
        v.setAlpha(Math.max(0f, Math.min(1f, alphaSpr[0])));
        if (Build.VERSION.SDK_INT >= 31) {
            float r = blurDp * Math.max(0f, Math.min(1f, 1f - alphaSpr[0]));
            int radius = Math.round(r);
            if (radius != lastBlur) {
                lastBlur = radius;
                v.setRenderEffect(radius > 0 ? RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) : null);
            }
        }
    }

    private void resetTransform(View v) {
        View content = widgetContainer(front());
        if (content != null) v = content;
        else return;
        transformApplied = false;
        lastBlur = 0;
        v.setTranslationY(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setAlpha(1f);
        if (Build.VERSION.SDK_INT >= 31) v.setRenderEffect(null);
        dySpr[0] = dySpr[1] = 0f;
        scaleSpr[0] = 1f; scaleSpr[1] = 0f;
        alphaSpr[0] = 1f; alphaSpr[1] = 0f;
        revealSpr[0] = revealSpr[1] = 0f;
        blurDp = 0f;
    }

    private void captureThumb(long pageIdx, View target) {
        if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return;
        try {
            int maxDim = 220;
            float scale = Math.min(1f, maxDim / (float) Math.max(target.getWidth(), target.getHeight()));
            int bw = Math.max(16, Math.round(target.getWidth() * scale));
            int bh = Math.max(16, Math.round(target.getHeight() * scale));
            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.scale(scale, scale);
            target.draw(c);
            thumbs.put(pageIdx, bmp);
        } catch (Throwable ignored) {}
    }

    static FrameLayout widgetContainer(View v) {
        try {
            Object raw = XposedHelpers.callMethod(v, "getWidgetContainer");
            return raw instanceof FrameLayout fl ? fl : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // --------------------------------------------------------- Miuix manager UI
    String label(Activity a, AppWidgetProviderInfo info) {
        if (info == null) return "Unavailable";
        String name = info.loadLabel(a.getPackageManager());
        return (name == null ? info.provider.getPackageName() : name);
    }

    private void remove(long id) {
        if (id == 0 || !order.members.contains(id)) return;
        View v = anchor.get();
        hide();
        if (id < 0) restore(id);
        else if (v != null) {
            try { new AppWidgetHost(v.getContext(), hostId).deleteAppWidgetId((int)id); }
            catch (Throwable t) { Log.e("Widget removal", t); refresh(); return; }
        }
        order.remove(id);
        thumbs.remove(id);
        save();
    }

    private String nativeLabel(Activity a, View v) {
        if (v == null) return "";
        Object tag = v.getTag();
        int id = GridEditor.readInt(tag, "appWidgetId", -1);
        if (id >= 0) {
            AppWidgetProviderInfo info = AppWidgetManager.getInstance(a).getAppWidgetInfo(id);
            if (info != null) return label(a, info);
        }
        try {
            Object title = XposedHelpers.callMethod(tag, "getTitle");
            if (title instanceof CharSequence t && t.length() > 0) return t.toString();
        } catch (Throwable ignored) {}
        return "Widget";
    }

    void menu(Activity a) {
        if (count() == 1) { pick(a); return; }
        AppWidgetManager manager = AppWidgetManager.getInstance(a);
        List<Long> pages = new ArrayList<>(visible);
        String[] titles = new String[pages.size()];
        Bitmap[] previews = new Bitmap[pages.size()];
        for (int i = 0; i < pages.size(); i++) {
            long id = pages.get(i);
            View nativeView = id == 0 ? anchor.get() : member(id);
            titles[i] = id > 0 ? label(a, manager.getAppWidgetInfo((int)id)) : nativeLabel(a, nativeView);
            if (id <= 0) {
                FrameLayout container = widgetContainer(nativeView);
                if (container != null && container.getChildCount() > 0) captureThumb(id, container.getChildAt(0));
            } else if (id == displayed) captureThumb(id, current.get());
            previews[i] = thumbs.get(id);
        }
        GridUi.stackExpandLayer(a, index, titles, pages.indexOf(0L), previews,
            selected -> {
                if (!order.members.contains(pages.get(selected))) return;
                hide();
                order.top = pages.get(selected);
                save();
            },
            (from, to) -> {
                order.move(order.members.indexOf(pages.get(from)), order.members.indexOf(pages.get(to)));
                save();
            },
            i -> remove(pages.get(i)),
            order.members.size() < FreeGridMath.STACK_LIMIT ? () -> pick(a) : null);
    }

    void pick(Activity a) {
        View v = anchor.get();
        if (v == null || order.members.size() >= FreeGridMath.STACK_LIMIT) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(a);
        ArrayList<AppWidgetProviderInfo> choices = new ArrayList<>();
        for (AppWidgetProviderInfo p : manager.getInstalledProviders()) {
            if ((p.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0) continue;
            if (p.configure != null && (p.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) == 0) continue;
            if (Math.min(p.minWidth, p.minResizeWidth) > v.getWidth() || Math.min(p.minHeight, p.minResizeHeight) > v.getHeight()) continue;
            choices.add(p);
        }
        choices.sort(Comparator.comparing(p -> label(a, p), String.CASE_INSENSITIVE_ORDER));
        if (choices.isEmpty()) {
            Toast.makeText(a, "No compatible widgets for this size", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[choices.size()];
        String[] subs = new String[choices.size()];
        for (int i = 0; i < choices.size(); i++) {
            names[i] = label(a, choices.get(i));
            if (i > 0 && names[i].equals(names[i-1])) {
                for (int k = i-1; k <= i; k++) {
                    AppWidgetProviderInfo provider = choices.get(k);
                    int x = provider.targetCellWidth, y = provider.targetCellHeight;
                    if (x > 0 && y > 0) subs[k] = x + " × " + y;
                    else {
                        float density = a.getResources().getDisplayMetrics().density;
                        subs[k] = Math.round(provider.minWidth / density) + " × " + Math.round(provider.minHeight / density);
                    }
                }
            }
        }
        GridUi.sheet(a, "Add widget", null, names, subs, -1, -1, i -> {
            if (!v.isAttachedToWindow() || order.members.size() >= FreeGridMath.STACK_LIMIT) return;
            AppWidgetHost owner = new AppWidgetHost(a, hostId);
            int id = -1;
            try {
                id = owner.allocateAppWidgetId();
                float dp = v.getResources().getDisplayMetrics().density;
                View box = widgetContainer(v);
                int w = Math.round((box != null ? box.getWidth() : v.getWidth()) / dp);
                int h = Math.round((box != null ? box.getHeight() : v.getHeight()) / dp);
                Bundle b = new Bundle();
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w);
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w);
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h);
                b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h);
                if (!manager.bindAppWidgetIdIfAllowed(id, choices.get(i).provider, b))
                    throw new IllegalStateException("Binding denied");
                hide();
                if (!order.add(id)) { owner.deleteAppWidgetId(id); refresh(); return; }
                dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
                save();
            } catch (Throwable t) {
                if (id != -1) try { owner.deleteAppWidgetId(id); } catch (Throwable ignored) {}
                Toast.makeText(a, "Could not add widget", Toast.LENGTH_SHORT).show();
                Log.e("Add widget", t);
            }
        });
    }

    /** Renders subtle diagonal peeking deck cards + auto-fading vertical pill dots. */
    private final class DeckOverlay extends Drawable {
        private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rc = new RectF();
        private final android.graphics.Path clip = new android.graphics.Path();
        private final float[] pose = new float[5];
        private float cachedRadius = -1f;

        DeckOverlay() {
            rim.setStyle(Paint.Style.STROKE);
        }

        @Override
        public void draw(Canvas c) {
            View v = anchor.get();
            if (v == null || count() < 2) return;
            float dp = v.getResources().getDisplayMetrics().density;
            boolean dark = (v.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            FrameLayout content = widgetContainer(v);
            if (content == null) return;
            float l = v.getX()+content.getLeft(), t = v.getY()+content.getTop(), w = content.getWidth(), h = content.getHeight();
            if (w <= 0 || h <= 0) return;
            if (cachedRadius < 0f) {
                cachedRadius = FolderHost.readEnforcedFolderRadius(v, 22f * dp);
            }
            float r = Math.min(cachedRadius, Math.min(w, h) * 0.28f);
            float spread = dragging ? 0.5f : 0f;

            // Draw trailing diagonal peek edges (far to near) with cached thumbnails matching system theme.
            int saved = c.save();
            // The page overlay draws last. Cut out the live widget's animated bounds.
            float insetW = w * (1f - scaleSpr[0]) * .5f;
            float insetH = h * (1f - scaleSpr[0]) * .5f;
            rc.set(l+insetW, t+insetH+dySpr[0], l+w-insetW, t+h-insetH+dySpr[0]);
            clip.reset();
            clip.addRoundRect(rc, r, r, android.graphics.Path.Direction.CW);
            if (alphaSpr[0] > 0.1f) c.clipOutPath(clip);
            int peek = Math.min(FreeGridMath.DECK_VISIBLE, count() - 1);
            for (int depth = peek; depth >= 1; depth--) {
                FreeGridMath.deckPose(depth, revealSpr[0], spread, pose);
                float dx = pose[0] * dp;
                float dy = pose[1] * dp;
                float sc = pose[2];
                float alpha = pose[3] * (0.78f + .22f*revealSpr[0]);
                float pw = w * sc;
                float ph = h * sc;
                float left = l + (w - pw) * 0.5f + dx;
                float top = t + (h - ph) * 0.5f + dy;
                rc.set(left, top, left + pw, top + ph);
                card.setColor(dark
                    ? Color.argb(Math.round(alpha * 130f), 34, 38, 46)
                    : Color.argb(Math.round(alpha * 135f), 245, 248, 255));
                c.drawRoundRect(rc, r, r, card);

                int nextIdx = Math.floorMod(index + (lastDragDy > 0 ? -depth : depth), count());
                Bitmap tb = thumbs.get(visible.get(nextIdx));
                if (tb != null && !tb.isRecycled()) {
                    int sv = c.save();
                    clip.reset();
                    clip.addRoundRect(rc, r, r, android.graphics.Path.Direction.CW);
                    c.clipPath(clip);
                    card.setAlpha(Math.round(alpha * (125f+130f*revealSpr[0])));
                    c.drawBitmap(tb, null, rc, card);
                    card.setAlpha(255);
                    c.restoreToCount(sv);
                }

                rim.setColor(dark
                    ? Color.argb(Math.round(alpha * 72f), 255, 255, 255)
                    : Color.argb(Math.round(alpha * 155f), 255, 255, 255));
                rim.setStrokeWidth(Math.max(1f, 0.75f * dp));
                c.drawRoundRect(rc, r, r, rim);
            }

            c.restoreToCount(saved);
            // Auto-fading minimal pill dots along the right inner edge of the widget.
            long rem = dotsVisibleUntil - android.os.SystemClock.uptimeMillis();
            boolean showDots = dragging || animating || rem > 0 || GridEditor.editing;
            if (showDots) {
                if (!dragging && !animating && !GridEditor.editing && rem > 0 && rem < 400L) v.postOnAnimation(fade);
                float fade = (dragging || animating || GridEditor.editing || rem > 400L) ? 1f : rem / 400f;
                int total = count();
                float dotR = 2.6f * dp;
                float gap = Math.min(7f * dp, Math.max(dp, (h - total*dotR*2f - 16f*dp) / Math.max(1,total-1)));
                float totalH = total * dotR * 2f + (total - 1) * gap;
                float pillX = l + w - 9f * dp;
                float startY = t + (h - totalH) * 0.5f + dotR;
                for (int i = 0; i < total; i++) {
                    boolean activeDot = i == index;
                    dot.setColor(activeDot
                        ? Color.argb(Math.round(235 * fade), 255, 255, 255)
                        : Color.argb(Math.round(115 * fade), 255, 255, 255));
                    float cy = startY + i * (dotR * 2f + gap);
                    c.drawCircle(pillX, cy, activeDot ? dotR * 1.18f : dotR, dot);
                }
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

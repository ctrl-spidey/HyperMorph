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
import java.util.Collections;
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
    final ArrayList<Integer> ids = new ArrayList<>();
    final Map<Integer, Bitmap> thumbs = new HashMap<>();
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
    private float lastDragDy;

    static int hostFor(long id) {
        return 0x48000000 | ((int) id & 0x00ffffff);
    }

    static void deleted(Context context, long id) {
        String key = "widget_" + id;
        if (!prefs.contains(key)) return;
        try {
            AppWidgetHost owner = new AppWidgetHost(context, hostFor(id));
            for (String part : prefs.getString(key, "").split(",")) {
                if (part.isEmpty()) continue;
                try { owner.deleteAppWidgetId(Integer.parseInt(part)); } catch (NumberFormatException ignored) {}
            }
            prefs.edit().remove(key).remove(key + "_page").apply();
        } catch (Throwable t) {
            Log.e("Widget cleanup", t);
        }
    }

    WidgetPages(View v, String name) {
        anchor = new WeakReference<>(v);
        key = name;
        hostId = hostFor(Long.parseLong(name.substring(7)));
        for (String value : prefs.getString(key, "").split(",")) {
            if (value.isEmpty()) continue;
            try { ids.add(Integer.parseInt(value)); } catch (NumberFormatException ignored) {}
        }
        index = Math.min(ids.size(), Math.max(0, prefs.getInt(key + "_page", 0)));
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View view) { refresh(); }
            public void onViewDetachedFromWindow(View view) { hide(); }
        });
    }

    int count() { return ids.size() + 1; }

    void refresh() {
        View v = anchor.get();
        if (v != null && v.getParent() instanceof ViewGroup g) GridEditor.schedule(g);
    }

    void save() {
        SharedPreferences.Editor e = prefs.edit();
        if (ids.isEmpty()) e.remove(key).remove(key + "_page");
        else e.putString(key, android.text.TextUtils.join(",", ids)).putInt(key + "_page", index);
        e.apply();
        refresh();
    }

    void hide() {
        active = false;
        dragging = false;
        stopAnim();
        AppWidgetHostView page = current.get();
        current.clear();
        if (page != null) {
            captureThumb(index, page);
            if (page.getParent() instanceof ViewGroup group) {
                group.removeView(page);
                if (group.getChildCount() > 0) group.getChildAt(0).setVisibility(View.VISIBLE);
            }
        }
        View v = anchor.get();
        if (v != null) {
            resetTransform(v);
            if (deckMounted && deckOverlay != null && v.getParent() instanceof ViewGroup parent) {
                parent.getOverlay().remove(deckOverlay);
                deckMounted = false;
            }
        }
        if (host != null) {
            try { host.stopListening(); } catch (Throwable ignored) {}
            host = null;
        }
    }

    void show(boolean visible) {
        if (!visible) { hide(); return; }
        View v = anchor.get();
        if (v == null || !v.isAttachedToWindow()) return;

        // Mount subtle diagonal deck peek behind the active card when stacked (>= 2 pages).
        if (count() > 1 && v.getParent() instanceof ViewGroup parent) {
            if (deckOverlay == null) deckOverlay = new DeckOverlay();
            deckOverlay.setBounds(0, 0, parent.getWidth(), parent.getHeight());
            if (!deckMounted) {
                parent.getOverlay().add(deckOverlay);
                deckMounted = true;
            }
            deckOverlay.invalidateSelf();
        } else if (deckMounted && deckOverlay != null && v.getParent() instanceof ViewGroup parent) {
            parent.getOverlay().remove(deckOverlay);
            deckMounted = false;
        }

        if (active) return;
        active = true;
        if (index == 0) {
            captureThumb(0, widgetContainer(v));
            return;
        }
        try {
            FrameLayout container = widgetContainer(v);
            if (container == null || container.getChildCount() == 0) { active = false; return; }
            captureThumb(0, container.getChildAt(0));
            int id = ids.get(index - 1);
            AppWidgetProviderInfo provider = AppWidgetManager.getInstance(v.getContext()).getAppWidgetInfo(id);
            if (provider == null) { index = 0; return; }
            host = new AppWidgetHost(v.getContext().getApplicationContext(), hostId);
            AppWidgetHostView page = host.createView(v.getContext(), id, provider);
            current = new WeakReference<>(page);
            host.startListening();
            container.addView(page, new FrameLayout.LayoutParams(-1, -1));
            container.getChildAt(0).setVisibility(View.INVISIBLE);
            page.post(() -> captureThumb(index, page));
        } catch (Throwable t) {
            hide();
            index = 0;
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
        if (!dragging) return;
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
        lastDragDy = 0f;
        dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
        if (deckOverlay != null) deckOverlay.invalidateSelf();
    }

    void dragBy(float rawDy) {
        View v = anchor.get();
        if (v == null || !dragging) return;
        lastDragDy = rawDy;
        float dp = v.getResources().getDisplayMetrics().density;
        float dragY = FreeGridMath.rubberDrag(rawDy, FreeGridMath.RADIUS_DP * dp);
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
        if (FreeGridMath.shouldCommit(lastDragDy, vyPxPerSec, v.getHeight(), dp)) {
            int dir = (Math.abs(lastDragDy) > 8f ? lastDragDy : vyPxPerSec) > 0f ? -1 : 1;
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
        hide();
        index = Math.floorMod(index + direction, count());
        dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
        save();
    }

    /** Clone/bind a dragged widget into this stack safely. Returns true if stacked. */
    boolean mergeFrom(Activity a, int sourceWidgetId, AppWidgetProviderInfo info) {
        View v = anchor.get();
        if (v == null || info == null) return false;
        if (sourceWidgetId >= 0 && ids.contains(sourceWidgetId)) return false;
        AppWidgetManager manager = AppWidgetManager.getInstance(a);
        AppWidgetHost owner = new AppWidgetHost(a, hostId);
        int newId = -1;
        try {
            newId = owner.allocateAppWidgetId();
            float dp = v.getResources().getDisplayMetrics().density;
            View box = widgetContainer(v);
            int bw = Math.round((box != null ? box.getWidth() : v.getWidth()) / dp);
            int bh = Math.round((box != null ? box.getHeight() : v.getHeight()) / dp);
            Bundle opts = new Bundle();
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, bw);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, bw);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, bh);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, bh);
            if (!manager.bindAppWidgetIdIfAllowed(newId, info.provider, opts)) {
                owner.deleteAppWidgetId(newId);
                Toast.makeText(a, "Use + to add this widget to stack", Toast.LENGTH_SHORT).show();
                return false;
            }
            hide();
            ids.add(newId);
            index = ids.size();
            dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 2000L;
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            save();
            return true;
        } catch (Throwable t) {
            if (newId != -1) try { owner.deleteAppWidgetId(newId); } catch (Throwable ignored) {}
            Log.e("Drag-to-stack merge", t);
            return false;
        }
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

        if (rest) {
            animating = false;
            if (swapCommit && pendingStep != 0) {
                int step = pendingStep;
                pendingStep = 0;
                swapCommit = false;
                resetTransform(v);
                turn(step);
                return;
            }
            resetTransform(v);
            if (android.os.SystemClock.uptimeMillis() < dotsVisibleUntil && deckOverlay != null) {
                v.postDelayed(() -> { if (deckOverlay != null) deckOverlay.invalidateSelf(); }, 1850L);
            }
        } else {
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private void applyTransform(View v) {
        v.setTranslationY(dySpr[0]);
        v.setScaleX(scaleSpr[0]);
        v.setScaleY(scaleSpr[0]);
        v.setAlpha(Math.max(0f, Math.min(1f, alphaSpr[0])));
        if (Build.VERSION.SDK_INT >= 31) {
            float r = blurDp * Math.max(0f, Math.min(1f, 1f - alphaSpr[0]));
            v.setRenderEffect(r >= 1f ? RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP) : null);
        }
    }

    private void resetTransform(View v) {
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

    private void captureThumb(int pageIdx, View target) {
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
            Bitmap old = thumbs.put(pageIdx, bmp);
            if (old != null && old != bmp && !old.isRecycled()) old.recycle();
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

    void menu(Activity a) {
        AppWidgetManager manager = AppWidgetManager.getInstance(a);
        int total = count();
        String[] titles = new String[total];
        String[] sizes = new String[total];
        Bitmap[] previews = new Bitmap[total];
        titles[0] = "Original widget";
        View v = anchor.get();
        sizes[0] = v == null ? "Home widget" : v.getWidth() + " × " + v.getHeight() + " px";
        previews[0] = thumbs.get(0);
        for (int i = 0; i < ids.size(); i++) {
            AppWidgetProviderInfo info = manager.getAppWidgetInfo(ids.get(i));
            titles[i + 1] = label(a, info);
            sizes[i + 1] = info == null ? "Removed" : info.minWidth + " × " + info.minHeight + " px";
            previews[i + 1] = thumbs.get(i + 1);
        }
        GridUi.stackExpandLayer(a, index, titles, sizes, previews,
            selected -> {
                hide();
                index = selected;
                dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
                save();
            },
            (pos, delta) -> {
                hide();
                int to = Math.max(0, Math.min(ids.size() - 1, pos + delta));
                Collections.swap(ids, pos, to);
                Bitmap bA = thumbs.remove(pos + 1);
                Bitmap bB = thumbs.remove(to + 1);
                if (bB != null) thumbs.put(pos + 1, bB);
                if (bA != null) thumbs.put(to + 1, bA);
                index = to + 1;
                dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
                save();
            },
            pos -> {
                hide();
                int id = ids.get(pos);
                try { new AppWidgetHost(a, hostId).deleteAppWidgetId(id); }
                catch (Throwable t) { Log.e("Widget removal", t); refresh(); return; }
                ids.remove(pos);
                int rmKey = pos + 1;
                thumbs.remove(rmKey);
                for (int k = rmKey + 1; k <= ids.size() + 1; k++) {
                    Bitmap moved = thumbs.remove(k);
                    if (moved != null) thumbs.put(k - 1, moved);
                }
                if (FreeGridMath.shouldDissolve(count())) {
                    index = 0;
                    Toast.makeText(a, "Stack dissolved to standalone widget", Toast.LENGTH_SHORT).show();
                } else {
                    index = Math.min(index, ids.size());
                }
                dotsVisibleUntil = android.os.SystemClock.uptimeMillis() + 1800L;
                save();
            },
            () -> pick(a),
            () -> {
                hide();
                AppWidgetHost owner = new AppWidgetHost(a, hostId);
                for (int id : ids) {
                    try { owner.deleteAppWidgetId(id); } catch (Throwable ignored) {}
                }
                ids.clear();
                thumbs.clear();
                index = 0;
                Toast.makeText(a, "Stack dissolved to standalone widget", Toast.LENGTH_SHORT).show();
                save();
            });
    }

    void pick(Activity a) {
        View v = anchor.get();
        if (v == null) return;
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
            subs[i] = choices.get(i).minWidth + " × " + choices.get(i).minHeight + " px";
        }
        GridUi.sheet(a, "Add widget", "Fits inside this slot", names, subs, -1, -1, i -> {
            if (!v.isAttachedToWindow()) return;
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
                ids.add(id);
                index = ids.size();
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
            float l = v.getLeft(), t = v.getTop(), w = v.getWidth(), h = v.getHeight();
            if (w <= 0 || h <= 0) return;
            if (cachedRadius < 0f) {
                cachedRadius = FolderHost.readEnforcedFolderRadius(v, 22f * dp);
            }
            float r = Math.min(cachedRadius, Math.min(w, h) * 0.28f);
            float spread = dragging ? 0.5f : 0f;

            // Draw trailing diagonal peek edges (far to near) with cached thumbnails matching system theme.
            int peek = Math.min(FreeGridMath.DECK_VISIBLE, count() - 1);
            for (int depth = peek; depth >= 1; depth--) {
                FreeGridMath.deckPose(depth, revealSpr[0], spread, pose);
                float dx = pose[0] * dp;
                float dy = pose[1] * dp;
                float sc = pose[2];
                float alpha = pose[3] * 0.78f;
                float pw = w * sc;
                float ph = h * sc;
                float left = l + (w - pw) * 0.5f + dx;
                float top = t + (h - ph) * 0.5f + dy;
                rc.set(left, top, left + pw, top + ph);
                card.setColor(dark
                    ? Color.argb(Math.round(alpha * 130f), 34, 38, 46)
                    : Color.argb(Math.round(alpha * 135f), 245, 248, 255));
                c.drawRoundRect(rc, r, r, card);

                int nextIdx = Math.floorMod(index + depth, count());
                Bitmap tb = thumbs.get(nextIdx);
                if (tb != null && !tb.isRecycled()) {
                    int sv = c.save();
                    clip.reset();
                    clip.addRoundRect(rc, r, r, android.graphics.Path.Direction.CW);
                    c.clipPath(clip);
                    card.setAlpha(Math.round(alpha * 125f));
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

            // Auto-fading minimal pill dots along the right inner edge of the widget.
            long rem = dotsVisibleUntil - android.os.SystemClock.uptimeMillis();
            boolean showDots = dragging || animating || rem > 0 || GridEditor.editing;
            if (showDots) {
                float fade = (dragging || animating || GridEditor.editing || rem > 400L) ? 1f : rem / 400f;
                int total = count();
                float dotR = 2.6f * dp;
                float gap = 7f * dp;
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

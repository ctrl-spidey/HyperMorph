package dev.spider.hypermorph.fx;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Toast;
import dev.spider.hypermorph.fx.xp.XC_MethodHook;
import dev.spider.hypermorph.fx.xp.XposedBridge;
import dev.spider.hypermorph.fx.xp.XposedHelpers;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Unified HyperOS 4-style Freestyle Folder & Widget Stack controller for com.miui.home.
 * - Keeps Xiaomi's CellLayout / launcher.db in full control of original items.
 * - Supports live corner-handle folder resizing with hysteresis, ghost outline, spring container,
 *   flying icon reflow, and direct-tap app launch for 2x1..3x3 cards.
 * - Supports full-card vertical widget stack swiping, diagonal deck peek, Miuix stack manager,
 *   and drag-and-drop same-size widget merging with a glowing merge halo.
 */
final class GridEditor {
    static SharedPreferences prefs;
    static boolean folders, widgets, editing;
    static final String BASE = "com.miui.home.launcher.";
    static final WeakHashMap<ViewGroup, Boolean> pages = new WeakHashMap<>();
    static final WeakHashMap<View, Slot> slots = new WeakHashMap<>();
    static final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    static final Runnable finish = () -> edit(false);

    // Active touch / gesture state.
    private static View pressed;
    private static Slot pressedSlot;
    private static int gestureMode; // 0=none, 1=folderHandle, 2=folderCard, 3=widgetBadge, 4=widgetSwipeArm, 5=widgetSwiping
    private static float downX, downY;
    private static VelocityTracker vt;
    private static boolean hasStacks;

    // Drag-to-stack visual state.
    private static View mergeTarget;
    private static ViewGroup mergePage;
    private static MergeHalo mergeHalo;
    private static final WeakHashMap<View, Boolean> shiftedViews = new WeakHashMap<>();
    private static final android.view.animation.PathInterpolator REFLOW_EASE =
        new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Rect tmpHit = new Rect();
    private static final int[] tmpLoc = new int[2];

    static void install(Context context, ClassLoader cl, boolean f, boolean w) {
        prefs = context.getSharedPreferences("hypermorph_grid", 0);
        folders = f;
        widgets = w;
        Class<?> cell = XposedHelpers.findClass(BASE + "CellLayout", cl);
        Class<?> launcher = XposedHelpers.findClass(BASE + "Launcher", cl);

        XC_MethodHook layout = new XC_MethodHook() {
            protected void afterHookedMethod(MethodHookParam p) {
                ViewGroup g = (ViewGroup) p.thisObject;
                if (!pages.containsKey(g)) pages.put(g, false);
                schedule(g);
            }
        };
        if (XposedBridge.hookAllMethods(cell, "onLayout", layout).isEmpty()) {
            throw new IllegalStateException("CellLayout");
        }
        XposedBridge.hookAllMethods(cell, "setEditMode", layout);

        if (XposedBridge.hookAllMethods(launcher, "dispatchTouchEvent", new XC_MethodHook() {
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (touch((Activity) p.thisObject, (MotionEvent) p.args[0])) p.setResult(true);
                } catch (Throwable t) {
                    clearTouch();
                    Log.e("Grid touch", t);
                }
            }
        }).isEmpty()) {
            throw new IllegalStateException("Launcher touch");
        }

        if (w) {
            installDragToStack(cell);
            try {
                XposedBridge.hookAllMethods(XposedHelpers.findClass(BASE + "LauncherModel", cl),
                    "deleteItemFromDatabase", new XC_MethodHook() {
                        protected void afterHookedMethod(MethodHookParam p) {
                            if (p.getThrowable() != null || p.args.length != 2 || p.args[1] == null) return;
                            try {
                                long id = ((Number) XposedHelpers.getObjectField(p.args[1], "id")).longValue();
                                if (id >= 0) handler.post(() -> WidgetPages.deleted(context, id));
                            } catch (Throwable t) {
                                Log.e("Grid cleanup", t);
                            }
                        }
                    });
            } catch (Throwable t) {
                Log.e("Grid cleanup unavailable", t);
            }
        }

        context.registerReceiver(new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) { edit(true); }
        }, new IntentFilter("dev.spider.hypermorph.EDIT_GRID"),
            "dev.spider.hypermorph.CONFIGURE", null, Context.RECEIVER_EXPORTED);

        // HyperOS 4 lifecycle safety: cancel any active resize/stack drag when screen turns off.
        context.registerReceiver(new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) { cancelAllDrags(); }
        }, new IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED);

        Log.i("Grid editor v3 (HyperOS 4 reflow + preStack) folders=" + f + " stacks=" + w);
    }

    private static void installDragToStack(Class<?> cell) {
        try {
            XposedBridge.hookAllMethods(cell, "onDragOver", new XC_MethodHook() {
                protected void afterHookedMethod(MethodHookParam p) {
                    if (!widgets || p.args.length == 0 || p.args[0] == null) return;
                    ViewGroup page = (ViewGroup) p.thisObject;
                    Object dragObj = p.args[0];
                    View candidate = findMergeTarget(page, dragObj);
                    if (candidate != mergeTarget) {
                        clearMergeHalo();
                        if (candidate != null) {
                            mergeTarget = candidate;
                            mergePage = page;
                            Slot tSlot = slots.get(candidate);
                            boolean sceneB = tSlot != null && tSlot.stack != null && tSlot.stack.count() > 1;
                            if (tSlot != null) {
                                if (tSlot.stack == null) tSlot.stack = new WidgetPages(candidate, tSlot.key);
                                tSlot.stack.enterPreStack();
                            }
                            if (mergeHalo == null) mergeHalo = new MergeHalo();
                            mergeHalo.target = candidate;
                            mergeHalo.label = sceneB ? "Release to add to stack" : "Release to stack";
                            mergeHalo.setBounds(0, 0, page.getWidth(), page.getHeight());
                            page.getOverlay().add(mergeHalo);
                        }
                    } else if (mergeHalo != null) {
                        mergeHalo.invalidateSelf();
                    }
                }
            });
            XposedBridge.hookAllMethods(cell, "onDragExit", new XC_MethodHook() {
                protected void afterHookedMethod(MethodHookParam p) { clearMergeHalo(); }
            });
            XposedBridge.hookAllMethods(cell, "onDrop", new XC_MethodHook() {
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (!widgets || p.args.length == 0 || p.args[0] == null) return;
                    ViewGroup page = (ViewGroup) p.thisObject;
                    Object dragObj = p.args[0];
                    View target = findMergeTarget(page, dragObj);
                    clearMergeHalo();
                    if (target == null) return;
                    Slot s = slots.get(target);
                    Activity act = page.getContext() instanceof Activity a ? a : null;
                    if (s == null || s.folder || act == null) return;
                    Object info = readDragInfo(dragObj);
                    if (info == null) return;
                    int srcWidgetId = readInt(info, "appWidgetId", -1);
                    if (srcWidgetId < 0) return;
                    AppWidgetProviderInfo prov = AppWidgetManager.getInstance(act).getAppWidgetInfo(srcWidgetId);
                    if (prov == null) return;
                    if (s.stack == null) s.stack = new WidgetPages(target, s.key);
                    if (s.stack.mergeFrom(act, srcWidgetId, prov)) {
                        p.setResult(true);
                    }
                }
            });
        } catch (Throwable t) {
            Log.e("Drag-to-stack unavailable", t);
        }
    }

    private static View findMergeTarget(ViewGroup page, Object dragObj) {
        Object info = readDragInfo(dragObj);
        if (info == null) return null;
        String cls = info.getClass().getSimpleName();
        if (!cls.contains("Widget")) return null;
        int srcSx = readInt(info, "spanX", 0), srcSy = readInt(info, "spanY", 0);
        long srcId = readLong(info, "id", -1L);
        int dx = readInt(dragObj, "x", -1), dy = readInt(dragObj, "y", -1);
        if (dx < 0 || dy < 0) return null;

        for (int i = 0; i < page.getChildCount(); i++) {
            View child = page.getChildAt(i);
            Slot s = slots.get(child);
            if (s == null || s.folder || !child.isShown()) continue;
            Object tInfo = child.getTag();
            if (tInfo == null || readLong(tInfo, "id", -2L) == srcId) continue;
            if (dx < child.getLeft() || dx > child.getRight() || dy < child.getTop() || dy > child.getBottom()) continue;
            int dstSx = readInt(tInfo, "spanX", 0), dstSy = readInt(tInfo, "spanY", 0);
            if (FreeGridMath.canStack(srcSx, srcSy, dstSx, dstSy)) return child;
            if (srcSx <= 0 || dstSx <= 0) {
                Object dv = null;
                try { dv = XposedHelpers.callMethod(dragObj, "getDragView"); } catch (Throwable ignored) {}
                if (dv instanceof View v && FreeGridMath.samePixelSize(v.getWidth(), v.getHeight(), child.getWidth(), child.getHeight())
                    && child.getWidth() > FolderHost.cellMetric(page, "mCellWidth", 0f) * 1.25f) {
                    return child;
                }
            }
        }
        return null;
    }

    private static void clearMergeHalo() {
        if (mergeTarget != null) {
            Slot tSlot = slots.get(mergeTarget);
            if (tSlot != null && tSlot.stack != null) tSlot.stack.exitPreStack();
        }
        if (mergeHalo != null && mergePage != null) {
            mergePage.getOverlay().remove(mergeHalo);
        }
        mergeTarget = null;
        mergePage = null;
    }

    private static void cancelAllDrags() {
        clearMergeHalo();
        clearTouch();
        for (Slot s : slots.values()) {
            if (s == null) continue;
            if (s.host != null) s.host.cancelDrag();
            if (s.stack != null) s.stack.cancelDrag();
        }
        for (ViewGroup page : new ArrayList<>(pages.keySet())) {
            if (page != null) schedule(page);
        }
    }

    private static Object readDragInfo(Object dragObj) {
        try { return XposedHelpers.callMethod(dragObj, "getDragInfo"); } catch (Throwable ignored) { return null; }
    }

    private static int readInt(Object o, String name, int def) {
        try { return XposedHelpers.getIntField(o, name); } catch (Throwable ignored) { return def; }
    }

    private static long readLong(Object o, String name, long def) {
        try {
            Object v = XposedHelpers.getObjectField(o, name);
            return v instanceof Number n ? n.longValue() : def;
        } catch (Throwable ignored) { return def; }
    }

    static void schedule(ViewGroup g) {
        if (Boolean.TRUE.equals(pages.get(g))) return;
        pages.put(g, true);
        g.post(() -> {
            pages.put(g, false);
            if (!g.isAttachedToWindow()) return;
            try { refresh(g); } catch (Throwable t) { Log.e("Grid refresh", t); }
        });
    }

    static void edit(boolean value) {
        editing = value;
        clearTouch();
        handler.removeCallbacks(finish);
        if (value) handler.postDelayed(finish, 60000);
        for (ViewGroup page : new ArrayList<>(pages.keySet())) {
            if (page != null) schedule(page);
        }
    }

    static final class Slot {
        String key;
        boolean folder;
        Badge badge;
        FolderHost host;
        WidgetPages stack;
        Slot(String k, boolean f) { key = k; folder = f; }
    }

    static void refresh(ViewGroup page) {
        boolean nativeEdit = false;
        try { nativeEdit = Boolean.TRUE.equals(XposedHelpers.callMethod(page, "isInEditMode")); }
        catch (Throwable ignored) {}
        boolean inEdit = editing || nativeEdit;

        boolean anyStack = false;
        ArrayList<View> items = new ArrayList<>();
        for (int i = 0; i < page.getChildCount(); i++) {
            View v = page.getChildAt(i);
            if (v.getWidth() == 0 || v.getVisibility() == View.GONE) continue;
            String n = v.getClass().getName();
            boolean folder = n.startsWith(BASE + "folder.FolderIcon");
            boolean isWidget = n.equals(BASE + "maml.MaMlWidgetView") || n.equals(BASE + "LauncherWidgetView");
            if (folder ? !folders : (!widgets || !isWidget)) continue;
            Object info = v.getTag();
            if (info == null) continue;
            long id = readLong(info, "id", -1L);
            if (id < 0) continue;
            String key = (folder ? "folder_" : "widget_") + id;
            Slot s = slots.get(v);
            if (s == null || !key.equals(s.key)) {
                if (s != null) {
                    if (s.badge != null) v.getOverlay().remove(s.badge);
                    if (s.host != null) s.host.release();
                    if (s.stack != null) s.stack.hide();
                }
                slots.put(v, new Slot(key, folder));
            }
            items.add(v);
        }

        int cols = Math.max(1, readInt(page, "mHCells", 6));
        int rows = Math.max(1, readInt(page, "mVCells", 4));
        ArrayList<View> pageChildren = new ArrayList<>();
        int[][] itemBounds = collectItemBounds(page, pageChildren);
        // Reset non-persistent neighbor shifts first so reflow recalculates cleanly each layout.
        for (View ch : pageChildren) {
            if (Boolean.TRUE.equals(shiftedViews.remove(ch))) {
                ch.animate().translationX(0f).translationY(0f).setDuration(220).setInterpolator(REFLOW_EASE).start();
            }
        }
        float cellW = FolderHost.cellMetric(page, "mCellWidth", 0f);
        float cellH = FolderHost.cellMetric(page, "mCellHeight", 0f);
        float gapX = FolderHost.cellMetric(page, "mWidthGap", 0f);
        float gapY = FolderHost.cellMetric(page, "mHeightGap", 0f);

        for (View v : items) {
            Slot s = slots.get(v);
            if (s.folder) {
                int requested = prefs.getInt(s.key, FreeGridMath.SIZE_1X1);
                int selfIdx = pageChildren.indexOf(v);
                int cx = selfIdx >= 0 ? itemBounds[selfIdx][0] : 0;
                int cy = selfIdx >= 0 ? itemBounds[selfIdx][1] : 0;
                int resolved = requested;
                int[][] reflow = null;
                if (requested > FreeGridMath.SIZE_1X1 && selfIdx >= 0) {
                    reflow = FreeGridMath.computeReflow(cx, cy, FreeGridMath.spanX(requested), FreeGridMath.spanY(requested),
                        cols, rows, itemBounds, selfIdx);
                    if (reflow == null) resolved = FreeGridMath.SIZE_1X1;
                }
                if (s.host == null) s.host = new FolderHost(v, page, s.key);
                s.host.syncVisuals(resolved, inEdit);
                if (reflow != null && cellW > 0f && cellH > 0f) {
                    applyNeighborReflow(pageChildren, itemBounds, reflow, selfIdx, cellW + gapX, cellH + gapY, false);
                }
                // Show corner handle badge only for 1x1 / compact folders (freestyle draws its own corner handle).
                boolean showHandleBadge = inEdit && !s.host.isActiveOverlay();
                updateBadge(v, s, showHandleBadge, "↘");
            } else {
                if (s.stack == null && prefs.contains(s.key)) s.stack = new WidgetPages(v, s.key);
                if (s.stack != null) {
                    s.stack.show(!inEdit || s.stack.count() > 1);
                    if (s.stack.count() > 1) anyStack = true;
                }
                updateBadge(v, s, inEdit, "+");
            }
        }
        hasStacks = anyStack || hasStacks;
    }

    private static void updateBadge(View v, Slot s, boolean show, String label) {
        if (show) {
            if (s.badge == null) {
                s.badge = new Badge();
                v.getOverlay().add(s.badge);
            }
            s.badge.label = label;
            s.badge.host = v;
            if (s.folder) {
                FolderHost.readNativeIconRect(v, s.badge.anchorRect);
                s.badge.cornerRadius = Math.max(GridUi.dpf(v.getContext(), 14f),
                    Math.min(s.badge.anchorRect.width() * 0.27f, GridUi.dpf(v.getContext(), 22f)));
            } else {
                s.badge.anchorRect.set(0, 0, v.getWidth(), v.getHeight());
                s.badge.cornerRadius = FolderHost.readEnforcedFolderRadius(v, GridUi.dpf(v.getContext(), 20f));
            }
            s.badge.setBounds(0, 0, v.getWidth(), v.getHeight());
            s.badge.invalidateSelf();
        } else if (s.badge != null) {
            v.getOverlay().remove(s.badge);
            s.badge = null;
        }
    }

    private static int[][] collectItemBounds(ViewGroup page, ArrayList<View> views) {
        views.clear();
        ArrayList<int[]> rows = new ArrayList<>();
        for (int i = 0; i < page.getChildCount(); i++) {
            View child = page.getChildAt(i);
            if (child.getVisibility() == View.GONE || child.getWidth() == 0) continue;
            Object info = child.getTag();
            if (info == null) continue;
            int cx = readInt(info, "cellX", -1), cy = readInt(info, "cellY", -1);
            if (cx < 0 || cy < 0) continue;
            int sx = Math.max(1, readInt(info, "spanX", 1)), sy = Math.max(1, readInt(info, "spanY", 1));
            views.add(child);
            rows.add(new int[]{cx, cy, sx, sy});
        }
        return rows.toArray(new int[0][]);
    }

    private static void applyNeighborReflow(ArrayList<View> views, int[][] orig, int[][] target,
                                            int selfIdx, float stepX, float stepY, boolean animate) {
        for (int i = 0; i < views.size(); i++) {
            if (i == selfIdx) continue;
            View ch = views.get(i);
            float tx = (target[i][0] - orig[i][0]) * stepX;
            float ty = (target[i][1] - orig[i][1]) * stepY;
            if (tx != 0f || ty != 0f) {
                shiftedViews.put(ch, Boolean.TRUE);
                if (animate) ch.animate().translationX(tx).translationY(ty).setDuration(240).setInterpolator(REFLOW_EASE).start();
                else { ch.setTranslationX(tx); ch.setTranslationY(ty); }
            } else if (Boolean.TRUE.equals(shiftedViews.remove(ch))) {
                if (animate) ch.animate().translationX(0f).translationY(0f).setDuration(200).setInterpolator(REFLOW_EASE).start();
                else { ch.setTranslationX(0f); ch.setTranslationY(0f); }
            }
        }
    }

    private static void clearTouch() {
        pressed = null;
        pressedSlot = null;
        gestureMode = 0;
        if (vt != null) { vt.recycle(); vt = null; }
    }

    static boolean touch(Activity a, MotionEvent e) {
        int action = e.getActionMasked();
        float rx = e.getRawX(), ry = e.getRawY();

        if (action == MotionEvent.ACTION_DOWN) {
            clearTouch();
            downX = rx;
            downY = ry;

            for (Map.Entry<View, Slot> entry : slots.entrySet()) {
                View v = entry.getKey();
                Slot s = entry.getValue();
                if (v == null || !v.isShown() || v.getRootView() != a.getWindow().getDecorView()) continue;
                if (!(v.getParent() instanceof ViewGroup page)) continue;
                page.getLocationOnScreen(tmpLoc);
                float px = rx - tmpLoc[0], py = ry - tmpLoc[1];

                if (s.folder) {
                    boolean inEdit = editing || isNativeEdit(page);
                    if (inEdit && s.host != null && s.host.containsHandle(px, py, GridUi.dpf(a, 24f))) {
                        pressed = v; pressedSlot = s; gestureMode = 1;
                        return true;
                    }
                    if (!inEdit && s.host != null && s.host.isActiveOverlay() && s.host.containsCard(px, py)) {
                        pressed = v; pressedSlot = s; gestureMode = 2;
                        s.host.setPressedSlot(px, py);
                        return true;
                    }
                } else {
                    boolean inEdit = editing || isNativeEdit(page);
                    if (inEdit && v.getGlobalVisibleRect(tmpHit)) {
                        float r = GridUi.dpf(a, 26f);
                        if (rx >= tmpHit.right - r && rx <= tmpHit.right + r * 0.4f
                            && ry >= tmpHit.bottom - r && ry <= tmpHit.bottom + r * 0.4f) {
                            pressed = v; pressedSlot = s; gestureMode = 3;
                            return true;
                        }
                    }
                    if (!inEdit && s.stack != null && s.stack.count() > 1 && v.getGlobalVisibleRect(tmpHit)
                        && tmpHit.contains((int) rx, (int) ry)) {
                        pressed = v; pressedSlot = s; gestureMode = 4;
                        vt = VelocityTracker.obtain();
                        vt.addMovement(e);
                        return false; // let taps/clicks pass through unless vertical swipe takes over
                    }
                }
            }
            if (editing) {
                handler.removeCallbacks(finish);
                handler.postDelayed(finish, 20000);
            }
            return false;
        }

        if (pressed == null || pressedSlot == null) return false;
        View v = pressed;
        Slot s = pressedSlot;
        if (!(v.getParent() instanceof ViewGroup page)) { clearTouch(); return false; }
        page.getLocationOnScreen(tmpLoc);
        float px = rx - tmpLoc[0], py = ry - tmpLoc[1];
        float dx = rx - downX, dy = ry - downY;
        float slop = ViewConfiguration.get(a).getScaledTouchSlop();

        if (gestureMode == 1 && s.host != null) {
            if (action == MotionEvent.ACTION_MOVE) {
                if (!s.host.dragging && Math.hypot(dx, dy) > slop) {
                    s.host.beginDrag();
                }
                if (s.host.dragging) {
                    int cols = Math.max(1, readInt(page, "mHCells", 6));
                    int rows = Math.max(1, readInt(page, "mVCells", 4));
                    float cellW = FolderHost.cellMetric(page, "mCellWidth", v.getWidth());
                    float cellH = FolderHost.cellMetric(page, "mCellHeight", v.getHeight());
                    float gapX = FolderHost.cellMetric(page, "mWidthGap", 0f);
                    float gapY = FolderHost.cellMetric(page, "mHeightGap", 0f);
                    float anchorL = s.host.mounted ? s.host.anchorLeft() : v.getLeft();
                    float anchorT = s.host.mounted ? s.host.anchorTop() : v.getTop();
                    float rawSx = Math.max(0.8f, (px - anchorL + gapX) / Math.max(1f, cellW + gapX));
                    float rawSy = Math.max(0.8f, (py - anchorT + gapY) / Math.max(1f, cellH + gapY));
                    ArrayList<View> pageViews = new ArrayList<>();
                    int[][] bounds = collectItemBounds(page, pageViews);
                    int selfIdx = pageViews.indexOf(v);
                    int cx = selfIdx >= 0 ? bounds[selfIdx][0] : 0;
                    int cy = selfIdx >= 0 ? bounds[selfIdx][1] : 0;
                    int curS = s.host.previewSize >= 0 ? s.host.previewSize : s.host.size;
                    int snapped = FreeGridMath.snapSizeReflow(rawSx, rawSy, curS, cx, cy, cols, rows, bounds, selfIdx);
                    s.host.updateDrag(snapped, rawSx, rawSy);
                    if (selfIdx >= 0) {
                        int[][] previewReflow = snapped <= FreeGridMath.SIZE_1X1 ? null
                            : FreeGridMath.computeReflow(cx, cy, FreeGridMath.spanX(snapped), FreeGridMath.spanY(snapped),
                                cols, rows, bounds, selfIdx);
                        if (previewReflow != null) {
                            applyNeighborReflow(pageViews, bounds, previewReflow, selfIdx, cellW + gapX, cellH + gapY, true);
                        } else {
                            for (int i = 0; i < pageViews.size(); i++) {
                                View ch = pageViews.get(i);
                                if (i != selfIdx && Boolean.TRUE.equals(shiftedViews.remove(ch))) {
                                    ch.animate().translationX(0f).translationY(0f).setDuration(200).setInterpolator(REFLOW_EASE).start();
                                }
                            }
                        }
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                boolean wasDrag = s.host.dragging;
                if (action == MotionEvent.ACTION_CANCEL) {
                    s.host.cancelDrag();
                    schedule(page);
                } else if (wasDrag) {
                    int chosen = s.host.endDrag();
                    saveFolderSize(s.key, chosen);
                    schedule(page);
                } else {
                    openFolderPicker(a, v, s, page);
                }
                clearTouch();
                return true;
            }
            return true;
        }

        if (gestureMode == 2 && s.host != null) {
            if (action == MotionEvent.ACTION_MOVE && Math.hypot(dx, dy) > slop) {
                s.host.setPressedSlot(-999f, -999f);
            }
            if (action == MotionEvent.ACTION_UP && Math.hypot(dx, dy) <= slop * 1.4f) {
                boolean handled = s.host.handleTap(px, py);
                clearTouch();
                return handled;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                s.host.setPressedSlot(-999f, -999f);
                clearTouch();
            }
            return true;
        }

        if (gestureMode == 3) {
            if (action == MotionEvent.ACTION_UP) {
                if (s.stack == null) s.stack = new WidgetPages(v, s.key);
                s.stack.menu(a);
                clearTouch();
            } else if (action == MotionEvent.ACTION_CANCEL) {
                clearTouch();
            }
            return true;
        }

        if ((gestureMode == 4 || gestureMode == 5) && s.stack != null) {
            if (vt != null) vt.addMovement(e);
            if (action == MotionEvent.ACTION_MOVE) {
                if (gestureMode == 4) {
                    if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                        gestureMode = 5;
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        s.stack.beginDrag();
                        s.stack.dragBy(dy);
                        return true;
                    }
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        clearTouch();
                        return false;
                    }
                    return false;
                }
                s.stack.dragBy(dy);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (gestureMode == 5) {
                    float vy = 0f;
                    if (action == MotionEvent.ACTION_UP && vt != null) {
                        vt.computeCurrentVelocity(1000);
                        vy = vt.getYVelocity();
                    }
                    s.stack.releaseDrag(vy);
                    clearTouch();
                    return true;
                }
                clearTouch();
                return false;
            }
        }
        return false;
    }

    private static boolean isNativeEdit(ViewGroup page) {
        try { return Boolean.TRUE.equals(XposedHelpers.callMethod(page, "isInEditMode")); }
        catch (Throwable ignored) { return false; }
    }

    private static void saveFolderSize(String key, int size) {
        if (size == FreeGridMath.SIZE_1X1) prefs.edit().remove(key).apply();
        else prefs.edit().putInt(key, size).apply();
    }

    private static void openFolderPicker(Activity a, View v, Slot s, ViewGroup page) {
        int cols = Math.max(1, readInt(page, "mHCells", 6));
        int rows = Math.max(1, readInt(page, "mVCells", 4));
        ArrayList<View> pageViews = new ArrayList<>();
        int[][] bounds = collectItemBounds(page, pageViews);
        int selfIdx = pageViews.indexOf(v);
        int cx = selfIdx >= 0 ? bounds[selfIdx][0] : 0;
        int cy = selfIdx >= 0 ? bounds[selfIdx][1] : 0;

        int current = prefs.getInt(s.key, FreeGridMath.SIZE_1X1);
        String[] subs = new String[FreeGridMath.SIZE_COUNT];
        for (int i = 0; i < FreeGridMath.SIZE_COUNT; i++) {
            boolean fits = i <= FreeGridMath.SIZE_1X1 || selfIdx < 0
                || FreeGridMath.computeReflow(cx, cy, FreeGridMath.spanX(i), FreeGridMath.spanY(i),
                    cols, rows, bounds, selfIdx) != null;
            subs[i] = fits ? FreeGridMath.capacity(i) + (i == FreeGridMath.SIZE_1X1 ? " preview" : " direct-tap icons · auto-reflow")
                : "Page full for this size";
        }
        GridUi.sheet(a, "Folder size", "Drag the corner handle to resize live",
            FreeGridMath.LABELS, subs, current, -1, chosen -> {
                boolean fits = chosen <= FreeGridMath.SIZE_1X1 || selfIdx < 0
                    || FreeGridMath.computeReflow(cx, cy, FreeGridMath.spanX(chosen), FreeGridMath.spanY(chosen),
                        cols, rows, bounds, selfIdx) != null;
                if (!fits) {
                    Toast.makeText(a, "Not enough free cells on this page", Toast.LENGTH_SHORT).show();
                    return;
                }
                saveFolderSize(s.key, chosen);
                schedule(page);
            });
    }

    /** Native HyperOS 4 Edit Mode chrome: curved white arc (┛) for 1x1 folders, translucent glass pill (+) for widgets. */
    static final class Badge extends Drawable {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Rect anchorRect = new Rect();
        final RectF arcRect = new RectF(), pill = new RectF();
        float cornerRadius;
        View host;
        String label = "";

        Badge() {
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
        }

        public void draw(Canvas c) {
            View v = host;
            if (v == null || anchorRect.isEmpty()) return;
            float dp = v.getResources().getDisplayMetrics().density;
            boolean dark = (v.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;

            if ("+".equals(label)) {
                float sz = Math.max(24f * dp, Math.min(30f * dp, anchorRect.height() * 0.19f));
                float inset = 8f * dp;
                float cx = anchorRect.right - inset - sz * 0.5f;
                float cy = anchorRect.bottom - inset - sz * 0.5f;
                pill.set(cx - sz * 0.5f, cy - sz * 0.5f, cx + sz * 0.5f, cy + sz * 0.5f);
                fill.setColor(dark ? 0xB820242C : 0xDCF6F8FC);
                c.drawRoundRect(pill, sz * 0.5f, sz * 0.5f, fill);
                stroke.setShadowLayer(0f, 0f, 0f, 0);
                stroke.setColor(dark ? 0x38FFFFFF : 0x22000000);
                stroke.setStrokeWidth(Math.max(1f, 0.8f * dp));
                c.drawRoundRect(pill, sz * 0.5f, sz * 0.5f, stroke);
                float arm = sz * 0.22f;
                stroke.setColor(dark ? 0xF5FFFFFF : 0xE614161A);
                stroke.setStrokeWidth(Math.max(2f, 2.1f * dp));
                c.drawLine(cx - arm, cy, cx + arm, cy, stroke);
                c.drawLine(cx, cy - arm, cx, cy + arm, stroke);
            } else {
                // Hugs the real folder preview corner identically to FolderHost.ChromeOverlay.
                float r = Math.min(Math.max(14f * dp, cornerRadius), 22f * dp);
                float inset = 3f * dp;
                arcRect.set(anchorRect.right - r * 2f - inset, anchorRect.bottom - r * 2f - inset,
                    anchorRect.right - inset, anchorRect.bottom - inset);
                stroke.setShadowLayer(3f * dp, 0f, 1f * dp, 0x66000000);
                stroke.setColor(0xD8FFFFFF);
                stroke.setStrokeWidth(3.0f * dp);
                c.drawArc(arcRect, 14f, 62f, false, stroke);
                stroke.setShadowLayer(0f, 0f, 0f, 0);
            }
        }

        public void setAlpha(int a) {}
        public void setColorFilter(ColorFilter f) {}
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Soft frosted HyperOS 4 merge halo shown when dragging a same-size (>1x1) widget over another widget. */
    static final class MergeHalo extends Drawable {
        View target;
        String label = "Release to stack";
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rc = new RectF(), pill = new RectF();

        MergeHalo() {
            stroke.setStyle(Paint.Style.STROKE);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        public void draw(Canvas c) {
            View v = target;
            if (v == null) return;
            float dp = v.getResources().getDisplayMetrics().density;
            boolean dark = (v.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            float baseR = FolderHost.readEnforcedFolderRadius(v, 22f * dp);

            // Soft luminous halo ring matching widget's exact corner radius.
            rc.set(v.getLeft() - 5f * dp, v.getTop() - 5f * dp, v.getRight() + 5f * dp, v.getBottom() + 5f * dp);
            stroke.setColor(0x3DFFFFFF);
            stroke.setStrokeWidth(4.0f * dp);
            c.drawRoundRect(rc, baseR + 5f * dp, baseR + 5f * dp, stroke);

            // Subtle frosted rim & translucent veil.
            rc.set(v.getLeft() - 1.5f * dp, v.getTop() - 1.5f * dp, v.getRight() + 1.5f * dp, v.getBottom() + 1.5f * dp);
            fill.setColor(dark ? 0x22FFFFFF : 0x33FFFFFF);
            c.drawRoundRect(rc, baseR + 1.5f * dp, baseR + 1.5f * dp, fill);
            stroke.setColor(0xCCFFFFFF);
            stroke.setStrokeWidth(1.6f * dp);
            c.drawRoundRect(rc, baseR + 1.5f * dp, baseR + 1.5f * dp, stroke);

            text.setTextSize(12f * dp);
            float tw = text.measureText(label) + 24f * dp;
            float th = 28f * dp;
            pill.set(rc.centerX() - tw * 0.5f, rc.centerY() - th * 0.5f,
                rc.centerX() + tw * 0.5f, rc.centerY() + th * 0.5f);
            fill.setColor(dark ? 0xC41A1E24 : 0xE0F6F8FC);
            c.drawRoundRect(pill, th * 0.5f, th * 0.5f, fill);
            stroke.setColor(dark ? 0x33FFFFFF : 0x1F000000);
            stroke.setStrokeWidth(Math.max(1f, 0.7f * dp));
            c.drawRoundRect(pill, th * 0.5f, th * 0.5f, stroke);
            text.setColor(dark ? Color.WHITE : 0xFF14161A);
            c.drawText(label, pill.centerX(), pill.centerY() - (text.ascent() + text.descent()) * 0.5f, text);
        }

        public void setAlpha(int a) {}
        public void setColorFilter(ColorFilter f) {}
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

package dev.spider.hypermorph.fx;

import android.app.Activity;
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
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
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
 *   and drag-and-drop same-size widget merging with a spring preview.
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
    private static Layout dragLayout;
    private static int lastCandidate = -1;
    private static final WeakHashMap<ViewGroup, int[]> reservations = new WeakHashMap<>();

    // Drag-to-stack visual state.
    private static View mergeTarget;
    private static ViewGroup groupingPage;
    private static final WeakHashMap<View, Shift> shiftedViews = new WeakHashMap<>();
    private static final class Shift {
        float x, y;
        android.animation.ValueAnimator motion;
    }

    private static void move(View v, float x, float y, boolean animate) {
        Shift shift = shiftedViews.get(v);
        if (shift == null && x == 0 && y == 0) return;
        if (shift == null) {
            shift = new Shift();
            shiftedViews.put(v, shift);
        }
        if (shift.motion != null && x == shift.x && y == shift.y && animate) return;
        if (shift.motion != null) { shift.motion.cancel(); shiftedViews.put(v, shift); }
        shift.x = x;
        shift.y = y;
        if (!animate || (v.getTranslationX() == x && v.getTranslationY() == y)) {
            v.setTranslationX(x);
            v.setTranslationY(y);
            if (x == 0 && y == 0) shiftedViews.remove(v);
            return;
        }
        float fromX = v.getTranslationX(), fromY = v.getTranslationY();
        android.animation.ValueAnimator motion = android.animation.ValueAnimator.ofFloat(0f, 1f);
        Shift state = shift;
        state.motion = motion;
        motion.setDuration(245);
        motion.setInterpolator(REFLOW_EASE);
        motion.addUpdateListener(anim -> {
            float f = anim.getAnimatedFraction();
            v.setTranslationX(fromX + (x-fromX)*f);
            v.setTranslationY(fromY + (y-fromY)*f);
        });
        motion.addListener(new android.animation.AnimatorListenerAdapter() {
            public void onAnimationEnd(android.animation.Animator anim) {
                if (state.motion == anim) state.motion = null;
                if (state.x == 0 && state.y == 0 && shiftedViews.get(v) == state) shiftedViews.remove(v);
            }
        });
        motion.start();
    }
    private static final android.view.animation.PathInterpolator REFLOW_EASE =
        new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Rect tmpHit = new Rect();
    private static final android.graphics.Matrix global = new android.graphics.Matrix();
    private static final android.graphics.Matrix local = new android.graphics.Matrix();
    private static final float[] point = new float[2];
    private static final int[] rootLoc = new int[2];
    private static float localDownX, localDownY;

    private static boolean pagePoint(ViewGroup page, float rx, float ry) {
        global.reset();
        page.transformMatrixToGlobal(global);
        if (!global.invert(local)) return false;
        page.getRootView().getLocationOnScreen(rootLoc);
        point[0] = rx-rootLoc[0];
        point[1] = ry-rootLoc[1];
        local.mapPoints(point);
        return true;
    }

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
                    cancelAllDrags();
                    Log.e("Grid touch", t);
                }
            }
        }).isEmpty()) {
            throw new IllegalStateException("Launcher touch");
        }

        if (f) {
            // Keep native occupancy intact. Reserve the additional visible cells for
            // vacancy checks without writing foreign item types into launcher.db.
            XC_MethodHook occupied = new XC_MethodHook() {
                protected void afterHookedMethod(MethodHookParam p) {
                    if (!Boolean.FALSE.equals(p.getResult()) || p.args.length < 4) return;
                    int[] map = reservations.get(p.thisObject);
                    if (map == null || !(p.args[0] instanceof Integer x) || !(p.args[1] instanceof Integer y)
                            || !(p.args[2] instanceof Integer w) || !(p.args[3] instanceof Integer h)) return;
                    ViewGroup page = (ViewGroup)p.thisObject;
                    for (int i = 0; i < map.length; i += 5) {
                        if (x >= map[i]+map[i+2] || y >= map[i+1]+map[i+3]
                                || x+w <= map[i] || y+h <= map[i+1]) continue;
                        View owner = page.getChildAt(map[i+4]);
                        if (owner != null && (p.args.length == 4 || owner.getTag() != p.args[4])) {
                            p.setResult(true);
                            return;
                        }
                    }
                }
            };
            XposedBridge.hookAllMethods(cell, "isCellOccupied", occupied);
            XposedBridge.hookAllMethods(cell, "isCellOccupiedExceptItem", occupied);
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

        Log.i("Home grid folders=" + f + " stacks=" + w);
    }

    private static void installDragToStack(Class<?> cell) {
        XposedBridge.hookAllMethods(cell, "onDragOver", new XC_MethodHook() {
            protected void afterHookedMethod(MethodHookParam p) {
                if (p.args.length == 0 || p.getThrowable() != null) return;
                ViewGroup page = (ViewGroup)p.thisObject;
                View target = findMergeTarget(page, p.args[0]);
                if (target == mergeTarget) return;
                exitPreStack();
                if (target == null) return;
                Slot s = slots.get(target);
                if (s.stack == null) s.stack = new WidgetPages(target, s.key);
                mergeTarget = target;
                s.stack.enterPreStack();
            }
        });
        XposedBridge.hookAllMethods(cell, "onDragExit", new XC_MethodHook() {
            protected void afterHookedMethod(MethodHookParam p) { exitPreStack(); }
        });
        // Workspace checks this flag immediately after CellLayout returns false.
        // Only a completed group gesture consumes the no-space notification.
        XposedBridge.hookAllMethods(cell, "hasToastedNoSpace", new XC_MethodHook() {
            protected void afterHookedMethod(MethodHookParam p) {
                if (p.thisObject == groupingPage && p.args.length == 0) p.setResult(true);
            }
        });
        XposedBridge.hookAllMethods(cell, "onDrop", new XC_MethodHook() {
            protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args.length != 2 || !(p.args[1] instanceof View source)
                        || !(p.method instanceof java.lang.reflect.Method m) || m.getReturnType() != boolean.class) return;
                ViewGroup page = (ViewGroup)p.thisObject;
                View target = findMergeTarget(page, p.args[0]);
                exitPreStack();
                if (target == null || target == source || source.getTag() != readDragInfo(p.args[0])) return;
                Slot dest = slots.get(target);
                if (dest.stack == null) dest.stack = new WidgetPages(target, dest.key);
                if (!dest.stack.canLink(source)) return;
                // Decline the native move. The source can be detached until
                // BaseWorkspace.onDragCompleted restores its original parent.
                WidgetPages group = dest.stack;
                String sourceKey = slots.get(source).key;
                groupingPage = page;
                p.setResult(false);
                handler.post(() -> {
                    if (groupingPage == page) groupingPage = null;
                });
                page.postOnAnimation(() -> {
                    Slot current = slots.get(source);
                    if (current != null && sourceKey.equals(current.key) && slots.get(target) == dest
                            && page.isAttachedToWindow() && source.getParent() == page && target.getParent() == page)
                        group.link(source);
                });
            }
        });
    }

    private static View findMergeTarget(ViewGroup page, Object drag) {
        Object info = readDragInfo(drag);
        if (info == null) return null;
        int[] center;
        try {
            if (Boolean.TRUE.equals(XposedHelpers.callMethod(drag, "isMultiDrag"))) return null;
            center = (int[])XposedHelpers.callMethod(drag, "getVisionCenterPosition");
        } catch (Throwable ignored) { return null; }
        if (center == null || center.length < 2) return null;
        View source = null;
        for (int i = 0; i < page.getChildCount(); i++) {
            View child = page.getChildAt(i);
            if (child.getTag() == info) { source = child; break; }
        }
        if (source == null) {
            try {
                Object dv = XposedHelpers.callMethod(drag, "getDragView");
                Object content = XposedHelpers.callMethod(dv, "getContent");
                if (content instanceof View v && v.getTag() == info && readLong(info,"screenId",-1) ==
                        ((Number)XposedHelpers.callMethod(page,"getScreenId")).longValue()) source = v;
            } catch (Throwable ignored) { return null; }
        }
        Slot src = slots.get(source);
        if (source == null || src == null || src.folder || src.member || prefs.contains(src.key)) return null;
        View from = WidgetPages.widgetContainer(source);
        if (from == null || from.getWidth() == 0) return null;
        float w = from.getWidth(), h = from.getHeight();
        View best = null;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < page.getChildCount(); i++) {
            View v = page.getChildAt(i);
            Slot s = slots.get(v);
            if (v == source || s == null || s.folder || s.member || !front(v, s).isShown()
                    || !WidgetPages.compatible(source, v) || (s.stack != null && s.stack.count() >= FreeGridMath.STACK_LIMIT)) continue;
            View box = WidgetPages.widgetContainer(v);
            if (box == null) continue;
            float left = v.getX() + box.getLeft(), top = v.getY() + box.getTop();
            if (!FreeGridMath.overlaps(center[0]-w/2, center[1]-h/2, w, h, left, top, box.getWidth(), box.getHeight())) continue;
            float dx = center[0] - left - box.getWidth()/2f, dy = center[1] - top - box.getHeight()/2f;
            float dist = dx*dx + dy*dy;
            if (dist < bestDistance) { best = v; bestDistance = dist; }
        }
        return best;
    }

    private static void exitPreStack() {
        Slot s = slots.get(mergeTarget);
        if (s != null && s.stack != null) s.stack.exitPreStack();
        mergeTarget = null;
    }

    private static void cancelAllDrags() {
        exitPreStack();
        clearTouch();
        for (Slot s : slots.values()) {
            if (s == null) continue;
            if (s.host != null) { s.host.cancelDrag(); s.host.setPressedSlot(-999f,-999f); }
            if (s.stack != null) s.stack.cancelDrag();
        }
        for (ViewGroup page : new ArrayList<>(pages.keySet())) {
            if (page != null) schedule(page);
        }
    }

    private static Object readDragInfo(Object dragObj) {
        try { return XposedHelpers.callMethod(dragObj, "getDragInfo"); } catch (Throwable ignored) { return null; }
    }

    static int readInt(Object o, String name, int def) {
        try { return XposedHelpers.getIntField(o, name); } catch (Throwable ignored) { return def; }
    }

    static long readLong(Object o, String name, long def) {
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
        cancelAllDrags();
        handler.removeCallbacks(finish);
        if (value) handler.postDelayed(finish, 60000);
        for (ViewGroup page : new ArrayList<>(pages.keySet())) {
            if (page != null) schedule(page);
        }
    }

    static final class Slot {
        String key;
        boolean folder, member;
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
            if (s == null || !key.equals(s.key) || (s.host != null && s.host.pageRef.get() != page)) {
                if (s != null) {
                    if (s.badge != null) s.badge.host.getOverlay().remove(s.badge);
                    if (s.host != null) s.host.release();
                    if (s.stack != null) s.stack.release();
                }
                slots.put(v, new Slot(key, folder));
            }
            items.add(v);
        }

        if (widgets) {
            for (View v : items) {
                Slot s = slots.get(v);
                if (!s.folder && s.stack == null && prefs.contains(s.key)) s.stack = new WidgetPages(v, s.key);
                s.member = false;
            }
            for (View v : items) {
                Slot s = slots.get(v);
                if (s.stack != null) s.stack.resolve(page);
            }
        }
        if (folders) updateLayout(page, inEdit);
        for (View v : items) {
            Slot s = slots.get(v);
            if (s.folder) {
                updateBadge(v, s, inEdit && s.host != null && !s.host.isActiveOverlay(), "");
            } else {
                if (s.stack != null && !s.member) s.stack.show(!inEdit || s.stack.count() > 1);
                Object tag = v.getTag();
                boolean eligible = readInt(tag, "spanX", 0) * readInt(tag, "spanY", 0) > 1;
                updateBadge(v, s, !s.member && inEdit && (eligible || s.stack != null && s.stack.count() > 1), "+");
            }
        }
    }

    private static void updateLayout(ViewGroup page, boolean inEdit) {
        Layout layout = new Layout(page);
        if (dragLayout != null && dragLayout.page == page && pressedSlot != null && pressedSlot.host != null) {
            int current = layout.views.indexOf(pressed);
            int size = pressedSlot.host.previewSize;
            if (current >= 0 && size >= 0 && layout.trySize(current, size)) dragLayout = layout;
            else { pressedSlot.host.cancelDrag(); clearTouch(); }
        }
        layout.apply(false);
        for (int i = 0; i < layout.views.size(); i++) {
            if (layout.sizes[i] < 0) continue;
            View v = layout.views.get(i);
            Slot s = slots.get(v);
            if (s.host == null) s.host = new FolderHost(v, page, s.key);
            s.host.syncVisuals(layout.sizes[i], inEdit);
        }
    }

    /** Immutable native coordinates plus a page-wide projected occupancy. */
    private static final class Layout {
        final ViewGroup page;
        final int cols, rows;
        final ArrayList<View> views = new ArrayList<>();
        final int[][] bounds;
        final int[] sizes;
        final float stepX, stepY;
        int[][] positions;

        Layout(ViewGroup page) {
            this.page = page;
            cols = readInt(page, "mHCells", 0);
            rows = readInt(page, "mVCells", 0);
            stepX = FolderHost.cellMetric(page,"mCellWidth",0) + FolderHost.cellMetric(page,"mWidthGap",0);
            stepY = FolderHost.cellMetric(page,"mCellHeight",0) + FolderHost.cellMetric(page,"mHeightGap",0);
            bounds = collectItemBounds(page, views);
            sizes = new int[views.size()];
            java.util.Arrays.fill(sizes, -1);
            for (int i = 0; i < sizes.length; i++) {
                Slot s = slots.get(views.get(i));
                if (s != null && s.folder) sizes[i] = FreeGridMath.clampSize(prefs.getInt(s.key, FreeGridMath.SIZE_1X1));
            }
            positions = PagePlanner.plan(cols, rows, bounds, sizes);
            if (positions == null) {
                // Reconcile after a screen rotation, smaller grid or added item.
                int[] requested = sizes.clone();
                for (int i = 0; i < sizes.length; i++) if (sizes[i] > 1) sizes[i] = 1;
                positions = PagePlanner.plan(cols, rows, bounds, sizes);
                for (int i = 0; i < sizes.length; i++) if (requested[i] > 1) trySize(i, requested[i]);
            }
        }

        boolean trySize(int i, int size) {
            if (i < 0 || sizes[i] < 0 || stepX <= 0 || stepY <= 0) return false;
            int old = sizes[i];
            sizes[i] = size;
            int[][] next = PagePlanner.plan(cols, rows, bounds, sizes);
            if (next == null) { sizes[i] = old; return false; }
            positions = next;
            return true;
        }

        void apply(boolean animate) {
            int[] map = new int[views.size()*5];
            int n = 0;
            for (int i = 0; i < views.size(); i++) {
                View v = views.get(i);
                int[] orig = bounds[i], pos = positions == null ? orig : positions[i];
                float tx = (pos[0] - orig[0]) * stepX, ty = (pos[1] - orig[1]) * stepY;
                boolean moved = tx != 0 || ty != 0;
                if (positions != null && (moved || sizes[i] > 1)) {
                    map[n++] = pos[0]; map[n++] = pos[1];
                    map[n++] = sizes[i] > 1 ? FreeGridMath.spanX(sizes[i]) : orig[2];
                    map[n++] = sizes[i] > 1 ? FreeGridMath.spanY(sizes[i]) : orig[3];
                    map[n++] = page.indexOfChild(v);
                }
                Slot slot = slots.get(v);
                Shift running = shiftedViews.get(v);
                if (running == null || running.motion == null || running.x != tx || running.y != ty)
                    move(v, tx, ty, animate && sizes[i] < 0 && (slot == null || slot.stack == null));
                if (slot != null && slot.stack != null && slot.stack.active && animate) slot.stack.show(true);
            }
            if (n == 0) reservations.remove(page);
            else reservations.put(page, java.util.Arrays.copyOf(map, n));
        }
    }

    private static View front(View v, Slot s) {
        View shown = s.stack == null ? null : s.stack.front();
        return shown == null ? v : shown;
    }

    private static void updateBadge(View v, Slot s, boolean show, String label) {
        v = front(v, s);
        if (s.badge != null && s.badge.host != v) {
            s.badge.host.getOverlay().remove(s.badge);
            s.badge = null;
        }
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
            Slot slot = slots.get(child);
            if (slot != null && slot.member) { move(child, 0, 0, false); continue; }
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

    private static void clearTouch() {
        if (dragLayout != null && editing) {
            handler.removeCallbacks(finish);
            handler.postDelayed(finish, 60000L);
        }
        dragLayout = null;
        lastCandidate = -1;
        pressed = null;
        pressedSlot = null;
        gestureMode = 0;
        if (vt != null) { vt.recycle(); vt = null; }
    }

    static boolean touch(Activity a, MotionEvent e) {
        int action = e.getActionMasked();
        float rx = e.getRawX(), ry = e.getRawY();

        if (action == MotionEvent.ACTION_DOWN) {
            if (pressed != null) cancelAllDrags();
            clearTouch();
            downX = rx;
            downY = ry;

            for (Map.Entry<View, Slot> entry : slots.entrySet()) {
                View v = entry.getKey();
                Slot s = entry.getValue();
                if (v == null || s.member || !front(v, s).isShown() || v.getRootView() != a.getWindow().getDecorView()) continue;
                if (!(v.getParent() instanceof ViewGroup page)) continue;
                if (!pagePoint(page, rx, ry)) continue;
                float px = point[0], py = point[1];

                if (s.folder) {
                    boolean inEdit = editing || isNativeEdit(page);
                    if (inEdit && s.host != null && s.host.containsHandle(px, py, GridUi.dpf(a, 24f))) {
                        localDownX = px; localDownY = py;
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
                    if (inEdit && s.badge != null && front(v, s).getGlobalVisibleRect(tmpHit)) {
                        float r = GridUi.dpf(a, 44f);
                        if (rx >= tmpHit.right - r && rx <= tmpHit.right + r * 0.4f
                            && ry >= tmpHit.bottom - r && ry <= tmpHit.bottom + r * 0.4f) {
                            pressed = v; pressedSlot = s; gestureMode = 3;
                            return true;
                        }
                    }
                    if (!inEdit && s.stack != null && s.stack.count() > 1 && front(v, s).getGlobalVisibleRect(tmpHit)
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
        if (!(v.getParent() instanceof ViewGroup page) || action == MotionEvent.ACTION_POINTER_DOWN) {
            cancelAllDrags();
            return false;
        }
        if (!pagePoint(page, rx, ry)) { cancelAllDrags(); return false; }
        float px = point[0], py = point[1];
        float dx = rx - downX, dy = ry - downY;
        float slop = ViewConfiguration.get(a).getScaledTouchSlop();

        if (gestureMode == 1 && s.host != null) {
            boolean up = action == MotionEvent.ACTION_UP;
            if (action == MotionEvent.ACTION_CANCEL) {
                s.host.cancelDrag();
                clearTouch();
                schedule(page);
                return true;
            }
            if (action != MotionEvent.ACTION_MOVE && !up) return true;
            if (!s.host.dragging && Math.hypot(dx, dy) > slop) {
                dragLayout = new Layout(page);
                handler.removeCallbacks(finish);
                s.host.beginDrag();
                updateBadge(v, s, false, "");
            }
            if (s.host.dragging) {
                if (up) dragLayout = new Layout(page);
                Layout layout = dragLayout;
                int self = layout.views.indexOf(v);
                if (self < 0 || layout.stepX <= 0 || layout.stepY <= 0) { cancelAllDrags(); return true; }
                float sx = Math.max(0.8f, FreeGridMath.spanX(s.host.size) + (px-localDownX)/layout.stepX);
                float sy = Math.max(0.8f, FreeGridMath.spanY(s.host.size) + (py-localDownY)/layout.stepY);
                int cur = s.host.previewSize;
                int candidate = FreeGridMath.snap(sx, sy, cur, prefs.getBoolean(s.key+"_dense", FreeGridMath.dense(cur)));
                if (up || candidate != lastCandidate) {
                    lastCandidate = candidate;
                    if (layout.trySize(self, candidate)) cur = candidate;
                    else if (up && !layout.trySize(self, cur)) { cancelAllDrags(); return true; }
                    if (cur != s.host.previewSize) layout.apply(true);
                }
                s.host.updateDrag(cur, sx, sy);
                if (up) {
                    saveFolderSize(s.key, s.host.endDrag());
                    schedule(page);
                }
            } else if (up) openFolderPicker(a, v, s, page);
            if (up) clearTouch();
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
            if (action == MotionEvent.ACTION_UP && Math.hypot(dx,dy) > slop*1.5f) { clearTouch(); return true; }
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
                        // The child consumed DOWN. End that stream before taking ownership.
                        MotionEvent cancel = MotionEvent.obtain(e);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        try { a.getWindow().superDispatchTouchEvent(cancel); }
                        finally { cancel.recycle(); }
                        gestureMode = 5;
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        s.stack.beginDrag();
                        s.stack.dragBy(dx, dy);
                        return true;
                    }
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        clearTouch();
                        return false;
                    }
                    return false;
                }
                s.stack.dragBy(dx, dy);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (gestureMode == 5) {
                    float vy = 0f;
                    if (action == MotionEvent.ACTION_UP && vt != null) {
                        vt.computeCurrentVelocity(1000);
                        vy = vt.getYVelocity();
                    }
                    if (action == MotionEvent.ACTION_CANCEL) s.stack.cancelDrag();
                    else { s.stack.dragBy(dx, dy); s.stack.releaseDrag(vy); }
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
        SharedPreferences.Editor editor = prefs.edit();
        if (size == FreeGridMath.SIZE_1X1) editor.remove(key);
        else editor.putInt(key, size);
        if (FreeGridMath.spanX(size) >= 2 && FreeGridMath.spanY(size) == 2) {
            if (FreeGridMath.dense(size)) editor.putBoolean(key+"_dense", true);
            else editor.remove(key+"_dense");
        }
        editor.apply();
    }

    private static void openFolderPicker(Activity a, View v, Slot s, ViewGroup page) {
        Layout layout = new Layout(page);
        int i = layout.views.indexOf(v);
        if (i < 0) return;
        int current = layout.sizes[i];
        boolean[] allowed = new boolean[FreeGridMath.SIZE_COUNT];
        for (int size : FreeGridMath.PRESETS) allowed[size] = layout.trySize(i, size);
        GridUi.folderPicker(a, current, allowed, chosen -> {
            if (v.getParent() != page || slots.get(v) != s) return;
            Layout fresh = new Layout(page);
            if (!fresh.trySize(fresh.views.indexOf(v), chosen)) return;
            saveFolderSize(s.key, chosen);
            fresh.apply(true);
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

}

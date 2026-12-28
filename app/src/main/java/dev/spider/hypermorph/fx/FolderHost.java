package dev.spider.hypermorph.fx;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import dev.spider.hypermorph.fx.xp.XposedHelpers;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Native-matching HyperOS 4 freestyle folder mounted as a real View inside CellLayout's ViewGroupOverlay.
 * - Uses Xiaomi's hardware MiBlur (same live wallpaper blur engine as the native Dock & FolderIcon).
 * - Aligns pixel-flush to Xiaomi's ShortcutIcon.getIconBounds(Rect) so cards line up with sibling icons.
 * - Clips every app icon to Xiaomi's real squircle corner radius inside GPU-accelerated ImageViews.
 * - Copies exact mTitleView font, size, color and baseline offset from the underlying FolderIcon.
 * - Draws a minimal curved corner arc (┛) handle in Edit Mode — zero bolted-on blue circle badges.
 */
final class FolderHost implements Choreographer.FrameCallback {
    final WeakReference<View> folderRef;
    final WeakReference<ViewGroup> pageRef;
    final String key;

    int size = FreeGridMath.SIZE_1X1;
    int previewSize = -1;
    boolean dragging, editing, mounted;

    private FrameLayout cardView;
    private View bgBlurView;
    private TextView titleView;
    private ChromeOverlay chromeOverlay;
    private int lastBlurRadius;
    private int lastBlurW = -1, lastBlurH = -1;
    private float lastBlurCorner = -1f;
    private boolean lastBlurDark, lastBlurGlass, usedNativeFolderBlur;
    private GlassFolder.Glass customGlass;
    private float titleGapPx = -1f;

    private final ArrayList<IconTile> tiles = new ArrayList<>();
    private final ArrayList<ImageView> miniViews = new ArrayList<>();
    private FrameLayout miniCluster;

    private final float[] wSpr = {0f, 0f}, hSpr = {0f, 0f};
    private float targetW, targetH, pullW, pullH;
    private float cardLeft, cardTop, cardRadius;
    private final float[] leftSpr = new float[2], topSpr = new float[2];
    private float anchorX, anchorY;
    private float ghostW, ghostH;
    private boolean springRunning;
    private long lastNs;

    private int pressedIndex = -1;
    private int lastInfoCount = -1, lastInfoSize = -1;
    private boolean hasCluster, muted;
    private int lastPreviewHash;
    private float savedFolderAlpha = 1f;
    private final Rect nativeBox = new Rect();
    private final float[] tmpRect = new float[4], miniOut = new float[4];

    private static final class IconTile {
        final ImageView view;
        Intent intent;
        final float[] cx = {0f, 0f}, cy = {0f, 0f}, sz = {0f, 0f}, alpha = {0f, 0f};
        float tx, ty, tsz, talpha;
        boolean departing;

        IconTile(ImageView v) { view = v; }
    }

    FolderHost(View folder, ViewGroup page, String key) {
        this.folderRef = new WeakReference<>(folder);
        this.pageRef = new WeakReference<>(page);
        this.key = key;
    }

    boolean isActiveOverlay() {
        return dragging || FreeGridMath.isFreestyle(size) || (previewSize >= 0 && FreeGridMath.isFreestyle(previewSize));
    }

    void syncVisuals(int requestedSize, boolean editMode) {
        View folder = folderRef.get();
        ViewGroup page = pageRef.get();
        if (folder == null || page == null) return;
        this.editing = editMode;
        if (!dragging) this.size = FreeGridMath.clampSize(requestedSize);

        int shownSize = dragging && previewSize >= 0 ? previewSize : size;
        boolean freestyle = dragging || FreeGridMath.isFreestyle(shownSize);
        if (!freestyle) {
            unmount(folder, page);
            stopSpring();
            applyCompactScale(folder, shownSize == FreeGridMath.SIZE_COMPACT);
            return;
        }

        applyCompactScale(folder, false);
        mute(folder);
        measureAnchor(folder, page, shownSize);
        ensureViews(folder, page);

        if (!mounted) {
            wSpr[0] = Math.max(nativeBox.width(), targetW * (dragging ? 1f : 0.94f));
            hSpr[0] = Math.max(nativeBox.height(), targetH * (dragging ? 1f : 0.94f));
            wSpr[1] = hSpr[1] = 0f;
            page.getOverlay().add(cardView);
            page.getOverlay().add(chromeOverlay);
            if (titleView != null) page.getOverlay().add(titleView);
            mounted = true;
            lastInfoSize = -1;
        }

        applyCardAppearance(folder.getContext());
        refreshIcons(folder, shownSize);
        layoutAll();
        startSpring();
    }

    void beginDrag() {
        View folder = folderRef.get();
        ViewGroup page = pageRef.get();
        if (folder == null || page == null) return;
        dragging = true;
        mute(folder);
        previewSize = size;
        pullW = pullH = 0f;
        measureAnchor(folder, page, size);
        ghostW = targetW;
        ghostH = targetH;
        ensureViews(folder, page);
        if (!mounted) {
            wSpr[0] = Math.max(1f, nativeBox.width());
            hSpr[0] = Math.max(1f, nativeBox.height());
            wSpr[1] = hSpr[1] = 0f;
            page.getOverlay().add(cardView);
            page.getOverlay().add(chromeOverlay);
            if (titleView != null) page.getOverlay().add(titleView);
            mounted = true;
        }
        applyCardAppearance(folder.getContext());
        if (FreeGridMath.isFreestyle(size)) refreshIcons(folder, size);
        layoutAll();
        startSpring();
    }

    void updateDrag(int snappedSize, float rawSpanX, float rawSpanY) {
        View folder = folderRef.get();
        ViewGroup page = pageRef.get();
        if (folder == null || page == null) return;
        float cellW = cellMetric(page, "mCellWidth", folder.getWidth());
        float cellH = cellMetric(page, "mCellHeight", folder.getHeight());
        float gapX = cellMetric(page, "mWidthGap", 0f);
        float gapY = cellMetric(page, "mHeightGap", 0f);

        if (snappedSize != previewSize) {
            previewSize = snappedSize;
            folder.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            measureAnchor(folder, page, snappedSize);
            if (FreeGridMath.isFreestyle(snappedSize)) refreshIcons(folder, snappedSize);
            cardView.invalidateOutline();
        }

        int sx = FreeGridMath.spanX(snappedSize);
        int sy = FreeGridMath.spanY(snappedSize);
        ghostW = targetW;
        ghostH = targetH;
        pullW = FreeGridMath.rubberPull(rawSpanX - sx) * (cellW + gapX);
        pullH = FreeGridMath.rubberPull(rawSpanY - sy) * (cellH + gapY);
        startSpring();
        if (chromeOverlay != null) chromeOverlay.invalidate();
    }

    int endDrag() {
        int chosen = previewSize >= 0 ? previewSize : size;
        dragging = false;
        previewSize = -1;
        pullW = pullH = 0f;
        size = chosen;
        syncVisuals(chosen, editing);
        return chosen;
    }

    void cancelDrag() {
        if (!dragging) return;
        dragging = false;
        previewSize = -1;
        pullW = pullH = 0f;
        syncVisuals(size, editing);
    }

    void release() {
        stopSpring();
        View folder = folderRef.get();
        ViewGroup page = pageRef.get();
        if (folder != null && page != null) unmount(folder, page);
        if (folder != null) applyCompactScale(folder, false);
    }

    private void unmount(View folder, ViewGroup page) {
        if (mounted) {
            clearCardBlur();
            if (cardView != null) page.getOverlay().remove(cardView);
            if (chromeOverlay != null) page.getOverlay().remove(chromeOverlay);
            if (titleView != null) page.getOverlay().remove(titleView);
            mounted = false;
        }
        unmute(folder);
    }

    private void clearCardBlur() {
        if (bgBlurView == null) return;
        if (customGlass != null) {
            bgBlurView.getOverlay().remove(customGlass);
            customGlass = null;
        }
        if (usedNativeFolderBlur) {
            clearNativeFolderBlur(bgBlurView);
            usedNativeFolderBlur = false;
        }
        if (lastBlurRadius > 0) {
            lastBlurRadius = MiBlur.set(bgBlurView, 0, lastBlurRadius);
        }
        lastBlurW = lastBlurH = -1;
        lastBlurCorner = -1f;
    }


    boolean containsCard(float pageX, float pageY) {
        if (!mounted || cardView == null) return false;
        return pageX >= cardLeft && pageX <= cardLeft + wSpr[0]
            && pageY >= cardTop && pageY <= cardTop + hSpr[0];
    }

    boolean containsHandle(float pageX, float pageY, float slopPx) {
        if (!editing && !dragging) return false;
        View folder = folderRef.get();
        if (folder == null) return false;
        float right, bottom;
        if (mounted) {
            right = cardLeft + wSpr[0];
            bottom = cardTop + hSpr[0];
        } else {
            readNativeIconRect(folder, nativeBox);
            right = folder.getX() + nativeBox.right;
            bottom = folder.getY() + nativeBox.bottom;
        }
        float hit = Math.max(slopPx, dp(folder.getContext(), 28f));
        return pageX >= right - hit && pageX <= right + hit * 0.5f
            && pageY >= bottom - hit && pageY <= bottom + hit * 0.5f;
    }

    void setPressedSlot(float pageX, float pageY) {
        int hit = hitSlot(pageX, pageY);
        if (hit == pressedIndex) return;
        if (pressedIndex >= 0 && pressedIndex < tiles.size()) {
            tiles.get(pressedIndex).view.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
        }
        pressedIndex = hit;
        if (hit >= 0 && hit < tiles.size()) {
            tiles.get(hit).view.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start();
        }
    }

    boolean handleTap(float pageX, float pageY) {
        View folder = folderRef.get();
        if (folder == null || !mounted) return false;
        int hit = hitSlot(pageX, pageY);
        setPressedSlot(-999f, -999f);
        if (hit >= 0 && hit < tiles.size()) {
            IconTile tile = tiles.get(hit);
            if (!tile.departing && tile.intent != null) {
                try {
                    Intent launch = new Intent(tile.intent);
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    folder.getContext().startActivity(launch);
                    folder.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                } catch (Throwable t) {
                    Log.e("Folder direct launch", t);
                }
            }
        }
        folder.performClick();
        return true;
    }

    private int hitSlot(float pageX, float pageY) {
        int limit = hasCluster ? Math.max(0, FreeGridMath.capacity(size) - 1) : FreeGridMath.capacity(size);
        for (int i = 0; i < Math.min(tiles.size(), limit); i++) {
            IconTile t = tiles.get(i);
            if (t.departing || t.view.getVisibility() != View.VISIBLE) continue;
            float half = Math.max(t.tsz * 0.56f, 24f);
            float cx = cardLeft + t.tx;
            float cy = cardTop + t.ty;
            if (pageX >= cx - half && pageX <= cx + half && pageY >= cy - half && pageY <= cy + half) {
                return i;
            }
        }
        return -1;
    }

    /** Compute pixel-flush bounds anchored to Xiaomi's real FolderIcon preview square. */
    private void measureAnchor(View folder, ViewGroup page, int shownSize) {
        readNativeIconRect(folder, nativeBox);
        float cellW = cellMetric(page, "mCellWidth", folder.getWidth());
        float cellH = cellMetric(page, "mCellHeight", folder.getHeight());
        float gapX = cellMetric(page, "mWidthGap", 0f);
        float gapY = cellMetric(page, "mHeightGap", 0f);

        int sx = FreeGridMath.spanX(shownSize);
        int sy = FreeGridMath.spanY(shownSize);
        float boxW = Math.max(1f, nativeBox.width());
        float boxH = Math.max(1f, nativeBox.height());

        anchorX = folder.getX() + nativeBox.left;
        anchorY = folder.getY() + nativeBox.top;
        if (!mounted) {
            cardLeft = leftSpr[0] = anchorX;
            cardTop = topSpr[0] = anchorY;
            leftSpr[1] = topSpr[1] = 0;
        }
        // Stretch from the exact left/top edge of cell 0's icon preview to the exact right/bottom of cell (sx-1, sy-1).
        targetW = (sx - 1) * (cellW + gapX) + boxW;
        targetH = (sy - 1) * (cellH + gapY) + boxH;

        float nativeRadius = readEnforcedFolderRadius(folder, readIconRadius(folder, boxW * 0.25f));
        float shortSide = Math.min(targetW, targetH);
        // Matches Xiaomi's RoundedCornerEnforcement radius for multi-cell folders, clamped smoothly for narrow strips.
        cardRadius = Math.min(shortSide * 0.28f, Math.max(dp(folder.getContext(), 20f), nativeRadius));
    }

    static void readNativeIconRect(View folder, Rect out) {
        out.setEmpty();
        try {
            Object raw = XposedHelpers.callMethod(folder, "getIconImageView");
            if (raw instanceof View bg && bg.getWidth() > 0 && bg.getHeight() > 0 && folder instanceof ViewGroup vg) {
                out.set(0, 0, bg.getWidth(), bg.getHeight());
                vg.offsetDescendantRectToMyCoords(bg, out);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            Method m = XposedHelpers.findMethodExact(folder.getClass(), "getIconBounds", Rect.class);
            m.setAccessible(true);
            m.invoke(folder, out);
        } catch (Throwable ignored) {}
        if (out.isEmpty()) {
            try {
                View preview = (View) XposedHelpers.getObjectField(folder, "mPreviewContainer");
                if (preview != null && preview.getWidth() > 0 && preview.getHeight() > 0) {
                    out.set(preview.getLeft(), preview.getTop(), preview.getRight(), preview.getBottom());
                }
            } catch (Throwable ignored) {}
        }
        if (out.isEmpty()) {
            int w = Math.max(1, folder.getWidth());
            int h = Math.max(1, folder.getHeight());
            int sq = Math.round(Math.min(w, h) * 0.72f);
            int l = (w - sq) / 2;
            int t = Math.round(h * 0.06f);
            out.set(l, t, l + sq, t + sq);
        }
    }

    static float readEnforcedFolderRadius(View view, float fallback) {
        try {
            Class<?> rc = Class.forName("com.miui.home.launcher.widget.RoundedCornerEnforcement", false,
                view.getClass().getClassLoader());
            Object r = rc.getMethod("computeEnforcedRadius", Context.class).invoke(null, view.getContext());
            if (r instanceof Float f && f > 2f) return f;
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static boolean applyNativeFolderBlur(View v, int radiusPx) {
        if (v.getMeasuredWidth() <= 0 || v.getMeasuredHeight() <= 0) return false;
        try {
            Class<?> bu = Class.forName("com.miui.home.launcher.common.BlurUtilities", false,
                v.getClass().getClassLoader());
            // Exact stock Xiaomi HyperOS 3 FolderIcon.setFolderIconBlur recipe on ruan.
            Method m = bu.getMethod("setFolderIconBlur", View.class,
                int.class, int.class, int.class, int.class, int.class,
                int.class, int.class, int.class, int.class, int.class);
            m.invoke(null, v, radiusPx,
                0xB3767676, 100,   // dark blend 1
                0x66B4B4B4, 100,   // light blend 1
                0xFF149400, 106,   // dark blend 2 (mode 106)
                0xFF2EF200, 106,   // light blend 2 (mode 106)
                1);                // steady folder blur mode
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void clearNativeFolderBlur(View v) {
        try {
            Class<?> bu = Class.forName("com.miui.home.launcher.common.BlurUtilities", false,
                v.getClass().getClassLoader());
            bu.getMethod("clearAllBlur", View.class).invoke(null, v);
        } catch (Throwable ignored) {}
    }

    private static float readIconRadius(View folder, float fallback) {
        try {
            Object r = XposedHelpers.callMethod(folder, "getIconRadius");
            if (r instanceof Float f && f > 2f) return f;
        } catch (Throwable ignored) {}
        return fallback;
    }

    private void ensureViews(View folder, ViewGroup page) {
        Context ctx = folder.getContext();
        if (cardView == null) {
            cardView = new FrameLayout(ctx);
            cardView.setClipChildren(true);
            cardView.setClipToOutline(true);
            cardView.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline outline) {
                    outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), cardRadius);
                }
            });

            bgBlurView = new View(ctx);
            cardView.addView(bgBlurView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            miniCluster = new FrameLayout(ctx);
            miniCluster.setClipToOutline(true);
            miniCluster.setVisibility(View.GONE);
            cardView.addView(miniCluster, new FrameLayout.LayoutParams(0, 0));
            for (int i = 0; i < 4; i++) {
                ImageView mv = new ImageView(ctx);
                mv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                mv.setClipToOutline(true);
                miniViews.add(mv);
                miniCluster.addView(mv);
            }
        }
        if (chromeOverlay == null) {
            chromeOverlay = new ChromeOverlay(ctx);
        }
        if (titleView == null) {
            titleView = new TextView(ctx);
            titleView.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
            titleView.setSingleLine(true);
            titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copyNativeTitleStyle(folder, titleView);
        }
    }

    private void applyCardAppearance(Context ctx) {
        boolean dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        boolean glassOn = "1".equals(TuneStore.current.get("icehome_folder_glass_on"));
        if (dark != lastBlurDark || glassOn != lastBlurGlass) lastBlurW = -1;
        lastBlurDark = dark;
        lastBlurGlass = glassOn;
        if (bgBlurView != null) {
            if (glassOn) {
                if (customGlass == null) {
                    customGlass = new GlassFolder.Glass(bgBlurView);
                    bgBlurView.getOverlay().add(customGlass);
                    customGlass.track();
                }
                GlassFolder.loadWallpaper(ctx);
                customGlass.configure(true, cardRadius);
                bgBlurView.setBackground(null);
            } else if (customGlass != null) {
                bgBlurView.getOverlay().remove(customGlass);
                customGlass = null;
            }

        }
        cardView.invalidateOutline();
        cardView.setElevation(dragging ? dp(ctx, 12f) : 0f);
    }

    private void syncCardBlur(Context ctx, int cw, int ch) {
        if (bgBlurView == null || cw <= 0 || ch <= 0) return;
        if (lastBlurW > 0 && (!lastBlurGlass || (cw == lastBlurW && ch == lastBlurH))
                && Math.abs(cardRadius - lastBlurCorner) < 0.5f) return;
        lastBlurW = cw;
        lastBlurH = ch;
        lastBlurCorner = cardRadius;

        if (lastBlurGlass && customGlass != null) {
            if (usedNativeFolderBlur) { clearNativeFolderBlur(bgBlurView); usedNativeFolderBlur = false; }
            if (lastBlurRadius > 0) lastBlurRadius = MiBlur.set(bgBlurView, 0, lastBlurRadius);
            customGlass.configure(true, cardRadius);
            customGlass.setBounds(0, 0, cw, ch);
            customGlass.invalidateSelf();
            return;
        }

        // First try Xiaomi's exact stock FolderIcon.setFolderIconBlur recipe so color/frosting is byte-identical.
        boolean nativeOk = applyNativeFolderBlur(bgBlurView, Math.round(cardRadius));
        if (nativeOk) {
            usedNativeFolderBlur = true;
            if (lastBlurRadius > 0) lastBlurRadius = MiBlur.set(bgBlurView, 0, lastBlurRadius);
            bgBlurView.setBackground(null);
            return;
        }

        // Fallback 1: generic MiBlur; Fallback 2: clean translucent frosted fill.
        int wantBlur = MiBlur.ok() ? 85 : 0;
        lastBlurRadius = MiBlur.set(bgBlurView, wantBlur, lastBlurRadius);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(cardRadius);
        if (wantBlur > 0) {
            bg.setColor(lastBlurDark ? 0x401E2228 : 0x52F6F8FC);
        } else {
            bg.setColor(lastBlurDark ? 0x7A242932 : 0x8CEFF2F6);
            bg.setStroke(Math.max(1, Math.round(dp(ctx, 0.5f))), lastBlurDark ? 0x1FFFFFFF : 0x40FFFFFF);
        }
        bgBlurView.setBackground(bg);
    }

    private void copyNativeTitleStyle(View folder, TextView dst) {
        dst.setTextColor(Color.WHITE);
        dst.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        dst.setShadowLayer(4f, 0f, 1.5f, 0x7A000000);
        try {
            Object raw = XposedHelpers.getObjectField(folder, "mTitleView");
            if (raw instanceof TextView src) {
                dst.setTextSize(TypedValue.COMPLEX_UNIT_PX, src.getTextSize());
                dst.setTextColor(src.getCurrentTextColor());
                dst.setTypeface(src.getTypeface());
                dst.setShadowLayer(src.getShadowRadius(), src.getShadowDx(), src.getShadowDy(), src.getShadowColor());
                if (nativeBox.bottom > 0 && src.getTop() > nativeBox.bottom) {
                    titleGapPx = Math.max(dp(folder.getContext(), 2f),
                        Math.min(dp(folder.getContext(), 16f), src.getTop() - nativeBox.bottom));
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Optically balanced icon layout matching HyperOS 4 strips (2x1 / 1x2) and large folders (2x2..3x3). */
    private void computeBalancedSlot(int index, int shownSize, float w, float h, float pad, float gap,
                                     float maxNativeIcon, float[] out) {
        int cols = FreeGridMath.iconCols(shownSize);
        int rows = FreeGridMath.iconRows(shownSize);
        if (rows == 1 || cols == 1) {
            float innerW = Math.max(1f, w - pad * 2f - gap * (cols - 1));
            float innerH = Math.max(1f, h - pad * 2f - gap * (rows - 1));
            float sz = Math.min(maxNativeIcon, Math.min(innerW / cols, innerH / rows));
            float crossPad = Math.max(pad, Math.min(w, h) * 0.14f);
            float maxAxisGap = cols > 1
                ? Math.max(gap, (w - crossPad * 2f - cols * sz) / (cols - 1))
                : Math.max(gap, (h - crossPad * 2f - rows * sz) / Math.max(1, rows - 1));
            float axisGap = Math.min(sz * 0.42f, maxAxisGap);
            float usedW = cols * sz + (cols - 1) * axisGap;
            float usedH = rows * sz + (rows - 1) * axisGap;
            int col = index % cols;
            int row = index / cols;
            float l = (w - usedW) * 0.5f + col * (sz + axisGap);
            float t = (h - usedH) * 0.5f + row * (sz + axisGap);
            out[0] = l; out[1] = t; out[2] = l + sz; out[3] = t + sz;
            return;
        }
        FreeGridMath.slotRect(index, shownSize, w, h, pad, gap, out);
        float rawSz = out[2] - out[0];
        float sz = Math.min(maxNativeIcon, rawSz);
        float cx = (out[0] + out[2]) * 0.5f;
        float cy = (out[1] + out[3]) * 0.5f;
        out[0] = cx - sz * 0.5f; out[1] = cy - sz * 0.5f; out[2] = cx + sz * 0.5f; out[3] = cy + sz * 0.5f;
    }

    private void refreshIcons(View folder, int shownSize) {
        Object info = readInfo(folder);
        if (info == null || cardView == null) return;
        List<?> contents;
        try {
            Object raw = XposedHelpers.callMethod(info, "getContents");
            contents = raw instanceof List<?> l ? l : new ArrayList<>();
        } catch (Throwable ignored) {
            return;
        }
        try {
            CharSequence t = (CharSequence) XposedHelpers.callMethod(info, "getTitle", folder.getContext());
            if (titleView != null && t != null) titleView.setText(t);
        } catch (Throwable ignored) {}

        int hash = 31 * Math.round(targetW) + Math.round(targetH);
        hash = hash * 31 + folder.getResources().getConfiguration().uiMode;
        int previewCount = Math.min(contents.size(), FreeGridMath.capacity(shownSize) + 3);
        for (int i = 0; i < previewCount; i++) {
            Object item = contents.get(i);
            hash = 31 * hash + System.identityHashCode(item);
            hash = 31 * hash + Long.hashCode(GridEditor.readLong(item, "id", -1));
        }
        if (lastPreviewHash == hash && contents.size() == lastInfoCount && shownSize == lastInfoSize && !tiles.isEmpty()) {
            return;
        }
        lastPreviewHash = hash;
        lastInfoCount = contents.size();
        lastInfoSize = shownSize;

        Context ctx = folder.getContext();
        int cap = FreeGridMath.capacity(shownSize);
        hasCluster = FreeGridMath.needsCluster(shownSize, contents.size());
        int directCount = hasCluster ? Math.max(0, cap - 1) : Math.min(cap, contents.size());

        int cols = FreeGridMath.iconCols(shownSize);
        int rows = FreeGridMath.iconRows(shownSize);
        float pad = Math.min(targetW, targetH) * (rows == 1 || cols == 1 ? 0.12f : 0.085f);
        float gap = dp(ctx, cols >= 3 ? 6f : 8f);
        // Keep icons proportional to real sibling Xiaomi desktop icons without giant empty margins.
        float maxNativeIcon = Math.max(1f, Math.min(nativeBox.width(), nativeBox.height()) * (cols >= 3 && rows >= 2 ? 0.72f : 0.80f));

        while (tiles.size() < directCount) {
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setClipToOutline(true);
            cardView.addView(iv, new FrameLayout.LayoutParams(0, 0));
            tiles.add(new IconTile(iv));
        }

        for (int i = 0; i < tiles.size(); i++) {
            IconTile tile = tiles.get(i);
            if (i < directCount && i < contents.size()) {
                Object item = contents.get(i);
                Drawable d = readIcon(ctx, item);
                tile.view.setImageDrawable(d);
                tile.intent = readIntent(item);
                computeBalancedSlot(i, shownSize, targetW, targetH, pad, gap, maxNativeIcon, tmpRect);
                float slotSz = tmpRect[2] - tmpRect[0];
                tile.tx = (tmpRect[0] + tmpRect[2]) * 0.5f;
                tile.ty = (tmpRect[1] + tmpRect[3]) * 0.5f;
                tile.tsz = slotSz;
                tile.talpha = 1f;
                if (tile.sz[0] <= 1f) {
                    tile.cx[0] = tile.tx;
                    tile.cy[0] = tile.ty;
                }
                final float iconR = slotSz * 0.24f; // Matches Xiaomi continuous squircle icon corner.
                tile.view.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View v, Outline outline) {
                        outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), iconR);
                    }
                });
                tile.view.setVisibility(View.VISIBLE);
                tile.departing = false;
            } else {
                tile.departing = true;
                tile.tsz = 0f;
                tile.talpha = 0f;
            }
        }

        if (hasCluster && miniCluster != null) {
            computeBalancedSlot(directCount, shownSize, targetW, targetH, pad, gap, maxNativeIcon, tmpRect);
            final float cSize = tmpRect[2] - tmpRect[0];
            final float cR = cSize * 0.24f;
            boolean dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
            GradientDrawable clusterBg = new GradientDrawable();
            clusterBg.setCornerRadius(cR);
            clusterBg.setColor(dark ? 0x2FFFFFFF : 0x22000000);
            miniCluster.setBackground(clusterBg);
            miniCluster.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline outline) {
                    outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), cR);
                }
            });
            float inset = cSize * 0.13f;
            for (int m = 0; m < 4; m++) {
                ImageView mv = miniViews.get(m);
                if (directCount + m < contents.size()) {
                    Drawable md = readIcon(ctx, contents.get(directCount + m));
                    mv.setImageDrawable(md);
                    FreeGridMath.miniRect(m, inset, inset, cSize - inset * 2f, miniOut);
                    final int mw = Math.max(1, Math.round(miniOut[2] - miniOut[0]));
                    final float mr = mw * 0.24f;
                    mv.setOutlineProvider(new ViewOutlineProvider() {
                        @Override public void getOutline(View v, Outline outline) {
                            outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), mr);
                        }
                    });
                    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(mw, Math.max(1, Math.round(miniOut[3] - miniOut[1])));
                    lp.leftMargin = Math.round(miniOut[0]);
                    lp.topMargin = Math.round(miniOut[1]);
                    mv.setLayoutParams(lp);
                    mv.setVisibility(View.VISIBLE);
                } else {
                    mv.setVisibility(View.GONE);
                }
            }
            miniCluster.setVisibility(View.VISIBLE);
        } else if (miniCluster != null) {
            miniCluster.setVisibility(View.GONE);
        }
    }

    private void layoutAll() {
        ViewGroup page = pageRef.get();
        View folder = folderRef.get();
        if (!mounted || page == null || folder == null || cardView == null) return;

        if (dragging) {
            boolean nativeSize = previewSize <= FreeGridMath.SIZE_1X1;
            cardView.setAlpha(nativeSize ? 0f : 1f);
            folder.setAlpha(nativeSize ? savedFolderAlpha : 0f);
        } else cardView.setAlpha(1f);
        int cw = Math.max(1, Math.round(wSpr[0]));
        int ch = Math.max(1, Math.round(hSpr[0]));
        int cl = Math.round(cardLeft);
        int ct = Math.round(cardTop);

        cardView.measure(View.MeasureSpec.makeMeasureSpec(cw, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(ch, View.MeasureSpec.EXACTLY));
        cardView.layout(cl, ct, cl + cw, ct + ch);
        if (bgBlurView != null && cardView.getAlpha() > 0f) {
            bgBlurView.measure(View.MeasureSpec.makeMeasureSpec(cw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ch, View.MeasureSpec.EXACTLY));
            bgBlurView.layout(0, 0, cw, ch);
            syncCardBlur(folder.getContext(), cw, ch);
        }

        for (int i = 0; i < tiles.size(); i++) {
            IconTile t = tiles.get(i);
            int sz = Math.max(0, Math.round(t.sz[0]));
            int l = Math.round(t.cx[0] - sz * 0.5f);
            int top = Math.round(t.cy[0] - sz * 0.5f);
            if (t.view.getMeasuredWidth() != sz || t.view.isLayoutRequested()) t.view.measure(View.MeasureSpec.makeMeasureSpec(sz, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(sz, View.MeasureSpec.EXACTLY));
            t.view.layout(l, top, l + sz, top + sz);
            t.view.setAlpha(Math.max(0f, Math.min(1f, t.alpha[0])));
            if (t.departing && t.alpha[0] <= 0.02f) t.view.setVisibility(View.GONE);
        }

        if (hasCluster && miniCluster != null && miniCluster.getVisibility() == View.VISIBLE) {
            int shownSize = dragging && previewSize >= 0 ? previewSize : size;
            int directCount = Math.max(0, FreeGridMath.capacity(shownSize) - 1);
            int cols = FreeGridMath.iconCols(shownSize);
            int rows = FreeGridMath.iconRows(shownSize);
            float pad = Math.min(targetW, targetH) * (rows == 1 || cols == 1 ? 0.12f : 0.085f);
            float gap = dp(folder.getContext(), cols >= 3 ? 6f : 8f);
            float maxNative = Math.max(1f, Math.min(nativeBox.width(), nativeBox.height()) * (cols >= 3 && rows >= 2 ? 0.72f : 0.80f));
            computeBalancedSlot(directCount, shownSize, cw, ch, pad, gap, maxNative, tmpRect);
            int cSz = Math.max(1, Math.round(tmpRect[2] - tmpRect[0]));
            int mx = Math.round((tmpRect[0] + tmpRect[2] - cSz) * 0.5f);
            int my = Math.round((tmpRect[1] + tmpRect[3] - cSz) * 0.5f);
            miniCluster.measure(View.MeasureSpec.makeMeasureSpec(cSz, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(cSz, View.MeasureSpec.EXACTLY));
            miniCluster.layout(mx, my, mx + cSz, my + cSz);
        }

        if (titleView != null) {
            float gapPx = titleGapPx >= 0f ? titleGapPx : dp(folder.getContext(), 7f);
            float labelTop = ct + ch + gapPx;
            int tw = Math.max(cw, Math.round(dp(folder.getContext(), 70f)));
            int tl = cl + (cw - tw) / 2;
            int th = Math.round(dp(folder.getContext(), 22f));
            titleView.measure(View.MeasureSpec.makeMeasureSpec(tw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(th, View.MeasureSpec.EXACTLY));
            titleView.layout(tl, Math.round(labelTop), tl + tw, Math.round(labelTop) + th);
            titleView.setVisibility(dragging ? View.INVISIBLE : View.VISIBLE);
        }

        if (chromeOverlay != null) {
            if (chromeOverlay.getMeasuredWidth() != page.getWidth() || chromeOverlay.getMeasuredHeight() != page.getHeight())
                chromeOverlay.measure(View.MeasureSpec.makeMeasureSpec(page.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(page.getHeight(), View.MeasureSpec.EXACTLY));
            chromeOverlay.layout(0, 0, page.getWidth(), page.getHeight());
            chromeOverlay.invalidate();
        }
    }

    private void startSpring() {
        if (springRunning) return;
        springRunning = true;
        lastNs = 0L;
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void stopSpring() {
        if (!springRunning) return;
        springRunning = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        View folder = folderRef.get();
        if (folder == null || !mounted || !folder.isAttachedToWindow()) {
            springRunning = false;
            return;
        }
        float dt = lastNs == 0L ? 1f / 60f : Math.min(1f / 20f, (frameTimeNanos - lastNs) / 1e9f);
        lastNs = frameTimeNanos;

        boolean rest = true;
        rest &= FreeGridMath.springStep(leftSpr, anchorX, FreeGridMath.FOLDER_RESPONSE, FreeGridMath.FOLDER_DAMPING, dt);
        rest &= FreeGridMath.springStep(topSpr, anchorY, FreeGridMath.FOLDER_RESPONSE, FreeGridMath.FOLDER_DAMPING, dt);
        cardLeft = leftSpr[0];
        cardTop = topSpr[0];
        rest &= FreeGridMath.springStep(wSpr, targetW + pullW, FreeGridMath.FOLDER_RESPONSE, FreeGridMath.FOLDER_DAMPING, dt);
        rest &= FreeGridMath.springStep(hSpr, targetH + pullH, FreeGridMath.FOLDER_RESPONSE, FreeGridMath.FOLDER_DAMPING, dt);

        for (int i = tiles.size() - 1; i >= 0; i--) {
            IconTile t = tiles.get(i);
            rest &= FreeGridMath.springStep(t.cx, t.tx, FreeGridMath.ICON_RESPONSE, FreeGridMath.ICON_DAMPING, dt);
            rest &= FreeGridMath.springStep(t.cy, t.ty, FreeGridMath.ICON_RESPONSE, FreeGridMath.ICON_DAMPING, dt);
            rest &= FreeGridMath.springStep(t.sz, t.tsz, FreeGridMath.ICON_RESPONSE, FreeGridMath.ICON_DAMPING, dt);
            rest &= FreeGridMath.springStep(t.alpha, t.talpha, FreeGridMath.ICON_RESPONSE, FreeGridMath.ICON_DAMPING, dt);
        }

        layoutAll();
        if (!rest) Choreographer.getInstance().postFrameCallback(this);
        else springRunning = false;
    }

    private void applyCompactScale(View folder, boolean compact) {
        float target = compact ? 0.78f : 1f;
        if (folder.getScaleX() == target && folder.getScaleY() == target) return;
        folder.resetPivot();
        folder.setScaleX(target);
        folder.setScaleY(target);
    }

    private void mute(View folder) {
        if (muted) { if (folder.getAlpha() != 0f) folder.setAlpha(0f); return; }
        savedFolderAlpha = folder.getAlpha() > 0.05f ? folder.getAlpha() : 1f;
        folder.setAlpha(0f);
        muted = true;
    }

    private void unmute(View folder) {
        if (!muted) return;
        if (folder.getAlpha() == 0f) folder.setAlpha(savedFolderAlpha);
        muted = false;
    }

    private static Object readInfo(View folder) {
        try { return XposedHelpers.getObjectField(folder, "mInfo"); } catch (Throwable ignored) {}
        Object tag = folder.getTag();
        return tag != null && tag.getClass().getSimpleName().contains("FolderInfo") ? tag : null;
    }

    private static Drawable readIcon(Context ctx, Object item) {
        if (item == null) return null;
        try {
            Object d = XposedHelpers.getObjectField(item, "mIconDrawable");
            if (d instanceof Drawable dr && dr.getConstantState() != null) {
                return dr.getConstantState().newDrawable(ctx.getResources()).mutate();
            }
            if (d instanceof Drawable dr) return dr;
        } catch (Throwable ignored) {}
        try {
            Intent intent = readIntent(item);
            if (intent != null && intent.getComponent() != null) {
                return ctx.getPackageManager().getActivityIcon(intent.getComponent());
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Intent readIntent(Object item) {
        if (item == null) return null;
        try {
            Object r = XposedHelpers.callMethod(item, "getIntent");
            if (r instanceof Intent i) return i;
        } catch (Throwable ignored) {}
        try {
            Object f = XposedHelpers.getObjectField(item, "mIntent");
            if (f instanceof Intent i) return i;
        } catch (Throwable ignored) {}
        return null;
    }

    static float cellMetric(ViewGroup page, String field, float fallback) {
        try { return XposedHelpers.getIntField(page, field); }
        catch (Throwable ignored) { return fallback; }
    }

    private static float dp(Context ctx, float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    /** Resize grip and the snapped bounds, in the same coordinate space as the preview. */
    private final class ChromeOverlay extends View {
        private final Paint ghostFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ghostStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rc = new RectF(), arcRect = new RectF();

        ChromeOverlay(Context ctx) {
            super(ctx);
            ghostStroke.setStyle(Paint.Style.STROKE);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setShadowLayer(dp(ctx, 3f), 0f, dp(ctx, 1f), 0x66000000);
        }

        @Override protected void onDraw(Canvas c) {
            if (!mounted) return;
            Context ctx = getContext();
            float right = cardLeft + wSpr[0];
            float bottom = cardTop + hSpr[0];

            if (dragging) {
                rc.set(anchorX, anchorY, anchorX + ghostW, anchorY + ghostH);
                ghostFill.setColor(0x1EFFFFFF);
                ghostStroke.setColor(0x68FFFFFF);
                ghostStroke.setStrokeWidth(dp(ctx, 1.5f));
                c.drawRoundRect(rc, cardRadius, cardRadius, ghostFill);
                c.drawRoundRect(rc, cardRadius, cardRadius, ghostStroke);

            }

            if (editing || dragging) {
                float r = Math.min(cardRadius, dp(ctx, 22f));
                float inset = dp(ctx, 3.5f);
                arcRect.set(right - r * 2f - inset, bottom - r * 2f - inset, right - inset, bottom - inset);
                arcPaint.setColor(dragging ? Color.WHITE : 0xCCFFFFFF);
                arcPaint.setStrokeWidth(dp(ctx, dragging ? 3.8f : 3.0f));
                c.drawArc(arcRect, 14f, 62f, false, arcPaint);
            }
        }
    }
}

package dev.spider.hypermorph;

import android.animation.*;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.SparseIntArray;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import de.robv.android.xposed.*;
import static de.robv.android.xposed.XposedHelpers.*;

/**
 * OriginOS 7 Workbench Recents for HyperOS 3 on ruan.
 * - Pure floating 3D edge strip tucked seamlessly behind the commanding hero card.
 * - Independently scrollable side/top strip with momentum fling & subtle deck peek when > 5 tasks.
 * - Live in-Recents Side ↔ Top layout toggle pill with smooth 3D morph animation.
 * - Upright (0°) snapshot rotation & aspect-fit for mismatched-orientation tasks.
 * - Optimized hot paths: cached reflection handles, lock-free pose ring, cached icon badge state,
 *   and coarse-stepped elevation for silky 120 Hz motion.
 */
public final class RecentDeck {
    private static final String BASE = "com.miui.home.recents.", TAG = "HyperMorph.Recents";
    private static final String PREF_NAME = "hypermorph_workbench";
    private static final String PREF_LIVE_TOP = "live_top";
    private static final String PREF_BASE_TOP = "base_top";

    private static boolean warned, seen;
    private static boolean liveTop;
    /** 0f = Side strip, 1f = Top strip. Smoothly animated on toggle. */
    private static float topBlend;
    private static ValueAnimator morphAnimator;

    private static final DeckMath.Order order = new DeckMath.Order();
    private static int generation;
    private static int cascade = -1;
    private static ValueAnimator stripAnimator;
    private static final DecelerateInterpolator STRIP_DECEL = new DecelerateInterpolator(2.2f);
    private static final DecelerateInterpolator MORPH_DECEL = new DecelerateInterpolator(2.4f);

    private static final int BLUR_TAG = 0x7e427181;
    private static final int WATCH_TAG = 0x7e427182;
    private static final int HEADER_TAG = 0x7e427183;
    private static final int ICON_TAG = 0x7e427184;
    private static final int POSE_TAG = 0x7e427185;
    private static final int OWNER_TAG = 0x7e427186;
    private static final int BADGE_TAG = 0x7e427187;
    private static final int TOGGLE_TAG = 0x7e427188;
    private static final int THUMB_TAG = 0x7e427189;
    private static final long MORPH_FALLBACK_MS = 280L;
    private static final long MORPH_MAX_MS = 900L;

    private static final int RING_SIZE = 128;
    private static final Object[] poseKeys = new Object[RING_SIZE];
    private static final CardPose[] poseVals = new CardPose[RING_SIZE];
    private static int poseCursor;
    private static Object activeScratchTransform;
    static {
        for (int i = 0; i < RING_SIZE; i++) poseVals[i] = new CardPose();
    }

    private static CardPose acquirePose(Object transform) {
        for (int i = 0; i < RING_SIZE; i++) {
            if (poseKeys[i] == transform) return poseVals[i];
        }
        int slot = poseCursor;
        poseCursor = (slot + 1) % RING_SIZE;
        poseKeys[slot] = transform;
        return poseVals[slot];
    }

    private static CardPose findPose(Object transform) {
        for (int i = 0; i < RING_SIZE; i++) {
            if (poseKeys[i] == transform) return poseVals[i];
        }
        return null;
    }

    private static final class CardPose {
        float prominence = 1f;
        float rotX;
        float rotY;
        float folded;
        float elev;
        boolean active;
        // Phase-locked 3D <-> 2D morph state used during animated relayouts (e.g. single-task dismiss).
        boolean morphing;
        int morphAxis; // 0=centerX, 1=centerY, 2=width, 3=height, 4=time fallback
        long morphStartMs;
        float startCoord, endCoord;
        float startProm, startRotX, startRotY, startFolded, startElev;
        float endProm, endRotX, endRotY, endFolded, endElev;

        void set(float prominence, float rotX, float rotY, float folded, boolean active) {
            this.prominence = prominence;
            this.rotX = rotX;
            this.rotY = rotY;
            this.folded = folded;
            this.active = active;
        }

        void copyFrom(CardPose other) {
            set(other.prominence, other.rotX, other.rotY, other.folded, other.active);
            this.morphing = false;
        }

        void startMorph(View v, RectF toRect, CardPose target, float targetElev, long nowMs) {
            float sW = v.getWidth(), sH = v.getHeight();
            float sX = v.getLeft() + sW * .5f, sY = v.getTop() + sH * .5f;
            float eW = toRect.width(), eH = toRect.height();
            float eX = toRect.centerX(), eY = toRect.centerY();

            startProm = prominence;
            startFolded = folded;
            startRotX = v.getRotationX();
            startRotY = v.getRotationY();
            startElev = v.getElevation();

            endProm = target.prominence;
            endFolded = target.folded;
            endRotX = target.rotX;
            endRotY = target.rotY;
            endElev = targetElev;
            active = target.active;

            float dx = Math.abs(eX - sX);
            float dy = Math.abs(eY - sY);
            float dw = Math.abs(eW - sW);
            float dh = Math.abs(eH - sH);
            float best = Math.max(Math.max(dx, dy), Math.max(dw, dh));
            if (best < 2f) {
                morphAxis = 4;
                startCoord = 0f;
                endCoord = 1f;
            } else if (dh >= dw && dh >= dy && dh >= dx) {
                morphAxis = 3;
                startCoord = sH;
                endCoord = eH;
            } else if (dw >= dy && dw >= dx) {
                morphAxis = 2;
                startCoord = sW;
                endCoord = eW;
            } else if (dy >= dx) {
                morphAxis = 1;
                startCoord = sY;
                endCoord = eY;
            } else {
                morphAxis = 0;
                startCoord = sX;
                endCoord = eX;
            }
            morphStartMs = nowMs;
            morphing = true;
            // Hold current visual state cleanly on frame 0 until LTRB animator starts stepping.
            prominence = startProm;
            folded = startFolded;
            rotX = startRotX;
            rotY = startRotY;
            elev = startElev;
        }

        float stepMorph(View v, long nowMs) {
            long elapsed = Math.max(0L, nowMs - morphStartMs);
            float t;
            boolean done;
            if (morphAxis == 4) {
                float raw = Math.min(1f, (float) elapsed / MORPH_FALLBACK_MS);
                t = DeckMath.exchangeEase(raw);
                done = raw >= 1f;
            } else {
                float cur = switch (morphAxis) {
                    case 0 -> v.getLeft() + v.getWidth() * .5f;
                    case 1 -> v.getTop() + v.getHeight() * .5f;
                    case 2 -> v.getWidth();
                    default -> v.getHeight();
                };
                t = DeckMath.morphProgress(startCoord, endCoord, cur);
                done = elapsed > MORPH_MAX_MS || (elapsed > 80L && Math.abs(cur - endCoord) < 1f);
            }
            if (done) {
                prominence = endProm;
                folded = endFolded;
                rotX = endRotX;
                rotY = endRotY;
                elev = endElev;
                morphing = false;
                return 1f;
            }
            prominence = DeckMath.mix(startProm, endProm, t);
            folded = DeckMath.mix(startFolded, endFolded, t);
            rotX = DeckMath.mix(startRotX, endRotX, t);
            rotY = DeckMath.mix(startRotY, endRotY, t);
            elev = DeckMath.mix(startElev, endElev, t);
            return t;
        }
    }

    private static final class BadgeCache {
        int lastViewW, lastViewH;
        float lastBlend = -1f;
        float headerH;
        int bLeft, bTop, bSize, bAlpha = -1;
        int cX, cY, cR;
    }

    private static final class StripTouch {
        boolean armed;
        boolean dragging;
        float downX, downY, downScroll;
        int slop;
        VelocityTracker velocity;
        float lastActualHeroW = .76f;

        void releaseVelocity() {
            if (velocity != null) {
                velocity.recycle();
                velocity = null;
            }
        }
    }

    private static final StripTouch stripTouch = new StripTouch();

    /**
     * Minimal frosted OriginOS-style Side ↔ Top toggle pill mounted in RecentsContainer.
     * Draws a crisp vector icon directly on Canvas with zero resource dependencies.
     */
    private static final class LayoutTogglePill extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphDim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final RectF sub = new RectF();
        private final float dp;

        LayoutTogglePill(Context ctx) {
            super(ctx);
            dp = ctx.getResources().getDisplayMetrics().density;
            bg.setStyle(Paint.Style.FILL);
            bg.setColor(0x881B1D21);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1f, dp * .9f));
            stroke.setColor(0x30FFFFFF);
            glyph.setStyle(Paint.Style.FILL);
            glyph.setColor(0xEAFFFFFF);
            glyphDim.setStyle(Paint.Style.FILL);
            glyphDim.setColor(0x70FFFFFF);
            setContentDescription("Switch Workbench layout");
            setClickable(true);
            setFocusable(true);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h * .5f;
            float inset = stroke.getStrokeWidth() * .5f;
            box.set(inset, inset, w - inset, h - inset);
            canvas.drawRoundRect(box, r, r, bg);
            canvas.drawRoundRect(box, r, r, stroke);

            // Show the TARGET layout icon so tapping feels immediately intuitive.
            boolean showTopIcon = !liveTop;
            float iw = dp * 19f, ih = dp * 14f;
            float ix = (w - iw) * .5f, iy = (h - ih) * .5f;
            float cr = dp * 2f;

            if (showTopIcon) {
                // 3 mini top bars + large bottom window
                float barH = dp * 3.5f, gap = dp * 1.8f;
                float barW = (iw - gap * 2f) / 3f;
                for (int i = 0; i < 3; i++) {
                    float bx = ix + i * (barW + gap);
                    sub.set(bx, iy, bx + barW, iy + barH);
                    canvas.drawRoundRect(sub, dp * 1f, dp * 1f, glyphDim);
                }
                sub.set(ix, iy + barH + dp * 2f, ix + iw, iy + ih);
                canvas.drawRoundRect(sub, cr, cr, glyph);
            } else {
                // 3 mini left bars + large right window
                float barW = dp * 4f, gap = dp * 1.7f;
                float barH = (ih - gap * 2f) / 3f;
                for (int i = 0; i < 3; i++) {
                    float by = iy + i * (barH + gap);
                    sub.set(ix, by, ix + barW, by + barH);
                    canvas.drawRoundRect(sub, dp * 1f, dp * 1f, glyphDim);
                }
                sub.set(ix + barW + dp * 2.2f, iy, ix + iw, iy + ih);
                canvas.drawRoundRect(sub, cr, cr, glyph);
            }
        }
    }

    // Cached reflection handles populated once in install().
    private static Field fRect, fVisible, fAlpha, fTransZ;
    private static Field fStackRect, fTaskRectF, fFirstRectF, fNumTasks, fHGap, fTaskIndexMap;
    private static Field fLayoutAlgo, fIsShowingMenu, fDeleteAllAnim, fStackScroller;
    private static Field fFlingDownX, fFlingDownScrollP, fScrollerAlgo;
    private static Field fThumbTask, fBitmapShader, fTaskIcon, fTaskKey, fKeyId;
    private static Field fInfoRot, fInfoPivotX, fInfoPivotY, fInfoWRot, fInfoHRot, fInfoScale, fInfoWScaled, fInfoHScaled;
    private static Field fThStack, fThTasks, fThCurTransforms, fThFinalTransforms, fThTmpTransform;
    private static Method mKeyPkg, mHeaderHeight, mScrollPGap, mGetStackScroll, mAnimateScroll;
    private static Method mDeltaPForX, mXForDeltaP, mIsTouchInView, mGetTask, mSplitSelect, mRelayout, mIsImmediate, mIsIgnoredTask;
    private static Object immediateProps;

    private static Field reqField(Class<?> cls, String name) {
        Field f = findField(cls, name);
        f.setAccessible(true);
        return f;
    }

    private static Method optMethod(Class<?> cls, String name, Class<?>... args) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, args);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    private static void syncInitialTopPref(Context ctx, boolean baseTop) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            boolean prevBase = sp.getBoolean(PREF_BASE_TOP, baseTop);
            if (!sp.contains(PREF_LIVE_TOP) || prevBase != baseTop) {
                liveTop = baseTop;
                sp.edit().putBoolean(PREF_BASE_TOP, baseTop).putBoolean(PREF_LIVE_TOP, baseTop).apply();
            } else {
                liveTop = sp.getBoolean(PREF_LIVE_TOP, baseTop);
            }
            topBlend = liveTop ? 1f : 0f;
        } catch (Throwable ignored) {}
    }

    private static void persistLiveTop(Context ctx, boolean value) {
        try {
            ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
               .edit().putBoolean(PREF_LIVE_TOP, value).apply();
        } catch (Throwable ignored) {}
    }

    private static void stopStripAnim() {
        if (stripAnimator != null) {
            stripAnimator.cancel();
            stripAnimator = null;
        }
    }

    private static void stopMorphAnim() {
        if (morphAnimator != null) {
            morphAnimator.cancel();
            morphAnimator = null;
        }
    }

    private static void refreshStack(ViewGroup stack) {
        if (mRelayout != null && immediateProps != null) {
            try {
                mRelayout.invoke(stack, immediateProps);
                return;
            } catch (Throwable ignored) {}
        }
        stack.requestLayout();
    }

    private static void toggleLayoutMode(ViewGroup stack, View pill) {
        stopStripAnim();
        stopMorphAnim();
        order.cancel();
        liveTop = !liveTop;
        persistLiveTop(stack.getContext(), liveTop);
        if (pill != null) pill.invalidate();
        float target = liveTop ? 1f : 0f;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            topBlend = target;
            refreshStack(stack);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(topBlend, target);
        anim.setDuration(360L);
        anim.setInterpolator(MORPH_DECEL);
        anim.addUpdateListener(a -> {
            topBlend = (float) a.getAnimatedValue();
            refreshStack(stack);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (morphAnimator == anim) morphAnimator = null;
                topBlend = target;
                refreshStack(stack);
            }
        });
        morphAnimator = anim;
        anim.start();
    }

    private static void animateStripTo(ViewGroup stack, float target, long durationMs) {
        stopStripAnim();
        float start = order.stripScroll();
        if (Math.abs(target - start) < .002f || !ValueAnimator.areAnimatorsEnabled() || durationMs <= 0) {
            order.setStripScroll(target);
            refreshStack(stack);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(start, target);
        anim.setDuration(durationMs);
        anim.setInterpolator(STRIP_DECEL);
        anim.addUpdateListener(a -> {
            order.setStripScroll((float) a.getAnimatedValue());
            refreshStack(stack);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (stripAnimator == anim) stripAnimator = null;
            }
        });
        stripAnimator = anim;
        anim.start();
    }

    private static boolean inStripZone(ViewGroup stack, float x, float y, boolean top) {
        int w = stack.getWidth(), h = stack.getHeight();
        if (w == 0 || h == 0) return false;
        if (top) return y < h * .24f;
        boolean wide = w > h;
        float heroLeft = DeckMath.x(0f, Math.max(2, order.count()), false, wide, true) - stripTouch.lastActualHeroW * .5f;
        return x < w * Math.max(.22f, heroLeft);
    }

    private static boolean canScrollStrip(ViewGroup stack, Class<?> horizontal) {
        try {
            Object algo = fLayoutAlgo.get(stack);
            if (!horizontal.isInstance(algo) || fIsShowingMenu.getBoolean(stack) || fDeleteAllAnim.getBoolean(stack)) {
                return false;
            }
            if (mSplitSelect != null && stack.getParent() instanceof View parent &&
                Boolean.TRUE.equals(mSplitSelect.invoke(parent))) {
                return false;
            }
            int count = fNumTasks.getInt(algo);
            order.check(count);
            return count > 5;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void preview(View view, boolean hide) {
        boolean applied = view.getTag(BLUR_TAG) != null;
        if (hide == applied) return;
        if (hide) {
            float radius = view.getResources().getDisplayMetrics().density * 18;
            view.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
            view.setTag(BLUR_TAG, Boolean.TRUE);
        } else {
            view.setRenderEffect(null);
            view.setTag(BLUR_TAG, null);
        }
    }

    private static boolean selected(Object task, Set<String> privacy) {
        if (task == null || mKeyPkg == null) return false;
        try {
            Object key = fTaskKey.get(task);
            return key != null && privacy.contains(mKeyPkg.invoke(key));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private interface Work { void run(XC_MethodHook.MethodHookParam p) throws Throwable; }

    private static void hook(Class<?> type, String method, Work work) {
        XposedBridge.hookAllMethods(type, method, new XC_MethodHook() {
            protected void afterHookedMethod(MethodHookParam p) {
                if (p.hasThrowable()) return;
                try {
                    work.run(p);
                } catch (Throwable e) {
                    if (!warned) { warned = true; Log.w(TAG, method, e); }
                }
            }
        });
    }

    private static boolean focusSide(View card, Class<?> horizontal) {
        if (!(card.getParent() instanceof ViewGroup stack)) return false;
        boolean wide = stack.getWidth() > stack.getHeight();
        boolean top = liveTop;
        if (card.getWidth() > stack.getWidth() * (DeckMath.fraction(top, wide) * .56f)) return false;
        if (card.getAlpha() < .35f) return false;
        try {
            Object algorithm = fLayoutAlgo.get(stack);
            if (!horizontal.isInstance(algorithm) || fIsShowingMenu.getBoolean(stack) ||
                fDeleteAllAnim.getBoolean(stack) ||
                card.getContext().getSystemService(android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled()) {
                return false;
            }
            if (mSplitSelect != null && stack.getParent() instanceof View parent &&
                Boolean.TRUE.equals(mSplitSelect.invoke(parent))) {
                return false;
            }
            if (mGetTask == null || mScrollPGap == null || mGetStackScroll == null || mAnimateScroll == null) return false;
            Object task = mGetTask.invoke(card);
            Object key = fTaskKey.get(task);
            int index = ((SparseIntArray) fTaskIndexMap.get(algorithm)).get(fKeyId.getInt(key), -1);
            if (index < 0) return false;
            Object scroll = fStackScroller.get(stack);
            float step = (float) mScrollPGap.invoke(algorithm);
            if (!(step > 0)) return false;
            float current = -(float) mGetStackScroll.invoke(scroll) / step;
            int start = Math.round(current);
            if (Math.abs(current - start) > .08f) return true;
            stopStripAnim();
            order.check(fNumTasks.getInt(algorithm));
            order.setStripScroll(order.clampStripScroll(order.stripScroll()));
            if (!order.begin(start, index)) return false;
            int id = ++generation;
            Runnable finish = () -> { if (id == generation) order.finish(); };
            try {
                mAnimateScroll.invoke(scroll, -index * step, ValueAnimator.areAnimatorsEnabled() ? 380 : 0, finish);
                stack.postDelayed(finish, Math.max(680L, (long) (560 * ValueAnimator.getDurationScale())));
            } catch (Throwable error) {
                order.cancel();
                throw error;
            }
            Log.d(TAG, "Side card centred");
            return true;
        } catch (Throwable e) {
            if (!warned) { warned = true; Log.w(TAG, "Card focus", e); }
            return false;
        }
    }

    private static void applyVisuals(View v, float rotX, float rotY, float prominence, float cachedCam) {
        if (Math.abs(rotX) > .01f || Math.abs(rotY) > .01f) {
            if (Float.compare(v.getCameraDistance(), cachedCam) != 0) v.setCameraDistance(cachedCam);
        }
        if (Math.abs(v.getRotationY() - rotY) > .01f) v.setRotationY(rotY);
        if (Math.abs(v.getRotationX() - rotX) > .01f) v.setRotationX(rotX);

        if (v.getTag(HEADER_TAG) instanceof View header) {
            float hAlpha = DeckMath.clamp01((prominence - .42f) / .48f);
            if (Math.abs(header.getAlpha() - hAlpha) > .02f) header.setAlpha(hAlpha);
            float scale = DeckMath.mix(.92f, 1f, prominence);
            if (Math.abs(header.getScaleX() - scale) > .01f) {
                header.setPivotX(0f);
                header.setPivotY(header.getHeight());
                header.setScaleX(scale);
                header.setScaleY(scale);
            }
        }
    }

    private static Class<?> type(ClassLoader cl, String name) { return findClass(BASE + name, cl); }

    private static Drawable loadTaskIcon(View v, Object task) {
        Drawable icon = (Drawable) v.getTag(ICON_TAG);
        if (icon == null && task != null) {
            try {
                Object raw = fTaskIcon.get(task);
                if (raw instanceof Drawable drawable && drawable.getConstantState() != null) {
                    icon = drawable.getConstantState().newDrawable(v.getResources()).mutate();
                    v.setTag(ICON_TAG, icon);
                }
            } catch (Throwable ignored) {}
        }
        return icon;
    }

    public static volatile boolean installed;
    public static volatile String lastError = "";

    public static void install(ClassLoader cl, boolean deck, boolean defaultTop, Set<String> privacy) {
        installed = false;
        lastError = "";
        liveTop = defaultTop;
        topBlend = defaultTop ? 1f : 0f;

        Class<?> taskModel = findClass("com.android.systemui.shared.recents.model.Task", cl);
        Class<?> keyModel = findClass("com.android.systemui.shared.recents.model.Task$TaskKey", cl);
        fTaskKey = reqField(taskModel, "key");
        fTaskIcon = reqField(taskModel, "icon");
        fKeyId = reqField(keyModel, "id");
        mKeyPkg = optMethod(keyModel, "getPackageName");

        if (!privacy.isEmpty()) {
            hook(taskModel, "isBlurThumbnail", p -> {
                if (!Boolean.TRUE.equals(p.getResult()) && selected(p.thisObject, privacy)) p.setResult(true);
            });
            Class<?> thumbnail = findClassIfExists(BASE + "views.TaskViewThumbnail", cl);
            if (thumbnail != null) {
                hook(thumbnail, "bindToTask", p -> preview((View) p.thisObject, selected(p.args[0], privacy)));
                hook(thumbnail, "unbindFromTask", p -> preview((View) p.thisObject, false));
            }
        }
        if (!deck) return;

        Class<?> horizontal = type(cl, "views.TaskStackViewsAlgorithmHorizontal");
        Class<?> base = type(cl, "views.TaskStackLayoutAlgorithm");
        Class<?> scroller = findClassIfExists(BASE + "views.TaskStackViewHorizontalScroller", cl);
        Class<?> padConfig = findClassIfExists(BASE + "layoutConfig.PadHorizontalScrollConfig", cl);
        Class<?> phoneConfig = findClassIfExists(BASE + "layoutConfig.PhoneHorizontalScrollConfig", cl);
        Class<?> layoutStyle = findClassIfExists(BASE + "TaskStackViewLayoutStyle", cl);
        Class<?> style = findClassIfExists(BASE + "TaskStackViewLayoutStyleHorizontal", cl);
        Class<?> transform = type(cl, "views.TaskViewTransform");
        Class<?> taskView = type(cl, "views.TaskView");
        Class<?> stackView = type(cl, "views.TaskStackView");
        Class<?> recentsView = findClassIfExists(BASE + "views.RecentsView", cl);
        Class<?> recentsContainer = findClassIfExists(BASE + "views.RecentsContainer", cl);
        Class<?> thumb = findClassIfExists(BASE + "views.TaskViewThumbnail", cl);

        // Phone ROMs default to Vertical Recents (style=0). Force Horizontal (style=1) so Workbench activates out of the box.
        if (layoutStyle != null) {
            try {
                XposedBridge.hookAllMethods(layoutStyle, "create", new XC_MethodHook() {
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (p.args.length >= 1 && p.args[0] instanceof Integer v && v != 1) p.args[0] = 1;
                    }
                });
            } catch (Throwable t) {
                Log.w(TAG, "Layout style override unavailable", t);
            }
        }

        fRect = reqField(transform, "rect");
        fVisible = reqField(transform, "visible");
        fAlpha = reqField(transform, "alpha");
        fTransZ = reqField(transform, "translationZ");

        fStackRect = reqField(base, "mTaskStackViewRect");
        fTaskRectF = reqField(base, "mTaskViewRectF");
        fFirstRectF = reqField(base, "mFirstTaskRectF");
        fNumTasks = reqField(base, "mNumStackTasks");
        fHGap = reqField(base, "mHorizontalGap");
        fTaskIndexMap = reqField(base, "mTaskIndexMap");

        fLayoutAlgo = reqField(stackView, "mLayoutAlgorithm");
        fIsShowingMenu = reqField(stackView, "mIsShowingMenu");
        fDeleteAllAnim = reqField(stackView, "mDeleteAllTasksAnimating");
        fStackScroller = reqField(stackView, "mStackScroller");

        if (scroller != null) {
            try {
                fFlingDownX = reqField(scroller, "mFlingDownX");
                fFlingDownScrollP = reqField(scroller, "mFlingDownScrollP");
                fScrollerAlgo = reqField(scroller, "mLayoutAlgorithm");
                mGetStackScroll = optMethod(scroller, "getStackScroll");
                mAnimateScroll = optMethod(scroller, "animateScroll", float.class, int.class, Runnable.class);
            } catch (Throwable t) {
                fFlingDownX = fFlingDownScrollP = fScrollerAlgo = null;
                Log.w(TAG, "Horizontal scroller fields unavailable", t);
            }
        }

        boolean thumbReady = false;
        if (thumb != null) {
            try {
                fThumbTask = reqField(thumb, "mTask");
                fBitmapShader = reqField(thumb, "mBitmapShader");
                mHeaderHeight = optMethod(thumb, "getTaskViewHeaderHeight");
                thumbReady = true;
            } catch (Throwable t) {
                Log.w(TAG, "Thumbnail badge fields unavailable", t);
            }
        }

        // Keep landscape snapshots upright inside portrait cards (and vice versa).
        if (thumb != null) try {
            Class<?> drawInfo = type(cl, "views.TaskViewThumbnail$BitmapShaderDrawInfo");
            fInfoRot = reqField(drawInfo, "mRotateDegree");
            fInfoPivotX = reqField(drawInfo, "mPivotX");
            fInfoPivotY = reqField(drawInfo, "mPivotY");
            fInfoWRot = reqField(drawInfo, "mWidthAfterRotation");
            fInfoHRot = reqField(drawInfo, "mHeightAfterRotation");
            fInfoScale = reqField(drawInfo, "mScale");
            fInfoWScaled = reqField(drawInfo, "mWidthAfterRotationAndScale");
            fInfoHScaled = reqField(drawInfo, "mHeightAfterRotationAndScale");

            hook(thumb, "updateRotation", p -> {
                Object info = p.args[0];
                Rect bmpRect = p.args[3] instanceof Rect br ? br : null;
                if (info == null || bmpRect == null || bmpRect.isEmpty()) return;
                if (fInfoRot.getInt(info) != 0) {
                    fInfoRot.setInt(info, 0);
                    fInfoPivotX.setFloat(info, 0f);
                    fInfoPivotY.setFloat(info, 0f);
                    fInfoWRot.setFloat(info, bmpRect.width());
                    fInfoHRot.setFloat(info, bmpRect.height());
                }
            });

            hook(thumb, "updateScale", p -> {
                Object info = p.args[0];
                RectF cardRect = p.args[1] instanceof RectF rf ? rf : null;
                Rect bmpRect = p.args[3] instanceof Rect br ? br : null;
                if (info == null || cardRect == null || cardRect.isEmpty() || bmpRect == null || bmpRect.isEmpty()) return;
                if (fInfoRot.getInt(info) != 0) return;
                float bw = bmpRect.width(), bh = bmpRect.height();
                float rw = cardRect.width(), rh = cardRect.height();
                if ((bw > bh) != (rw > rh)) {
                    float fit = Math.min(rw / bw, rh / bh);
                    fInfoScale.setFloat(info, fit);
                    fInfoWScaled.setFloat(info, bw * fit);
                    fInfoHScaled.setFloat(info, bh * fit);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "Upright snapshot hook unavailable", t);
        }

        Class<?> touchHandler = findClassIfExists(BASE + "views.TaskStackViewTouchHandler", cl);
        boolean touchMorphReady = false;
        if (touchHandler != null) {
            try {
                fThStack = reqField(touchHandler, "mTaskStackView");
                fThTasks = reqField(touchHandler, "mCurrentTasks");
                fThCurTransforms = reqField(touchHandler, "mCurrentTaskTransforms");
                fThFinalTransforms = reqField(touchHandler, "mFinalTaskTransforms");
                fThTmpTransform = reqField(touchHandler, "mTmpTransform");
                touchMorphReady = true;
            } catch (Throwable t) {
                Log.w(TAG, "Dismiss morph fields unavailable", t);
            }
        }

        mScrollPGap = optMethod(base, "getScrollPGap");
        mDeltaPForX = optMethod(base, "getDeltaPForX", float.class, float.class);
        mXForDeltaP = optMethod(base, "getXForDeltaP", float.class, float.class);
        mIsTouchInView = optMethod(stackView, "isTouchPointInView", float.class, float.class, taskView);
        mGetTask = optMethod(taskView, "getTask");
        mSplitSelect = recentsView != null ? optMethod(recentsView, "isInSplitSelectState") : null;
        mIsIgnoredTask = optMethod(stackView, "isIgnoredTask", taskModel);
        try {
            Class<?> animProps;
            try {
                animProps = findClass("com.android.systemui.shared.recents.utilities.AnimationProps", cl);
            } catch (Throwable ignored) {
                animProps = type(cl, "views.AnimationProps");
            }
            mIsImmediate = optMethod(animProps, "isImmediate");
            Field fImm = reqField(animProps, "IMMEDIATE");
            immediateProps = fImm.get(null);
            mRelayout = optMethod(stackView, "relayoutTaskViews", animProps);
        } catch (Throwable ignored) {}

        for (Method m : base.getDeclaredMethods()) {
            if (m.getName().equals("getTaskViewTransform") || m.getName().equals("initialize")) {
                dev.spider.hypermorph.fx.xp.XposedBridge.deoptimizeMethod(m);
            }
        }
        for (Method m : horizontal.getDeclaredMethods()) {
            if (m.getName().startsWith("calculateTaskViewOffset")) {
                dev.spider.hypermorph.fx.xp.XposedBridge.deoptimizeMethod(m);
            }
        }

        // Remember default setting on install; live toggle pill attaches lazily from Rail
        // (guaranteed to run regardless of whether RecentsContainer overrides onAttachedToWindow).

        if (padConfig != null) {
            try { hook(padConfig, "getCustomNum", p -> p.setResult(1)); } catch (Throwable ignored) {}
        }
        if (phoneConfig != null) {
            try { hook(phoneConfig, "getCustomNum", p -> p.setResult(1)); } catch (Throwable ignored) {}
        }

        hook(base, "initTaskViewRect", p -> {
            Object a = p.thisObject;
            if (!horizontal.isInstance(a)) return;
            Rect bounds = (Rect) fStackRect.get(a);
            RectF r = (RectF) fTaskRectF.get(a);
            if (bounds.isEmpty() || r.isEmpty()) return;
            boolean wide = bounds.width() > bounds.height();
            float aspect = r.height() / r.width();
            float w = DeckMath.heroWidth(bounds.width(), bounds.height(), aspect, liveTop, wide);
            float h = DeckMath.heroHeight(bounds.width(), bounds.height(), aspect, liveTop, wide);
            r.right = r.left + w;
            r.bottom = r.top + h;
            ((RectF) fFirstRectF.get(a)).set(r);
        });

        hook(horizontal, "calculateMinScrollP", p -> {
            if (mScrollPGap == null) return;
            int n = fNumTasks.getInt(p.thisObject);
            float step = (float) mScrollPGap.invoke(p.thisObject);
            if (step > 0 && Float.isFinite(step)) p.setResult(-Math.max(0, n - 1) * step);
        });

        // Independent vertical (side mode) or horizontal (top mode) strip scrolling with momentum fling.
        XposedBridge.hookAllMethods(stackView, "onInterceptTouchEvent", new XC_MethodHook() {
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!(p.args[0] instanceof MotionEvent ev)) return;
                ViewGroup stack = (ViewGroup) p.thisObject;
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    stripTouch.dragging = false;
                    stripTouch.releaseVelocity();
                    boolean top = liveTop;
                    stripTouch.armed = canScrollStrip(stack, horizontal) && inStripZone(stack, ev.getX(), ev.getY(), top);
                    if (stripTouch.armed) {
                        stopStripAnim();
                        stripTouch.downX = ev.getX();
                        stripTouch.downY = ev.getY();
                        stripTouch.downScroll = order.stripScroll();
                        stripTouch.slop = ViewConfiguration.get(stack.getContext()).getScaledTouchSlop();
                        stripTouch.velocity = VelocityTracker.obtain();
                        stripTouch.velocity.addMovement(ev);
                    }
                    return;
                }
                if (!stripTouch.armed) return;
                if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP || ev.getPointerCount() > 1) {
                    stripTouch.armed = false;
                    stripTouch.dragging = false;
                    stripTouch.releaseVelocity();
                    return;
                }
                if (action == MotionEvent.ACTION_MOVE) {
                    if (stripTouch.velocity != null) stripTouch.velocity.addMovement(ev);
                    boolean top = liveTop;
                    float dx = ev.getX() - stripTouch.downX;
                    float dy = ev.getY() - stripTouch.downY;
                    float primary = top ? Math.abs(dx) : Math.abs(dy);
                    float cross = top ? Math.abs(dy) : Math.abs(dx);
                    if (primary > stripTouch.slop && primary > cross * 1.15f) {
                        stripTouch.dragging = true;
                        if (stack.getParent() != null) stack.getParent().requestDisallowInterceptTouchEvent(true);
                        p.setResult(true);
                    } else if (cross > stripTouch.slop && cross > primary * 1.25f) {
                        stripTouch.armed = false;
                        stripTouch.releaseVelocity();
                    }
                }
            }
        });

        XposedBridge.hookAllMethods(stackView, "onTouchEvent", new XC_MethodHook() {
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!stripTouch.dragging || !(p.args[0] instanceof MotionEvent ev)) return;
                ViewGroup stack = (ViewGroup) p.thisObject;
                int action = ev.getActionMasked();
                boolean top = liveTop;
                if (stripTouch.velocity != null) stripTouch.velocity.addMovement(ev);
                boolean wide = stack.getWidth() > stack.getHeight();
                float stepPx = top
                    ? Math.max(1f, stack.getWidth() * DeckMath.xStep(wide))
                    : Math.max(1f, stack.getHeight() * DeckMath.yStep(wide));
                if (action == MotionEvent.ACTION_MOVE) {
                    float delta = top ? (ev.getX() - stripTouch.downX) : (ev.getY() - stripTouch.downY);
                    order.setStripScroll(order.rubberBand(stripTouch.downScroll - delta / stepPx));
                    refreshStack(stack);
                    p.setResult(true);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    float velSlots = 0f;
                    if (action == MotionEvent.ACTION_UP && stripTouch.velocity != null) {
                        stripTouch.velocity.computeCurrentVelocity(1000);
                        float vPx = top ? stripTouch.velocity.getXVelocity() : stripTouch.velocity.getYVelocity();
                        velSlots = -vPx / stepPx;
                    }
                    stripTouch.armed = false;
                    stripTouch.dragging = false;
                    stripTouch.releaseVelocity();
                    float projected = order.stripScroll() + velSlots * .22f;
                    float target = order.clampStripScroll(Math.round(projected));
                    long dur = Math.max(180L, Math.min(460L, (long) (240 + Math.abs(target - order.stripScroll()) * 65)));
                    animateStripTo(stack, target, dur);
                    p.setResult(true);
                }
            }
        });

        hook(horizontal, "getTaskViewTransform", p -> {
            if (p.args.length != 3 || !(p.args[0] instanceof Integer index)) return;
            Object a = p.thisObject, t = p.args[2];
            Rect bounds = (Rect) fStackRect.get(a);
            RectF r = (RectF) fRect.get(t);
            if (bounds.isEmpty() || r.isEmpty()) return;

            float step = 1f + fHGap.getFloat(a) / r.width();
            int count = fNumTasks.getInt(a);
            float pos = -(float) p.args[1] / step;
            if (!Float.isFinite(pos) || count < 1 || index < 0 || index >= count) return;

            float position = Math.max(0, Math.min(count - 1, pos));
            order.check(count);
            if (count <= 5 && order.stripScroll() != 0f) order.setStripScroll(0f);

            boolean direct = order.exchanging(position);
            int focus = direct ? order.from() : (int) position;
            int next = direct ? order.to() : Math.min(count - 1, focus + 1);
            float rawF = direct ? order.progress(position) : position - focus;
            float f = direct ? DeckMath.exchangeEase(rawF) : DeckMath.ease(rawF);

            float from = direct ? order.exchangeRelSlot(index, false) : order.relSlot(index, focus);
            float to = direct ? order.exchangeRelSlot(index, true) : order.relSlot(index, next);

            CardPose pose = acquirePose(t);
            if (Float.isNaN(from) && Float.isNaN(to)) {
                fVisible.setBoolean(t, false);
                fAlpha.setFloat(t, 0f);
                pose.set(0f, 0f, 0f, 1f, false);
                return;
            }

            boolean isFromHero = index == focus;
            boolean isToHero = index == next;

            float fromA = DeckMath.stripAlpha(from, isFromHero);
            float toA = DeckMath.stripAlpha(to, isToHero);
            float alpha = DeckMath.mix(fromA, toA, f);
            if (Float.isNaN(from)) { from = to; isFromHero = isToHero; }
            if (Float.isNaN(to)) { to = from; isToHero = isFromHero; }

            int bw = bounds.width(), bh = bounds.height();
            boolean wide = bw > bh;
            float taskAspect = r.height() / r.width();
            float blend = topBlend;

            // Morph hero size cleanly between side (blend=0) and top (blend=1) layouts.
            float heroW = DeckMath.mix(
                DeckMath.heroWidth(bw, bh, taskAspect, false, wide),
                DeckMath.heroWidth(bw, bh, taskAspect, true, wide),
                blend);
            float heroH = DeckMath.mix(
                DeckMath.heroHeight(bw, bh, taskAspect, false, wide),
                DeckMath.heroHeight(bw, bh, taskAspect, true, wide),
                blend);
            float actualHeroW = heroW / bw;
            stripTouch.lastActualHeroW = actualHeroW;

            float fromHero = isFromHero ? 1f : 0f;
            float toHero = isToHero ? 1f : 0f;
            float prominence = DeckMath.mix(fromHero, toHero, f);

            float fromXSide = !isFromHero ? DeckMath.sideCenterX(from, count, wide, actualHeroW) : DeckMath.x(from, count, false, wide, true);
            float toXSide = !isToHero ? DeckMath.sideCenterX(to, count, wide, actualHeroW) : DeckMath.x(to, count, false, wide, true);
            float xSide = DeckMath.mix(fromXSide, toXSide, f);
            float ySide = DeckMath.mix(DeckMath.y(from, count, false, wide, isFromHero), DeckMath.y(to, count, false, wide, isToHero), f);

            float xTop = DeckMath.mix(DeckMath.x(from, count, true, wide, isFromHero), DeckMath.x(to, count, true, wide, isToHero), f);
            float yTop = DeckMath.mix(DeckMath.y(from, count, true, wide, isFromHero), DeckMath.y(to, count, true, wide, isToHero), f);

            float x = DeckMath.mix(xSide, xTop, blend);
            float y = DeckMath.mix(ySide, yTop, blend);

            float arc = 4f * f * (1f - f);
            if (direct && (isFromHero || isToHero)) {
                float swing = arc * (isToHero ? -.048f : .048f);
                x += swing * blend;
                y += swing * .62f * (1f - blend);
                if (isFromHero) alpha *= 1f - .24f * arc;
            } else if (prominence < .5f) {
                alpha *= DeckMath.mix(.94f, 1f, prominence * 2f);
            }

            float sScale = DeckMath.mix(DeckMath.stripScale(from, isFromHero), DeckMath.stripScale(to, isToHero), f);
            float swSmall = bw * DeckMath.mix(DeckMath.smallWidth(false, wide), DeckMath.smallWidth(true, wide), blend) * sScale;
            float shSmall = bh * DeckMath.mix(DeckMath.smallHeight(false, wide), DeckMath.smallHeight(true, wide), blend) * sScale;
            float w = DeckMath.mix(swSmall, heroW, prominence);
            float h = DeckMath.mix(shSmall, heroH, prominence);

            float over = Math.max(-.045f, Math.min(.045f, (pos - position) * .18f));
            x = bounds.left + bw * x + over * bw;
            y = bounds.top + bh * y;
            r.set(x - w * .5f, y - h * .5f, x + w * .5f, y + h * .5f);

            // Keep 3D tilt locked to the exact same continuous curve as position & size (no early 1.15f clamp cliff).
            float rotXSide = DeckMath.mix(DeckMath.tiltX(from, count, false, wide, isFromHero), DeckMath.tiltX(to, count, false, wide, isToHero), f);
            float rotYSide = DeckMath.mix(DeckMath.tiltY(from, count, false, wide, isFromHero), DeckMath.tiltY(to, count, false, wide, isToHero), f);
            float rotXTop = DeckMath.mix(DeckMath.tiltX(from, count, true, wide, isFromHero), DeckMath.tiltX(to, count, true, wide, isToHero), f);
            float rotYTop = DeckMath.mix(DeckMath.tiltY(from, count, true, wide, isFromHero), DeckMath.tiltY(to, count, true, wide, isToHero), f);
            pose.set(prominence, DeckMath.mix(rotXSide, rotXTop, blend), DeckMath.mix(rotYSide, rotYTop, blend), 1f - prominence, true);

            float zBias = DeckMath.mix(DeckMath.stripZBias(from, isFromHero), DeckMath.stripZBias(to, isToHero), f);
            fVisible.setBoolean(t, alpha > .01f);
            fAlpha.setFloat(t, alpha);
            fTransZ.setFloat(t, Math.max(.5f, 2f + zBias + 10f * prominence + (direct && isToHero ? 4f * arc : 0f)));
            if (!seen) { seen = true; Log.i(TAG, "Origin Workbench active, tasks=" + count); }
        });

        if (scroller != null && fScrollerAlgo != null) {
            try {
                hook(scroller, "getNearestMotionlessScrollP", p -> {
                    Object a = fScrollerAlgo.get(p.thisObject);
                    if (horizontal.isInstance(a) && mScrollPGap != null) {
                        p.setResult(DeckMath.snap((float) p.args[0], (float) mScrollPGap.invoke(a), fNumTasks.getInt(a)));
                    }
                });

                XposedBridge.hookAllMethods(scroller, "adjustEndScrollPix", new XC_MethodHook() {
                    protected void beforeHookedMethod(MethodHookParam p) {
                        try {
                            Object a = fScrollerAlgo.get(p.thisObject);
                            if (!horizontal.isInstance(a) || mDeltaPForX == null || mXForDeltaP == null || mScrollPGap == null) return;
                            float down = fFlingDownX.getFloat(p.thisObject);
                            float start = fFlingDownScrollP.getFloat(p.thisObject);
                            float end = start + (float) mDeltaPForX.invoke(a, down, p.args[0]);
                            float snap = DeckMath.snap(end, (float) mScrollPGap.invoke(a), fNumTasks.getInt(a));
                            p.setResult(down + (float) (int) mXForDeltaP.invoke(a, start, snap));
                        } catch (Throwable ignored) {}
                    }
                });
            } catch (Throwable t) {
                Log.w(TAG, "Scroller snap hooks unavailable", t);
            }
        }

        hook(horizontal, "getDefaultCenterTaskViewIndex", p -> p.setResult(0));

        XposedBridge.hookAllMethods(taskView, "onTouchEvent", new XC_MethodHook() {
            private java.lang.ref.WeakReference<View> target;
            private float x, y;
            private int slop;

            protected void beforeHookedMethod(MethodHookParam p) {
                View card = (View) p.thisObject;
                MotionEvent event = (MotionEvent) p.args[0];
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    order.cancel();
                    target = new java.lang.ref.WeakReference<>(card);
                    x = event.getRawX();
                    y = event.getRawY();
                    slop = ViewConfiguration.get(card.getContext()).getScaledTouchSlop();
                    return;
                }
                if (target == null || target.get() != card) return;
                if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1 ||
                    Math.abs(event.getRawX() - x) > slop || Math.abs(event.getRawY() - y) > slop) {
                    target = null;
                    return;
                }
                if (action != MotionEvent.ACTION_UP) return;
                target = null;
                if (event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout() ||
                    !card.isClickable() || !card.isEnabled()) return;
                if (focusSide(card, horizontal)) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    p.args[0] = cancel;
                    p.setObjectExtra("cancelTap", cancel);
                }
            }

            protected void afterHookedMethod(MethodHookParam p) {
                if (p.getObjectExtra("cancelTap") instanceof MotionEvent cancel) cancel.recycle();
            }
        });

        class Rail implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
            final ViewGroup stack;
            float cachedCam;
            int cachedStackW;

            Rail(ViewGroup stack) {
                this.stack = stack;
                stack.addOnAttachStateChangeListener(this);
                if (stack.isAttachedToWindow()) onViewAttachedToWindow(stack);
            }

            public void onViewAttachedToWindow(View v) { v.getViewTreeObserver().addOnPreDrawListener(this); }
            public void onViewDetachedFromWindow(View v) { v.getViewTreeObserver().removeOnPreDrawListener(this); }

            public boolean onPreDraw() {
                int sw = stack.getWidth();
                if (sw == 0) return true;
                try {
                    Object algo = fLayoutAlgo.get(stack);
                    boolean active = stack.isShown() && horizontal.isInstance(algo);
                    // Lazily mount the Side ↔ Top toggle pill into the enclosing FrameLayout container once.
                    Object rawPill = stack.getTag(TOGGLE_TAG);
                    View pill = rawPill instanceof View pv ? pv : null;
                    if (rawPill == null && active) {
                        FrameLayout found = null;
                        for (ViewParent vp = stack.getParent(); vp != null; vp = vp.getParent()) {
                            if (recentsContainer != null && recentsContainer.isInstance(vp) && vp instanceof FrameLayout fl) {
                                found = fl;
                                break;
                            }
                            if (found == null && vp instanceof FrameLayout fl) found = fl;
                        }
                        if (found != null) {
                            final FrameLayout host = found;
                            stack.setTag(TOGGLE_TAG, Boolean.TRUE);
                            host.post(() -> {
                                try {
                                    syncInitialTopPref(host.getContext(), defaultTop);
                                    float dp = host.getResources().getDisplayMetrics().density;
                                    int sbH = 0;
                                    int resId = host.getResources().getIdentifier("status_bar_height", "dimen", "android");
                                    if (resId > 0) sbH = host.getResources().getDimensionPixelSize(resId);
                                    LayoutTogglePill created = new LayoutTogglePill(host.getContext());
                                    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (46 * dp), (int) (36 * dp));
                                    lp.gravity = Gravity.TOP | Gravity.START;
                                    lp.leftMargin = (int) (18 * dp);
                                    lp.topMargin = Math.max((int) (38 * dp), sbH + (int) (12 * dp));
                                    created.setElevation(dp * 16f);
                                    created.setOnClickListener(v -> toggleLayoutMode(stack, created));
                                    host.addView(created, lp);
                                    stack.setTag(TOGGLE_TAG, created);
                                    Log.i(TAG, "Mounted Workbench toggle pill");
                                } catch (Throwable error) {
                                    stack.setTag(TOGGLE_TAG, null);
                                    if (!warned) { warned = true; Log.w(TAG, "Mount toggle pill", error); }
                                }
                            });
                        }
                    }
                    // Keep the Side ↔ Top quick toggle pill visible strictly during active Workbench Recents.
                    if (pill != null) {
                        boolean showPill = active && fNumTasks.getInt(algo) >= 2 &&
                            !fDeleteAllAnim.getBoolean(stack) && !fIsShowingMenu.getBoolean(stack);
                        int want = showPill ? View.VISIBLE : View.GONE;
                        if (pill.getVisibility() != want) pill.setVisibility(want);
                    }
                    if (!active) return true;
                    int count = stack.getChildCount();
                    if (count == 0) return true;
                    if (sw != cachedStackW) {
                        cachedStackW = sw;
                        cachedCam = stack.getResources().getDisplayMetrics().density * sw * DeckMath.CAM_FACTOR;
                    }
                    boolean wide = sw > stack.getHeight();
                    boolean top = liveTop;
                    long nowMs = android.os.SystemClock.uptimeMillis();
                    for (int i = 0; i < count; i++) {
                        View v = stack.getChildAt(i);
                        if (!taskView.isInstance(v)) continue;
                        int vw = v.getWidth();
                        if (vw == 0) continue;

                        CardPose pose = v.getTag(POSE_TAG) instanceof CardPose cp ? cp : null;
                        float rotX, rotY, prominence;
                        if (pose != null && pose.active) {
                            if (pose.morphing) {
                                float prevFolded = pose.folded;
                                pose.stepMorph(v, nowMs);
                                if (Math.abs(v.getElevation() - pose.elev) >= .25f || (pose.elev == 0f && v.getElevation() != 0f)) {
                                    v.setElevation(pose.elev);
                                }
                                if (Math.abs(pose.folded - prevFolded) > .001f &&
                                    (pose.folded > .35f || prevFolded > .35f) &&
                                    v.getTag(THUMB_TAG) instanceof View tv) {
                                    tv.invalidate();
                                }
                                if (pose.morphing && pose.morphAxis == 4) v.postInvalidateOnAnimation();
                            }
                            rotX = pose.rotX;
                            rotY = pose.rotY;
                            prominence = pose.prominence;
                        } else {
                            float ratio = (float) vw / sw;
                            float smallW = DeckMath.smallWidth(top, wide);
                            float fullW = DeckMath.fraction(top, wide);
                            float folded = DeckMath.clamp01((fullW * .78f - ratio) / Math.max(.05f, fullW * .78f - smallW));
                            prominence = 1f - folded;
                            rotY = top ? 0f : (wide ? 44f : 48f) * DeckMath.ease(folded);
                            rotX = top ? 6f * DeckMath.ease(folded) : 0f;
                        }

                        applyVisuals(v, rotX, rotY, prominence, cachedCam);
                    }
                } catch (Throwable error) {
                    if (!warned) { warned = true; Log.w(TAG, "Preview tilt", error); }
                }
                return true;
            }
        }

        java.util.function.Consumer<View> watch = v -> {
            if (v.getParent() instanceof ViewGroup stack && stack.getTag(WATCH_TAG) == null) {
                stack.setTag(WATCH_TAG, new Rail(stack));
            }
        };

        hook(transform, "applyToTaskView", p -> {
            View v = (View) p.args[0];
            watch.accept(v);
            // During single-task swipe-to-dismiss, updateTaskViewTransforms drives pose interpolation
            // directly from mCurrentTaskTransforms -> mFinalTaskTransforms using the reused scratch
            // mTmpTransform, so skip overwriting POSE_TAG/elevation from the scratch instance.
            if (p.thisObject == activeScratchTransform) return;
            if (!fVisible.getBoolean(p.thisObject)) return;
            float z = fTransZ.getFloat(p.thisObject);
            float targetElev = Math.max(0f, Math.min(18f, z * 1.15f));
            boolean immediate = true;
            if (p.args.length >= 3 && p.args[2] != null && mIsImmediate != null) {
                immediate = Boolean.TRUE.equals(mIsImmediate.invoke(p.args[2]));
            }
            CardPose src = findPose(p.thisObject);
            if (src != null) {
                boolean hadDst = v.getTag(POSE_TAG) instanceof CardPose;
                CardPose dst = hadDst ? (CardPose) v.getTag(POSE_TAG) : new CardPose();
                RectF toRect = (RectF) fRect.get(p.thisObject);
                boolean canMorph = !immediate && hadDst && v.getWidth() > 0 && v.getHeight() > 0 &&
                    toRect != null && !toRect.isEmpty() &&
                    (Math.abs(src.rotY - v.getRotationY()) > .25f ||
                     Math.abs(src.rotX - v.getRotationX()) > .25f ||
                     Math.abs(src.prominence - dst.prominence) > .01f ||
                     Math.abs(targetElev - v.getElevation()) > .4f);
                if (canMorph) {
                    // Phase-lock 3D tilt, header, badge and elevation to MIUI's LTRB animation on dismiss/relayout.
                    dst.startMorph(v, toRect, src, targetElev, android.os.SystemClock.uptimeMillis());
                    v.setTag(POSE_TAG, dst);
                    return;
                }
                dst.copyFrom(src);
                dst.elev = targetElev;
                v.setTag(POSE_TAG, dst);
            }
            if (Math.abs(v.getElevation() - targetElev) >= .25f || (targetElev == 0f && v.getElevation() != 0f)) {
                v.setElevation(targetElev);
            }
        });

        hook(taskView, "onTaskDataUnloaded", p -> {
            View v = (View) p.thisObject;
            v.setElevation(0f);
            v.setRotationY(0f);
            v.setRotationX(0f);
            v.setTag(POSE_TAG, null);
            v.setTag(THUMB_TAG, null);
            if (v.getTag(HEADER_TAG) instanceof View header) {
                header.setAlpha(1f);
                header.setScaleX(1f);
                header.setScaleY(1f);
            }
        });

        if (touchMorphReady) XposedBridge.hookAllMethods(touchHandler, "updateTaskViewTransforms", new XC_MethodHook() {
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    activeScratchTransform = fThTmpTransform.get(p.thisObject);
                } catch (Throwable ignored) {}
            }

            protected void afterHookedMethod(MethodHookParam p) {
                activeScratchTransform = null;
                if (p.hasThrowable() || p.args.length == 0 || !(p.args[0] instanceof Float rawProgress)) return;
                try {
                    if (!(fThStack.get(p.thisObject) instanceof ViewGroup stack)) return;
                    if (!horizontal.isInstance(fLayoutAlgo.get(stack))) return;
                    int sw = stack.getWidth();
                    if (sw <= 0) return;
                    java.util.List<?> curTasks = (java.util.List<?>) fThTasks.get(p.thisObject);
                    java.util.List<?> curTransforms = (java.util.List<?>) fThCurTransforms.get(p.thisObject);
                    java.util.List<?> finalTransforms = (java.util.List<?>) fThFinalTransforms.get(p.thisObject);
                    if (curTasks == null || curTransforms == null || finalTransforms == null) return;

                    float eased = DeckMath.ease(DeckMath.clamp01(rawProgress));
                    float cachedCam = stack.getResources().getDisplayMetrics().density * sw * DeckMath.CAM_FACTOR;
                    int n = stack.getChildCount();
                    for (int i = 0; i < n; i++) {
                        View v = stack.getChildAt(i);
                        if (!taskView.isInstance(v)) continue;
                        Object task = mGetTask.invoke(v);
                        if (task == null) continue;
                        if (mIsIgnoredTask != null && Boolean.TRUE.equals(mIsIgnoredTask.invoke(stack, task))) continue;
                        int idx = curTasks.indexOf(task);
                        if (idx < 0 || idx >= curTransforms.size() || idx >= finalTransforms.size()) continue;
                        Object fromT = curTransforms.get(idx);
                        Object toT = finalTransforms.get(idx);
                        CardPose fromPose = findPose(fromT);
                        CardPose toPose = findPose(toT);
                        if (fromPose == null && toPose == null) continue;
                        if (fromPose == null) fromPose = toPose;
                        if (toPose == null) toPose = fromPose;

                        CardPose dst = v.getTag(POSE_TAG) instanceof CardPose cp ? cp : new CardPose();
                        float prevFolded = dst.folded;
                        dst.morphing = false;
                        dst.active = fromPose.active || toPose.active;
                        dst.prominence = DeckMath.mix(fromPose.prominence, toPose.prominence, eased);
                        dst.rotX = DeckMath.mix(fromPose.rotX, toPose.rotX, eased);
                        dst.rotY = DeckMath.mix(fromPose.rotY, toPose.rotY, eased);
                        dst.folded = DeckMath.mix(fromPose.folded, toPose.folded, eased);

                        float zFrom = fTransZ.getFloat(fromT);
                        float zTo = fTransZ.getFloat(toT);
                        float elev = Math.max(0f, Math.min(18f, DeckMath.mix(zFrom, zTo, eased) * 1.15f));
                        dst.elev = elev;
                        v.setTag(POSE_TAG, dst);

                        if (Math.abs(v.getElevation() - elev) >= .25f || (elev == 0f && v.getElevation() != 0f)) {
                            v.setElevation(elev);
                        }
                        float aFrom = fAlpha.getFloat(fromT);
                        float aTo = fAlpha.getFloat(toT);
                        if (Math.abs(aTo - aFrom) > .01f) {
                            v.setAlpha(DeckMath.mix(aFrom, aTo, eased));
                        }
                        applyVisuals(v, dst.rotX, dst.rotY, dst.prominence, cachedCam);
                        if (Math.abs(dst.folded - prevFolded) > .001f &&
                            (dst.folded > .35f || prevFolded > .35f) &&
                            v.getTag(THUMB_TAG) instanceof View tv) {
                            tv.invalidate();
                        }
                    }
                } catch (Throwable error) {
                    if (!warned) { warned = true; Log.w(TAG, "Dismiss morph", error); }
                }
            }
        });

        if (touchHandler != null) try {
            hook(touchHandler, "findViewAtPoint", p -> {
                if (!(p.getResult() instanceof View hit) || !(hit.getParent() instanceof ViewGroup stack)) return;
                if (fIsShowingMenu.getBoolean(stack) || !horizontal.isInstance(fLayoutAlgo.get(stack))) return;
                View front = hit;
                float bestZ = front.getZ();
                int count = stack.getChildCount();
                for (int i = 0; i < count; i++) {
                    View v = stack.getChildAt(i);
                    if (v.getVisibility() != View.VISIBLE || v.getAlpha() < .1f || !taskView.isInstance(v)) continue;
                    float vz = v.getZ();
                    if (vz <= bestZ) continue;
                    if (mIsTouchInView != null && Boolean.TRUE.equals(mIsTouchInView.invoke(stack, p.args[0], p.args[1], v))) {
                        front = v;
                        bestZ = vz;
                    }
                }
                if (front != hit) p.setResult(front);
            });
        } catch (Throwable t) {
            Log.w(TAG, "findViewAtPoint hook unavailable", t);
        }

        Class<?> header = findClassIfExists(BASE + "views.TaskViewHeader", cl);
        if (header != null) try {
            hook(header, "bindToTask", p -> {
                View v = (View) p.thisObject;
                for (View parent = v; parent != null; parent = parent.getParent() instanceof View pv ? pv : null) {
                    if (taskView.isInstance(parent)) {
                        parent.setTag(HEADER_TAG, v);
                        watch.accept(parent);
                        break;
                    }
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "Header hook unavailable", t);
        }

        if (style != null) try {
            XposedBridge.hookAllMethods(style, "dismissTaskViewAnim", new XC_MethodHook() {
                protected void beforeHookedMethod(MethodHookParam p) { cascade = 0; }
                protected void afterHookedMethod(MethodHookParam p) { cascade = -1; }
            });

            hook(style, "createScaleDismissAnimation", p -> {
                if (cascade < 0 || !ValueAnimator.areAnimatorsEnabled() || !(p.getResult() instanceof Animator anim)) return;
                long delay = Math.min(DeckMath.delay(cascade++), anim.getDuration() / 3);
                anim.setStartDelay(anim.getStartDelay() + delay);
                anim.setDuration(anim.getDuration() - delay);
            });
        } catch (Throwable t) {
            Log.w(TAG, "Cascade dismiss hook unavailable", t);
        }

        if (thumbReady) hook(thumb, "unbindFromTask", p -> {
            View v = (View) p.thisObject;
            v.setTag(ICON_TAG, null);
            v.setTag(BADGE_TAG, null);
        });

        if (thumbReady) hook(thumb, "onDraw", p -> {
            View v = (View) p.thisObject;
            if (!(p.args[0] instanceof Canvas canvas)) return;
            int vw = v.getWidth(), vh = v.getHeight();
            if (vw == 0 || vh == 0) return;

            Object task = fThumbTask.get(v);
            if (task == null) return;

            View owner = (View) v.getTag(OWNER_TAG);
            if (owner == null) {
                for (View parent = v; parent != null; parent = parent.getParent() instanceof View pv ? pv : null) {
                    if (taskView.isInstance(parent)) {
                        owner = parent;
                        v.setTag(OWNER_TAG, owner);
                        owner.setTag(THUMB_TAG, v);
                        break;
                    }
                }
            } else if (owner.getTag(THUMB_TAG) != v) {
                owner.setTag(THUMB_TAG, v);
            }

            BadgeCache bc = (BadgeCache) v.getTag(BADGE_TAG);
            if (bc == null) {
                bc = new BadgeCache();
                v.setTag(BADGE_TAG, bc);
            }
            float curBlend = topBlend;
            if (bc.lastViewW != vw || bc.lastViewH != vh || Math.abs(bc.lastBlend - curBlend) > .05f) {
                bc.lastViewW = vw;
                bc.lastViewH = vh;
                bc.lastBlend = curBlend;
                float density = v.getResources().getDisplayMetrics().density;
                float hh = bc.headerH;
                if (hh <= 0f && mHeaderHeight != null) {
                    try {
                        Object res = mHeaderHeight.invoke(v);
                        if (res instanceof Float f && f > 0f && f < vh * .35f) hh = f;
                    } catch (Throwable ignored) {}
                    bc.headerH = hh;
                }
                bc.cX = vw / 2;
                bc.cY = (int) (hh + (vh - hh) * .5f);
                bc.cR = Math.min((int) (Math.min(vw, vh - hh) * .22f), (int) (32 * density));
                int size = Math.max(1, (int) Math.min(vw * .16f, 26 * density));
                int margin = (int) Math.min(size * .28f, 9 * density);
                bc.bSize = size;
                bc.bLeft = margin;
                // Smoothly glide badge position between bottom-left (side mode) and top-left (top mode).
                bc.bTop = (int) DeckMath.mix(vh - margin - size, hh + margin, curBlend);
                bc.bAlpha = -1;
            }

            boolean missingShader = fBitmapShader.get(v) == null;
            CardPose pose = owner != null && owner.getTag(POSE_TAG) instanceof CardPose cp ? cp : null;
            boolean drawBadge = pose != null && pose.active && pose.folded > .35f;
            if (!missingShader && !drawBadge) return;

            Drawable icon = loadTaskIcon(v, task);
            if (icon == null) return;

            if (missingShader) {
                if (bc.bAlpha != 255) {
                    icon.setAlpha(255);
                    bc.bAlpha = 255;
                }
                icon.setBounds(bc.cX - bc.cR, bc.cY - bc.cR, bc.cX + bc.cR, bc.cY + bc.cR);
                icon.draw(canvas);
            }

            if (drawBadge) {
                int qA = Math.max(0, Math.min(255, (int) (255 * DeckMath.clamp01((pose.folded - .35f) / .4f))));
                if (qA > 0) {
                    if (bc.bAlpha != qA) {
                        icon.setAlpha(qA);
                        bc.bAlpha = qA;
                    }
                    icon.setBounds(bc.bLeft, bc.bTop, bc.bLeft + bc.bSize, bc.bTop + bc.bSize);
                    icon.draw(canvas);
                }
            }
        });

        installed = true;
        Log.i(TAG, "Installed OriginOS 7 Workbench hooks (0.33.6)");
    }
}

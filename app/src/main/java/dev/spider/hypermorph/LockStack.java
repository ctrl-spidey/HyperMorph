package dev.spider.hypermorph;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import de.robv.android.xposed.XC_MethodHook;
import java.lang.reflect.Field;
import java.util.ArrayList;

/** Visual transforms for keyguard rows. System UI keeps ownership of the views and notifications. */
final class LockStack {
    private final RectF region = new RectF();
    private final RectF stockBounds = new RectF();
    final int[] screen = new int[2];
    private final StackMotion motion = new StackMotion();
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF countBox = new RectF();
    private ViewGroup host;
    private ValueAnimator animator;
    private VelocityTracker velocity;
    private float[] bottom = new float[8], destination = new float[8], height = new float[8];
    private float dp, anchor, shift, travel, tail, tailStart, tailGoal, pivot, foldScale, countHalf;
    private long tailTime;
    private float mediaAlpha = 1;
    private float downX, downY, slop, nativeOffset;
    private int size, inset, textCount;
    private String countText;
    private boolean nativeTouch, tracking, swallow, vertical, horizontal, caught, animate, scrolling;

    LockStack() {
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextAlign(Paint.Align.CENTER);
        label.setColor(Color.WHITE);
        pill.setColor(0xff17171a);
    }

    float open() { return Math.max(0, motion.position); }
    boolean moving() {
        return (tracking && vertical && !nativeTouch) || (animator != null && animator.isRunning());
    }
    float clockLimit() { return region.top + screen[1] - 16*dp; }
    boolean contains(float x, float y) { return !scrolling && region.contains(x, y); }

    // Keep an open list open while System UI scrolls it. Preserve the in-flight
    // event stream and clock boundary, but leave new gestures to the native list.
    boolean nativeScroll(ViewGroup parent) {
        if (host != parent || motion.position != 1 || shift != 0) return false;
        scrolling = true;
        return true;
    }

    boolean prepare(ViewGroup parent, ArrayList<View> rows, Field actual, Bundle config,
                    LockPlayer player) throws IllegalAccessException {
        float density = parent.getResources().getDisplayMetrics().density;
        if (host != parent || dp != density) {
            reset();
            host = parent;
            dp = density;
            slop = ViewConfiguration.get(parent.getContext()).getScaledTouchSlop();
        }
        parent.getLocationOnScreen(screen);
        int n = rows.size();
        if (n > bottom.length) {
            bottom = new float[n*2];
            destination = new float[n*2];
            height = new float[n*2];
        }
        scrolling = false;
        stockBounds.setEmpty();
        for (int i=0; i<n; i++) {
            View row = rows.get(i);
            height[i] = actual.getInt(row);
            float x = row.getX(), y = row.getY();
            bottom[i] = y+height[i];
            stockBounds.union(x, y, x+row.getWidth(), bottom[i]);
        }
        View front = rows.get(0);
        float max = parent.getRootView().getHeight() * .865f - screen[1];
        anchor = Math.min(parent.getHeight()-42*dp, max);
        mediaAlpha = PlayerLayout.notificationAlpha(player == null ? 0 : player.expansion());
        if (player != null) anchor = player.limit(anchor, 0);
        if (anchor < bottom[0]+24*dp) {
            reset();
            return false;
        }
        shift = Math.max(0, anchor-bottom[n-1]);
        inset = config.getInt("inset", 5);
        animate = ValueAnimator.areAnimatorsEnabled() && !config.getBoolean("motionPaused");
        float peek = StackGeometry.peek(height[0], config.getInt("gap", 5), dp);
        float goal = StackGeometry.tail(peek, n-1);
        // New notifications can arrive in batches. Ease the total exposed depth from
        // its current value instead of moving the front card by a whole step at once.
        if (size == 0 || !animate) {
            tail = tailGoal = goal;
            tailTime = 0;
        } else if (Math.abs(tailGoal - goal) > .5f) {
            tailStart = tail;
            tailGoal = goal;
            tailTime = SystemClock.uptimeMillis();
        }
        if (tailTime != 0) {
            float t = (SystemClock.uptimeMillis()-tailTime)/190f;
            tail = tailStart + (tailGoal-tailStart)*StackGeometry.smooth(t);
            if (t < 1) parent.postInvalidateOnAnimation();
            else tailTime = 0;
        }
        size = n;
        float open = open();
        float hide = Math.max(0, -motion.position);
        for (int i=0; i<n; i++) {
            destination[i] = StackGeometry.cardBottom(anchor, tail, peek, i, bottom[i]+shift, open);
        }
        travel = StackGeometry.travel(anchor-tail-bottom[0]-shift, dp);
        // The count lives inside the same bottom boundary, including with a media player.
        pivot = anchor - 17*dp;
        foldScale = 1 - .38f*hide - .34f*hide*hide;
        float cx = front.getX()+front.getWidth()*.5f;
        if (textCount != size) {
            textCount = size;
            countText = size+(size == 1 ? " notification" : " notifications");
            label.setTextSize(14*dp);
            countHalf = label.measureText(countText)*.5f+15*dp;
        }
        float half = countHalf;
        countBox.set(cx-half, pivot-15*dp, cx+half, pivot+15*dp);
        float top = pivot + (destination[0]-height[0]-pivot)*foldScale;
        float width = front.getWidth()*.5f;
        float countHit = StackGeometry.smooth((hide-.52f)/.42f);
        width += (half+12*dp-width)*countHit;
        region.set(cx-width, top + (pivot-26*dp-top)*countHit,
                cx+width, Math.min(parent.getHeight(), Math.max(anchor, destination[n-1])+8*dp));
        return true;
    }

    boolean visible(int index) {
        if (mediaAlpha<=0 || motion.position <= -.85f) return false;
        return index == 0 || destination[index] > destination[index-1];
    }

    void transform(Canvas c, View v, int i) {
        if (motion.position >= 1 && mediaAlpha>=1) {
            c.translate(0, shift);
            return;
        }
        float open = open(), hide = Math.max(0, -motion.position);
        float end = destination[i];
        float width = StackGeometry.scale(Math.min(i, 2), inset, StackGeometry.unfold(i, open));
        float edge = end-height[i]*width-2;
        if (i > 0) edge = Math.max(edge, destination[i-1]);
        float cx = v.getX()+v.getWidth()*.5f;
        if (hide > 0) c.scale(foldScale, foldScale, region.centerX(), pivot);
        // Clip before fading. Only the uncovered strip of each rear card needs a layer.
        c.clipRect(0, edge, c.getWidth(), end);
        int alpha = Math.round(255*mediaAlpha*StackGeometry.opacity(i, open, hide));
        if (alpha < 255) {
            float half = v.getWidth()*.5f*width+2*dp;
            c.saveLayerAlpha(cx-half, edge, cx+half, end, alpha);
        }
        c.translate(0, end-bottom[i]);
        c.scale(width, width, cx, bottom[i]);
    }

    void drawCount(Canvas c) {
        float amount = mediaAlpha*StackGeometry.smooth((-motion.position-.26f)/.64f);
        if (amount <= 0 || size == 0) return;
        float cx = countBox.centerX();
        label.setAlpha(Math.round(255*amount));
        pill.setAlpha(Math.round(151*amount));
        int save = c.save();
        float scale = .86f+.14f*amount;
        c.scale(scale, scale, cx, pivot);
        c.drawRoundRect(countBox, 15*dp, 15*dp, pill);
        c.drawText(countText, cx, pivot-(label.ascent()+label.descent())*.5f, label);
        c.restoreToCount(save);
    }

    void touch(XC_MethodHook.MethodHookParam hook, MotionEvent event) {
        int action = event.getActionMasked();
        boolean finish = action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP;
        if (action == MotionEvent.ACTION_DOWN) {
            endTouch();
            swallow = false;
            if (scrolling) return;
            float x = event.getX(), y = event.getY();
            if (!region.contains(x, y)) {
                // Even when the count narrows, no hidden row should receive a tap.
                // Decline the down so the parent can still handle a lockscreen swipe.
                if (stockBounds.contains(x, y)) hook.setResult(false);
                return;
            }
            caught = animator != null && animator.isRunning();
            if (caught) animator.cancel();
            downX = x;
            downY = y;
            motion.begin(motion.position < 0 ? 88*dp : travel);
            nativeTouch = motion.position == 1 || (size == 1 && motion.position == 0);
            nativeOffset = shift;
            tracking = true;
            velocity = VelocityTracker.obtain();
            host.requestDisallowInterceptTouchEvent(true);
        }
        if (swallow) {
            hook.setResult(true);
            if (finish) swallow = false;
            return;
        }
        if (!tracking) return;
        if (event.getPointerCount() > 1) {
            if (!nativeTouch) {
                endTouch();
                swallow = true;
                settle(motion.rest(), 0);
                hook.setResult(true);
                return;
            }
            horizontal = true; // keep a multi-pointer stream entirely native
        }

        velocity.addMovement(event);
        float dy = downY-event.getY(), dx = Math.abs(event.getX()-downX);
        if (!vertical && !horizontal && Math.max(dx, Math.abs(dy)) > slop) {
            vertical = Math.abs(dy) > dx*1.1f;
            horizontal = !vertical;
            if (nativeTouch && dy > 0) horizontal = true;
        }
        if (nativeTouch) {
            MotionEvent mapped = MotionEvent.obtain(event);
            mapped.offsetLocation(0, -nativeOffset);
            hook.args[0] = mapped;
            hook.setObjectExtra("mapped", mapped);
            if (action == MotionEvent.ACTION_MOVE && vertical && !horizontal && dy < 0) {
                // System UI saw the down. Cancel that stream exactly once on takeover.
                mapped.setAction(MotionEvent.ACTION_CANCEL);
                nativeTouch = false;
                drag(dy);
            }
            if (finish) endTouch();
            return;
        }

        if (action == MotionEvent.ACTION_MOVE && vertical) drag(dy);
        if (finish) {
            int target = motion.rest();
            float speed = 0;
            if (action == MotionEvent.ACTION_UP && vertical) {
                drag(dy);
                velocity.computeCurrentVelocity(1000);
                speed = -velocity.getYVelocity();
                target = motion.release(speed, dp);
            } else if (action == MotionEvent.ACTION_UP && !horizontal && !caught
                    && event.getEventTime()-event.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                target = Math.min(1, target+1);
            }
            endTouch();
            settle(target, speed);
        }
        hook.setResult(true);
    }

    private void drag(float dy) {
        motion.drag(Math.copySign(Math.max(0, Math.abs(dy)-slop), dy));
        host.invalidate();
    }

    private void settle(int target, float velocityUp) {
        int duration = motion.settle(target, velocityUp);
        if (!animate || duration == 0) {
            motion.sample(1);
            host.invalidate();
            return;
        }
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0, 1);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                motion.sample(a.getAnimatedFraction());
                if (host != null) host.invalidate();
            });
        }
        animator.setDuration(duration);
        animator.start();
    }

    private void endTouch() {
        if (tracking && host != null) host.requestDisallowInterceptTouchEvent(false);
        if (velocity != null) velocity.recycle();
        velocity = null;
        nativeTouch = tracking = horizontal = vertical = false;
    }

    void reset() {
        if (animator != null) animator.cancel();
        endTouch();
        swallow = scrolling = false;
        host = null;
        size = textCount = 0;
        region.setEmpty();
        motion.reset();
    }
}

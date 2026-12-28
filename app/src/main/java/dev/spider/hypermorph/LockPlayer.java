package dev.spider.hypermorph;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.LinearInterpolator;
import java.lang.reflect.Field;
import de.robv.android.xposed.*;
import static dev.spider.hypermorph.PlayerLayout.mix;

/** Draw the attached System UI header at the bottom. The original views still own all actions. */
final class LockPlayer implements ViewTreeObserver.OnPreDrawListener {
    private final Field state;
    private final Class<?> header;
    private final PlayerLayout layout = new PlayerLayout();
    private final StackMotion motion = new StackMotion(0);
    private final RectF box = new RectF(), bar = new RectF(), cover = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int[] pos = new int[2], sensorPos = new int[2];
    private final ImageView[] buttons = new ImageView[3];
    private final ArtPalette palette = new ArtPalette();
    private final Caption smallTitle = new Caption(), smallArtist = new Caption();
    private final Caption bigTitle = new Caption(), bigArtist = new Caption();
    private TextView title, artist, elapsed, total;
    private ImageView art;
    private SeekBar seek;
    private View host, source, sensor;
    private ValueAnimator tween;
    private VelocityTracker velocity;
    private float dp, x0, y0, slop, sensorTop, scale;
    private boolean expanded, tracking, dragSeek, dragging, cancelled, caught;
    private boolean disabled, visible, defaultOpen, artwork, animate;
    private int hit = -1, feedback = -1, accent, color, oldColor;
    private long changed, pressed, released, sensorCheck;
    private int lastPosition, lastActions;
    private android.graphics.drawable.Drawable lastCover, lastPlay;
    private ViewTreeObserver observer;
    private String song, performer;
    private volatile String status = "waiting for media";

    LockPlayer(Class<?> panel) {
        this(XposedHelpers.findField(panel, "mStatusBarState"),
             XposedHelpers.findClassIfExists("com.android.systemui.statusbar.notification.mediacontrol.MiuiMediaHeaderView",
                 panel.getClassLoader()));
    }

    LockPlayer(Field state, Class<?> header) {
        this.state = state;
        this.header = header;
        text.setTextAlign(Paint.Align.LEFT);
    }

    String report() { return status; }
    boolean moving() { return dragging || (tween != null && tween.isRunning()); }
    float expansion() { return visible ? motion.position : 0; }
    float sideSpace() {
        if (!visible || motion.position <= 0 || !layout.wide) return 0;
        View root = host.getRootView();
        float room = Math.min(layout.left*dp+pos[0], root.getWidth()-layout.right*dp-pos[0]);
        return room >= root.getWidth()*.215f ? room : 0;
    }
    float clockLimit() {
        return visible ? (sideSpace()>0 ? layout.base : layout.top)*dp+pos[1]-16*dp : Float.MAX_VALUE;
    }
    int clockAccent() { return visible ? accent : 0; }
    float limit(float anchor, float countMargin) {
        return visible ? Math.min(anchor, (layout.base-12)*dp-countMargin) : anchor;
    }

    private static View find(View root, String name) {
        int id = root.getResources().getIdentifier(name,"id","com.android.systemui");
        return id == 0 ? null : root.findViewById(id);
    }
    private <T extends View> T child(Class<T> type, String... names) {
        for (String name : names) {
            View v = find(source, name);
            if (type.isInstance(v)) return type.cast(v);
        }
        return null;
    }
    private boolean bind(View v) {
        if (source != v || title == null || !title.isAttachedToWindow()
                || buttons[1] == null || !buttons[1].isAttachedToWindow()) {
            if (source != v) reset();
            source = v;
            title = child(TextView.class,"header_title","media_title");
            artist = child(TextView.class,"header_artist","media_artist");
            art = child(ImageView.class,"album_art_image","album_art");
            elapsed = child(TextView.class,"media_elapsed_time");
            total = child(TextView.class,"media_total_time");
            seek = child(SeekBar.class,"media_progress_bar","media_seekbar");
            ImageView play = child(ImageView.class,"actionPlayPause","action_play_pause");
            buttons[0] = play == null ? child(ImageView.class,"action1") : child(ImageView.class,"actionPrev","action_prev");
            buttons[1] = play == null ? child(ImageView.class,"action2") : play;
            buttons[2] = play == null ? child(ImageView.class,"action3") : child(ImageView.class,"actionNext","action_next");
        }
        return title != null && title.isShown() && !TextUtils.isEmpty(title.getText()) && shown(1);
    }
    private boolean shown(int i) {
        ImageView b = buttons[i];
        return b != null && b.isShown() && b.getDrawable() != null && b.getWidth()>0 && b.getHeight()>0;
    }
    private boolean candidate(View v) {
        if (!(v instanceof ViewGroup) || !v.isShown() || v.getAlpha()<=.1f || v.getWidth()==0) return false;
        if (header != null && header.isInstance(v)) return true;
        String name = v.getClass().getName();
        return name.endsWith(".MiuiMediaHeaderView") || name.endsWith(".MediaHeaderView")
            || name.endsWith(".MediaContainerView");
    }

    void reset() {
        if (tween != null) tween.cancel();
        endGesture();
        if (observer!=null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        lastCover = lastPlay = null;
        visible = expanded = false;
        hit = feedback = -1;
        motion.reset();
        box.setEmpty();
        bar.setEmpty();
        changed = pressed = released = sensorCheck = 0;
        sensor = host = source = null;
        title = artist = elapsed = total = null;
        art = null;
        seek = null;
        for (int i=0;i<3;i++) buttons[i] = null;
        song = performer = null;
        smallTitle.clear(); smallArtist.clear(); bigTitle.clear(); bigArtist.clear();
        palette.get(null);
    }
    void fail(Throwable t) {
        reset();
        disabled = true;
        status = "native after exception";
        XposedBridge.log(t);
    }

    private float sensorTop(View root, long now) {
        if ((sensor == null || !sensor.isAttachedToWindow()) && now >= sensorCheck) {
            sensorCheck = now+1500;
            sensor = find(root, "udfps_lockscreen_fp");
            if (sensor == null) sensor = find(root, "udfps_keyguard_fp_bg");
        }
        if (sensor == null || !sensor.isShown() || sensor.getAlpha()<=0 || sensor.getHeight()<=0
                || sensor.getHeight()>160*dp) return Float.MAX_VALUE;
        sensor.getLocationOnScreen(sensorPos);
        return sensorPos[1]>root.getHeight()*.52f ? (sensorPos[1]-pos[1])/dp-12 : Float.MAX_VALUE;
    }

    private boolean hasArt() {
        return art!=null && art.isShown() && art.getDrawable()!=null;
    }

    private boolean fit(ViewGroup parent, Bundle prefs, long now) {
        View root = parent.getRootView();
        parent.getLocationOnScreen(pos);
        WindowInsets in = parent.getRootWindowInsets();
        Insets safe = in == null ? Insets.NONE :
            in.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        float h = root.getHeight()/dp, w = root.getWidth()/dp;
        boolean tablet = prefs.getBoolean("dial") && prefs.getBoolean("immersive") && w>h && h>=560;
        float left = Math.max(0, safe.left-pos[0])/dp;
        float right = Math.min(parent.getWidth(),root.getWidth()-safe.right-pos[0])/dp;
        float top = Math.max(0, Math.max(safe.top/dp+12, h*(tablet?.10f:.20f))-pos[1]/dp);
        float lift = tablet ? .13f*h : prefs.getInt("playerLift",84);
        if (!tablet && h<480) lift = Math.min(lift, h*.18f);
        float bottom = Math.min(parent.getHeight()/dp-(tablet?24:12),
                h-pos[1]/dp-Math.max(lift,safe.bottom/dp+12));
        sensorTop = sensorTop(root,now);
        bottom = Math.min(bottom,sensorTop);
        if (h>w && prefs.getBoolean("dial") && prefs.getBoolean("immersive")) {
            top = Math.max(top, Math.min(.36f*h-pos[1]/dp,bottom-178));
        }
        return layout.fit(left,right,top,bottom,prefs.getInt("playerWidth",400),tablet,hasArt());
    }

    void prepare(ViewGroup parent, Bundle prefs) throws Exception {
        if (disabled) return;
        if (!prefs.getBoolean("player") || state.getInt(parent)!=1 || !parent.isShown()
                || parent.getContext().getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()) {
            if (host != null || source != null) reset();
            return;
        }
        View v = null;
        for (int i=0;i<parent.getChildCount();i++) {
            View child = parent.getChildAt(i);
            if (candidate(child)) { v = child; break; }
        }
        if (v == null || !bind(v)) {
            if (v != null) status = "native, header incomplete";
            if (visible || (v == null && source != null)) reset();
            return;
        }
        long now = SystemClock.uptimeMillis();
        dp = parent.getResources().getDisplayMetrics().density;
        if (host != parent) {
            host = parent;
            slop = ViewConfiguration.get(parent.getContext()).getScaledTouchSlop()/dp;
        }
        if (!fit(parent,prefs,now)) {
            status = "native, insufficient space";
            if (visible) reset();
            return;
        }
        scale = ValueAnimator.getDurationScale();
        animate = scale>0 && ValueAnimator.areAnimatorsEnabled() && !prefs.getBoolean("motionPaused");
        if (!visible || defaultOpen != prefs.getBoolean("playerLarge")) {
            defaultOpen = prefs.getBoolean("playerLarge");
            if (tween!=null) tween.cancel();
            endGesture();
            expanded = defaultOpen;
            motion.settle(expanded ? 1 : 0,0);
            motion.sample(1);
        } else if (!animate && tween!=null && tween.isRunning()) {
            tween.cancel(); motion.sample(1);
        }
        layout.position(motion.position);
        box.set(layout.left,layout.top,layout.right,layout.bottom);
        artwork = prefs.getBoolean("playerArt",true);
        int tint = (artwork || prefs.getInt("musicTint")==1) && art!=null && art.isShown()
                ? palette.get(art.getDrawable()) : 0;
        accent = prefs.getInt("musicTint")==1 ? tint : 0;
        if (!TextUtils.equals(song,title.getText()) || !TextUtils.equals(performer,artist==null?null:artist.getText())) {
            song = title.getText().toString();
            performer = artist == null ? null : artist.getText().toString();
            changed = visible && animate ? now : 0;
            oldColor = color;
        }
        color = artwork && tint!=0 ? tint : 0xffe5ecfa;
        // The hidden native header can redraw a child without invalidating the
        // panel display list. Follow native changes without a recurring timer.
        lastPosition = seek!=null ? seek.getProgress() : -1;
        lastActions = actions();
        lastCover = art!=null ? art.getDrawable() : null;
        lastPlay = buttons[1].getDrawable();
        if (observer==null || !observer.isAlive()) {
            observer = parent.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
        }
        visible = true;
        status = "attached";
    }

    private int actions() {
        return (shown(0)?1:0) | (shown(1)?2:0) | (shown(2)?4:0);
    }

    public boolean onPreDraw() {
        if (!visible) return true;
        if (!host.isShown()) { reset(); return true; }
        if (!source.isShown() || !title.isShown() || lastActions != actions()
                || buttons[1].getDrawable()!=lastPlay || (art!=null && art.getDrawable()!=lastCover)
                || !TextUtils.equals(song,title.getText()) || (artist!=null && !TextUtils.equals(performer,artist.getText()))
                || (!bar.isEmpty() && seek!=null && lastPosition!=seek.getProgress())) host.invalidate();
        return true;
    }

    boolean replaces(View v) { return visible && v == source; }
    boolean hiddenTarget(View parent, MotionEvent event) {
        if (!visible || parent!=host || event.getActionMasked()!=MotionEvent.ACTION_DOWN) return false;
        float x = event.getX()-source.getX(), y = event.getY()-source.getY();
        return x>=0 && x<source.getWidth() && y>=0 && y<source.getHeight();
    }

    private static final class Caption {
        String value;
        float width;
        CharSequence clipped;
        void clear() { value = null; clipped = null; }
        void draw(Canvas c, TextPaint paint, String s, float x, float baseline, float size,
                  float available, boolean bold, float alpha) {
            if (s==null || available<=0 || alpha<=0) return;
            paint.setTextSize(size);
            paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            paint.setColor(bold ? Color.WHITE : 0xffe1e5ee);
            paint.setAlpha(Math.round((bold?255:215)*alpha));
            if (value != s || width != available) {
                width = available;
                value = s;
                clipped = TextUtils.ellipsize(s,paint,available,TextUtils.TruncateAt.END);
            }
            c.drawText(clipped,0,clipped.length(),x,baseline,paint);
        }
    }

    private void image(Canvas c, View v, float x, float y, float size) {
        if (v == null || v.getWidth()<=0 || v.getHeight()<=0 || !v.isShown()) return;
        int save = c.save();
        try {
            c.translate(x,y);
            c.scale(size/v.getWidth(),size/v.getHeight());
            v.draw(c);
        } finally { c.restoreToCount(save); }
    }

    private void clip(Canvas c, RectF rect, float radius) {
        path.rewind();
        path.addRoundRect(rect,radius,radius,Path.Direction.CW);
        c.clipPath(path);
    }

    private float phase(long now, long start, float duration) {
        return !animate || start==0 ? 1 : LivingMotion.clamp((now-start)/(duration*scale));
    }
    private int backgroundTint;
    private LinearGradient gradient;
    private final Matrix matrix = new Matrix();
    private void background(Canvas c, float p, float track) {
        float r = layout.wide ? 28 : 35-6*p;
        if (p>0) c.drawColor(Color.argb(Math.round(112*p),5,8,14));
        fill.setColor(0x33000000);
        c.drawRoundRect(box.left,box.top+2,box.right,box.bottom+2,r,r,fill);
        int tint = artwork ? color : 0xff627089;
        if (gradient==null || backgroundTint!=tint) {
            backgroundTint = tint;
            int start = Color.rgb(Color.red(tint)/4+11,Color.green(tint)/4+13,Color.blue(tint)/4+16);
            gradient = new LinearGradient(0,0,1,1,start,0xff16181e,Shader.TileMode.CLAMP);
        }
        matrix.setScale(layout.width,box.height());
        matrix.postTranslate(box.left,box.top);
        gradient.setLocalMatrix(matrix);
        fill.setColor(Color.WHITE);
        fill.setShader(gradient);
        c.drawRoundRect(box,r,r,fill);
        fill.setShader(null);
        if (track<1 && artwork) {
            fill.setColor((oldColor&0xffffff) | Math.round((1-track)*56)<<24);
            c.drawRoundRect(box,r,r,fill);
        }
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(.8f);
        fill.setColor(0x35ffffff);
        c.drawRoundRect(box,r,r,fill);
        fill.setStyle(Paint.Style.FILL);
        clip(c,box,r);
    }

    private void metadata(Canvas c, float p, float track) {
        PlayerLayout m = layout;
        boolean hasArt = hasArt();
        if (hasArt) {
            float shrink = m.artSize*.043f*(1-track);
            float x = m.artX+shrink, y = m.artY+shrink, side = m.artSize-2*shrink;
            cover.set(x,y,x+side,y+side);
            int save = c.save();
            clip(c,cover,14+6*p);
            image(c,art,x,y,side);
            c.restoreToCount(save);
        }
        float alpha = .45f+.55f*track;
        float slide = 6*(1-track);
        boolean hasArtist = artist!=null && artist.isShown() && !TextUtils.isEmpty(performer);
        float small = 1-StackGeometry.smooth(p/.23f);
        if (small>0) {
            float x = m.left+(hasArt?72:18);
            float y = m.top+32+slide+(hasArtist?0:8);
            float w = m.shortWidth-(hasArt?72:18)-(m.stacked?18:160);
            smallTitle.draw(c,text,song,x,y,15,w,true,small*alpha);
            if (hasArtist) smallArtist.draw(c,text,performer,x,y+19,12.5f,w,false,small*alpha);
        }
        float big = StackGeometry.smooth((p-.29f)/.56f);
        if (m.largeArt) big *= StackGeometry.smooth((m.bottom-m.artY-m.artSize-184)/17);
        if (big>0) {
            float x = m.left+(!m.largeArt && hasArt ? 96 : 24);
            float y = m.largeArt ? m.bottom-166+12*(1-big) : m.top+42;
            if (!hasArt && m.largeArt) y = (m.top+m.bottom-166)*.5f;
            y += slide+(hasArtist?0:9);
            float w = m.fullWidth-(m.largeArt || !hasArt ? 48 : 116);
            bigTitle.draw(c,text,song,x,y,m.largeArt ? 21 : 17,w,true,big*alpha);
            if (hasArtist) bigArtist.draw(c,text,performer,x,y+22,14,w,false,big*alpha);
        }
    }

    private void timestamp(Canvas c, TextView label, float x, boolean right, float alpha) {
        if (label==null || !label.isShown()) return;
        CharSequence s = label.getText();
        text.setTextSize(11);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(Color.WHITE);
        text.setAlpha(Math.round(187*alpha));
        if (right) x -= text.measureText(s,0,s.length());
        c.drawText(s,0,s.length(),x,bar.centerY()+18,text);
    }
    private void timeline(Canvas c, float p) {
        if (seek==null || !seek.isShown() || seek.getMax()<=seek.getMin()) { bar.setEmpty(); return; }
        float show = layout.wide ? 1 : StackGeometry.smooth((p-.42f)/.42f);
        if (layout.largeArt) show *= StackGeometry.smooth((layout.timeline-layout.artY-layout.artSize-4)/6);
        if (show<=0) { bar.setEmpty(); return; }
        float radius = dragSeek ? 3.5f : 2;
        float y = layout.timeline+5*(1-show);
        bar.set(box.left+25,y-radius,box.right-25,y+radius);
        float f = LivingMotion.clamp((seek.getProgress()-seek.getMin())/(float)(seek.getMax()-seek.getMin()));
        boolean rtl = seek.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
        float head = mix(bar.left,bar.right,rtl ? 1-f : f);
        fill.setColor(Color.WHITE); fill.setAlpha(Math.round(66*show));
        c.drawRoundRect(bar,radius,radius,fill);
        fill.setColor(color); fill.setAlpha(Math.round(249*show));
        c.drawRoundRect(rtl?head:bar.left,bar.top,rtl?bar.right:head,bar.bottom,radius,radius,fill);
        if (seek.isEnabled()) c.drawCircle(head,y,dragSeek?7:4.5f,fill);
        timestamp(c,elapsed,rtl?bar.right:bar.left,rtl,show);
        timestamp(c,total,rtl?bar.left:bar.right,!rtl,show);
    }

    private void controls(Canvas c, float p, long now) {
        float down = phase(now,pressed,82);
        float up = phase(now,released,260);
        float press = released==0 ? StackGeometry.smooth(down) : 1-LivingMotion.ease(up);
        for (int i=0;i<3;i++) {
            if (!shown(i)) continue;
            float pressure = i==feedback && animate ? press : 0;
            float side = (i==1 ? 48+12*p : 44+6*p)*(1-.13f*pressure);
            float x = layout.button(i)+pressure*(i-1)*2.5f;
            if (i==1 || pressure>0) {
                fill.setColor(color);
                fill.setAlpha(Math.round((i==1?46:0)+36*pressure));
                c.drawCircle(x,layout.controls,side*.46f,fill);
            }
            image(c,buttons[i],x-side*.5f,layout.controls-side*.5f,side);
        }
        if (feedback>=0 && animate && (released==0 ? down<1 : up<1)) host.postInvalidateOnAnimation();
        if (released!=0 && up==1) feedback=-1;
    }

    void draw(Canvas c) {
        if (!visible) return;
        int save = c.save();
        try {
            long now = SystemClock.uptimeMillis();
            float track = LivingMotion.ease(phase(now,changed,320));
            float p = motion.position;
            c.scale(dp,dp);
            background(c,p,track);
            metadata(c,p,track);
            timeline(c,p);
            controls(c,p,now);
            if (track<1) host.postInvalidateOnAnimation();
        } catch (Throwable t) {
            View parent = host;
            fail(t);
            parent.invalidate();
        } finally { c.restoreToCount(save); }
    }

    private void settle(boolean open, float speed) {
        expanded = open;
        int duration = motion.settle(open ? 1 : 0, speed);
        if (!animate || duration==0) {
            motion.sample(1);
            host.invalidate();
            return;
        }
        if (tween==null) {
            tween = ValueAnimator.ofFloat(0,1);
            tween.setInterpolator(new LinearInterpolator());
            tween.addUpdateListener(a -> {
                motion.sample(a.getAnimatedFraction());
                if (host!=null) host.invalidate();
            });
        }
        tween.setDuration(duration);
        tween.start();
    }

    private int buttonAt(float x, float y) {
        if (Math.abs(y-layout.controls)>25) return -1;
        for (int i=0;i<3;i++) {
            if (Math.abs(x-layout.button(i))<24 && shown(i)) return i;
        }
        return -1;
    }

    private void dispatchSeek(MotionEvent event, float x, boolean cancel) {
        MotionEvent mapped = MotionEvent.obtain(event);
        try {
            if (cancel) mapped.setAction(MotionEvent.ACTION_CANCEL);
            float f = PlayerLayout.fraction(x,bar.left,bar.right);
            // The native SeekBar applies RTL mirroring to its own local coordinate.
            mapped.setLocation(seek.getPaddingLeft()+f*(seek.getWidth()-seek.getPaddingLeft()-seek.getPaddingRight()),
                    seek.getHeight()*.5f);
            seek.dispatchTouchEvent(mapped);
        } finally { mapped.recycle(); }
    }

    private void endGesture() {
        if (velocity!=null) velocity.recycle();
        velocity = null;
        if (dragSeek && seek!=null) {
            long now = SystemClock.uptimeMillis();
            MotionEvent cancel = MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,0,0,0);
            dragSeek = false;
            try { seek.dispatchTouchEvent(cancel); }
            catch (RuntimeException ignored) { /* The source may have detached during sleep. */ }
            finally { cancel.recycle(); }
        }
        dragging = tracking = cancelled = caught = false;
        hit = -1;
    }

    private void releasePress() {
        if (feedback>=0 && released==0) {
            released = SystemClock.uptimeMillis();
            host.invalidate();
        }
    }

    boolean touch(View root, MotionEvent event) {
        if (!visible || host.getRootView()!=root || !source.isShown() || !title.isShown()) return false;
        float x = (event.getRawX()-pos[0])/dp, y = (event.getRawY()-pos[1])/dp;
        int a = event.getActionMasked();
        boolean finish = a==MotionEvent.ACTION_UP || a==MotionEvent.ACTION_CANCEL;
        if (a==MotionEvent.ACTION_DOWN) {
            endGesture();
            if (y>=sensorTop || y>layout.bottom+12 || (!box.contains(x,y) && !expanded && motion.position<=0)) return false;
            tracking = true;
            x0 = x; y0 = y;
            caught = tween!=null && tween.isRunning();
            if (caught) tween.cancel();
            motion.begin(layout.travel()*dp);
            hit = buttonAt(x,y);
            dragSeek = !caught && seek!=null && !bar.isEmpty() && seek.isEnabled() && seek.getWidth()>0
                    && Math.abs(y-bar.centerY())<17 && x>=bar.left-10 && x<=bar.right+10;
            if (!dragSeek) {
                velocity = VelocityTracker.obtain();
                if (hit>=0 && buttons[hit].isEnabled()) {
                    feedback = hit;
                    pressed = SystemClock.uptimeMillis();
                    released = 0;
                    host.invalidate();
                }
            }
        }
        if (!tracking) return false;
        if (event.getPointerCount()>1 || a==MotionEvent.ACTION_CANCEL) cancelled = true;
        if (dragSeek) {
            dispatchSeek(event,x,cancelled);
            if (finish || cancelled) dragSeek = false;
            host.invalidate();
            if (finish) endGesture();
            return true;
        }
        if (cancelled) {
            releasePress();
            if (finish) {
                endGesture();
                settle(expanded,0);
            }
            return true;
        }

        velocity.addMovement(event);
        float dy = y0-y, dx = Math.abs(x-x0);
        if (!dragging && Math.max(dx,Math.abs(dy))>slop) {
            releasePress();
            if (Math.abs(dy)>dx*1.08f) dragging = true;
            else cancelled = true;
        }
        if (dragging) {
            motion.drag(Math.copySign(Math.max(0,Math.abs(dy)-slop)*dp,dy));
            host.invalidate();
        }
        if (finish) {
            releasePress();
            float speed = 0;
            boolean next = expanded;
            ImageView click = null;
            if (dragging) {
                velocity.computeCurrentVelocity(1000);
                speed = -velocity.getYVelocity();
                next = motion.release(speed,dp)==1;
            } else if (!caught && !cancelled && event.getEventTime()-event.getDownTime()<ViewConfiguration.getLongPressTimeout()) {
                if (hit<0) next = !expanded;
                else if (buttonAt(x,y)==hit && buttons[hit].isEnabled()) click = buttons[hit];
            }
            endGesture();
            settle(next,speed);
            if (click!=null) {
                click.performClick();
                if (host!=null) host.invalidate();
            }
        }
        return true;
    }
}

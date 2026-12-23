package dev.spider.hypermorph;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import android.view.accessibility.AccessibilityManager;
import java.lang.reflect.Field;
import de.robv.android.xposed.*;

final class LockPlayer {
    private final Field state;
    private final Class<?> header;
    private final RectF box=new RectF(),bar=new RectF(),artBox=new RectF();
    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final int[] pos=new int[2];
    private final ImageView[] buttons=new ImageView[3];
    private final float[] centers=new float[3];
    private TextView title,artist,elapsed,total;
    private ImageView art;
    private SeekBar seek;
    private View host,source;
    private ValueAnimator tween;
    private float dp,progress,controlY,x0,y0,base,bottom,maxHeight;
    private boolean immersive,expanded,tracking,dragSeek,disabled,visible,defaultOpen;
    private int hit;
    private float width;
    private boolean landscapeCard;
    private long nextTick;
    private final ArtPalette palette=new ArtPalette();
    private int accent;
    float sideSpace(){
        if(!visible || progress<=0)return 0;
        View root=host.getRootView();
        if(root.getWidth()<=root.getHeight())return 0;
        float room=Math.min(box.left+pos[0],root.getWidth()-box.right-pos[0]);
        return room>=root.getWidth()*.215f?room:0;
    }
    float expansion(){return visible?progress:0;}
    float clockLimit(){return visible?(sideSpace()>0?base:box.top)+pos[1]-16*dp:Float.MAX_VALUE;}
    int clockAccent(){return visible?accent:0;}
    LockPlayer(Class<?> layout){
        state=XposedHelpers.findField(layout,"mStatusBarState");
        header=XposedHelpers.findClass("com.android.systemui.statusbar.notification.mediacontrol.MiuiMediaHeaderView",layout.getClassLoader());
    }
    private View child(String name){
        int id=source.getResources().getIdentifier(name,"id","com.android.systemui");
        return id==0?null:source.findViewById(id);
    }
    private boolean bind(View v){
        if(source!=v || title==null || !title.isAttachedToWindow()){
            source=v;
            title=(TextView)child("header_title");artist=(TextView)child("header_artist");
            art=(ImageView)child("album_art_image");
            elapsed=(TextView)child("media_elapsed_time");total=(TextView)child("media_total_time");
            seek=(SeekBar)child("media_progress_bar");
            for(int i=0;i<3;i++)buttons[i]=(ImageView)child("action"+(i+1));
        }
        return title!=null && title.isShown() && buttons[1]!=null && buttons[1].isShown()
            && !TextUtils.isEmpty(title.getText());
    }
    void reset(){
        if(tween!=null)tween.cancel();
        tracking=visible=expanded=dragSeek=false;progress=0;box.setEmpty();
    }
    void fail(Throwable t){reset();disabled=true;XposedBridge.log(t);}
    void prepare(ViewGroup parent,Bundle prefs)throws Exception{
        if(disabled || !prefs.getBoolean("player") || state.getInt(parent)!=1 ||
            !parent.isShown() || parent.getContext().getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()){
            if(visible)reset();return;
        }
        View v=null;
        for(int i=0;i<parent.getChildCount();i++){
            View child=parent.getChildAt(i);
            if(header.isInstance(child) && child.isShown() && child.getAlpha()>.1f && child.getWidth()>0){v=child;break;}
        }
        if(v==null || !bind(v)){if(visible)reset();return;}
        accent=prefs.getInt("musicTint")==1 && art!=null?palette.get(art.getDrawable()):0;
        host=parent;dp=parent.getResources().getDisplayMetrics().density;
        parent.getLocationOnScreen(pos);
        float height=parent.getRootView().getHeight();
        landscapeCard=prefs.getBoolean("dial") && prefs.getBoolean("immersive") && parent.getWidth()>height && height>=560*dp;
        width=Math.min(parent.getWidth()-32*dp,prefs.getInt("playerWidth",400)*dp);
        bottom=Math.min(parent.getHeight()-50*dp,height-pos[1]-prefs.getInt("playerLift",84)*dp);
        if(landscapeCard){width=Math.min(parent.getWidth()-32*dp,Math.max(320*dp,parent.getWidth()*.385f));bottom=Math.min(parent.getHeight()-24*dp,height*.87f-pos[1]);}
        if(bottom<265*dp || width<288*dp){reset();return;}
        maxHeight=Math.min(bottom-40*dp,Math.min(574*dp,width+155*dp));
        if(!visible || defaultOpen!=prefs.getBoolean("playerLarge")){
            defaultOpen=prefs.getBoolean("playerLarge");expanded=defaultOpen;progress=expanded?1:0;
        }
        immersive=prefs.getBoolean("playerArt",true);
        float collapsed=(landscapeCard?140:68)*dp;visible=true;base=bottom-collapsed;
        float w=width+(Math.min(parent.getWidth()-32*dp,Math.max(width,440*dp))-width)*progress;
        float cx=parent.getWidth()/2f;
        box.set(cx-w/2,base-(maxHeight-collapsed)*progress,cx+w/2,bottom);
        if((progress>0 || landscapeCard) && SystemClock.uptimeMillis()>=nextTick && parent.getContext().getSystemService(PowerManager.class).isInteractive()){
            nextTick=SystemClock.uptimeMillis()+450;
            parent.postInvalidateDelayed(500);
        }
    }
    boolean replaces(View v){return visible && v==source;}
    boolean hiddenTarget(View parent,MotionEvent event){
        if(!visible || parent!=host || event.getActionMasked()!=MotionEvent.ACTION_DOWN)return false;
        float x=event.getX()-source.getX(),y=event.getY()-source.getY();
        return x>=0 && x<source.getWidth() && y>=0 && y<source.getHeight();
    }
    float limit(float anchor,float countMargin){return visible?Math.min(anchor,base-12*dp-countMargin):anchor;}
    private void image(Canvas c,View view,float x,float y,float w,float h){
        if(view==null || view.getWidth()==0 || view.getHeight()==0 || !view.isShown())return;
        int save=c.save();
        try{
            c.translate(x,y);c.scale(w/view.getWidth(),h/view.getHeight());view.draw(c);
        }finally{c.restoreToCount(save);}
    }
    private void label(Canvas c,TextView v,float x,float y,float size,float w,int color,boolean bold){
        if(v==null || w<1)return;
        text.setColor(color);text.setTextSize(size*dp);
        text.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
        CharSequence s=TextUtils.ellipsize(v.getText(),text,w,TextUtils.TruncateAt.END);
        c.drawText(s,0,s.length(),x,y,text);
    }
    private void clip(Canvas c,RectF rect,float r){
        path.rewind();path.addRoundRect(rect,r,r,Path.Direction.CW);c.clipPath(path);
    }
    void draw(Canvas c){
        if(!visible)return;
        int save=c.save();
        try{
            float p=progress, cx=box.centerX(),w=box.width(),r=(landscapeCard?20:34-5*p)*dp;
            if(p>0)c.drawColor(Color.argb((int)(170*p),5,8,14));
            fill.setStyle(Paint.Style.FILL);fill.setColor(0x53000000);
            c.drawRoundRect(box.left,box.top+4*dp,box.right,bottom+4*dp,r,r,fill);
            fill.setColor(0xff19202c);c.drawRoundRect(box,r,r,fill);
            fill.setStyle(Paint.Style.STROKE);fill.setStrokeWidth(1.4f*dp);fill.setColor(0x48ffffff);
            c.drawRoundRect(box,r,r,fill);fill.setStyle(Paint.Style.FILL);
            clip(c,box,r);
            if(immersive && art!=null && art.getDrawable()!=null){
                float side=Math.max(box.height(),w)*1.65f;
                image(c,art,cx-side/2,box.centerY()-side/2,side,side);
                c.drawColor(0xd010141d);
            }
            if(accent!=0){
                fill.setColor((accent&0xffffff)|0x30000000);
                c.drawRoundRect(box,r,r,fill);
            }
            float big=Math.min(w-48*dp,maxHeight-226*dp);
            float size=46*dp+(big-46*dp)*p;
            float ax=box.left+11*dp+(w/2-big/2-11*dp)*p;
            float ay=box.top+(11+10*p)*dp;
            artBox.set(ax,ay,ax+size,ay+size);
            int cover=c.save();
            clip(c,artBox,(15+5*p)*dp);
            c.drawColor(0xff303b50);
            image(c,art,ax,ay,size,size);c.restoreToCount(cover);
            controlY=bottom-(34+25*p)*dp;
            for(int i=0;i<3;i++){
                float small=box.right-(119-46*i)*dp;
                if(landscapeCard)small=cx+(i-1)*64*dp;
                centers[i]=small+(cx+(i-1)*88*dp-small)*p;
            }
            float labelX=box.left+(69-45*p)*dp;
            float labelW=(w-(landscapeCard?88:215)*dp)*(1-p)+(w-48*dp)*p;
            label(c,title,labelX,bottom-(37+137*p+(landscapeCard?72*(1-p):0))*dp,15+6*p,labelW,Color.WHITE,true);
            label(c,artist,labelX,bottom-(17+134*p+(landscapeCard?72*(1-p):0))*dp,12+2*p,labelW,0xffd4dae4,false);
            if((landscapeCard || p>.85f) && seek!=null && seek.isShown()){
                float line=bottom-(landscapeCard?71+55*p:126)*dp;
                bar.set(box.left+25*dp,line,box.right-25*dp,line+4*dp);
                fill.setColor(0x50ffffff);c.drawRoundRect(bar,2*dp,2*dp,fill);
                float amount=seek.getProgress()/(float)Math.max(1,seek.getMax());
                float head=bar.left+bar.width()*amount;
                fill.setColor(accent==0?Color.WHITE:accent);
                c.drawRoundRect(bar.left,bar.top,head,bar.bottom,2*dp,2*dp,fill);
                c.drawCircle(head,bar.centerY(),5*dp,fill);
                label(c,elapsed,bar.left,bar.bottom+18*dp,11,75*dp,0xffdae1ec,false);
                label(c,total,bar.right-44*dp,bar.bottom+18*dp,11,60*dp,0xffdae1ec,false);
            }else bar.setEmpty();
            for(int i=0;i<3;i++){
                ImageView b=buttons[i];
                if(b==null || !b.isShown() || b.getDrawable()==null)continue;
                float side=(i==1?50:46)*dp*(1+.23f*p);
                if(i==1){
                    fill.setColor(0x32ffffff);c.drawCircle(centers[i],controlY,side*.45f,fill);
                }
                image(c,b,centers[i]-side/2,controlY-side/2,side,side);
            }
        }catch(Throwable t){fail(t);host.invalidate();}
        finally{c.restoreToCount(save);}
    }
    private void expand(boolean on){
        if(tween!=null)tween.cancel();
        expanded=on;tween=ValueAnimator.ofFloat(progress,on?1:0);
        tween.setDuration(280);tween.setInterpolator(new android.view.animation.DecelerateInterpolator());
        tween.addUpdateListener(a->{progress=(float)a.getAnimatedValue();host.invalidate();});tween.start();
    }
    boolean touch(View root,MotionEvent event){
        if(!visible || host.getRootView()!=root || !source.isShown())return false;
        float x=event.getRawX()-pos[0],y=event.getRawY()-pos[1];
        int a=event.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN){
            tracking=box.contains(x,y) || expanded;
            if(!tracking)return false;
            hit=-1;x0=x;y0=y;
            if(Math.abs(y-controlY)<26*dp)for(int i=0;i<3;i++)
                if(Math.abs(x-centers[i])<23*dp)hit=i;
            dragSeek=(expanded || landscapeCard) && seek!=null && !bar.isEmpty() && seek.isEnabled() && Math.abs(y-bar.centerY())<17*dp
                && x>=bar.left-8*dp && x<=bar.right+8*dp;
        }
        if(!tracking)return false;
        if(dragSeek && seek!=null && !bar.isEmpty()){
            MotionEvent mapped=MotionEvent.obtain(event);
            try{
                float f=Math.max(0,Math.min(1,(x-bar.left)/bar.width()));
                mapped.setLocation(seek.getPaddingLeft()+f*(seek.getWidth()-seek.getPaddingLeft()-seek.getPaddingRight()),seek.getHeight()/2f);
                seek.dispatchTouchEvent(mapped);host.invalidate();
            }finally{mapped.recycle();}
        }else if(a==MotionEvent.ACTION_UP){
            if(y-y0>32*dp)expand(false);
            else if(y0-y>32*dp)expand(true);
            else if(Math.hypot(x-x0,y-y0)<16*dp){
                if(hit<0)expand(!expanded);
                else if(buttons[hit]!=null && buttons[hit].isShown() && buttons[hit].isEnabled()){
                    buttons[hit].performClick();host.postInvalidateDelayed(120);
                }
            }
        }
        if(a==MotionEvent.ACTION_UP || a==MotionEvent.ACTION_CANCEL)tracking=dragSeek=false;
        return true;
    }
}

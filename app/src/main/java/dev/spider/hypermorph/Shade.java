package dev.spider.hypermorph;

import android.animation.ValueAnimator;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import java.lang.reflect.*;
import java.util.*;
import de.robv.android.xposed.*;

/** Changes drawing only. All layout, input, dismissal and notification grouping stay native. */
final class Shade {
    private final Field keyguard,height,expanded,headsUp;
    private final Method translation;
    private final Class<?> row;
    private final WeakHashMap<View,Long> arrivals=new WeakHashMap<>(), exits=new WeakHashMap<>();
    private final WeakHashMap<View,Integer> previousHeight=new WeakHashMap<>();
    private final WeakHashMap<View,Long> resizes=new WeakHashMap<>();
    private final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape=new Path();
    private final Hook owner;
    private final WeakHashMap<View,Float> swipes=new WeakHashMap<>();
    private final WeakHashMap<View,Long> rebounds=new WeakHashMap<>();
    private final WeakHashMap<View,Long> banners=new WeakHashMap<>();
    private boolean reportedPopup;
    private long opened;
    private boolean active;
    private int clearIndex;
    private boolean confirmedBlur;
    private android.app.KeyguardManager keyguardManager;
    Shade(Hook owner,Class<?> layout,Class<?> row,Field keyguard,Field height){
        this.owner=owner;this.row=row;this.keyguard=keyguard;this.height=height;
        expanded=XposedHelpers.findField(layout,"mIsExpanded");
        headsUp=XposedHelpers.findField(row,"mIsHeadsUp");
        translation=XposedHelpers.findMethodExact(row,"getTranslation");
        edge.setStyle(Paint.Style.STROKE);
        XposedHelpers.findAndHookMethod(layout,"setIsExpanded",boolean.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h)throws Throwable{
                boolean showing=(Boolean)h.args[0];
                if(showing && !expanded.getBoolean(h.thisObject)){opened=SystemClock.uptimeMillis();dev.spider.hypermorph.fx.telon.NotifPop.clearAll();}
                if(!showing){active=false;opened=0;arrivals.clear();exits.clear();resizes.clear();previousHeight.clear();swipes.clear();rebounds.clear();}
            }
        });
        XposedHelpers.findAndHookMethod(layout,"onViewAdded",View.class,new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam h){
                View v=(View)h.args[0];
                if(row.isInstance(v) && active)arrivals.put(v,SystemClock.uptimeMillis());
            }
        });
        ClassLoader loader=layout.getClassLoader();
        Class<?> bg=XposedHelpers.findClass("com.android.systemui.statusbar.notification.row.NotificationBackgroundView",loader);
        XposedHelpers.findAndHookMethod(bg,"onDraw",Canvas.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h)throws Throwable{
                Bundle b=owner.effects();
                View v=(View)h.thisObject;
                if(!b.getBoolean("glass") || !(v.getParent() instanceof View))return;
                View card=(View)v.getParent();
                if(!row.isInstance(card) || keyguard.getBoolean(card) || headsUp.getBoolean(card)
                    || !layout.isInstance(card.getParent()) || !expanded.getBoolean(card.getParent()))return;
                Canvas c=(Canvas)h.args[0];
                float w=v.getWidth(),bottom=Math.min(v.getHeight(),height.getInt(card));
                if(w<=0 || bottom<=0)return;
                int opacity=b.getInt("opacity",82);
                boolean dark=(v.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
                float dp=v.getResources().getDisplayMetrics().density;
                float radius=Math.min(bottom/2,24*dp);
                int save=c.save();
                h.setObjectExtra("backgroundSave",save);
                // Fast GPU-native rounded rect rim (avoids Path tessellation per notification card at 120 Hz).
                shape.rewind();
                shape.addRoundRect(0,0,w,bottom,radius,radius,Path.Direction.CW);
                c.clipPath(shape);
                edge.setColor(dark?0x42ffffff:0x75ffffff);
                edge.setStrokeWidth(1.6f*dp);
                c.drawRoundRect(0,0,w,bottom,radius,radius,edge);
                // Only allocate an offscreen alpha layer when actually translucent (< 99%).
                if(opacity<99){
                    c.saveLayerAlpha(0,0,w,bottom,Math.round(2.55f*opacity));
                }
            }
            protected void afterHookedMethod(MethodHookParam h){
                Integer save=(Integer)h.getObjectExtra("backgroundSave");
                if(save!=null)((Canvas)h.args[0]).restoreToCount(save);
            }
        });
        XposedBridge.hookAllMethods(row,"setHeadsUp",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam h){
                if(h.args.length>0 && Boolean.FALSE.equals(h.args[0]))banners.remove(h.thisObject);
            }
        });
        installBlur(loader);
        installClear(layout);
    }
    private void installBlur(ClassLoader loader){
        // Change the notification panel's own ratio before Xiaomi selects a blur backend.
        // Leave the separate control center and lock screen controllers alone.
        try{
            Class<?> animator=XposedHelpers.findClass("com.android.systemui.shade.NotificationPanelBlurAnimator",loader);
            for(Method m:animator.getDeclaredMethods()){
                if(!m.getName().startsWith("updateBlurRatio") || m.getParameterCount()!=2
                        || m.getParameterTypes()[0]!=float.class)continue;
                XposedBridge.hookMethod(m,new XC_MethodHook(){
                    protected void beforeHookedMethod(MethodHookParam h){
                        float f=(Float)h.args[0];
                        if(f<=0 || f>=1 || !owner.effects().getBoolean("blur") ||
                            keyguardManager==null || keyguardManager.isKeyguardLocked())return;
                        h.args[0]=ShadeMath.blur(f);
                        if(!confirmedBlur){confirmedBlur=true;XposedBridge.log("HyperMorph: progressive panel blur active");}
                    }
                });
            }
        }catch(Throwable t){XposedBridge.log(t);}
    }
    private void installClear(Class<?> layout){
        // Use the system's own eligibility check. Never initiate or delay a dismissal.
        XposedBridge.hookAllMethods(layout,"clearNotifications",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){clearIndex=0;exits.clear();}
        });
        XposedBridge.hookAllMethods(layout,"setClearAllInProgress",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam h)throws Throwable{
                exits.clear();
                if(!active || !Boolean.TRUE.equals(h.args[0]) || !owner.effects().getBoolean("motion"))return;
                ViewGroup p=(ViewGroup)h.thisObject;
                long now=SystemClock.uptimeMillis();
                clearIndex=0;
                for(int i=p.getChildCount()-1;i>=0;i--){
                    View v=p.getChildAt(i);
                    if(row.isInstance(v) && v.isShown() && v.getY()<p.getHeight() && v.getY()>=0
                        && Boolean.TRUE.equals(XposedHelpers.callMethod(v,"canViewBeDismissed")))
                        exits.put(v,now+Math.min(6,clearIndex++)*24L);
                }
                p.invalidate();
            }
        });
    }
    void draw(View parent,View card,Canvas canvas,XC_MethodHook.MethodHookParam h,Bundle b)throws Exception{
        if(keyguardManager==null)keyguardManager=parent.getContext().getSystemService(android.app.KeyguardManager.class);
        if(headsUp.getBoolean(card) && !expanded.getBoolean(parent) && !keyguard.getBoolean(card)
            && !Tune.popReady && b.getBoolean("popup") && ValueAnimator.areAnimatorsEnabled()){
            long stamp=SystemClock.uptimeMillis();
            if(!banners.containsKey(card))banners.put(card,stamp);
            float t=ShadeMath.fraction(stamp-banners.get(card),b.getInt("popTime",420));
            if(t<1 && card.getWidth()>0){
                if(!reportedPopup){reportedPopup=true;XposedBridge.log("HyperMorph: banner entrance active");}
                float left=1-ShadeMath.pop(t,b.getInt("popBounce",60));
                float dp=parent.getResources().getDisplayMetrics().density;
                h.setObjectExtra("save",canvas.save());
                canvas.translate(0,-36*dp*left);
                canvas.scale(1-.57f*left,1-.65f*left,card.getX()+card.getWidth()/2f,card.getY());
                parent.postInvalidateOnAnimation();
            }
            return;
        }
        banners.remove(card);
        if(keyguard.getBoolean(card) || !expanded.getBoolean(parent)){active=false;return;}
        if(!active){opened=SystemClock.uptimeMillis();active=true;}
        if(headsUp.getBoolean(card) || !b.getBoolean("motion") || !ValueAnimator.areAnimatorsEnabled())return;
        long now=SystemClock.uptimeMillis();
        int duration=b.getInt("duration",300),actual=height.getInt(card);
        float dp=parent.getResources().getDisplayMetrics().density;
        float x=card.getX(),y=card.getY(),width=card.getWidth();
        if(width<1 || actual<1)return;
        long delay=Math.min(5,Math.max(0,Math.round(y/(96*dp))))*27L;
        long start=Math.max(opened+delay,arrivals.getOrDefault(card,0L));
        float f=Tune.coloros?1:ShadeMath.fraction(now-start,duration);
        float spring=StackGeometry.spring(f);
        float swipe=Math.min(1,Math.abs(((Number)translation.invoke(card)).floatValue())/width);
        if(swipe>0){
            if(swipe>.025f)swipes.put(card,swipe);
            rebounds.remove(card);
        }else if(swipes.remove(card)!=null)rebounds.put(card,now);
        Long rebStart=rebounds.get(card);
        float rebound=rebStart==null?1f:ShadeMath.fraction(now-rebStart,245);
        if(rebound>=1f && rebStart!=null)rebounds.remove(card);
        Integer prior=previousHeight.get(card);
        if(prior==null || prior!=actual){
            previousHeight.put(card,actual);
            if(prior!=null && Math.abs(prior-actual)>dp && f>=1)resizes.put(card,now);
        }
        Long resStart=resizes.get(card);
        float resize=resStart==null?1f:ShadeMath.fraction(now-resStart,260);
        if(resize>=1f && resStart!=null)resizes.remove(card);
        Long exit=exits.get(card);
        float out=exit==null?0:ShadeMath.fraction(now-exit,190);
        if(exit!=null && now-exit>450){exits.remove(card);out=0;}
        if(rebound>=1 && f>=1 && swipe==0 && out==0 && resize>=1 && exit==null)return;
        h.setObjectExtra("save",canvas.save());
        float scale=1-.045f*(1-spring)-.044f*swipe-.012f*(1-StackGeometry.spring(resize))-.085f*out;
        // Fast parabolic curve avoids Math.sin trig cost on every card per 120 Hz frame.
        scale+=.064f*rebound*(1f-rebound)*(1f-rebound);
        canvas.translate(0,18*dp*(1-spring)+5*dp*out);
        canvas.scale(scale,scale,x+width/2,y+actual/2f);
        if(f<1 || out>0)canvas.saveLayerAlpha(x-width,y,x+2*width,y+actual,Math.round(255*(.45f+.55f*Math.min(1,2*f))*(1-.6f*out)));
        if(rebound<1 || f<1 || resize<1 || exit!=null)parent.postInvalidateOnAnimation();
    }
}
